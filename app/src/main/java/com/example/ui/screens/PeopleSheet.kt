package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

@Composable
fun PeopleBottomSheetContent(
    selectedThemeIndex: Int,
    hostSeat: ChillRoomSpeaker,
    speakerSeats: List<ChillRoomSpeaker>,
    listenerSeats: List<Triple<String, String, String>>,
    listenerUserIds: List<String> = emptyList(),
    isCurrentUserHost: Boolean = false,
    currentUserId: String = "",
    pendingSpeakerRequests: List<com.example.SpeakerRequestItem> = emptyList(),
    onRespondToSpeakerRequest: (requestId: String, accept: Boolean) -> Unit = { _, _ -> },
    onUserClick: (PrivateChatItem) -> Unit = {},
    onInviteClick: () -> Unit = {},
    onInviteToSpeakerSeat: (targetUserId: String) -> Unit = {},
    onDemoteSpeaker: (targetUserId: String) -> Unit = {},
    onModeratorAction: (targetUserId: String, targetUserName: String, actionType: String) -> Unit = { _, _, _ -> },
    blockedUserIds: Set<String> = emptySet(),
    onPersonClick: ((ModerationTargetUser) -> Unit)? = null,
    onBlockUser: (targetUserId: String, targetUserName: String) -> Unit = { _, _ -> },
    onDismiss: () -> Unit
) {
    val currentTheme = roomThemes[selectedThemeIndex]
    val isDark = currentTheme.isDark
    val visibleSpeakerSeats = remember(speakerSeats, blockedUserIds) {
        speakerSeats.filterNot { blockedUserIds.contains(it.userId) }
    }
    val visibleListeners = remember(listenerSeats, listenerUserIds, blockedUserIds) {
        listenerSeats.mapIndexedNotNull { idx, triple ->
            val uid = listenerUserIds.getOrNull(idx).orEmpty()
            if (uid.isNotBlank() && blockedUserIds.contains(uid)) null else (triple to uid)
        }
    }
    val totalCount = 1 + visibleSpeakerSeats.size + visibleListeners.size
    val speakingCount = 1 + visibleSpeakerSeats.size
    val listeningCount = visibleListeners.size
    val sheetContext = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(hostSeat.userId, visibleSpeakerSeats, visibleListeners) {
        val ids = buildList {
            if (hostSeat.userId.isNotBlank()) add(hostSeat.userId)
            visibleSpeakerSeats.forEach { if (it.userId.isNotBlank()) add(it.userId) }
            visibleListeners.forEach { if (it.second.isNotBlank()) add(it.second) }
        }
        if (ids.isNotEmpty()) {
            com.example.repository.LevelRepository.prefetchLevels(sheetContext, ids)
        }
    }

    var selectedUserForAction by remember {
        mutableStateOf<ModerationTargetUser?>(null)
    }

    val cardBg = if (isDark) Color(0xFF0F172A).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.88f)
    val cardBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.95f)
    val titleColor = if (isDark) Color.White else Color(0xFF0F172A)
    val mutedColor = if (isDark) Color.White.copy(alpha = 0.62f) else Color(0xFF64748B)
    val accentColor = if (isDark) currentTheme.themeColor else ChillGoldIcon

    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(currentTheme.startColor, currentTheme.endColor)
                    )
                )
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Frosted Glass Header Card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(6.dp, RoundedCornerShape(22.dp))
                    .clip(RoundedCornerShape(22.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = if (isDark) {
                                        listOf(currentTheme.themeColor, ChillPurpleAccent)
                                    } else {
                                        listOf(Color(0xFFFFD54F), ChillGoldIcon)
                                    }
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        CustomPeopleGroupIcon(
                            tint = if (isDark) Color.White else Color(0xFF1E1B18),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "$totalCount Online",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = titleColor
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(accentColor.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "$speakingCount Speaking",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF1F5F9)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "$listeningCount Listening",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = mutedColor
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFF1F5F9))
                        .border(1.dp, cardBorder, CircleShape)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    CustomCloseIcon(tint = titleColor, modifier = Modifier.size(15.dp))
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Speaker Requests (Host Only)
            if (isCurrentUserHost && pendingSpeakerRequests.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    CustomRaisedHandIcon(
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Speaker Requests (${pendingSpeakerRequests.size})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pendingSpeakerRequests.forEach { req ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .shadow(3.dp, RoundedCornerShape(18.dp))
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    if (isDark) Color(0xFF1E293B).copy(alpha = 0.88f) else Color(0xFFFFFBEB)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isDark) ChillGoldIcon.copy(alpha = 0.35f) else Color(0xFFFDE68A),
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                AsyncImage(
                                    model = req.requesterAvatar,
                                    contentDescription = req.requesterName,
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, ChillGoldIcon.copy(alpha = 0.6f), CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = req.requesterName,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = titleColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Wants to join mic",
                                        fontSize = 11.sp,
                                        color = mutedColor
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isDark) Color.White.copy(alpha = 0.1f) else Color(0xFFF1F5F9))
                                        .clickable { onRespondToSpeakerRequest(req.id, false) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Decline",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isDark) Color.White.copy(alpha = 0.85f) else Color(0xFF475569)
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            Brush.linearGradient(
                                                colors = if (isDark) {
                                                    listOf(currentTheme.themeColor, ChillPurpleAccent)
                                                } else {
                                                    listOf(Color(0xFFFFD54F), ChillGoldIcon)
                                                }
                                            )
                                        )
                                        .clickable { onRespondToSpeakerRequest(req.id, true) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Accept",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) Color.White else Color(0xFF1E1B18)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Speaking Now Section Title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                CustomMicIcon(tint = accentColor, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Speaking Now ($speakingCount)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = mutedColor
                )
            }

            // Host & Speakers Horizontal Frosted Stage Cards
            val allSpeakers = listOf(hostSeat) + visibleSpeakerSeats
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                allSpeakers.forEach { sp ->
                    PeopleSheetSpeakerItem(
                        name = sp.name,
                        imageUrl = sp.imageUrl,
                        badgeText = if (sp.isHost) "Host" else "Speaker",
                        badgeColor = if (sp.isHost) Color(0xFFFEF3C7) else Color(0xFFF3F4F6),
                        isHost = sp.isHost,
                        flagEmoji = mapCountryCodeToFlagEmoji(sp.flagCode),
                        isDarkMode = isDark,
                        userId = sp.userId,
                        onClick = {
                            if (sp.userId.isNotBlank() && sp.userId == currentUserId) return@PeopleSheetSpeakerItem
                            if (isCurrentUserHost && !sp.isHost) {
                                selectedUserForAction = ModerationTargetUser(
                                    userId = sp.userId,
                                    name = sp.name,
                                    imageUrl = sp.imageUrl,
                                    flagCode = sp.flagCode,
                                    role = "speaker"
                                )
                            } else if (onPersonClick != null && sp.userId.isNotBlank()) {
                                onPersonClick(
                                    ModerationTargetUser(
                                        userId = sp.userId,
                                        name = sp.name,
                                        imageUrl = sp.imageUrl,
                                        flagCode = sp.flagCode,
                                        role = if (sp.isHost) "host" else "speaker"
                                    )
                                )
                            } else {
                                onUserClick(
                                    PrivateChatItem(
                                        sp.userId.ifBlank { sp.name.hashCode().toString() },
                                        sp.name,
                                        sp.imageUrl,
                                        sp.flagCode,
                                        "",
                                        "Now",
                                        0,
                                        true,
                                        false
                                    )
                                )
                            }
                        }
                    )
                }
            }

            // Listening Section Title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 8.dp)
            ) {
                CustomHeadphoneIcon(tint = accentColor, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Listening ($listeningCount)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = mutedColor
                )
            }

            if (visibleListeners.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(cardBg)
                        .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                        .padding(vertical = 24.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No listeners in the room yet. Invite friends!",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = mutedColor
                    )
                }
            } else if (isCurrentUserHost) {
                val areSeatsFull = visibleSpeakerSeats.size >= 4
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    visibleListeners.forEach { (triple, targetUserId) ->
                        val (name, imageUrl, flagCode) = triple
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(cardBg)
                                .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                                .clickable {
                                    if (targetUserId.isNotBlank() && targetUserId != currentUserId) {
                                        selectedUserForAction = ModerationTargetUser(
                                            userId = targetUserId,
                                            name = name,
                                            imageUrl = imageUrl,
                                            flagCode = flagCode,
                                            role = "listener"
                                        )
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                com.example.ui.components.PresenceAvatar(
                                    avatarUrl = imageUrl,
                                    size = 44.dp,
                                    isOnline = true,
                                    userId = targetUserId,
                                    enableFrameAnimation = false,
                                    countryCode = mapFlagEmojiToCode(mapCountryCodeToFlagEmoji(flagCode))
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    com.example.store.DecoratedUserName(
                                        userId = targetUserId,
                                        name = name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        defaultColor = titleColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = "Listener",
                                        fontSize = 11.sp,
                                        color = mutedColor
                                    )
                                }
                            }

                            if (targetUserId.isNotBlank() && targetUserId != currentUserId) {
                                Button(
                                    onClick = { onInviteToSpeakerSeat(targetUserId) },
                                    enabled = !areSeatsFull,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (areSeatsFull) {
                                            if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE2E8F0)
                                        } else {
                                            accentColor
                                        },
                                        disabledContainerColor = if (isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFE2E8F0)
                                    ),
                                    shape = RoundedCornerShape(100.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = if (areSeatsFull) "Seats full" else "Invite to seat",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (areSeatsFull) Color.Gray else (if (isDark) Color.White else Color(0xFF1E1B18))
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val listenerRows = visibleListeners.chunked(4)
                listenerRows.forEach { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { (triple, targetUserId) ->
                            val (name, imageUrl, flagCode) = triple
                            PeopleSheetListenerItem(
                                name = name,
                                imageUrl = imageUrl,
                                modifier = Modifier.weight(1f),
                                flagEmoji = mapCountryCodeToFlagEmoji(flagCode),
                                isDarkMode = isDark,
                                userId = targetUserId,
                                onClick = {
                                    if (targetUserId.isNotBlank() && targetUserId == currentUserId) return@PeopleSheetListenerItem
                                    if (onPersonClick != null && targetUserId.isNotBlank()) {
                                        onPersonClick(
                                            ModerationTargetUser(
                                                userId = targetUserId,
                                                name = name,
                                                imageUrl = imageUrl,
                                                flagCode = flagCode,
                                                role = "listener"
                                            )
                                        )
                                    } else {
                                        onUserClick(
                                            PrivateChatItem(
                                                targetUserId.ifBlank { name.hashCode().toString() },
                                                name,
                                                imageUrl,
                                                flagCode,
                                                "",
                                                "Now",
                                                0,
                                                true,
                                                false
                                            )
                                        )
                                    }
                                }
                            )
                        }
                        if (rowItems.size < 4) {
                            repeat(4 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Prominent Glossy "Invite Friend" CTA Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .shadow(6.dp, RoundedCornerShape(27.dp))
                    .clip(RoundedCornerShape(27.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = if (isDark) {
                                listOf(currentTheme.themeColor, ChillPurpleAccent)
                            } else {
                                listOf(Color(0xFFFFD54F), ChillGoldIcon)
                            }
                        )
                    )
                    .clickable { onInviteClick() }
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CustomPersonAddIcon(
                            tint = if (isDark) Color.White else Color(0xFF1E1B18),
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Invite Friend",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color.White else Color(0xFF1E1B18)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .background(
                                if (isDark) Color.Black.copy(alpha = 0.24f) else Color.White,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isDark) Color.White else ChillGoldIcon,
                            modifier = Modifier.offset(y = (-1).dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }

        // Moderation Action Overlay Sheet
        selectedUserForAction?.let { target ->
            ModerationActionDialog(
                target = target,
                isDark = isDark,
                speakerSeatsCount = visibleSpeakerSeats.size,
                onDismiss = { selectedUserForAction = null },
                onMessage = {
                    val uid = target.userId.ifBlank { target.name.hashCode().toString() }
                    onUserClick(PrivateChatItem(uid, target.name, target.imageUrl, target.flagCode, "", "Now", 0, true, false))
                    selectedUserForAction = null
                },
                onInviteToSeat = {
                    onInviteToSpeakerSeat(target.userId)
                    selectedUserForAction = null
                },
                onMoveToListeners = {
                    onDemoteSpeaker(target.userId)
                    selectedUserForAction = null
                },
                onMute = {
                    onModeratorAction(target.userId, target.name, "mute_mic")
                    selectedUserForAction = null
                },
                onKick = {
                    onModeratorAction(target.userId, target.name, "kick_from_room")
                    selectedUserForAction = null
                },
                onBan = {
                    onModeratorAction(target.userId, target.name, "ban_user")
                    selectedUserForAction = null
                },
                onBlockUser = {
                    if (target.userId.isNotBlank()) {
                        onBlockUser(target.userId, target.name)
                    }
                    selectedUserForAction = null
                }
            )
        }
    }
}

data class ModerationTargetUser(
    val userId: String,
    val name: String,
    val imageUrl: String,
    val flagCode: String,
    val role: String
)

@Composable
fun ModerationActionDialog(
    target: ModerationTargetUser,
    isDark: Boolean,
    speakerSeatsCount: Int = 0,
    onDismiss: () -> Unit,
    onMessage: () -> Unit,
    onInviteToSeat: () -> Unit,
    onMoveToListeners: () -> Unit,
    onMute: () -> Unit,
    onKick: () -> Unit,
    onBan: () -> Unit,
    onBlockUser: () -> Unit = {}
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(16.dp, RoundedCornerShape(26.dp))
                .clip(RoundedCornerShape(26.dp))
                .background(if (isDark) Color(0xFF141824) else Color.White)
                .border(
                    1.dp,
                    if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE2E8F0),
                    RoundedCornerShape(26.dp)
                )
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .border(2.dp, ChillGoldIcon.copy(alpha = 0.7f), CircleShape)
                    .padding(3.dp),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = target.imageUrl,
                    contentDescription = target.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = target.name,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color.White else Color(0xFF0F172A)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF1F5F9))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = target.role.replaceFirstChar { it.uppercase() },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color.White.copy(alpha = 0.78f) else Color(0xFF475569)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            ModerationActionButton(
                label = "Send Message",
                iconText = "💬",
                containerColor = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC),
                textColor = if (isDark) Color.White else Color(0xFF0F172A),
                onClick = onMessage
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (target.role == "listener") {
                val areSeatsFull = speakerSeatsCount >= 4
                ModerationActionButton(
                    label = if (areSeatsFull) "All seats are full (4/4)" else "Invite to Speaker Seat",
                    iconText = "🎙️",
                    containerColor = if (areSeatsFull) {
                        if (isDark) Color.White.copy(alpha = 0.05f) else Color(0xFFE2E8F0)
                    } else {
                        if (isDark) Color(0xFF143326) else Color(0xFFD1FAE5)
                    },
                    textColor = if (areSeatsFull) Color.Gray else Color(0xFF10B981),
                    enabled = !areSeatsFull,
                    onClick = onInviteToSeat
                )
                Spacer(modifier = Modifier.height(8.dp))
            } else if (target.role == "speaker") {
                ModerationActionButton(
                    label = "Move to Listeners",
                    iconText = "🎧",
                    containerColor = if (isDark) Color(0xFF332614) else Color(0xFFFEF3C7),
                    textColor = Color(0xFFF59E0B),
                    onClick = onMoveToListeners
                )
                Spacer(modifier = Modifier.height(8.dp))
                ModerationActionButton(
                    label = "Mute Microphone",
                    iconText = "🔇",
                    containerColor = if (isDark) Color(0xFF332614) else Color(0xFFFEF3C7),
                    textColor = Color(0xFFF59E0B),
                    onClick = onMute
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            ModerationActionButton(
                label = "Kick from Room",
                iconText = "🚪",
                containerColor = if (isDark) Color(0xFF3A1D1D) else Color(0xFFFEE2E2),
                textColor = Color(0xFFEF4444),
                onClick = onKick
            )

            Spacer(modifier = Modifier.height(8.dp))

            ModerationActionButton(
                label = "Ban User",
                iconText = "🚫",
                containerColor = if (isDark) Color(0xFF451A1A) else Color(0xFFFFE4E6),
                textColor = Color(0xFFDC2626),
                onClick = onBan
            )

            if (target.userId.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                ModerationActionButton(
                    label = "Block User",
                    iconText = "⛔",
                    containerColor = if (isDark) Color(0xFF451A1A) else Color(0xFFFEE2E2),
                    textColor = Color(0xFFEF4444),
                    onClick = onBlockUser
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 88.dp, minHeight = 42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onDismiss() }
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Cancel",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDark) Color.White.copy(alpha = 0.72f) else Color(0xFF64748B)
                )
            }
        }
    }
}

@Composable
fun ModerationActionButton(
    label: String,
    iconText: String,
    containerColor: Color,
    textColor: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(containerColor)
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Text(text = iconText, fontSize = 18.sp)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}

@Composable
fun PeopleSheetSpeakerItem(
    name: String,
    imageUrl: String,
    badgeText: String,
    badgeColor: Color,
    isHost: Boolean,
    flagEmoji: String = "🇮🇳",
    isDarkMode: Boolean = false,
    userId: String? = null,
    onClick: () -> Unit = {}
) {
    val cardBg = if (isDarkMode) Color(0xFF0F172A).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.88f)
    val cardBorder = when {
        isHost -> ChillGoldIcon.copy(alpha = 0.5f)
        isDarkMode -> Color.White.copy(alpha = 0.14f)
        else -> Color.White.copy(alpha = 0.95f)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(104.dp)
            .shadow(4.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 12.dp)
    ) {
        com.example.ui.components.PresenceAvatar(
            avatarUrl = imageUrl,
            size = 64.dp,
            isSpeaking = false,
            isOnline = true,
            countryCode = mapFlagEmojiToCode(flagEmoji),
            userId = userId,
            enableFrameAnimation = true
        )

        Spacer(modifier = Modifier.height(8.dp))
        com.example.store.DecoratedUserName(
            userId = userId,
            name = name,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            defaultColor = if (isDarkMode) Color.White else Color(0xFF0F172A),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val speakerLevelInfo = com.example.ui.components.rememberUserLevelInfo(userId)
        if (speakerLevelInfo != null) {
            Text(
                text = speakerLevelInfo.title,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (isDarkMode) Color.White.copy(alpha = 0.62f) else Color(0xFF64748B),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .background(
                    if (isDarkMode) Color.White.copy(alpha = 0.12f) else badgeColor,
                    RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 9.dp, vertical = 2.dp)
        ) {
            Text(
                text = badgeText,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = if (isHost) {
                    if (isDarkMode) ChillGoldIcon else Color(0xFFC2410C)
                } else {
                    if (isDarkMode) Color.White.copy(alpha = 0.78f) else Color(0xFF475569)
                }
            )
        }
    }
}

@Composable
fun PeopleSheetListenerItem(
    name: String,
    imageUrl: String,
    modifier: Modifier = Modifier,
    flagEmoji: String = "🇮🇳",
    isDarkMode: Boolean = false,
    userId: String? = null,
    onClick: () -> Unit = {}
) {
    val tileBg = if (isDarkMode) Color(0xFF0F172A).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.72f)
    val tileBorder = if (isDarkMode) Color.White.copy(alpha = 0.1f) else Color.White.copy(alpha = 0.9f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(tileBg)
            .border(0.8.dp, tileBorder, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 4.dp, vertical = 10.dp)
    ) {
        com.example.ui.components.PresenceAvatar(
            avatarUrl = imageUrl,
            size = 54.dp,
            isSpeaking = false,
            isOnline = true,
            countryCode = mapFlagEmojiToCode(flagEmoji),
            userId = userId,
            enableFrameAnimation = false
        )
        Spacer(modifier = Modifier.height(6.dp))
        com.example.store.DecoratedUserName(
            userId = userId,
            name = name,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            defaultColor = if (isDarkMode) Color.White else Color(0xFF0F172A),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val listenerLevelInfo = com.example.ui.components.rememberUserLevelInfo(userId)
        if (listenerLevelInfo != null) {
            Text(
                text = listenerLevelInfo.title,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                color = if (isDarkMode) Color.White.copy(alpha = 0.60f) else Color(0xFF64748B),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CustomCloseIcon(tint: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawLine(color = tint, start = androidx.compose.ui.geometry.Offset(w * 0.25f, h * 0.25f), end = androidx.compose.ui.geometry.Offset(w * 0.75f, h * 0.75f), strokeWidth = w * 0.12f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(color = tint, start = androidx.compose.ui.geometry.Offset(w * 0.75f, h * 0.25f), end = androidx.compose.ui.geometry.Offset(w * 0.25f, h * 0.75f), strokeWidth = w * 0.12f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

@Composable
fun CustomHeadphoneIcon(tint: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.12f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.2f, h * 0.7f)
            quadraticTo(w * 0.2f, h * 0.2f, w * 0.5f, h * 0.2f)
            quadraticTo(w * 0.8f, h * 0.2f, w * 0.8f, h * 0.7f)
        }
        drawPath(path, color = tint, style = stroke)
        drawRoundRect(color = tint, topLeft = androidx.compose.ui.geometry.Offset(w * 0.1f, h * 0.6f), size = androidx.compose.ui.geometry.Size(w * 0.18f, h * 0.25f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.05f))
        drawRoundRect(color = tint, topLeft = androidx.compose.ui.geometry.Offset(w * 0.72f, h * 0.6f), size = androidx.compose.ui.geometry.Size(w * 0.18f, h * 0.25f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.05f))
    }
}

@Composable
fun CustomPersonAddIcon(tint: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawCircle(color = tint, radius = w * 0.2f, center = androidx.compose.ui.geometry.Offset(w * 0.4f, h * 0.35f))
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.1f, h * 0.85f)
            quadraticTo(w * 0.15f, h * 0.55f, w * 0.4f, h * 0.55f)
            quadraticTo(w * 0.65f, h * 0.55f, w * 0.7f, h * 0.85f)
        }
        drawPath(body, color = tint)
        drawLine(color = tint, start = androidx.compose.ui.geometry.Offset(w * 0.75f, h * 0.45f), end = androidx.compose.ui.geometry.Offset(w * 0.95f, h * 0.45f), strokeWidth = w * 0.08f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(color = tint, start = androidx.compose.ui.geometry.Offset(w * 0.85f, h * 0.35f), end = androidx.compose.ui.geometry.Offset(w * 0.85f, h * 0.55f), strokeWidth = w * 0.08f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
    }
}
