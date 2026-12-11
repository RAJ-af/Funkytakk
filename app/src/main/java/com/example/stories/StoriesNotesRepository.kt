package com.example.stories

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.example.BuildConfig
import com.example.R
import com.example.hub.GameHubRepository
import com.example.hub.HubAvailability
import com.example.hub.HubErrorMapper
import com.example.repository.BlockRepository
import com.google.firebase.crashlytics.FirebaseCrashlytics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

object StoriesNotesRepository {
    private const val TAG = "StoriesNotesRepo"
    private const val PREFS_NAME = "funky_stories_cache_prefs"
    private const val KEY_AUTHORS = "cached_authors_v1"
    private const val KEY_NOTES = "cached_notes_v1"
    private const val KEY_MEDIA_CONFIGURED = "cached_media_configured_v1"
    private const val MAX_CHUNK_UIDS = 300
    private const val MAX_IMAGE_BYTES = 500_000
    private const val MAX_VIDEO_MS = 15_500L
    private const val MAX_VIDEO_BYTES = 25L * 1024L * 1024L

    data class PendingStoryUpload(
        val kind: String,
        val mime: String,
        val key: String,
        val uploadUrl: String,
        val headers: Map<String, String>,
        val payloadBytes: ByteArray?,
        val tempFilePath: String?,
        val durationSec: Int?,
        val caption: String,
        val putSucceeded: Boolean = false
    )

    sealed interface StoryPostOutcome {
        data object Success : StoryPostOutcome
        data class Failure(
            val message: String,
            val canRetry: Boolean = false,
            val pendingUpload: PendingStoryUpload? = null
        ) : StoryPostOutcome
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Dedicated clean OkHttp client for presigned PUT URLs (must NOT add Authorization headers)
    private val presignedUploadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var initialized: Boolean = false

    @Volatile
    private var selfUid: String = ""

    @Volatile
    private var subscribedUids: Set<String> = emptySet()

    private val rawAuthors = MutableStateFlow<List<StoryAuthor>>(emptyList())
    private val rawNotes = MutableStateFlow<List<UserNote>>(emptyList())

    private val _authors = MutableStateFlow<List<StoryAuthor>>(emptyList())
    val authors: StateFlow<List<StoryAuthor>> = _authors.asStateFlow()

    private val _notes = MutableStateFlow<List<UserNote>>(emptyList())
    val notes: StateFlow<List<UserNote>> = _notes.asStateFlow()

    private val _mediaConfigured = MutableStateFlow(true)
    val mediaConfigured: StateFlow<Boolean> = _mediaConfigured.asStateFlow()

    private val _unreadReactionCount = MutableStateFlow(0)
    val unreadReactionCount: StateFlow<Int> = _unreadReactionCount.asStateFlow()

    private val _storyReactedNotices = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val storyReactedNotices: SharedFlow<String> = _storyReactedNotices.asSharedFlow()

    private var collectorsJob: Job? = null

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (initialized) return
        initialized = true
        loadCached(ctx)

        collectorsJob = scope.launch {
            launch {
                GameHubRepository.hubReadyEvents.collect {
                    syncSubscribedAndFeed()
                }
            }
            launch {
                GameHubRepository.feedUpdates.collect { (uid, _) ->
                    if (subscribedUids.isEmpty() || subscribedUids.contains(uid) || uid == selfUid) {
                        fetchSingleUserFeed(uid)
                    }
                }
            }
            launch {
                GameHubRepository.storyReactedEvents.collect { payload ->
                    val byObj = payload.optJSONObject("by")
                    val actorName = byObj?.optString("name")?.takeIf { it.isNotBlank() } ?: "Someone"
                    val emoji = payload.optString("emoji").ifBlank { "❤️" }
                    _unreadReactionCount.value = (_unreadReactionCount.value + 1).coerceAtMost(99)
                    val msg = appContext?.getString(R.string.story_reacted_toast_format, actorName, emoji)
                        ?: "$actorName reacted $emoji"
                    _storyReactedNotices.tryEmit(msg)
                }
            }
            launch {
                BlockRepository.blockedUserIds.collect {
                    recomputeVisibleFeeds()
                }
            }
        }
    }

    fun clearReactionBadge() {
        _unreadReactionCount.value = 0
    }

    fun clearOnSignOut() {
        selfUid = ""
        subscribedUids = emptySet()
        rawAuthors.value = emptyList()
        rawNotes.value = emptyList()
        _authors.value = emptyList()
        _notes.value = emptyList()
        _unreadReactionCount.value = 0
    }

    fun updateFollowingUids(currentUid: String, followedUids: Set<String>) {
        if (currentUid.isBlank() || currentUid == "guest") return
        selfUid = currentUid
        val nextSet = (followedUids + currentUid).filter { it.isNotBlank() }.toSet()
        if (nextSet == subscribedUids) return
        subscribedUids = nextSet
        if (GameHubRepository.availability.value == HubAvailability.Available) {
            scope.launch { syncSubscribedAndFeed() }
        }
    }

    suspend fun refreshFeed() {
        syncSubscribedAndFeed()
    }

    private suspend fun syncSubscribedAndFeed() {
        val uidsList = subscribedUids.toList().ifEmpty {
            if (selfUid.isNotBlank()) listOf(selfUid) else emptyList()
        }
        if (uidsList.isEmpty()) return
        if (GameHubRepository.availability.value != HubAvailability.Available) return

        val chunks = uidsList.chunked(MAX_CHUNK_UIDS)
        for (chunk in chunks) {
            val arr = JSONArray(chunk)
            GameHubRepository.emitAck("feed:subscribe", JSONObject().put("uids", arr))
            val ack = GameHubRepository.emitAck("feed:get", JSONObject().put("uids", arr))
            if (ack.ok && ack.data != null) {
                mergeFeedPayload(ack.data, requestedUids = chunk.toSet())
            }
        }
    }

    private suspend fun fetchSingleUserFeed(uid: String) {
        if (uid.isBlank()) return
        if (GameHubRepository.availability.value != HubAvailability.Available) return
        val ack = GameHubRepository.emitAck(
            "feed:get",
            JSONObject().put("uids", JSONArray(listOf(uid)))
        )
        if (ack.ok && ack.data != null) {
            mergeFeedPayload(ack.data, requestedUids = setOf(uid))
        }
    }

    private fun mergeFeedPayload(data: JSONObject, requestedUids: Set<String>) {
        val incomingAuthors = StoriesParsers.parseAuthorsArray(data.optJSONArray("stories"))
        val incomingNotes = StoriesParsers.parseNotesArray(data.optJSONArray("notes"))

        val updatedAuthors = rawAuthors.value
            .filterNot { requestedUids.contains(it.uid) }
            .plus(incomingAuthors)
            .distinctBy { it.uid }
        val updatedNotes = rawNotes.value
            .filterNot { requestedUids.contains(it.uid) }
            .plus(incomingNotes)
            .distinctBy { it.uid }

        rawAuthors.value = updatedAuthors
        rawNotes.value = updatedNotes
        recomputeVisibleFeeds()
        saveCached()
    }

    private fun recomputeVisibleFeeds() {
        val now = GameHubRepository.currentServerNowMs()
        val blocked = BlockRepository.blockedUserIds.value

        val filteredAuthors = rawAuthors.value
            .filterNot { blocked.contains(it.uid) }
            .mapNotNull { author ->
                val activeItems = author.items
                    .filter { it.expMs <= 0L || it.expMs > now }
                    .sortedBy { it.tsMs }
                if (activeItems.isEmpty()) {
                    null
                } else {
                    val allSeen = activeItems.all { it.seen }
                    author.copy(
                        items = activeItems,
                        allSeen = allSeen,
                        latestMs = activeItems.maxOf { it.tsMs }
                    )
                }
            }
            .sortedWith(
                compareBy<StoryAuthor> { it.uid != selfUid }
                    .thenBy { it.allSeen }
                    .thenByDescending { it.latestMs }
            )

        val filteredNotes = rawNotes.value
            .filterNot { blocked.contains(it.uid) }
            .filter { it.expMs <= 0L || it.expMs > now }
            .sortedWith(
                compareBy<UserNote> { it.uid != selfUid }
                    .thenByDescending { it.tsMs }
            )

        _authors.value = filteredAuthors
        _notes.value = filteredNotes
    }

    // -----------------------------------------------------------------------
    // Notes API
    // -----------------------------------------------------------------------

    suspend fun setNote(text: String, emoji: String): Result<Unit> {
        val cleanText = text.trim().take(60)
        val cleanEmoji = emoji.trim()
        if (cleanText.isEmpty() && cleanEmoji.isEmpty()) {
            return Result.failure(IllegalArgumentException("empty"))
        }
        val payload = JSONObject()
            .put("text", cleanText)
            .put("emoji", cleanEmoji)
        val ack = GameHubRepository.emitAck("note:set", payload)
        if (!ack.ok) {
            return Result.failure(IllegalStateException(mapAckFailure(ack.error)))
        }
        if (selfUid.isNotBlank()) {
            val now = GameHubRepository.currentServerNowMs()
            val existing = rawNotes.value.firstOrNull { it.uid == selfUid }
            val optimistic = UserNote(
                uid = selfUid,
                name = existing?.name ?: "You",
                avatar = existing?.avatar,
                text = cleanText,
                emoji = cleanEmoji,
                tsMs = now,
                expMs = now + 24L * 60L * 60L * 1000L
            )
            rawNotes.value = rawNotes.value.filterNot { it.uid == selfUid } + optimistic
            recomputeVisibleFeeds()
            saveCached()
            fetchSingleUserFeed(selfUid)
        }
        return Result.success(Unit)
    }

    suspend fun clearNote(): Result<Unit> {
        val ack = GameHubRepository.emitAck("note:clear", JSONObject())
        if (!ack.ok) {
            return Result.failure(IllegalStateException(mapAckFailure(ack.error)))
        }
        rawNotes.value = rawNotes.value.filterNot { it.uid == selfUid }
        recomputeVisibleFeeds()
        saveCached()
        return Result.success(Unit)
    }

    // -----------------------------------------------------------------------
    // Stories API
    // -----------------------------------------------------------------------

    suspend fun postTextStory(text: String, bgIndex: Int): Result<Unit> {
        val cleanText = text.trim().take(200)
        if (cleanText.isEmpty()) {
            return Result.failure(IllegalArgumentException("empty"))
        }
        val payload = JSONObject()
            .put("type", "text")
            .put("text", cleanText)
            .put("bg", bgIndex.coerceIn(0, STORY_GRADIENT_PRESETS.lastIndex))
        val ack = GameHubRepository.emitAck("story:post", payload)
        if (!ack.ok) {
            return Result.failure(IllegalStateException(mapAckFailure(ack.error)))
        }
        if (selfUid.isNotBlank()) {
            fetchSingleUserFeed(selfUid)
        }
        return Result.success(Unit)
    }

    suspend fun postMediaStory(
        context: Context,
        uri: Uri,
        isVideo: Boolean,
        caption: String,
        retryFrom: PendingStoryUpload? = null,
        onProgress: (Float) -> Unit = {}
    ): StoryPostOutcome = withContext(Dispatchers.IO) {
        val ctx = context.applicationContext
        val cleanCaption = caption.trim().take(140)
        var tempUploadFile: File? = retryFrom?.tempFilePath?.let { File(it) }?.takeIf { it.exists() }
        var keepTempForRetry = false

        try {
            onProgress(0.05f)
            val currentPending: PendingStoryUpload = if (retryFrom != null) {
                retryFrom.copy(caption = cleanCaption)
            } else {
                val mime: String
                val kind: String
                val uploadSizeBytes: Long
                var durationSec: Int? = null
                var imageBytes: ByteArray? = null

                if (isVideo) {
                    kind = "video"
                    mime = "video/mp4"
                    val prepared = prepareStoryVideoFile(ctx, uri)
                    if (prepared.isFailure) {
                        val msg = prepared.exceptionOrNull()?.message
                            ?: ctx.getString(R.string.story_upload_failed)
                        return@withContext StoryPostOutcome.Failure(message = msg, canRetry = false)
                    }
                    val (file, dur) = prepared.getOrThrow()
                    tempUploadFile = file
                    uploadSizeBytes = file.length()
                    durationSec = dur
                } else {
                    kind = "image"
                    mime = "image/jpeg"
                    val bytes = compressStoryImage(ctx, uri)
                        ?: return@withContext StoryPostOutcome.Failure(
                            message = ctx.getString(R.string.story_upload_failed),
                            canRetry = false
                        )
                    imageBytes = bytes
                    uploadSizeBytes = bytes.size.toLong()
                }

                onProgress(0.12f)

                // 1. Ask hub for presigned PUT URL
                val urlAck = GameHubRepository.emitAck(
                    "story:upload_url",
                    JSONObject()
                        .put("kind", kind)
                        .put("mime", mime)
                        .put("size", uploadSizeBytes)
                )
                if (!urlAck.ok || urlAck.data == null) {
                    if (urlAck.error?.equals("media_not_configured", ignoreCase = true) == true) {
                        _mediaConfigured.value = false
                        saveCached()
                    }
                    val err = urlAck.error.orEmpty()
                    val nonRetryable = err.equals("media_not_configured", true) ||
                        err.equals("too_large", true) ||
                        err.equals("too_many", true) ||
                        err.equals("daily_limit", true)
                    return@withContext StoryPostOutcome.Failure(
                        message = mapAckFailure(urlAck.error),
                        canRetry = !nonRetryable
                    )
                }

                val uploadUrl = urlAck.data.optString("url")
                val key = urlAck.data.optString("key")
                val headersObj = urlAck.data.optJSONObject("headers")
                if (uploadUrl.isBlank() || key.isBlank()) {
                    return@withContext StoryPostOutcome.Failure(
                        message = ctx.getString(R.string.story_upload_failed),
                        canRetry = true
                    )
                }

                val headersMap = linkedMapOf<String, String>()
                if (headersObj != null) {
                    val keys = headersObj.keys()
                    while (keys.hasNext()) {
                        val hName = keys.next()
                        val hVal = headersObj.optString(hName)
                        if (hName.isNotBlank() && hVal.isNotBlank() && !hName.equals("Authorization", ignoreCase = true)) {
                            headersMap[hName] = hVal
                        }
                    }
                }

                PendingStoryUpload(
                    kind = kind,
                    mime = mime,
                    key = key,
                    uploadUrl = uploadUrl,
                    headers = headersMap,
                    payloadBytes = imageBytes,
                    tempFilePath = tempUploadFile?.absolutePath,
                    durationSec = durationSec,
                    caption = cleanCaption,
                    putSucceeded = false
                )
            }

            // 2. HTTP PUT directly to presigned URL using returned headers (fallback to mime Content-Type)
            var putDone = currentPending.putSucceeded
            if (!putDone) {
                val mediaType = currentPending.mime.toMediaTypeOrNull()
                val body = CountingStoryRequestBody(
                    mediaType = mediaType,
                    file = tempUploadFile,
                    bytes = currentPending.payloadBytes,
                    onFraction = { frac ->
                        onProgress((0.15f + 0.72f * frac).coerceIn(0.15f, 0.87f))
                    }
                )

                val reqBuilder = Request.Builder()
                    .url(currentPending.uploadUrl)
                    .put(body)
                var hasContentType = false
                currentPending.headers.forEach { (hName, hVal) ->
                    if (hName.equals("Content-Type", ignoreCase = true)) {
                        hasContentType = true
                    }
                    reqBuilder.header(hName, hVal)
                }
                if (!hasContentType) {
                    reqBuilder.header("Content-Type", currentPending.mime)
                }

                val putResp = presignedUploadClient.newCall(reqBuilder.build()).execute()
                val putCode = putResp.code
                val putOk = putResp.isSuccessful || putCode in 200..299
                putResp.close()
                if (!putOk) {
                    logNonFatal("Story presigned PUT HTTP $putCode")
                    keepTempForRetry = tempUploadFile != null
                    return@withContext StoryPostOutcome.Failure(
                        message = ctx.getString(R.string.story_upload_failed),
                        canRetry = true,
                        pendingUpload = currentPending.copy(putSucceeded = false)
                    )
                }
                putDone = true
            }

            onProgress(0.90f)

            // 3. Notify hub to register story
            val postPayload = JSONObject()
                .put("type", currentPending.kind)
                .put("key", currentPending.key)
                .put("mime", currentPending.mime)
            if (currentPending.durationSec != null) postPayload.put("dur", currentPending.durationSec)
            if (cleanCaption.isNotEmpty()) postPayload.put("caption", cleanCaption)

            val postAck = GameHubRepository.emitAck("story:post", postPayload)
            if (!postAck.ok) {
                val err = postAck.error.orEmpty()
                val nonRetryable = err.equals("too_many", true) ||
                    err.equals("daily_limit", true) ||
                    err.equals("too_large", true)
                keepTempForRetry = !nonRetryable && tempUploadFile != null
                return@withContext StoryPostOutcome.Failure(
                    message = mapAckFailure(postAck.error),
                    canRetry = !nonRetryable,
                    pendingUpload = if (nonRetryable) null else currentPending.copy(putSucceeded = putDone)
                )
            }

            onProgress(1f)
            if (selfUid.isNotBlank()) {
                fetchSingleUserFeed(selfUid)
            }
            StoryPostOutcome.Success
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            logNonFatal("postMediaStory failed", t)
            keepTempForRetry = retryFrom != null && tempUploadFile != null
            StoryPostOutcome.Failure(
                message = ctx.getString(R.string.story_upload_failed),
                canRetry = retryFrom != null,
                pendingUpload = retryFrom
            )
        } finally {
            if (!keepTempForRetry) {
                tempUploadFile?.delete()
            }
        }
    }

    private class CountingStoryRequestBody(
        private val mediaType: MediaType?,
        private val file: File?,
        private val bytes: ByteArray?,
        private val onFraction: (Float) -> Unit
    ) : RequestBody() {
        override fun contentType(): MediaType? = mediaType

        override fun contentLength(): Long = file?.length() ?: (bytes?.size?.toLong() ?: 0L)

        override fun writeTo(sink: BufferedSink) {
            val total = contentLength().coerceAtLeast(1L)
            val buffer = ByteArray(8192)
            var uploaded = 0L
            var lastReported = -1f
            if (file != null) {
                file.inputStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        sink.write(buffer, 0, read)
                        uploaded += read
                        val frac = (uploaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        if (frac - lastReported >= 0.02f || frac >= 1f) {
                            lastReported = frac
                            onFraction(frac)
                        }
                    }
                }
            } else {
                val arr = bytes ?: ByteArray(0)
                var offset = 0
                while (offset < arr.size) {
                    val count = minOf(buffer.size, arr.size - offset)
                    sink.write(arr, offset, count)
                    offset += count
                    uploaded += count
                    val frac = (uploaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    if (frac - lastReported >= 0.02f || frac >= 1f) {
                        lastReported = frac
                        onFraction(frac)
                    }
                }
            }
        }
    }

    suspend fun markViewed(authorUid: String, storyId: String) {
        if (authorUid.isBlank() || storyId.isBlank()) return
        // Optimistic update locally so ring clears cleanly
        rawAuthors.value = rawAuthors.value.map { author ->
            if (author.uid != authorUid) author
            else {
                val updatedItems = author.items.map { item ->
                    if (item.id == storyId) item.copy(seen = true) else item
                }
                author.copy(items = updatedItems, allSeen = updatedItems.all { it.seen })
            }
        }
        recomputeVisibleFeeds()
        saveCached()

        GameHubRepository.emitAck(
            "story:view",
            JSONObject().put("uid", authorUid).put("id", storyId)
        )
    }

    suspend fun reactToStory(authorUid: String, storyId: String, emoji: String): Result<Unit> {
        val ack = GameHubRepository.emitAck(
            "story:react",
            JSONObject()
                .put("uid", authorUid)
                .put("id", storyId)
                .put("emoji", emoji)
        )
        if (!ack.ok) {
            return Result.failure(IllegalStateException(mapAckFailure(ack.error)))
        }
        rawAuthors.value = rawAuthors.value.map { author ->
            if (author.uid != authorUid) author
            else {
                val updatedItems = author.items.map { item ->
                    if (item.id == storyId) {
                        val nextMine = if (item.mine == emoji) null else emoji
                        item.copy(mine = nextMine)
                    } else item
                }
                author.copy(items = updatedItems)
            }
        }
        recomputeVisibleFeeds()
        return Result.success(Unit)
    }

    suspend fun fetchViewers(storyId: String): Result<List<StoryViewerEntry>> {
        val ack = GameHubRepository.emitAck("story:viewers", JSONObject().put("id", storyId))
        if (!ack.ok || ack.data == null) {
            return Result.failure(IllegalStateException(mapAckFailure(ack.error)))
        }
        val viewers = StoriesParsers.parseViewersArray(ack.data.optJSONArray("viewers"))
        return Result.success(viewers)
    }

    suspend fun deleteStory(storyId: String): Result<Unit> {
        val ack = GameHubRepository.emitAck("story:delete", JSONObject().put("id", storyId))
        if (!ack.ok) {
            return Result.failure(IllegalStateException(mapAckFailure(ack.error)))
        }
        rawAuthors.value = rawAuthors.value.mapNotNull { author ->
            if (author.uid != selfUid) author
            else {
                val remaining = author.items.filterNot { it.id == storyId }
                if (remaining.isEmpty()) null else author.copy(items = remaining)
            }
        }
        recomputeVisibleFeeds()
        saveCached()
        return Result.success(Unit)
    }

    // -----------------------------------------------------------------------
    // Media helpers
    // -----------------------------------------------------------------------

    private fun compressStoryImage(context: Context, uri: Uri): ByteArray? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val origW = bounds.outWidth
            val origH = bounds.outHeight
            if (origW <= 0 || origH <= 0) return null

            var sampleSize = 1
            val maxEdge = maxOf(origW, origH)
            while (maxEdge / sampleSize > 2160) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            var bitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            // Apply EXIF rotation cleanly if needed
            val rotationDeg = context.contentResolver.openInputStream(uri)?.use { ins ->
                runCatching {
                    val exif = ExifInterface(ins)
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                }.getOrDefault(0f)
            } ?: 0f

            if (rotationDeg != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDeg) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated !== bitmap) bitmap.recycle()
                bitmap = rotated
            }

            val curMax = maxOf(bitmap.width, bitmap.height)
            if (curMax > 1080) {
                val scale = 1080f / curMax.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== bitmap) bitmap.recycle()
                bitmap = scaled
            }

            var quality = 80
            var bytes: ByteArray
            while (true) {
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                bytes = out.toByteArray()
                if (bytes.size <= MAX_IMAGE_BYTES || quality <= 50) break
                quality -= 10
            }
            bitmap.recycle()
            bytes
        } catch (t: Throwable) {
            logNonFatal("compressStoryImage failed", t)
            null
        }
    }

    private suspend fun prepareStoryVideoFile(
        context: Context,
        uri: Uri
    ): Result<Pair<File, Int>> {
        val tempDir = File(context.cacheDir, "story_upload").apply { mkdirs() }
        val outFile = File(tempDir, "story_${System.currentTimeMillis()}.mp4")
        val retriever = MediaMetadataRetriever()
        var durMs = 0L
        var videoHeight = 0
        try {
            retriever.setDataSource(context, uri)
            durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            videoHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        } catch (_: Throwable) {
        } finally {
            runCatching { retriever.release() }
        }

        if (durMs > MAX_VIDEO_MS) {
            return Result.failure(IllegalStateException(context.getString(R.string.story_video_too_long)))
        }
        val durSec = ((durMs + 500L) / 1000L).toInt().coerceIn(1, 15)

        // Attempt 720p H.264/AAC compression if >720p or large, otherwise copy and verify size
        val rawCopy = File(tempDir, "story_raw_${System.currentTimeMillis()}.mp4")
        val rawOk = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    rawCopy.outputStream().use { output -> input.copyTo(output) }
                    true
                } ?: false
            }.getOrDefault(false)
        }

        val needsTranscode = !rawOk || videoHeight > 720 || rawCopy.length() > MAX_VIDEO_BYTES
        if (!needsTranscode && rawCopy.exists() && rawCopy.length() in 1L..MAX_VIDEO_BYTES) {
            return Result.success(rawCopy to durSec)
        }

        val transcodeRes = runTransformer720p(context, uri, outFile)
        if (transcodeRes.isSuccess && outFile.exists() && outFile.length() > 0L) {
            rawCopy.delete()
            if (outFile.length() > MAX_VIDEO_BYTES) {
                outFile.delete()
                return Result.failure(IllegalStateException(context.getString(R.string.story_video_too_large)))
            }
            return Result.success(outFile to durSec)
        }

        outFile.delete()
        if (rawCopy.exists() && rawCopy.length() in 1L..MAX_VIDEO_BYTES) {
            return Result.success(rawCopy to durSec)
        }
        rawCopy.delete()
        return Result.failure(IllegalStateException(context.getString(R.string.story_video_too_large)))
    }

    private suspend fun runTransformer720p(
        context: Context,
        inputUri: Uri,
        outputFile: File
    ): Result<Unit> = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { cont ->
            var transformer: Transformer? = null
            try {
                val editedItem = EditedMediaItem.Builder(MediaItem.fromUri(inputUri))
                    .setEffects(
                        Effects(
                            emptyList(),
                            listOf(Presentation.createForHeight(720))
                        )
                    )
                    .build()

                transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resume(Result.success(Unit))
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            if (cont.isActive) cont.resume(Result.failure(exportException))
                        }
                    })
                    .build()

                cont.invokeOnCancellation {
                    runCatching { transformer.cancel() }
                    outputFile.delete()
                }

                transformer.start(editedItem, outputFile.absolutePath)
            } catch (t: Throwable) {
                if (cont.isActive) cont.resume(Result.failure(t))
            }
        }
    }

    private fun mapAckFailure(rawError: String?): String {
        val ctx = appContext
        val mapped = if (ctx != null) HubErrorMapper.mapAckError(ctx, rawError) else null
        return mapped ?: ctx?.getString(R.string.story_upload_failed) ?: "Could not upload story right now"
    }

    private fun saveCached() {
        val ctx = appContext ?: return
        runCatching {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val authorsJson = JSONArray().apply {
                rawAuthors.value.forEach { put(StoriesParsers.authorToJson(it)) }
            }
            val notesJson = JSONArray().apply {
                rawNotes.value.forEach { put(StoriesParsers.noteToJson(it)) }
            }
            prefs.edit()
                .putString(KEY_AUTHORS, authorsJson.toString())
                .putString(KEY_NOTES, notesJson.toString())
                .putBoolean(KEY_MEDIA_CONFIGURED, _mediaConfigured.value)
                .apply()
        }
    }

    private fun loadCached(ctx: Context) {
        runCatching {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _mediaConfigured.value = prefs.getBoolean(KEY_MEDIA_CONFIGURED, true)
            val authorsRaw = prefs.getString(KEY_AUTHORS, null)
            val notesRaw = prefs.getString(KEY_NOTES, null)
            if (!authorsRaw.isNullOrBlank()) {
                rawAuthors.value = StoriesParsers.parseAuthorsArray(JSONArray(authorsRaw))
            }
            if (!notesRaw.isNullOrBlank()) {
                rawNotes.value = StoriesParsers.parseNotesArray(JSONArray(notesRaw))
            }
            recomputeVisibleFeeds()
        }
    }

    private fun logNonFatal(message: String, t: Throwable? = null) {
        if (BuildConfig.DEBUG) {
            Log.w(TAG, message, t)
        }
        runCatching {
            val crash = FirebaseCrashlytics.getInstance()
            crash.log("[$TAG] $message")
            if (t != null) crash.recordException(t)
        }
    }
}
