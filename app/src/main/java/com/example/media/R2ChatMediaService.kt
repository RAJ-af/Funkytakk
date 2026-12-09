package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class MediaMetadataAndThumb(
    val width: Int? = null,
    val height: Int? = null,
    val thumbnailBase64: String? = null
)

sealed class PresignResult {
    data class Success(
        val objectKey: String,
        val putUrl: String,
        val putHeaders: Map<String, String>,
        val cdnUrl: String,
        val expiresInSec: Long,
        val issuedAtMs: Long
    ) : PresignResult()

    object FallbackLegacy : PresignResult()
    data class RateLimited(val userMessage: String) : PresignResult()
    data class NotAllowed(val userMessage: String) : PresignResult()
    data class Error(val httpCode: Int, val reason: String) : PresignResult()
}

sealed class R2UploadOutcome {
    data class Uploaded(val objectKey: String, val cdnUrl: String) : R2UploadOutcome()
    object FallbackLegacy : R2UploadOutcome()
    data class RateLimited(val userMessage: String) : R2UploadOutcome()
    data class NotAllowed(val userMessage: String) : R2UploadOutcome()
    data class UploadFailed(val userMessage: String) : R2UploadOutcome()
}

sealed class CdnDownloadOutcome {
    data class Success(val bytes: ByteArray) : CdnDownloadOutcome()
    data class Expired(val reason: String) : CdnDownloadOutcome()
    data class Failed(val reason: String) : CdnDownloadOutcome()
}

enum class DeliveredAckResult {
    ACKED,
    TRANSIENT_FAILURE
}

/**
 * Known-length binary RequestBody so OkHttp always sends an exact `Content-Length` header
 * and never uses `Transfer-Encoding: chunked` when uploading to presigned R2 URLs.
 */
internal class KnownLengthBytesRequestBody(
    private val bytes: ByteArray,
    private val contentTypeValue: MediaType = "application/octet-stream".toMediaType()
) : RequestBody() {
    override fun contentType(): MediaType = contentTypeValue
    override fun contentLength(): Long = bytes.size.toLong()
    override fun writeTo(sink: BufferedSink) {
        sink.write(bytes)
    }
}

/**
 * Stage 3 Chat 1.1 Cloudflare R2 + CDN encrypted media client.
 *
 * Security & privacy invariants:
 * - Dedicated OkHttpClient with NO HttpLoggingInterceptor so bearer tokens, presigned query
 *   signatures, encryption keys, IVs, and plaintext never appear in logs.
 * - `PUT` to `put_url` always sets `Content-Length` == ciphertext byte size (no chunked encoding).
 * - Presigned link is refreshed if 10-minute expiry elapsed before/during upload.
 */
object R2ChatMediaService {
    private const val TAG = "R2ChatMediaService"
    internal const val MAX_THUMBNAIL_BASE64_BYTES = 2048
    internal const val MSG_RATE_LIMITED = "Too many uploads, try later"
    internal const val MSG_NOT_ALLOWED = "You can't send media to this chat"
    internal const val MSG_UPLOAD_FAILED = "Upload failed"
    private const val PRESIGN_EXPIRY_SAFETY_MARGIN_SEC = 30L

    // Dedicated client with NO logging interceptor to prevent leaking tokens or presigned signatures.
    internal val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            if (v < 16) hex.append('0')
            hex.append(v.toString(16))
        }
        return hex.toString()
    }

    fun verifyCiphertextSha256(bytes: ByteArray, expectedSha256: String): Boolean {
        val cleanExpected = expectedSha256.trim().lowercase()
        if (cleanExpected.length != 64) return false
        val actualHex = sha256Hex(bytes).lowercase()
        return MessageDigest.isEqual(
            actualHex.toByteArray(Charsets.UTF_8),
            cleanExpected.toByteArray(Charsets.UTF_8)
        )
    }

    fun extractMediaMetadataAndTinyThumbnail(
        rawBytes: ByteArray,
        messageType: String,
        localFilePath: String? = null
    ): MediaMetadataAndThumb {
        val type = messageType.lowercase()
        return when (type) {
            "image" -> extractImageMetadataAndThumb(rawBytes)
            "video" -> extractVideoMetadataAndThumb(localFilePath)
            else -> MediaMetadataAndThumb()
        }
    }

    private fun extractImageMetadataAndThumb(rawBytes: ByteArray): MediaMetadataAndThumb {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val width = bounds.outWidth.takeIf { it > 0 }
            val height = bounds.outHeight.takeIf { it > 0 }

            var sample = 1
            while ((bounds.outWidth / sample) > 128 || (bounds.outHeight / sample) > 128) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return@runCatching MediaMetadataAndThumb(width = width, height = height)

            val thumbB64 = try {
                encodeTinyThumbnailBase64(bmp)
            } finally {
                bmp.recycle()
            }
            MediaMetadataAndThumb(width = width, height = height, thumbnailBase64 = thumbB64)
        }.getOrDefault(MediaMetadataAndThumb())
    }

    private fun extractVideoMetadataAndThumb(localFilePath: String?): MediaMetadataAndThumb {
        val path = localFilePath?.removePrefix("file://")?.takeIf { it.isNotBlank() }
            ?: return MediaMetadataAndThumb()
        val file = File(path)
        if (!file.exists() || file.length() <= 0L) return MediaMetadataAndThumb()

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?.takeIf { it > 0 }
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?.takeIf { it > 0 }
            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            val thumbB64 = frame?.let { bmp ->
                try {
                    encodeTinyThumbnailBase64(bmp)
                } finally {
                    bmp.recycle()
                }
            }
            MediaMetadataAndThumb(width = w, height = h, thumbnailBase64 = thumbB64)
        } catch (_: Throwable) {
            MediaMetadataAndThumb()
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun encodeTinyThumbnailBase64(bitmap: Bitmap): String? {
        val maxDimensions = intArrayOf(64, 48, 32)
        val qualities = intArrayOf(55, 35, 22)
        for (maxDim in maxDimensions) {
            val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height)
                val tw = (bitmap.width * ratio).toInt().coerceAtLeast(1)
                val th = (bitmap.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, tw, th, true)
            } else {
                bitmap
            }
            try {
                for (q in qualities) {
                    val out = ByteArrayOutputStream()
                    if (scaled.compress(Bitmap.CompressFormat.JPEG, q, out)) {
                        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                        if (b64.toByteArray(Charsets.UTF_8).size <= MAX_THUMBNAIL_BASE64_BYTES) {
                            return b64
                        }
                    }
                }
            } finally {
                if (scaled !== bitmap) scaled.recycle()
            }
        }
        return null
    }

    internal fun parsePresignResponse(
        statusCode: Int,
        rawBody: String,
        nowMs: Long = System.currentTimeMillis()
    ): PresignResult {
        val trimmed = rawBody.trim()
        val json = if (trimmed.startsWith("{")) runCatching { JSONObject(trimmed) }.getOrNull() else null
        val errCode = json?.optString("error")?.trim().orEmpty()

        if (statusCode == 503 || errCode.equals("r2_not_configured", ignoreCase = true)) {
            return PresignResult.FallbackLegacy
        }
        if (statusCode == 429 ||
            errCode.equals("rate_limited", ignoreCase = true) ||
            errCode.equals("quota_exceeded", ignoreCase = true)
        ) {
            return PresignResult.RateLimited(MSG_RATE_LIMITED)
        }
        if (statusCode == 403 || errCode.equals("not_allowed", ignoreCase = true)) {
            return PresignResult.NotAllowed(MSG_NOT_ALLOWED)
        }
        if (statusCode !in 200..299 || json == null) {
            return PresignResult.Error(statusCode, errCode.ifBlank { "HTTP $statusCode" })
        }

        val ok = json.optBoolean("ok", false)
        val objectKey = json.optString("object_key").trim()
        val putUrl = json.optString("put_url").trim()
        val cdnUrl = json.optString("cdn_url").trim()
        val expiresIn = json.optLong("expires_in", 600L).coerceAtLeast(60L)
        if (!ok || objectKey.isBlank() || putUrl.isBlank() || cdnUrl.isBlank()) {
            return PresignResult.Error(statusCode, errCode.ifBlank { "Invalid presign payload" })
        }

        val headersMap = linkedMapOf<String, String>()
        val headersObj = json.optJSONObject("put_headers")
        if (headersObj != null) {
            headersObj.keys().forEach { key ->
                val value = headersObj.optString(key).trim()
                if (key.isNotBlank() && value.isNotBlank()) {
                    headersMap[key] = value
                }
            }
        }
        return PresignResult.Success(
            objectKey = objectKey,
            putUrl = putUrl,
            putHeaders = headersMap,
            cdnUrl = cdnUrl,
            expiresInSec = expiresIn,
            issuedAtMs = nowMs
        )
    }

    internal fun buildR2MediaDescriptorJson(
        cdnUrl: String,
        objectKey: String,
        keyBase64: String,
        ivBase64: String,
        ciphertextSize: Int,
        sha256Hex: String,
        mimeType: String,
        messageType: String,
        width: Int? = null,
        height: Int? = null,
        durationSeconds: Int? = null,
        thumbnailBase64: String? = null,
        caption: String? = null,
        fileName: String? = null
    ): String {
        return JSONObject().apply {
            put("kind", "media")
            put("url", cdnUrl)
            put("object_key", objectKey)
            put("key", keyBase64)
            put("iv", ivBase64)
            put("size", ciphertextSize)
            put("sha256", sha256Hex)
            put("mime", mimeType)
            put("message_type", messageType)
            if (width != null && width > 0) put("width", width)
            if (height != null && height > 0) put("height", height)
            if (durationSeconds != null && durationSeconds >= 0) put("duration", durationSeconds)
            if (!thumbnailBase64.isNullOrBlank() &&
                thumbnailBase64.toByteArray(Charsets.UTF_8).size <= MAX_THUMBNAIL_BASE64_BYTES
            ) {
                put("thumbnail", thumbnailBase64)
            }
            if (!fileName.isNullOrBlank()) put("file_name", fileName)
            if (!caption.isNullOrBlank()) put("caption", caption)
        }.toString()
    }

    suspend fun presignUpload(
        context: Context,
        recipientId: String,
        ciphertextSize: Int,
        client: OkHttpClient = httpClient,
        chatMediaEndpointUrl: String = "${SupabaseClient.baseUrl}functions/v1/chat-media"
    ): PresignResult = withContext(Dispatchers.IO) {
        val url = chatMediaEndpointUrl
        val bodyJson = JSONObject().apply {
            put("action", "presign")
            put("recipient_id", recipientId)
            put("size", ciphertextSize)
        }.toString()

        var attempt = 0
        while (attempt < 2) {
            val bearer = if (attempt > 0) {
                SupabaseSessionManager.forceRefreshSession(context)
                SupabaseSessionManager.getAuthenticatedBearerToken(context)
            } else {
                SupabaseSessionManager.ensureActiveSession(context)
                SupabaseSessionManager.getAuthenticatedBearerToken(context)
            }
            if (bearer.isNullOrBlank()) {
                return@withContext PresignResult.Error(401, "Not authenticated")
            }

            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Authorization", bearer)
                .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                .build()

            try {
                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (resp.code == 401 && attempt == 0) {
                        return@use
                    }
                    val parsed = parsePresignResponse(resp.code, raw)
                    if (parsed is PresignResult.Error) {
                        Log.w(TAG, "chat-media presign failed HTTP ${resp.code}: ${parsed.reason}")
                    }
                    return@withContext parsed
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: IOException) {
                Log.w(TAG, "chat-media presign IO error: ${e.javaClass.simpleName}")
                return@withContext PresignResult.Error(-1, "Network error")
            } catch (e: Exception) {
                Log.w(TAG, "chat-media presign error: ${e.javaClass.simpleName}")
                return@withContext PresignResult.Error(-1, e.javaClass.simpleName)
            }
            attempt++
        }
        PresignResult.Error(401, "HTTP 401")
    }

    private sealed class PutStepResult {
        object Success : PutStepResult()
        data class Forbidden(val bodySnippet: String, val likelyExpired: Boolean) : PutStepResult()
        data class Failed(val httpCode: Int, val reason: String) : PutStepResult()
    }

    internal fun buildR2PutRequest(
        putUrl: String,
        putHeaders: Map<String, String>,
        encryptedBytes: ByteArray
    ): Request {
        val body = KnownLengthBytesRequestBody(encryptedBytes)
        val builder = Request.Builder()
            .url(putUrl)
            .put(body)
        putHeaders.forEach { (k, v) ->
            if (!k.equals("Host", ignoreCase = true) &&
                !k.equals("Transfer-Encoding", ignoreCase = true) &&
                !k.equals("Content-Length", ignoreCase = true)
            ) {
                builder.header(k, v)
            }
        }
        builder.header("Content-Length", encryptedBytes.size.toString())
        builder.removeHeader("Transfer-Encoding")
        return builder.build()
    }

    private fun isPresignExpired(presign: PresignResult.Success, nowMs: Long = System.currentTimeMillis()): Boolean {
        val marginMs = PRESIGN_EXPIRY_SAFETY_MARGIN_SEC * 1000L
        val lifetimeMs = (presign.expiresInSec * 1000L - marginMs).coerceAtLeast(10_000L)
        return (nowMs - presign.issuedAtMs) >= lifetimeMs
    }

    private fun performPut(
        presign: PresignResult.Success,
        encryptedBytes: ByteArray,
        client: OkHttpClient
    ): PutStepResult {
        val req = buildR2PutRequest(presign.putUrl, presign.putHeaders, encryptedBytes)
        return try {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    PutStepResult.Success
                } else if (resp.code == 403) {
                    val bodyStr = runCatching { resp.body?.string().orEmpty() }.getOrDefault("").take(512)
                    Log.w(TAG, "R2 PUT returned HTTP 403: $bodyStr")
                    val likelyExpired = bodyStr.contains("expired", ignoreCase = true) ||
                        bodyStr.contains("RequestTimeTooSkewed", ignoreCase = true) ||
                        isPresignExpired(presign)
                    PutStepResult.Forbidden(bodyStr, likelyExpired)
                } else {
                    Log.w(TAG, "R2 PUT failed HTTP ${resp.code}")
                    PutStepResult.Failed(resp.code, "R2 PUT HTTP ${resp.code}")
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            Log.w(TAG, "R2 PUT IO error: ${e.javaClass.simpleName}")
            PutStepResult.Failed(-1, "Network error")
        } catch (e: Exception) {
            Log.w(TAG, "R2 PUT error: ${e.javaClass.simpleName}")
            PutStepResult.Failed(-1, e.javaClass.simpleName)
        }
    }

    suspend fun presignAndUpload(
        context: Context,
        recipientId: String,
        encryptedBytes: ByteArray,
        client: OkHttpClient = httpClient,
        chatMediaEndpointUrl: String = "${SupabaseClient.baseUrl}functions/v1/chat-media"
    ): R2UploadOutcome = withContext(Dispatchers.IO) {
        var presign = when (val initial = presignUpload(context, recipientId, encryptedBytes.size, client, chatMediaEndpointUrl)) {
            is PresignResult.Success -> initial
            PresignResult.FallbackLegacy -> return@withContext R2UploadOutcome.FallbackLegacy
            is PresignResult.RateLimited -> return@withContext R2UploadOutcome.RateLimited(initial.userMessage)
            is PresignResult.NotAllowed -> return@withContext R2UploadOutcome.NotAllowed(initial.userMessage)
            is PresignResult.Error -> return@withContext R2UploadOutcome.UploadFailed(MSG_UPLOAD_FAILED)
        }

        if (isPresignExpired(presign)) {
            presign = when (val refreshed = presignUpload(context, recipientId, encryptedBytes.size, client, chatMediaEndpointUrl)) {
                is PresignResult.Success -> refreshed
                PresignResult.FallbackLegacy -> return@withContext R2UploadOutcome.FallbackLegacy
                is PresignResult.RateLimited -> return@withContext R2UploadOutcome.RateLimited(refreshed.userMessage)
                is PresignResult.NotAllowed -> return@withContext R2UploadOutcome.NotAllowed(refreshed.userMessage)
                is PresignResult.Error -> return@withContext R2UploadOutcome.UploadFailed(MSG_UPLOAD_FAILED)
            }
        }

        when (val putRes = performPut(presign, encryptedBytes, client)) {
            PutStepResult.Success -> R2UploadOutcome.Uploaded(presign.objectKey, presign.cdnUrl)
            is PutStepResult.Forbidden -> {
                if (putRes.likelyExpired) {
                    val refreshed = presignUpload(context, recipientId, encryptedBytes.size, client, chatMediaEndpointUrl)
                    if (refreshed is PresignResult.Success) {
                        when (performPut(refreshed, encryptedBytes, client)) {
                            PutStepResult.Success ->
                                return@withContext R2UploadOutcome.Uploaded(refreshed.objectKey, refreshed.cdnUrl)
                            is PutStepResult.Forbidden, is PutStepResult.Failed ->
                                return@withContext R2UploadOutcome.UploadFailed(MSG_UPLOAD_FAILED)
                        }
                    } else if (refreshed is PresignResult.RateLimited) {
                        return@withContext R2UploadOutcome.RateLimited(refreshed.userMessage)
                    } else if (refreshed is PresignResult.NotAllowed) {
                        return@withContext R2UploadOutcome.NotAllowed(refreshed.userMessage)
                    }
                }
                R2UploadOutcome.UploadFailed(MSG_UPLOAD_FAILED)
            }
            is PutStepResult.Failed -> {
                if (putRes.httpCode in 400..499) {
                    R2UploadOutcome.UploadFailed(MSG_UPLOAD_FAILED)
                } else {
                    R2UploadOutcome.UploadFailed(putRes.reason)
                }
            }
        }
    }

    suspend fun downloadCiphertextFromCdn(
        cdnUrl: String,
        client: OkHttpClient = httpClient
    ): CdnDownloadOutcome = withContext(Dispatchers.IO) {
        if (!cdnUrl.startsWith("https://", ignoreCase = true) && !cdnUrl.startsWith("http://", ignoreCase = true)) {
            return@withContext CdnDownloadOutcome.Expired("Invalid media URL")
        }
        val req = Request.Builder()
            .url(cdnUrl)
            .get()
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val bytes = resp.body?.bytes()
                    if (bytes != null && bytes.isNotEmpty()) {
                        CdnDownloadOutcome.Success(bytes)
                    } else {
                        CdnDownloadOutcome.Expired("Empty media response")
                    }
                } else if (resp.code == 404 || resp.code == 410) {
                    CdnDownloadOutcome.Expired("HTTP ${resp.code}")
                } else {
                    CdnDownloadOutcome.Failed("HTTP ${resp.code}")
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            CdnDownloadOutcome.Failed("Network error")
        } catch (_: Exception) {
            CdnDownloadOutcome.Failed("Download failed")
        }
    }

    suspend fun markMediaDelivered(
        context: Context,
        objectKey: String,
        client: OkHttpClient = httpClient,
        chatMediaEndpointUrl: String = "${SupabaseClient.baseUrl}functions/v1/chat-media"
    ): DeliveredAckResult = withContext(Dispatchers.IO) {
        if (objectKey.isBlank()) return@withContext DeliveredAckResult.ACKED
        val url = chatMediaEndpointUrl
        val bodyJson = JSONObject().apply {
            put("action", "delivered")
            put("object_key", objectKey)
        }.toString()

        var attempt = 0
        while (attempt < 2) {
            val bearer = if (attempt > 0) {
                SupabaseSessionManager.forceRefreshSession(context)
                SupabaseSessionManager.getAuthenticatedBearerToken(context)
            } else {
                SupabaseSessionManager.ensureActiveSession(context)
                SupabaseSessionManager.getAuthenticatedBearerToken(context)
            }
            if (bearer.isNullOrBlank()) {
                return@withContext DeliveredAckResult.TRANSIENT_FAILURE
            }

            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Authorization", bearer)
                .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                .build()

            try {
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful || resp.code == 404) {
                        return@withContext DeliveredAckResult.ACKED
                    }
                    if (resp.code == 401 && attempt == 0) {
                        return@use
                    }
                    Log.w(TAG, "chat-media delivered returned HTTP ${resp.code}")
                    return@withContext DeliveredAckResult.TRANSIENT_FAILURE
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "chat-media delivered failed: ${e.javaClass.simpleName}")
                return@withContext DeliveredAckResult.TRANSIENT_FAILURE
            }
            attempt++
        }
        DeliveredAckResult.TRANSIENT_FAILURE
    }
}
