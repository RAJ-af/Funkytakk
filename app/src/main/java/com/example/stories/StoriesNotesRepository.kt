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
import com.example.hub.HubClient
import com.example.hub.HubErrorMapper
import com.example.hub.HubState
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class PendingNoteOutbox(
    val uid: String,
    val text: String,
    val emoji: String,
    val createdAtMs: Long,
    val isClear: Boolean = false
)

data class PendingTextStoryOutbox(
    val localId: String,
    val uid: String,
    val text: String,
    val bgIndex: Int,
    val createdAtMs: Long
)

/**
 * Pure-Kotlin helper for persistent outbox expiry & JSON serialization (unit-testable on JVM).
 */
object StoriesOutboxLogic {
    const val OUTBOX_TTL_MS = 24L * 60L * 60L * 1000L

    fun pruneExpiredNotes(list: List<PendingNoteOutbox>, nowMs: Long): List<PendingNoteOutbox> =
        list.filter { it.createdAtMs > 0L && (nowMs - it.createdAtMs) < OUTBOX_TTL_MS }

    fun pruneExpiredStories(list: List<PendingTextStoryOutbox>, nowMs: Long): List<PendingTextStoryOutbox> =
        list.filter { it.createdAtMs > 0L && (nowMs - it.createdAtMs) < OUTBOX_TTL_MS }

    fun notesToJson(list: List<PendingNoteOutbox>): JSONArray = JSONArray().apply {
        list.forEach { n ->
            put(
                JSONObject()
                    .put("uid", n.uid)
                    .put("text", n.text)
                    .put("emoji", n.emoji)
                    .put("createdAtMs", n.createdAtMs)
                    .put("isClear", n.isClear)
            )
        }
    }

    fun notesFromJson(arr: JSONArray?): List<PendingNoteOutbox> {
        if (arr == null) return emptyList()
        val out = mutableListOf<PendingNoteOutbox>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val uid = o.optString("uid")
            val created = o.optLong("createdAtMs", 0L)
            if (created <= 0L) continue
            out.add(
                PendingNoteOutbox(
                    uid = uid,
                    text = o.optString("text"),
                    emoji = o.optString("emoji"),
                    createdAtMs = created,
                    isClear = o.optBoolean("isClear", false)
                )
            )
        }
        return out
    }

    fun storiesToJson(list: List<PendingTextStoryOutbox>): JSONArray = JSONArray().apply {
        list.forEach { s ->
            put(
                JSONObject()
                    .put("localId", s.localId)
                    .put("uid", s.uid)
                    .put("text", s.text)
                    .put("bgIndex", s.bgIndex)
                    .put("createdAtMs", s.createdAtMs)
            )
        }
    }

    fun storiesFromJson(arr: JSONArray?): List<PendingTextStoryOutbox> {
        if (arr == null) return emptyList()
        val out = mutableListOf<PendingTextStoryOutbox>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val localId = o.optString("localId")
            val text = o.optString("text")
            val created = o.optLong("createdAtMs", 0L)
            if (localId.isBlank() || text.isBlank() || created <= 0L) continue
            out.add(
                PendingTextStoryOutbox(
                    localId = localId,
                    uid = o.optString("uid"),
                    text = text,
                    bgIndex = o.optInt("bgIndex", 0),
                    createdAtMs = created
                )
            )
        }
        return out
    }

    fun isTransientFailureCode(code: String?): Boolean {
        val c = code?.trim()?.lowercase().orEmpty()
        return c == "offline" || c == "timeout" || c == "legacy" || c.isEmpty()
    }
}

object StoriesNotesRepository {
    private const val TAG = "StoriesNotesRepo"
    private const val PREFS_NAME = "funky_stories_cache_prefs"
    private const val KEY_AUTHORS = "cached_authors_v1"
    private const val KEY_NOTES = "cached_notes_v1"
    private const val KEY_MEDIA_CONFIGURED = "cached_media_configured_v1"
    private const val KEY_OUTBOX_NOTES = "outbox_notes_v1"
    private const val KEY_OUTBOX_STORIES = "outbox_stories_v1"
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

    sealed interface OptimisticPostOutcome {
        data object PostedNow : OptimisticPostOutcome
        data object QueuedOffline : OptimisticPostOutcome
        data class Failure(val message: String) : OptimisticPostOutcome
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val outboxMutex = Mutex()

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
    private var selfDisplayName: String = "You"

    @Volatile
    private var selfAvatarUrl: String? = null

    @Volatile
    private var subscribedUids: Set<String> = emptySet()

    private val rawAuthors = MutableStateFlow<List<StoryAuthor>>(emptyList())
    private val rawNotes = MutableStateFlow<List<UserNote>>(emptyList())

    private val outboxNotes = MutableStateFlow<List<PendingNoteOutbox>>(emptyList())
    private val outboxStories = MutableStateFlow<List<PendingTextStoryOutbox>>(emptyList())

    private val _authors = MutableStateFlow<List<StoryAuthor>>(emptyList())
    val authors: StateFlow<List<StoryAuthor>> = _authors.asStateFlow()

    private val _notes = MutableStateFlow<List<UserNote>>(emptyList())
    val notes: StateFlow<List<UserNote>> = _notes.asStateFlow()

    private val _hasPendingOutbox = MutableStateFlow(false)
    val hasPendingOutbox: StateFlow<Boolean> = _hasPendingOutbox.asStateFlow()

    private val _hasPendingNoteOutbox = MutableStateFlow(false)
    val hasPendingNoteOutbox: StateFlow<Boolean> = _hasPendingNoteOutbox.asStateFlow()

    private val _hasPendingStoryOutbox = MutableStateFlow(false)
    val hasPendingStoryOutbox: StateFlow<Boolean> = _hasPendingStoryOutbox.asStateFlow()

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
                HubClient.readyEvents.collect {
                    flushOutbox()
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

    fun updateSelfProfileMeta(uid: String, name: String?, avatar: String?) {
        if (uid.isNotBlank() && uid != "guest") {
            selfUid = uid
        }
        if (!name.isNullOrBlank()) selfDisplayName = name
        if (!avatar.isNullOrBlank()) selfAvatarUrl = avatar
    }

    fun clearReactionBadge() {
        _unreadReactionCount.value = 0
    }

    fun clearOnSignOut() {
        selfUid = ""
        subscribedUids = emptySet()
        rawAuthors.value = emptyList()
        rawNotes.value = emptyList()
        outboxNotes.value = emptyList()
        outboxStories.value = emptyList()
        _authors.value = emptyList()
        _notes.value = emptyList()
        _unreadReactionCount.value = 0
        updateOutboxFlags()
        saveOutbox()
    }

    fun updateFollowingUids(currentUid: String, followedUids: Set<String>) {
        if (currentUid.isBlank() || currentUid == "guest") return
        selfUid = currentUid
        val nextSet = (followedUids + currentUid).filter { it.isNotBlank() }.toSet()
        if (nextSet == subscribedUids) return
        subscribedUids = nextSet
        recomputeVisibleFeeds()
        if (HubClient.state.value is HubState.Ready) {
            scope.launch {
                flushOutbox()
                syncSubscribedAndFeed()
            }
        }
    }

    suspend fun refreshFeed() {
        flushOutbox()
        syncSubscribedAndFeed()
    }

    private suspend fun syncSubscribedAndFeed() {
        val uidsList = subscribedUids.toList().ifEmpty {
            if (selfUid.isNotBlank()) listOf(selfUid) else emptyList()
        }
        if (uidsList.isEmpty()) return
        if (HubClient.state.value !is HubState.Ready) return
        if (!HubClient.hasFeature("stories") && !HubClient.hasFeature("notes")) return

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
        if (HubClient.state.value !is HubState.Ready) return
        if (!HubClient.hasFeature("stories") && !HubClient.hasFeature("notes")) return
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
        val now = System.currentTimeMillis()
        val serverNow = GameHubRepository.currentServerNowMs()
        val blocked = BlockRepository.blockedUserIds.value

        val validOutboxNotes = StoriesOutboxLogic.pruneExpiredNotes(outboxNotes.value, now)
        val validOutboxStories = StoriesOutboxLogic.pruneExpiredStories(outboxStories.value, now)
        if (validOutboxNotes.size != outboxNotes.value.size || validOutboxStories.size != outboxStories.value.size) {
            outboxNotes.value = validOutboxNotes
            outboxStories.value = validOutboxStories
            saveOutbox()
        }
        updateOutboxFlags()

        // Merge pending text stories into self author optimistically
        val baseAuthors = rawAuthors.value.toMutableList()
        if (selfUid.isNotBlank() && validOutboxStories.isNotEmpty()) {
            val myOutbox = validOutboxStories.filter { it.uid.isBlank() || it.uid == selfUid }
            if (myOutbox.isNotEmpty()) {
                val existingIdx = baseAuthors.indexOfFirst { it.uid == selfUid }
                val pendingItems = myOutbox.map { s ->
                    StoryItem(
                        id = s.localId,
                        type = "text",
                        text = s.text,
                        bg = s.bgIndex,
                        tsMs = s.createdAtMs,
                        expMs = s.createdAtMs + StoriesOutboxLogic.OUTBOX_TTL_MS,
                        seen = false
                    )
                }
                if (existingIdx >= 0) {
                    val cur = baseAuthors[existingIdx]
                    val mergedItems = (cur.items.filterNot { item -> myOutbox.any { it.localId == item.id } } + pendingItems)
                    baseAuthors[existingIdx] = cur.copy(items = mergedItems)
                } else {
                    baseAuthors.add(
                        0,
                        StoryAuthor(
                            uid = selfUid,
                            name = selfDisplayName,
                            avatar = selfAvatarUrl,
                            items = pendingItems,
                            allSeen = false,
                            latestMs = pendingItems.maxOf { it.tsMs }
                        )
                    )
                }
            }
        }

        val filteredAuthors = baseAuthors
            .filterNot { blocked.contains(it.uid) }
            .mapNotNull { author ->
                val activeItems = author.items
                    .filter { it.expMs <= 0L || it.expMs > serverNow || it.id.startsWith("outbox_") }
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

        // Merge pending note into self note optimistically
        val baseNotes = rawNotes.value.toMutableList()
        val myPendingNote = validOutboxNotes.lastOrNull { it.uid.isBlank() || it.uid == selfUid }
        if (selfUid.isNotBlank() && myPendingNote != null) {
            baseNotes.removeAll { it.uid == selfUid }
            if (!myPendingNote.isClear) {
                baseNotes.add(
                    0,
                    UserNote(
                        uid = selfUid,
                        name = selfDisplayName,
                        avatar = selfAvatarUrl,
                        text = myPendingNote.text,
                        emoji = myPendingNote.emoji,
                        tsMs = myPendingNote.createdAtMs,
                        expMs = myPendingNote.createdAtMs + StoriesOutboxLogic.OUTBOX_TTL_MS
                    )
                )
            }
        }

        val filteredNotes = baseNotes
            .filterNot { blocked.contains(it.uid) }
            .filter { it.expMs <= 0L || it.expMs > serverNow }
            .sortedWith(
                compareBy<UserNote> { it.uid != selfUid }
                    .thenByDescending { it.tsMs }
            )

        _authors.value = filteredAuthors
        _notes.value = filteredNotes
    }

    private fun updateOutboxFlags() {
        val now = System.currentTimeMillis()
        val activeNotes = StoriesOutboxLogic.pruneExpiredNotes(outboxNotes.value, now)
        val activeStories = StoriesOutboxLogic.pruneExpiredStories(outboxStories.value, now)
        val hasNotes = activeNotes.any { !it.isClear }
        val hasStories = activeStories.isNotEmpty()
        _hasPendingNoteOutbox.value = hasNotes
        _hasPendingStoryOutbox.value = hasStories
        _hasPendingOutbox.value = activeNotes.isNotEmpty() || hasStories
    }

    // -----------------------------------------------------------------------
    // Outbox Auto-Flush (retried on every HubClient Ready transition)
    // -----------------------------------------------------------------------

    suspend fun flushOutbox() = outboxMutex.withLock {
        val now = System.currentTimeMillis()
        var pendingNotes = StoriesOutboxLogic.pruneExpiredNotes(outboxNotes.value, now)
        var pendingStories = StoriesOutboxLogic.pruneExpiredStories(outboxStories.value, now)
        if (pendingNotes.isEmpty() && pendingStories.isEmpty()) {
            if (outboxNotes.value.isNotEmpty() || outboxStories.value.isNotEmpty()) {
                outboxNotes.value = emptyList()
                outboxStories.value = emptyList()
                saveOutbox()
                recomputeVisibleFeeds()
            }
            return
        }

        val state = HubClient.state.value
        if (state !is HubState.Ready) return

        var changed = false

        if (HubClient.hasFeature("notes") && pendingNotes.isNotEmpty()) {
            val remainingNotes = mutableListOf<PendingNoteOutbox>()
            for (item in pendingNotes) {
                val ack = if (item.isClear) {
                    GameHubRepository.emitAck("note:clear", JSONObject())
                } else {
                    GameHubRepository.emitAck(
                        "note:set",
                        JSONObject().put("text", item.text).put("emoji", item.emoji)
                    )
                }
                if (ack.ok) {
                    changed = true
                    if (!item.isClear && selfUid.isNotBlank()) {
                        val srvNow = GameHubRepository.currentServerNowMs()
                        val existing = rawNotes.value.firstOrNull { it.uid == selfUid }
                        val savedNote = UserNote(
                            uid = selfUid,
                            name = existing?.name ?: selfDisplayName,
                            avatar = existing?.avatar ?: selfAvatarUrl,
                            text = item.text,
                            emoji = item.emoji,
                            tsMs = srvNow,
                            expMs = srvNow + StoriesOutboxLogic.OUTBOX_TTL_MS
                        )
                        rawNotes.value = rawNotes.value.filterNot { it.uid == selfUid } + savedNote
                    } else if (item.isClear) {
                        rawNotes.value = rawNotes.value.filterNot { it.uid == selfUid }
                    }
                } else if (StoriesOutboxLogic.isTransientFailureCode(ack.error)) {
                    remainingNotes.add(item)
                } else {
                    // Non-transient error (e.g., validation) -> drop from outbox and log
                    changed = true
                    HubClient.recordFailure("Outbox note dropped (${ack.error})")
                }
            }
            outboxNotes.value = remainingNotes
        }

        if (HubClient.hasFeature("stories") && pendingStories.isNotEmpty()) {
            val remainingStories = mutableListOf<PendingTextStoryOutbox>()
            for (item in pendingStories) {
                val payload = JSONObject()
                    .put("type", "text")
                    .put("text", item.text)
                    .put("bg", item.bgIndex.coerceIn(0, STORY_GRADIENT_PRESETS.lastIndex))
                val ack = GameHubRepository.emitAck("story:post", payload)
                if (ack.ok) {
                    changed = true
                } else if (StoriesOutboxLogic.isTransientFailureCode(ack.error)) {
                    remainingStories.add(item)
                } else {
                    changed = true
                    HubClient.recordFailure("Outbox story dropped (${ack.error})")
                }
            }
            outboxStories.value = remainingStories
        }

        if (changed) {
            saveOutbox()
            saveCached()
            recomputeVisibleFeeds()
            if (selfUid.isNotBlank()) {
                fetchSingleUserFeed(selfUid)
            }
        } else {
            updateOutboxFlags()
        }
    }

    // -----------------------------------------------------------------------
    // Notes API (Optimistic + Outbox)
    // -----------------------------------------------------------------------

    suspend fun setNote(text: String, emoji: String): OptimisticPostOutcome {
        val cleanText = text.trim().take(60)
        val cleanEmoji = emoji.trim()
        if (cleanText.isEmpty() && cleanEmoji.isEmpty()) {
            return OptimisticPostOutcome.Failure("empty")
        }

        val uid = selfUid
        val now = System.currentTimeMillis()

        // Immediately apply optimistic local note so UI responds within <50ms
        if (uid.isNotBlank()) {
            val srvNow = GameHubRepository.currentServerNowMs()
            val existing = rawNotes.value.firstOrNull { it.uid == uid }
            val optimistic = UserNote(
                uid = uid,
                name = existing?.name ?: selfDisplayName,
                avatar = existing?.avatar ?: selfAvatarUrl,
                text = cleanText,
                emoji = cleanEmoji,
                tsMs = srvNow,
                expMs = srvNow + StoriesOutboxLogic.OUTBOX_TTL_MS
            )
            rawNotes.value = rawNotes.value.filterNot { it.uid == uid } + optimistic
            saveCached()
        }

        val ready = HubClient.state.value is HubState.Ready && HubClient.hasFeature("notes")
        if (!ready) {
            queueNoteOutbox(PendingNoteOutbox(uid = uid, text = cleanText, emoji = cleanEmoji, createdAtMs = now))
            scope.launch { HubClient.ensureConnected() }
            return OptimisticPostOutcome.QueuedOffline
        }

        val payload = JSONObject()
            .put("text", cleanText)
            .put("emoji", cleanEmoji)
        val ack = GameHubRepository.emitAck("note:set", payload)
        if (!ack.ok) {
            if (StoriesOutboxLogic.isTransientFailureCode(ack.error)) {
                queueNoteOutbox(PendingNoteOutbox(uid = uid, text = cleanText, emoji = cleanEmoji, createdAtMs = now))
                return OptimisticPostOutcome.QueuedOffline
            }
            return OptimisticPostOutcome.Failure(mapAckFailure(ack.error))
        }

        // Clear any older pending note outbox since latest note just succeeded
        outboxMutex.withLock {
            if (outboxNotes.value.isNotEmpty()) {
                outboxNotes.value = emptyList()
                saveOutbox()
            }
        }
        recomputeVisibleFeeds()
        if (uid.isNotBlank()) {
            fetchSingleUserFeed(uid)
        }
        return OptimisticPostOutcome.PostedNow
    }

    suspend fun clearNote(): Result<Unit> {
        val uid = selfUid
        rawNotes.value = rawNotes.value.filterNot { it.uid == uid }
        outboxMutex.withLock {
            outboxNotes.value = outboxNotes.value.filter { it.isClear }
            saveOutbox()
        }
        recomputeVisibleFeeds()
        saveCached()

        val ready = HubClient.state.value is HubState.Ready && HubClient.hasFeature("notes")
        if (!ready) {
            queueNoteOutbox(PendingNoteOutbox(uid = uid, text = "", emoji = "", createdAtMs = System.currentTimeMillis(), isClear = true))
            return Result.success(Unit)
        }

        val ack = GameHubRepository.emitAck("note:clear", JSONObject())
        if (!ack.ok && StoriesOutboxLogic.isTransientFailureCode(ack.error)) {
            queueNoteOutbox(PendingNoteOutbox(uid = uid, text = "", emoji = "", createdAtMs = System.currentTimeMillis(), isClear = true))
            return Result.success(Unit)
        }
        if (!ack.ok) {
            return Result.failure(IllegalStateException(mapAckFailure(ack.error)))
        }
        return Result.success(Unit)
    }

    private suspend fun queueNoteOutbox(entry: PendingNoteOutbox) {
        outboxMutex.withLock {
            // Keep only the latest note intent per user
            outboxNotes.value = listOf(entry)
            saveOutbox()
        }
        recomputeVisibleFeeds()
    }

    // -----------------------------------------------------------------------
    // Stories API (Optimistic for Text, Draft-Safe for Media)
    // -----------------------------------------------------------------------

    suspend fun postTextStory(text: String, bgIndex: Int): OptimisticPostOutcome {
        val cleanText = text.trim().take(200)
        if (cleanText.isEmpty()) {
            return OptimisticPostOutcome.Failure("empty")
        }
        val safeBg = bgIndex.coerceIn(0, STORY_GRADIENT_PRESETS.lastIndex)
        val now = System.currentTimeMillis()
        val uid = selfUid

        val ready = HubClient.state.value is HubState.Ready && HubClient.hasFeature("stories")
        if (!ready) {
            queueTextStoryOutbox(
                PendingTextStoryOutbox(
                    localId = "outbox_${UUID.randomUUID()}",
                    uid = uid,
                    text = cleanText,
                    bgIndex = safeBg,
                    createdAtMs = now
                )
            )
            scope.launch { HubClient.ensureConnected() }
            return OptimisticPostOutcome.QueuedOffline
        }

        val payload = JSONObject()
            .put("type", "text")
            .put("text", cleanText)
            .put("bg", safeBg)
        val ack = GameHubRepository.emitAck("story:post", payload)
        if (!ack.ok) {
            if (StoriesOutboxLogic.isTransientFailureCode(ack.error)) {
                queueTextStoryOutbox(
                    PendingTextStoryOutbox(
                        localId = "outbox_${UUID.randomUUID()}",
                        uid = uid,
                        text = cleanText,
                        bgIndex = safeBg,
                        createdAtMs = now
                    )
                )
                return OptimisticPostOutcome.QueuedOffline
            }
            return OptimisticPostOutcome.Failure(mapAckFailure(ack.error))
        }
        if (uid.isNotBlank()) {
            fetchSingleUserFeed(uid)
        }
        return OptimisticPostOutcome.PostedNow
    }

    private suspend fun queueTextStoryOutbox(entry: PendingTextStoryOutbox) {
        outboxMutex.withLock {
            outboxStories.value = outboxStories.value + entry
            saveOutbox()
        }
        recomputeVisibleFeeds()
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
            if (HubClient.state.value !is HubState.Ready || !HubClient.hasFeature("stories")) {
                scope.launch { HubClient.ensureConnected() }
                return@withContext StoryPostOutcome.Failure(
                    message = ctx.getString(R.string.outbox_waiting_connection),
                    canRetry = true,
                    pendingUpload = retryFrom
                )
            }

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

        if (!storyId.startsWith("outbox_") && HubClient.state.value is HubState.Ready) {
            GameHubRepository.emitAck(
                "story:view",
                JSONObject().put("uid", authorUid).put("id", storyId)
            )
        }
    }

    suspend fun reactToStory(authorUid: String, storyId: String, emoji: String): Result<Unit> {
        if (storyId.startsWith("outbox_")) {
            return Result.failure(IllegalStateException(appContext?.getString(R.string.outbox_will_post_when_connected) ?: "Will post when connected"))
        }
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
        if (storyId.startsWith("outbox_")) return Result.success(emptyList())
        val ack = GameHubRepository.emitAck("story:viewers", JSONObject().put("id", storyId))
        if (!ack.ok || ack.data == null) {
            return Result.failure(IllegalStateException(mapAckFailure(ack.error)))
        }
        val viewers = StoriesParsers.parseViewersArray(ack.data.optJSONArray("viewers"))
        return Result.success(viewers)
    }

    suspend fun deleteStory(storyId: String): Result<Unit> {
        if (storyId.startsWith("outbox_")) {
            outboxMutex.withLock {
                outboxStories.value = outboxStories.value.filterNot { it.localId == storyId }
                saveOutbox()
            }
            recomputeVisibleFeeds()
            return Result.success(Unit)
        }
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

    private fun saveOutbox() {
        val ctx = appContext ?: return
        runCatching {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putString(KEY_OUTBOX_NOTES, StoriesOutboxLogic.notesToJson(outboxNotes.value).toString())
                .putString(KEY_OUTBOX_STORIES, StoriesOutboxLogic.storiesToJson(outboxStories.value).toString())
                .apply()
        }
        updateOutboxFlags()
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
            val now = System.currentTimeMillis()
            val outNotesRaw = prefs.getString(KEY_OUTBOX_NOTES, null)
            val outStoriesRaw = prefs.getString(KEY_OUTBOX_STORIES, null)
            if (!outNotesRaw.isNullOrBlank()) {
                outboxNotes.value = StoriesOutboxLogic.pruneExpiredNotes(
                    StoriesOutboxLogic.notesFromJson(JSONArray(outNotesRaw)),
                    now
                )
            }
            if (!outStoriesRaw.isNullOrBlank()) {
                outboxStories.value = StoriesOutboxLogic.pruneExpiredStories(
                    StoriesOutboxLogic.storiesFromJson(JSONArray(outStoriesRaw)),
                    now
                )
            }
            recomputeVisibleFeeds()
        }
    }

    private fun logNonFatal(message: String, t: Throwable? = null) {
        Log.e("Hub", "[$TAG] $message", t)
        runCatching {
            val crash = FirebaseCrashlytics.getInstance()
            crash.log("[Hub][$TAG] $message")
            crash.recordException(t ?: RuntimeException("StoriesNotesFailure: $message"))
        }
    }
}
