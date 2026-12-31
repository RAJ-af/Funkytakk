package com.example.repository

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import android.widget.Toast
import com.example.*
import com.example.db.DmMediaDownloadState
import com.example.crypto.ChatTimingTracker
import com.example.crypto.E2EEManager
import com.example.crypto.E2EEMediaManager
import com.example.crypto.VaultSecurityManager
import com.example.crypto.VaultStatus
import com.example.db.EncryptedChatDatabase
import com.example.db.LocalGroupConversation
import com.example.db.LocalGroupMessage
import com.example.db.LocalMessageReaction
import com.example.db.LocalMessageStatus
import com.example.realtime.RealtimeTableEvent
import com.example.realtime.VoiceRoomRealtimeManager
import com.example.ui.components.AppNetworkManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class GroupOverviewData(
    val groupId: String,
    val name: String,
    val description: String = "",
    val avatarUrl: String = "",
    val createdBy: String = "",
    val isCreator: Boolean = false,
    val joinedCount: Int = 1,
    val pendingRequests: Int = 0,
    val myRole: String = "member",
    val myStatus: String = "joined",
    val mutedUntil: Long? = null,
    val notifyLevel: String = "all",
    val mediaAutoDownload: Boolean = true,
    val whoCanSend: String = "everyone",
    val whoCanEditInfo: String = "admins",
    val whoCanAddMembers: String = "admins",
    val approveNewMembers: Boolean = false,
    val showJoinNotifications: Boolean = true,
    val disappearingSeconds: Int = 0,
    val memberListVisibility: String = "members"
)

data class GroupInviteInfo(
    val code: String,
    val enabled: Boolean = true,
    val deepLink: String = "funkytalk://group/$code",
    val httpsLink: String = "https://${BuildConfig.GROUP_INVITE_HOST}/g/$code"
)

data class GroupInvitePreview(
    val code: String,
    val groupId: String = "",
    val name: String = "Group Chat",
    val description: String = "",
    val avatarUrl: String = "",
    val joinedCount: Int = 1,
    val approveNewMembers: Boolean = false,
    val myStatus: String? = null
)

data class JoinGroupByInviteResult(
    val groupId: String,
    val status: String // "joined" | "requested"
)

data class SendGroupMessageOutcome(
    val messageId: String,
    val skippedCount: Int = 0
)

object GroupChatRepository {
    private const val TAG = "GroupChatRepo"
    private const val MEMBER_CACHE_TTL_MS = 2 * 60 * 1000L
    private const val KEY_CACHE_TTL_MS = 10 * 60 * 1000L
    private const val MAX_AUTO_RETRIES = 3
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + com.example.util.networkOnlyExceptionHandler(TAG)
    )

    @Volatile
    private var database: EncryptedChatDatabase? = null
    private val _databaseState = MutableStateFlow<EncryptedChatDatabase?>(null)

    private val _joinedGroups = MutableStateFlow<List<LocalGroupConversation>>(emptyList())
    val joinedGroups: StateFlow<List<LocalGroupConversation>> = _joinedGroups.asStateFlow()

    private val _pendingInvites = MutableStateFlow<List<LocalGroupConversation>>(emptyList())
    val pendingInvites: StateFlow<List<LocalGroupConversation>> = _pendingInvites.asStateFlow()

    private val _allMyGroups = MutableStateFlow<List<LocalGroupConversation>>(emptyList())
    val allMyGroups: StateFlow<List<LocalGroupConversation>> = _allMyGroups.asStateFlow()

    // Instant in-memory optimistic overlay so outgoing group messages render in the tap frame
    private val _optimisticGroupMessages = MutableStateFlow<List<LocalGroupMessage>>(emptyList())
    val optimisticGroupMessages: StateFlow<List<LocalGroupMessage>> = _optimisticGroupMessages.asStateFlow()

    // Per-message group media download states (messageId -> Pair(DmMediaDownloadState, failReason?))
    private val _groupMediaStates = MutableStateFlow<Map<String, Pair<String, String?>>>(emptyMap())
    val groupMediaStates: StateFlow<Map<String, Pair<String, String?>>> = _groupMediaStates.asStateFlow()

    private fun updateGroupMediaState(messageId: String, state: String, failReason: String? = null) {
        _groupMediaStates.update { it + (messageId to (state to failReason)) }
    }

    internal fun extractAppwriteProjectId(url: String): String? {
        if (!url.contains("appwrite.io", ignoreCase = true)) return null
        val fromQuery = runCatching { Uri.parse(url)?.getQueryParameter("project") }.getOrNull()
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: runCatching {
                java.net.URI(url).rawQuery
                    ?.split("&")
                    ?.firstOrNull { it.startsWith("project=") }
                    ?.substringAfter("project=")
                    ?.let { java.net.URLDecoder.decode(it, "UTF-8") }
            }.getOrNull()?.trim()?.takeIf { it.isNotBlank() }
        return fromQuery ?: FunkyTalkApplication.APPWRITE_PROJECT_ID.takeIf { it.isNotBlank() }
    }

    // Deep-link invite code state (funkytalk://group/<code> or https://<host>/g/<code>)
    private val _pendingInviteCode = MutableStateFlow<String?>(null)
    val pendingInviteCode: StateFlow<String?> = _pendingInviteCode.asStateFlow()

    @Volatile
    var activeOpenGroupId: String? = null

    fun setActiveOpenGroup(groupId: String?) {
        activeOpenGroupId = groupId
    }

    fun setPendingInviteCode(code: String?) {
        val cleaned = code?.let { extractCleanInviteCode(it) }?.takeIf { it.isNotBlank() }
        _pendingInviteCode.value = cleaned
    }

    fun parseInviteCode(rawInput: String): String = extractCleanInviteCode(rawInput)

    fun parseMentionsJson(jsonStr: String?): List<String> {
        if (jsonStr.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(jsonStr)
            (0 until arr.length()).mapNotNull { arr.optString(it) }.filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun onAppResumed(context: Context) {
        if (!com.example.ui.components.AppNetworkManager.isOnline.value) return
        val appContext = context.applicationContext
        scope.launch {
            try {
                VoiceRoomRealtimeManager.reconnectNowIfNeeded(forceVerify = true)
                // `groups` is refreshed via AppBootstrapManager.runCoreBootstrap on ON_RESUME.
                launch { runCatching { fetchAndProcessPendingGroupMessages(appContext) } }
                launch { runCatching { resumePendingGroupOutbox(appContext) } }
                activeOpenGroupId?.let { runCatching { syncMissedGroupEvents(appContext, it) } }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {}
        }
    }

    suspend fun syncGroupEvents(context: Context, groupId: String) = syncMissedGroupEvents(context, groupId)

    // Emits groupId whenever group_members, group_conversations, or group_events update for live UI refresh
    private val _liveGroupUpdates = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val liveGroupUpdates: SharedFlow<String> = _liveGroupUpdates.asSharedFlow()

    private val _groupSendErrorEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val groupSendErrorEvents: SharedFlow<String> = _groupSendErrorEvents.asSharedFlow()

    private val processedRecipientIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val processedEventIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val groupMemberIdsCache = ConcurrentHashMap<String, Pair<Long, List<String>>>()
    private val groupMembersCache = ConcurrentHashMap<String, Pair<Long, List<SupabaseGroupMember>>>()
    private val publicKeyCache = ConcurrentHashMap<String, Pair<Long, String>>()
    private val groupSendMutexes = ConcurrentHashMap<String, Mutex>()
    private val activeGroupSendIds = ConcurrentHashMap.newKeySet<String>()
    private val outboxResumeMutex = Mutex()
    private val syncGroupsMutex = Mutex()
    @Volatile
    private var lastGroupsSyncAtMs: Long = 0L
    @Volatile
    private var lastGroupsSyncUid: String? = null
    @Volatile
    private var pendingBootstrapGroups: Pair<String, List<com.example.MyGroupRow>>? = null
    private var pendingRealtimeGroupSyncJob: Job? = null
    private const val MIN_GROUPS_SYNC_INTERVAL_MS = 2_500L
    private const val REALTIME_GROUPS_DEBOUNCE_MS = 300L

    private fun scheduleRealtimeGroupSync(context: Context) {
        val appCtx = context.applicationContext
        pendingRealtimeGroupSyncJob?.cancel()
        pendingRealtimeGroupSyncJob = scope.launch {
            delay(REALTIME_GROUPS_DEBOUNCE_MS)
            syncUserGroups(appCtx, force = true)
        }
    }

    private var groupCollectJob: Job? = null
    private var inviteCollectJob: Job? = null
    private var allGroupsCollectJob: Job? = null
    private var realtimeListenerJob: Job? = null
    private var expiryCleanupJob: Job? = null
    private var vaultObserverJob: Job? = null
    private var networkObserverJob: Job? = null

    @Volatile
    private var isInitialized = false

    /**
     * Maps backend RPC exception / error strings to friendly user-facing messages.
     */
    fun mapGroupError(raw: String?, fallback: String = "Something went wrong. Please try again."): String {
        if (raw.isNullOrBlank()) return fallback
        val lower = raw.lowercase()
        return when {
            lower.contains("not_a_member") -> "You are no longer a member of this group."
            lower.contains("admin_required") -> "Only group admins can perform this action."
            lower.contains("not_allowed_to_add_members") -> "Only admins are allowed to add members to this group."
            lower.contains("not_allowed_to_edit_info") -> "Only admins are allowed to edit group info."
            lower.contains("only_admins_can_send") -> "Only admins can send messages in this group."
            lower.contains("group_full") -> "This group has reached the maximum limit of 100 members."
            lower.contains("user_blocked_group") -> "You blocked this group"
            lower.contains("already_member") -> "This user is already a member or has a pending invite."
            lower.contains("invalid_invite") -> "This invite link is no longer valid"
            lower.contains("invite_disabled") -> "This invite link is no longer valid"
            lower.contains("cannot_remove_creator") -> "The group creator cannot be removed or demoted."
            lower.contains("cannot_report_own_group") -> "You can't report a group you created."
            lower.contains("last_admin") -> "Cannot complete action as you are the last admin."
            lower.contains("invalid_group_name") -> "Please enter a valid group name (1–60 characters)."
            lower.contains("too_many_mentions") -> "You can mention up to 5 people in one message"
            else -> {
                try {
                    val json = JSONObject(raw)
                    val msg = json.optString("message").ifBlank { json.optString("error").ifBlank { json.optString("details") } }
                    if (msg.isNotBlank() && msg != raw) {
                        return mapGroupError(msg, msg)
                    }
                } catch (_: Exception) {}
                raw.take(140).ifBlank { fallback }
            }
        }
    }

    fun formatDisappearingLabel(seconds: Int): String {
        return when (seconds) {
            86400 -> "24 hours"
            604800 -> "7 days"
            7776000 -> "90 days"
            else -> "Off"
        }
    }

    fun init(context: Context) {
        val appContext = context.applicationContext
        AppNetworkManager.startMonitoring(appContext)
        if (isInitialized) {
            if (VaultSecurityManager.vaultStatus.value == VaultStatus.UNLOCKED && database == null) {
                VaultSecurityManager.getActiveVaultKey(appContext)?.let { openDatabase(appContext, it) }
            }
            return
        }
        isInitialized = true

        vaultObserverJob?.cancel()
        vaultObserverJob = scope.launch {
            VaultSecurityManager.vaultStatus.collect { status ->
                when (status) {
                    VaultStatus.UNLOCKED -> {
                        val key = VaultSecurityManager.getActiveVaultKey(appContext)
                        if (key != null) {
                            openDatabase(appContext, key)
                        }
                    }
                    VaultStatus.LOCKED, VaultStatus.NOT_CONFIGURED -> {
                        closeDatabase()
                    }
                }
            }
        }

        startRealtimeListener(appContext)
        startNetworkObserver(appContext)
        startDisappearingExpiryWorker()
    }

    private fun startNetworkObserver(context: Context) {
        networkObserverJob?.cancel()
        networkObserverJob = scope.launch {
            AppNetworkManager.networkRestoredEvents.collect {
                Log.d(TAG, "Network restored; reconnecting realtime, draining group inbox, and retrying group outbox")
                VoiceRoomRealtimeManager.reconnectNowIfNeeded()
                val myUserId = SupabaseSessionManager.getUserId(context)
                if (!com.example.data.AppBootstrapManager.hasRecentGroupsBootstrap(myUserId, maxAgeMs = 30_000L)) {
                    launch { syncUserGroups(context, force = false) }
                }
                launch { fetchAndProcessPendingGroupMessages(context) }
                launch { resumePendingGroupOutbox(context) }
            }
        }
    }

    private fun startDisappearingExpiryWorker() {
        expiryCleanupJob?.cancel()
        expiryCleanupJob = scope.launch {
            while (isActive) {
                try {
                    database?.groupMessageDao()?.deleteExpiredMessages(System.currentTimeMillis())
                } catch (_: Exception) {}
                delay(15_000L)
            }
        }
    }

    private fun openDatabase(context: Context, vaultKey: ByteArray) {
        try {
            val uid = ActiveUserManager.getActiveUid(context) ?: return
            val db = EncryptedChatDatabase.getInstance(context, vaultKey, uid)
            database = db
            _databaseState.value = db

            scope.launch {
                try {
                    db.groupMessageDao().deleteExpiredMessages(System.currentTimeMillis())
                } catch (_: Exception) {}
            }

            groupCollectJob?.cancel()
            groupCollectJob = scope.launch {
                db.groupConversationDao().getAllJoinedGroups().collect { list ->
                    _joinedGroups.value = list
                }
            }

            inviteCollectJob?.cancel()
            inviteCollectJob = scope.launch {
                db.groupConversationDao().getPendingInvites().collect { list ->
                    _pendingInvites.value = list
                }
            }

            allGroupsCollectJob?.cancel()
            allGroupsCollectJob = scope.launch {
                db.groupConversationDao().getAllMyGroups().collect { list ->
                    _allMyGroups.value = list
                }
            }

            scope.launch {
                val myUserId = SupabaseSessionManager.getUserId(context)
                if (!myUserId.isNullOrBlank()) {
                    launch { E2EEManager.ensureIdentityKeyInitialized(context) }
                    VoiceRoomRealtimeManager.subscribeGroupInbox(myUserId)
                    val pending = pendingBootstrapGroups
                    val flushedFromBootstrap = if (pending != null && pending.first.equals(myUserId, ignoreCase = true)) {
                        pendingBootstrapGroups = null
                        persistGroupRows(myUserId, pending.second, emptySet())
                        true
                    } else {
                        false
                    }
                    if (!flushedFromBootstrap &&
                        !com.example.data.AppBootstrapManager.hasRecentGroupsBootstrap(myUserId, maxAgeMs = 60_000L) &&
                        !com.example.data.AppBootstrapManager.isCoreBootstrapInFlightFor(myUserId)
                    ) {
                        launch { syncUserGroups(context, force = false) }
                    }
                    launch { fetchAndProcessPendingGroupMessages(context) }
                    launch { resumePendingGroupOutbox(context, fromColdStart = true) }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error opening GroupChatDatabase", e)
        }
    }

    fun closeDatabase() {
        groupCollectJob?.cancel()
        inviteCollectJob?.cancel()
        allGroupsCollectJob?.cancel()
        groupCollectJob = null
        inviteCollectJob = null
        allGroupsCollectJob = null
        database = null
        _databaseState.value = null
        _joinedGroups.value = emptyList()
        _pendingInvites.value = emptyList()
        _allMyGroups.value = emptyList()
        _optimisticGroupMessages.value = emptyList()
    }

    fun resetForLogout() {
        closeDatabase()
        activeOpenGroupId = null
        _pendingInviteCode.value = null
        processedRecipientIds.clear()
        processedEventIds.clear()
        groupMemberIdsCache.clear()
        groupMembersCache.clear()
        publicKeyCache.clear()
        groupSendMutexes.clear()
        activeGroupSendIds.clear()
        userProfileCache.clear()
        pendingBootstrapGroups = null
        pendingRealtimeGroupSyncJob?.cancel()
        pendingRealtimeGroupSyncJob = null
        lastGroupsSyncAtMs = 0L
        lastGroupsSyncUid = null
    }

    private fun startRealtimeListener(context: Context) {
        realtimeListenerJob?.cancel()
        realtimeListenerJob = scope.launch {
            VoiceRoomRealtimeManager.events.collect { event ->
                when (event) {
                    is RealtimeTableEvent.GroupMessageReceived -> {
                        val myUserId = SupabaseSessionManager.getUserId(context)
                        if (!myUserId.isNullOrBlank() && (event.recipientId == null || event.recipientId == myUserId)) {
                            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                            if (!token.isNullOrBlank() && !event.rowId.isNullOrBlank() && !event.ciphertext.isNullOrBlank() && !event.groupId.isNullOrBlank()) {
                                // Single-event fast path: row carries group_id, sender_id, message_type, ciphertext!
                                val row = SupabaseGroupRecipientRow(
                                    id = event.rowId,
                                    message_id = event.messageId.orEmpty().ifBlank { event.rowId },
                                    recipient_id = event.recipientId ?: myUserId,
                                    group_id = event.groupId,
                                    sender_id = event.senderId,
                                    message_type = event.messageType ?: "text",
                                    ciphertext = event.ciphertext,
                                    nonce = event.nonce.orEmpty(),
                                    storage_path = event.storagePath,
                                    is_mention = event.isMention
                                )
                                processSingleRecipientRow(context, token, myUserId, row)
                            } else {
                                fetchAndProcessPendingGroupMessages(context)
                            }
                        }
                    }
                    is RealtimeTableEvent.GroupEventInserted -> {
                        event.groupId?.takeIf { it.isNotBlank() }?.let {
                            groupMemberIdsCache.remove(it)
                            groupMembersCache.remove(it)
                        }
                        handleRealtimeGroupEvent(context, event)
                    }
                    is RealtimeTableEvent.GroupMemberChanged -> {
                        val gid = event.groupId
                        if (!gid.isNullOrBlank()) {
                            groupMemberIdsCache.remove(gid)
                            groupMembersCache.remove(gid)
                            scheduleRealtimeGroupSync(context)
                            getGroupOverview(context, gid)
                            _liveGroupUpdates.tryEmit(gid)
                        }
                    }
                    is RealtimeTableEvent.GroupConversationChanged -> {
                        val gid = event.groupId
                        if (!gid.isNullOrBlank()) {
                            scheduleRealtimeGroupSync(context)
                            getGroupOverview(context, gid)
                            _liveGroupUpdates.tryEmit(gid)
                        }
                    }
                    is RealtimeTableEvent.NotificationChanged -> {
                        val notifType = event.record?.optString("type")?.lowercase()
                        if (notifType == "group_invite" || notifType == "group_join_request") {
                            Log.d(TAG, "Group notification ($notifType) received; syncing groups...")
                            scheduleRealtimeGroupSync(context)
                            val gid = event.record?.optString("group_id")
                            if (!gid.isNullOrBlank()) {
                                _liveGroupUpdates.tryEmit(gid)
                            }
                        }
                    }
                    is RealtimeTableEvent.Reconnected -> {
                        val myUserId = SupabaseSessionManager.getUserId(context)
                        if (!com.example.data.AppBootstrapManager.hasRecentGroupsBootstrap(myUserId, maxAgeMs = 30_000L)) {
                            launch { syncUserGroups(context, force = false) }
                        }
                        launch { fetchAndProcessPendingGroupMessages(context) }
                        launch { resumePendingGroupOutbox(context) }
                        activeOpenGroupId?.let { openGid ->
                            syncMissedGroupEvents(context, openGid)
                            getGroupOverview(context, openGid)
                        }
                    }
                    else -> {}
                }
            }
        }
    }

    private suspend fun handleRealtimeGroupEvent(context: Context, event: RealtimeTableEvent.GroupEventInserted) {
        val groupId = event.groupId?.takeIf { it.isNotBlank() } ?: return
        val record = event.record
        if (record != null) {
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context).orEmpty()
            processAndPersistGroupEventJson(context, token, groupId, record)
        } else {
            val eventId = "${groupId}_${event.groupEventType}_${System.currentTimeMillis()}"
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context).orEmpty()
            val synthetic = JSONObject().apply {
                put("id", eventId)
                put("group_id", groupId)
                put("event_type", event.groupEventType.orEmpty())
                put("actor_id", event.actorId.orEmpty())
                put("target_id", event.targetUserId.orEmpty())
                if (event.meta != null) put("metadata", event.meta)
            }
            processAndPersistGroupEventJson(context, token, groupId, synthetic)
        }

        // Sync overview & debounced group list
        getGroupOverview(context, groupId)
        scheduleRealtimeGroupSync(context)
        _liveGroupUpdates.tryEmit(groupId)
    }

    /**
     * Fetches missed events from group_events where group_id = X and created_at > last_synced_event_at
     * ordered by created_at ASC, persists every row into the local DB as a system message (deduped by event id),
     * and merges into the timeline by created_at.
     */
    suspend fun syncMissedGroupEvents(context: Context, groupId: String) = withContext(Dispatchers.IO) {
        try {
            val cleanGroupId = groupId.trim().replace("\"", "")
            if (cleanGroupId.isBlank()) return@withContext
            val db = database ?: return@withContext
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: return@withContext

            // Warm member cache so actor_id / target_id resolve to names
            getGroupMembersResult(context, cleanGroupId)

            val localGroup = db.groupConversationDao().getGroup(cleanGroupId)
            val lastSynced = localGroup?.lastSyncedEventAt?.takeIf { it.isNotBlank() }

            val resp = SupabaseClient.api.getGroupEventsRaw(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                groupIdFilter = "eq.$cleanGroupId",
                createdAtFilter = lastSynced?.let { "gt.$it" },
                order = "created_at.asc",
                limit = 200
            )

            if (!resp.isSuccessful) {
                Log.w(TAG, "getGroupEventsRaw failed (${resp.code()}): ${resp.errorBody()?.string()}")
                return@withContext
            }

            val rawBody = resp.body()?.string()?.trim().orEmpty()
            if (!rawBody.startsWith("[")) return@withContext
            val arr = JSONArray(rawBody)
            var maxCreatedAt = lastSynced.orEmpty()

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                processAndPersistGroupEventJson(context, token, cleanGroupId, obj)
                val createdAtIso = obj.optString("created_at")
                if (createdAtIso.isNotBlank() && createdAtIso != "null" && createdAtIso > maxCreatedAt) {
                    maxCreatedAt = createdAtIso
                }
            }

            if (maxCreatedAt.isNotBlank() && maxCreatedAt != lastSynced) {
                db.groupConversationDao().updateLastSyncedEventAt(cleanGroupId, maxCreatedAt)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error syncing missed group events for $groupId: ${e.message}")
        }
    }

    private suspend fun processAndPersistGroupEventJson(
        context: Context,
        token: String,
        groupId: String,
        obj: JSONObject
    ) {
        val db = database ?: return
        val cleanGroupId = groupId.trim().replace("\"", "")
        val rawEventId = obj.optString("id").takeIf { it.isNotBlank() && it != "null" }
            ?: "${cleanGroupId}_${obj.optString("event_type")}_${obj.optString("created_at")}"
        val msgId = if (rawEventId.startsWith("evt_")) rawEventId else "evt_$rawEventId"

        if (!processedEventIds.add(msgId)) return
        if (db.groupMessageDao().messageExists(msgId)) return

        val evType = obj.optString("event_type").ifBlank { obj.optString("type") }.lowercase().trim()
        if (evType.isBlank()) return

        val actorId = obj.optString("actor_id").takeIf { it.isNotBlank() && it != "null" }
        val targetId = obj.optString("target_id").ifBlank { obj.optString("target_user_id") }
            .takeIf { it.isNotBlank() && it != "null" }
        val meta = obj.optJSONObject("metadata") ?: obj.optJSONObject("payload")
        val createdAtIso = obj.optString("created_at").takeIf { it.isNotBlank() && it != "null" }
        val eventTimestamp = parseIsoTimestampToMillis(createdAtIso) ?: System.currentTimeMillis()

        val actorName = if (!actorId.isNullOrBlank()) {
            resolveSenderName(context, token, actorId, cleanGroupId)
        } else "A member"
        val targetName = if (!targetId.isNullOrBlank()) {
            resolveSenderName(context, token, targetId, cleanGroupId)
        } else null

        val normalizedType = when (evType) {
            "group_created" -> "created"
            "member_joined", "invite_accepted", "request_approved" -> "joined"
            "member_left", "blocked", "member_blocked" -> "left"
            "member_removed" -> "removed"
            "role_promoted", "admin_promoted" -> "promoted"
            "role_demoted", "admin_demoted" -> "demoted"
            "group_info_updated" -> "info_updated"
            "group_settings_updated" -> "settings_updated"
            "invite_link_reset" -> "invite_reset"
            else -> evType
        }

        val systemText = when (normalizedType) {
            "created" -> "$actorName created this group"
            "joined" -> {
                if (targetName != null && targetId != actorId) {
                    if (evType == "request_approved") "$actorName approved $targetName to join"
                    else "$targetName joined the group"
                } else {
                    "${targetName ?: actorName} joined the group"
                }
            }
            "left" -> "${targetName ?: actorName} left the group"
            "removed" -> if (targetName != null && targetId != actorId) "$actorName removed $targetName" else "${targetName ?: "A member"} was removed"
            "promoted" -> if (targetName != null && targetId != actorId) "$actorName promoted $targetName to admin" else "${targetName ?: actorName} is now an admin"
            "demoted" -> if (targetName != null && targetId != actorId) "$actorName dismissed $targetName as admin" else "${targetName ?: actorName} is no longer an admin"
            "info_updated" -> "$actorName updated the group info"
            "settings_updated" -> {
                val disSec = meta?.optInt("disappearing_seconds", -1) ?: -1
                if (disSec >= 0) {
                    val label = formatDisappearingLabel(disSec)
                    if (disSec == 0) "$actorName turned off disappearing messages"
                    else "$actorName set disappearing messages to $label"
                } else {
                    "$actorName updated group settings"
                }
            }
            "invite_reset" -> "$actorName reset the group invite link"
            else -> return
        }

        val localGroup = db.groupConversationDao().getGroup(cleanGroupId)
        val showJoinNotifs = localGroup?.showJoinNotifications ?: true
        val disSec = localGroup?.disappearingSeconds ?: 0
        val expiresAt = if (disSec > 0) eventTimestamp + disSec * 1000L else null

        val sysMsg = LocalGroupMessage(
            id = msgId,
            groupId = cleanGroupId,
            senderId = "system",
            senderName = "System",
            senderAvatar = null,
            text = systemText,
            messageType = "system",
            eventType = normalizedType,
            timestamp = eventTimestamp,
            expiresAt = expiresAt,
            isOutgoing = false
        )
        db.groupMessageDao().insertMessage(sysMsg)

        if (!createdAtIso.isNullOrBlank()) {
            val currentSynced = localGroup?.lastSyncedEventAt.orEmpty()
            if (createdAtIso > currentSynced) {
                db.groupConversationDao().updateLastSyncedEventAt(cleanGroupId, createdAtIso)
            }
        }

        val shouldShowInPreview = (normalizedType != "joined" && normalizedType != "left") || showJoinNotifs
        if (shouldShowInPreview && eventTimestamp >= (localGroup?.lastMessageTime ?: 0L)) {
            db.groupConversationDao().updateLastMessage(
                groupId = cleanGroupId,
                text = systemText,
                senderName = "",
                time = eventTimestamp,
                unreadDelta = 0
            )
        }
    }

    suspend fun insertSystemMessage(
        groupId: String,
        text: String,
        customId: String? = null,
        eventType: String? = null,
        timestamp: Long = System.currentTimeMillis()
    ) {
        val db = database ?: return
        val cleanGroupId = groupId.trim().replace("\"", "")
        val msgId = customId ?: "sys_${UUID.randomUUID()}"
        if (db.groupMessageDao().messageExists(msgId)) return
        val group = db.groupConversationDao().getGroup(cleanGroupId)
        val disSec = group?.disappearingSeconds ?: 0
        val expiresAt = if (disSec > 0) timestamp + disSec * 1000L else null

        val sysMsg = LocalGroupMessage(
            id = msgId,
            groupId = cleanGroupId,
            senderId = "system",
            senderName = "System",
            senderAvatar = null,
            text = text,
            messageType = "system",
            eventType = eventType,
            timestamp = timestamp,
            expiresAt = expiresAt,
            isOutgoing = false
        )
        db.groupMessageDao().insertMessage(sysMsg)
        db.groupConversationDao().updateLastMessage(
            groupId = cleanGroupId,
            text = text,
            senderName = "",
            time = timestamp,
            unreadDelta = 0
        )
    }

    // ========================================================================
    // 1. LIST / CREATE RPCs
    // ========================================================================

    /**
     * Calls get_my_groups() RPC -> rows:
     * (group_id, name, avatar_url, my_role, my_status [joined|invited|requested],
     *  joined_count, muted_until, notify_level, who_can_send, disappearing_seconds, created_at)
     */
    suspend fun syncUserGroups(context: Context, force: Boolean = false) = withContext(Dispatchers.IO) {
        val myUserIdHint = SupabaseSessionManager.getUserId(context)?.trim().orEmpty()
        if (!force && myUserIdHint.isNotBlank()) {
            val recentlySynced = lastGroupsSyncUid.equals(myUserIdHint, ignoreCase = true) &&
                (System.currentTimeMillis() - lastGroupsSyncAtMs) < MIN_GROUPS_SYNC_INTERVAL_MS
            val recentlyBootstrapped = com.example.data.AppBootstrapManager.hasRecentGroupsBootstrap(myUserIdHint, maxAgeMs = 15_000L)
            if (recentlySynced || recentlyBootstrapped) {
                return@withContext
            }
            if (!syncGroupsMutex.tryLock()) {
                return@withContext
            }
        } else {
            syncGroupsMutex.lock()
        }
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: return@withContext
            val myUserId = SupabaseSessionManager.getUserId(context) ?: return@withContext

            val resp = SupabaseClient.api.getMyGroups(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token
            )

            if (!resp.isSuccessful || resp.body() == null) {
                Log.w(TAG, "get_my_groups RPC failed (${resp.code()}): ${resp.errorBody()?.string()}")
                return@withContext
            }

            val rows = resp.body()!!
            val unreadMentionGroupIds: Set<String> = runCatching {
                val mResp = SupabaseClient.api.getUnreadGroupMentionRows(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = token,
                    recipientIdFilter = "eq.$myUserId"
                )
                if (mResp.isSuccessful) {
                    mResp.body().orEmpty().mapNotNull { it.group_id.trim().takeIf { id -> id.isNotBlank() } }.toSet()
                } else emptySet()
            }.getOrDefault(emptySet())
            persistGroupRows(myUserId, rows, unreadMentionGroupIds)
            lastGroupsSyncUid = myUserId
            lastGroupsSyncAtMs = System.currentTimeMillis()
        } catch (e: Exception) {
            Log.e(TAG, "Error in syncUserGroups (get_my_groups)", e)
        } finally {
            syncGroupsMutex.unlock()
        }
    }

    /**
     * Hydrates the `groups` section returned by `app_bootstrap` (same shape as `get_my_groups`).
     * Buffers rows in memory if the encrypted local database has not unlocked yet so startup
     * persists them instead of issuing a duplicate `get_my_groups` RPC.
     */
    suspend fun applyBootstrapGroupsJson(context: Context, myUserId: String, rawJson: String?): Boolean = withContext(Dispatchers.IO) {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isBlank()) return@withContext false
        if (myUserId.isBlank()) return@withContext false
        val rows: List<com.example.MyGroupRow> = if (trimmed == "null") {
            emptyList()
        } else {
            try {
                val listType = com.squareup.moshi.Types.newParameterizedType(List::class.java, com.example.MyGroupRow::class.java)
                val adapter = com.example.data.AppBootstrapHelper.moshi.adapter<List<com.example.MyGroupRow>>(listType)
                adapter.fromJson(trimmed) ?: return@withContext false
            } catch (_: Exception) {
                return@withContext false
            }
        }
        lastGroupsSyncUid = myUserId
        lastGroupsSyncAtMs = System.currentTimeMillis()
        if (database == null) {
            pendingBootstrapGroups = myUserId to rows
            return@withContext true
        }
        pendingBootstrapGroups = null
        persistGroupRows(myUserId, rows, emptySet())
        true
    }

    private suspend fun persistGroupRows(
        myUserId: String,
        rows: List<com.example.MyGroupRow>,
        unreadMentionGroupIds: Set<String>
    ) {
        val db = database ?: return
        val validIds = mutableListOf<String>()

        for (row in rows) {
            val gid = row.group_id.trim()
            if (gid.isBlank()) continue
            validIds.add(gid)

            val existing = db.groupConversationDao().getGroup(gid)
            val status = row.my_status?.lowercase() ?: "joined"
            val joinedCount = (row.joined_count ?: existing?.memberCount ?: 1).coerceAtLeast(1)
            val mutedEpoch = parseIsoTimestampToMillis(row.muted_until)
            val createdMillis = parseIsoTimestampToMillis(row.created_at) ?: existing?.createdAt ?: System.currentTimeMillis()

            val defaultPreview = when (status) {
                "invited" -> "Invited to join group"
                "requested" -> "Waiting for admin approval"
                else -> "End-to-end encrypted group chat"
            }

            val localConv = LocalGroupConversation(
                id = gid,
                name = row.name.ifBlank { existing?.name ?: "Group Chat" },
                description = existing?.description.orEmpty(),
                avatarUrl = row.avatar_url.orEmpty().ifBlank { existing?.avatarUrl.orEmpty() },
                createdBy = existing?.createdBy.orEmpty(),
                isCreator = existing?.isCreator ?: false,
                myRole = row.my_role ?: existing?.myRole ?: "member",
                myStatus = status,
                memberCount = joinedCount,
                pendingRequestsCount = existing?.pendingRequestsCount ?: 0,
                mutedUntil = mutedEpoch,
                notifyLevel = row.notify_level ?: existing?.notifyLevel ?: "all",
                mediaAutoDownload = existing?.mediaAutoDownload ?: true,
                whoCanSend = row.who_can_send ?: existing?.whoCanSend ?: "everyone",
                whoCanEditInfo = existing?.whoCanEditInfo ?: "admins",
                whoCanAddMembers = existing?.whoCanAddMembers ?: "admins",
                approveNewMembers = existing?.approveNewMembers ?: false,
                showJoinNotifications = existing?.showJoinNotifications ?: true,
                disappearingSeconds = row.disappearing_seconds ?: existing?.disappearingSeconds ?: 0,
                memberListVisibility = existing?.memberListVisibility ?: "members",
                lastMessageText = existing?.lastMessageText?.takeIf {
                    it.isNotBlank() &&
                        !(status == "joined" && (it == "Invited to join group" || it == "Waiting for admin approval"))
                } ?: defaultPreview,
                lastMessageSenderName = existing?.lastMessageSenderName.orEmpty(),
                lastMessageTime = existing?.lastMessageTime ?: createdMillis,
                unreadCount = existing?.unreadCount ?: 0,
                hasUnreadMention = (existing?.hasUnreadMention == true) || unreadMentionGroupIds.contains(gid),
                lastSyncedEventAt = existing?.lastSyncedEventAt.orEmpty(),
                createdAt = createdMillis
            )
            db.groupConversationDao().insertOrUpdate(localConv)

            if (status == "joined") {
                VoiceRoomRealtimeManager.subscribeGroupRealtime(gid)
            }
        }

        if (validIds.isEmpty()) {
            db.groupConversationDao().deleteAllGroups()
        } else {
            db.groupConversationDao().deleteGroupsNotIn(validIds)
        }
        VoiceRoomRealtimeManager.subscribeGroupInbox(myUserId)
    }

    /**
     * Calls create_group(p_name, p_member_ids uuid[], p_description, p_avatar_url) -> group id
     * Max name 60 chars, max 99 extra members.
     * If localAvatarBytes is provided, uploads via upload-to-appwrite (folder group-media/{groupId})
     * and calls update_group_settings({avatar_url}).
     */
    suspend fun createGroup(
        context: Context,
        name: String,
        memberUserIds: List<String>,
        description: String? = null,
        avatarUrl: String? = null,
        localAvatarBytes: ByteArray? = null,
        localAvatarMime: String = "image/jpeg"
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanName = name.trim()
            if (cleanName.isEmpty() || cleanName.length > 60) {
                return@withContext Result.failure(Exception(mapGroupError("invalid_group_name")))
            }

            SupabaseSessionManager.ensureActiveSession(context)
            val myUserId = SupabaseSessionManager.getUserId(context)
                ?: return@withContext Result.failure(Exception("Not logged in"))
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val extraMembers = memberUserIds.map { it.trim() }.filter { it.isNotBlank() && it != myUserId }.distinct()
            if (extraMembers.size > 99) {
                return@withContext Result.failure(Exception(mapGroupError("group_full")))
            }

            val remoteAvatarUrl = if (localAvatarBytes == null && !avatarUrl.isNullOrBlank() && avatarUrl.startsWith("http")) {
                avatarUrl
            } else null

            val resp = SupabaseClient.api.createGroup(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = CreateGroupRequest(
                    p_name = cleanName,
                    p_member_ids = extraMembers,
                    p_description = description?.trim()?.takeIf { it.isNotBlank() },
                    p_avatar_url = remoteAvatarUrl
                )
            )

            if (!resp.isSuccessful) {
                val err = resp.errorBody()?.string()
                return@withContext Result.failure(Exception(mapGroupError(err, "Failed to create group")))
            }

            val bodyStr = resp.body()?.string()?.trim().orEmpty()
            val groupId = parseGroupId(bodyStr)
                ?: return@withContext Result.failure(Exception("Invalid group ID returned from server"))

            var finalAvatarUrl = remoteAvatarUrl.orEmpty()
            if (localAvatarBytes != null && localAvatarBytes.isNotEmpty()) {
                val uploadRes = uploadAndSetGroupAvatar(context, groupId, localAvatarBytes, localAvatarMime)
                if (uploadRes.isSuccess) {
                    finalAvatarUrl = uploadRes.getOrNull().orEmpty()
                }
            }

            val now = System.currentTimeMillis()
            val localGroup = LocalGroupConversation(
                id = groupId,
                name = cleanName,
                description = description?.trim().orEmpty(),
                avatarUrl = finalAvatarUrl,
                createdBy = myUserId,
                isCreator = true,
                myRole = "admin",
                myStatus = "joined",
                memberCount = 1,
                lastMessageText = "Group created",
                lastMessageSenderName = "You",
                lastMessageTime = now,
                createdAt = now
            )
            database?.groupConversationDao()?.insertOrUpdate(localGroup)

            VoiceRoomRealtimeManager.subscribeGroupRealtime(groupId)
            syncUserGroups(context, force = true)
            getGroupOverview(context, groupId)
            syncMissedGroupEvents(context, groupId)

            Result.success(groupId)
        } catch (e: Exception) {
            Log.e(TAG, "Exception creating group", e)
            Result.failure(Exception(mapGroupError(e.message, "Failed to create group")))
        }
    }

    private fun parseGroupId(body: String): String? {
        if (body.isBlank()) return null
        if (!body.startsWith("{") && !body.startsWith("[")) {
            val clean = body.replace("\"", "").trim()
            if (clean.length > 10) return clean
        }
        try {
            val json = JSONObject(body)
            if (json.has("group_id")) return json.getString("group_id")
            if (json.has("id")) return json.getString("id")
        } catch (_: Exception) {}
        return null
    }

    /**
     * Accept group invitation: accept_group_invite(p_group_id)
     */
    suspend fun acceptGroupInvite(context: Context, groupId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val sessionToken = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated. Please log in again."))

            val targetGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.acceptGroupInvite(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = sessionToken,
                body = AcceptGroupInviteRequest(p_group_id = targetGroupId)
            )

            if (resp.isSuccessful) {
                database?.groupConversationDao()?.updateStatus(targetGroupId, "joined")
                VoiceRoomRealtimeManager.subscribeGroupRealtime(targetGroupId)
                syncUserGroups(context, force = true)
                getGroupOverview(context, targetGroupId)
                fetchAndProcessPendingGroupMessages(context)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to accept invite")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to accept invite")))
        }
    }

    /**
     * Decline group invitation: decline_group_invite(p_group_id)
     */
    suspend fun declineGroupInvite(context: Context, groupId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val targetGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.declineGroupInvite(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = DeclineGroupInviteRequest(p_group_id = targetGroupId)
            )

            if (resp.isSuccessful) {
                database?.groupConversationDao()?.deleteGroup(targetGroupId)
                syncUserGroups(context, force = true)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to decline invite")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to decline invite")))
        }
    }

    // ========================================================================
    // 2. GROUP INFO / SETTINGS RPCs
    // ========================================================================

    /**
     * Calls get_group_overview(p_group_id) -> jsonb with name, description, avatar_url,
     * joined_count, pending_requests (admins only), my_role, my_status, muted_until,
     * notify_level, media_auto_download and all group settings.
     * Uses joined_count for every "N members" label.
     */
    suspend fun getGroupOverview(context: Context, groupId: String): Result<GroupOverviewData> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.getGroupOverview(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = GroupIdRequest(p_group_id = cleanGroupId)
            )

            if (!resp.isSuccessful) {
                val err = resp.errorBody()?.string()
                return@withContext Result.failure(Exception(mapGroupError(err, "Failed to load group overview")))
            }

            val rawBody = resp.body()?.string()?.trim().orEmpty()
            val json = when {
                rawBody.startsWith("[") -> JSONArray(rawBody).optJSONObject(0) ?: JSONObject()
                rawBody.startsWith("{") -> JSONObject(rawBody)
                else -> JSONObject()
            }

            val existing = database?.groupConversationDao()?.getGroup(cleanGroupId)
            val myUserId = SupabaseSessionManager.getUserId(context).orEmpty()
            val name = json.optString("name", existing?.name ?: "Group Chat")
            val description = if (json.isNull("description")) "" else json.optString("description", existing?.description.orEmpty())
            val avatarUrl = if (json.isNull("avatar_url")) "" else json.optString("avatar_url", existing?.avatarUrl.orEmpty())
            val createdBy = if (json.isNull("created_by")) existing?.createdBy.orEmpty() else json.optString("created_by", existing?.createdBy.orEmpty())
            val isCreator = if (json.has("is_creator") && !json.isNull("is_creator")) {
                json.optBoolean("is_creator", false)
            } else {
                existing?.isCreator ?: (createdBy.isNotBlank() && createdBy == myUserId)
            }
            val joinedCount = json.optInt("joined_count", existing?.memberCount ?: 1).coerceAtLeast(1)

            val pendingRequests = when (val pr = json.opt("pending_requests")) {
                is Number -> pr.toInt()
                is JSONArray -> pr.length()
                else -> json.optInt("pending_requests_count", existing?.pendingRequestsCount ?: 0)
            }

            val myRole = json.optString("my_role", existing?.myRole ?: "member")
            val myStatus = json.optString("my_status", existing?.myStatus ?: "joined")
            val mutedUntilStr = if (json.isNull("muted_until")) null else json.optString("muted_until")
            val mutedUntil = parseIsoTimestampToMillis(mutedUntilStr)
            val notifyLevel = json.optString("notify_level", existing?.notifyLevel ?: "all")
            val mediaAutoDownload = if (json.has("media_auto_download") && !json.isNull("media_auto_download")) {
                json.optBoolean("media_auto_download", true)
            } else {
                existing?.mediaAutoDownload ?: true
            }

            val whoCanSend = json.optString("who_can_send", existing?.whoCanSend ?: "everyone")
            val whoCanEditInfo = json.optString("who_can_edit_info", existing?.whoCanEditInfo ?: "admins")
            val whoCanAddMembers = json.optString("who_can_add_members", existing?.whoCanAddMembers ?: "admins")
            val approveNewMembers = json.optBoolean("approve_new_members", existing?.approveNewMembers ?: false)
            val showJoinNotifications = json.optBoolean("show_join_notifications", existing?.showJoinNotifications ?: true)
            val disappearingSeconds = json.optInt("disappearing_seconds", existing?.disappearingSeconds ?: 0)
            val memberListVisibility = json.optString("member_list_visibility", existing?.memberListVisibility ?: "members")

            val overview = GroupOverviewData(
                groupId = cleanGroupId,
                name = name,
                description = description,
                avatarUrl = avatarUrl,
                createdBy = createdBy,
                isCreator = isCreator,
                joinedCount = joinedCount,
                pendingRequests = pendingRequests,
                myRole = myRole,
                myStatus = myStatus,
                mutedUntil = mutedUntil,
                notifyLevel = notifyLevel,
                mediaAutoDownload = mediaAutoDownload,
                whoCanSend = whoCanSend,
                whoCanEditInfo = whoCanEditInfo,
                whoCanAddMembers = whoCanAddMembers,
                approveNewMembers = approveNewMembers,
                showJoinNotifications = showJoinNotifications,
                disappearingSeconds = disappearingSeconds,
                memberListVisibility = memberListVisibility
            )

            val updatedLocal = LocalGroupConversation(
                id = cleanGroupId,
                name = name,
                description = description,
                avatarUrl = avatarUrl,
                createdBy = createdBy,
                isCreator = isCreator,
                myRole = myRole,
                myStatus = myStatus,
                memberCount = joinedCount,
                pendingRequestsCount = pendingRequests,
                mutedUntil = mutedUntil,
                notifyLevel = notifyLevel,
                mediaAutoDownload = mediaAutoDownload,
                whoCanSend = whoCanSend,
                whoCanEditInfo = whoCanEditInfo,
                whoCanAddMembers = whoCanAddMembers,
                approveNewMembers = approveNewMembers,
                showJoinNotifications = showJoinNotifications,
                disappearingSeconds = disappearingSeconds,
                memberListVisibility = memberListVisibility,
                lastMessageText = existing?.lastMessageText ?: "End-to-end encrypted group chat",
                lastMessageSenderName = existing?.lastMessageSenderName.orEmpty(),
                lastMessageTime = existing?.lastMessageTime ?: System.currentTimeMillis(),
                unreadCount = existing?.unreadCount ?: 0,
                hasUnreadMention = existing?.hasUnreadMention ?: false,
                lastSyncedEventAt = existing?.lastSyncedEventAt.orEmpty(),
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
            database?.groupConversationDao()?.insertOrUpdate(updatedLocal)

            Result.success(overview)
        } catch (e: Exception) {
            Log.e(TAG, "Error in getGroupOverview", e)
            Result.failure(Exception(mapGroupError(e.message, "Failed to load group overview")))
        }
    }

    /**
     * Calls update_group_settings(p_group_id, p_patch jsonb) with ONLY changed keys.
     */
    suspend fun updateGroupSettings(
        context: Context,
        groupId: String,
        patch: Map<String, Any?>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (patch.isEmpty()) return@withContext Result.success(Unit)
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.updateGroupSettings(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = UpdateGroupSettingsRequest(
                    p_group_id = cleanGroupId,
                    p_patch = patch
                )
            )

            if (resp.isSuccessful) {
                getGroupOverview(context, cleanGroupId)
                syncMissedGroupEvents(context, cleanGroupId)
                syncUserGroups(context, force = true)
                _liveGroupUpdates.tryEmit(cleanGroupId)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to update group settings")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to update group settings")))
        }
    }

    /**
     * Calls update_my_group_prefs(p_group_id, p_muted_until, p_clear_mute, p_notify_level, p_media_auto_download)
     */
    suspend fun updateMyGroupPrefs(
        context: Context,
        groupId: String,
        mutedUntilIso: String? = null,
        clearMute: Boolean? = null,
        notifyLevel: String? = null,
        mediaAutoDownload: Boolean? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.updateMyGroupPrefs(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = UpdateMyGroupPrefsRequest(
                    p_group_id = cleanGroupId,
                    p_muted_until = mutedUntilIso,
                    p_clear_mute = clearMute,
                    p_notify_level = notifyLevel,
                    p_media_auto_download = mediaAutoDownload
                )
            )

            if (resp.isSuccessful) {
                getGroupOverview(context, cleanGroupId)
                syncUserGroups(context, force = true)
                _liveGroupUpdates.tryEmit(cleanGroupId)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to update personal group preferences")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to update personal group preferences")))
        }
    }

    /**
     * Uploads group avatar via upload-to-appwrite edge function (folder group-media/{groupId}),
     * then calls update_group_settings({avatar_url}).
     */
    suspend fun uploadAndSetGroupAvatar(
        context: Context,
        groupId: String,
        fileBytes: ByteArray,
        mimeType: String = "image/jpeg"
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanGroupId = groupId.trim().replace("\"", "")
            val ext = when {
                mimeType.contains("png") -> "png"
                mimeType.contains("webp") -> "webp"
                else -> "jpg"
            }
            val uploadRes = AppwriteUploader.upload(
                context = context,
                fileBytes = fileBytes,
                filename = "group_avatar_${System.currentTimeMillis()}.$ext",
                mimeType = mimeType,
                purpose = "group-media",
                folderSuffix = cleanGroupId
            )

            when (uploadRes) {
                is AppwriteUploader.UploadResult.Success -> {
                    val url = uploadRes.url
                    val patchRes = updateGroupSettings(context, cleanGroupId, mapOf("avatar_url" to url))
                    if (patchRes.isSuccess) {
                        Result.success(url)
                    } else {
                        Result.failure(patchRes.exceptionOrNull() ?: Exception("Failed to update group avatar setting"))
                    }
                }
                is AppwriteUploader.UploadResult.Error -> {
                    Result.failure(Exception(uploadRes.message))
                }
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to upload group avatar")))
        }
    }

    // ========================================================================
    // 3. MEMBERS RPCs
    // ========================================================================

    /**
     * Calls get_group_members(p_group_id) -> (user_id, role, status, joined_at, username, profile_name, avatar_url, presence_status).
     */
    suspend fun getGroupMembersResult(context: Context, groupId: String): Result<List<SupabaseGroupMember>> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))
            val cleanGroupId = groupId.trim().replace("\"", "")

            val resp = SupabaseClient.api.getGroupMembersRpc(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = GroupIdRequest(p_group_id = cleanGroupId)
            )

            if (!resp.isSuccessful) {
                val err = resp.errorBody()?.string()
                return@withContext Result.failure(Exception(mapGroupError(err, "Failed to load group members")))
            }

            val rawList = resp.body().orEmpty()
            val currentUserId = SupabaseSessionManager.getUserId(context)

            // Enrich member list with real profile details from Supabase profiles tables
            val profileLookup = mutableMapOf<String, GroupMemberProfileDetails>()

            try {
                val discResp = SupabaseClient.api.getDiscoverableProfiles(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = token,
                    options = emptyMap()
                )
                if (discResp.isSuccessful) {
                    discResp.body().orEmpty().forEach { dp ->
                        if (dp.auth_user_id.isNotBlank()) {
                            profileLookup[dp.auth_user_id] = GroupMemberProfileDetails(
                                avatarUrl = dp.avatar_url,
                                displayName = dp.profile_name?.takeIf { it.isNotBlank() } ?: dp.username,
                                username = dp.username,
                                isOnline = dp.is_online == true,
                                countryCode = dp.country_code?.takeIf { it.isNotBlank() } ?: dp.country
                            )
                        }
                    }
                }
            } catch (_: Exception) {}

            try {
                val allProfilesRes = SupabaseClient.api.getAllProfiles(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = token
                )
                if (allProfilesRes.isSuccessful) {
                    allProfilesRes.body().orEmpty().forEach { p ->
                        val uid = p.auth_user_id ?: p.id?.toString().orEmpty()
                        if (uid.isNotBlank()) {
                            val existing = profileLookup[uid]
                            profileLookup[uid] = GroupMemberProfileDetails(
                                avatarUrl = p.avatar_url?.takeIf { it.isNotBlank() } ?: existing?.avatarUrl,
                                displayName = p.profile_name?.takeIf { it.isNotBlank() } ?: p.username?.takeIf { it.isNotBlank() } ?: existing?.displayName,
                                username = p.username?.takeIf { it.isNotBlank() } ?: existing?.username,
                                isOnline = existing?.isOnline ?: false,
                                countryCode = p.country_code?.takeIf { it.isNotBlank() } ?: p.country?.takeIf { it.isNotBlank() } ?: existing?.countryCode
                            )
                        }
                    }
                }
            } catch (_: Exception) {}

            val list = rawList.map { m ->
                val info = profileLookup[m.user_id]
                val realAvatar = info?.avatarUrl?.takeIf { it.isNotBlank() } ?: m.avatar_url
                val realName = info?.displayName?.takeIf { it.isNotBlank() } ?: m.profile_name
                val realUsername = info?.username?.takeIf { it.isNotBlank() } ?: m.username
                val realCountry = info?.countryCode?.takeIf { it.isNotBlank() } ?: m.country_code ?: m.country
                val isOnlineUser = if (m.user_id == currentUserId) true else (info?.isOnline == true)

                m.copy(
                    avatar_url = realAvatar,
                    profile_name = realName,
                    username = realUsername,
                    presence_status = if (isOnlineUser) "online" else "offline",
                    country_code = realCountry
                )
            }

            // Cache member names and avatars for message resolution
            val mentionUsers = mutableListOf<MentionUserRow>()
            for (m in list) {
                val displayName = m.profile_name?.takeIf { it.isNotBlank() }
                    ?: m.username?.takeIf { it.isNotBlank() }
                if (!displayName.isNullOrBlank()) {
                    userProfileCache[m.user_id] = displayName to m.avatar_url
                }
                val uname = m.username?.trim()?.lowercase().orEmpty()
                if (m.status.trim().equals("joined", ignoreCase = true) && uname.isNotBlank()) {
                    mentionUsers.add(
                        MentionUserRow(
                            user_id = m.user_id,
                            username = uname,
                            profile_name = m.profile_name ?: uname,
                            avatar_url = m.avatar_url
                        )
                    )
                }
            }
            groupMembersCache[cleanGroupId] = System.currentTimeMillis() to list
            if (mentionUsers.isNotEmpty()) {
                com.example.mentions.MentionsRepository.cacheUsers(mentionUsers)
            }
            Result.success(list)
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching group members via RPC", e)
            Result.failure(Exception(mapGroupError(e.message, "Failed to load group members")))
        }
    }

    suspend fun getCachedOrFetchGroupMembers(context: Context, groupId: String): List<MentionUserRow> = withContext(Dispatchers.IO) {
        val cleanGroupId = groupId.trim().replace("\"", "")
        if (cleanGroupId.isBlank()) return@withContext emptyList()
        val now = System.currentTimeMillis()
        val cached = groupMembersCache[cleanGroupId]
        val members = if (cached != null && (now - cached.first) < MEMBER_CACHE_TTL_MS && cached.second.any { !it.username.isNullOrBlank() }) {
            cached.second
        } else {
            getGroupMembersResult(context, cleanGroupId).getOrNull().orEmpty()
        }
        members
            .filter { it.status.trim().equals("joined", ignoreCase = true) && !it.username.isNullOrBlank() }
            .map { m ->
                MentionUserRow(
                    user_id = m.user_id,
                    username = m.username.orEmpty().trim().lowercase(),
                    profile_name = m.profile_name?.takeIf { it.isNotBlank() } ?: m.username,
                    avatar_url = m.avatar_url
                )
            }
    }

    suspend fun getGroupMembers(context: Context, groupId: String): List<SupabaseGroupMember> {
        return getGroupMembersResult(context, groupId).getOrElse { emptyList() }
    }

    suspend fun addGroupMember(context: Context, groupId: String, userId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.addGroupMember(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = AddGroupMemberRequest(p_group_id = cleanGroupId, p_user_id = userId.trim())
            )

            if (resp.isSuccessful) {
                groupMemberIdsCache.remove(cleanGroupId)
                getGroupOverview(context, cleanGroupId)
                _liveGroupUpdates.tryEmit(cleanGroupId)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to add member")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to add member")))
        }
    }

    suspend fun removeGroupMember(context: Context, groupId: String, userId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val myUserId = SupabaseSessionManager.getUserId(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            if (userId == myUserId) {
                return@withContext leaveGroup(context, cleanGroupId)
            }

            val resp = SupabaseClient.api.removeGroupMember(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = RemoveGroupMemberRequest(p_group_id = cleanGroupId, p_user_id = userId.trim())
            )

            if (resp.isSuccessful) {
                groupMemberIdsCache.remove(cleanGroupId)
                getGroupOverview(context, cleanGroupId)
                _liveGroupUpdates.tryEmit(cleanGroupId)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to remove member")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to remove member")))
        }
    }

    suspend fun setMemberRole(context: Context, groupId: String, userId: String, role: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.setMemberRole(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = SetMemberRoleRequest(
                    p_group_id = cleanGroupId,
                    p_user_id = userId.trim(),
                    p_role = role.lowercase()
                )
            )

            if (resp.isSuccessful) {
                getGroupOverview(context, cleanGroupId)
                _liveGroupUpdates.tryEmit(cleanGroupId)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to update member role")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to update member role")))
        }
    }

    suspend fun approveJoinRequest(context: Context, groupId: String, userId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.approveJoinRequest(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = GroupUserActionRequest(p_group_id = cleanGroupId, p_user_id = userId.trim())
            )

            if (resp.isSuccessful) {
                getGroupOverview(context, cleanGroupId)
                syncUserGroups(context, force = true)
                _liveGroupUpdates.tryEmit(cleanGroupId)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to approve join request")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to approve join request")))
        }
    }

    suspend fun rejectJoinRequest(context: Context, groupId: String, userId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.rejectJoinRequest(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = GroupUserActionRequest(p_group_id = cleanGroupId, p_user_id = userId.trim())
            )

            if (resp.isSuccessful) {
                getGroupOverview(context, cleanGroupId)
                _liveGroupUpdates.tryEmit(cleanGroupId)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to reject join request")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to reject join request")))
        }
    }

    suspend fun leaveGroup(context: Context, groupId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.leaveGroup(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = GroupIdRequest(p_group_id = cleanGroupId)
            )

            if (resp.isSuccessful) {
                database?.groupConversationDao()?.deleteGroup(cleanGroupId)
                database?.groupMessageDao()?.clearGroupMessages(cleanGroupId)
                syncUserGroups(context, force = true)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to leave group")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to leave group")))
        }
    }

    suspend fun blockGroup(context: Context, groupId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.blockGroup(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = GroupIdRequest(p_group_id = cleanGroupId)
            )

            if (resp.isSuccessful) {
                database?.groupConversationDao()?.deleteGroup(cleanGroupId)
                database?.groupMessageDao()?.clearGroupMessages(cleanGroupId)
                syncUserGroups(context, force = true)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to block group")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to block group")))
        }
    }

    suspend fun unblockGroup(context: Context, groupId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.unblockGroup(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = GroupIdRequest(p_group_id = cleanGroupId)
            )

            if (resp.isSuccessful) {
                syncUserGroups(context, force = true)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to unblock group")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to unblock group")))
        }
    }

    suspend fun getMyBlockedGroups(context: Context): Result<List<BlockedGroupRow>> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val resp = SupabaseClient.api.getMyBlockedGroups(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token
            )
            if (resp.isSuccessful) {
                Result.success(resp.body().orEmpty())
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to load blocked groups")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to load blocked groups")))
        }
    }

    suspend fun deleteGroup(context: Context, groupId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.deleteGroup(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = GroupIdRequest(p_group_id = cleanGroupId)
            )

            if (resp.isSuccessful) {
                database?.groupConversationDao()?.deleteGroup(cleanGroupId)
                database?.groupMessageDao()?.clearGroupMessages(cleanGroupId)
                syncUserGroups(context, force = true)
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to delete group")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to delete group")))
        }
    }

    suspend fun reportGroup(
        context: Context,
        groupId: String,
        category: String,
        reason: String,
        evidence: Map<String, Any?>? = null,
        deletionLog: List<Map<String, Any?>>? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.reportGroup(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = ReportGroupRequest(
                    p_group_id = cleanGroupId,
                    p_category = category.trim(),
                    p_reason = reason.trim().ifBlank { category.trim() },
                    p_evidence = evidence,
                    p_deletion_log = deletionLog
                )
            )

            if (resp.isSuccessful) {
                Result.success(Unit)
            } else {
                val errCode = resp.code()
                val errBody = resp.errorBody()?.string().orEmpty()
                android.util.Log.e("GroupChatRepo", "report_group RPC failed ($errCode): $errBody")
                Result.failure(Exception(mapGroupError("[$errCode] $errBody", "Failed to submit group report")))
            }
        } catch (e: Exception) {
            android.util.Log.e("GroupChatRepo", "report_group exception: ${e.message}", e)
            Result.failure(Exception(mapGroupError(e.message, "Failed to submit group report")))
        }
    }

    // ========================================================================
    // 4. INVITE LINK RPCs
    // ========================================================================

    suspend fun getGroupInvite(context: Context, groupId: String): Result<GroupInviteInfo> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.getGroupInvite(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = GroupIdRequest(p_group_id = cleanGroupId)
            )

            if (!resp.isSuccessful) {
                val err = resp.errorBody()?.string()
                return@withContext Result.failure(Exception(mapGroupError(err, "Failed to fetch invite link")))
            }

            val raw = resp.body()?.string()?.trim().orEmpty()
            val (code, enabled) = parseInviteResponse(raw)
            if (code.isBlank()) {
                return@withContext Result.failure(Exception(mapGroupError("invite_disabled", "Invite link is currently disabled")))
            }

            Result.success(
                GroupInviteInfo(
                    code = code,
                    enabled = enabled,
                    deepLink = "funkytalk://group/$code",
                    httpsLink = "https://${BuildConfig.GROUP_INVITE_HOST}/g/$code"
                )
            )
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to fetch invite link")))
        }
    }

    suspend fun resetGroupInvite(context: Context, groupId: String): Result<GroupInviteInfo> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.resetGroupInvite(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = GroupIdRequest(p_group_id = cleanGroupId)
            )

            if (!resp.isSuccessful) {
                val err = resp.errorBody()?.string()
                return@withContext Result.failure(Exception(mapGroupError(err, "Failed to reset invite link")))
            }

            val raw = resp.body()?.string()?.trim().orEmpty()
            val (code, enabled) = parseInviteResponse(raw)
            syncMissedGroupEvents(context, cleanGroupId)
            Result.success(
                GroupInviteInfo(
                    code = code,
                    enabled = enabled,
                    deepLink = "funkytalk://group/$code",
                    httpsLink = "https://${BuildConfig.GROUP_INVITE_HOST}/g/$code"
                )
            )
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to reset invite link")))
        }
    }

    suspend fun setGroupInviteEnabled(context: Context, groupId: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val resp = SupabaseClient.api.setGroupInviteEnabled(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = SetGroupInviteEnabledRequest(p_group_id = cleanGroupId, p_enabled = enabled)
            )

            if (resp.isSuccessful) {
                Result.success(Unit)
            } else {
                val err = resp.errorBody()?.string()
                Result.failure(Exception(mapGroupError(err, "Failed to update invite link status")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to update invite link status")))
        }
    }

    private fun parseInviteResponse(raw: String): Pair<String, Boolean> {
        if (raw.isBlank() || raw == "null") return "" to false
        if (!raw.startsWith("{") && !raw.startsWith("[")) {
            val clean = raw.replace("\"", "").trim()
            return clean to clean.isNotBlank()
        }
        return try {
            val json = if (raw.startsWith("[")) JSONArray(raw).optJSONObject(0) ?: JSONObject() else JSONObject(raw)
            val code = json.optString("invite_code").ifBlank {
                json.optString("code").ifBlank { json.optString("token") }
            }
            val enabled = json.optBoolean("invite_enabled", json.optBoolean("enabled", code.isNotBlank()))
            code to enabled
        } catch (_: Exception) {
            "" to false
        }
    }

    suspend fun previewGroupByInvite(context: Context, code: String): Result<GroupInvitePreview> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanCode = extractCleanInviteCode(code)
            if (cleanCode.isBlank()) {
                return@withContext Result.failure(Exception(mapGroupError("invalid_invite")))
            }

            val resp = SupabaseClient.api.previewGroupByInvite(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = InviteCodeRequest(p_code = cleanCode)
            )

            if (!resp.isSuccessful) {
                val err = resp.errorBody()?.string()
                return@withContext Result.failure(Exception(mapGroupError(err, "Invalid or expired invite link")))
            }

            val raw = resp.body()?.string()?.trim().orEmpty()
            val json = when {
                raw.startsWith("[") -> JSONArray(raw).optJSONObject(0) ?: JSONObject()
                raw.startsWith("{") -> JSONObject(raw)
                else -> JSONObject()
            }

            val groupId = json.optString("group_id").ifBlank { json.optString("id") }
            if (groupId.isBlank() && !json.has("name")) {
                return@withContext Result.failure(Exception(mapGroupError("invalid_invite")))
            }

            Result.success(
                GroupInvitePreview(
                    code = cleanCode,
                    groupId = groupId,
                    name = json.optString("name", "FunkyTalk Group"),
                    description = if (json.isNull("description")) "" else json.optString("description", ""),
                    avatarUrl = if (json.isNull("avatar_url")) "" else json.optString("avatar_url", ""),
                    joinedCount = json.optInt("joined_count", json.optInt("member_count", 1)).coerceAtLeast(1),
                    approveNewMembers = json.optBoolean("approve_new_members", false),
                    myStatus = if (json.isNull("my_status")) null else json.optString("my_status")
                )
            )
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Invalid or expired invite link")))
        }
    }

    suspend fun joinGroupByInvite(context: Context, code: String): Result<JoinGroupByInviteResult> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanCode = extractCleanInviteCode(code)
            val resp = SupabaseClient.api.joinGroupByInvite(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = InviteCodeRequest(p_code = cleanCode)
            )

            if (!resp.isSuccessful) {
                val err = resp.errorBody()?.string()
                return@withContext Result.failure(Exception(mapGroupError(err, "Failed to join group")))
            }

            val raw = resp.body()?.string()?.trim().orEmpty()
            val json = when {
                raw.startsWith("[") -> JSONArray(raw).optJSONObject(0) ?: JSONObject()
                raw.startsWith("{") -> JSONObject(raw)
                else -> JSONObject()
            }

            val groupId = json.optString("group_id").ifBlank { json.optString("id") }
            val status = json.optString("status", "joined").lowercase()

            syncUserGroups(context, force = true)
            if (groupId.isNotBlank() && status == "joined") {
                VoiceRoomRealtimeManager.subscribeGroupRealtime(groupId)
                getGroupOverview(context, groupId)
                fetchAndProcessPendingGroupMessages(context)
            }

            Result.success(JoinGroupByInviteResult(groupId = groupId, status = status))
        } catch (e: Exception) {
            Result.failure(Exception(mapGroupError(e.message, "Failed to join group")))
        }
    }

    fun extractCleanInviteCode(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.contains("/g/")) {
            return trimmed.substringAfterLast("/g/").substringBefore("?").substringBefore("#").substringBefore("/").trim()
        }
        if (trimmed.contains("/group/")) {
            return trimmed.substringAfterLast("/group/").substringBefore("?").substringBefore("#").substringBefore("/").trim()
        }
        if (trimmed.startsWith("funkytalk://")) {
            return trimmed.removePrefix("funkytalk://")
                .removePrefix("group/")
                .removePrefix("g/")
                .substringBefore("?")
                .substringBefore("#")
                .trim('/')
        }
        return trimmed
    }

    // ========================================================================
    // 5. MESSAGING (Optimistic Outbox, E2EE Fan-out, Parallel Decrypt)
    // ========================================================================

    private fun removeOptimisticGroupOverlay(clientId: String) {
        _optimisticGroupMessages.update { list -> list.filterNot { it.id == clientId || it.clientId == clientId } }
    }

    private fun saveLocalGroupMediaFile(
        context: Context,
        messageId: String,
        rawBytes: ByteArray,
        messageType: String,
        mimeType: String? = null
    ): File {
        val ext = EncryptedChatRepository.resolveExtensionForMedia(mimeType.orEmpty(), messageType)
        val uid = ActiveUserManager.getActiveUid(context) ?: "default"
        val localDir = ActiveUserManager.mediaDir(context, uid).apply { mkdirs() }
        val localFile = File(localDir, "group_$messageId.$ext")
        localFile.writeBytes(rawBytes)
        return localFile
    }

    /**
     * Fast member-ID fetch for send fan-out: avoids scanning global profile tables and uses a short TTL cache.
     */
    private suspend fun getJoinedMemberIdsForSend(
        token: String,
        groupId: String,
        myUserId: String
    ): Result<List<String>> {
        val now = System.currentTimeMillis()
        val cached = groupMemberIdsCache[groupId]
        if (cached != null && (now - cached.first) < MEMBER_CACHE_TTL_MS) {
            return Result.success((cached.second + myUserId).distinct().filter { it.isNotBlank() })
        }

        val resp = SupabaseClient.api.getGroupMembersRpc(
            apiKey = BuildConfig.SUPABASE_ANON_KEY,
            auth = token,
            body = GroupIdRequest(p_group_id = groupId)
        )
        if (!resp.isSuccessful) {
            val err = resp.errorBody()?.string()
            return Result.failure(Exception(mapGroupError(err, "Failed to load group members")))
        }
        val rawMembers = resp.body().orEmpty()
        rawMembers.forEach { m ->
            val displayName = m.profile_name?.takeIf { it.isNotBlank() } ?: m.username?.takeIf { it.isNotBlank() }
            if (!displayName.isNullOrBlank()) {
                userProfileCache[m.user_id] = displayName to m.avatar_url
            }
        }
        if (rawMembers.isNotEmpty() && groupMembersCache[groupId]?.second.isNullOrEmpty()) {
            groupMembersCache[groupId] = now to rawMembers
        }
        val ids = (rawMembers
            .filter { it.status.trim().equals("joined", ignoreCase = true) }
            .map { it.user_id } + myUserId)
            .filter { it.isNotBlank() }
            .distinct()
        groupMemberIdsCache[groupId] = now to ids
        return Result.success(ids)
    }

    /**
     * Fetches recipient public keys in parallel, honoring a 10-minute in-memory TTL cache.
     */
    private suspend fun fetchMemberPublicKeysParallel(
        token: String,
        memberUserIds: List<String>
    ): Map<String, String> = coroutineScope {
        val now = System.currentTimeMillis()
        val result = HashMap<String, String>(memberUserIds.size)
        val missing = mutableListOf<String>()

        for (uid in memberUserIds) {
            val cached = publicKeyCache[uid]
            if (cached != null && (now - cached.first) < KEY_CACHE_TTL_MS && cached.second.isNotBlank()) {
                result[uid] = cached.second
            } else {
                missing.add(uid)
            }
        }

        if (missing.isNotEmpty()) {
            val fetchedPairs = missing.map { uid ->
                async(Dispatchers.IO) {
                    try {
                        val keyResp = SupabaseClient.api.getUserPublicKey(
                            apiKey = BuildConfig.SUPABASE_ANON_KEY,
                            auth = token,
                            userIdFilter = "eq.$uid"
                        )
                        val pubKey = keyResp.body()?.firstOrNull()?.identity_public_key
                        if (!pubKey.isNullOrBlank()) {
                            publicKeyCache[uid] = System.currentTimeMillis() to pubKey
                            uid to pubKey
                        } else {
                            null
                        }
                    } catch (_: Exception) {
                        null
                    }
                }
            }.awaitAll()
            fetchedPairs.filterNotNull().forEach { (uid, key) -> result[uid] = key }
        }
        result
    }

    /**
     * Optimistic instant enqueue for group text messages.
     */
    fun enqueueSendGroupMessage(
        context: Context,
        groupId: String,
        text: String,
        mentionedUserIds: List<String> = emptyList(),
        replyToMessage: LocalGroupMessage? = null,
        tapElapsedMs: Long = ChatTimingTracker.nowMs()
    ): String {
        val appContext = context.applicationContext
        val cleanGroupId = groupId.trim().replace("\"", "")
        val clientId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val myUserId = SupabaseSessionManager.getUserId(appContext)
            ?: ActiveUserManager.getActiveUid(appContext)
            .orEmpty()
        ChatTimingTracker.markTap(clientId, tapElapsedMs)

        val firebaseUser = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser }.getOrNull()
        val myName = firebaseUser?.displayName ?: "You"
        val myAvatar = firebaseUser?.photoUrl?.toString()
        val cleanMentions = mentionedUserIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val disSec = _joinedGroups.value.firstOrNull { it.id == cleanGroupId }?.disappearingSeconds ?: 0
        val expiresAt = if (disSec > 0) now + disSec * 1000L else null

        val optimisticMsg = LocalGroupMessage(
            id = clientId,
            groupId = cleanGroupId,
            senderId = myUserId,
            senderName = myName,
            senderAvatar = myAvatar,
            text = text,
            messageType = "text",
            timestamp = now,
            expiresAt = expiresAt,
            isOutgoing = true,
            mentionsJson = JSONArray(cleanMentions).toString(),
            isMentioned = false,
            replyToMessageId = replyToMessage?.id,
            replyToSenderId = replyToMessage?.senderId,
            replyToSenderName = replyToMessage?.senderName,
            replyToPreview = replyToMessage?.text?.take(120),
            clientId = clientId,
            status = LocalMessageStatus.SENDING
        )

        _optimisticGroupMessages.update { it + optimisticMsg }

        scope.launch(Dispatchers.IO) {
            val db = database ?: run {
                _optimisticGroupMessages.update { list ->
                    list.map { if (it.id == clientId) it.copy(status = LocalMessageStatus.FAILED, failReason = "Chat vault is locked") else it }
                }
                return@launch
            }
            val groupDisSec = db.groupConversationDao().getGroup(cleanGroupId)?.disappearingSeconds ?: disSec
            val persisted = if (groupDisSec > 0 && expiresAt == null) {
                optimisticMsg.copy(expiresAt = now + groupDisSec * 1000L)
            } else {
                optimisticMsg
            }
            db.groupMessageDao().insertMessage(persisted)
            com.example.service.ChatBackupScheduler.onLocalChatDataChanged(appContext)
            removeOptimisticGroupOverlay(clientId)
            db.groupConversationDao().updateLastMessage(
                groupId = cleanGroupId,
                text = text,
                senderName = "You",
                time = now,
                unreadDelta = 0
            )
            dispatchGroupOutboxMessage(appContext, clientId, allowAutoRetry = true)
        }
        return clientId
    }

    /**
     * Optimistic instant enqueue for encrypted group photo or voice messages.
     */
    fun enqueueSendGroupMediaMessage(
        context: Context,
        groupId: String,
        rawBytes: ByteArray,
        mimeType: String = "image/jpeg",
        messageType: String = "image",
        caption: String? = null,
        durationSeconds: Int? = null,
        replyToMessage: LocalGroupMessage? = null,
        tapElapsedMs: Long = ChatTimingTracker.nowMs()
    ): String {
        val appContext = context.applicationContext
        val cleanGroupId = groupId.trim().replace("\"", "")
        val clientId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val effectiveType = when (messageType.lowercase()) {
            "voice", "video", "audio" -> messageType.lowercase()
            else -> "image"
        }
        val cleanCaption = caption?.replace("\n", " ")?.replace("|", " ")?.trim()?.takeIf { it.isNotBlank() }
        val displayLabel = when (effectiveType) {
            "voice" -> "Voice message|${(durationSeconds ?: 0).coerceAtLeast(0)}"
            "video" -> if (cleanCaption != null) "Video|${(durationSeconds ?: 0).coerceAtLeast(0)}|$cleanCaption" else "Video|${(durationSeconds ?: 0).coerceAtLeast(0)}"
            "audio" -> "Audio|${(durationSeconds ?: 0).coerceAtLeast(0)}|${cleanCaption ?: "Audio"}"
            else -> cleanCaption ?: "Photo"
        }
        val myUserId = SupabaseSessionManager.getUserId(appContext)
            ?: ActiveUserManager.getActiveUid(appContext)
            .orEmpty()
        ChatTimingTracker.markTap(clientId, tapElapsedMs)

        val firebaseUser = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser }.getOrNull()
        val myName = firebaseUser?.displayName ?: "You"
        val myAvatar = firebaseUser?.photoUrl?.toString()
        val disSec = _joinedGroups.value.firstOrNull { it.id == cleanGroupId }?.disappearingSeconds ?: 0
        val expiresAt = if (disSec > 0) now + disSec * 1000L else null

        val optimisticMsg = LocalGroupMessage(
            id = clientId,
            groupId = cleanGroupId,
            senderId = myUserId,
            senderName = myName,
            senderAvatar = myAvatar,
            text = displayLabel,
            messageType = effectiveType,
            localMediaPath = null,
            mimeType = mimeType,
            timestamp = now,
            expiresAt = expiresAt,
            isOutgoing = true,
            replyToMessageId = replyToMessage?.id,
            replyToSenderId = replyToMessage?.senderId,
            replyToSenderName = replyToMessage?.senderName,
            replyToPreview = replyToMessage?.text?.take(120),
            clientId = clientId,
            status = LocalMessageStatus.SENDING
        )

        _optimisticGroupMessages.update { it + optimisticMsg }

        scope.launch(Dispatchers.IO) {
            val localFile = runCatching { saveLocalGroupMediaFile(appContext, clientId, rawBytes, effectiveType, mimeType) }.getOrNull()
            val db = database ?: run {
                _optimisticGroupMessages.update { list ->
                    list.map {
                        if (it.id == clientId) it.copy(
                            localMediaPath = localFile?.absolutePath,
                            status = LocalMessageStatus.FAILED,
                            failReason = "Chat vault is locked"
                        ) else it
                    }
                }
                return@launch
            }
            val groupDisSec = db.groupConversationDao().getGroup(cleanGroupId)?.disappearingSeconds ?: disSec
            val persisted = optimisticMsg.copy(
                localMediaPath = localFile?.absolutePath,
                expiresAt = if (groupDisSec > 0) now + groupDisSec * 1000L else expiresAt
            )
            db.groupMessageDao().insertMessage(persisted)
            removeOptimisticGroupOverlay(clientId)
            db.groupConversationDao().updateLastMessage(
                groupId = cleanGroupId,
                text = displayLabel,
                senderName = "You",
                time = now,
                unreadDelta = 0
            )
            dispatchGroupOutboxMessage(appContext, clientId, allowAutoRetry = true)
        }
        return clientId
    }

    fun retryGroupMessage(context: Context, messageId: String) {
        val appContext = context.applicationContext
        scope.launch(Dispatchers.IO) {
            val db = database ?: return@launch
            val existing = db.groupMessageDao().getMessageById(messageId)
                ?: db.groupMessageDao().getMessageByClientId(messageId)
                ?: return@launch
            db.groupMessageDao().updateMessageStatus(
                id = existing.id,
                status = LocalMessageStatus.SENDING,
                failReason = null,
                retryCount = existing.retryCount,
                nextRetryAt = 0L
            )
            dispatchGroupOutboxMessage(appContext, existing.id, allowAutoRetry = true)
        }
    }

    suspend fun deleteGroupMessage(context: Context, messageId: String) = withContext(Dispatchers.IO) {
        removeOptimisticGroupOverlay(messageId)
        val db = database ?: return@withContext
        val existing = db.groupMessageDao().getMessageById(messageId)
            ?: db.groupMessageDao().getMessageByClientId(messageId)
        if (existing != null) {
            db.groupMessageDao().deleteMessageAndRefreshGroup(
                messageId = existing.id,
                groupId = existing.groupId,
                groupDao = db.groupConversationDao()
            )
        } else {
            db.groupMessageDao().deleteMessage(messageId)
        }
    }

    suspend fun resumePendingGroupOutbox(context: Context, fromColdStart: Boolean = false) = withContext(Dispatchers.IO) {
        outboxResumeMutex.withLock {
            val db = database ?: return@withLock
            val pending = db.groupMessageDao().getPendingOutgoingMessages()
            if (pending.isEmpty()) return@withLock

            val online = AppNetworkManager.checkConnection(context)
            if (!online) {
                if (fromColdStart) {
                    pending.filter { it.status == LocalMessageStatus.SENDING }.forEach { msg ->
                        db.groupMessageDao().updateMessageStatus(
                            id = msg.id,
                            status = LocalMessageStatus.FAILED,
                            failReason = "No internet connection",
                            retryCount = msg.retryCount,
                            nextRetryAt = 0L
                        )
                    }
                }
                return@withLock
            }

            for (msg in pending) {
                val trackId = msg.clientId?.takeIf { it.isNotBlank() } ?: msg.id
                if (activeGroupSendIds.contains(trackId)) continue
                db.groupMessageDao().updateMessageStatus(
                    id = msg.id,
                    status = LocalMessageStatus.SENDING,
                    failReason = null,
                    retryCount = msg.retryCount,
                    nextRetryAt = 0L
                )
                dispatchGroupOutboxMessage(context.applicationContext, msg.id, allowAutoRetry = false)
            }
        }
    }

    private fun isPermanentGroupSendFailure(err: Throwable): Boolean {
        val msg = err.message?.lowercase().orEmpty()
        return msg.contains("no longer a member") ||
            msg.contains("not_a_member") ||
            msg.contains("only admins can send") ||
            msg.contains("only_admins_can_send") ||
            msg.contains("blocked") ||
            msg.contains("not logged in") ||
            msg.contains("not authenticated") ||
            msg.contains("http 401") ||
            msg.contains("http 403") ||
            msg.contains("missing media") ||
            msg.contains("no member public keys") ||
            msg.contains("too_many_mentions") ||
            msg.contains("mention up to 5")
    }

    private suspend fun dispatchGroupOutboxMessage(
        context: Context,
        messageId: String,
        allowAutoRetry: Boolean
    ): Result<SendGroupMessageOutcome> {
        val db = database ?: return Result.failure(IllegalStateException("Chat vault is locked"))
        val initialRow = db.groupMessageDao().getMessageById(messageId)
            ?: db.groupMessageDao().getMessageByClientId(messageId)
            ?: return Result.failure(IllegalStateException("Message deleted"))

        val clientId = initialRow.clientId?.takeIf { it.isNotBlank() } ?: initialRow.id
        if (!activeGroupSendIds.add(clientId)) {
            return Result.success(SendGroupMessageOutcome(messageId = initialRow.id, skippedCount = 0))
        }
        val mutex = groupSendMutexes.getOrPut(initialRow.groupId) { Mutex() }

        return try {
            mutex.withLock {
                var attempt = 0
                val maxAttempts = if (allowAutoRetry) MAX_AUTO_RETRIES else 1
                var lastErr: Throwable = IOException("Failed to send group message")

                while (attempt < maxAttempts) {
                    val currentRow = db.groupMessageDao().getMessageByClientId(clientId)
                        ?: db.groupMessageDao().getMessageById(messageId)
                        ?: return@withLock Result.failure(IllegalStateException("Message deleted"))
                    if (currentRow.status == LocalMessageStatus.SENT) {
                        return@withLock Result.success(SendGroupMessageOutcome(messageId = currentRow.id, skippedCount = 0))
                    }

                    if (!AppNetworkManager.checkConnection(context)) {
                        db.groupMessageDao().updateMessageStatus(
                            id = currentRow.id,
                            status = LocalMessageStatus.FAILED,
                            failReason = "No internet connection",
                            retryCount = currentRow.retryCount,
                            nextRetryAt = 0L
                        )
                        return@withLock Result.failure(IOException("No internet connection"))
                    }

                    val attemptRes = executeGroupSendAttempt(context, db, currentRow, clientId)
                    if (attemptRes.isSuccess) {
                        val outcome = attemptRes.getOrThrow()
                        db.groupMessageDao().promoteOptimisticMessage(clientId, outcome.messageId)
                        return@withLock Result.success(outcome)
                    }

                    val err = attemptRes.exceptionOrNull() ?: IOException("Unknown error")
                    lastErr = err
                    if (isPermanentGroupSendFailure(err)) {
                        val mappedErr = mapGroupError(err.message, "Message could not be sent")
                        db.groupMessageDao().updateMessageStatus(
                            id = currentRow.id,
                            status = LocalMessageStatus.FAILED,
                            failReason = mappedErr,
                            retryCount = currentRow.retryCount + 1,
                            nextRetryAt = 0L
                        )
                        _groupSendErrorEvents.tryEmit(mappedErr)
                        return@withLock Result.failure(err)
                    }

                    attempt++
                    val nextRetryCount = currentRow.retryCount + 1
                    val backoffMs = minOf(15_000L, 1200L * (1 shl (attempt - 1).coerceAtMost(3)))
                    if (attempt < maxAttempts) {
                        db.groupMessageDao().updateMessageStatus(
                            id = currentRow.id,
                            status = LocalMessageStatus.SENDING,
                            failReason = null,
                            retryCount = nextRetryCount,
                            nextRetryAt = System.currentTimeMillis() + backoffMs
                        )
                        delay(backoffMs)
                    } else {
                        db.groupMessageDao().updateMessageStatus(
                            id = currentRow.id,
                            status = LocalMessageStatus.FAILED,
                            failReason = mapGroupError(err.message, "Message could not be sent"),
                            retryCount = nextRetryCount,
                            nextRetryAt = 0L
                        )
                    }
                }
                Result.failure(lastErr)
            }
        } finally {
            activeGroupSendIds.remove(clientId)
        }
    }

    private suspend fun executeGroupSendAttempt(
        context: Context,
        db: EncryptedChatDatabase,
        msg: LocalGroupMessage,
        clientId: String
    ): Result<SendGroupMessageOutcome> {
        return try {
            val activeUid = SupabaseSessionManager.ensureActiveSession(context)
            val myUserId = activeUid ?: SupabaseSessionManager.getUserId(context)
                ?: return Result.failure(Exception("Not logged in"))
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return Result.failure(Exception("Not authenticated"))

            val cleanGroupId = msg.groupId.trim().replace("\"", "")
            E2EEManager.ensureIdentityKeyInitialized(context)

            val isMedia = msg.messageType in listOf("image", "voice", "video", "audio")
            var resolvedStoragePath = msg.storagePath
            var keyB64 = msg.mediaKey
            var nonceB64 = msg.mediaNonce
            val mimeType = msg.mimeType ?: when (msg.messageType) {
                "video" -> "video/mp4"
                "voice", "audio" -> "audio/mp4"
                else -> "image/jpeg"
            }

            if (isMedia && (resolvedStoragePath.isNullOrBlank() || keyB64.isNullOrBlank() || nonceB64.isNullOrBlank())) {
                val localPath = msg.localMediaPath
                    ?: return Result.failure(Exception("Missing media file on device"))
                val file = File(localPath)
                if (!file.exists()) {
                    return Result.failure(Exception("Missing media file on device"))
                }
                val rawBytes = withContext(Dispatchers.IO) { file.readBytes() }
                val encResult = withContext(Dispatchers.Default) {
                    E2EEMediaManager.encryptMediaPayload(rawBytes)
                }
                val uploadResult = AppwriteUploader.uploadWithToken(
                    token = token,
                    fileBytes = encResult.ciphertextBytes,
                    filename = "$clientId.bin",
                    mimeType = "application/octet-stream",
                    purpose = "group-media",
                    folderSuffix = cleanGroupId,
                    maxRetries = 1
                )
                val mediaUrl = when (uploadResult) {
                    is AppwriteUploader.UploadResult.Success -> uploadResult.url
                    is AppwriteUploader.UploadResult.Error -> return Result.failure(Exception(uploadResult.message))
                }
                resolvedStoragePath = mediaUrl
                keyB64 = Base64.encodeToString(encResult.keyBytes, Base64.NO_WRAP)
                nonceB64 = Base64.encodeToString(encResult.nonceBytes, Base64.NO_WRAP)
                db.groupMessageDao().insertMessage(
                    msg.copy(
                        storagePath = resolvedStoragePath,
                        mediaKey = keyB64,
                        mediaNonce = nonceB64
                    )
                )
            }

            // 1. Fetch joined member IDs (cached with short TTL; skips full profile directory queries)
            val memberIds = getJoinedMemberIdsForSend(token, cleanGroupId, myUserId).getOrElse {
                return Result.failure(it)
            }

            // 1b. Resolve mentioned @username tokens (and @everyone for admins)
            val textForMentions = if (isMedia) {
                val parts = msg.text.split("|")
                when (msg.messageType) {
                    "image" -> msg.text.takeIf { !it.equals("Photo", ignoreCase = true) }?.trim().orEmpty()
                    "video" -> parts.getOrNull(2)?.trim().orEmpty()
                    else -> ""
                }
            } else msg.text
            val rawTypedTokens = com.example.mentions.MentionsHelper.extractMentionedUsernames(
                textForMentions,
                includeEveryone = true
            )
            val resolvedMentionUserIds = linkedSetOf<String>()
            parseMentionsJson(msg.mentionsJson).forEach { uid ->
                if (uid.isNotBlank() && uid != myUserId) resolvedMentionUserIds.add(uid)
            }
            if (rawTypedTokens.isNotEmpty()) {
                val cachedGroupMembers = groupMembersCache[cleanGroupId]?.second.orEmpty()
                val isSenderAdmin = db.groupConversationDao().getGroup(cleanGroupId)?.myRole?.equals("admin", ignoreCase = true) == true ||
                    cachedGroupMembers.firstOrNull { it.user_id == myUserId }?.role?.equals("admin", ignoreCase = true) == true
                if ("everyone" in rawTypedTokens && isSenderAdmin) {
                    memberIds.forEach { uid -> if (uid != myUserId) resolvedMentionUserIds.add(uid) }
                }
                val specificUsernames = rawTypedTokens.filter { it != "everyone" }
                if (specificUsernames.isNotEmpty()) {
                    val usernameToUid = mutableMapOf<String, String>()
                    cachedGroupMembers.forEach { m ->
                        val uname = m.username?.trim()?.lowercase()
                        if (!uname.isNullOrBlank() && m.status.trim().equals("joined", ignoreCase = true)) {
                            usernameToUid[uname] = m.user_id
                        }
                    }
                    if (specificUsernames.any { !usernameToUid.containsKey(it) }) {
                        val scopeMembers = getCachedOrFetchGroupMembers(context, cleanGroupId)
                        scopeMembers.forEach { m ->
                            val uname = m.username.trim().lowercase()
                            if (uname.isNotBlank()) usernameToUid[uname] = m.user_id
                        }
                    }
                    specificUsernames.forEach { uname ->
                        val targetUid = usernameToUid[uname]
                        if (!targetUid.isNullOrBlank() && targetUid != myUserId) {
                            resolvedMentionUserIds.add(targetUid)
                        }
                    }
                }
            }
            val finalMentionedIds = resolvedMentionUserIds.filter { it in memberIds && it != myUserId }
            val finalMentionedSet = finalMentionedIds.toSet()

            // 2. Build plaintext envelope (unchanged E2EE format)
            val payloadToEncrypt = if (isMedia) {
                val parts = msg.text.split("|")
                val parsedDurationSec = when (msg.messageType) {
                    "voice", "video", "audio" -> parts.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0)
                    else -> null
                }
                val cleanCaption = when (msg.messageType) {
                    "image" -> msg.text.takeIf { !it.equals("Photo", ignoreCase = true) }?.replace("\n", " ")?.trim()?.takeIf { it.isNotBlank() }
                    "video" -> parts.getOrNull(2)?.replace("\n", " ")?.trim()?.takeIf { it.isNotBlank() }
                    else -> null
                }
                val audioTitle = if (msg.messageType == "audio") {
                    parts.getOrNull(2)?.replace("\n", " ")?.trim()?.takeIf { it.isNotBlank() }
                } else null

                JSONObject().apply {
                    put("storage_path", resolvedStoragePath.orEmpty())
                    put("media_key", keyB64.orEmpty())
                    put("media_nonce", nonceB64.orEmpty())
                    put("mime_type", mimeType)
                    put("message_type", msg.messageType)
                    if (parsedDurationSec != null) put("duration_seconds", parsedDurationSec)
                    if (cleanCaption != null) put("caption", cleanCaption)
                    if (audioTitle != null) put("file_name", audioTitle)
                }.toString()
            } else {
                if (finalMentionedIds.isNotEmpty() || !msg.replyToMessageId.isNullOrBlank()) {
                    JSONObject().apply {
                        put("__e2ee_v2", true)
                        put("text", msg.text)
                        put("mentions", JSONArray(finalMentionedIds))
                        if (!msg.replyToMessageId.isNullOrBlank()) {
                            put("reply_to_id", msg.replyToMessageId)
                            put("reply_to_sender_id", msg.replyToSenderId.orEmpty())
                            put("reply_to_sender_name", msg.replyToSenderName.orEmpty())
                            put("reply_to_text", msg.replyToPreview.orEmpty())
                        }
                    }.toString()
                } else {
                    msg.text
                }
            }

            // 3. Fetch missing public keys in parallel, then fan-out HPKE encrypt on Dispatchers.Default
            val pubKeys = fetchMemberPublicKeysParallel(token, memberIds)
            var skippedNoKeyCount = 0
            for (uid in memberIds) {
                if (pubKeys[uid].isNullOrBlank() && uid != myUserId) {
                    skippedNoKeyCount++
                }
            }

            val encStartMs = ChatTimingTracker.nowMs()
            val recipientsPayload = withContext(Dispatchers.Default) {
                memberIds.mapNotNull { uid ->
                    val pubKey = pubKeys[uid]
                    if (pubKey.isNullOrBlank()) null
                    else {
                        val ciphertext = E2EEManager.encryptMessage(pubKey, payloadToEncrypt)
                        GroupRecipientPayload(
                            recipient_id = uid,
                            ciphertext = ciphertext,
                            nonce = if (uid == myUserId) clientId else UUID.randomUUID().toString(),
                            storage_path = resolvedStoragePath,
                            mentioned = if (uid != myUserId && finalMentionedSet.contains(uid)) true else null
                        )
                    }
                }
            }
            val encryptDurationMs = (ChatTimingTracker.nowMs() - encStartMs).coerceAtLeast(0L)
            ChatTimingTracker.logEncrypt("GROUP", clientId, encryptDurationMs, recipientsPayload.size)

            if (recipientsPayload.isEmpty()) {
                return Result.failure(Exception("Could not encrypt message: no member public keys registered"))
            }

            // 4. Call send_group_message RPC (exact existing RPC contract)
            val sendStartMs = ChatTimingTracker.nowMs()
            val sendResp = SupabaseClient.api.sendGroupMessage(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                body = SendGroupMessageRequest(
                    p_group_id = cleanGroupId,
                    p_message_type = if (msg.messageType == "voice") "voice" else if (msg.messageType == "image") "image" else msg.messageType,
                    p_recipients = recipientsPayload
                )
            )
            val sendDurationMs = (ChatTimingTracker.nowMs() - sendStartMs).coerceAtLeast(0L)

            if (!sendResp.isSuccessful) {
                ChatTimingTracker.logSendRequest("GROUP", clientId, sendDurationMs, success = false)
                val err = sendResp.errorBody()?.string()
                return Result.failure(Exception(mapGroupError(err, "Failed to send group message")))
            }

            val rawResp = sendResp.body()?.string()?.trim().orEmpty()
            val serverMessageId = parseGroupId(rawResp) ?: clientId
            ChatTimingTracker.logSendRequest("GROUP", clientId, sendDurationMs, success = true)

            Result.success(SendGroupMessageOutcome(messageId = serverMessageId, skippedCount = skippedNoKeyCount))
        } catch (e: Exception) {
            Log.w(TAG, "Group send attempt failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun sendGroupMessage(
        context: Context,
        groupId: String,
        text: String,
        messageType: String = "text",
        storagePath: String? = null,
        mentionedUserIds: List<String> = emptyList(),
        replyToMessage: LocalGroupMessage? = null
    ): Result<SendGroupMessageOutcome> = withContext(Dispatchers.IO) {
        val cleanGroupId = groupId.trim().replace("\"", "")
        val clientId = enqueueSendGroupMessage(
            context = context,
            groupId = cleanGroupId,
            text = text,
            mentionedUserIds = mentionedUserIds,
            replyToMessage = replyToMessage
        )
        // Wait briefly for room row if needed, then await completion via outbox helper
        repeat(10) {
            if (database?.groupMessageDao()?.getMessageByClientId(clientId) != null) return@repeat
            delay(10)
        }
        val row = database?.groupMessageDao()?.getMessageByClientId(clientId)
        if (row?.status == LocalMessageStatus.SENT) {
            Result.success(SendGroupMessageOutcome(messageId = row.id, skippedCount = 0))
        } else {
            dispatchGroupOutboxMessage(context.applicationContext, clientId, allowAutoRetry = false)
        }
    }

    suspend fun sendGroupMediaMessage(
        context: Context,
        groupId: String,
        rawBytes: ByteArray,
        mimeType: String = "image/jpeg",
        messageType: String = "image",
        caption: String? = null,
        durationSeconds: Int? = null
    ): Result<SendGroupMessageOutcome> = withContext(Dispatchers.IO) {
        val cleanGroupId = groupId.trim().replace("\"", "")
        val clientId = enqueueSendGroupMediaMessage(
            context = context,
            groupId = cleanGroupId,
            rawBytes = rawBytes,
            mimeType = mimeType,
            messageType = messageType,
            caption = caption,
            durationSeconds = durationSeconds
        )
        repeat(10) {
            if (database?.groupMessageDao()?.getMessageByClientId(clientId) != null) return@repeat
            delay(10)
        }
        val row = database?.groupMessageDao()?.getMessageByClientId(clientId)
        if (row?.status == LocalMessageStatus.SENT) {
            Result.success(SendGroupMessageOutcome(messageId = row.id, skippedCount = 0))
        } else {
            dispatchGroupOutboxMessage(context.applicationContext, clientId, allowAutoRetry = false)
        }
    }

    /**
     * Drains pending rows from group_message_recipients (recipient_id = my uid).
     * Decrypts rows concurrently on background threads, inserts immediately without blocking on profile sync,
     * deduplicates echoes against optimistic rows, and deletes inbox rows asynchronously.
     */
    suspend fun drainPendingGroupMessages(context: Context) = fetchAndProcessPendingGroupMessages(context)

    suspend fun fetchAndProcessPendingGroupMessages(context: Context) = withContext(Dispatchers.IO) {
        var fetchedCount = 0
        var savedCount = 0
        var failedCount = 0
        var lastError: String? = null

        try {
            val myUserId = SupabaseSessionManager.getUserId(context) ?: return@withContext
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: return@withContext

            val resp = SupabaseClient.api.getPendingGroupMessageRecipients(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                recipientIdFilter = "eq.$myUserId"
            )

            if (!resp.isSuccessful) {
                lastError = "HTTP ${resp.code()}: ${resp.message()}"
                Log.w(TAG, "fetchAndProcessPendingGroupMessages failed: $lastError")
                InboxDrainTracker.recordDrainResult(0, 0, 0, lastError)
                return@withContext
            }

            val pendingList = resp.body() ?: emptyList()
            fetchedCount = pendingList.size
            if (pendingList.isEmpty()) {
                InboxDrainTracker.recordDrainResult(0, 0, 0, null)
                return@withContext
            }

            Log.d(TAG, "Draining $fetchedCount pending group_message_recipients rows")
            val semaphore = Semaphore(4)
            val outcomes = coroutineScope {
                pendingList.map { row ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            try {
                                processSingleRecipientRow(context, token, myUserId, row)
                            } catch (e: Exception) {
                                lastError = e.message
                                Log.w(TAG, "Exception processing group recipient row ${row.id}: ${e.message}")
                                false
                            }
                        }
                    }
                }.awaitAll()
            }
            savedCount = outcomes.count { it }
            failedCount = outcomes.count { !it }
        } catch (e: Exception) {
            lastError = e.message
            Log.e(TAG, "Error in fetchAndProcessPendingGroupMessages", e)
        } finally {
            InboxDrainTracker.recordDrainResult(fetchedCount, savedCount, failedCount, lastError)
        }
    }

    private suspend fun processSingleRecipientRow(
        context: Context,
        token: String,
        myUserId: String,
        row: SupabaseGroupRecipientRow
    ): Boolean {
        val rowId = row.id
        val groupId = row.group_id?.trim().orEmpty()
        val senderId = row.sender_id?.trim().orEmpty()
        val rowMessageType = row.message_type?.trim()?.ifBlank { "text" } ?: "text"
        val msgId = row.message_id.ifBlank { rowId }

        if (rowId.isNotBlank() && processedRecipientIds.contains(rowId)) {
            scope.launch(Dispatchers.IO) {
                deleteRecipientRow(token, rowId)
                database?.inboxFailureDao()?.deleteFailure(rowId)
            }
            return true
        }

        if (groupId.isBlank()) {
            scope.launch(Dispatchers.IO) { deleteRecipientRow(token, rowId) }
            return true
        }

        val db = database
        if (db == null) {
            Log.w(TAG, "[GroupInbox] id=$rowId, message_type=$rowMessageType, group_id=$groupId, result=other, error=Database not unlocked")
            return false
        }

        val isFromMe = senderId == myUserId
        if (!isFromMe && db.groupMessageDao().messageExists(msgId)) {
            processedRecipientIds.add(rowId)
            scope.launch(Dispatchers.IO) {
                deleteRecipientRow(token, rowId)
                db.inboxFailureDao().deleteFailure(rowId)
            }
            return true
        }

        // Auto-fetch unknown groups using get_my_groups RPC
        var localGroup = db.groupConversationDao().getGroup(groupId)
        if (localGroup == null) {
            syncUserGroups(context, force = true)
            localGroup = db.groupConversationDao().getGroup(groupId)
            if (localGroup == null) {
                db.inboxFailureDao().insertFailure(
                    com.example.db.InboxFailureEntity(
                        messageId = rowId,
                        type = "GROUP",
                        reason = "Unknown group: $groupId"
                    )
                )
                return false
            }
        }

        // Decrypt ciphertext on Dispatchers.Default
        val rxStartMs = ChatTimingTracker.nowMs()
        val plaintext = try {
            E2EEManager.decryptMessageAsync(context, row.ciphertext)
        } catch (e: Exception) {
            val errMsg = e.message ?: "Decryption failed"
            Log.w(TAG, "[GroupInbox] id=$rowId, message_type=$rowMessageType, group_id=$groupId, result=decrypt_failed, error=$errMsg")
            db.inboxFailureDao().insertFailure(
                com.example.db.InboxFailureEntity(
                    messageId = rowId,
                    type = "GROUP",
                    reason = "Decrypt failed: $errMsg"
                )
            )
            return false
        }
        val rxLatencyMs = (ChatTimingTracker.nowMs() - rxStartMs).coerceAtLeast(0L)
        ChatTimingTracker.logServerEchoOrReceive(
            channel = "GROUP",
            refId = row.nonce.ifBlank { msgId },
            receiveLatencyMs = rxLatencyMs,
            isEcho = isFromMe
        )

        val autoDownload = localGroup.mediaAutoDownload
        val disSec = localGroup.disappearingSeconds
        val now = System.currentTimeMillis()
        val expiresAt = if (disSec > 0) now + disSec * 1000L else null

        var displayText = plaintext
        var localMediaPath: String? = null
        var resolvedType = rowMessageType
        var savedKey: String? = null
        var savedNonce: String? = null
        var savedMime: String? = null
        var savedStoragePath: String? = row.storage_path
        val mentionsList = mutableListOf<String>()
        var replyToId: String? = null
        var replyToSenderId: String? = null
        var replyToSenderName: String? = null
        var replyToPreview: String? = null

        val trimmed = plaintext.trim()
        val jsonEnvelope = if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            try { JSONObject(trimmed) } catch (_: Exception) { null }
        } else null

        // Reaction Messages
        val isReactionType = rowMessageType.equals("reaction", ignoreCase = true) ||
                (jsonEnvelope != null && jsonEnvelope.optString("t").equals("reaction", ignoreCase = true))

        if (isReactionType && jsonEnvelope != null) {
            val rawTargetId = jsonEnvelope.optString("target").ifBlank { jsonEnvelope.optString("target_message_id") }.trim()
            val reactionEmoji = jsonEnvelope.optString("emoji").trim()
            val op = jsonEnvelope.optString("op", "set").trim().lowercase()
            val reactionTs = jsonEnvelope.optLong("ts", now)

            if (rawTargetId.isNotBlank()) {
                val targetMsg = db.groupMessageDao().getMessageById(rawTargetId)
                    ?: db.groupMessageDao().getMessageByClientId(rawTargetId)
                val canonicalTargetId = targetMsg?.id ?: rawTargetId
                val existingReaction = db.messageReactionDao().getReaction(canonicalTargetId, senderId)
                if (existingReaction == null || existingReaction.ts <= reactionTs) {
                    if (op == "remove") {
                        db.messageReactionDao().deleteReaction(canonicalTargetId, senderId)
                    } else if (reactionEmoji.isNotBlank()) {
                        db.messageReactionDao().insertOrUpdateReaction(
                            LocalMessageReaction(
                                groupId = groupId,
                                targetMessageId = canonicalTargetId,
                                senderId = senderId,
                                emoji = reactionEmoji,
                                ts = reactionTs
                            )
                        )
                    }
                }
            }
            processedRecipientIds.add(rowId)
            scope.launch(Dispatchers.IO) {
                deleteRecipientRow(token, rowId)
                db.inboxFailureDao().deleteFailure(rowId)
            }
            return true
        }

        if (jsonEnvelope != null && jsonEnvelope.has("media_key")) {
            savedKey = jsonEnvelope.optString("media_key")
            savedNonce = jsonEnvelope.optString("media_nonce")
            val descType = jsonEnvelope.optString("message_type").lowercase()
            val rawMime = jsonEnvelope.optString("mime_type")
            val descCaption = jsonEnvelope.optString("caption", "").replace("|", " ").trim().takeIf { it.isNotBlank() }
            val descTitle = jsonEnvelope.optString("file_name", "").replace("|", " ").trim().takeIf { it.isNotBlank() }
            val descDurationSec = jsonEnvelope.optInt("duration_seconds", 0).coerceAtLeast(0)
            resolvedType = when {
                descType == "video" || rowMessageType == "video" || rawMime.contains("video", ignoreCase = true) -> "video"
                descType == "audio" || rowMessageType == "audio" -> "audio"
                descType == "voice" || rowMessageType == "voice" -> "voice"
                rawMime.contains("audio", ignoreCase = true) -> if (descTitle != null) "audio" else "voice"
                else -> "image"
            }
            savedMime = rawMime.ifBlank {
                when (resolvedType) {
                    "video" -> "video/mp4"
                    "voice", "audio" -> "audio/mp4"
                    else -> "image/jpeg"
                }
            }
            savedStoragePath = jsonEnvelope.optString("storage_path").ifBlank { row.storage_path.orEmpty() }
            displayText = when (resolvedType) {
                "voice" -> "Voice message|$descDurationSec"
                "video" -> if (descCaption != null) "Video|$descDurationSec|$descCaption" else "Video|$descDurationSec"
                "audio" -> "Audio|$descDurationSec|${descTitle ?: "Audio"}"
                else -> descCaption ?: "Photo"
            }
        } else if (jsonEnvelope != null && (jsonEnvelope.optBoolean("__e2ee_v2", false) || jsonEnvelope.has("mentions"))) {
            displayText = jsonEnvelope.optString("text", plaintext)
            jsonEnvelope.optJSONArray("mentions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i)?.takeIf { it.isNotBlank() }?.let { mentionsList.add(it) }
                }
            }
            replyToId = jsonEnvelope.optString("reply_to_id").takeIf { it.isNotBlank() && it != "null" }
            replyToSenderId = jsonEnvelope.optString("reply_to_sender_id").takeIf { it.isNotBlank() && it != "null" }
            replyToSenderName = jsonEnvelope.optString("reply_to_sender_name").takeIf { it.isNotBlank() && it != "null" }
            replyToPreview = jsonEnvelope.optString("reply_to_text").takeIf { it.isNotBlank() && it != "null" }
        }

        // Fast non-blocking cached/local lookup so bubble appears immediately
        val cachedProfile = if (isFromMe) ("You" to null) else resolveSenderCachedOrLocal(context, senderId, groupId)
        val senderName = cachedProfile.first
        val senderAvatar = cachedProfile.second

        val isReplyToMe = !isFromMe && (
            replyToSenderId == myUserId ||
                (!replyToId.isNullOrBlank() && db.groupMessageDao().getMessageById(replyToId)?.senderId == myUserId)
            )
        val myUsername = if (!isFromMe) com.example.mentions.MentionsRepository.resolveMyUsername(context) else null
        val isMentioned = !isFromMe && (
            row.is_mention == true ||
                mentionsList.contains(myUserId) ||
                com.example.mentions.MentionsHelper.containsMentionForUser(displayText, myUsername, allowEveryone = true) ||
                isReplyToMe
            )

        try {
            val localMsg = LocalGroupMessage(
                id = msgId,
                groupId = groupId,
                senderId = senderId,
                senderName = senderName,
                senderAvatar = senderAvatar,
                text = displayText,
                messageType = resolvedType,
                storagePath = savedStoragePath,
                localMediaPath = localMediaPath,
                mediaKey = savedKey,
                mediaNonce = savedNonce,
                mimeType = savedMime,
                timestamp = now,
                expiresAt = expiresAt,
                isOutgoing = isFromMe,
                mentionsJson = JSONArray(mentionsList).toString(),
                isMentioned = isMentioned,
                replyToMessageId = replyToId,
                replyToSenderId = replyToSenderId,
                replyToSenderName = replyToSenderName,
                replyToPreview = replyToPreview,
                clientId = row.nonce.takeIf { it.isNotBlank() } ?: msgId,
                status = LocalMessageStatus.SENT
            )

            val isGroupOpen = com.example.service.PushNotificationManager.isChatOpenInForeground(groupId = groupId) || activeOpenGroupId == groupId

            // Step 1: Save/reconcile local message record IMMEDIATELY before any profile network calls
            val shouldUpdateUnreadOrNotify: Boolean
            if (isFromMe) {
                val insertedNew = db.groupMessageDao().reconcileIncomingFromMe(localMsg, echoClientId = row.nonce)
                shouldUpdateUnreadOrNotify = false
                if (insertedNew) {
                    db.groupConversationDao().updateLastMessage(
                        groupId = groupId,
                        text = displayText,
                        senderName = senderName,
                        time = now,
                        unreadDelta = 0
                    )
                }
            } else {
                db.groupMessageDao().insertMessage(localMsg)
                com.example.service.ChatBackupScheduler.onLocalChatDataChanged(context)
                shouldUpdateUnreadOrNotify = true
                db.groupConversationDao().updateLastMessage(
                    groupId = groupId,
                    text = displayText,
                    senderName = senderName,
                    time = now,
                    unreadDelta = if (isGroupOpen) 0 else 1
                )
                if (isMentioned && !isGroupOpen) {
                    db.groupConversationDao().setHasUnreadMention(groupId, true)
                }
            }

            // Notifications
            if (shouldUpdateUnreadOrNotify && !isGroupOpen) {
                val freshGroup = db.groupConversationDao().getGroup(groupId) ?: localGroup
                val mutedUntil = freshGroup.mutedUntil ?: 0L
                val isMuted = mutedUntil > System.currentTimeMillis()
                val notifyLevel = freshGroup.notifyLevel.lowercase()
                val shouldNotify = !isMuted && when (notifyLevel) {
                    "none" -> false
                    "mentions" -> isMentioned
                    else -> true
                }
                if (shouldNotify) {
                    val groupTitle = freshGroup.name.ifBlank { "Group Chat" }
                    val notifTitle = if (isMentioned) "$groupTitle · Mentioned you" else groupTitle
                    val notifBody = "$senderName: $displayText"
                    com.example.util.SystemNotificationHelper.showSystemNotification(
                        context = context,
                        title = notifTitle,
                        message = notifBody,
                        groupId = groupId,
                        senderId = senderId,
                        kind = "group",
                        notificationId = com.example.service.PushNotificationManager.notificationIdForChat(groupId = groupId),
                        isMention = isMentioned
                    )
                }
            }

            // Step 2: Acknowledge server row asynchronously AFTER local Room persistence
            processedRecipientIds.add(rowId)
            scope.launch(Dispatchers.IO) {
                deleteRecipientRow(token, rowId)
                db.inboxFailureDao().deleteFailure(rowId)
            }

            // Async profile enrichment if name wasn't cached locally
            if (!isFromMe && (senderName == "A member" || senderAvatar.isNullOrBlank())) {
                scope.launch(Dispatchers.IO) {
                    val fetchedName = resolveSenderName(context, token, senderId, groupId)
                    val fetchedAvatar = resolveSenderAvatar(context, token, senderId)
                    if (fetchedName != senderName || fetchedAvatar != senderAvatar) {
                        val latest = db.groupMessageDao().getMessageById(msgId)
                        if (latest != null) {
                            db.groupMessageDao().insertMessage(
                                latest.copy(
                                    senderName = fetchedName,
                                    senderAvatar = fetchedAvatar ?: latest.senderAvatar
                                )
                            )
                        }
                    }
                }
            }

            // Step 3: Trigger background media download if media key exists
            if (autoDownload && !savedKey.isNullOrBlank() && !savedNonce.isNullOrBlank() && !savedStoragePath.isNullOrBlank()) {
                updateGroupMediaState(msgId, DmMediaDownloadState.PENDING, null)
                scope.launch(Dispatchers.IO) {
                    val mediaPath = downloadAndDecryptGroupMediaBlob(
                        context = context,
                        token = token,
                        messageId = msgId,
                        storagePath = savedStoragePath,
                        keyBase64 = savedKey,
                        nonceBase64 = savedNonce,
                        messageType = resolvedType,
                        mimeType = savedMime
                    )
                    if (!mediaPath.isNullOrBlank()) {
                        db.groupMessageDao().updateLocalMediaPath(msgId, mediaPath)
                    }
                }
            }
            return true
        } catch (e: Exception) {
            val errMsg = e.message ?: "Failed saving group message locally"
            Log.w(TAG, "[GroupInbox] id=$rowId, message_type=$resolvedType, group_id=$groupId, result=other, error=$errMsg")
            db.inboxFailureDao().insertFailure(
                com.example.db.InboxFailureEntity(
                    messageId = rowId,
                    type = "GROUP",
                    reason = "Save failed: $errMsg"
                )
            )
            return false
        }
    }

    private suspend fun resolveSenderCachedOrLocal(
        context: Context,
        senderId: String,
        groupId: String
    ): Pair<String, String?> {
        if (senderId.isBlank()) return "A member" to null
        val myUserId = SupabaseSessionManager.getUserId(context)
        if (!myUserId.isNullOrBlank() && senderId == myUserId) return "You" to null
        userProfileCache[senderId]?.let { if (it.first.isNotBlank()) return it }
        try {
            val dmConv = database?.conversationDao()?.getConversationByOtherUser(senderId)
            if (dmConv != null && dmConv.otherUserName.isNotBlank()) {
                val pair = dmConv.otherUserName to dmConv.otherUserAvatar
                userProfileCache[senderId] = pair
                return pair
            }
            val pastMsg = database?.groupMessageDao()?.getGroupMessagesList(groupId)
                ?.lastOrNull { it.senderId == senderId && it.senderName.isNotBlank() && it.senderName != "A member" && it.senderName != "Member" }
            if (pastMsg != null) {
                val pair = pastMsg.senderName to pastMsg.senderAvatar
                userProfileCache[senderId] = pair
                return pair
            }
        } catch (_: Exception) {}
        return "A member" to null
    }

    suspend fun downloadGroupMessageMediaOnDemand(
        context: Context,
        message: LocalGroupMessage
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (!message.localMediaPath.isNullOrBlank() && File(message.localMediaPath).exists()) {
                updateGroupMediaState(message.id, DmMediaDownloadState.READY, null)
                return@withContext Result.success(message.localMediaPath)
            }
            if (_groupMediaStates.value[message.id]?.first == DmMediaDownloadState.EXPIRED) {
                return@withContext Result.failure(Exception("Media expired. Ask them to send it again."))
            }
            val storagePath = message.storagePath
                ?: return@withContext Result.failure(Exception("Missing media storage path"))
            if (storagePath.startsWith("b2://")) {
                updateGroupMediaState(message.id, DmMediaDownloadState.DOWNLOADING, null)
                return@withContext try {
                    val file = com.example.cloudbackup.CloudBackupEngine.downloadAndDecryptB2Media(
                        context = context,
                        storagePath = storagePath,
                        mediaFileName = message.mediaKey,
                        sha256Hint = message.mediaNonce,
                        messageType = message.messageType,
                        mimeType = message.mimeType
                    )
                    database?.groupMessageDao()?.updateLocalMediaPath(message.id, file.absolutePath)
                    updateGroupMediaState(message.id, DmMediaDownloadState.READY, null)
                    Result.success(file.absolutePath)
                } catch (e: Exception) {
                    val reason = if (e is IOException) "Network error" else (e.message ?: "Download failed")
                    updateGroupMediaState(message.id, DmMediaDownloadState.FAILED, reason)
                    Result.failure(e)
                }
            }
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))
            val keyB64 = message.mediaKey
                ?: return@withContext Result.failure(Exception("Missing media encryption key"))
            val nonceB64 = message.mediaNonce
                ?: return@withContext Result.failure(Exception("Missing media encryption nonce"))

            val path = downloadAndDecryptGroupMediaBlob(
                context = context,
                token = token,
                messageId = message.id,
                storagePath = storagePath,
                keyBase64 = keyB64,
                nonceBase64 = nonceB64,
                messageType = message.messageType,
                mimeType = message.mimeType
            )
            if (path != null) {
                database?.groupMessageDao()?.updateLocalMediaPath(message.id, path)
                Result.success(path)
            } else {
                val failReason = _groupMediaStates.value[message.id]?.second ?: "Download failed"
                Result.failure(Exception(failReason))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun downloadAndDecryptGroupMediaBlob(
        context: Context,
        token: String,
        messageId: String,
        storagePath: String,
        keyBase64: String,
        nonceBase64: String,
        messageType: String,
        mimeType: String? = null
    ): String? {
        updateGroupMediaState(messageId, DmMediaDownloadState.DOWNLOADING, null)
        return try {
            val keyBytes = Base64.decode(keyBase64, Base64.DEFAULT)
            val nonceBytes = Base64.decode(nonceBase64, Base64.DEFAULT)

            var httpCode = 0
            var sawErrorBody = false
            val encBytes = if (storagePath.startsWith("http://") || storagePath.startsWith("https://")) {
                val isSupa = storagePath.contains("supabase.co", ignoreCase = true)
                val appwriteProject = extractAppwriteProjectId(storagePath)
                val dlResp = SupabaseClient.api.downloadFromUrl(
                    url = storagePath,
                    apiKey = if (isSupa) BuildConfig.SUPABASE_ANON_KEY else null,
                    auth = if (isSupa) token else null,
                    appwriteProject = appwriteProject
                )
                httpCode = dlResp.code()
                if (dlResp.isSuccessful && dlResp.body() != null) {
                    dlResp.body()!!.bytes()
                } else {
                    null
                }
            } else {
                val relativePath = storagePath.removePrefix("group-media/").removePrefix("/")
                val dlResp = SupabaseClient.api.downloadGroupMedia(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = token,
                    path = relativePath
                )
                httpCode = dlResp.code()
                if (dlResp.isSuccessful && dlResp.body() != null) dlResp.body()!!.bytes() else null
            }

            if (encBytes != null && isJsonErrorBytes(encBytes)) {
                sawErrorBody = true
            }

            if (encBytes != null && encBytes.isNotEmpty() && !sawErrorBody) {
                val rawBytes = E2EEMediaManager.decryptMediaPayload(encBytes, keyBytes, nonceBytes)
                val ext = EncryptedChatRepository.resolveExtensionForMedia(mimeType.orEmpty(), messageType)
                val activeUid = ActiveUserManager.requireActiveUid(context)
                val localDir = ActiveUserManager.mediaDir(context, activeUid).apply { mkdirs() }
                val localFile = File(localDir, "group_${messageId}.$ext")
                localFile.writeBytes(rawBytes)
                updateGroupMediaState(messageId, DmMediaDownloadState.READY, null)
                localFile.absolutePath
            } else if (httpCode == 404 || httpCode == 410 || sawErrorBody) {
                val msg = "Media expired. Ask them to send it again."
                updateGroupMediaState(messageId, DmMediaDownloadState.EXPIRED, msg)
                null
            } else {
                val reason = if (httpCode > 0) "HTTP $httpCode" else "Download failed"
                updateGroupMediaState(messageId, DmMediaDownloadState.FAILED, reason)
                null
            }
        } catch (e: Exception) {
            val reason = if (e is IOException) "Network error" else "Download failed"
            updateGroupMediaState(messageId, DmMediaDownloadState.FAILED, reason)
            com.example.diagnostics.CrashAndErrorReporter.recordNonFatal(
                source = "GroupMediaDownload",
                message = "Group media $messageId failed: $reason"
            )
            null
        }
    }

    private fun isJsonErrorBytes(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return true
        val snippet = String(bytes, 0, minOf(bytes.size, 200)).trim()
        return snippet.startsWith("{\"error\"") ||
            snippet.startsWith("{\"statusCode\"") ||
            snippet.startsWith("{\"message\"") ||
            snippet.startsWith("<!DOCTYPE") ||
            snippet.startsWith("<html")
    }

    private suspend fun deleteRecipientRow(token: String, rowId: String) {
        if (rowId.isBlank()) return
        try {
            SupabaseClient.api.deleteGroupMessageRecipient(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = token,
                idFilter = "eq.$rowId"
            )
        } catch (_: Exception) {}
    }

    private val userProfileCache = ConcurrentHashMap<String, Pair<String, String?>>()

    private suspend fun resolveSenderName(
        context: Context,
        token: String,
        senderId: String,
        groupId: String? = null
    ): String {
        if (senderId.isBlank()) return "A member"
        val myUserId = SupabaseSessionManager.getUserId(context)
        if (!myUserId.isNullOrBlank() && senderId == myUserId) return "You"
        userProfileCache[senderId]?.first?.takeIf { it.isNotBlank() }?.let { return it }

        // Check local contact cache (1:1 DM conversations & past group messages)
        try {
            val dmConv = database?.conversationDao()?.getConversationByOtherUser(senderId)
            if (dmConv != null && dmConv.otherUserName.isNotBlank()) {
                userProfileCache[senderId] = dmConv.otherUserName to dmConv.otherUserAvatar
                return dmConv.otherUserName
            }
            if (!groupId.isNullOrBlank()) {
                val pastMsg = database?.groupMessageDao()?.getGroupMessagesList(groupId)
                    ?.lastOrNull { it.senderId == senderId && it.senderName.isNotBlank() && it.senderName != "A member" && it.senderName != "Member" }
                if (pastMsg != null) {
                    userProfileCache[senderId] = pastMsg.senderName to pastMsg.senderAvatar
                    return pastMsg.senderName
                }
            }
        } catch (_: Exception) {}

        if (token.isNotBlank()) {
            try {
                val profResp = SupabaseClient.api.getDiscoverableProfiles(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = token,
                    options = mapOf("auth_user_id" to "eq.$senderId")
                )
                val p = profResp.body()?.firstOrNull()
                val name = p?.profile_name?.takeIf { it.isNotBlank() }
                    ?: p?.username?.takeIf { it.isNotBlank() }
                if (!name.isNullOrBlank()) {
                    userProfileCache[senderId] = name to p?.avatar_url
                    return name
                }
            } catch (_: Exception) {}
        }
        return "A member"
    }

    private suspend fun resolveSenderAvatar(context: Context, token: String, senderId: String): String? {
        if (senderId.isBlank()) return null
        val cached = userProfileCache[senderId]?.second
        if (!cached.isNullOrBlank()) return cached
        try {
            val dmConv = database?.conversationDao()?.getConversationByOtherUser(senderId)
            if (dmConv != null && !dmConv.otherUserAvatar.isNullOrBlank()) {
                val name = dmConv.otherUserName.ifBlank { "A member" }
                userProfileCache[senderId] = name to dmConv.otherUserAvatar
                return dmConv.otherUserAvatar
            }
            if (token.isNotBlank()) {
                val profResp = SupabaseClient.api.getDiscoverableProfiles(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = token,
                    options = mapOf("auth_user_id" to "eq.$senderId")
                )
                val p = profResp.body()?.firstOrNull()
                if (!p?.avatar_url.isNullOrBlank()) {
                    val name = p?.profile_name?.ifBlank { null } ?: p?.username?.ifBlank { null } ?: "A member"
                    userProfileCache[senderId] = name to p?.avatar_url
                    return p?.avatar_url
                }
            }
        } catch (_: Exception) {}
        return null
    }

    // ========================================================================
    // 6. LOCAL DB FLOWS & LOCAL-ONLY OPERATIONS (E2EE)
    // ========================================================================

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getGroupConversationFlow(groupId: String): Flow<LocalGroupConversation?> {
        val cleanGroupId = groupId.trim().replace("\"", "")
        return _databaseState.flatMapLatest { db ->
            db?.groupConversationDao()?.getGroupFlow(cleanGroupId) ?: flowOf(null)
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getGroupMessagesFlow(groupId: String): Flow<List<LocalGroupMessage>> {
        val cleanGroupId = groupId.trim().replace("\"", "")
        return _databaseState.flatMapLatest { db ->
            db?.groupMessageDao()?.getGroupMessages(cleanGroupId, System.currentTimeMillis()) ?: flowOf(emptyList())
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getSharedMediaFlow(groupId: String): Flow<List<LocalGroupMessage>> {
        val cleanGroupId = groupId.trim().replace("\"", "")
        return _databaseState.flatMapLatest { db ->
            db?.groupMessageDao()?.getSharedMediaMessages(cleanGroupId, System.currentTimeMillis()) ?: flowOf(emptyList())
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getAllMediaAndLinksFlow(groupId: String): Flow<List<LocalGroupMessage>> {
        val cleanGroupId = groupId.trim().replace("\"", "")
        return _databaseState.flatMapLatest { db ->
            db?.groupMessageDao()?.getAllGroupMessagesForLinksAndMedia(cleanGroupId, System.currentTimeMillis()) ?: flowOf(emptyList())
        }
    }

    suspend fun searchMessagesLocally(groupId: String, query: String): List<LocalGroupMessage> = withContext(Dispatchers.IO) {
        val cleanGroupId = groupId.trim().replace("\"", "")
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext emptyList()
        database?.groupMessageDao()?.searchGroupMessages(cleanGroupId, cleanQuery, System.currentTimeMillis()).orEmpty()
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getGroupReactionsFlow(groupId: String): Flow<List<LocalMessageReaction>> {
        val cleanGroupId = groupId.trim().replace("\"", "")
        return _databaseState.flatMapLatest { db ->
            db?.messageReactionDao()?.getReactionsForGroup(cleanGroupId) ?: flowOf(emptyList())
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getMessageReactionsFlow(messageId: String): Flow<List<LocalMessageReaction>> {
        val cleanMessageId = messageId.trim().replace("\"", "")
        return _databaseState.flatMapLatest { db ->
            db?.messageReactionDao()?.getReactionsForMessage(cleanMessageId) ?: flowOf(emptyList())
        }
    }

    /**
     * Sends an encrypted reaction with rpc send_group_message(p_group_id, 'reaction', p_recipients).
     * Encrypted JSON payload: {"t":"reaction","target":"<server message id>","emoji":"👍","op":"set"|"remove","ts":<epoch ms>}
     * Allowed even when who_can_send='admins'.
     * Handles rate_limited silently with toast "Slow down".
     */
    suspend fun sendGroupReaction(
        context: Context,
        groupId: String,
        targetMessageId: String,
        emoji: String,
        op: String = "set"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val activeUid = SupabaseSessionManager.ensureActiveSession(context)
            val myUserId = activeUid ?: SupabaseSessionManager.getUserId(context)
                ?: return@withContext Result.failure(Exception("Not logged in"))
            var token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            val cleanGroupId = groupId.trim().replace("\"", "")
            val cleanTargetId = targetMessageId.trim().replace("\"", "")
            val db = database
            val now = System.currentTimeMillis()

            val targetMsg = db?.groupMessageDao()?.getMessageById(cleanTargetId)
                ?: db?.groupMessageDao()?.getMessageByClientId(cleanTargetId)
            if (db != null && targetMsg == null) {
                return@withContext Result.failure(Exception("Target message not found in local DB"))
            }
            val canonicalTargetId = targetMsg?.id ?: cleanTargetId
            val wireTargetId = targetMsg?.clientId?.takeIf { it.isNotBlank() } ?: canonicalTargetId

            // 1. Immediate optimistic local update
            if (db != null) {
                val existing = db.messageReactionDao().getReaction(canonicalTargetId, myUserId)
                if (existing == null || existing.ts <= now) {
                    if (op.equals("remove", ignoreCase = true)) {
                        db.messageReactionDao().deleteReaction(canonicalTargetId, myUserId)
                    } else if (emoji.isNotBlank()) {
                        db.messageReactionDao().insertOrUpdateReaction(
                            LocalMessageReaction(
                                groupId = cleanGroupId,
                                targetMessageId = canonicalTargetId,
                                senderId = myUserId,
                                emoji = emoji,
                                ts = now
                            )
                        )
                    }
                }
            }

            // 2. Build encrypted payload
            val payloadObj = JSONObject().apply {
                put("t", "reaction")
                put("target", wireTargetId)
                put("emoji", emoji)
                put("op", if (op.equals("remove", ignoreCase = true)) "remove" else "set")
                put("ts", now)
            }
            val payloadStr = payloadObj.toString()

            // 3. E2EE Fan-out to joined group members using parallel key lookup & cache
            val memberUserIds = getJoinedMemberIdsForSend(token, cleanGroupId, myUserId).getOrElse {
                val allMembers = getGroupMembersResult(context, cleanGroupId).getOrNull().orEmpty()
                (allMembers.filter { it.status.trim().equals("joined", ignoreCase = true) }
                    .map { it.user_id } + myUserId).distinct().filter { uid -> uid.isNotBlank() }
            }
            val pubKeys = fetchMemberPublicKeysParallel(token, memberUserIds)
            val recipientsPayload = withContext(Dispatchers.Default) {
                memberUserIds.mapNotNull { uid ->
                    val pubKey = pubKeys[uid]
                    if (pubKey.isNullOrBlank()) null
                    else {
                        val ciphertext = E2EEManager.encryptMessage(pubKey, payloadStr)
                        GroupRecipientPayload(
                            recipient_id = uid,
                            ciphertext = ciphertext,
                            nonce = UUID.randomUUID().toString()
                        )
                    }
                }
            }

            if (recipientsPayload.isNotEmpty()) {
                var sendResp = SupabaseClient.api.sendGroupMessage(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = token,
                    body = SendGroupMessageRequest(
                        p_group_id = cleanGroupId,
                        p_message_type = "reaction",
                        p_recipients = recipientsPayload
                    )
                )

                if (sendResp.code() == 401) {
                    SupabaseSessionManager.forceRefreshSession(context)
                    token = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: token
                    sendResp = SupabaseClient.api.sendGroupMessage(
                        apiKey = BuildConfig.SUPABASE_ANON_KEY,
                        auth = token,
                        body = SendGroupMessageRequest(
                            p_group_id = cleanGroupId,
                            p_message_type = "reaction",
                            p_recipients = recipientsPayload
                        )
                    )
                }

                if (!sendResp.isSuccessful) {
                    val err = sendResp.errorBody()?.string()?.lowercase().orEmpty()
                    if (err.contains("rate_limited") || err.contains("too_many_requests")) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "Slow down", Toast.LENGTH_SHORT).show()
                        }
                        return@withContext Result.success(Unit)
                    }
                    com.example.diagnostics.CrashAndErrorReporter.recordNonFatal(
                        source = "GroupReaction",
                        message = "HTTP ${sendResp.code()} sending group reaction"
                    )
                    return@withContext Result.failure(Exception(mapGroupError(err, "Failed to send reaction")))
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            val msg = e.message?.lowercase().orEmpty()
            if (msg.contains("rate_limited") || msg.contains("too_many_requests")) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Slow down", Toast.LENGTH_SHORT).show()
                }
                Result.success(Unit)
            } else {
                com.example.diagnostics.CrashAndErrorReporter.recordNonFatal(
                    source = "GroupReaction",
                    message = e.message ?: "Reaction error",
                    throwable = e
                )
                Result.failure(e)
            }
        }
    }

    /**
     * Local-only clear chat (E2EE). Never calls the server.
     */
    suspend fun clearGroupChatLocally(groupId: String) = withContext(Dispatchers.IO) {
        val cleanGroupId = groupId.trim().replace("\"", "")
        database?.groupMessageDao()?.clearGroupMessages(cleanGroupId)
        database?.messageReactionDao()?.deleteReactionsForGroup(cleanGroupId)
        database?.groupConversationDao()?.updateLastMessage(
            groupId = cleanGroupId,
            text = "Chat cleared locally",
            senderName = "",
            time = System.currentTimeMillis(),
            unreadDelta = 0
        )
    }

    suspend fun markGroupRead(groupId: String) {
        val cleanGroupId = groupId.trim().replace("\"", "")
        database?.groupConversationDao()?.markRead(cleanGroupId)
    }

    private data class GroupMemberProfileDetails(
        val avatarUrl: String? = null,
        val displayName: String? = null,
        val username: String? = null,
        val isOnline: Boolean = false,
        val countryCode: String? = null
    )

    private fun parseIsoTimestampToMillis(iso: String?): Long? {
        if (iso.isNullOrBlank() || iso == "null") return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                val dt = sdf.parse(iso)
                if (dt != null) return dt.time
            } catch (_: Exception) {}
        }
        return null
    }
}
