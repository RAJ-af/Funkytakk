package com.example.ui.screens

import com.example.ui.screens.voiceroom.InRoomInlinePillState
import com.example.hub.HubRoomState
import com.example.hub.VroomGameState

import android.content.Context
import android.widget.Toast
import com.example.AuthViewModel
import com.example.SpeakerRequestInsert
import com.example.SupabaseClient
import com.example.SupabaseRoomParticipant
import com.example.SupabaseSessionManager
import com.example.UserProfile
import com.example.realtime.VoiceRoomRealtimeManager
import com.example.util.ErrorMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal fun performSpeakerSeatRequest(
    context: Context,
    scope: CoroutineScope,
    viewModel: AuthViewModel?,
    activeRoomId: String,
    currentUserId: String,
    roomHostId: String?,
    participantsData: List<SupabaseRoomParticipant>,
    speakerSeats: List<ChillRoomSpeaker>,
    isSpeakerRequestPending: Boolean,
    mySpeakerRequestStatus: String?,
    currentUserProfile: UserProfile?,
    onSubmittingChange: (Boolean) -> Unit,
    onPendingChange: (Boolean) -> Unit
) {
    val myPart = participantsData.find { it.user_id == currentUserId }
    val isAlreadySpeaker = (currentUserId == roomHostId || myPart?.role == "speaker" || speakerSeats.any { it.userId == currentUserId })
    if (isAlreadySpeaker) {
        Toast.makeText(context, "You are already a speaker in this room.", Toast.LENGTH_SHORT).show()
        return
    }
    if (isSpeakerRequestPending || mySpeakerRequestStatus == "pending") {
        Toast.makeText(context, "Your request to speak is pending host approval", Toast.LENGTH_SHORT).show()
        return
    }
    onSubmittingChange(true)
    if (viewModel != null) {
        viewModel.requestSpeakerSeat(activeRoomId, context) { success, message ->
            onSubmittingChange(false)
            if (success) onPendingChange(true)
            message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
        }
        return
    }
    scope.launch(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
            val uid = SupabaseSessionManager.getUserId(context) ?: currentUserId
            if (token.isNullOrBlank() ||
                !SupabaseSessionManager.isValidUuid(uid) ||
                !SupabaseSessionManager.isValidUuid(activeRoomId)
            ) {
                withContext(Dispatchers.Main) {
                    onSubmittingChange(false)
                    Toast.makeText(context, "Please sign in to request a speaker seat.", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            var reqId = "req_${System.currentTimeMillis()}"
            var isSuccess = false
            var rpcHandledError = false
            var errorMsg: String? = null
            try {
                val rpcRes = SupabaseClient.api.requestSpeakerSeat(
                    auth = token,
                    body = mapOf("p_room_id" to activeRoomId)
                )
                if (rpcRes.isSuccessful || rpcRes.code() == 409) {
                    isSuccess = true
                    val rawBody = rpcRes.body()?.string()
                    if (!rawBody.isNullOrBlank()) {
                        runCatching {
                            val idFromObj = JSONObject(rawBody).optString("request_id")
                            if (!idFromObj.isNullOrBlank()) reqId = idFromObj
                        }
                    }
                } else if (rpcRes.code() != 404 && rpcRes.code() < 500) {
                    rpcHandledError = true
                    errorMsg = ErrorMapper.mapHttp(rpcRes.code(), rpcRes.errorBody()?.string().orEmpty())
                }
            } catch (_: Exception) {}

            if (!isSuccess && !rpcHandledError) {
                val res = SupabaseClient.api.createSpeakerRequest(
                    auth = token,
                    body = SpeakerRequestInsert(room_id = activeRoomId, user_id = uid, status = "pending")
                )
                isSuccess = res.isSuccessful || res.code() == 409
            }

            withContext(Dispatchers.Main) {
                onSubmittingChange(false)
                if (isSuccess) {
                    onPendingChange(true)
                    val myName = currentUserProfile?.displayName ?: currentUserProfile?.username ?: "Learner"
                    val myAvatar = currentUserProfile?.avatar ?: "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400"
                    VoiceRoomRealtimeManager.broadcastSpeakerRequest(
                        roomId = activeRoomId,
                        requestId = reqId,
                        userId = uid,
                        action = "requested",
                        status = "pending",
                        userName = myName,
                        userAvatar = myAvatar
                    )
                    Toast.makeText(context, "Request to speak sent to host!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, errorMsg ?: "Could not submit speaker request.", Toast.LENGTH_SHORT).show()
                    logVoiceRoomDiagnostic(false, "VoiceRoomScreen.speakerRequest", "Could not submit speaker request", "roomId=$activeRoomId, err=$errorMsg")
                }
            }
        } catch (e: Exception) {
            logVoiceRoomDiagnostic(true, "VoiceRoomScreen.speakerRequest", "Exception sending speaker request", "roomId=$activeRoomId", e)
            withContext(Dispatchers.Main) {
                onSubmittingChange(false)
                Toast.makeText(context, "Error sending request to speak", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

internal suspend fun performInitialVoiceRoomFetch(
    context: Context,
    activeRoomId: String,
    currentUserId: String,
    isSpeaker: Boolean,
    isMicOn: Boolean,
    currentUserProfile: UserProfile?,
    supabaseProfiles: List<UserProfile>,
    messages: MutableList<ChillRoomMessage>,
    onResetRenderedCount: () -> Unit,
    onRoomEnded: (reason: String, detail: String) -> Unit,
    onRoomMetaLoaded: (
        hostId: String,
        title: String,
        description: String,
        language: String,
        countryCode: String,
        isPrivate: Boolean,
        joinCode: String,
        themeKey: String?
    ) -> Unit,
    onPendingInviteLoaded: (com.example.SupabaseSpeakerRequest) -> Unit,
    onParticipantsLoaded: (List<SupabaseRoomParticipant>) -> Unit,
    onModerationLoaded: (com.example.MyModerationStatus?) -> Unit,
    onEntryAnimation: (String, String) -> Unit,
    onHostLeftAtLoaded: (String?) -> Unit = {}
) {
    onResetRenderedCount()
    withContext(Dispatchers.IO) {
        try {
            val token = SupabaseSessionManager.getBearerToken(context)
            val roomRes = SupabaseClient.api.getVoiceRoomById(auth = token, idEq = "eq.$activeRoomId")
            var roomObj = if (roomRes.isSuccessful) roomRes.body()?.firstOrNull() else null
            if (roomObj == null || roomObj.is_live == false || roomObj.status == "ended") {
                for (retry in 1..3) {
                    kotlinx.coroutines.delay(1500)
                    try {
                        val freshToken = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                            ?: SupabaseSessionManager.getBearerToken(context)
                        val retryRes = SupabaseClient.api.getVoiceRoomById(auth = freshToken, idEq = "eq.$activeRoomId")
                        if (retryRes.isSuccessful) {
                            val candidate = retryRes.body()?.firstOrNull()
                            if (candidate != null && candidate.is_live == true && candidate.status != "ended") {
                                roomObj = candidate
                                break
                            }
                        }
                    } catch (_: Exception) {}
                }
            }

            if (roomObj != null && (roomObj.is_live == false || roomObj.status == "ended")) {
                withContext(Dispatchers.Main) {
                    onRoomEnded("host_ended", "initial_fetch_room_ended")
                }
                return@withContext
            }
            if (roomObj == null) {
                withContext(Dispatchers.Main) {
                    onRoomEnded("host_ended", "initial_fetch_room_not_found_after_retries")
                }
                return@withContext
            }
            val loadedHostId = roomObj.host_id ?: ""
            val loadedLang = roomObj.language ?: ""
            val loadedCountry = roomObj.language_code.orEmpty()
                .ifBlank { roomObj.country_code.orEmpty() }
                .ifBlank { LanguageData.getFlagCodeForLanguage(loadedLang) }
            val loadedThemeKey = roomObj.theme_key?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

            withContext(Dispatchers.Main) {
                onRoomMetaLoaded(
                    loadedHostId,
                    roomObj.title ?: "Voice Circle",
                    roomObj.description ?: "",
                    loadedLang,
                    loadedCountry,
                    roomObj.is_private ?: false,
                    roomObj.join_code ?: "",
                    loadedThemeKey
                )
                onHostLeftAtLoaded(roomObj.host_left_at?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) })
            }

            if (currentUserId.isNotBlank()) {
                try {
                    val invToken = SupabaseSessionManager.getBearerToken(context)
                    val invRes = SupabaseClient.api.getSpeakerRequests(
                        auth = invToken,
                        roomIdEq = "eq.$activeRoomId",
                        userIdEq = "eq.$currentUserId",
                        kindEq = "eq.invite",
                        statusEq = "eq.pending"
                    )
                    if (invRes.isSuccessful) {
                        val invList = invRes.body() ?: emptyList()
                        if (invList.isNotEmpty()) {
                            withContext(Dispatchers.Main) { onPendingInviteLoaded(invList.first()) }
                        }
                    }
                } catch (_: Exception) {}
            }

            val partsRes = SupabaseClient.api.getRoomParticipants(auth = token, roomIdEq = "eq.$activeRoomId")
            val dbList = if (partsRes.isSuccessful) partsRes.body() ?: emptyList() else emptyList()
            val liveList = VoiceRoomRealtimeManager.getLiveParticipants(activeRoomId)
            val combined = (dbList + liveList).distinctBy { it.user_id }.toMutableList()
            if (currentUserId.isNotBlank() && combined.none { it.user_id == currentUserId }) {
                combined.add(
                    SupabaseRoomParticipant(
                        room_id = activeRoomId,
                        user_id = currentUserId,
                        role = if (currentUserId == loadedHostId) "host" else (if (isSpeaker) "speaker" else "listener"),
                        is_mic_enabled = isMicOn
                    )
                )
            }
            withContext(Dispatchers.Main) { onParticipantsLoaded(combined) }

            val modStatus = com.example.ModerationManager.fetchMyModerationStatus(context)
            withContext(Dispatchers.Main) {
                onModerationLoaded(modStatus)
                if (modStatus?.action_type == "suspend" && com.example.ModerationManager.isActionActive(modStatus)) {
                    com.example.realtime.RoomMicController.setMic(false, "MODERATION_SUSPEND", context)
                }
            }

            val myName = currentUserProfile?.displayName ?: currentUserProfile?.username ?: "Learner"
            val myAvatar = currentUserProfile?.avatar ?: ""
            val myCountry = currentUserProfile?.countryCode ?: "in"
            val myRole = if (currentUserId == loadedHostId) "host" else (if (isSpeaker) "speaker" else "listener")

            VoiceRoomRealtimeManager.broadcastParticipantUpdate(
                roomId = activeRoomId,
                userId = currentUserId,
                action = "joined",
                role = myRole,
                isMicEnabled = isMicOn,
                userName = myName,
                userAvatar = myAvatar,
                countryCode = myCountry
            )
            onEntryAnimation(currentUserId, myName)
            VoiceRoomRealtimeManager.broadcastParticipantUpdate(
                roomId = activeRoomId,
                userId = currentUserId,
                action = "ping"
            )

            val msgsRes = SupabaseClient.api.getRoomMessages(auth = token, roomIdEq = "eq.$activeRoomId")
            if (msgsRes.isSuccessful) {
                val list = msgsRes.body() ?: emptyList()
                val mapped = list.map { msg ->
                    val rawType = msg.message_type
                    val isSystem = rawType?.equals("system", ignoreCase = true) == true
                    val isGift = rawType?.equals("gift", ignoreCase = true) == true
                    val p = supabaseProfiles.find { it.uid == msg.user_id }
                    val isMe = (msg.user_id == currentUserId)
                    val name = if (isMe) (p?.displayName ?: "You") else (p?.displayName ?: p?.username ?: "User")
                    val avatar = p?.avatar ?: (if (isMe) "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=200" else "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400")
                    val badge = if (msg.user_id == loadedHostId) "Host" else null
                    val (iconUrl, senderBold, recipientBold) = if (isGift) {
                        parseGiftDetails(msg.message ?: "", payloadMap = msg.payload)
                    } else Triple(null, null, null)

                    ChillRoomMessage(
                        senderName = name,
                        senderImageUrl = avatar,
                        badge = badge,
                        badgeColor = if (badge == "Host") ChillGoldIcon else ChillPurpleAccent,
                        text = msg.message ?: "",
                        id = msg.id,
                        userId = msg.user_id,
                        createdAt = msg.created_at,
                        messageType = if (isSystem) "system" else if (isGift) "gift" else (rawType ?: "chat"),
                        iconUrl = iconUrl,
                        senderNameBold = senderBold,
                        recipientNameBold = recipientBold
                    )
                }
                withContext(Dispatchers.Main) {
                    if (messages.isEmpty()) {
                        messages.addAll(mapped)
                    } else {
                        for (m in mapped) {
                            if (messages.none { it.id == m.id }) {
                                messages.add(m)
                            }
                        }
                    }
                }
            } else {
                val err = msgsRes.errorBody()?.string().orEmpty()
                logVoiceRoomDiagnostic(msgsRes.code() >= 500, "VoiceRoomScreen.initialFetch", "Failed fetching room_messages (${msgsRes.code()})", "roomId=$activeRoomId, err=$err")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logVoiceRoomDiagnostic(!ErrorMapper.isNetworkException(e), "VoiceRoomScreen.initialFetch", "Error fetching room data", "roomId=$activeRoomId", e)
        }
    }
}

internal fun buildInitialSeededParticipants(
    activeRoomId: String,
    initialHostId: String,
    currentUserId: String,
    previewAvatarUserIds: List<String>
): List<SupabaseRoomParticipant> {
    if (activeRoomId.isBlank()) return emptyList()
    return buildList {
        if (initialHostId.isNotBlank()) {
            add(
                SupabaseRoomParticipant(
                    room_id = activeRoomId,
                    user_id = initialHostId,
                    role = "host",
                    is_mic_enabled = true
                )
            )
        }
        if (currentUserId.isNotBlank() && currentUserId != initialHostId) {
            add(
                SupabaseRoomParticipant(
                    room_id = activeRoomId,
                    user_id = currentUserId,
                    role = "listener",
                    is_mic_enabled = false
                )
            )
        }
        previewAvatarUserIds.forEach { uid ->
            if (uid.isNotBlank() && none { it.user_id == uid }) {
                add(
                    SupabaseRoomParticipant(
                        room_id = activeRoomId,
                        user_id = uid,
                        role = if (uid == initialHostId) "host" else "listener",
                        is_mic_enabled = (uid == initialHostId)
                    )
                )
            }
        }
    }
}

internal data class VoiceRoomMetaDelta(
    val themeKey: String? = null,
    val title: String? = null,
    val description: String? = null,
    val language: String? = null,
    val countryCode: String? = null,
    val isPrivate: Boolean? = null,
    val hasHostLeftAt: Boolean = false,
    val hostLeftAt: String? = null
)

internal fun parseVoiceRoomChangedDelta(record: org.json.JSONObject): VoiceRoomMetaDelta {
    val themeKey = record.optString("theme_key").trim()
        .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    val title = record.optString("title")
        .takeIf { record.has("title") && !record.isNull("title") && it.isNotBlank() }
    val description = if (record.has("description") && !record.isNull("description")) {
        record.optString("description")
    } else {
        null
    }
    val language = record.optString("language")
        .takeIf { record.has("language") && !record.isNull("language") && it.isNotBlank() }
    val countryCode = record.optString("language_code")
        .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        ?: record.optString("country_code")
            .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    val isPrivate = if (record.has("is_private") && !record.isNull("is_private")) {
        record.optBoolean("is_private")
    } else {
        null
    }
    val hasHostLeftAt = record.has("host_left_at")
    val hostLeftAt = if (hasHostLeftAt && !record.isNull("host_left_at")) {
        record.optString("host_left_at").takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    } else {
        null
    }
    return VoiceRoomMetaDelta(
        themeKey = themeKey,
        title = title,
        description = description,
        language = language,
        countryCode = countryCode,
        isPrivate = isPrivate,
        hasHostLeftAt = hasHostLeftAt,
        hostLeftAt = hostLeftAt
    )
}

internal fun parseHostLeftEpochMs(hostLeftAtIso: String?): Long {
    if (hostLeftAtIso.isNullOrBlank()) return 0L
    return try {
        java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.parse(hostLeftAtIso.take(19))?.time ?: 0L
    } catch (_: Exception) {
        0L
    }
}

internal data class VoiceRoomSeededConfig(
    val title: String,
    val tag: String,
    val description: String,
    val language: String,
    val countryCode: String,
    val isPrivate: Boolean,
    val joinCode: String,
    val themeKey: String,
    val hostId: String
)

internal fun resolveVoiceRoomSeededConfig(
    activeRoomTitle: String,
    activeRoomHostId: String?,
    seed: com.example.ActiveRoomSeed?
): VoiceRoomSeededConfig {
    return VoiceRoomSeededConfig(
        title = seed?.title?.takeIf { it.isNotBlank() } ?: activeRoomTitle.ifBlank { "Voice Circle" },
        tag = seed?.tag?.takeIf { it.isNotBlank() } ?: "Chill",
        description = seed?.description.orEmpty(),
        language = seed?.language.orEmpty(),
        countryCode = seed?.countryCode?.takeIf { it.isNotBlank() } ?: "in",
        isPrivate = seed?.isPrivate ?: false,
        joinCode = seed?.joinCode.orEmpty(),
        themeKey = seed?.themeKey?.takeIf { it.isNotBlank() }
            ?: com.example.voiceroom.RoomThemesRepository.DEFAULT_THEME_KEY,
        hostId = seed?.hostId?.takeIf { it.isNotBlank() }
            ?: activeRoomHostId?.takeIf { it.isNotBlank() }
            ?: ""
    )
}

internal class VoiceRoomConfigState(initial: VoiceRoomSeededConfig) {
    val title = androidx.compose.runtime.mutableStateOf(initial.title)
    val tags = androidx.compose.runtime.mutableStateOf(initial.tag)
    val description = androidx.compose.runtime.mutableStateOf(initial.description)
    val language = androidx.compose.runtime.mutableStateOf(initial.language)
    val countryCode = androidx.compose.runtime.mutableStateOf(initial.countryCode)
    val isPrivate = androidx.compose.runtime.mutableStateOf(initial.isPrivate)
    val joinCode = androidx.compose.runtime.mutableStateOf(initial.joinCode)
    val themeKey = androidx.compose.runtime.mutableStateOf(initial.themeKey)
    val previewThemeKey = androidx.compose.runtime.mutableStateOf<String?>(null)
    val showServerThemeSheet = androidx.compose.runtime.mutableStateOf(false)
    val hostLeftAtIso = androidx.compose.runtime.mutableStateOf<String?>(null)
    val hostAwaySecondsLeft = androidx.compose.runtime.mutableStateOf<Int?>(null)
}

@androidx.compose.runtime.Composable
internal fun VoiceRoomHostAwayCountdownEffect(
    activeRoomId: String,
    hostLeftAtIso: String?,
    context: Context,
    onSecondsLeftChanged: (Int?) -> Unit,
    onTimeout: () -> Unit
) {
    androidx.compose.runtime.LaunchedEffect(activeRoomId, hostLeftAtIso) {
        val leftStr = hostLeftAtIso
        if (activeRoomId.isBlank() || leftStr.isNullOrBlank()) {
            onSecondsLeftChanged(null)
            return@LaunchedEffect
        }
        val leftEpoch = parseHostLeftEpochMs(leftStr)
        if (leftEpoch <= 0L) {
            onSecondsLeftChanged(null)
            return@LaunchedEffect
        }
        while (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == true && hostLeftAtIso == leftStr) {
            val elapsedSec = ((System.currentTimeMillis() - leftEpoch) / 1000L).toInt()
            val remaining = 180 - elapsedSec
            if (remaining > 0) {
                onSecondsLeftChanged(remaining)
                kotlinx.coroutines.delay(1000L)
            } else {
                onSecondsLeftChanged(0)
                withContext(Dispatchers.IO) {
                    try {
                        val token = SupabaseSessionManager.getBearerToken(context)
                        SupabaseClient.api.checkAndCleanupEndedRooms(auth = token)
                    } catch (_: Exception) {}
                }
                onTimeout()
                break
            }
        }
    }
}

@androidx.compose.runtime.Composable
internal fun VoiceRoomNoticesEffect(context: Context) {
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.example.realtime.RoomScreenShareManager.notices.collect { notice ->
            when (notice) {
                is com.example.realtime.ScreenShareNotice.ToastMessage -> {
                    com.example.util.ToastDeduper.showOnce(context, notice.message)
                }
                is com.example.realtime.ScreenShareNotice.ReauthRequired -> {
                    com.example.util.ToastDeduper.showOnce(context, notice.message, Toast.LENGTH_LONG)
                    SupabaseSessionManager.forceRefreshSession(context)
                }
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.example.games.RoomGamesManager.notices.collect { notice ->
            when (notice) {
                is com.example.games.RoomGameNotice.ToastMessage -> {
                    com.example.util.ToastDeduper.showOnce(context, notice.message)
                }
                is com.example.games.RoomGameNotice.ReauthRequired -> {
                    com.example.util.ToastDeduper.showOnce(context, notice.message, Toast.LENGTH_LONG)
                    SupabaseSessionManager.forceRefreshSession(context)
                }
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.example.games.NumberGuessManager.notices.collect { notice ->
            when (notice) {
                is com.example.games.RoomGameNotice.ToastMessage -> {
                    com.example.util.ToastDeduper.showOnce(context, notice.message)
                }
                is com.example.games.RoomGameNotice.ReauthRequired -> {
                    com.example.util.ToastDeduper.showOnce(context, notice.message, Toast.LENGTH_LONG)
                    SupabaseSessionManager.forceRefreshSession(context)
                }
            }
        }
    }
}

internal fun startInRoomBoardGameAction(
    context: Context,
    scope: kotlinx.coroutines.CoroutineScope,
    gameId: String,
    maxPlayers: Int,
    hubBoardGamesEnabled: Boolean,
    activeRoomId: String,
    isCurrentUserHost: Boolean,
    hubState: com.example.hub.HubState,
    linkedHubRoom: HubRoomState?,
    activeBoardVroom: VroomGameState?,
    isSeatedInBoard: Boolean,
    onSetPill: (InRoomInlinePillState?) -> Unit,
    onExpandStage: (expanded: Boolean, minimized: Boolean) -> Unit
) {
    com.example.games.RoomGamesManager.dismissGamesPicker()
    if (!hubBoardGamesEnabled || activeRoomId.isBlank()) return
    if (!isCurrentUserHost) {
        logVoiceRoomDiagnostic(false, "VoiceRoomGame.start", "Non-host tapped in-room game", "roomId=$activeRoomId, game=$gameId", category = "ROOM_GAME")
        onSetPill(InRoomInlinePillState.OnlyHost)
        return
    }
    val gameTitle = com.example.games.RoomGameRegistry.titleForHubGame(gameId)
    onSetPill(InRoomInlinePillState.Starting(gameId = gameId, gameTitle = gameTitle, maxPlayers = maxPlayers))
    if (!com.example.hub.GameHubRepository.canPlayRoomBoardGame(gameId)) {
        logVoiceRoomDiagnostic(false, "VoiceRoomGame.start", "Hub not ready; waking up", "roomId=$activeRoomId, game=$gameId, hub=${hubState::class.simpleName}", category = "ROOM_GAME")
        onSetPill(InRoomInlinePillState.WakingUp(gameId, maxPlayers))
        com.example.hub.GameHubRepository.reconnectNow()
        return
    }
    scope.launch {
        val ack = com.example.hub.GameHubRepository.createRoom(
            game = gameId,
            max = maxPlayers,
            linkVoiceRoomId = activeRoomId
        )
        if (ack.ok) {
            onSetPill(null)
            onExpandStage(true, false)
        } else {
            when (ack.error) {
                "game_already_open", "game_in_voice_room" -> {
                    val existingCode = ack.data?.optString("code")
                        ?.takeIf { it.isNotBlank() && it != "null" }
                        ?: ack.data?.optJSONObject("room")?.optString("code")
                            ?.takeIf { it.isNotBlank() && it != "null" }
                        ?: activeBoardVroom?.code.orEmpty()
                    if (existingCode.isNotBlank()) {
                        val alreadySeated = linkedHubRoom?.code == existingCode && isSeatedInBoard
                        if (alreadySeated) {
                            onSetPill(null)
                            onExpandStage(true, false)
                        } else {
                            var joinAck = com.example.hub.GameHubRepository.joinRoomInVoice(existingCode, activeRoomId)
                            if (!joinAck.ok && joinAck.error in setOf("room_full", "game_started", "already_started")) {
                                joinAck = com.example.hub.GameHubRepository.spectateRoomInVoice(existingCode, activeRoomId)
                            }
                            onSetPill(null)
                            if (joinAck.ok) {
                                onExpandStage(true, false)
                            } else {
                                logVoiceRoomDiagnostic(false, "VoiceRoomGame.joinExisting", "Failed joining open game", "roomId=$activeRoomId, code=$existingCode, err=${joinAck.error}", category = "ROOM_GAME")
                                com.example.hub.HubErrorMapper.mapAckError(context, joinAck.error)?.let { msg ->
                                    com.example.util.ToastDeduper.showOnce(context, msg)
                                }
                            }
                        }
                    } else {
                        logVoiceRoomDiagnostic(false, "VoiceRoomGame.start", "Existing game code missing", "roomId=$activeRoomId, game=$gameId, err=${ack.error}", category = "ROOM_GAME")
                        onSetPill(null)
                    }
                }
                "not_host" -> {
                    logVoiceRoomDiagnostic(false, "VoiceRoomGame.start", "Server rejected game start: not_host", "roomId=$activeRoomId, game=$gameId", category = "ROOM_GAME")
                    onSetPill(InRoomInlinePillState.OnlyHost)
                }
                "timeout", "offline", "legacy", "not_ready" -> {
                    logVoiceRoomDiagnostic(false, "VoiceRoomGame.start", "Game hub waking up (${ack.error})", "roomId=$activeRoomId, game=$gameId", category = "ROOM_GAME")
                    onSetPill(InRoomInlinePillState.WakingUp(gameId, maxPlayers))
                    com.example.hub.GameHubRepository.reconnectNow()
                }
                else -> {
                    if (com.example.hub.GameHubRepository.hubState.value !is com.example.hub.HubState.Ready) {
                        logVoiceRoomDiagnostic(false, "VoiceRoomGame.start", "Game hub disconnected during createRoom", "roomId=$activeRoomId, game=$gameId, err=${ack.error}", category = "ROOM_GAME")
                        onSetPill(InRoomInlinePillState.WakingUp(gameId, maxPlayers))
                        com.example.hub.GameHubRepository.reconnectNow()
                    } else {
                        logVoiceRoomDiagnostic(true, "VoiceRoomGame.start", "createRoom failed: ${ack.error}", "roomId=$activeRoomId, game=$gameId", category = "ROOM_GAME")
                        onSetPill(null)
                        com.example.hub.HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                            com.example.util.ToastDeduper.showOnce(context, msg)
                        }
                    }
                }
            }
        }
    }
}

internal fun retryInRoomBoardGameAction(
    scope: kotlinx.coroutines.CoroutineScope,
    gameId: String,
    maxPlayers: Int,
    hubBoardGamesEnabled: Boolean,
    activeRoomId: String,
    isCurrentUserHost: Boolean,
    onSetPill: (InRoomInlinePillState?) -> Unit,
    onStartBoardGame: (String, Int) -> Unit
) {
    if (!hubBoardGamesEnabled || activeRoomId.isBlank() || !isCurrentUserHost) return
    val gameTitle = com.example.games.RoomGameRegistry.titleForHubGame(gameId)
    onSetPill(InRoomInlinePillState.Starting(gameId, gameTitle, maxPlayers))
    com.example.hub.GameHubRepository.reconnectNow()
    scope.launch {
        com.example.hub.GameHubRepository.ensureConnected(forceTokenRefresh = false)
        kotlinx.coroutines.delay(400L)
        if (com.example.hub.GameHubRepository.canPlayRoomBoardGame(gameId)) {
            onStartBoardGame(gameId, maxPlayers)
        } else {
            onSetPill(InRoomInlinePillState.WakingUp(gameId, maxPlayers))
        }
    }
}

internal fun openOrJoinInRoomBoardGameAction(
    context: Context,
    scope: kotlinx.coroutines.CoroutineScope,
    vroom: VroomGameState?,
    linkedHubRoom: HubRoomState?,
    activeRoomId: String,
    currentUserId: String,
    hubBoardGamesAvailable: Boolean,
    onSetPill: (InRoomInlinePillState?) -> Unit,
    onExpandStage: (expanded: Boolean, minimized: Boolean) -> Unit
) {
    if (vroom == null || activeRoomId.isBlank()) return
    val inLinkedRoom = linkedHubRoom != null && linkedHubRoom.code == vroom.code
    val alreadySeated = vroom.players.any { it.uid.equals(currentUserId, ignoreCase = true) }
    if (inLinkedRoom && alreadySeated) {
        onExpandStage(true, false)
    } else if (!hubBoardGamesAvailable) {
        onSetPill(InRoomInlinePillState.WakingUp(vroom.game, vroom.max))
        com.example.hub.GameHubRepository.reconnectNow()
    } else {
        scope.launch {
            val isWaitingAndOpen = !vroom.status.equals("playing", ignoreCase = true) &&
                vroom.players.size < vroom.max &&
                !alreadySeated
            val ack = when {
                isWaitingAndOpen -> com.example.hub.GameHubRepository.joinRoomInVoice(vroom.code, activeRoomId)
                !inLinkedRoom -> com.example.hub.GameHubRepository.spectateRoomInVoice(vroom.code, activeRoomId)
                else -> com.example.hub.HubAck(ok = true)
            }
            if (ack.ok) {
                onSetPill(null)
                onExpandStage(true, false)
            } else if (ack.error in setOf("timeout", "offline", "legacy", "not_ready")) {
                onSetPill(InRoomInlinePillState.WakingUp(vroom.game, vroom.max))
                com.example.hub.GameHubRepository.reconnectNow()
            } else {
                com.example.hub.HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                    com.example.util.ToastDeduper.showOnce(context, msg)
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
internal fun VoiceRoomRootBox(
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) {
    androidx.compose.foundation.layout.Box(modifier = modifier, content = content)
}

@androidx.compose.runtime.Composable
internal fun VoiceRoomHudColumn(
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    androidx.compose.foundation.layout.Column(modifier = modifier, content = content)
}




