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
import com.example.ui.components.FunkyPlusIcon
import com.example.ui.components.UserAvatarImage
import com.example.ui.screens.home.models.FollowedFriend
import com.example.ui.theme.LocalAppDarkTheme
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.launch

private val WatchStoryPink = Color(0xFFFF3D87)
private val FoldPinkLight = Color(0xFFFFB8D7)
private val FoldPinkMid = Color(0xFFFF599A)
private val FoldPinkDeep = Color(0xFFFF1E6E)
private val FoldPinkSeenLight = Color(0xFFF9A8D4)
private val FoldPinkSeenDeep = Color(0xFFDB2777)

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
 * Circular avatar shape with an authentic top-right diagonal corner cut-off
 * so the background shows cleanly behind the folded pink dog-ear flap.
 */
private class CircularPageFoldShape(
    private val cutFraction: Float = 0.36f
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val circlePath = Path().apply {
            addOval(Rect(0f, 0f, size.width, size.height))
        }
        val foldSize = size.width * cutFraction
        val cutTriangle = Path().apply {
            moveTo(size.width - foldSize, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, foldSize)
            close()
        }
        val result = Path().apply {
            op(circlePath, cutTriangle, PathOperation.Difference)
        }
        return Outline.Generic(result)
    }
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
    currentUserCountryCode: String = ""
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Friends you follow",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.mute
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            item(key = "self_unified_tile") {
                SelfStoryNoteTile(
                    avatarUrl = currentUserAvatarUrl?.takeIf { it.isNotBlank() } ?: ownAuthor?.avatar,
                    ownAuthor = ownAuthor,
                    ownNote = ownNote,
                    isHubAvailable = isHubAvailable,
                    hasPendingOutbox = hasPendingOutbox,
                    countryCode = currentUserCountryCode,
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
                    onOpenStory = { onOpenStoryViewer(entry.uid) },
                    onOpenProfile = { onFriendClick(entry.friend) },
                    onOpenNoteDetail = { inspectedNoteItem = entry }
                )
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
    ownAuthor: StoryAuthor?,
    ownNote: UserNote?,
    isHubAvailable: Boolean,
    hasPendingOutbox: Boolean,
    countryCode: String,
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

    val addStoryCd = stringResource(R.string.cd_story_add)
    val editNoteCd = stringResource(R.string.cd_story_note_edit)
    val youLabel = stringResource(R.string.stories_you_label)

    Column(
        modifier = Modifier.width(78.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(width = 76.dp, height = 84.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            // Circular avatar (folded top-right corner when self has an active story)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(62.dp)
            ) {
                StoryCircularAvatarCore(
                    avatarUrl = avatarUrl,
                    contentDesc = youLabel,
                    hasStory = hasOwnStories,
                    hasUnseenStory = showUnseenFold,
                    foldBadgeTestTag = "story_fold_badge_self",
                    modifier = Modifier
                        .fillMaxSize()
                        .combinedClickable(
                            onClick = if (hasOwnStories) onOpenOwnStory else onOpenCreateStory,
                            onLongClick = { showLongPressMenu = true }
                        )
                        .testTag("your_story_avatar")
                )

                // Country / globe badge subtly placed on bottom-start if set, keeping bottom-end for + button
                if (countryCode.isNotBlank() && !countryCode.equals("un", ignoreCase = true)) {
                    FlagOrGlobeBadge(
                        flagCode = countryCode,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .offset(x = (-2).dp, y = 2.dp)
                    )
                }

                // Bottom-right + story badge
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 3.dp, y = 3.dp)
                        .zIndex(6f)
                        .minimumInteractiveComponentSize()
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(funkyColors.mango)
                        .border(2.dp, funkyColors.bg, CircleShape)
                        .clickable { onOpenCreateStory() }
                        .semantics { contentDescription = addStoryCd }
                        .testTag("your_story_add_badge"),
                    contentAlignment = Alignment.Center
                ) {
                    FunkyPlusIcon(
                        color = funkyColors.onMango,
                        modifier = Modifier.size(11.dp),
                        strokeWidth = 2.4f
                    )
                }
            }

            // Floating Thought-Bubble Note pill at top-left so sharing/editing a note is 1 tap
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
                onClick = onOpenNoteEditor,
                modifier = Modifier
                    .align(Alignment.TopStart)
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

        Spacer(modifier = Modifier.height(5.dp))

        Text(
            text = youLabel,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = funkyColors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        Box(
            modifier = Modifier.height(16.dp),
            contentAlignment = Alignment.Center
        ) {
            if (hasOwnStories) {
                Text(
                    text = stringResource(R.string.story_watch_label),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = WatchStoryPink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FollowedFriendStoryNoteTile(
    item: UnifiedFriendStripItem,
    isHubAvailable: Boolean,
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

    Column(
        modifier = Modifier.width(78.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(width = 76.dp, height = 84.dp),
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

            // Floating friend Note pill anchored top-left so top-right pink page-fold remains clear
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
                        onClick = onOpenNoteDetail,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .zIndex(8f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        Text(
            text = item.displayName,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = funkyColors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        Box(
            modifier = Modifier.height(16.dp),
            contentAlignment = Alignment.Center
        ) {
            if (hasStory) {
                Text(
                    text = stringResource(R.string.story_watch_label),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = WatchStoryPink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (item.hasNote) {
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

@Composable
private fun StoryCircularAvatarCore(
    avatarUrl: String?,
    contentDesc: String,
    hasStory: Boolean,
    hasUnseenStory: Boolean,
    modifier: Modifier = Modifier,
    isSpeaking: Boolean = false,
    foldBadgeTestTag: String? = null
) {
    val funkyColors = LocalFunkyColors.current
    val cutFraction = 0.36f
    val avatarShape = remember(hasStory) {
        if (hasStory) CircularPageFoldShape(cutFraction) else CircleShape
    }
    val speakingBrush = remember {
        Brush.sweepGradient(listOf(Color(0xFFBBEF1F), Color(0xFFF59E0B), Color(0xFFBBEF1F)))
    }
    val ringColor = when {
        hasUnseenStory -> WatchStoryPink.copy(alpha = 0.85f)
        hasStory -> funkyColors.line.copy(alpha = 0.9f)
        else -> funkyColors.line.copy(alpha = 0.65f)
    }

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
                        else -> Modifier.border(1.5.dp, ringColor, avatarShape)
                    }
                )
        ) {
            UserAvatarImage(
                avatarUrl = avatarUrl,
                contentDescription = contentDesc,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top-right 3D pink folded-corner ("dog-ear") flap overlay when user has an active story
        if (hasStory) {
            val topColor = if (hasUnseenStory) FoldPinkLight else FoldPinkSeenLight
            val midColor = if (hasUnseenStory) FoldPinkMid else FoldPinkSeenLight
            val tipColor = if (hasUnseenStory) FoldPinkDeep else FoldPinkSeenDeep

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(4f)
                    .then(if (foldBadgeTestTag != null) Modifier.testTag(foldBadgeTestTag) else Modifier)
            ) {
                val w = size.width
                val h = size.height
                val foldSize = w * cutFraction
                val leftX = w - foldSize
                val bottomY = foldSize

                val circleClip = Path().apply {
                    addOval(Rect(0f, 0f, w, h))
                }
                val flapPath = Path().apply {
                    moveTo(leftX, 0f)
                    lineTo(leftX, bottomY)
                    lineTo(w, bottomY)
                    close()
                }
                val shadowPath = Path().apply {
                    val sx = leftX - 2.2.dp.toPx()
                    val sy = bottomY + 2.8.dp.toPx()
                    moveTo(leftX - 1.dp.toPx(), 1.dp.toPx())
                    lineTo(sx, sy)
                    lineTo(w, bottomY + 2.8.dp.toPx())
                    lineTo(w, bottomY)
                    close()
                }

                // Cast soft underside shadow onto the circular photo beneath the folded flap
                clipPath(circleClip) {
                    drawPath(
                        path = shadowPath,
                        color = Color.Black.copy(alpha = 0.34f)
                    )
                }

                // Draw the bright pink folded corner flap with diagonal sheen gradient
                drawPath(
                    path = flapPath,
                    brush = Brush.linearGradient(
                        colors = listOf(topColor, midColor, tipColor),
                        start = Offset(w - foldSize * 0.35f, foldSize * 0.35f),
                        end = Offset(leftX, bottomY)
                    )
                )

                // Crisp specular highlight along the fold crease + subtle dark inner corner edge
                drawLine(
                    color = Color.White.copy(alpha = 0.55f),
                    start = Offset(leftX, 0.6.dp.toPx()),
                    end = Offset(w - 0.6.dp.toPx(), bottomY),
                    strokeWidth = 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawPath(
                    path = flapPath,
                    color = Color.Black.copy(alpha = 0.14f),
                    style = Stroke(width = 0.6.dp.toPx(), join = StrokeJoin.Round)
                )
            }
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
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    val pillBg = when {
        isPlaceholder && isDark -> funkyColors.surface.copy(alpha = 0.92f)
        isPlaceholder -> Color(0xFFF8FAFC)
        isDark -> Color(0xFF27223B)
        else -> funkyColors.surface
    }
    val borderColor = if (isPlaceholder) funkyColors.line else WatchStoryPink.copy(alpha = 0.38f)

    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable { onClick() }
            .semantics { contentDescription = contentDesc }
            .testTag(testTag),
        horizontalAlignment = Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(100.dp),
            color = pillBg,
            border = BorderStroke(0.9.dp, borderColor),
            shadowElevation = if (isPlaceholder) 1.dp else 3.dp,
            modifier = Modifier.widthIn(max = 64.dp)
        ) {
            Text(
                text = text,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = if (isPlaceholder) FontWeight.Bold else FontWeight.SemiBold,
                color = if (isPlaceholder) funkyColors.mute else funkyColors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }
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
                border = BorderStroke(1.dp, WatchStoryPink.copy(alpha = 0.25f)),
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
                        border = BorderStroke(1.dp, WatchStoryPink.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.note_reader_watch_story_action),
                            color = WatchStoryPink,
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
