package com.example.ui.screens.voiceroom

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.db.LocalGroupConversation
import com.example.repository.GroupChatRepository
import com.example.ui.components.SoftCloseIcon
import com.example.ui.components.SoftGroupIcon
import com.example.ui.components.SoftPlusIcon
import com.example.ui.screens.RoomTheme
import com.example.ui.screens.chat.GroupFlowContainer
import com.example.ui.screens.home.dialogs.CreateGroupBottomSheet
import kotlinx.coroutines.launch

@Immutable
data class VoiceRoomAttachedGroup(
    val groupId: String,
    val groupName: String,
    val description: String = "",
    val avatarUrl: String = "",
    val inviteCode: String = "",
    val memberCount: Int = 1,
    val approveNewMembers: Boolean = false,
    val whoCanAddMembers: String = "admins",
    val holderUserId: String = "",
    val holderName: String = ""
)

@Composable
fun RoomGroupPickerSheet(
    groups: List<LocalGroupConversation>,
    currentUserId: String,
    currentUserName: String,
    currentTheme: RoomTheme,
    currentlyAttachedGroupId: String?,
    onGroupAttached: (VoiceRoomAttachedGroup) -> Unit,
    onCreateNewGroupClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = currentTheme.isDark || currentTheme.isNeonLuxe
    val textPrimary = if (isDark) Color.White else Color(0xFF0F172A)
    val textMuted = if (isDark) Color.White.copy(alpha = 0.68f) else Color(0xFF64748B)
    val cardBg = if (isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF8FAFC)
    val cardBorder = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE2E8F0)
    val accent = if (currentTheme.isNeonLuxe) currentTheme.accentColor else Color(0xFF38BDF8)

    var attachingGroupId by remember { mutableStateOf<String?>(null) }

    val eligibleGroups = remember(groups) {
        groups
            .filter { it.myStatus.equals("joined", ignoreCase = true) && it.tombstoneReason.isNullOrBlank() && it.memberCount >= 1 }
            .distinctBy { it.id }
            .sortedByDescending { it.lastMessageTime }
    }

    LaunchedEffect(Unit) {
        GroupChatRepository.syncUserGroups(context)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag("room_group_picker_sheet")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.room_group_picker_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = textPrimary
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = stringResource(R.string.room_group_picker_subtitle),
                    fontSize = 12.sp,
                    color = textMuted,
                    lineHeight = 16.sp
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(cardBg)
                    .border(0.8.dp, cardBorder, CircleShape)
                    .clickable { onDismiss() },
                contentAlignment = Alignment.Center
            ) {
                SoftCloseIcon(size = 14.dp, color = textMuted)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Create Group (Min 1 Member) action card
        Surface(
            onClick = onCreateNewGroupClick,
            shape = RoundedCornerShape(16.dp),
            color = accent.copy(alpha = if (isDark) 0.16f else 0.12f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.48f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("room_create_group_min1_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    SoftPlusIcon(size = 18.dp, color = accent)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.room_group_create_min1),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary
                    )
                    Text(
                        text = "Solo creator (1 member) or add friends right away",
                        fontSize = 11.5.sp,
                        color = textMuted
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (eligibleGroups.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardBg,
                border = BorderStroke(0.8.dp, cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SoftGroupIcon(size = 28.dp, color = textMuted)
                    Text(
                        text = stringResource(R.string.room_group_empty_title),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary
                    )
                    Text(
                        text = stringResource(R.string.room_group_empty_sub),
                        fontSize = 12.sp,
                        color = textMuted
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(eligibleGroups, key = { it.id }) { group ->
                    val isBusy = attachingGroupId == group.id
                    val isSelected = currentlyAttachedGroupId == group.id
                    val isAdmin = group.myRole.equals("admin", ignoreCase = true) || group.isCreator
                    val canShareInvite = isAdmin || group.whoCanAddMembers.equals("members", ignoreCase = true)

                    Surface(
                        onClick = {
                            if (attachingGroupId != null) return@Surface
                            attachingGroupId = group.id
                            scope.launch {
                                var inviteRes = GroupChatRepository.getGroupInvite(context, group.id)
                                if (inviteRes.isFailure && isAdmin) {
                                    GroupChatRepository.setGroupInviteEnabled(context, group.id, true)
                                    inviteRes = GroupChatRepository.getGroupInvite(context, group.id)
                                }
                                attachingGroupId = null
                                inviteRes.onSuccess { info ->
                                    onGroupAttached(
                                        VoiceRoomAttachedGroup(
                                            groupId = group.id,
                                            groupName = group.name,
                                            description = group.description,
                                            avatarUrl = group.avatarUrl,
                                            inviteCode = info.code,
                                            memberCount = group.memberCount.coerceAtLeast(1),
                                            approveNewMembers = group.approveNewMembers,
                                            whoCanAddMembers = group.whoCanAddMembers,
                                            holderUserId = currentUserId,
                                            holderName = currentUserName.ifBlank { "Member" }
                                        )
                                    )
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: "Enable invite link in Group Settings first",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) accent.copy(alpha = 0.14f) else cardBg,
                        border = BorderStroke(
                            width = if (isSelected) 1.2.dp else 0.8.dp,
                            color = if (isSelected) accent.copy(alpha = 0.65f) else cardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("room_group_picker_item_${group.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (group.avatarUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = group.avatarUrl,
                                        contentDescription = group.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = group.name.take(1).uppercase(),
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = accent
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = group.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.room_group_members_format, group.memberCount.coerceAtLeast(1)),
                                        fontSize = 11.sp,
                                        color = textMuted
                                    )
                                    val permColor = if (!group.approveNewMembers) Color(0xFF10B981) else Color(0xFFF59E0B)
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = permColor.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (!group.approveNewMembers) R.string.room_group_direct_join_badge
                                                else R.string.room_group_approval_badge
                                            ),
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = permColor,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (!canShareInvite) {
                                        Text(
                                            text = "Admin only",
                                            fontSize = 9.5.sp,
                                            color = textMuted
                                        )
                                    }
                                }
                            }

                            if (isBusy) {
                                CircularProgressIndicator(
                                    color = accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) accent else accent.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = if (isSelected) "Held" else "Hold",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isSelected) Color(0xFF090D16) else accent,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceRoomGroupHoldHost(
    activeRoomId: String,
    currentUserId: String,
    currentUserName: String,
    currentTheme: RoomTheme,
    combinedMyGroups: List<LocalGroupConversation>,
    attachedRoomGroup: VoiceRoomAttachedGroup?,
    showRoomGroupPickerSheet: Boolean,
    showCreateRoomGroupSheet: Boolean,
    activeOpenedGroup: LocalGroupConversation?,
    onDismissPicker: () -> Unit,
    onOpenCreateGroup: () -> Unit,
    onDismissCreateGroup: () -> Unit,
    onAttachedGroupUpdated: (VoiceRoomAttachedGroup) -> Unit,
    onCloseOpenedGroup: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    if (showRoomGroupPickerSheet) {
        ModalBottomSheet(
            onDismissRequest = onDismissPicker,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = if (currentTheme.isDark || currentTheme.isNeonLuxe) Color(0xFF0B1324) else Color.White,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            RoomGroupPickerSheet(
                groups = combinedMyGroups,
                currentUserId = currentUserId,
                currentUserName = currentUserName,
                currentTheme = currentTheme,
                currentlyAttachedGroupId = attachedRoomGroup?.groupId,
                onGroupAttached = { attached ->
                    onAttachedGroupUpdated(attached)
                    onDismissPicker()
                    com.example.realtime.VoiceRoomRealtimeManager.broadcastRoomGroupUpdate(
                        roomId = activeRoomId,
                        groupId = attached.groupId,
                        groupName = attached.groupName,
                        description = attached.description,
                        avatarUrl = attached.avatarUrl,
                        inviteCode = attached.inviteCode,
                        memberCount = attached.memberCount,
                        approveNewMembers = attached.approveNewMembers,
                        whoCanAddMembers = attached.whoCanAddMembers,
                        holderUserId = attached.holderUserId,
                        holderName = attached.holderName,
                        action = "attached"
                    )
                    Toast.makeText(context, "${attached.groupName} is now held in this room", Toast.LENGTH_SHORT).show()
                },
                onCreateNewGroupClick = {
                    onDismissPicker()
                    onOpenCreateGroup()
                },
                onDismiss = onDismissPicker
            )
        }
    }

    if (showCreateRoomGroupSheet) {
        CreateGroupBottomSheet(
            onDismiss = onDismissCreateGroup,
            onGroupCreated = { created ->
                scope.launch {
                    GroupChatRepository.syncUserGroups(context, force = true)
                    var inviteRes = GroupChatRepository.getGroupInvite(context, created.id)
                    if (inviteRes.isFailure) {
                        GroupChatRepository.setGroupInviteEnabled(context, created.id, true)
                        inviteRes = GroupChatRepository.getGroupInvite(context, created.id)
                    }
                    val code = inviteRes.getOrNull()?.code.orEmpty()
                    val attached = VoiceRoomAttachedGroup(
                        groupId = created.id,
                        groupName = created.name,
                        description = created.description,
                        avatarUrl = created.avatarUrl,
                        inviteCode = code,
                        memberCount = (created.memberNames.size + 1).coerceAtLeast(1),
                        approveNewMembers = false,
                        whoCanAddMembers = "admins",
                        holderUserId = currentUserId,
                        holderName = currentUserName
                    )
                    onAttachedGroupUpdated(attached)
                    com.example.realtime.VoiceRoomRealtimeManager.broadcastRoomGroupUpdate(
                        roomId = activeRoomId,
                        groupId = attached.groupId,
                        groupName = attached.groupName,
                        description = attached.description,
                        avatarUrl = attached.avatarUrl,
                        inviteCode = attached.inviteCode,
                        memberCount = attached.memberCount,
                        approveNewMembers = attached.approveNewMembers,
                        whoCanAddMembers = attached.whoCanAddMembers,
                        holderUserId = attached.holderUserId,
                        holderName = attached.holderName,
                        action = "attached"
                    )
                }
            }
        )
    }

    activeOpenedGroup?.let { groupToOpen ->
        Box(modifier = Modifier.fillMaxSize()) {
            GroupFlowContainer(
                initialGroup = groupToOpen,
                onCloseGroup = onCloseOpenedGroup
            )
        }
    }
}

