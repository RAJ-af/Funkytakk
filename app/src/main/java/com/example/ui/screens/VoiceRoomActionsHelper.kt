package com.example.ui.screens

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
    onEntryAnimation: (String, String) -> Unit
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
