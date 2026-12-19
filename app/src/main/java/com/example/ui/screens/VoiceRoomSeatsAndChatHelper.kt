package com.example.ui.screens

import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ModerationManager
import com.example.MyModerationStatus
import com.example.SendRoomMessageRequest
import com.example.SupabaseClient
import com.example.SupabaseRoomParticipant
import com.example.SupabaseSessionManager
import com.example.UserProfile
import com.example.db.LocalDmConversation
import com.example.realtime.CachedVoiceProfile
import com.example.realtime.VoiceRoomProfileManager
import com.example.realtime.VoiceRoomRealtimeManager
import com.example.util.ErrorMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class VoiceRoomSeatsBundle(
    val hostSeat: ChillRoomSpeaker,
    val allRoomSeats: List<ChillRoomSpeaker>,
    val speakerSeats: List<ChillRoomSpeaker>,
    val listenerSeats: List<Triple<String, String, String>>,
    val listenerUserIds: List<String>,
    val speakers: List<ChillRoomSpeaker>
)

internal fun computeVoiceRoomSeats(
    participantsData: List<SupabaseRoomParticipant>,
    supabaseProfiles: List<UserProfile>,
    voiceProfilesState: Map<String, CachedVoiceProfile>,
    roomHostId: String?,
    isHostPresent: Boolean,
    currentUserProfile: UserProfile?,
    currentUserId: String,
    isMicOn: Boolean,
    speakingUserIds: Set<String>,
    blockedUserIds: Set<String>
): VoiceRoomSeatsBundle {
    val hostProfile = supabaseProfiles.find { it.uid == roomHostId }
    val hostCachedProf = voiceProfilesState[roomHostId ?: ""] ?: VoiceRoomProfileManager.getCachedProfile(roomHostId ?: "")
    val hostSnippet = VoiceRoomRealtimeManager.getUserSnippet(roomHostId ?: "")
    val hostName = hostProfile?.displayName?.ifBlank { null }
        ?: hostProfile?.username?.ifBlank { null }
        ?: hostCachedProf?.name?.ifBlank { null }
        ?: hostSnippet?.name?.ifBlank { null }
        ?: (if (currentUserId == roomHostId) (currentUserProfile?.displayName?.ifBlank { null } ?: currentUserProfile?.username?.ifBlank { null }) else null)
        ?: "Host"
    val hostAvatar = hostProfile?.avatar?.ifBlank { null }
        ?: hostCachedProf?.avatar?.ifBlank { null }
        ?: hostSnippet?.avatar?.ifBlank { null }
        ?: (if (currentUserId == roomHostId) currentUserProfile?.avatar?.ifBlank { null } else null)
        ?: "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400"
    val hostFlag = hostProfile?.countryCode ?: hostCachedProf?.countryCode ?: hostSnippet?.countryCode ?: "in"
    val pHost = participantsData.find { it.user_id == roomHostId }
    val hostUid = hostProfile?.uid ?: (roomHostId ?: "")

    val hostSeat = ChillRoomSpeaker(
        name = hostName,
        imageUrl = hostAvatar,
        flagCode = hostFlag,
        isMuted = if (currentUserId == roomHostId) !isMicOn else (pHost?.let { !it.is_mic_enabled } ?: true),
        isCenter = true,
        gradientColors = listOf(Color(0xFFFFB800), Color(0xFFF59E0B), Color(0xFFFFB800)),
        isHost = true,
        userId = hostUid,
        isHostAway = !isHostPresent,
        isSpeaking = speakingUserIds.contains(hostUid)
    )

    val allRoomSeats = if (participantsData.isEmpty()) {
        listOf(hostSeat)
    } else {
        participantsData.map { p ->
            val pProfile = supabaseProfiles.find { it.uid == p.user_id }
            val cachedProf = voiceProfilesState[p.user_id] ?: VoiceRoomProfileManager.getCachedProfile(p.user_id)
            val snippet = VoiceRoomRealtimeManager.getUserSnippet(p.user_id)
            val isHost = (p.role == "host") || (p.user_id == roomHostId)
            val roleLabel = if (isHost) "Host" else if (p.role == "speaker") "Speaker" else "Learner"
            val name = pProfile?.displayName?.ifBlank { null }
                ?: pProfile?.username?.ifBlank { null }
                ?: cachedProf?.name?.ifBlank { null }
                ?: snippet?.name?.ifBlank { null }
                ?: (if (p.user_id == currentUserId) (currentUserProfile?.displayName?.ifBlank { null } ?: currentUserProfile?.username?.ifBlank { null }) else null)
                ?: roleLabel
            val avatar = pProfile?.avatar?.ifBlank { null }
                ?: cachedProf?.avatar?.ifBlank { null }
                ?: snippet?.avatar?.ifBlank { null }
                ?: (if (p.user_id == currentUserId) currentUserProfile?.avatar?.ifBlank { null } else null)
                ?: "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400"
            val flagCode = pProfile?.countryCode ?: cachedProf?.countryCode ?: snippet?.countryCode ?: "in"
            ChillRoomSpeaker(
                name = name,
                imageUrl = avatar,
                flagCode = flagCode,
                isMuted = if (p.user_id == currentUserId) !isMicOn else !p.is_mic_enabled,
                isCenter = isHost,
                gradientColors = if (isHost) listOf(Color(0xFFFFB800), Color(0xFFF59E0B), Color(0xFFFFB800)) else listOf(Color(0xFF8B5CF6), Color(0xFFEC4899)),
                isHost = isHost,
                userId = p.user_id,
                isHostAway = if (isHost) !isHostPresent else false,
                isSpeaking = speakingUserIds.contains(p.user_id)
            )
        }
    }

    val speakerSeats = participantsData.filter { p ->
        val isHost = (p.role == "host") || (p.user_id == roomHostId)
        !isHost && p.role == "speaker" && !blockedUserIds.contains(p.user_id)
    }.sortedBy { it.joined_at ?: "" }.take(7).map { p ->
        val pProfile = supabaseProfiles.find { it.uid == p.user_id }
        val cachedProf = voiceProfilesState[p.user_id] ?: VoiceRoomProfileManager.getCachedProfile(p.user_id)
        val snippet = VoiceRoomRealtimeManager.getUserSnippet(p.user_id)
        val name = pProfile?.displayName?.ifBlank { null }
            ?: pProfile?.username?.ifBlank { null }
            ?: cachedProf?.name?.ifBlank { null }
            ?: snippet?.name?.ifBlank { null }
            ?: (if (p.user_id == currentUserId) (currentUserProfile?.displayName?.ifBlank { null } ?: currentUserProfile?.username?.ifBlank { null }) else null)
            ?: "Speaker"
        val avatar = pProfile?.avatar?.ifBlank { null }
            ?: cachedProf?.avatar?.ifBlank { null }
            ?: snippet?.avatar?.ifBlank { null }
            ?: (if (p.user_id == currentUserId) currentUserProfile?.avatar?.ifBlank { null } else null)
            ?: "https://images.unsplash.com/photo-1506794778202-cad84cf45f1d?w=400"
        val flagCode = pProfile?.countryCode?.ifBlank { null }
            ?: cachedProf?.countryCode
            ?: snippet?.countryCode
            ?: "in"
        ChillRoomSpeaker(
            name = name,
            imageUrl = avatar,
            flagCode = flagCode,
            isMuted = if (p.user_id == currentUserId) !isMicOn else !p.is_mic_enabled,
            isCenter = false,
            gradientColors = listOf(Color(0xFF8B5CF6), Color(0xFFEC4899)),
            isHost = false,
            userId = p.user_id,
            isSpeaking = speakingUserIds.contains(p.user_id)
        )
    }

    val nonSpeakerParticipants = participantsData.filter { p ->
        val isHost = (p.role == "host") || (p.user_id == roomHostId)
        !isHost && p.role != "speaker" && !blockedUserIds.contains(p.user_id)
    }

    val listenerSeats = nonSpeakerParticipants.map { p ->
        val pProfile = supabaseProfiles.find { it.uid == p.user_id }
        val cachedProf = voiceProfilesState[p.user_id] ?: VoiceRoomProfileManager.getCachedProfile(p.user_id)
        val snippet = VoiceRoomRealtimeManager.getUserSnippet(p.user_id)
        val name = pProfile?.displayName?.ifBlank { null }
            ?: pProfile?.username?.ifBlank { null }
            ?: cachedProf?.name?.ifBlank { null }
            ?: snippet?.name?.ifBlank { null }
            ?: (if (p.user_id == currentUserId) (currentUserProfile?.displayName?.ifBlank { null } ?: currentUserProfile?.username?.ifBlank { null }) else null)
            ?: "Learner"
        val avatar = pProfile?.avatar?.ifBlank { null }
            ?: cachedProf?.avatar?.ifBlank { null }
            ?: snippet?.avatar?.ifBlank { null }
            ?: (if (p.user_id == currentUserId) currentUserProfile?.avatar?.ifBlank { null } else null)
            ?: "https://images.unsplash.com/photo-1517841905240-472988babdf9?w=400"
        val flagCode = pProfile?.countryCode?.ifBlank { null }
            ?: cachedProf?.countryCode
            ?: snippet?.countryCode
            ?: "in"
        Triple(name, avatar, flagCode)
    }

    return VoiceRoomSeatsBundle(
        hostSeat = hostSeat,
        allRoomSeats = allRoomSeats,
        speakerSeats = speakerSeats,
        listenerSeats = listenerSeats,
        listenerUserIds = nonSpeakerParticipants.map { it.user_id },
        speakers = listOf(hostSeat) + speakerSeats
    )
}

internal val VOICE_ROOM_FLUENT_EMOJIS: List<Pair<String, String>> = listOf(
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Smiling%20face%20with%20hearts/3D/smiling_face_with_hearts_3d.png" to "🥰",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Smiling%20face%20with%20sunglasses/3D/smiling_face_with_sunglasses_3d.png" to "😎",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Fire/3D/fire_3d.png" to "🔥",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Partying%20face/3D/partying_face_3d.png" to "🥳",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Red%20heart/3D/red_heart_3d.png" to "❤️",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Face%20with%20tears%20of%20joy/3D/face_with_tears_of_joy_3d.png" to "😂",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Sparkles/3D/sparkles_3d.png" to "✨",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Party%20popper/3D/party_popper_3d.png" to "🎉",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Star-struck/3D/star-struck_3d.png" to "🤩",
    "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/Ghost/3D/ghost_3d.png" to "👻"
)

internal fun mapDbConversationsToPrivateChats(
    dbConversations: List<LocalDmConversation>,
    blockedUserIds: Set<String>
): List<PrivateChatItem> {
    return dbConversations.filterNot { blockedUserIds.contains(it.otherUserId) }.map { conv ->
        val lastMsgPreview = when {
            conv.lastMessageText.startsWith("📷") || conv.lastMessageText.contains("Photo", ignoreCase = true) -> "Photo"
            conv.lastMessageText.startsWith("🎤") || conv.lastMessageText.contains("Voice message", ignoreCase = true) -> "Voice message"
            conv.lastMessageText.isBlank() -> "Encrypted conversation"
            else -> conv.lastMessageText
        }
        val formattedTime = if (conv.lastMessageTime > 0) {
            val diff = System.currentTimeMillis() - conv.lastMessageTime
            when {
                diff < 60_000 -> "Just now"
                diff < 3600_000 -> "${diff / 60_000}m"
                diff < 86400_000 -> "${diff / 3600_000}h"
                else -> "Yesterday"
            }
        } else "Now"

        PrivateChatItem(
            id = conv.otherUserId,
            name = conv.otherUserName.ifBlank { "User" },
            imageUrl = conv.otherUserAvatar.orEmpty().ifBlank { "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=400" },
            flagCode = conv.otherUserFlag.orEmpty().ifBlank { "in" },
            lastMessage = lastMsgPreview,
            time = formattedTime,
            unreadCount = conv.unreadCount,
            isOnline = true,
            isTyping = false
        )
    }
}

internal fun performSendRoomMessage(
    context: Context,
    scope: CoroutineScope,
    text: String,
    activeRoomId: String,
    currentUserId: String,
    roomHostId: String?,
    isCurrentUserHost: Boolean,
    participantsData: List<SupabaseRoomParticipant>,
    supabaseProfiles: List<UserProfile>,
    myModerationStatus: MyModerationStatus?,
    onClearInput: () -> Unit,
    onAppendMessage: (ChillRoomMessage) -> Unit,
    onModerationStatusUpdated: (MyModerationStatus?) -> Unit,
    onLogDiagnostic: (isError: Boolean, source: String, message: String, detail: String, error: Throwable?) -> Unit
) {
    if (text.isBlank()) return
    if (ModerationManager.isMessagingBlocked(myModerationStatus)) {
        val action = myModerationStatus?.action_type ?: "restricted"
        Toast.makeText(context, "Cannot send message: Your account is under $action moderation.", Toast.LENGTH_LONG).show()
        return
    }
    val msgToSend = text.trim()
    onClearInput()
    val localMsgId = "msg_${System.currentTimeMillis()}_${(100..999).random()}"
    val currentUserProfile = supabaseProfiles.find { it.uid == currentUserId }
    val senderName = currentUserProfile?.displayName ?: currentUserProfile?.username ?: "You"
    val senderAvatar = currentUserProfile?.avatar ?: "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=200"
    val badge = if (currentUserId == roomHostId) "Host" else null

    scope.launch(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val token = SupabaseSessionManager.getAuthenticatedBearerToken(context)
            val resolvedUuid = SupabaseSessionManager.getUserId(context)

            if (token.isNullOrBlank() ||
                resolvedUuid.isNullOrBlank() ||
                !SupabaseSessionManager.isValidUuid(resolvedUuid) ||
                !SupabaseSessionManager.isValidUuid(activeRoomId)
            ) {
                onLogDiagnostic(false, "VoiceRoomScreen.sendMessage", "Blocked sendMessage: missing auth or valid UUID", "roomId=$activeRoomId", null)
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Authentication required to send messages", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            val isParticipantOrHost = isCurrentUserHost ||
                participantsData.isEmpty() ||
                participantsData.any { it.user_id == resolvedUuid || it.user_id == currentUserId }
            if (!isParticipantOrHost) {
                onLogDiagnostic(false, "VoiceRoomScreen.sendMessage", "Blocked sendMessage: user not active room participant", "roomId=$activeRoomId", null)
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "You must be an active room participant to send messages.", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            val res = SupabaseClient.api.sendRoomMessage(
                auth = token,
                request = SendRoomMessageRequest(
                    room_id = activeRoomId,
                    user_id = resolvedUuid,
                    message = msgToSend
                )
            )

            if (res.isSuccessful) {
                val inserted = res.body()?.firstOrNull()
                val msgId = inserted?.id ?: localMsgId
                val createdAt = inserted?.created_at

                withContext(Dispatchers.Main) {
                    onAppendMessage(
                        ChillRoomMessage(
                            senderName = "You",
                            senderImageUrl = senderAvatar,
                            badge = badge,
                            badgeColor = if (badge == "Host") ChillGoldIcon else ChillPurpleAccent,
                            text = msgToSend,
                            id = msgId,
                            userId = resolvedUuid,
                            createdAt = createdAt
                        )
                    )
                }

                VoiceRoomRealtimeManager.broadcastRoomMessage(
                    roomId = activeRoomId,
                    message = msgToSend,
                    userId = resolvedUuid,
                    senderName = senderName,
                    senderAvatar = senderAvatar,
                    messageId = msgId
                )
            } else {
                val code = res.code()
                val errBody = res.errorBody()?.string() ?: ""
                Log.e("VoiceRoomScreen", "sendRoomMessage failed: code=$code, err=$errBody")
                val isRlsOrModerationDenied = code == 401 || code == 403 ||
                    errBody.contains("row-level security", ignoreCase = true) ||
                    errBody.contains("42501") ||
                    errBody.contains("muted", ignoreCase = true)
                onLogDiagnostic(!isRlsOrModerationDenied && code >= 500, "VoiceRoomScreen.sendMessage", "sendRoomMessage HTTP $code", "roomId=$activeRoomId, err=$errBody", null)
                withContext(Dispatchers.Main) {
                    if (isRlsOrModerationDenied) {
                        Toast.makeText(
                            context,
                            "You can't send messages in this room right now (muted or not a participant).",
                            Toast.LENGTH_LONG
                        ).show()
                        scope.launch(Dispatchers.IO) {
                            val updatedStatus = ModerationManager.fetchMyModerationStatus(context)
                            withContext(Dispatchers.Main) {
                                onModerationStatusUpdated(updatedStatus)
                            }
                        }
                    } else {
                        Toast.makeText(context, "Could not send message right now.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("VoiceRoomScreen", "Exception in sendRoomMessage", e)
            onLogDiagnostic(!ErrorMapper.isNetworkException(e), "VoiceRoomScreen.sendMessage", "Exception in sendRoomMessage", "roomId=$activeRoomId", e)
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Network error: message not sent", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
internal fun rememberVoiceRoomInlineContent(): Map<String, InlineTextContent> = remember {
    VOICE_ROOM_FLUENT_EMOJIS.associate { (url, unicode) ->
        unicode to InlineTextContent(
            Placeholder(
                width = 24.sp,
                height = 24.sp,
                placeholderVerticalAlign = PlaceholderVerticalAlign.Center
            )
        ) {
            AsyncImage(
                model = url,
                contentDescription = unicode,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
