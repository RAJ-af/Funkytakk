package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.NotificationsManager
import com.example.SupabaseNotification
import com.example.ui.screens.chat.GroupInviteSheet
import com.example.ui.screens.chat.GroupJoinRequestsSheet
import com.example.ui.components.*
import com.example.ui.theme.GoldAccent
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    onBack: () -> Unit,
    onOpenSupportChat: (reportId: String?) -> Unit
) {
    val context = LocalContext.current
    val notificationsState by NotificationsManager.notifications.collectAsState()
    val unreadCountState by NotificationsManager.unreadCount.collectAsState()
    val isLoading by NotificationsManager.isLoading.collectAsState()

    var selectedFilter by remember { mutableStateOf("All") }
    var activeGroupInvite by remember { mutableStateOf<SupabaseNotification?>(null) }
    var activeJoinRequestNotif by remember { mutableStateOf<SupabaseNotification?>(null) }
    var openedMentionMoment by remember { mutableStateOf<Pair<com.example.MomentDto, String?>?>(null) }
    var inspectedMentionAuthor by remember { mutableStateOf<com.example.MomentAuthorDto?>(null) }
    var isOpeningMentionMoment by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try {
            NotificationsManager.init(context)
            NotificationsManager.fetchNotifications(context)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Throwable) {
        }
    }

    BackHandler {
        onBack()
    }

    var isUserAdmin by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            isUserAdmin = com.example.ModerationManager.checkIsAdmin(context)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Throwable) {
        }
    }

    val displayNotifications = remember(notificationsState, selectedFilter) {
        when (selectedFilter) {
            "Unread" -> notificationsState.filter { !it.is_read }
            "Mentions" -> notificationsState.filter { it.type?.lowercase() == "mention" }
            "Staff" -> notificationsState.filter { it.type?.lowercase() == "staff_report" }
            "Support" -> notificationsState.filter { it.type?.lowercase() in listOf("support", "support_message", "support_reply") }
            "System" -> notificationsState.filter { it.type?.lowercase() in listOf("system", "moderation", "warning") }
            else -> notificationsState
        }
    }

    val totalUnread = unreadCountState

    val funkyColors = com.example.ui.theme.LocalFunkyColors.current
    val isDark = funkyColors.isDark

    Scaffold(
        containerColor = funkyColors.bg,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Notifications",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                            color = funkyColors.ink
                        )
                        if (totalUnread > 0) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(funkyColors.mango)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "$totalUnread new",
                                    color = funkyColors.onMango,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("notifications_back_button")
                    ) {
                        SoftBackIcon(size = 20.dp, color = funkyColors.ink)
                    }
                },
                actions = {
                    if (totalUnread > 0) {
                        Surface(
                            onClick = { NotificationsManager.markAllAsRead(context) },
                            color = funkyColors.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, funkyColors.line),
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .testTag("notifications_mark_all_read_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SoftCheckIcon(size = 12.dp, color = funkyColors.ink)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Mark all read",
                                    color = funkyColors.ink,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = funkyColors.bg
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // System Push Notification Enable & Test Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(16.dp),
                color = if (isDark) funkyColors.ok.copy(alpha = 0.14f) else Color(0xFFF0FDF4),
                border = BorderStroke(1.dp, if (isDark) funkyColors.ok.copy(alpha = 0.35f) else Color(0xFFBBF7D0))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Soft3DBellNotificationIcon(modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "System Push Notifications",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFF6EE7B7) else Color(0xFF166534)
                            )
                            Text(
                                text = "Get notified even when app is closed",
                                fontSize = 11.sp,
                                color = if (isDark) funkyColors.mute else Color(0xFF15803D)
                            )
                        }
                    }
                    Button(
                        onClick = {
                            com.example.util.SystemNotificationHelper.triggerTestPushNotification(context)
                            android.widget.Toast.makeText(context, "Test push notification sent! Check top status bar.", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = funkyColors.ok,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(text = "Test Push", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Category Filter Bar
            val categories = remember(isUserAdmin) {
                if (isUserAdmin) {
                    listOf("All", "Unread", "Mentions", "Staff", "Support", "System")
                } else {
                    listOf("All", "Unread", "Mentions", "Support", "System")
                }
            }
            androidx.compose.foundation.lazy.LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories) { category ->
                    val isSelected = selectedFilter == category
                    Surface(
                        onClick = { selectedFilter = category },
                        color = if (isSelected) funkyColors.mango else funkyColors.surface,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, if (isSelected) funkyColors.mango else funkyColors.line)
                    ) {
                        Text(
                            text = category,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) funkyColors.onMango else funkyColors.mute,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                if (displayNotifications.isEmpty() && !isLoading) {
                    // Clean Empty State
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(if (isDark) funkyColors.mango.copy(alpha = 0.16f) else Color(0xFFFFFBEB))
                                .border(1.5.dp, if (isDark) funkyColors.mango.copy(alpha = 0.4f) else Color(0xFFFDE68A), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Soft3DBellNotificationIcon(modifier = Modifier.size(36.dp))
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = "All Caught Up!",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.ink
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "You don't have any notifications under '$selectedFilter'. System updates, room invites, and support replies will appear here.",
                            fontSize = 13.sp,
                            color = funkyColors.mute,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            lineHeight = 18.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(displayNotifications.distinctBy { it.id }, key = { it.id }) { item ->
                            NotificationItemCard(
                                notification = item,
                                onClick = {
                                    NotificationsManager.markAsRead(context, item.id)
                                    val notifType = item.type?.lowercase().orEmpty()
                                    when {
                                        notifType == "mention" && !item.moment_id.isNullOrBlank() -> {
                                            val targetMomentId = item.moment_id
                                            val targetCommentId = item.comment_id?.takeIf { it.isNotBlank() }
                                            coroutineScope.launch {
                                                isOpeningMentionMoment = true
                                                com.example.repository.MomentsRepository.getMoment(context, targetMomentId)
                                                    .onSuccess { moment ->
                                                        openedMentionMoment = moment to targetCommentId
                                                    }
                                                    .onFailure { err ->
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            err.message ?: "Could not open mentioned post",
                                                            android.widget.Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                isOpeningMentionMoment = false
                                            }
                                        }
                                        notifType == "staff_report" -> {
                                            com.example.ModerationManager.pendingReportIdToOpen = item.report_id
                                            com.example.ModerationManager.showModerationHubDialog = true
                                        }
                                        notifType == "group_join_request" && !item.group_id.isNullOrBlank() -> {
                                            activeJoinRequestNotif = item
                                        }
                                        notifType == "group_invite" || !item.group_id.isNullOrBlank() -> {
                                            activeGroupInvite = item
                                        }
                                        !item.report_id.isNullOrBlank() -> {
                                            onOpenSupportChat(item.report_id)
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                if ((isLoading && notificationsState.isEmpty()) || isOpeningMentionMoment) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = funkyColors.mango
                    )
                }
            }
        }

        // Group Invite Bottom Sheet
        val pendingInvitesList by com.example.repository.GroupChatRepository.pendingInvites.collectAsState()
        activeGroupInvite?.let { invite ->
            val resolvedGroupId = invite.group_id?.takeIf { it.isNotBlank() }
                ?: pendingInvitesList.firstOrNull { it.name.equals(invite.title?.replace("Invited to ", "", ignoreCase = true)?.trim(), ignoreCase = true) }?.id
                ?: pendingInvitesList.firstOrNull()?.id
                ?: ""
            val rawName = invite.title?.replace("Invited to ", "", ignoreCase = true)?.ifBlank { "FunkyTalk Group" } ?: "FunkyTalk Group"
            if (resolvedGroupId.isNotBlank()) {
                GroupInviteSheet(
                    groupId = resolvedGroupId,
                    groupName = rawName,
                    invitedBy = invite.message,
                    onDismiss = { activeGroupInvite = null },
                    onAccepted = {
                        activeGroupInvite = null
                        onBack()
                    }
                )
            } else {
                // If group_id is not directly known, sync user groups first to resolve
                LaunchedEffect(invite.id) {
                    com.example.repository.GroupChatRepository.syncUserGroups(context)
                }
            }
        }

        // Group Join Request Bottom Sheet (Admin approves / rejects)
        activeJoinRequestNotif?.let { reqNotif ->
            val targetGid = reqNotif.group_id.orEmpty()
            val groupTitle = reqNotif.title?.ifBlank { "Group" } ?: "Group"
            if (targetGid.isNotBlank()) {
                GroupJoinRequestsSheet(
                    groupId = targetGid,
                    groupName = groupTitle,
                    onDismiss = { activeJoinRequestNotif = null }
                )
            }
        }

        openedMentionMoment?.let { (moment, targetCommentId) ->
            MomentsV2FeedViewerDialog(
                moments = listOf(moment),
                initialMomentId = moment.id,
                initialCommentId = targetCommentId,
                onDismiss = { openedMentionMoment = null },
                onAuthorClick = { author ->
                    if (author.id.isNotBlank()) {
                        inspectedMentionAuthor = author
                    }
                }
            )
        }

        inspectedMentionAuthor?.let { author ->
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { inspectedMentionAuthor = null },
                properties = androidx.compose.ui.window.DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false
                )
            ) {
                BackHandler { inspectedMentionAuthor = null }
                UserProfileFeedScreen(
                    userId = author.id,
                    username = author.username.orEmpty(),
                    profileName = author.name ?: author.username.orEmpty(),
                    avatarUrl = author.avatar_url.orEmpty(),
                    onBack = { inspectedMentionAuthor = null },
                    onStartChat = { inspectedMentionAuthor = null }
                )
            }
        }
    }
}

@Composable
private fun NotificationItemCard(
    notification: SupabaseNotification,
    onClick: () -> Unit
) {
    val funkyColors = com.example.ui.theme.LocalFunkyColors.current
    val isDark = funkyColors.isDark
    val isUnread = !notification.is_read
    val relativeTime = NotificationsManager.formatRelativeTime(notification.created_at)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .testTag("notification_item_${notification.id}"),
        shape = RoundedCornerShape(18.dp),
        color = if (isUnread) funkyColors.surface else funkyColors.soft,
        border = BorderStroke(
            1.dp,
            if (isUnread) funkyColors.mango.copy(alpha = 0.55f) else funkyColors.line
        ),
        shadowElevation = if (isUnread && !isDark) 1.dp else 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Soft Category Icon Badge (No material icons)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        when (notification.type?.lowercase()) {
                            "mention" -> if (isDark) funkyColors.mango.copy(alpha = 0.22f) else Color(0xFFFFF7ED)
                            "staff_report" -> if (isDark) funkyColors.mango.copy(alpha = 0.18f) else Color(0xFFFEF3C7)
                            "support", "support_message", "support_reply" -> if (isDark) funkyColors.ok.copy(alpha = 0.18f) else Color(0xFFECFDF5)
                            "moderation", "warning", "suspend", "mute" -> if (isDark) funkyColors.danger.copy(alpha = 0.18f) else Color(0xFFFEF2F2)
                            "room", "room_invite", "group_invite", "group_join_request" -> if (isDark) Color(0xFF3B82F6).copy(alpha = 0.18f) else Color(0xFFEFF6FF)
                            else -> if (isDark) funkyColors.mango.copy(alpha = 0.16f) else Color(0xFFFFFBEB)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                when (notification.type?.lowercase()) {
                    "mention" -> Text(
                        text = "@",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = funkyColors.mango
                    )
                    "staff_report" -> SoftShieldIcon(size = 20.dp, color = funkyColors.mango)
                    "support", "support_message", "support_reply" -> SoftHeadsetIcon(size = 20.dp, color = funkyColors.ok)
                    "moderation", "warning", "suspend", "mute" -> SoftShieldIcon(size = 20.dp, color = funkyColors.danger)
                    "room", "room_invite", "group_invite", "group_join_request" -> SoftGroupIcon(size = 20.dp, color = Color(0xFF3B82F6))
                    else -> Soft3DBellNotificationIcon(modifier = Modifier.size(24.dp))
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Main Message Content
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = notification.title ?: "Notification",
                        fontSize = 14.5.sp,
                        fontWeight = if (isUnread) FontWeight.Bold else FontWeight.SemiBold,
                        color = funkyColors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = relativeTime,
                        fontSize = 11.sp,
                        color = funkyColors.mute,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = notification.message ?: "",
                    fontSize = 13.sp,
                    color = if (isUnread) funkyColors.ink.copy(alpha = 0.85f) else funkyColors.mute,
                    lineHeight = 18.sp
                )

                // Optional chip if linked to a report
                if (!notification.report_id.isNullOrBlank()) {
                    val isStaffReport = notification.type?.lowercase() == "staff_report"
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = if (isStaffReport) {
                            if (isDark) Color(0xFF3B82F6).copy(alpha = 0.18f) else Color(0xFFEFF6FF)
                        } else {
                            if (isDark) funkyColors.mango.copy(alpha = 0.18f) else Color(0xFFFEF3C7)
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            if (isStaffReport) {
                                SoftShieldIcon(size = 12.dp, color = if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Open Incident Report",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) Color(0xFF93C5FD) else Color(0xFF2563EB)
                                )
                            } else {
                                SoftChatBubbleIcon(size = 12.dp, color = if (isDark) funkyColors.mango else Color(0xFF92400E))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "View Support Thread",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) funkyColors.mango else Color(0xFF92400E)
                                )
                            }
                        }
                    }
                }
            }

            // Unread Dot Indicator
            if (isUnread) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(funkyColors.mango)
                )
            }
        }
    }
}
