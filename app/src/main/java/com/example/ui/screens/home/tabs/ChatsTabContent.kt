package com.example.ui.screens.home.tabs

import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.minimalAmbientBackground
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.example.ui.components.PresenceAvatar
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.ChatPreferencesManager
import com.example.SupportChatManager
import com.example.crypto.VaultCooldownException
import com.example.crypto.VaultSecurityManager
import com.example.crypto.VaultStatus
import com.example.repository.EncryptedChatRepository
import com.example.ui.components.*
import com.example.ui.components.UserAvatarImage
import androidx.compose.material3.Icon
import com.example.ui.screens.chat.GroupChatScreen
import com.example.ui.screens.chat.GroupInviteSheet
import com.example.ui.screens.chat.RestoreChatBackupScreen
import com.example.ui.screens.chat.VaultForgotPasswordDialog
import com.example.ui.screens.chat.VaultManagementDialogs
import kotlinx.coroutines.delay
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.ui.screens.home.dialogs.ArchivedChatsBottomSheet
import com.example.ui.screens.home.dialogs.BlockedUsersBottomSheet
import com.example.ui.screens.home.dialogs.ChatLongPressBottomSheet
import com.example.ui.screens.home.dialogs.CreateGroupBottomSheet
import com.example.ui.screens.home.dialogs.PendingGroupInvitesBottomSheet
import com.example.ui.screens.home.models.DirectChat
import com.example.ui.theme.GoldAccent
import kotlinx.coroutines.launch

internal fun splitArchivedConversations(
    allConversations: List<DirectChat>,
    archivedChatIds: Set<String>
): Pair<List<DirectChat>, List<DirectChat>> {
    val archived = allConversations.filter { it.id in archivedChatIds }
    val active = allConversations.filterNot { it.id in archivedChatIds }
    return active to archived
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatsTabContent(
    conversationsList: List<DirectChat> = emptyList(),
    supabaseProfiles: List<com.example.UserProfile> = emptyList(),
    currentUserId: String = "",
    currentUserName: String = "",
    currentUserAvatarUrl: String = "",
    currentUserCountryCode: String = "",
    activeFriendsList: List<com.example.ui.screens.home.models.FollowedFriend> = emptyList(),
    storyAuthors: List<com.example.stories.StoryAuthor> = emptyList(),
    userNotes: List<com.example.stories.UserNote> = emptyList(),
    hubAvailability: com.example.hub.HubAvailability = com.example.hub.HubAvailability.Unavailable,
    onOpenStoryViewer: (String) -> Unit = {},
    onOpenCreateStory: () -> Unit = {},
    onOpenNoteEditor: () -> Unit = {},
    onFriendClick: (com.example.ui.screens.home.models.FollowedFriend) -> Unit = {},
    onSelectChat: (DirectChat) -> Unit,
    onOpenSupportChat: (reportId: String?) -> Unit = {},
    onNavigateToDiscover: () -> Unit = {},
    onOpenGroupChat: (com.example.db.LocalGroupConversation) -> Unit = {},
    onOverlayVisibilityChange: (Boolean) -> Unit = {}
) {
    SecureWindow(enabled = true)
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val isDark = funkyColors.isDark
    val isModernChats = com.example.ui.theme.LocalUiExperiments.current.useModernDiscoverAndChats
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") } // "All", "Unread", "Language", "Groups"
    var showOptionsMenu by remember { mutableStateOf(false) }
    var showCreateGroupSheet by remember { mutableStateOf(false) }
    var showPendingInvitesSheet by remember { mutableStateOf(false) }
    var showBlockedUsersSheet by remember { mutableStateOf(false) }
    var showBlockedGroupsSheet by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    var selectedChatForMenu by remember { mutableStateOf<DirectChat?>(null) }
    var showClearAllConfirmDialog by remember { mutableStateOf(false) }
    var showArchivedChatsSheet by remember { mutableStateOf(false) }
    var recentlyArchivedChat by remember { mutableStateOf<DirectChat?>(null) }

    val isMinimalistMode by ChatPreferencesManager.isMinimalistMode.collectAsState()
    val failureStats by com.example.repository.InboxDrainTracker.stats.collectAsState()
    var dismissedUnreadableBanner by remember(failureStats.failedCount) { mutableStateOf(false) }

    val supportPreview by SupportChatManager.latestMessagePreview.collectAsState()
    val supportTime by SupportChatManager.latestMessageTime.collectAsState()
    val supportUnreadCount by SupportChatManager.unreadCount.collectAsState()
    val supportSession by SupportChatManager.session.collectAsState()

    val vaultStatus by VaultSecurityManager.vaultStatus.collectAsState()
    val dbConversations by EncryptedChatRepository.conversations.collectAsState()
    val customGroups by ChatPreferencesManager.groups.collectAsState()
    val joinedGroups by com.example.repository.GroupChatRepository.joinedGroups.collectAsState()
    val pendingInvites by com.example.repository.GroupChatRepository.pendingInvites.collectAsState()
    val allMyGroups by com.example.repository.GroupChatRepository.allMyGroups.collectAsState()
    var selectedPendingInvite by remember { mutableStateOf<com.example.db.LocalGroupConversation?>(null) }
    val mutedChats by ChatPreferencesManager.mutedChats.collectAsState()
    val pinnedChats by ChatPreferencesManager.pinnedChats.collectAsState()
    val blockedUsers by ChatPreferencesManager.blockedUsers.collectAsState()
    val repoBlockedUsers by com.example.repository.BlockRepository.blockedUserIds.collectAsState()
    val deletedChats by ChatPreferencesManager.deletedChats.collectAsState()
    val archivedChats by ChatPreferencesManager.archivedChats.collectAsState()
    val unreadOverrides by ChatPreferencesManager.unreadOverrideChats.collectAsState()

    LaunchedEffect(Unit) {
        try {
            SupportChatManager.init(context)
            EncryptedChatRepository.init(context)
            ChatPreferencesManager.init(context)
            com.example.repository.GroupChatRepository.init(context)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            android.util.Log.w("ChatsTabContent", "Init failed: ${t.javaClass.simpleName}")
        }
    }

    LaunchedEffect(dbConversations, conversationsList) {
        val peerIds = buildList {
            dbConversations.forEach { if (it.otherUserId.isNotBlank()) add(it.otherUserId) }
            conversationsList.forEach { if (it.id.isNotBlank()) add(it.id) }
        }
        if (peerIds.isNotEmpty()) {
            com.example.repository.LevelRepository.prefetchLevels(context, peerIds)
        }
    }

    // Merge real encrypted conversations from Room DB, all groups (joined/invited/requested), and active partner chats
    val mergedConversations = remember(conversationsList, dbConversations, joinedGroups, allMyGroups, customGroups, pinnedChats, mutedChats, blockedUsers, repoBlockedUsers, deletedChats, unreadOverrides, supabaseProfiles) {
        val dbMapped = dbConversations.map { conv ->
            val isUnreadOverridden = unreadOverrides.contains(conv.otherUserId)
            val supaProfile = supabaseProfiles.find { it.uid == conv.otherUserId }
            val resolvedName = supaProfile?.displayName?.takeIf { it.isNotBlank() }
                ?: supaProfile?.username?.takeIf { it.isNotBlank() }
                ?: conv.otherUserName.ifBlank { "FunkyTalk User" }
            val resolvedAvatar = conv.otherUserAvatar?.takeIf { it.isNotBlank() }
                ?: supaProfile?.avatar?.takeIf { it.isNotBlank() }
                ?: ""
            val resolvedLangOrCountry = supaProfile?.nativeLanguage?.takeIf { it.isNotBlank() }
                ?: supaProfile?.country?.takeIf { it.isNotBlank() }
                ?: conv.otherUserFlag?.takeIf { it.isNotBlank() && it.length > 2 }
                ?: "Encrypted Chat"
            DirectChat(
                id = conv.otherUserId,
                name = resolvedName,
                avatar = resolvedAvatar,
                lastMsg = conv.lastMessageText.ifBlank { "🔒 Encrypted conversation" },
                time = formatTimeAgo(conv.lastMessageTime),
                unreadCount = if (isUnreadOverridden) 1 else conv.unreadCount,
                onlineStatus = "online",
                isNativeLanguage = resolvedLangOrCountry
            )
        }

        val groupsSource = if (allMyGroups.isNotEmpty()) allMyGroups else joinedGroups
        val groupsMapped = groupsSource.map { grp ->
            val isUnreadOverridden = unreadOverrides.contains(grp.id)
            val statusLower = grp.myStatus.lowercase()
            val statusPreview = when (statusLower) {
                "invited" -> "Invited to join · Tap to Accept or Decline"
                "requested" -> "Waiting for admin approval"
                else -> grp.lastMessageText.ifBlank { "End-to-end encrypted group" }
            }
            val memberTag = when (statusLower) {
                "invited" -> "Group · Invited (${grp.memberCount} members)"
                "requested" -> "Group · Waiting for admin approval"
                else -> "Group (${grp.memberCount} members)"
            }
            DirectChat(
                id = grp.id,
                name = grp.name,
                avatar = grp.avatarUrl,
                lastMsg = statusPreview,
                time = formatTimeAgo(grp.lastMessageTime),
                unreadCount = if (statusLower == "invited") 1 else if (isUnreadOverridden) 1 else grp.unreadCount,
                onlineStatus = "online",
                isNativeLanguage = memberTag
            )
        }

        val existingIds = (dbMapped.map { it.id } + groupsMapped.map { it.id }).toSet()
        val rest = conversationsList.filterNot { it.id in existingIds }.distinctBy { it.id }.map { c ->
            val supaProfile = supabaseProfiles.find { it.uid == c.id }
            if (supaProfile != null) {
                c.copy(
                    avatar = c.avatar.ifBlank { supaProfile.avatar.orEmpty() },
                    name = c.name.ifBlank { supaProfile.displayName ?: supaProfile.username ?: "Chat" }
                )
            } else c
        }
        val combined = (groupsMapped + dbMapped + rest)
            .filterNot { it.id in deletedChats || it.id in blockedUsers || it.id in repoBlockedUsers }
            .distinctBy { it.id }

        // Sort: Pinned chats first, then recent
        combined.sortedWith(compareByDescending<DirectChat> { it.id in pinnedChats })
    }

    val (activeConversations, archivedConversations) = remember(mergedConversations, archivedChats) {
        splitArchivedConversations(mergedConversations, archivedChats)
    }

    val filteredList = remember(activeConversations, searchQuery, selectedFilter) {
        activeConversations
            .filter { chat ->
                val isGroup = chat.isNativeLanguage.startsWith("Group")
                val matchesSearch = searchQuery.isBlank() ||
                        chat.name.contains(searchQuery, ignoreCase = true) ||
                        chat.lastMsg.contains(searchQuery, ignoreCase = true) ||
                        chat.isNativeLanguage.contains(searchQuery, ignoreCase = true)

                val matchesFilter = when (selectedFilter) {
                    "Unread" -> chat.unreadCount > 0
                    "Language" -> !isGroup
                    "Groups" -> isGroup
                    else -> true
                }
                matchesSearch && matchesFilter
            }
            .distinctBy { it.id }
    }

    LaunchedEffect(recentlyArchivedChat) {
        if (recentlyArchivedChat != null) {
            delay(4_000L)
            recentlyArchivedChat = null
        }
    }

    LaunchedEffect(mergedConversations) {
        val partnerUids = mergedConversations.filter { !it.isNativeLanguage.startsWith("Group") }.map { it.id }.filter { it.isNotBlank() }
        if (partnerUids.isNotEmpty()) {
            try {
                com.example.store.CosmeticsManager.batchFetchUserCosmetics(context, partnerUids)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
        }
    }

    val showSupportInSearch = remember(searchQuery, selectedFilter, supportUnreadCount) {
        val matchesSearch = searchQuery.isBlank() ||
                "FunkyTalk".contains(searchQuery, ignoreCase = true) ||
                "Support".contains(searchQuery, ignoreCase = true) ||
                (supportPreview ?: "").contains(searchQuery, ignoreCase = true)
        val matchesFilter = when (selectedFilter) {
            "Unread" -> supportUnreadCount > 0
            "Groups" -> false
            else -> true
        }
        matchesSearch && matchesFilter
    }

    val isVaultUnlocked = vaultStatus == VaultStatus.UNLOCKED

    LaunchedEffect(
        showCreateGroupSheet,
        showPendingInvitesSheet,
        showBlockedUsersSheet,
        showBlockedGroupsSheet,
        showArchivedChatsSheet,
        selectedPendingInvite
    ) {
        onOverlayVisibilityChange(
            showCreateGroupSheet ||
                showPendingInvitesSheet ||
                showBlockedUsersSheet ||
                showBlockedGroupsSheet ||
                showArchivedChatsSheet ||
                selectedPendingInvite != null
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (funkyColors.isMinimalGradient) Modifier.minimalAmbientBackground(funkyColors)
                else Modifier.background(funkyColors.bg)
            )
    ) {
        // --- 1. Main Chat Content (BLURRED when password has not been entered) ---
        val chatListState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyColumn(
            state = chatListState,
            modifier = Modifier
                .fillMaxSize()
                .blur(if (isVaultUnlocked) 0.dp else 22.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp)
        ) {
            // Top App Header with Brand/Minimal Title and Options Menu Button
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = if (isModernChats) 10.dp else 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isModernChats) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Messages",
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = funkyColors.ink,
                                    letterSpacing = (-0.4).sp
                                )
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(funkyColors.secondaryAccent)
                                )
                            }
                            Text(
                                text = "Encrypted · Direct & Groups",
                                fontSize = 11.5.sp,
                                color = funkyColors.mute,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    } else {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(
                                    style = SpanStyle(
                                        color = funkyColors.ink,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 25.sp
                                    )
                                ) {
                                    append("Funky")
                                }
                                withStyle(
                                    style = SpanStyle(
                                        color = funkyColors.mango,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 25.sp
                                    )
                                ) {
                                    append("Talk.")
                                }
                            }
                        )
                    }

                    val menuShape = if (isModernChats) RoundedCornerShape(12.dp) else CircleShape
                    Box {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(menuShape)
                                .clickable { showOptionsMenu = true }
                                .testTag("chats_options_menu_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (isModernChats) 38.dp else 46.dp)
                                    .clip(menuShape)
                                    .background(if (isModernChats) funkyColors.soft.copy(alpha = 0.72f) else funkyColors.surface)
                                    .then(
                                        if (isModernChats) Modifier
                                        else Modifier.border(1.dp, funkyColors.line, menuShape)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                FunkyMoreIcon(color = funkyColors.ink, modifier = Modifier.size(18.dp))
                            }
                        }

                        // Redesigned modern 3-dots menu with Soft Custom Icons
                        DropdownMenu(
                            expanded = showOptionsMenu,
                            onDismissRequest = { showOptionsMenu = false },
                            shape = RoundedCornerShape(20.dp),
                            containerColor = funkyColors.surface,
                            border = BorderStroke(1.dp, funkyColors.line),
                            modifier = Modifier.width(254.dp)
                        ) {
                            // 1. Create Group Option
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(funkyColors.soft),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            GroupUsersIcon(size = 16.dp, color = funkyColors.inkAccent)
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Create Group Chat",
                                            color = funkyColors.ink,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                },
                                onClick = {
                                    showOptionsMenu = false
                                    showCreateGroupSheet = true
                                }
                            )

                            // 2. Review Group Invites & Requests
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(funkyColors.soft)
                                                .border(1.dp, funkyColors.line, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            GroupRequestReviewIcon(size = 15.dp, color = funkyColors.inkAccent)
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Review Requests",
                                            color = funkyColors.ink,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (pendingInvites.isNotEmpty()) {
                                            Surface(
                                                color = funkyColors.mango,
                                                shape = CircleShape
                                            ) {
                                                Text(
                                                    text = "${pendingInvites.size}",
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Black,
                                                    color = funkyColors.onMango
                                                )
                                            }
                                        }
                                    }
                                },
                                onClick = {
                                    showOptionsMenu = false
                                    showPendingInvitesSheet = true
                                }
                            )

                            // 3. Minimalist Mode Toggle
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(funkyColors.soft),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            GroupMinimalistModeIcon(
                                                size = 16.dp,
                                                color = if (isMinimalistMode) funkyColors.inkAccent else funkyColors.mute
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Minimalist Mode",
                                            color = funkyColors.ink,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            color = if (isMinimalistMode) funkyColors.mango else funkyColors.soft,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = if (isMinimalistMode) "ON" else "OFF",
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Black,
                                                color = if (isMinimalistMode) funkyColors.onMango else funkyColors.mute
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    showOptionsMenu = false
                                    ChatPreferencesManager.toggleMinimalistMode(context)
                                }
                            )

                            HorizontalDivider(color = funkyColors.line, thickness = 1.dp)

                            // 4. Blocked Users Option
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(if (isDark) funkyColors.danger.copy(alpha = 0.18f) else Color(0xFFFEE2E2)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            SoftBlockIcon(size = 16.dp, color = funkyColors.danger)
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Blocked Users",
                                            color = funkyColors.ink,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        val totalBlockedCount = (blockedUsers + repoBlockedUsers).size
                                        if (totalBlockedCount > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(funkyColors.danger)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "$totalBlockedCount",
                                                    color = Color.White,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Black
                                                )
                                            }
                                        }
                                    }
                                },
                                onClick = {
                                    showOptionsMenu = false
                                    showBlockedUsersSheet = true
                                }
                            )

                            // 4b. Blocked Groups Option
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(if (isDark) funkyColors.danger.copy(alpha = 0.18f) else Color(0xFFFEE2E2)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            SoftBlockIcon(size = 16.dp, color = funkyColors.danger)
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Blocked Groups",
                                            color = funkyColors.ink,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                },
                                onClick = {
                                    showOptionsMenu = false
                                    showBlockedGroupsSheet = true
                                }
                            )

                            // 5. Mark all as read
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(if (isDark) Color(0xFF3B82F6).copy(alpha = 0.18f) else Color(0xFFDBEAFE)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            SoftMailIcon(size = 16.dp, color = if (isDark) Color(0xFF60A5FA) else Color(0xFF3B82F6))
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Mark all as read",
                                            color = funkyColors.ink,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                },
                                onClick = {
                                    showOptionsMenu = false
                                    SupportChatManager.markSupportConversationRead(context)
                                    scope.launch {
                                        try {
                                            dbConversations.forEach { conv ->
                                                EncryptedChatRepository.markConversationRead(conv.id)
                                            }
                                            (allMyGroups + joinedGroups)
                                                .distinctBy { it.id }
                                                .forEach { grp ->
                                                    com.example.repository.GroupChatRepository.markGroupRead(grp.id)
                                                }
                                            Toast.makeText(context, "All conversations marked as read", Toast.LENGTH_SHORT).show()
                                        } catch (ce: kotlinx.coroutines.CancellationException) {
                                            throw ce
                                        } catch (_: Throwable) {
                                        }
                                    }
                                }
                            )

                            // 6. Contact Support
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(if (isDark) funkyColors.ok.copy(alpha = 0.18f) else Color(0xFFD1FAE5)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            SoftHeadsetIcon(size = 16.dp, color = funkyColors.ok)
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Contact Support",
                                            color = funkyColors.ink,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                },
                                onClick = {
                                    showOptionsMenu = false
                                    SupportChatManager.markSupportConversationRead(context)
                                    onOpenSupportChat(null)
                                }
                            )

                            // 7. Vault Lock option
                            if (isVaultUnlocked) {
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isDark) funkyColors.danger.copy(alpha = 0.18f) else Color(0xFFFEE2E2)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                SoftLockIcon(size = 16.dp, isUnlocked = false)
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "Lock chats vault",
                                                color = funkyColors.danger,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    },
                                    onClick = {
                                        showOptionsMenu = false
                                        VaultSecurityManager.lock()
                                        Toast.makeText(context, "Chats locked.", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }

                            HorizontalDivider(color = funkyColors.line, thickness = 1.dp)

                            // 8. Clear All Chats
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(funkyColors.soft),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            SoftTrashIcon(size = 16.dp, color = funkyColors.mute)
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Clear all chats",
                                            color = funkyColors.mute,
                                            fontSize = 13.sp
                                        )
                                    }
                                },
                                onClick = {
                                    showOptionsMenu = false
                                    showClearAllConfirmDialog = true
                                }
                            )
                        }
                    }
                }
            }

            // Headline: Conversations & Subtitle (Classic mode only; Modern mode has clean compact header above)
            if (!isModernChats || (failureStats.failedCount > 0 && !dismissedUnreadableBanner)) {
            item {
                if (!isModernChats) {
                Spacer(modifier = Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Text(
                        text = "Conversations",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        letterSpacing = (-0.5).sp
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Keep the conversations going ",
                            fontSize = 15.sp,
                            color = funkyColors.mute,
                            fontWeight = FontWeight.Normal
                        )
                        FunkyHeartIcon(
                            color = funkyColors.mango,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {

                    if (failureStats.failedCount > 0 && !dismissedUnreadableBanner) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isDark) funkyColors.danger.copy(alpha = 0.14f) else Color(0xFFFEF2F2),
                            border = BorderStroke(1.dp, if (isDark) funkyColors.danger.copy(alpha = 0.45f) else Color(0xFFFCA5A5)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SoftWarningIcon(size = 16.dp, color = funkyColors.danger)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${failureStats.failedCount} ${if (failureStats.failedCount == 1) "message" else "messages"} could not be opened",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B),
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { dismissedUnreadableBanner = true },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier
                                            .heightIn(min = 32.dp)
                                            .testTag("chats_unreadable_dismiss_button")
                                    ) {
                                        Text(
                                            text = "Dismiss",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B)
                                        )
                                    }
                                }
                                Text(
                                    text = "Encrypted with a key from a previous install or before a Vault password reset, so this device cannot decrypt them.",
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    color = if (isDark) Color(0xFFFCA5A5).copy(alpha = 0.85f) else Color(0xFF991B1B).copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }
            }
            }

            // Search Bar
            item {
                Spacer(modifier = Modifier.height(if (isModernChats) 6.dp else 18.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .height(if (isModernChats) 44.dp else 50.dp)
                        .clip(RoundedCornerShape(if (isModernChats) 16.dp else 50.dp))
                        .background(if (isModernChats) funkyColors.glassSurfaceColor() else funkyColors.surface)
                        .border(
                            BorderStroke(if (isModernChats) 0.8.dp else 1.dp, funkyColors.line),
                            RoundedCornerShape(if (isModernChats) 16.dp else 50.dp)
                        )
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FunkySearchIcon(
                            color = funkyColors.mute,
                            modifier = Modifier.size(if (isModernChats) 16.dp else 20.dp)
                        )

                        Spacer(modifier = Modifier.width(10.dp))

                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search conversations...",
                                    color = funkyColors.mute,
                                    fontSize = if (isModernChats) 13.5.sp else 15.sp
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = funkyColors.ink,
                                    fontSize = if (isModernChats) 13.5.sp else 15.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                cursorBrush = SolidColor(funkyColors.inkAccent),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Unified "Friends you follow" + Stories Strip
            item {
                Spacer(modifier = Modifier.height(if (isModernChats) 6.dp else 10.dp))
                com.example.ui.screens.home.components.MessagesNotesStoriesStrip(
                    currentUserId = currentUserId,
                    currentUserAvatarUrl = currentUserAvatarUrl,
                    activeFriendsList = activeFriendsList,
                    authors = storyAuthors,
                    notes = userNotes,
                    hubAvailability = hubAvailability,
                    onOpenStoryViewer = onOpenStoryViewer,
                    onOpenCreateStory = onOpenCreateStory,
                    onOpenNoteEditor = onOpenNoteEditor,
                    onFriendClick = onFriendClick
                )
            }

            // Filter Chips Row ("All", "Unread", "Language", "Groups")
            item {
                Spacer(modifier = Modifier.height(if (isModernChats) 10.dp else 18.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("All", "Unread", "Language", "Groups").forEach { chipText ->
                        val isSelected = selectedFilter == chipText
                        val chipBgMod = when {
                            isSelected && (isModernChats || funkyColors.isMinimalGradient) ->
                                Modifier.background(funkyColors.accentBrush())
                            isSelected -> Modifier.background(funkyColors.mango)
                            isModernChats -> Modifier.background(funkyColors.glassSurfaceColor())
                            else -> Modifier.background(funkyColors.surface)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(100.dp))
                                .then(chipBgMod)
                                .then(
                                    if (isModernChats && isSelected) Modifier
                                    else Modifier.border(
                                        1.dp,
                                        if (isSelected) funkyColors.mango else funkyColors.line,
                                        RoundedCornerShape(100.dp)
                                    )
                                )
                                .clickable { selectedFilter = chipText }
                                .padding(
                                    horizontal = if (isModernChats) 13.dp else 20.dp,
                                    vertical = if (isModernChats) 6.5.dp else 9.dp
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = chipText,
                                fontSize = if (isModernChats) 12.5.sp else 14.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) funkyColors.onMango else funkyColors.ink
                            )
                        }
                    }
                }
            }

            // PINNED OFFICIAL FUNKYTALK SUPPORT ENTRY (ALWAYS AT TOP)
            if (showSupportInSearch) {
                item {
                    val compactChatRow = isMinimalistMode || isModernChats
                    Spacer(modifier = Modifier.height(if (compactChatRow) 10.dp else 16.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = if (compactChatRow) 16.dp else 20.dp)
                            .clip(RoundedCornerShape(if (compactChatRow) 16.dp else 22.dp))
                            .clickable {
                                SupportChatManager.markSupportConversationRead(context)
                                onOpenSupportChat(null)
                            }
                            .testTag("pinned_support_chat_item"),
                        shape = RoundedCornerShape(if (compactChatRow) 16.dp else 22.dp),
                        color = if (isModernChats) funkyColors.glassSurfaceColor() else funkyColors.surface,
                        border = BorderStroke(
                            if (isModernChats) 0.8.dp else 1.2.dp,
                            if (isModernChats) funkyColors.line else if (isDark) funkyColors.mango.copy(alpha = 0.5f) else Color(0xFFFDE68A)
                        ),
                        shadowElevation = if (compactChatRow || isDark) 0.dp else 1.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(if (compactChatRow) PaddingValues(horizontal = 12.dp, vertical = 10.dp) else PaddingValues(16.dp)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Left Avatar: FunkyTalk Official Avatar
                            Box(
                                modifier = Modifier.size(if (isMinimalistMode) 40.dp else if (isModernChats) 44.dp else 56.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(funkyColors.mango),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "FT",
                                        fontWeight = FontWeight.Black,
                                        fontSize = if (compactChatRow) 15.sp else 20.sp,
                                        color = funkyColors.onMango
                                    )
                                }

                                SoftCheckBadge(
                                    modifier = Modifier
                                        .size(if (compactChatRow) 14.dp else 18.dp)
                                        .align(Alignment.BottomEnd)
                                        .clip(CircleShape)
                                        .border(1.5.dp, funkyColors.surface, CircleShape),
                                    badgeColor = Color(0xFF3B82F6),
                                    checkColor = Color.White
                                )
                            }

                            Spacer(modifier = Modifier.width(if (compactChatRow) 10.dp else 14.dp))

                            // Center Details
                            Column(
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "FunkyTalk",
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = if (compactChatRow) 14.5.sp else 16.sp,
                                            color = funkyColors.ink
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (isModernChats) funkyColors.soft else if (isDark) funkyColors.mango.copy(alpha = 0.16f) else Color(0xFFFFFBEB))
                                                .border(
                                                    0.8.dp,
                                                    if (isModernChats) funkyColors.line else if (isDark) funkyColors.mango.copy(alpha = 0.45f) else Color(0xFFFDE68A),
                                                    RoundedCornerShape(6.dp)
                                                )
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = "SUPPORT",
                                                color = funkyColors.inkAccent,
                                                fontSize = 8.5.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        }
                                    }

                                    Text(
                                        text = supportTime ?: "",
                                        fontSize = 11.5.sp,
                                        color = funkyColors.mute,
                                        fontWeight = FontWeight.Normal
                                    )
                                }

                                if (!compactChatRow) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        SoftHeadsetIcon(
                                            size = 14.dp,
                                            color = funkyColors.ok
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Official Support Channel",
                                            color = funkyColors.ok,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                } else {
                                    Spacer(modifier = Modifier.height(2.dp))
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = supportPreview ?: "How can we help you today? Tap to chat.",
                                        color = if (supportUnreadCount > 0) funkyColors.ink else funkyColors.mute,
                                        fontWeight = if (supportUnreadCount > 0) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = if (compactChatRow) 12.sp else 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )

                                    if (supportUnreadCount > 0) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .size(if (compactChatRow) 18.dp else 20.dp)
                                                .clip(CircleShape)
                                                .background(funkyColors.mango),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "$supportUnreadCount",
                                                color = funkyColors.onMango,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(if (isMinimalistMode) 4.dp else 8.dp))
            }

            // Archived Chats Banner Row (visible whenever at least 1 chat is archived)
            val archivedUnreadCount = archivedConversations.sumOf { it.unreadCount }
            val showArchivedRow = archivedConversations.isNotEmpty() &&
                searchQuery.isBlank() &&
                (selectedFilter == "All" || (selectedFilter == "Unread" && archivedUnreadCount > 0))
            if (showArchivedRow) {
                item(key = "archived_banner_row") {
                    val compactChatRow = isMinimalistMode || isModernChats
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (compactChatRow) 12.dp else 20.dp,
                                vertical = if (compactChatRow) 2.dp else 4.dp
                            )
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(if (compactChatRow) 16.dp else 18.dp))
                            .clickable(enabled = isVaultUnlocked) {
                                showArchivedChatsSheet = true
                            }
                            .testTag("chats_archived_row"),
                        shape = RoundedCornerShape(if (compactChatRow) 16.dp else 18.dp),
                        color = if (isModernChats) funkyColors.glassSurfaceColor(0.55f) else funkyColors.surface,
                        border = if (isModernChats) null else BorderStroke(1.dp, funkyColors.line)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(funkyColors.soft),
                                contentAlignment = Alignment.Center
                            ) {
                                SoftArchiveIcon(
                                    size = 18.dp,
                                    color = funkyColors.inkAccent
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.chats_archived_title),
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.ink,
                                modifier = Modifier.weight(1f)
                            )
                            if (archivedUnreadCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(funkyColors.mango)
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$archivedUnreadCount",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        color = funkyColors.onMango
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = "${archivedConversations.size}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = funkyColors.mute
                            )
                        }
                    }
                }
            }

            // Real Conversations List or Beautiful Clean Empty State (NO MOCK CHATS)
            if (filteredList.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp, horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        SoftEmptyChatIllustration()

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = if (searchQuery.isNotBlank()) "No conversations found" else "No conversations yet",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.ink,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = if (searchQuery.isNotBlank()) {
                                "No conversation matches '$searchQuery'"
                            } else {
                                "All 1:1 messages are end-to-end encrypted.\nFind partners in Discover or create a group to start chatting."
                            },
                            fontSize = 13.sp,
                            color = funkyColors.mute,
                            textAlign = TextAlign.Center,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )

                        if (searchQuery.isBlank()) {
                            Spacer(modifier = Modifier.height(20.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onNavigateToDiscover,
                                    colors = ButtonDefaults.buttonColors(containerColor = funkyColors.mango),
                                    shape = RoundedCornerShape(50.dp),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = "Discover People",
                                        color = funkyColors.onMango,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 14.sp
                                    )
                                }

                                OutlinedButton(
                                    onClick = { showCreateGroupSheet = true },
                                    shape = RoundedCornerShape(50.dp),
                                    border = BorderStroke(1.2.dp, funkyColors.line),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                                ) {
                                    GroupUsersIcon(
                                        color = funkyColors.inkAccent,
                                        size = 16.dp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "New Group",
                                        color = funkyColors.inkAccent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                items(filteredList.distinctBy { it.id }, key = { it.id }) { chat ->
                    val isPinned = pinnedChats.contains(chat.id)
                    val isMuted = mutedChats.contains(chat.id)
                    val matchedGroupRow = allMyGroups.find { it.id == chat.id } ?: joinedGroups.find { it.id == chat.id }
                    val isGroup = chat.isNativeLanguage.startsWith("Group") || matchedGroupRow != null
                    val hasUnreadMention = matchedGroupRow?.hasUnreadMention == true

                    val matchedSupaProfile = supabaseProfiles.find { it.uid == chat.id }
                    val matchedDbConv = dbConversations.find { it.otherUserId == chat.id }
                    val rawLangOrCode = chat.isNativeLanguage.trim()
                    val flagCode = when {
                        !matchedSupaProfile?.countryCode.isNullOrBlank() -> resolveCountryCode(matchedSupaProfile?.country, matchedSupaProfile?.countryCode)
                        !matchedDbConv?.otherUserFlag.isNullOrBlank() -> {
                            val dbFlag = matchedDbConv!!.otherUserFlag!!.trim()
                            if (dbFlag.length == 2 && dbFlag.all { it.isLetter() }) dbFlag.lowercase()
                            else com.example.ui.screens.LanguageData.getFlagCodeForLanguage(dbFlag)
                        }
                        rawLangOrCode.length == 2 && rawLangOrCode.all { it.isLetter() } -> rawLangOrCode.lowercase()
                        else -> com.example.ui.screens.LanguageData.getFlagCodeForLanguage(rawLangOrCode)
                    }

                    val useCompactRow = isMinimalistMode || isModernChats
                    val rowShape = RoundedCornerShape(if (useCompactRow) 16.dp else 22.dp)
                    val density = LocalDensity.current
                    val swipeDismissState = remember(chat.id, chat.id in archivedChats, density) {
                        SwipeToDismissBoxState(
                            initialValue = SwipeToDismissBoxValue.Settled,
                            density = density,
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart && isVaultUnlocked) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    ChatPreferencesManager.archiveChat(context, chat.id)
                                    recentlyArchivedChat = chat
                                    true
                                } else {
                                    false
                                }
                            },
                            positionalThreshold = { totalDistance -> totalDistance * 0.35f }
                        )
                    }

                    SwipeToDismissBox(
                        state = swipeDismissState,
                        enableDismissFromStartToEnd = false,
                        enableDismissFromEndToStart = isVaultUnlocked,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(),
                        backgroundContent = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        horizontal = if (useCompactRow) 12.dp else 20.dp,
                                        vertical = if (useCompactRow) 2.dp else 5.dp
                                    )
                                    .clip(rowShape)
                                    .background(funkyColors.mango.copy(alpha = 0.20f))
                                    .padding(horizontal = 22.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SoftArchiveIcon(
                                        size = 20.dp,
                                        color = funkyColors.inkAccent
                                    )
                                    Text(
                                        text = stringResource(R.string.chats_archive_action),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = funkyColors.inkAccent
                                    )
                                }
                            }
                        }
                    ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (useCompactRow) 12.dp else 20.dp,
                                vertical = if (useCompactRow) 2.dp else 5.dp
                            )
                            .clip(rowShape)
                            .combinedClickable(
                                onClick = {
                                    if (isVaultUnlocked) {
                                        val matchedGroup = allMyGroups.find { it.id == chat.id } ?: joinedGroups.find { it.id == chat.id }
                                        val isGroupChat = chat.isNativeLanguage.startsWith("Group") || matchedGroup != null
                                        if (isGroupChat) {
                                            val grp = matchedGroup ?: com.example.db.LocalGroupConversation(
                                                id = chat.id,
                                                name = chat.name,
                                                avatarUrl = chat.avatar,
                                                myRole = "member",
                                                myStatus = "joined"
                                            )
                                            when (grp.myStatus.lowercase()) {
                                                "invited" -> selectedPendingInvite = grp
                                                "requested" -> Toast.makeText(context, "Waiting for admin approval", Toast.LENGTH_SHORT).show()
                                                else -> onOpenGroupChat(grp)
                                            }
                                        } else {
                                            onSelectChat(chat)
                                        }
                                    }
                                },
                                onLongClick = {
                                    if (isVaultUnlocked) {
                                        selectedChatForMenu = chat
                                    }
                                }
                            ),
                        shape = rowShape,
                        color = when {
                            isModernChats && isPinned -> funkyColors.glassSurfaceColor(0.65f)
                            isModernChats -> funkyColors.surface.copy(alpha = 0.92f)
                            isPinned -> if (isDark) funkyColors.soft else Color(0xFFFFFDF5)
                            else -> funkyColors.surface
                        },
                        border = if (isModernChats) null else BorderStroke(
                            1.dp,
                            if (isPinned) {
                                if (isDark) funkyColors.mango.copy(alpha = 0.45f) else Color(0xFFFDE68A)
                            } else {
                                funkyColors.line
                            }
                        ),
                        shadowElevation = 0.dp
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        if (useCompactRow) PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                                        else PaddingValues(16.dp)
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    val chatAvatarSize = when {
                                        isMinimalistMode -> 40.dp
                                        isModernChats -> 46.dp
                                        else -> 56.dp
                                    }
                                    PresenceAvatar(
                                        avatarUrl = chat.avatar,
                                        size = chatAvatarSize,
                                        countryCode = if (isGroup) null else flagCode,
                                        showFlagBadge = !isGroup,
                                        userId = if (!isGroup) chat.id else null,
                                        enableFrameAnimation = false
                                    )

                                    if (isGroup) {
                                        Box(
                                            modifier = Modifier
                                                .size(if (useCompactRow) 15.dp else 20.dp)
                                                .align(Alignment.BottomEnd)
                                                .clip(CircleShape)
                                                .background(funkyColors.mango)
                                                .border(1.2.dp, funkyColors.surface, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            GroupUsersIcon(
                                                size = if (useCompactRow) 9.dp else 12.dp,
                                                color = funkyColors.onMango
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(if (useCompactRow) 11.dp else 14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f, fill = false)
                                        ) {
                                            com.example.store.DecoratedUserName(
                                                userId = if (!isGroup) chat.id else null,
                                                name = chat.name,
                                                fontSize = if (useCompactRow) 14.5.sp else 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                defaultColor = funkyColors.ink,
                                                animate = !chatListState.isScrollInProgress
                                            )

                                            if (isPinned) {
                                                Spacer(modifier = Modifier.width(4.dp))
                                                GroupPinIcon(
                                                    size = if (useCompactRow) 12.dp else 14.dp,
                                                    color = funkyColors.inkAccent
                                                )
                                            }

                                            if (isMuted) {
                                                Spacer(modifier = Modifier.width(4.dp))
                                                GroupMuteIcon(
                                                    size = if (useCompactRow) 12.dp else 14.dp,
                                                    color = funkyColors.mute
                                                )
                                            }

                                            Spacer(modifier = Modifier.width(6.dp))

                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(
                                                        if (isGroup) {
                                                            if (isModernChats) funkyColors.soft else if (isDark) funkyColors.mango.copy(alpha = 0.16f) else Color(0xFFFEF3C7)
                                                        } else {
                                                            if (isModernChats) funkyColors.ok.copy(alpha = 0.14f) else if (isDark) funkyColors.ok.copy(alpha = 0.16f) else Color(0xFFDCFCE7)
                                                        }
                                                    )
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    if (isGroup) {
                                                        Text(
                                                            text = "GROUP",
                                                            fontSize = 8.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (isModernChats) funkyColors.inkAccent else if (isDark) funkyColors.mango else Color(0xFF92400E)
                                                        )
                                                    } else {
                                                        val e2eeColor = if (isModernChats) funkyColors.ok else if (isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
                                                        SoftTinyLockIcon(
                                                            size = 9.dp,
                                                            tint = e2eeColor
                                                        )
                                                        Spacer(modifier = Modifier.width(2.dp))
                                                        Text(
                                                            text = "E2EE",
                                                            fontSize = 8.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = e2eeColor
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        Text(
                                            text = chat.time,
                                            fontSize = if (useCompactRow) 11.5.sp else 12.sp,
                                            color = funkyColors.mute,
                                            fontWeight = FontWeight.Normal
                                        )
                                    }

                                    if (!useCompactRow) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        val subtitleLabel = remember(chat.isNativeLanguage, matchedSupaProfile) {
                                            val trimmed = chat.isNativeLanguage.trim()
                                            if (trimmed.length == 2 && trimmed.all { it.isLetter() }) {
                                                matchedSupaProfile?.nativeLanguage?.takeIf { it.isNotBlank() }
                                                    ?: matchedSupaProfile?.country?.takeIf { it.isNotBlank() }
                                                    ?: "Encrypted Chat"
                                            } else trimmed
                                        }
                                        Text(
                                            text = subtitleLabel,
                                            color = funkyColors.mute,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                    } else {
                                        Spacer(modifier = Modifier.height(2.dp))
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = chat.lastMsg,
                                            color = if (chat.unreadCount > 0) funkyColors.ink else funkyColors.mute,
                                            fontWeight = if (chat.unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal,
                                            fontSize = if (useCompactRow) 12.5.sp else 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )

                                        if ((isGroup && hasUnreadMention) || chat.unreadCount > 0) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                if (isGroup && hasUnreadMention) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(if (useCompactRow) 17.dp else 20.dp)
                                                            .clip(CircleShape)
                                                            .background(funkyColors.soft)
                                                            .border(1.dp, funkyColors.inkAccent, CircleShape),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = "@",
                                                            color = funkyColors.inkAccent,
                                                            fontSize = if (useCompactRow) 10.sp else 11.5.sp,
                                                            fontWeight = FontWeight.ExtraBold
                                                        )
                                                    }
                                                }
                                                if (chat.unreadCount > 0) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(if (useCompactRow) 18.dp else 20.dp)
                                                            .clip(CircleShape)
                                                            .background(funkyColors.mango),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = "${chat.unreadCount}",
                                                            color = funkyColors.onMango,
                                                            fontSize = if (useCompactRow) 10.sp else 11.sp,
                                                            fontWeight = FontWeight.Black
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (isModernChats && !isPinned) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 67.dp, end = 10.dp),
                                    thickness = 0.5.dp,
                                    color = funkyColors.line.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }
                    }
                }
            }
        }

        // Context Menu on Long Press
        selectedChatForMenu?.let { targetChat ->
            ChatLongPressBottomSheet(
                chat = targetChat,
                onDismiss = { selectedChatForMenu = null },
                onChatDeleted = { selectedChatForMenu = null },
                onChatCleared = { selectedChatForMenu = null }
            )
        }

        // Create Group Bottom Sheet
        if (showCreateGroupSheet) {
            CreateGroupBottomSheet(
                onDismiss = { showCreateGroupSheet = false },
                onGroupCreated = { newGrp ->
                    showCreateGroupSheet = false
                    selectedFilter = "Groups"
                }
            )
        }

        // Pending Group Invites & Requests Sheet
        if (showPendingInvitesSheet) {
            PendingGroupInvitesBottomSheet(
                onDismiss = { showPendingInvitesSheet = false },
                onOpenGroupChat = { joinedGroup ->
                    showPendingInvitesSheet = false
                    onOpenGroupChat(joinedGroup)
                }
            )
        }

        // Blocked Users Bottom Sheet
        if (showBlockedUsersSheet) {
            BlockedUsersBottomSheet(
                onDismiss = { showBlockedUsersSheet = false }
            )
        }

        // Blocked Groups Bottom Sheet
        if (showBlockedGroupsSheet) {
            com.example.ui.screens.home.dialogs.BlockedGroupsBottomSheet(
                onDismiss = { showBlockedGroupsSheet = false }
            )
        }

        // Clear All Chats Confirmation Dialog
        if (showClearAllConfirmDialog) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { showClearAllConfirmDialog = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f))
                        .clickable { showClearAllConfirmDialog = false },
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier
                            .padding(horizontal = 28.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .clickable(enabled = false) {},
                        shape = RoundedCornerShape(28.dp),
                        color = funkyColors.surface,
                        border = BorderStroke(1.dp, funkyColors.line),
                        shadowElevation = 16.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) funkyColors.danger.copy(alpha = 0.18f) else Color(0xFFFEE2E2)),
                                contentAlignment = Alignment.Center
                            ) {
                                SoftTrashIcon(size = 28.dp, color = funkyColors.danger)
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Text(
                                text = "Clear All Chats?",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = funkyColors.ink
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = "This will permanently erase all local encrypted messages across all direct conversations.",
                                fontSize = 13.5.sp,
                                color = funkyColors.mute,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                lineHeight = 19.sp
                            )

                            Spacer(modifier = Modifier.height(24.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showClearAllConfirmDialog = false },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, funkyColors.line)
                                ) {
                                    Text("Cancel", color = funkyColors.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }

                                Button(
                                    onClick = {
                                        showClearAllConfirmDialog = false
                                        scope.launch {
                                            try {
                                                EncryptedChatRepository.clearAllChatsLocally()
                                                Toast.makeText(context, "All chat history cleared", Toast.LENGTH_SHORT).show()
                                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                                throw ce
                                            } catch (_: Throwable) {
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = funkyColors.danger)
                                ) {
                                    Text("Clear All", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- 3. PENDING INVITE SHEET ---
        selectedPendingInvite?.let { invite ->
            GroupInviteSheet(
                groupId = invite.id,
                groupName = invite.name,
                groupAvatar = invite.avatarUrl,
                invitedBy = invite.createdBy,
                onDismiss = { selectedPendingInvite = null },
                onAccepted = {
                    selectedPendingInvite = null
                    onOpenGroupChat(invite.copy(myStatus = "joined"))
                }
            )
        }

        // --- 2. BLUR GLASS OVERLAY & MODERN PASSWORD POPUP (When Vault is Locked / Not Configured) ---
        AnimatedVisibility(
            visible = !isVaultUnlocked,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f))
                    .clickable(enabled = true, onClick = {}), // intercepts touch
                contentAlignment = Alignment.Center
            ) {
                when (vaultStatus) {
                    VaultStatus.NOT_CONFIGURED -> {
                        ModernSetupPasswordCard()
                    }
                    VaultStatus.LOCKED -> {
                        ModernUnlockPasswordCard()
                    }
                    VaultStatus.UNLOCKED -> {}
                }
            }
        }

        // --- 4. ARCHIVED CHATS MODAL SHEET ---
        if (showArchivedChatsSheet) {
            ArchivedChatsBottomSheet(
                archivedChats = archivedConversations,
                onDismiss = { showArchivedChatsSheet = false },
                onOpenChat = { chat ->
                    showArchivedChatsSheet = false
                    val matchedGroup = allMyGroups.find { it.id == chat.id } ?: joinedGroups.find { it.id == chat.id }
                    val isGroupChat = chat.isNativeLanguage.startsWith("Group") || matchedGroup != null
                    if (isGroupChat) {
                        val grp = matchedGroup ?: com.example.db.LocalGroupConversation(
                            id = chat.id,
                            name = chat.name,
                            avatarUrl = chat.avatar,
                            myRole = "member",
                            myStatus = "joined"
                        )
                        onOpenGroupChat(grp)
                    } else {
                        onSelectChat(chat)
                    }
                },
                onLongPressChat = { chat ->
                    selectedChatForMenu = chat
                },
                onUnarchiveChat = { chat ->
                    ChatPreferencesManager.unarchiveChat(context, chat.id)
                }
            )
        }

        // --- 6. FLOATING ARCHIVE UNDO PILL ---
        AnimatedVisibility(
            visible = recentlyArchivedChat != null && isVaultUnlocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 92.dp)
        ) {
            val targetArchived = recentlyArchivedChat
            if (targetArchived != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = funkyColors.ink,
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Archived ${targetArchived.name}",
                            color = funkyColors.surface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                ChatPreferencesManager.unarchiveChat(context, targetArchived.id)
                                recentlyArchivedChat = null
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("chats_archive_undo_button")
                        ) {
                            Text(
                                text = stringResource(R.string.chats_undo),
                                color = funkyColors.mango,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Modern good-looking Enter Password popup with custom soft icons.
 */
@Composable
private fun ModernUnlockPasswordCard() {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val isDark = funkyColors.isDark
    val activity = context as? FragmentActivity
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val lockUiState by com.example.crypto.ChatLockManager.uiState.collectAsState()
    LaunchedEffect(context) {
        com.example.crypto.ChatLockManager.refreshState(context)
    }

    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var showPasswordForm by remember { mutableStateOf(false) }
    var unlockSuccessAnimating by remember { mutableStateOf(false) }
    var cooldownSeconds by remember { mutableIntStateOf(VaultSecurityManager.getRemainingCooldownSeconds(context)) }
    var showForgotOptionsDialog by remember { mutableStateOf(false) }
    var showRestoreBackupOverlay by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    val qaVaultPassword = remember { VaultSecurityManager.getQaTestVaultPassword() }
    val requiresPasswordOnly = lockUiState.requirement != com.example.crypto.UnlockRequirement.LEVEL_1_BIOMETRIC_OR_DEVICE_CREDENTIAL
    val isPasswordMode = requiresPasswordOnly || showPasswordForm

    val lockScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (unlockSuccessAnimating) 1.18f else 1f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = 0.5f,
            stiffness = 380f
        ),
        label = "chats_tab_lock_scale"
    )

    fun triggerUnlockAnimationAndCommit(keyToCommit: ByteArray?) {
        if (unlockSuccessAnimating) return
        unlockSuccessAnimating = true
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        scope.launch {
            delay(260L)
            if (keyToCommit != null) {
                com.example.crypto.ChatLockManager.finalizePreparedUnlock(context, keyToCommit)
            }
        }
    }

    fun launchLevel1Unlock() {
        if (activity == null || unlockSuccessAnimating) return
        errorMessage = null
        com.example.crypto.ChatLockManager.launchLevel1Prompt(
            activity = activity,
            onSuccess = {
                com.example.crypto.ChatLockManager.prepareLevel1Unlock(context)
                    .onSuccess { key -> triggerUnlockAnimationAndCommit(key) }
                    .onFailure { ex ->
                        errorMessage = ex.message ?: "Please enter your vault password."
                        showPasswordForm = true
                    }
            },
            onUsePasswordFallback = {
                showPasswordForm = true
            },
            onError = { msg ->
                errorMessage = msg
                showPasswordForm = true
            }
        )
    }

    LaunchedEffect(cooldownSeconds) {
        if (cooldownSeconds > 0) {
            delay(1000L)
            val next = VaultSecurityManager.getRemainingCooldownSeconds(context)
            cooldownSeconds = next
            if (next == 0 && errorMessage?.contains("Too many", ignoreCase = true) == true) {
                errorMessage = null
            }
        }
    }

    LaunchedEffect(lockUiState.requirement) {
        if (lockUiState.requirement == com.example.crypto.UnlockRequirement.LEVEL_1_BIOMETRIC_OR_DEVICE_CREDENTIAL &&
            !showPasswordForm &&
            activity != null
        ) {
            launchLevel1Unlock()
        }
    }

    fun submitCardUnlock() {
        if (isLoading || cooldownSeconds > 0 || unlockSuccessAnimating) return
        if (password.isBlank()) {
            errorMessage = "Please enter your vault password."
            return
        }
        isLoading = true
        scope.launch {
            try {
                val res = VaultSecurityManager.unlockWithPassword(context, password)
                isLoading = false
                res.onSuccess {
                    cooldownSeconds = 0
                    com.example.util.ChatBackupPreferencesManager.setCachedVaultPassword(context, password)
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                }
                res.onFailure { ex ->
                    if (ex is VaultCooldownException) {
                        cooldownSeconds = ex.remainingSeconds
                    } else {
                        cooldownSeconds = VaultSecurityManager.getRemainingCooldownSeconds(context)
                    }
                    errorMessage = ex.message ?: "Incorrect password. Please try again."
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                isLoading = false
                errorMessage = "Could not unlock vault. Please try again."
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = funkyColors.surface,
        shadowElevation = 24.dp,
        border = BorderStroke(1.dp, funkyColors.line),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(modifier = Modifier.graphicsLayer(scaleX = lockScale, scaleY = lockScale)) {
                SoftIconBadge(
                    badgeSize = 64.dp,
                    backgroundColor = when {
                        unlockSuccessAnimating -> Color(0xFFDCFCE7)
                        isDark -> Color(0xFF4F46E5).copy(alpha = 0.18f)
                        else -> Color(0xFFEEF2FF)
                    },
                    borderColor = when {
                        unlockSuccessAnimating -> Color(0xFF86EFAC)
                        isDark -> Color(0xFF6366F1).copy(alpha = 0.4f)
                        else -> Color(0xFFC7D2FE)
                    }
                ) {
                    SoftLockIcon(
                        size = 32.dp,
                        isUnlocked = unlockSuccessAnimating,
                        gradientColors = if (unlockSuccessAnimating) {
                            listOf(Color(0xFF22C55E), Color(0xFF16A34A))
                        } else {
                            listOf(Color(0xFF6366F1), Color(0xFF4338CA))
                        },
                        shackleColor = if (isDark) Color(0xFF94A3B8) else Color(0xFFCBD5E1)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = when {
                    unlockSuccessAnimating -> "Unlocked"
                    isPasswordMode -> "Enter Vault Password"
                    else -> "Chats Locked"
                },
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = funkyColors.ink,
                textAlign = TextAlign.Center,
                letterSpacing = (-0.3).sp
            )

            Spacer(modifier = Modifier.height(6.dp))

            val subtitleText = when {
                !lockUiState.hasScreenLockOrBiometric ->
                    "Set a screen lock on your phone for faster unlock."
                lockUiState.biometricEnrollmentChanged ->
                    "Your device biometrics changed. Please verify your vault password."
                lockUiState.is14DayPasswordExpired ->
                    "Your vault password is asked again every 14 days."
                !lockUiState.hasRememberedKey ->
                    "Verify your vault password once to remember this device."
                isPasswordMode ->
                    "Chats are locked for your privacy. Enter your vault password to view conversations."
                else ->
                    "Use your fingerprint, face, or device PIN to view conversations."
            }

            Text(
                text = subtitleText,
                fontSize = 13.sp,
                color = if (!lockUiState.hasScreenLockOrBiometric) Color(0xFFD97706) else funkyColors.mute,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(20.dp))

            if (!isPasswordMode) {
                Button(
                    onClick = { launchLevel1Unlock() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("chats_vault_biometric_button"),
                    shape = RoundedCornerShape(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = funkyColors.mango),
                    enabled = !unlockSuccessAnimating
                ) {
                    SoftFingerprintIcon(size = 20.dp, color = funkyColors.onMango)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Unlock with Fingerprint or PIN",
                        color = funkyColors.onMango,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = { showPasswordForm = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("chats_vault_use_password_fallback_button"),
                    shape = RoundedCornerShape(50.dp),
                    border = BorderStroke(1.dp, funkyColors.line)
                ) {
                    Text(
                        text = "Use vault password",
                        color = funkyColors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorMessage = null
                    },
                    label = { Text("Vault Password") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clickable { passwordVisible = !passwordVisible },
                            contentAlignment = Alignment.Center
                        ) {
                            SoftEyeIcon(
                                visible = passwordVisible,
                                size = 20.dp,
                                tint = if (passwordVisible) funkyColors.mango else funkyColors.mute
                            )
                        }
                    },
                    textStyle = TextStyle(
                        color = funkyColors.ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = funkyColors.ink,
                        unfocusedTextColor = funkyColors.ink,
                        focusedBorderColor = funkyColors.mango,
                        focusedLabelColor = funkyColors.mango,
                        unfocusedLabelColor = funkyColors.mute,
                        cursorColor = funkyColors.mango,
                        unfocusedBorderColor = funkyColors.line
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitCardUnlock() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chats_vault_password_input"),
                    shape = RoundedCornerShape(16.dp)
                )

                if (qaVaultPassword != null) {
                    TextButton(
                        onClick = {
                            password = qaVaultPassword
                            errorMessage = null
                        },
                        modifier = Modifier
                            .align(Alignment.End)
                            .testTag("chats_vault_fill_qa_password_button")
                    ) {
                        Text(
                            text = "Use QA Test Password",
                            fontSize = 12.sp,
                            color = funkyColors.mango,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                val displayError = if (cooldownSeconds > 0) {
                    "Too many failed attempts. Try again in ${cooldownSeconds}s."
                } else {
                    errorMessage
                }

                displayError?.let { err ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isDark) funkyColors.danger.copy(alpha = 0.14f) else Color(0xFFFEF2F2), RoundedCornerShape(10.dp))
                            .border(1.dp, if (isDark) funkyColors.danger.copy(alpha = 0.4f) else Color(0xFFFEE2E2), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SoftWarningIcon(size = 18.dp, color = funkyColors.danger)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = err,
                            fontSize = 12.sp,
                            color = funkyColors.danger,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = { submitCardUnlock() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("chats_vault_unlock_button"),
                    shape = RoundedCornerShape(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = funkyColors.mango),
                    enabled = !isLoading && cooldownSeconds == 0 && !unlockSuccessAnimating
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = funkyColors.onMango, strokeWidth = 2.dp)
                    } else {
                        Text(
                            text = if (cooldownSeconds > 0) "Locked (${cooldownSeconds}s)" else "Unlock Chats",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.onMango
                        )
                    }
                }

                if (!requiresPasswordOnly && activity != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            showPasswordForm = false
                            launchLevel1Unlock()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("chats_vault_biometric_button"),
                        shape = RoundedCornerShape(50.dp),
                        border = BorderStroke(1.dp, funkyColors.line)
                    ) {
                        SoftFingerprintIcon(size = 20.dp, color = funkyColors.ink)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Use Fingerprint or PIN",
                            color = funkyColors.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            TextButton(
                onClick = { showForgotOptionsDialog = true },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("chats_vault_forgot_password_button")
            ) {
                Text(
                    text = "Forgot password?",
                    fontSize = 13.sp,
                    color = funkyColors.mute,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (showForgotOptionsDialog) {
        VaultForgotPasswordDialog(
            onDismiss = { showForgotOptionsDialog = false },
            onRestoreFromDrive = {
                showForgotOptionsDialog = false
                showRestoreBackupOverlay = true
            },
            onResetVault = {
                showForgotOptionsDialog = false
                showResetDialog = true
            }
        )
    }

    if (showRestoreBackupOverlay) {
        Dialog(
            onDismissRequest = { showRestoreBackupOverlay = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = false
            )
        ) {
            Surface(modifier = Modifier.fillMaxSize()) {
                RestoreChatBackupScreen(
                    onRestoreSuccess = {
                        showRestoreBackupOverlay = false
                    },
                    onSkipRestore = { showRestoreBackupOverlay = false }
                )
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = {
                SecureWindow(enabled = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SoftWarningIcon(size = 24.dp, color = funkyColors.danger)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Reset Chat Vault?", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = funkyColors.ink)
                }
            },
            text = {
                Text(
                    "Resetting the vault permanently wipes the local encryption keys and erases all chat history on this device.\n\nMessages cannot be recovered from the server.",
                    fontSize = 13.sp,
                    color = funkyColors.mute
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetDialog = false
                        VaultSecurityManager.resetVault(context)
                        Toast.makeText(context, "Vault reset. Please set a new password.", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = funkyColors.danger)
                ) {
                    Text("Reset & Erase", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel", color = funkyColors.mute)
                }
            },
            shape = RoundedCornerShape(24.dp),
            containerColor = funkyColors.surface
        )
    }
}

/**
 * Modern good-looking Set Up Password popup with custom soft icons.
 */
@Composable
private fun ModernSetupPasswordCard() {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val isDark = funkyColors.isDark
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()

    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }
    var enableBiometrics by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    val canAuthenticateBiometric = remember {
        val bm = BiometricManager.from(context)
        bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    }

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = funkyColors.surface,
        shadowElevation = 24.dp,
        border = BorderStroke(1.dp, funkyColors.line),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SoftIconBadge(
                badgeSize = 64.dp,
                backgroundColor = if (isDark) funkyColors.mango.copy(alpha = 0.18f) else Color(0xFFFFFBEB),
                borderColor = if (isDark) funkyColors.mango.copy(alpha = 0.45f) else Color(0xFFFDE68A)
            ) {
                SoftLockIcon(
                    size = 32.dp,
                    isUnlocked = false,
                    gradientColors = listOf(Color(0xFFFBBF24), Color(0xFFD97706)),
                    shackleColor = Color(0xFF92400E)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Set Up Chat Lock",
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = funkyColors.ink,
                textAlign = TextAlign.Center,
                letterSpacing = (-0.3).sp
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Set a password to encrypt and secure your private conversations.",
                fontSize = 13.sp,
                color = funkyColors.mute,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(18.dp))

            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    errorMessage = null
                },
                label = { Text("Chat Password (min 4 chars)") },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clickable { passwordVisible = !passwordVisible },
                        contentAlignment = Alignment.Center
                    ) {
                        SoftEyeIcon(
                            visible = passwordVisible,
                            size = 20.dp,
                            tint = if (passwordVisible) funkyColors.mango else funkyColors.mute
                        )
                    }
                },
                textStyle = TextStyle(
                    color = funkyColors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = funkyColors.ink,
                    unfocusedTextColor = funkyColors.ink,
                    focusedBorderColor = funkyColors.mango,
                    focusedLabelColor = funkyColors.mango,
                    unfocusedLabelColor = funkyColors.mute,
                    cursorColor = funkyColors.mango,
                    unfocusedBorderColor = funkyColors.line
                ),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = confirmPassword,
                onValueChange = {
                    confirmPassword = it
                    errorMessage = null
                },
                label = { Text("Confirm Chat Password") },
                singleLine = true,
                visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clickable { confirmPasswordVisible = !confirmPasswordVisible },
                        contentAlignment = Alignment.Center
                    ) {
                        SoftEyeIcon(
                            visible = confirmPasswordVisible,
                            size = 20.dp,
                            tint = if (confirmPasswordVisible) funkyColors.mango else funkyColors.mute
                        )
                    }
                },
                textStyle = TextStyle(
                    color = funkyColors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = funkyColors.ink,
                    unfocusedTextColor = funkyColors.ink,
                    focusedBorderColor = funkyColors.mango,
                    focusedLabelColor = funkyColors.mango,
                    unfocusedLabelColor = funkyColors.mute,
                    cursorColor = funkyColors.mango,
                    unfocusedBorderColor = funkyColors.line
                ),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            )

            if (canAuthenticateBiometric) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = funkyColors.soft,
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { enableBiometrics = !enableBiometrics }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SoftFingerprintIcon(
                            size = 22.dp,
                            color = if (enableBiometrics) Color(0xFF2563EB) else funkyColors.mute
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Enable Biometric unlock",
                            fontSize = 13.sp,
                            color = funkyColors.ink,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = enableBiometrics,
                            onCheckedChange = { enableBiometrics = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = funkyColors.onMango,
                                checkedTrackColor = funkyColors.mango
                            )
                        )
                    }
                }
            }

            errorMessage?.let { err ->
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isDark) funkyColors.danger.copy(alpha = 0.14f) else Color(0xFFFEF2F2), RoundedCornerShape(10.dp))
                        .border(1.dp, if (isDark) funkyColors.danger.copy(alpha = 0.4f) else Color(0xFFFEE2E2), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SoftWarningIcon(size = 18.dp, color = funkyColors.danger)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = err,
                        fontSize = 12.sp,
                        color = funkyColors.danger,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = {
                    if (password.length < 4) {
                        errorMessage = "Password must be at least 4 characters."
                        return@Button
                    }
                    if (password != confirmPassword) {
                        errorMessage = "Passwords do not match."
                        return@Button
                    }
                    isLoading = true
                    scope.launch {
                        try {
                            val setupResult = VaultSecurityManager.setupVaultWithPassword(context, password)
                            setupResult.onSuccess {
                                if (enableBiometrics && canAuthenticateBiometric && activity != null) {
                                    val cryptoResult = VaultSecurityManager.createBiometricEncryptCryptoObject()
                                    cryptoResult.onSuccess { cryptoObject ->
                                        promptBiometricSetup(activity, cryptoObject) {
                                            isLoading = false
                                            Toast.makeText(context, "Chat lock active! Chats unlocked.", Toast.LENGTH_SHORT).show()
                                        }
                                    }.onFailure {
                                        isLoading = false
                                        Toast.makeText(context, "Chat lock active! Chats unlocked.", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    isLoading = false
                                    Toast.makeText(context, "Chat lock active! Chats unlocked.", Toast.LENGTH_SHORT).show()
                                }
                            }.onFailure { ex ->
                                isLoading = false
                                errorMessage = ex.message ?: "Failed to set up chat password"
                            }
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            isLoading = false
                            errorMessage = "Failed to set up chat password"
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = funkyColors.mango),
                enabled = !isLoading
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = funkyColors.onMango, strokeWidth = 2.dp)
                } else {
                    Text(
                        text = "Set Password & Unlock",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.onMango
                    )
                }
            }
        }
    }
}

private fun promptBiometricSetup(
    activity: FragmentActivity,
    cryptoObject: BiometricPrompt.CryptoObject,
    onComplete: (Boolean) -> Unit
) {
    val executor = ContextCompat.getMainExecutor(activity)
    val promptInfo = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Enable Biometric Unlock")
        .setSubtitle("Confirm your fingerprint or face to protect your encrypted chats")
        .setNegativeButtonText("Skip for now")
        .build()

    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                val cipher = result.cryptoObject?.cipher
                if (cipher != null) {
                    VaultSecurityManager.saveBiometricWrappedVaultKey(activity, cipher)
                    onComplete(true)
                } else {
                    onComplete(false)
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                onComplete(false)
            }
        }
    )

    try {
        prompt.authenticate(promptInfo, cryptoObject)
    } catch (e: Exception) {
        onComplete(false)
    }
}

private fun promptBiometricUnlock(
    activity: FragmentActivity,
    cryptoObject: BiometricPrompt.CryptoObject,
    onComplete: (Boolean) -> Unit
) {
    val executor = ContextCompat.getMainExecutor(activity)
    val promptInfo = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Unlock Chat Vault")
        .setSubtitle("Authenticate using your fingerprint or face")
        .setNegativeButtonText("Use Password")
        .build()

    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                val cipher = result.cryptoObject?.cipher
                if (cipher != null) {
                    val res = VaultSecurityManager.unlockWithBiometricCipher(activity, cipher)
                    onComplete(res.isSuccess)
                } else {
                    onComplete(false)
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                onComplete(false)
            }
        }
    )

    try {
        prompt.authenticate(promptInfo, cryptoObject)
    } catch (e: Exception) {
        onComplete(false)
    }
}

private fun formatTimeAgo(epochMillis: Long): String {
    if (epochMillis <= 0L) return "Just now"
    val diff = System.currentTimeMillis() - epochMillis
    return when {
        diff < 60_000L -> "Just now"
        diff < 3600_000L -> "${diff / 60_000L}m ago"
        diff < 86400_000L -> "${diff / 3600_000L}h ago"
        else -> java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(java.util.Date(epochMillis))
    }
}
