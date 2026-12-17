package com.example.stories

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.example.R
import com.example.hub.GameHubRepository
import com.example.hub.HubClient
import com.example.hub.HubState
import com.example.repository.BlockRepository
import com.example.ui.stories.PreparedStory
import com.example.ui.stories.StoryUploadException
import com.example.ui.stories.StoryUploader
import com.example.ui.stories.storyErrorMessage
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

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

data class PendingMediaStoryOutbox(
    val localId: String,
    val uid: String,
    val isVideo: Boolean,
    val localUriString: String,
    val stagedFilePath: String? = null,
    val caption: String = "",
    val createdAtMs: Long,
    val lastPendingUpload: StoriesNotesRepository.PendingStoryUpload? = null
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
    private val pendingMediaStories = MutableStateFlow<List<PendingMediaStoryOutbox>>(emptyList())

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

    private val _backgroundUploadNotices = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val backgroundUploadNotices: SharedFlow<String> = _backgroundUploadNotices.asSharedFlow()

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
                    _mediaConfigured.value = true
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
                    val emoji = payload.optString("e").ifBlank { payload.optString("emoji") }.ifBlank { "❤️" }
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
        pendingMediaStories.value = emptyList()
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

    suspend fun prefetchUserStory(uid: String) {
        if (uid.isBlank() || uid == "guest") return
        fetchSingleUserFeed(uid)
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
        val incomingAuthors = StoriesParsers.parseFeedAuthors(data)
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

        // Merge pending text & media stories into self author optimistically
        val baseAuthors = rawAuthors.value.toMutableList()
        val activePendingMedia = pendingMediaStories.value.filter {
            it.createdAtMs > 0L && (now - it.createdAtMs) < StoriesOutboxLogic.OUTBOX_TTL_MS
        }
        val effectiveSelfUid = selfUid.ifBlank {
            validOutboxStories.firstOrNull { it.uid.isNotBlank() }?.uid
                ?: activePendingMedia.firstOrNull { it.uid.isNotBlank() }?.uid.orEmpty()
        }
        val myTextOutbox = validOutboxStories.filter { effectiveSelfUid.isBlank() || it.uid.isBlank() || it.uid == effectiveSelfUid }
        val myMediaOutbox = activePendingMedia.filter { effectiveSelfUid.isBlank() || it.uid.isBlank() || it.uid == effectiveSelfUid }
        if (effectiveSelfUid.isNotBlank() && (myTextOutbox.isNotEmpty() || myMediaOutbox.isNotEmpty())) {
            val existingIdx = baseAuthors.indexOfFirst { it.uid == effectiveSelfUid }
            val pendingTextItems = myTextOutbox.map { s ->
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
            val pendingMediaItems = myMediaOutbox.map { m ->
                val displayUrl = m.stagedFilePath?.let { "file://$it" } ?: m.localUriString
                StoryItem(
                    id = m.localId,
                    type = if (m.isVideo) "video" else "image",
                    url = displayUrl,
                    caption = m.caption.ifBlank { null },
                    tsMs = m.createdAtMs,
                    expMs = m.createdAtMs + StoriesOutboxLogic.OUTBOX_TTL_MS,
                    seen = false
                )
            }
            val pendingItems = pendingTextItems + pendingMediaItems
            if (existingIdx >= 0) {
                val cur = baseAuthors[existingIdx]
                val mergedItems = cur.items.filterNot { item ->
                    pendingItems.any { it.id == item.id }
                } + pendingItems
                baseAuthors[existingIdx] = cur.copy(items = mergedItems)
            } else {
                baseAuthors.add(
                    0,
                    StoryAuthor(
                        uid = effectiveSelfUid,
                        name = selfDisplayName,
                        avatar = selfAvatarUrl,
                        items = pendingItems,
                        allSeen = false,
                        latestMs = pendingItems.maxOf { it.tsMs }
                    )
                )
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
                compareBy<StoryAuthor> { it.uid != effectiveSelfUid }
                    .thenBy { it.allSeen }
                    .thenByDescending { it.latestMs }
            )

        // Merge pending note into self note optimistically
        val baseNotes = rawNotes.value.toMutableList()
        val effectiveSelfNoteUid = selfUid.ifBlank {
            validOutboxNotes.lastOrNull { it.uid.isNotBlank() }?.uid.orEmpty()
        }
        val myPendingNote = validOutboxNotes.lastOrNull { effectiveSelfNoteUid.isBlank() || it.uid.isBlank() || it.uid == effectiveSelfNoteUid }
        if (effectiveSelfNoteUid.isNotBlank() && myPendingNote != null) {
            baseNotes.removeAll { it.uid == effectiveSelfNoteUid }
            if (!myPendingNote.isClear) {
                baseNotes.add(
                    0,
                    UserNote(
                        uid = effectiveSelfNoteUid,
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
                compareBy<UserNote> { it.uid != effectiveSelfNoteUid }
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
        val hasStories = activeStories.isNotEmpty() || pendingMediaStories.value.isNotEmpty()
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
        val pendingMedia = pendingMediaStories.value.filter {
            it.createdAtMs > 0L && (now - it.createdAtMs) < StoriesOutboxLogic.OUTBOX_TTL_MS
        }
        if (pendingNotes.isEmpty() && pendingStories.isEmpty() && pendingMedia.isEmpty()) {
            if (outboxNotes.value.isNotEmpty() || outboxStories.value.isNotEmpty() || pendingMediaStories.value.isNotEmpty()) {
                outboxNotes.value = emptyList()
                outboxStories.value = emptyList()
                pendingMediaStories.value = emptyList()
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

        val ctxForMedia = appContext
        if (ctxForMedia != null && HubClient.hasFeature("stories") && pendingMedia.isNotEmpty()) {
            for (mediaItem in pendingMedia) {
                val stagedUri = mediaItem.stagedFilePath?.let { File(it) }?.takeIf { it.exists() }?.let { Uri.fromFile(it) }
                    ?: runCatching { Uri.parse(mediaItem.localUriString) }.getOrNull()
                    ?: continue
                val outcome = postMediaStory(
                    context = ctxForMedia,
                    uri = stagedUri,
                    isVideo = mediaItem.isVideo,
                    caption = mediaItem.caption,
                    retryFrom = mediaItem.lastPendingUpload
                )
                when (outcome) {
                    is StoryPostOutcome.Success -> {
                        pendingMediaStories.value = pendingMediaStories.value.filterNot { it.localId == mediaItem.localId }
                        mediaItem.stagedFilePath?.let { runCatching { File(it).delete() } }
                        changed = true
                    }
                    is StoryPostOutcome.Failure -> {
                        if (!outcome.canRetry) {
                            pendingMediaStories.value = pendingMediaStories.value.filterNot { it.localId == mediaItem.localId }
                            mediaItem.stagedFilePath?.let { runCatching { File(it).delete() } }
                            _backgroundUploadNotices.tryEmit(outcome.message)
                            changed = true
                        } else if (outcome.pendingUpload != null) {
                            pendingMediaStories.value = pendingMediaStories.value.map {
                                if (it.localId == mediaItem.localId) it.copy(lastPendingUpload = outcome.pendingUpload) else it
                            }
                        }
                    }
                }
            }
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
    // Instant Optimistic Posting (Zero UI Wait, Silent Background Hub Sync)
    // -----------------------------------------------------------------------

    fun submitNoteFast(text: String, emoji: String): Boolean {
        val cleanText = text.trim().take(60)
        val cleanEmoji = emoji.trim()
        if (cleanText.isEmpty() && cleanEmoji.isEmpty()) return false

        val uid = selfUid.ifBlank { "self" }
        val now = System.currentTimeMillis()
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
        outboxNotes.value = listOf(PendingNoteOutbox(uid = uid, text = cleanText, emoji = cleanEmoji, createdAtMs = now))
        saveOutbox()
        saveCached()
        recomputeVisibleFeeds()

        scope.launch {
            HubClient.ensureConnected()
            if (HubClient.state.value is HubState.Ready && HubClient.hasFeature("notes")) {
                flushOutbox()
            }
        }
        return true
    }

    fun submitTextStoryFast(text: String, bgIndex: Int): Boolean {
        val cleanText = text.trim().take(200)
        if (cleanText.isEmpty()) return false

        val safeBg = bgIndex.coerceIn(0, STORY_GRADIENT_PRESETS.lastIndex)
        val uid = selfUid.ifBlank { "self" }
        val now = System.currentTimeMillis()
        val entry = PendingTextStoryOutbox(
            localId = "outbox_${UUID.randomUUID()}",
            uid = uid,
            text = cleanText,
            bgIndex = safeBg,
            createdAtMs = now
        )
        outboxStories.value = outboxStories.value + entry
        saveOutbox()
        recomputeVisibleFeeds()

        scope.launch {
            HubClient.ensureConnected()
            if (HubClient.state.value is HubState.Ready && HubClient.hasFeature("stories")) {
                flushOutbox()
            }
        }
        return true
    }

    fun submitMediaStoryFast(
        context: Context,
        uri: Uri,
        isVideo: Boolean,
        caption: String
    ): String? {
        val ctx = context.applicationContext
        appContext = ctx
        if (isVideo) {
            val durMs = extractVideoDurationMs(ctx, uri)
            if (durMs > MAX_VIDEO_MS) {
                return localizedStoryErrorMessage(ctx, "video_too_long")
            }
        }

        val cleanCaption = caption.trim().take(140)
        val uid = selfUid.ifBlank { "self" }
        val localId = "outbox_media_${UUID.randomUUID()}"
        val now = System.currentTimeMillis()
        val initialPending = PendingMediaStoryOutbox(
            localId = localId,
            uid = uid,
            isVideo = isVideo,
            localUriString = uri.toString(),
            stagedFilePath = null,
            caption = cleanCaption,
            createdAtMs = now
        )
        pendingMediaStories.value = pendingMediaStories.value + initialPending
        updateOutboxFlags()
        recomputeVisibleFeeds()

        scope.launch {
            val stagedPath = stageUriForBackgroundUpload(ctx, uri, isVideo)
            if (stagedPath != null) {
                pendingMediaStories.value = pendingMediaStories.value.map {
                    if (it.localId == localId) it.copy(stagedFilePath = stagedPath) else it
                }
                recomputeVisibleFeeds()
            }

            if (HubClient.state.value !is HubState.Ready || !HubClient.hasFeature("stories")) {
                HubClient.reconnectNow()
                return@launch
            }
            flushOutbox()
        }
        return null
    }

    private fun stageUriForBackgroundUpload(ctx: Context, uri: Uri, isVideo: Boolean): String? = runCatching {
        val dir = File(ctx.cacheDir, "story_stage").apply { mkdirs() }
        val ext = if (isVideo) "mp4" else "jpg"
        val dest = File(dir, "stage_${UUID.randomUUID()}.$ext")
        val input = if (uri.scheme == "file") {
            uri.path?.let { File(it) }?.takeIf { it.exists() }?.inputStream()
        } else {
            ctx.contentResolver.openInputStream(uri)
        }
        input?.use { src ->
            dest.outputStream().use { dst -> src.copyTo(dst) }
        } ?: return null
        dest.absolutePath
    }.getOrNull()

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
            val code = ack.error?.trim().orEmpty().ifBlank { "unknown" }
            logNonFatal("story:post(text) failed code=$code")
            return OptimisticPostOutcome.Failure(localizedStoryErrorMessage(appContext, code))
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

    fun extractVideoDurationMs(context: Context, uri: Uri): Long {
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
        var preparedStory: PreparedStory? = retryFrom?.tempFilePath
            ?.let { File(it) }
            ?.takeIf { it.exists() }
            ?.let { PreparedStory(it, retryFrom.kind, retryFrom.mime) }
        var keepTempForRetry = false

        try {
            if (isVideo && retryFrom == null) {
                val durMs = extractVideoDurationMs(ctx, uri)
                if (durMs > MAX_VIDEO_MS) {
                    logNonFatal("story video rejected durationMs=$durMs")
                    return@withContext StoryPostOutcome.Failure(
                        message = localizedStoryErrorMessage(ctx, "video_too_long"),
                        canRetry = false
                    )
                }
            }

            if (HubClient.state.value !is HubState.Ready || !HubClient.hasFeature("stories")) {
                scope.launch { HubClient.ensureConnected() }
                return@withContext StoryPostOutcome.Failure(
                    message = ctx.getString(R.string.outbox_waiting_connection),
                    canRetry = true,
                    pendingUpload = retryFrom
                )
            }

            val uploader = StoryUploader(ctx, presignedUploadClient)
            onProgress(0.05f)

            if (preparedStory == null) {
                preparedStory = uploader.prepare(uri)
            }
            val prepared = preparedStory

            onProgress(0.12f)

            val currentPending: PendingStoryUpload = if (retryFrom != null && retryFrom.uploadUrl.isNotBlank() && retryFrom.key.isNotBlank()) {
                retryFrom.copy(
                    caption = cleanCaption,
                    tempFilePath = prepared.file.absolutePath
                )
            } else {
                // 1. Ask hub for presigned PUT URL: {type, mime, size} -> {id, putUrl, headers, publicUrl}
                val urlAck = GameHubRepository.emitAck(
                    "story:upload_url",
                    JSONObject()
                        .put("type", prepared.type)
                        .put("mime", prepared.mime)
                        .put("size", prepared.size)
                )
                if (!urlAck.ok || urlAck.data == null) {
                    val code = urlAck.error?.trim().orEmpty().ifBlank { "unknown" }
                    logNonFatal("story:upload_url failed code=$code")
                    if (code.equals("media_not_configured", ignoreCase = true)) {
                        _mediaConfigured.value = false
                        saveCached()
                    }
                    val nonRetryable = code.equals("media_not_configured", true) ||
                        code.equals("too_large", true) ||
                        code.equals("too_many", true) ||
                        code.equals("daily_limit", true) ||
                        code.equals("unsupported_format", true) ||
                        code.equals("bad_type", true)
                    keepTempForRetry = !nonRetryable
                    return@withContext StoryPostOutcome.Failure(
                        message = localizedStoryErrorMessage(ctx, code),
                        canRetry = !nonRetryable,
                        pendingUpload = if (nonRetryable) null else PendingStoryUpload(
                            kind = prepared.type,
                            mime = prepared.mime,
                            key = "",
                            uploadUrl = "",
                            headers = emptyMap(),
                            payloadBytes = null,
                            tempFilePath = prepared.file.absolutePath,
                            durationSec = null,
                            caption = cleanCaption,
                            putSucceeded = false
                        )
                    )
                }

                val parsedUrl = StoriesParsers.parseUploadUrlResponse(urlAck.data)
                if (parsedUrl == null) {
                    logNonFatal("story:upload_url malformed data keys=${urlAck.data}")
                    keepTempForRetry = true
                    return@withContext StoryPostOutcome.Failure(
                        message = localizedStoryErrorMessage(ctx, "put_failed"),
                        canRetry = true,
                        pendingUpload = PendingStoryUpload(
                            kind = prepared.type,
                            mime = prepared.mime,
                            key = "",
                            uploadUrl = "",
                            headers = emptyMap(),
                            payloadBytes = null,
                            tempFilePath = prepared.file.absolutePath,
                            durationSec = null,
                            caption = cleanCaption,
                            putSucceeded = false
                        )
                    )
                }

                PendingStoryUpload(
                    kind = prepared.type,
                    mime = prepared.mime,
                    key = parsedUrl.id,
                    uploadUrl = parsedUrl.putUrl,
                    headers = parsedUrl.headers,
                    payloadBytes = null,
                    tempFilePath = prepared.file.absolutePath,
                    durationSec = null,
                    caption = cleanCaption,
                    putSucceeded = false
                )
            }

            // 2. HTTP PUT directly to presigned URL using returned Content-Type header or mime
            var putDone = currentPending.putSucceeded
            if (!putDone) {
                val contentType = currentPending.headers.entries
                    .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                    ?.value
                    ?.takeIf { it.isNotBlank() }
                    ?: currentPending.mime
                uploader.put(prepared, currentPending.uploadUrl, contentType) { frac ->
                    onProgress((0.15f + 0.72f * frac).coerceIn(0.15f, 0.87f))
                }
                putDone = true
            }

            onProgress(0.90f)

            // 3. Notify hub to register story: {id, caption?}
            val postPayload = JSONObject().put("id", currentPending.key)
            if (cleanCaption.isNotEmpty()) postPayload.put("caption", cleanCaption)

            val postAck = GameHubRepository.emitAck("story:post", postPayload)
            if (!postAck.ok) {
                val code = postAck.error?.trim().orEmpty().ifBlank { "unknown" }
                logNonFatal("story:post failed code=$code")
                val nonRetryable = code.equals("too_many", true) ||
                    code.equals("daily_limit", true) ||
                    code.equals("too_large", true) ||
                    code.equals("media_not_configured", true)
                keepTempForRetry = !nonRetryable
                return@withContext StoryPostOutcome.Failure(
                    message = localizedStoryErrorMessage(ctx, code),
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
        } catch (sue: StoryUploadException) {
            logNonFatal("StoryUploadException code=${sue.code} msg=${sue.message}", sue)
            val nonRetryable = sue.code == "unsupported_format" || sue.code == "too_large" || sue.code == "read_failed"
            keepTempForRetry = !nonRetryable && preparedStory != null
            StoryPostOutcome.Failure(
                message = localizedStoryErrorMessage(ctx, sue.code),
                canRetry = !nonRetryable,
                pendingUpload = if (keepTempForRetry) {
                    PendingStoryUpload(
                        kind = preparedStory!!.type,
                        mime = preparedStory.mime,
                        key = retryFrom?.key.orEmpty(),
                        uploadUrl = retryFrom?.uploadUrl.orEmpty(),
                        headers = retryFrom?.headers.orEmpty(),
                        payloadBytes = null,
                        tempFilePath = preparedStory.file.absolutePath,
                        durationSec = null,
                        caption = cleanCaption,
                        putSucceeded = retryFrom?.putSucceeded ?: false
                    )
                } else null
            )
        } catch (t: Throwable) {
            logNonFatal("postMediaStory failed", t)
            keepTempForRetry = preparedStory != null
            StoryPostOutcome.Failure(
                message = localizedStoryErrorMessage(ctx, "network"),
                canRetry = true,
                pendingUpload = retryFrom ?: preparedStory?.let {
                    PendingStoryUpload(
                        kind = it.type,
                        mime = it.mime,
                        key = "",
                        uploadUrl = "",
                        headers = emptyMap(),
                        payloadBytes = null,
                        tempFilePath = it.file.absolutePath,
                        durationSec = null,
                        caption = cleanCaption,
                        putSucceeded = false
                    )
                }
            )
        } finally {
            if (!keepTempForRetry) {
                preparedStory?.discard()
            }
        }
    }

    suspend fun markViewed(authorUid: String, storyId: String) {
        if (authorUid.isBlank() || storyId.isBlank()) return
        val alreadySeen = rawAuthors.value
            .firstOrNull { it.uid == authorUid }
            ?.items
            ?.firstOrNull { it.id == storyId }
            ?.seen == true
        if (!alreadySeen) {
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
        }

        if (!alreadySeen && !storyId.startsWith("outbox_") && HubClient.state.value is HubState.Ready) {
            scope.launch {
                GameHubRepository.emitAck(
                    "story:view",
                    JSONObject().put("uid", authorUid).put("id", storyId)
                )
            }
        }
    }

    suspend fun reactToStory(authorUid: String, storyId: String, emoji: String): Result<Unit> {
        if (storyId.startsWith("outbox_")) {
            return Result.failure(IllegalStateException(appContext?.getString(R.string.outbox_will_post_when_connected) ?: "Will post when connected"))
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

        val ack = GameHubRepository.emitAck(
            "story:react",
            JSONObject()
                .put("uid", authorUid)
                .put("id", storyId)
                .put("e", emoji)
        )
        if (!ack.ok) {
            val code = ack.error?.trim().orEmpty().ifBlank { "unknown" }
            logNonFatal("story:react failed code=$code")
            return Result.failure(IllegalStateException(mapAckFailure(code)))
        }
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
                pendingMediaStories.value = pendingMediaStories.value.filterNot { it.localId == storyId }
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

    fun localizedStoryErrorMessage(ctx: Context?, rawError: String?): String {
        val code = rawError?.trim()?.lowercase().orEmpty()
        if (ctx != null) {
            return when (code) {
                "unsupported_format", "bad_type" -> ctx.getString(R.string.story_err_unsupported_format)
                "too_large" -> ctx.getString(R.string.story_err_too_large)
                "too_many" -> ctx.getString(R.string.story_err_too_many)
                "daily_limit" -> ctx.getString(R.string.story_err_daily_limit)
                "media_not_configured" -> ctx.getString(R.string.story_err_media_not_configured)
                "put_failed", "network", "timeout", "upload_missing", "offline", "legacy" -> ctx.getString(R.string.story_err_put_failed)
                "video_too_long" -> ctx.getString(R.string.story_video_too_long)
                "read_failed" -> ctx.getString(R.string.story_err_read_failed)
                else -> ctx.getString(R.string.story_upload_failed)
            }
        }
        return when (code) {
            "video_too_long" -> "Videos can be up to 15 seconds"
            "read_failed" -> "Couldn't read that file. Please try another."
            "offline", "legacy" -> storyErrorMessage("network")
            else -> storyErrorMessage(code)
        }
    }

    private fun mapAckFailure(rawError: String?): String = localizedStoryErrorMessage(appContext, rawError)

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
