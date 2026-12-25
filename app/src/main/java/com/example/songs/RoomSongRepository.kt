package com.example.songs

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Handles Room Song Library API calls (`POST /functions/v1/room-song`) and direct streaming R2 uploads.
 * Security rule: NEVER log presigned `put_url` or `song_url`.
 */
object RoomSongRepository {
    private const val TAG = "RoomSongRepo"
    private const val UPLOAD_CHUNK_BYTES = 16 * 1024

    // Dedicated OkHttpClient with NO Supabase auth interceptor so exact R2 put_headers stay intact.
    private val r2UploadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    suspend fun listLibrary(context: Context): RoomSongResult<SongLibraryResult> =
        withContext(Dispatchers.IO) {
            when (val res = callRoomSong(context, JSONObject().put("action", "list_library"))) {
                is RoomSongResult.Err -> res
                is RoomSongResult.Ok -> RoomSongResult.Ok(RoomSongLogic.parseSongLibraryJson(res.data))
            }
        }

    suspend fun deleteSong(context: Context, songId: String): RoomSongResult<Unit> =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("action", "delete_song")
                .put("song_id", songId)
            when (val res = callRoomSong(context, body)) {
                is RoomSongResult.Err -> res
                is RoomSongResult.Ok -> RoomSongResult.Ok(Unit)
            }
        }

    suspend fun playNow(context: Context, roomId: String, songId: String): RoomSongResult<Unit> =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("action", "play_now")
                .put("room_id", roomId)
                .put("song_id", songId)
            when (val res = callRoomSong(context, body)) {
                is RoomSongResult.Err -> res
                is RoomSongResult.Ok -> RoomSongResult.Ok(Unit)
            }
        }

    suspend fun enqueue(context: Context, roomId: String, songId: String): RoomSongResult<Unit> =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("action", "enqueue")
                .put("room_id", roomId)
                .put("song_id", songId)
            when (val res = callRoomSong(context, body)) {
                is RoomSongResult.Err -> res
                is RoomSongResult.Ok -> RoomSongResult.Ok(Unit)
            }
        }

    suspend fun stop(context: Context, roomId: String): RoomSongResult<Unit> =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("action", "stop")
                .put("room_id", roomId)
            when (val res = callRoomSong(context, body)) {
                is RoomSongResult.Err -> res
                is RoomSongResult.Ok -> RoomSongResult.Ok(Unit)
            }
        }

    /**
     * Full upload flow:
     * 1. Validate MIME (mp3 / m4a / ogg only; rejects wav with "Use MP3, M4A or OGG").
     * 2. Resolve filename -> sanitized title (max 80 chars), size, and duration via MediaMetadataRetriever.
     * 3. Enforce size <= [limits.maxFileMb] before requesting presign.
     * 4. `presign_upload` -> streaming OkHttp PUT with EXACT `put_headers` -> `confirm_upload`.
     * Never logs `put_url`.
     */
    suspend fun uploadSong(
        context: Context,
        uri: Uri,
        limits: SongLibraryLimits,
        onProgress: (Float) -> Unit
    ): RoomSongResult<UserSong> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rawMime = resolver.getType(uri)
        val fileMeta = queryFileMeta(context, uri)
        val ext = RoomSongLogic.mapMimeToExt(rawMime, fileMeta.first)
            ?: return@withContext RoomSongResult.Err("bad_ext", "Use MP3, M4A or OGG")

        val sizeBytes = fileMeta.second
        val maxBytes = limits.maxFileMb.toLong() * 1024L * 1024L
        if (sizeBytes <= 0L) {
            return@withContext RoomSongResult.Err("bad_size", "Could not read file size. Please pick another file.")
        }
        if (sizeBytes > maxBytes) {
            return@withContext RoomSongResult.Err(
                "bad_size",
                "File is too large. Max size is ${limits.maxFileMb} MB."
            )
        }

        val durationMs = extractDurationMs(context, uri)
        if (durationMs <= 0L) {
            return@withContext RoomSongResult.Err("bad_duration", "Could not read song duration.")
        }
        if (limits.maxDurationMs > 0L && durationMs > limits.maxDurationMs) {
            return@withContext RoomSongResult.Err(
                "bad_duration",
                "Song is too long. Max length is ${RoomSongLogic.formatDurationMs(limits.maxDurationMs)}."
            )
        }

        val title = RoomSongLogic.sanitizeSongTitle(fileMeta.first)
        onProgress(0.05f)

        val presignBody = JSONObject()
            .put("action", "presign_upload")
            .put("title", title)
            .put("ext", ext)
            .put("size_bytes", sizeBytes)
            .put("duration_ms", durationMs)

        val presignRes = callRoomSong(context, presignBody)
        if (presignRes is RoomSongResult.Err) {
            return@withContext presignRes
        }
        val pObj = (presignRes as RoomSongResult.Ok).data
        val songId = pObj.optString("song_id").takeIf { it.isNotBlank() && it != "null" }
            ?: return@withContext RoomSongResult.Err("bad_response", RoomSongLogic.mapRoomSongError(null))
        val putUrl = pObj.optString("put_url").takeIf { it.isNotBlank() && it != "null" }
            ?: return@withContext RoomSongResult.Err("bad_response", RoomSongLogic.mapRoomSongError(null))
        val headersObj = pObj.optJSONObject("put_headers")
        val putHeaders = buildMap {
            if (headersObj != null) {
                val keys = headersObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = headersObj.optString(k)
                    if (k.isNotBlank() && v.isNotEmpty()) {
                        put(k, v)
                    }
                }
            }
        }

        // Stream directly to R2 using exact presigned headers only (no extra headers).
        val putOk = executeStreamingPut(
            context = context,
            uri = uri,
            putUrl = putUrl,
            putHeaders = putHeaders,
            contentLength = sizeBytes,
            onProgress = { fraction -> onProgress(0.08f + fraction * 0.82f) }
        )
        if (!putOk) {
            Log.w(TAG, "Streaming PUT failed for songId=$songId ext=$ext")
            return@withContext RoomSongResult.Err("upload_failed", "Upload failed. Tap retry to try again.")
        }

        onProgress(0.94f)
        val confirmBody = JSONObject()
            .put("action", "confirm_upload")
            .put("song_id", songId)
        val confirmRes = callRoomSong(context, confirmBody)
        if (confirmRes is RoomSongResult.Err) {
            return@withContext confirmRes
        }
        onProgress(1f)
        val cObj = (confirmRes as RoomSongResult.Ok).data
        val songObj = cObj.optJSONObject("song")
        val finalSong = UserSong(
            id = songObj?.optString("id")?.ifBlank { songId } ?: songId,
            title = songObj?.optString("title")?.ifBlank { title } ?: title,
            ext = songObj?.optString("ext")?.ifBlank { ext } ?: ext,
            sizeBytes = songObj?.optLong("size_bytes", sizeBytes) ?: sizeBytes,
            durationMs = songObj?.optLong("duration_ms", durationMs) ?: durationMs,
            createdAt = songObj?.optString("created_at")?.takeIf { it.isNotBlank() && it != "null" }
        )
        RoomSongResult.Ok(finalSong)
    }

    private fun executeStreamingPut(
        context: Context,
        uri: Uri,
        putUrl: String,
        putHeaders: Map<String, String>,
        contentLength: Long,
        onProgress: (Float) -> Unit
    ): Boolean {
        val contentTypeHeader = putHeaders.entries
            .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
            ?.value
        val mediaType = contentTypeHeader?.toMediaTypeOrNull()

        val body = object : RequestBody() {
            override fun contentType() = mediaType
            override fun contentLength(): Long = contentLength
            override fun writeTo(sink: BufferedSink) {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Cannot open input stream")
                input.use { stream ->
                    val buffer = ByteArray(UPLOAD_CHUNK_BYTES)
                    var totalWritten = 0L
                    var read: Int
                    while (stream.read(buffer).also { read = it } != -1) {
                        sink.write(buffer, 0, read)
                        totalWritten += read
                        if (contentLength > 0L) {
                            onProgress((totalWritten.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }
        }

        val reqBuilder = Request.Builder().url(putUrl).put(body)
        // Apply exact presigned headers; skip Content-Type duplication since RequestBody supplies it.
        putHeaders.forEach { (k, v) ->
            if (!k.equals("Content-Type", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }
        return try {
            r2UploadClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "R2 PUT HTTP ${resp.code}")
                }
                resp.isSuccessful
            }
        } catch (t: Throwable) {
            Log.w(TAG, "R2 PUT error: ${t.javaClass.simpleName}")
            false
        }
    }

    private suspend fun callRoomSong(
        context: Context,
        payload: JSONObject
    ): RoomSongResult<JSONObject> {
        return try {
            SupabaseSessionManager.ensureActiveSession(context)
            var bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: SupabaseSessionManager.getAccessToken(context)?.let { "Bearer $it" }
                ?: return RoomSongResult.Err("unauthorized", RoomSongLogic.mapRoomSongError("unauthorized"))

            val requestBody = payload.toString()
                .toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
            var resp = SupabaseClient.api.roomSong(
                auth = bearer,
                body = requestBody
            )
            if (resp.code() == 401) {
                val refreshed = SupabaseSessionManager.forceRefreshSession(context)
                if (!refreshed.isNullOrBlank()) {
                    bearer = "Bearer $refreshed"
                    resp = SupabaseClient.api.roomSong(auth = bearer, body = requestBody)
                }
            }

            val raw = if (resp.isSuccessful) {
                resp.body()?.string().orEmpty()
            } else {
                resp.errorBody()?.string().orEmpty()
            }
            val json = runCatching { JSONObject(raw) }.getOrNull()
            if (resp.isSuccessful && json != null && json.optBoolean("ok", true)) {
                RoomSongResult.Ok(json)
            } else {
                val errCode = json?.optString("error")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: if (resp.code() == 401) "unauthorized" else "http_${resp.code()}"
                Log.w(TAG, "room-song action=${payload.optString("action")} failed code=$errCode http=${resp.code()}")
                RoomSongResult.Err(errCode, RoomSongLogic.mapRoomSongError(errCode))
            }
        } catch (t: Throwable) {
            Log.w(TAG, "room-song action=${payload.optString("action")} error=${t.javaClass.simpleName}")
            RoomSongResult.Err("network_error", RoomSongLogic.mapRoomSongError("network_error"))
        }
    }

    private fun queryFileMeta(context: Context, uri: Uri): Pair<String?, Long> {
        var name: String? = null
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                    }
                }
        }
        if (size <= 0L) {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length > 0L) size = afd.length
                }
            }
        }
        return name to size
    }

    private fun extractDurationMs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }
}
