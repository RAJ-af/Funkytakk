package com.example.ui.screens.home.components

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.UserProfile
import com.example.hub.GameHubRepository
import com.example.hub.HubAvailability
import com.example.stories.StoriesNotesRepository
import com.example.stories.StoryAuthor
import com.example.stories.UserNote
import com.example.ui.components.CircleFlag
import com.example.ui.components.CircularPageFoldShape
import com.example.ui.components.FunkyPlusIcon
import com.example.ui.components.StoryPageFoldOverlay
import com.example.ui.components.StoryWatchPink
import com.example.ui.components.UserAvatarImage
import com.example.ui.screens.home.models.FollowedFriend
import com.example.ui.theme.LocalAppDarkTheme
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.launch

private data class UnifiedFriendStripItem(
    val uid: String,
    val displayName: String,
    val avatarUrl: String?,
    val flagCode: String,
    val friend: FollowedFriend,
    val storyAuthor: StoryAuthor?,
    val note: UserNote?
) {
    val hasStory: Boolean get() = storyAuthor != null && storyAuthor.items.isNotEmpty()
    val hasUnseenStory: Boolean get() = hasStory && storyAuthor?.allSeen == false
    val hasNote: Boolean get() = note != null && (note.text.isNotBlank() || note.emoji.isNotBlank())
}

/**
 * Unified "Friends you follow" strip used on BOTH Home & Messages tabs:
 * - Circular `62.dp` profile photos for self & followed friends.
 * - Top-right pink folded-corner ("dog-ear") overlay on anyone with an active story;
 *   tapping opens StoryViewer cleanly and shows a bright pink "Watch story" sub-label.
 * - Bottom-right country flag / globe badge (and `+` badge on self for creating stories).
 * - Easy 1-tap floating Thought-Bubble Notes on self ("+ Note" or active note) and on
 *   followed friends with active notes (opens a clean quick-view & reply sheet).
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FollowedStoriesAndPresenceRow(
    currentUserId: String,
    currentUserAvatarUrl: String?,
    activeFriendsList: List<FollowedFriend>,
    authors: List<StoryAuthor>,
    notes: List<UserNote>,
    hubAvailability: HubAvailability,
    onOpenStoryViewer: (authorUid: String) -> Unit,
    onOpenCreateStory: () -> Unit,
    onOpenNoteEditor: () -> Unit,
    onFriendClick: (FollowedFriend) -> Unit = {},
    showNoteQuickChip: Boolean = false,
    rowTestTag: String = "active_friends_row",
    currentUserCountryCode: String = "",
    compactHomeStyle: Boolean = false,
    currentUserDisplayName: String = ""
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    val isHubAvailable = hubAvailability == HubAvailability.Available
    val hasPendingOutbox by StoriesNotesRepository.hasPendingOutbox.collectAsState()
    var inspectedNoteItem by remember { mutableStateOf<UnifiedFriendStripItem?>(null) }

    LaunchedEffect(activeFriendsList) {
        val uids = activeFriendsList.map { it.id }.filter { it.isNotBlank() }
        if (uids.isNotEmpty()) {
            try {
                com.example.store.CosmeticsManager.batchFetchUserCosmetics(context, uids)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
        }
    }

    val ownAuthor = remember(authors, currentUserId) {
        authors.firstOrNull { it.uid == currentUserId && it.items.isNotEmpty() }
    }
    val ownNote = remember(notes, currentUserId) {
        notes.firstOrNull { it.uid == currentUserId }
    }

    val onlineCount = remember(activeFriendsList) {
        activeFriendsList.count { it.isOnline }
    }

    val visibleFollowedItems = remember(activeFriendsList, authors, notes, currentUserId) {
        val authorsByUid = authors
            .filter { it.uid.isNotBlank() && it.uid != currentUserId && it.items.isNotEmpty() }
            .associateBy { it.uid }
        val notesByUid = notes
            .filter { it.uid.isNotBlank() && it.uid != currentUserId && (it.text.isNotBlank() || it.emoji.isNotBlank()) }
            .associateBy { it.uid }

        val fromFriends = activeFriendsList
            .filter { it.id.isNotBlank() && it.id != currentUserId }
            .distinctBy { it.id }
            .mapNotNull { friend ->
                val sa = authorsByUid[friend.id]
                val nt = notesByUid[friend.id]
                val hasStory = sa != null && sa.items.isNotEmpty()
                val hasNote = nt != null
                if (!hasStory && !hasNote && !friend.isOnline) {
                    null
                } else {
                    UnifiedFriendStripItem(
                        uid = friend.id,
                        displayName = friend.name.ifBlank { sa?.name ?: nt?.name ?: "Friend" },
                        avatarUrl = friend.avatarUrl.ifBlank { sa?.avatar ?: nt?.avatar.orEmpty() }.ifBlank { null },
                        flagCode = friend.flagCode,
                        friend = friend,
                        storyAuthor = sa,
                        note = nt
                    )
                }
            }

        val knownIds = fromFriends.map { it.uid }.toSet()
        val extraStoryOrNoteUsers = (authorsByUid.keys + notesByUid.keys)
            .filter { it.isNotBlank() && it != currentUserId && it !in knownIds }
            .map { uid ->
                val sa = authorsByUid[uid]
                val nt = notesByUid[uid]
                val resolvedName = sa?.name?.takeIf { it.isNotBlank() }
                    ?: nt?.name?.takeIf { it.isNotBlank() }
                    ?: "Friend"
                val resolvedAvatar = sa?.avatar?.takeIf { it.isNotBlank() }
                    ?: nt?.avatar?.takeIf { it.isNotBlank() }
                UnifiedFriendStripItem(
                    uid = uid,
                    displayName = resolvedName,
                    avatarUrl = resolvedAvatar,
                    flagCode = "",
                    friend = FollowedFriend(
                        id = uid,
                        name = resolvedName,
                        avatarUrl = resolvedAvatar.orEmpty(),
                        flagCode = "",
                        isSpeaking = false,
                        statusText = "",
                        isOnline = false
                    ),
                    storyAuthor = sa,
                    note = nt
                )
            }

        (fromFriends + extraStoryOrNoteUsers).sortedWith(
            compareByDescending<UnifiedFriendStripItem> { it.hasUnseenStory }
                .thenByDescending { it.hasStory }
                .thenByDescending { it.hasNote }
                .thenByDescending { it.friend.isOnline }
                .thenByDescending { maxOf(it.storyAuthor?.latestMs ?: 0L, it.note?.tsMs ?: 0L) }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 8.dp)
            .testTag(rowTestTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compactHomeStyle) 16.dp else 20.dp)
                .padding(bottom = if (compactHomeStyle) 10.dp else 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Friends you follow",
                fontSize = if (compactHomeStyle) 16.sp else 14.sp,
                fontWeight = if (compactHomeStyle) FontWeight.ExtraBold else FontWeight.Bold,
                letterSpacing = if (compactHomeStyle) (-0.2).sp else 0.sp,
                color = if (compactHomeStyle) funkyColors.ink else funkyColors.mute
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (onlineCount > 0) {
                    Box(
                        modifier = Modifier
                            .background(
                                if (isDark) Color(0xFF143524) else Color(0xFFEBFDF2),
                                RoundedCornerShape(100.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(Color(0xFF16A34A), CircleShape)
                            )
                            Text(
                                text = stringResource(R.string.friends_online_format, onlineCount),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A)
                            )
                        }
                    }
                }

                if (showNoteQuickChip) {
                    Surface(
                        onClick = onOpenNoteEditor,
                        shape = RoundedCornerShape(100.dp),
                        color = funkyColors.glassSurfaceColor(0.88f),
                        border = BorderStroke(0.8.dp, funkyColors.line),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("messages_quick_post_note_chip")
                    ) {
                        Text(
                            text = if (ownNote != null) "Edit Note" else stringResource(R.string.story_add_note_chip),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.ink,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // Small right-corner + button (hidden in compactHomeStyle since trailing dashed Add tile handles it)
                if (!compactHomeStyle) {
                var showHeaderAddMenu by remember { mutableStateOf(false) }
                val headerAddCd = stringResource(R.string.cd_friends_strip_add)
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(funkyColors.mango.copy(alpha = 0.16f))
                            .border(1.dp, funkyColors.mango.copy(alpha = 0.45f), CircleShape)
                            .testTag("friends_strip_add_button")
                            .clickable { showHeaderAddMenu = true }
                            .semantics { contentDescription = headerAddCd },
                        contentAlignment = Alignment.Center
                    ) {
                        FunkyPlusIcon(
                            color = funkyColors.inkAccent,
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.4f
                        )
                    }
                    DropdownMenu(
                        expanded = showHeaderAddMenu,
                        onDismissRequest = { showHeaderAddMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.friends_add_story_option),
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            onClick = {
                                showHeaderAddMenu = false
                                onOpenCreateStory()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (ownNote != null) stringResource(R.string.story_menu_edit_note)
                                    else stringResource(R.string.friends_add_note_option),
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            onClick = {
                                showHeaderAddMenu = false
                                onOpenNoteEditor()
                            }
                        )
                    }
                }
                }
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(if (compactHomeStyle) 12.dp else 10.dp),
            verticalAlignment = Alignment.Top
        ) {
            item(key = "self_unified_tile") {
                SelfStoryNoteTile(
                    avatarUrl = currentUserAvatarUrl?.takeIf { it.isNotBlank() } ?: ownAuthor?.avatar,
                    displayName = currentUserDisplayName,
                    ownAuthor = ownAuthor,
                    ownNote = ownNote,
                    isHubAvailable = isHubAvailable,
                    hasPendingOutbox = hasPendingOutbox,
                    countryCode = currentUserCountryCode,
                    compactHomeStyle = compactHomeStyle,
                    onOpenOwnStory = {
                        if (currentUserId.isNotBlank()) onOpenStoryViewer(currentUserId)
                    },
                    onOpenCreateStory = onOpenCreateStory,
                    onOpenNoteEditor = onOpenNoteEditor,
                    onDeleteNote = {
                        scope.launch {
                            val res = StoriesNotesRepository.clearNote()
                            if (res.isFailure) {
                                res.exceptionOrNull()?.message?.let { msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                )
            }

            items(visibleFollowedItems, key = { it.uid }) { entry ->
                FollowedFriendStoryNoteTile(
                    item = entry,
                    isHubAvailable = isHubAvailable,
                    compactHomeStyle = compactHomeStyle,
                    onOpenStory = { onOpenStoryViewer(entry.uid) },
                    onOpenProfile = { onFriendClick(entry.friend) },
                    onOpenNoteDetail = { inspectedNoteItem = entry }
                )
            }

            if (compactHomeStyle) {
                item(key = "home_friends_add_tile") {
                    FriendsStripAddTile(
                        hasOwnNote = ownNote != null,
                        onOpenCreateStory = onOpenCreateStory,
                        onOpenNoteEditor = onOpenNoteEditor
                    )
                }
            }
        }
    }

    val activeNoteItem = inspectedNoteItem
    if (activeNoteItem != null && activeNoteItem.note != null) {
        BackHandler { inspectedNoteItem = null }
        FriendNoteDetailSheet(
            item = activeNoteItem,
            note = activeNoteItem.note,
            onDismiss = { inspectedNoteItem = null },
            onWatchStory = {
                val uid = activeNoteItem.uid
                inspectedNoteItem = null
                onOpenStoryViewer(uid)
            },
            onSendMessage = {
                val friend = activeNoteItem.friend
                inspectedNoteItem = null
                onFriendClick(friend)
            }
        )
    }
}

@Composable
fun StoriesAndNotesRow(
    currentUserProfile: UserProfile,
    activeFriendsList: List<FollowedFriend> = emptyList(),
    authors: List<StoryAuthor>,
    notes: List<UserNote>,
    hubAvailability: HubAvailability,
    onOpenStoryViewer: (authorUid: String) -> Unit,
    onOpenCreateStory: () -> Unit,
    onOpenNoteEditor: () -> Unit,
    onFriendClick: (FollowedFriend) -> Unit = {}
) {
    FollowedStoriesAndPresenceRow(
        currentUserId = currentUserProfile.uid,
        currentUserAvatarUrl = currentUserProfile.avatar,
        activeFriendsList = activeFriendsList,
        authors = authors,
        notes = notes,
        hubAvailability = hubAvailability,
        onOpenStoryViewer = onOpenStoryViewer,
        onOpenCreateStory = onOpenCreateStory,
        onOpenNoteEditor = onOpenNoteEditor,
        onFriendClick = onFriendClick,
        showNoteQuickChip = false,
        rowTestTag = "active_friends_row",
        currentUserCountryCode = currentUserProfile.countryCode ?: ""
    )
}

@Composable
fun MessagesNotesStoriesStrip(
    currentUserId: String,
    currentUserAvatarUrl: String,
    activeFriendsList: List<FollowedFriend> = emptyList(),
    authors: List<StoryAuthor>,
    notes: List<UserNote>,
    hubAvailability: HubAvailability,
    onOpenStoryViewer: (authorUid: String) -> Unit,
    onOpenCreateStory: () -> Unit,
    onOpenNoteEditor: () -> Unit,
    onFriendClick: (FollowedFriend) -> Unit = {}
) {
    FollowedStoriesAndPresenceRow(
        currentUserId = currentUserId,
        currentUserAvatarUrl = currentUserAvatarUrl,
        activeFriendsList = activeFriendsList,
        authors = authors,
        notes = notes,
        hubAvailability = hubAvailability,
        onOpenStoryViewer = onOpenStoryViewer,
        onOpenCreateStory = onOpenCreateStory,
        onOpenNoteEditor = onOpenNoteEditor,
        onFriendClick = onFriendClick,
        showNoteQuickChip = true,
        rowTestTag = "messages_notes_stories_strip"
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SelfStoryNoteTile(
    avatarUrl: String?,
    displayName: String = "",
    ownAuthor: StoryAuthor?,
    ownNote: UserNote?,
    isHubAvailable: Boolean,
    hasPendingOutbox: Boolean,
    countryCode: String,
    compactHomeStyle: Boolean = false,
    onOpenOwnStory: () -> Unit,
    onOpenCreateStory: () -> Unit,
    onOpenNoteEditor: () -> Unit,
    onDeleteNote: () -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val ownItems = ownAuthor?.items.orEmpty()
    val hasOwnStories = ownItems.isNotEmpty()
    val showUnseenFold = hasOwnStories && ((isHubAvailable || hasPendingOutbox) && !ownAuthor!!.allSeen)
    var showLongPressMenu by remember { mutableStateOf(false) }

    val noteRemainingLabel = remember(ownNote) {
        val exp = ownNote?.expMs ?: 0L
        if (exp <= 0L) null
        else {
            val diffMs = (exp - GameHubRepository.currentServerNowMs()).coerceAtLeast(0L)
            val hours = diffMs / (60L * 60L * 1000L)
            if (hours >= 1L) context.getString(R.string.note_hours_left_format, hours.toInt())
            else context.getString(R.string.note_minutes_left_format, (diffMs / (60L * 1000L)).coerceAtLeast(1L).toInt())
        }
    }

    val editNoteCd = stringResource(R.string.cd_story_note_edit)
    val youLabel = stringResource(R.string.stories_you_label)
    val selfInitial = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "Y"
    val tileWidth = if (compactHomeStyle) 68.dp else 78.dp
    val boxHeight = if (compactHomeStyle) 98.dp else 92.dp

    Column(
        modifier = Modifier.width(tileWidth),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(width = tileWidth, height = boxHeight),
            contentAlignment = Alignment.BottomCenter
        ) {
            val ghostState by com.example.GhostModeRepository.state.collectAsState()
            val ghostFadeSeq by com.example.GhostModeRepository.fadeTriggerSeq.collectAsState()

            // Circular avatar (dashed accent ring when compactHomeStyle & no active story; folded top-right corner when self has an active story)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(62.dp)
            ) {
                com.example.ui.components.GhostSelfAvatarShroud(
                    isGhostActive = ghostState.active,
                    fadeTriggerSeq = ghostFadeSeq,
                    avatarSize = 62.dp,
                    showCornerBadge = true,
                    badgeAlignment = Alignment.BottomStart,
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (compactHomeStyle && !hasOwnStories) {
                        val dashColor = funkyColors.mango
                        val innerFill = if (funkyColors.isMinimalGradient) {
                            funkyColors.soft.copy(alpha = if (funkyColors.isDark) 0.55f else 0.72f)
                        } else {
                            funkyColors.soft
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(innerFill)
                                .combinedClickable(
                                    onClick = onOpenCreateStory,
                                    onLongClick = { showLongPressMenu = true }
                                )
                                .testTag("your_story_avatar"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!avatarUrl.isNullOrBlank()) {
                                UserAvatarImage(
                                    avatarUrl = avatarUrl,
                                    contentDescription = youLabel,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(4.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                Text(
                                    text = selfInitial,
                                    color = funkyColors.ink,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val strokePx = 2.2.dp.toPx()
                                drawCircle(
                                    color = dashColor,
                                    radius = (size.minDimension - strokePx) / 2f,
                                    style = Stroke(
                                        width = strokePx,
                                        pathEffect = PathEffect.dashPathEffect(
                                            floatArrayOf(5.dp.toPx(), 4.dp.toPx()),
                                            0f
                                        ),
                                        cap = StrokeCap.Round
                                    )
                                )
                            }
                        }
                    } else {
                        StoryCircularAvatarCore(
                            avatarUrl = avatarUrl,
                            contentDesc = youLabel,
                            hasStory = hasOwnStories,
                            hasUnseenStory = showUnseenFold,
                            foldBadgeTestTag = "story_fold_badge_self",
                            accentRingWhenNoStory = compactHomeStyle,
                            modifier = Modifier
                                .fillMaxSize()
                                .combinedClickable(
                                    onClick = if (hasOwnStories) onOpenOwnStory else onOpenCreateStory,
                                    onLongClick = { showLongPressMenu = true }
                                )
                                .testTag("your_story_avatar")
                        )
                    }
                }

                // Country / globe badge pinned to BottomEnd (keep cleaner self dashed circle in compactHomeStyle when no story)
                if (!compactHomeStyle || hasOwnStories) {
                    FlagOrGlobeBadge(
                        flagCode = countryCode,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 2.dp, y = 2.dp)
                            .testTag("your_story_flag_badge")
                    )
                }
            }

            // Floating Thought-Bubble Note pill above avatar
            val noteDisplayText = remember(ownNote) {
                if (ownNote == null) null
                else listOf(ownNote.emoji.trim(), ownNote.text.trim())
                    .filter { it.isNotEmpty() }
                    .joinToString(" ")
                    .ifBlank { null }
            }

            NoteThoughtPill(
                text = noteDisplayText ?: stringResource(R.string.story_add_note_chip),
                isPlaceholder = noteDisplayText == null,
                contentDesc = editNoteCd,
                testTag = "self_note_pill",
                compactStyle = compactHomeStyle,
                onClick = onOpenNoteEditor,
                modifier = Modifier
                    .align(if (compactHomeStyle) Alignment.TopCenter else Alignment.TopStart)
                    .zIndex(8f)
            )

            DropdownMenu(
                expanded = showLongPressMenu,
                onDismissRequest = { showLongPressMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.story_menu_add), fontWeight = FontWeight.SemiBold) },
                    onClick = {
                        showLongPressMenu = false
                        onOpenCreateStory()
                    }
                )
                DropdownMenuItem(
                    text = {
                        val label = if (!noteRemainingLabel.isNullOrBlank()) {
                            stringResource(R.string.story_menu_edit_note_format, noteRemainingLabel)
                        } else {
                            stringResource(R.string.story_menu_edit_note)
                        }
                        Text(label, fontWeight = FontWeight.SemiBold)
                    },
                    onClick = {
                        showLongPressMenu = false
                        onOpenNoteEditor()
                    }
                )
                if (ownNote != null) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.story_menu_delete_note),
                                color = funkyColors.danger,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        onClick = {
                            showLongPressMenu = false
                            onDeleteNote()
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(if (compactHomeStyle) 6.dp else 5.dp))

        Text(
            text = youLabel,
            fontSize = if (compactHomeStyle) 12.5.sp else 12.sp,
            fontWeight = if (compactHomeStyle) FontWeight.Bold else FontWeight.SemiBold,
            color = funkyColors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        if (!compactHomeStyle || hasOwnStories) {
            Box(
                modifier = Modifier.height(16.dp),
                contentAlignment = Alignment.Center
            ) {
                if (hasOwnStories) {
                    Text(
                        text = stringResource(R.string.story_watch_label),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = StoryWatchPink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FollowedFriendStoryNoteTile(
    item: UnifiedFriendStripItem,
    isHubAvailable: Boolean,
    compactHomeStyle: Boolean = false,
    onOpenStory: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenNoteDetail: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val hasStory = item.hasStory
    val hasUnseen = hasStory && isHubAvailable && item.hasUnseenStory
    val avatarTestTag = if (hasStory) "story_avatar_${item.uid}" else "followed_online_circle_${item.uid}"
    val watchCd = stringResource(R.string.cd_story_watch_format, item.displayName)
    val noteCd = stringResource(R.string.cd_note_from_format, item.displayName)
    val tileWidth = if (compactHomeStyle) 68.dp else 78.dp
    val boxHeight = if (compactHomeStyle) 98.dp else 92.dp
    val shortLabel = if (compactHomeStyle) {
        item.displayName.trim().substringBefore(" ").ifBlank { item.displayName }
    } else {
        item.displayName
    }

    Column(
        modifier = Modifier.width(tileWidth),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(width = tileWidth, height = boxHeight),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(62.dp)
            ) {
                StoryCircularAvatarCore(
                    avatarUrl = item.avatarUrl,
                    contentDesc = if (hasStory) watchCd else item.displayName,
                    hasStory = hasStory,
                    hasUnseenStory = hasUnseen,
                    isSpeaking = item.friend.isSpeaking,
                    foldBadgeTestTag = "story_fold_badge_${item.uid}",
                    accentRingWhenNoStory = compactHomeStyle,
                    fallbackInitial = if (compactHomeStyle && item.avatarUrl.isNullOrBlank()) {
                        shortLabel.firstOrNull()?.uppercaseChar()?.toString()
                    } else null,
                    modifier = Modifier
                        .fillMaxSize()
                        .combinedClickable(
                            onClick = if (hasStory) onOpenStory else onOpenProfile,
                            onLongClick = onOpenProfile
                        )
                        .testTag(avatarTestTag)
                )

                // Online / offline status dot on bottom-start (never collides with top-right fold or bottom-end flag)
                if (item.friend.isOnline || hasStory) {
                    val dotColor = if (item.friend.isOnline) Color(0xFF22C55E) else Color(0xFF94A3B8)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .offset(x = 1.dp, y = (-1).dp)
                            .zIndex(5f)
                            .size(11.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                            .border(2.dp, funkyColors.bg, CircleShape)
                            .testTag("story_presence_dot_${item.uid}")
                    )
                }

                // Country flag or Earth globe badge at bottom-right matching the reference design
                FlagOrGlobeBadge(
                    flagCode = item.flagCode,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp, y = 2.dp)
                )
            }

            // Floating friend Note pill
            if (item.hasNote && item.note != null) {
                val noteSummary = remember(item.note) {
                    listOf(item.note.emoji.trim(), item.note.text.trim())
                        .filter { it.isNotEmpty() }
                        .joinToString(" ")
                }
                if (noteSummary.isNotBlank()) {
                    NoteThoughtPill(
                        text = noteSummary,
                        isPlaceholder = false,
                        contentDesc = noteCd,
                        testTag = "friend_note_pill_${item.uid}",
                        compactStyle = compactHomeStyle,
                        onClick = onOpenNoteDetail,
                        modifier = Modifier
                            .align(if (compactHomeStyle) Alignment.TopCenter else Alignment.TopStart)
                            .zIndex(8f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(if (compactHomeStyle) 6.dp else 5.dp))

        Text(
            text = shortLabel,
            fontSize = if (compactHomeStyle) 12.5.sp else 12.sp,
            fontWeight = if (compactHomeStyle) FontWeight.Bold else FontWeight.SemiBold,
            color = funkyColors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        if (!compactHomeStyle || hasStory) {
            Box(
                modifier = Modifier.height(16.dp),
                contentAlignment = Alignment.Center
            ) {
                if (hasStory) {
                    Text(
                        text = stringResource(R.string.story_watch_label),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = StoryWatchPink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (item.hasNote && !compactHomeStyle) {
                    Text(
                        text = stringResource(R.string.story_note_label),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = funkyColors.mute,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun FriendsStripAddTile(
    hasOwnNote: Boolean,
    onOpenCreateStory: () -> Unit,
    onOpenNoteEditor: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    var showAddMenu by remember { mutableStateOf(false) }
    val dashColor = funkyColors.mango
    val innerFill = if (funkyColors.isMinimalGradient) {
        funkyColors.soft.copy(alpha = if (funkyColors.isDark) 0.55f else 0.72f)
    } else {
        funkyColors.soft
    }
    val addCd = stringResource(R.string.cd_friends_strip_add)

    Column(
        modifier = Modifier.width(68.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(width = 68.dp, height = 98.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(innerFill)
                    .clickable { showAddMenu = true }
                    .semantics { contentDescription = addCd }
                    .testTag("friends_strip_add_button"),
                contentAlignment = Alignment.Center
            ) {
                FunkyPlusIcon(
                    color = funkyColors.ink,
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.6f
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 2.2.dp.toPx()
                    drawCircle(
                        color = dashColor,
                        radius = (size.minDimension - strokePx) / 2f,
                        style = Stroke(
                            width = strokePx,
                            pathEffect = PathEffect.dashPathEffect(
                                floatArrayOf(5.dp.toPx(), 4.dp.toPx()),
                                0f
                            ),
                            cap = StrokeCap.Round
                        )
                    )
                }
            }

            NoteThoughtPill(
                text = "Say hi",
                isPlaceholder = true,
                contentDesc = "Say hi with a note",
                testTag = "friends_strip_say_hi_pill",
                compactStyle = true,
                onClick = onOpenNoteEditor,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(8f)
            )

            DropdownMenu(
                expanded = showAddMenu,
                onDismissRequest = { showAddMenu = false }
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.friends_add_story_option),
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    onClick = {
                        showAddMenu = false
                        onOpenCreateStory()
                    }
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (hasOwnNote) stringResource(R.string.story_menu_edit_note)
                            else stringResource(R.string.friends_add_note_option),
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    onClick = {
                        showAddMenu = false
                        onOpenNoteEditor()
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Add",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = funkyColors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun StoryCircularAvatarCore(
    avatarUrl: String?,
    contentDesc: String,
    hasStory: Boolean,
    hasUnseenStory: Boolean,
    modifier: Modifier = Modifier,
    isSpeaking: Boolean = false,
    foldBadgeTestTag: String? = null,
    accentRingWhenNoStory: Boolean = false,
    fallbackInitial: String? = null
) {
    val funkyColors = LocalFunkyColors.current
    val cutFraction = 0.36f
    val avatarShape = remember(hasStory) {
        if (hasStory) CircularPageFoldShape(cutFraction) else CircleShape
    }
    val speakingBrush = remember(funkyColors.mango, funkyColors.secondaryAccent) {
        Brush.sweepGradient(listOf(funkyColors.mango, funkyColors.secondaryAccent, funkyColors.mango))
    }
    val ringColor = when {
        hasUnseenStory -> StoryWatchPink.copy(alpha = 0.85f)
        hasStory -> funkyColors.line.copy(alpha = 0.9f)
        accentRingWhenNoStory -> funkyColors.mango
        else -> funkyColors.line.copy(alpha = 0.65f)
    }
    val ringWidth = if (accentRingWhenNoStory && !hasStory) 2.2.dp else 1.5.dp

    Box(modifier = modifier) {
        // Clipped circular photo (with top-right corner cleanly cut out if hasStory)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(avatarShape)
                .background(funkyColors.soft)
                .then(
                    when {
                        isSpeaking && !hasStory -> Modifier.border(2.dp, speakingBrush, avatarShape)
                        else -> Modifier.border(ringWidth, ringColor, avatarShape)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (!fallbackInitial.isNullOrBlank()) {
                Text(
                    text = fallbackInitial,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = funkyColors.ink
                )
            } else {
                UserAvatarImage(
                    avatarUrl = avatarUrl,
                    contentDescription = contentDesc,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Top-right 3D pink folded-corner ("dog-ear") flap overlay when user has an active story
        if (hasStory) {
            StoryPageFoldOverlay(
                hasUnseenStory = hasUnseenStory,
                cutFraction = cutFraction,
                foldBadgeTestTag = foldBadgeTestTag,
                modifier = Modifier.zIndex(4f)
            )
        }
    }
}

@Composable
private fun FlagOrGlobeBadge(
    flagCode: String,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    val clean = flagCode.trim()
    val hasSpecificCountry = clean.isNotBlank() && !clean.equals("un", ignoreCase = true)

    Box(
        modifier = modifier
            .zIndex(5f)
            .size(20.dp)
            .clip(CircleShape)
            .background(if (hasSpecificCountry) funkyColors.surface else Color(0xFF0A192F))
            .border(2.dp, funkyColors.bg, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (hasSpecificCountry) {
            CircleFlag(
                countryCode = clean,
                allowProgramming = false,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        } else {
            // Crisp vibrant blue-and-green Earth globe matching the reference design
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            ) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF38BDF8), Color(0xFF0284C7)),
                        center = Offset(size.width * 0.35f, size.height * 0.35f),
                        radius = size.width * 0.85f
                    )
                )
                val continentColor = Color(0xFF22C55E)
                val p1 = Path().apply {
                    moveTo(size.width * 0.18f, size.height * 0.25f)
                    lineTo(size.width * 0.48f, size.height * 0.20f)
                    lineTo(size.width * 0.56f, size.height * 0.42f)
                    lineTo(size.width * 0.38f, size.height * 0.55f)
                    lineTo(size.width * 0.22f, size.height * 0.45f)
                    close()
                }
                val p2 = Path().apply {
                    moveTo(size.width * 0.52f, size.height * 0.48f)
                    lineTo(size.width * 0.82f, size.height * 0.40f)
                    lineTo(size.width * 0.80f, size.height * 0.72f)
                    lineTo(size.width * 0.62f, size.height * 0.82f)
                    lineTo(size.width * 0.48f, size.height * 0.66f)
                    close()
                }
                drawPath(p1, color = continentColor)
                drawPath(p2, color = continentColor)
            }
        }
    }
}

@Composable
private fun NoteThoughtPill(
    text: String,
    isPlaceholder: Boolean,
    contentDesc: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compactStyle: Boolean = false
) {
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    val pillBg = when {
        compactStyle -> if (isDark) funkyColors.surface.copy(alpha = 0.94f) else funkyColors.soft
        isPlaceholder && isDark -> funkyColors.surface.copy(alpha = 0.92f)
        isPlaceholder -> Color(0xFFF8FAFC)
        isDark -> Color(0xFF27223B)
        else -> funkyColors.surface
    }
    val borderColor = when {
        compactStyle -> funkyColors.line.copy(alpha = 0.85f)
        isPlaceholder -> funkyColors.line
        else -> StoryWatchPink.copy(alpha = 0.38f)
    }

    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable { onClick() }
            .semantics { contentDescription = contentDesc }
            .testTag(testTag),
        horizontalAlignment = if (compactStyle) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(100.dp),
            color = pillBg,
            border = BorderStroke(0.9.dp, borderColor),
            shadowElevation = if (compactStyle || isPlaceholder) 0.dp else 3.dp,
            modifier = Modifier.widthIn(max = if (compactStyle) 66.dp else 64.dp)
        ) {
            Text(
                text = text,
                fontSize = if (compactStyle) 10.5.sp else 10.sp,
                lineHeight = 12.sp,
                fontWeight = if (compactStyle || isPlaceholder) FontWeight.Bold else FontWeight.SemiBold,
                color = if (compactStyle) funkyColors.ink else if (isPlaceholder) funkyColors.mute else funkyColors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(
                    horizontal = if (compactStyle) 8.dp else 7.dp,
                    vertical = if (compactStyle) 4.dp else 3.dp
                )
            )
        }
        if (!compactStyle) {
            // Subtle thought bubble tail dots
            Row(
                modifier = Modifier.padding(start = 10.dp, top = 1.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(pillBg)
                        .border(0.6.dp, borderColor, CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(2.5.dp)
                        .clip(CircleShape)
                        .background(pillBg)
                        .border(0.5.dp, borderColor, CircleShape)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FriendNoteDetailSheet(
    item: UnifiedFriendStripItem,
    note: UserNote,
    onDismiss: () -> Unit,
    onWatchStory: () -> Unit,
    onSendMessage: () -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val remainingLabel = remember(note) {
        val exp = note.expMs
        if (exp <= 0L) null
        else {
            val diffMs = (exp - GameHubRepository.currentServerNowMs()).coerceAtLeast(0L)
            val hours = diffMs / (60L * 60L * 1000L)
            if (hours >= 1L) context.getString(R.string.note_hours_left_format, hours.toInt())
            else context.getString(R.string.note_minutes_left_format, (diffMs / (60L * 1000L)).coerceAtLeast(1L).toInt())
        }
    }

    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = funkyColors.surface,
        contentColor = funkyColors.ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.size(48.dp)) {
                    UserAvatarImage(
                        avatarUrl = item.avatarUrl,
                        contentDescription = item.displayName,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!remainingLabel.isNullOrBlank()) {
                        Text(
                            text = remainingLabel,
                            fontSize = 12.sp,
                            color = funkyColors.mute
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = funkyColors.soft,
                border = BorderStroke(1.dp, StoryWatchPink.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (note.emoji.isNotBlank()) {
                        Text(text = note.emoji, fontSize = 24.sp)
                    }
                    if (note.text.isNotBlank()) {
                        Text(
                            text = note.text,
                            fontSize = 15.sp,
                            color = funkyColors.ink,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 21.sp
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (item.hasStory) {
                    OutlinedButton(
                        onClick = onWatchStory,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, StoryWatchPink.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.note_reader_watch_story_action),
                            color = StoryWatchPink,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Button(
                    onClick = onSendMessage,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = funkyColors.mango,
                        contentColor = funkyColors.onMango
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.note_reader_message_action),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
