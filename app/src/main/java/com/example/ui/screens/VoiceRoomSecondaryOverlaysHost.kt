package com.example.ui.screens

import android.content.Context
import android.media.projection.MediaProjectionManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.AuthViewModel
import com.example.ModerationManager
import com.example.MyModerationStatus
import com.example.RoomEndSummaryResponse
import com.example.SpeakerRequestItem
import com.example.SupabaseClient
import com.example.SupabaseRoomParticipant
import com.example.SupabaseSpeakerRequest
import com.example.UserProfile
import com.example.db.LocalGroupConversation
import com.example.realtime.AgoraVoiceManager
import com.example.realtime.VoiceRoomRealtimeManager
import com.example.repository.BlockRepository
import com.example.repository.GroupChatRepository
import com.example.service.OverlayPermissionHelper
import com.example.service.VoiceRoomOverlayManager
import com.example.ui.components.BlockUserConfirmDialog
import com.example.ui.components.SafeShareCountdownDialog
import com.example.ui.components.SoftWarningIcon
import com.example.ui.screens.chat.DirectChatScreen
import com.example.ui.screens.voiceroom.GiftReceiverUser
import com.example.ui.screens.voiceroom.InviteToTalkDialog
import com.example.ui.screens.voiceroom.VoiceRoomAttachedGroup
import com.example.ui.screens.voiceroom.YeetalkDrawerParticipant
import com.example.ui.screens.voiceroom.YeetalkParticipantsSideDrawer
import com.example.ui.theme.LocalFunkyColors
import com.example.util.RoomShareHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun buildGiftReceiversList(
    participantsData: List<SupabaseRoomParticipant>,
    supabaseProfiles: List<UserProfile>,
    roomHostId: String?,
    hostSeat: ChillRoomSpeaker,
    speakerSeats: List<ChillRoomSpeaker>,
    blockedUserIds: Set<String>
): List<GiftReceiverUser> {
    val list = mutableListOf<GiftReceiverUser>()
    val hUid = hostSeat.userId.ifBlank { roomHostId ?: "" }
    if (hUid.isNotBlank() && !blockedUserIds.contains(hUid)) {
        list.add(
            GiftReceiverUser(
                userId = hUid,
                name = hostSeat.name,
                avatarUrl = hostSeat.imageUrl,
                countryCode = hostSeat.flagCode,
                role = "host"
            )
        )
    }
    speakerSeats.forEach { sp ->
        if (sp.userId.isNotBlank() && !blockedUserIds.contains(sp.userId)) {
            list.add(
                GiftReceiverUser(
                    userId = sp.userId,
                    name = sp.name,
                    avatarUrl = sp.imageUrl,
                    countryCode = sp.flagCode,
                    role = "speaker"
                )
            )
        }
    }
    participantsData.filter { p ->
        p.user_id != hUid &&
            !blockedUserIds.contains(p.user_id) &&
            speakerSeats.none { it.userId == p.user_id }
    }.forEach { p ->
        val pProfile = supabaseProfiles.find { it.uid == p.user_id }
        val snippet = VoiceRoomRealtimeManager.getUserSnippet(p.user_id)
        val name = pProfile?.displayName?.ifBlank { null }
            ?: pProfile?.username?.ifBlank { null }
            ?: snippet?.name?.ifBlank { null }
            ?: "Listener"
        val avatar = pProfile?.avatar?.ifBlank { null } ?: snippet?.avatar
        val flagCode = pProfile?.countryCode?.ifBlank { null } ?: snippet?.countryCode ?: "in"
        list.add(
            GiftReceiverUser(
                userId = p.user_id,
                name = name,
                avatarUrl = avatar,
                countryCode = flagCode,
                role = "listener"
            )
        )
    }
    return list.distinctBy { it.userId }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoiceRoomChatAndInviteSheetsHost(
    showChatSheet: Boolean,
    sheetState: SheetState,
    privateChats: List<PrivateChatItem>,
    selectedThemeIndex: Int,
    onDismissChatSheet: () -> Unit,
    onSelectPrivateChat: (PrivateChatItem) -> Unit,
    showInviteFriendSheet: Boolean,
    roomTitle: String,
    activeRoomTitle: String,
    activeRoomId: String,
    onDismissInviteSheet: () -> Unit,
    activeInRoomDmPartner: PrivateChatItem?,
    onCloseDirectChat: () -> Unit
) {
    if (showChatSheet) {
        val funkyColors = LocalFunkyColors.current
        ModalBottomSheet(
            onDismissRequest = onDismissChatSheet,
            sheetState = sheetState,
            containerColor = funkyColors.bg,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = funkyColors.line)
            }
        ) {
            ChatBottomSheetContent(
                privateChats = privateChats,
                selectedThemeIndex = selectedThemeIndex,
                onChatClick = onSelectPrivateChat,
                onClose = onDismissChatSheet
            )
        }
    }

    if (showInviteFriendSheet) {
        val currentTheme = roomThemes[selectedThemeIndex]
        val displayRoomName = roomTitle.ifBlank { activeRoomTitle.ifBlank { "FunkyTalk Room" } }
        val displayInviteLink = RoomShareHelper.buildDefaultInviteLink(activeRoomId)
        ModalBottomSheet(
            onDismissRequest = onDismissInviteSheet,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = currentTheme.cardBgColor,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            InviteFriendBottomSheetContent(
                isDarkMode = currentTheme.isDark,
                roomName = displayRoomName,
                roomId = activeRoomId,
                inviteLink = displayInviteLink,
                onDismiss = onDismissInviteSheet
            )
        }
    }

    if (activeInRoomDmPartner != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onCloseDirectChat
                )
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f)
                    .align(Alignment.BottomCenter)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {},
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = LocalFunkyColors.current.bg,
                shadowElevation = 18.dp
            ) {
                DirectChatScreen(
                    partnerUserId = activeInRoomDmPartner.id,
                    partnerName = activeInRoomDmPartner.name,
                    partnerAvatarUrl = activeInRoomDmPartner.imageUrl,
                    partnerCountryCode = activeInRoomDmPartner.flagCode,
                    embeddedInSheet = true,
                    onBack = onCloseDirectChat
                )
            }
        }
    }
}

@Composable
internal fun VoiceRoomDrawerAndGroupOverlay(
    context: Context,
    scope: CoroutineScope,
    visible: Boolean,
    drawerTalkers: List<YeetalkDrawerParticipant>,
    drawerAudience: List<YeetalkDrawerParticipant>,
    pendingRequests: List<SpeakerRequestItem>,
    isCurrentUserHost: Boolean,
    isRefreshing: Boolean,
    currentTheme: RoomTheme,
    activeRoomId: String,
    currentUserId: String,
    currentUserName: String,
    attachedGroup: VoiceRoomAttachedGroup?,
    existingJoinedGroup: LocalGroupConversation?,
    combinedMyGroups: List<LocalGroupConversation>,
    isGroupJoining: Boolean,
    attachedGroupJoinStatus: String?,
    onDismiss: () -> Unit,
    onAddGroupChatClick: () -> Unit,
    onSelectPerson: (ModerationTargetUser) -> Unit,
    onInviteToMicClick: (String, String) -> Unit,
    onKickUserClick: (String, String) -> Unit,
    onRespondToSpeakerRequest: (String, Boolean) -> Unit,
    onRefreshAudience: () -> Unit,
    onJoiningChange: (Boolean) -> Unit,
    onJoinStatusChange: (String?) -> Unit,
    onOpenGroup: (LocalGroupConversation) -> Unit,
    onRemoveAttachedGroup: () -> Unit
) {
    YeetalkParticipantsSideDrawer(
        visible = visible,
        talkers = drawerTalkers,
        audience = drawerAudience,
        pendingRequests = pendingRequests,
        isCurrentUserHost = isCurrentUserHost,
        isRefreshing = isRefreshing,
        currentTheme = currentTheme,
        onDismiss = onDismiss,
        onAddGroupChatClick = onAddGroupChatClick,
        onTalkerClick = { talker ->
            if (talker.userId.isNotBlank() && talker.userId != currentUserId) {
                onDismiss()
                onSelectPerson(
                    ModerationTargetUser(
                        userId = talker.userId,
                        name = talker.name,
                        imageUrl = talker.avatarUrl,
                        flagCode = talker.countryCode,
                        role = if (talker.isHost) "host" else "speaker"
                    )
                )
            }
        },
        onAudienceClick = { listener ->
            if (listener.userId.isNotBlank() && listener.userId != currentUserId) {
                onDismiss()
                onSelectPerson(
                    ModerationTargetUser(
                        userId = listener.userId,
                        name = listener.name,
                        imageUrl = listener.avatarUrl,
                        flagCode = listener.countryCode,
                        role = "listener"
                    )
                )
            }
        },
        onInviteToMicClick = onInviteToMicClick,
        onKickUserClick = onKickUserClick,
        onRespondToSpeakerRequest = onRespondToSpeakerRequest,
        onRefreshAudience = onRefreshAudience,
        attachedGroup = attachedGroup,
        currentUserId = currentUserId,
        isGroupJoining = isGroupJoining,
        isUserAlreadyInAttachedGroup = existingJoinedGroup != null,
        attachedGroupJoinStatus = attachedGroupJoinStatus,
        onJoinAttachedGroupClick = {
            val held = attachedGroup ?: return@YeetalkParticipantsSideDrawer
            if (held.inviteCode.isBlank()) {
                Toast.makeText(context, "Invite link unavailable for this group", Toast.LENGTH_SHORT).show()
            } else if (!isGroupJoining) {
                onJoiningChange(true)
                scope.launch {
                    val res = GroupChatRepository.joinGroupByInvite(context, held.inviteCode)
                    onJoiningChange(false)
                    res.onSuccess { joinedRes ->
                        onJoinStatusChange(joinedRes.status)
                        GroupChatRepository.syncUserGroups(context)
                        if (joinedRes.status.equals("joined", ignoreCase = true)) {
                            val targetGroup = combinedMyGroups.find { it.id == held.groupId } ?: LocalGroupConversation(
                                id = held.groupId,
                                name = held.groupName,
                                description = held.description,
                                avatarUrl = held.avatarUrl,
                                memberCount = held.memberCount.coerceAtLeast(1),
                                approveNewMembers = held.approveNewMembers,
                                whoCanAddMembers = held.whoCanAddMembers,
                                myStatus = "joined"
                            )
                            Toast.makeText(context, "Joined ${held.groupName}!", Toast.LENGTH_SHORT).show()
                            onDismiss()
                            onOpenGroup(targetGroup)
                        } else {
                            Toast.makeText(context, "Join request sent to ${held.groupName} admins", Toast.LENGTH_SHORT).show()
                        }
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Could not join group", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        },
        onOpenAttachedGroupClick = {
            val held = attachedGroup ?: return@YeetalkParticipantsSideDrawer
            val targetGroup = existingJoinedGroup ?: LocalGroupConversation(
                id = held.groupId,
                name = held.groupName,
                description = held.description,
                avatarUrl = held.avatarUrl,
                memberCount = held.memberCount.coerceAtLeast(1),
                approveNewMembers = held.approveNewMembers,
                whoCanAddMembers = held.whoCanAddMembers,
                myStatus = "joined"
            )
            onOpenGroup(targetGroup)
        },
        onRemoveAttachedGroupClick = {
            onRemoveAttachedGroup()
            VoiceRoomRealtimeManager.broadcastRoomGroupUpdate(
                roomId = activeRoomId,
                groupId = "",
                groupName = "",
                description = "",
                avatarUrl = "",
                inviteCode = "",
                memberCount = 1,
                approveNewMembers = false,
                whoCanAddMembers = "admins",
                holderUserId = currentUserId,
                holderName = currentUserName,
                action = "removed"
            )
        }
    )
}

@Composable
internal fun VoiceRoomSuspensionAndLeaveDialogs(
    context: Context,
    scope: CoroutineScope,
    viewModel: AuthViewModel?,
    activeRoomId: String,
    isRoomDarkMode: Boolean,
    myModerationStatus: MyModerationStatus?,
    showHostLeaveDialog: Boolean,
    onDismissHostLeave: () -> Unit,
    onRoomEnded: () -> Unit,
    onRoomEndSummary: (RoomEndSummaryResponse) -> Unit,
    onBack: () -> Unit,
    showSafeShareDialog: Boolean,
    onDismissSafeShare: () -> Unit,
    onLaunchMediaProjection: (android.content.Intent) -> Unit,
    pendingInviteState: SupabaseSpeakerRequest?,
    roomHostProfile: UserProfile?,
    onClearPendingInvite: () -> Unit,
    pendingBlockTarget: Pair<String, String>?,
    isBlockingUser: Boolean,
    onBlockingChange: (Boolean) -> Unit,
    onClearBlockTarget: () -> Unit,
    onBlockSuccess: () -> Unit
) {
    if (myModerationStatus?.action_type == "suspend" && ModerationManager.isActionActive(myModerationStatus)) {
        val funkyColors = LocalFunkyColors.current
        AlertDialog(
            onDismissRequest = { /* Modal cannot be dismissed without leaving */ },
            icon = {
                SoftWarningIcon(size = 36.dp, color = Color(0xFFDC2626))
            },
            title = {
                Text(
                    text = "Account Suspended",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = funkyColors.ink
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your access to Funkytalk voice rooms has been suspended due to moderation policy violations.",
                        fontSize = 14.sp,
                        color = funkyColors.mute
                    )
                    Surface(
                        color = if (funkyColors.isDark) Color(0xFF7F1D1D).copy(alpha = 0.35f) else Color(0xFFFEF2F2),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "Reason: ${myModerationStatus.reason ?: "Violation of Community Guidelines"}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (funkyColors.isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B)
                            )
                            if (!myModerationStatus.expires_at.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Suspension expires: ${myModerationStatus.expires_at}",
                                    fontSize = 12.sp,
                                    color = if (funkyColors.isDark) Color(0xFFFECACA) else Color(0xFFB91C1C)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onBack,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) {
                    Text("Leave Room", color = Color.White)
                }
            },
            shape = RoundedCornerShape(20.dp),
            containerColor = funkyColors.surface
        )
    }

    if (showHostLeaveDialog) {
        HostLeaveRoomSheet(
            onDismiss = onDismissHostLeave,
            onLeaveOnly = {
                onDismissHostLeave()
                viewModel?.hostLeaveRoomOnly(context, trigger = "host_leave_only_dialog") {
                    if (OverlayPermissionHelper.canDrawOverlays(context)) {
                        VoiceRoomOverlayManager.startServiceIfPermitted(context)
                    }
                    onBack()
                }
            },
            onEndRoom = {
                onDismissHostLeave()
                scope.launch(Dispatchers.IO) {
                    withContext(Dispatchers.Main) {
                        onRoomEnded()
                    }
                    AgoraVoiceManager.leaveChannel()
                    AgoraVoiceManager.muteLocalAudioStream(true)
                    viewModel?.setMicEnabled(false)
                    viewModel?.endActiveVoiceRoom(context) {}
                    var summary: RoomEndSummaryResponse? = null
                    for (retry in 1..3) {
                        try {
                            val summaryRes = SupabaseClient.api.getRoomEndSummary(roomIdEq = "eq.$activeRoomId")
                            if (summaryRes.isSuccessful && !summaryRes.body().isNullOrEmpty()) {
                                summary = summaryRes.body()!!.first()
                                break
                            }
                        } catch (_: Exception) {}
                        delay(500)
                    }
                    if (summary != null) {
                        withContext(Dispatchers.Main) {
                            onRoomEndSummary(summary)
                        }
                    }
                }
            }
        )
    }

    if (showSafeShareDialog) {
        SafeShareCountdownDialog(
            isDarkMode = isRoomDarkMode,
            onContinueToCapture = {
                onDismissSafeShare()
                val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                if (projectionManager != null) {
                    onLaunchMediaProjection(projectionManager.createScreenCaptureIntent())
                } else {
                    Toast.makeText(context, "Screen capture is unavailable on this device.", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = onDismissSafeShare
        )
    }

    pendingInviteState?.let { invite ->
        InviteToTalkDialog(
            hostName = roomHostProfile?.displayName ?: roomHostProfile?.username ?: "Host",
            hostAvatarUrl = roomHostProfile?.avatar,
            hostCountryCode = roomHostProfile?.countryCode ?: "in",
            onDismiss = {
                val invId = invite.id
                onClearPendingInvite()
                viewModel?.respondToSpeakerInvite(invId, false, activeRoomId, context) { _, _ -> }
            },
            onAccept = {
                val invId = invite.id
                onClearPendingInvite()
                viewModel?.respondToSpeakerInvite(invId, true, activeRoomId, context) { ok, msg ->
                    Toast.makeText(context, msg ?: (if (ok) "You are now a speaker!" else "Failed to accept invite"), Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    pendingBlockTarget?.let { (targetUid, targetName) ->
        BlockUserConfirmDialog(
            displayName = targetName,
            isBlocking = isBlockingUser,
            onDismiss = {
                if (!isBlockingUser) onClearBlockTarget()
            },
            onConfirm = {
                onBlockingChange(true)
                scope.launch {
                    BlockRepository.blockUser(context, targetUid)
                        .onSuccess {
                            onBlockingChange(false)
                            onClearBlockTarget()
                            onBlockSuccess()
                            Toast.makeText(context, "$targetName blocked", Toast.LENGTH_SHORT).show()
                        }
                        .onFailure { err ->
                            onBlockingChange(false)
                            Toast.makeText(
                                context,
                                err.message ?: "Failed to block user.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                }
            }
        )
    }
}
