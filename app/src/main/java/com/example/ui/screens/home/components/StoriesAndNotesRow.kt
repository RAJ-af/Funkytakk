package com.example.ui.screens.home.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.UserProfile
import com.example.hub.GameHubRepository
import com.example.hub.HubAvailability
import com.example.stories.STORY_GRADIENT_PRESETS
import com.example.stories.StoriesNotesRepository
import com.example.stories.StoryAuthor
import com.example.stories.StoryItem
import com.example.stories.UserNote
import com.example.ui.components.FunkyPlusIcon
import com.example.ui.components.UserAvatarImage
import com.example.ui.screens.home.models.FollowedFriend
import com.example.ui.theme.LocalAppDarkTheme
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.launch

private data class UnifiedFriendStripItem(
    val uid: String,
    val avatarUrl: String?,
    val friend: FollowedFriend,
    val storyAuthor: StoryAuthor?
) {
    val hasStory: Boolean get() = storyAuthor != null && storyAuthor.items.isNotEmpty()
    val hasUnseenStory: Boolean get() = hasStory && storyAuthor?.allSeen == false
}

/**
 * Unified Instagram-inspired "Friends you follow" strip used on BOTH Home & Messages tabs:
 * - Index 0: Self profile (always visible even when following 0 users). Square card if self has active
 *   stories, circular DP if not, with + badge to add a story & long-press menu for story/note actions.
 * - Followed users WITH active stories (online or offline): Rounded-square story card with story preview,
 *   small circular DP overlay, and a green (online) or grey (offline) status dot at the top-right corner.
 * - Followed users WITHOUT active stories who are ONLINE: Clean circular DP (no dot, no name).
 * - Offline followed users without stories are omitted, and no names are rendered under any tile.
 */
@OptIn(ExperimentalFoundationApi::class)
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
    rowTestTag: String = "active_friends_row"
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    val isHubAvailable = hubAvailability == HubAvailability.Available
    val hasPendingOutbox by StoriesNotesRepository.hasPendingOutbox.collectAsState()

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

    val visibleFollowedItems = remember(activeFriendsList, authors, currentUserId) {
        val authorsByUid = authors
            .filter { it.uid.isNotBlank() && it.uid != currentUserId && it.items.isNotEmpty() }
            .associateBy { it.uid }

        activeFriendsList
            .filter { it.id.isNotBlank() && it.id != currentUserId }
            .distinctBy { it.id }
            .mapNotNull { friend ->
                val sa = authorsByUid[friend.id]
                val hasStory = sa != null && sa.items.isNotEmpty()
                if (!hasStory && !friend.isOnline) {
                    null
                } else {
                    UnifiedFriendStripItem(
                        uid = friend.id,
                        avatarUrl = friend.avatarUrl.ifBlank { sa?.avatar.orEmpty() }.ifBlank { null },
                        friend = friend,
                        storyAuthor = sa
                    )
                }
            }
            .sortedWith(
                compareByDescending<UnifiedFriendStripItem> { it.hasUnseenStory }
                    .thenByDescending { it.hasStory }
                    .thenByDescending { it.friend.isOnline }
                    .thenByDescending { it.storyAuthor?.latestMs ?: 0L }
            )
    }

    val unseenRingBrush = remember {
        Brush.sweepGradient(
            listOf(
                Color(0xFFBBEF1F),
                Color(0xFFFF8A00),
                Color(0xFFFFB627),
                Color(0xFFBBEF1F)
            )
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
                .padding(bottom = 10.dp),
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
                        modifier = Modifier.testTag("messages_quick_post_note_chip")
                    ) {
                        Text(
                            text = if (ownNote != null) "Edit Note" else stringResource(R.string.story_add_note_chip),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.ink,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item(key = "self_unified_tile") {
                SelfUnifiedTile(
                    avatarUrl = currentUserAvatarUrl?.takeIf { it.isNotBlank() } ?: ownAuthor?.avatar,
                    ownAuthor = ownAuthor,
                    ownNote = ownNote,
                    isHubAvailable = isHubAvailable,
                    hasPendingOutbox = hasPendingOutbox,
                    unseenRingBrush = unseenRingBrush,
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
                if (entry.hasStory && entry.storyAuthor != null) {
                    FollowedStorySquareTile(
                        avatarUrl = entry.avatarUrl,
                        author = entry.storyAuthor,
                        isOnline = entry.friend.isOnline,
                        isHubAvailable = isHubAvailable,
                        unseenRingBrush = unseenRingBrush,
                        onOpenStory = { onOpenStoryViewer(entry.uid) },
                        onOpenProfile = { onFriendClick(entry.friend) }
                    )
                } else {
                    FollowedOnlineCircleTile(
                        avatarUrl = entry.avatarUrl,
                        isSpeaking = entry.friend.isSpeaking,
                        contentDesc = entry.friend.name,
                        uid = entry.uid,
                        onClick = { onFriendClick(entry.friend) }
                    )
                }
            }
        }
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
        rowTestTag = "active_friends_row"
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
private fun SelfUnifiedTile(
    avatarUrl: String?,
    ownAuthor: StoryAuthor?,
    ownNote: UserNote?,
    isHubAvailable: Boolean,
    hasPendingOutbox: Boolean,
    unseenRingBrush: Brush,
    onOpenOwnStory: () -> Unit,
    onOpenCreateStory: () -> Unit,
    onOpenNoteEditor: () -> Unit,
    onDeleteNote: () -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val ownItems = ownAuthor?.items.orEmpty()
    val hasOwnStories = ownItems.isNotEmpty()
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
    val youCd = stringResource(R.string.stories_you_label)

    Box(
        modifier = Modifier
            .size(width = if (hasOwnStories) 66.dp else 64.dp, height = 74.dp),
        contentAlignment = Alignment.Center
    ) {
        if (hasOwnStories) {
            val latestStory = ownItems.last()
            val showUnseen = (isHubAvailable || hasPendingOutbox) && !ownAuthor!!.allSeen
            val cardShape = RoundedCornerShape(18.dp)

            Box(
                modifier = Modifier
                    .size(width = 64.dp, height = 74.dp)
                    .clip(cardShape)
                    .then(
                        if (showUnseen) Modifier.border(2.2.dp, unseenRingBrush, cardShape)
                        else Modifier.border(1.3.dp, funkyColors.line, cardShape)
                    )
                    .padding(2.5.dp)
                    .clip(RoundedCornerShape(15.5.dp))
                    .background(funkyColors.soft)
                    .combinedClickable(
                        onClick = onOpenOwnStory,
                        onLongClick = { showLongPressMenu = true }
                    )
                    .testTag("your_story_avatar")
            ) {
                StoryCardPreview(
                    item = latestStory,
                    fallbackAvatar = avatarUrl,
                    contentDesc = youCd
                )

                // Small circular own DP anchored at bottom-center
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 5.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(funkyColors.surface)
                        .border(1.6.dp, funkyColors.surface, CircleShape)
                        .clip(CircleShape)
                ) {
                    UserAvatarImage(
                        avatarUrl = avatarUrl,
                        contentDescription = youCd,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(funkyColors.soft)
                    .border(1.4.dp, funkyColors.line, CircleShape)
                    .combinedClickable(
                        onClick = onOpenCreateStory,
                        onLongClick = { showLongPressMenu = true }
                    )
                    .testTag("your_story_avatar"),
                contentAlignment = Alignment.Center
            ) {
                UserAvatarImage(
                    avatarUrl = avatarUrl,
                    contentDescription = youCd,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Bottom-right + story badge (always present & clickable)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 1.dp, y = (-2).dp)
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FollowedStorySquareTile(
    avatarUrl: String?,
    author: StoryAuthor,
    isOnline: Boolean,
    isHubAvailable: Boolean,
    unseenRingBrush: Brush,
    onOpenStory: () -> Unit,
    onOpenProfile: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val latestStory = author.items.last()
    val showUnseen = isHubAvailable && !author.allSeen
    val cardShape = RoundedCornerShape(18.dp)
    val dotColor = if (isOnline) Color(0xFF22C55E) else Color(0xFF94A3B8)

    Box(
        modifier = Modifier.size(width = 66.dp, height = 74.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 64.dp, height = 74.dp)
                .clip(cardShape)
                .then(
                    if (showUnseen) Modifier.border(2.2.dp, unseenRingBrush, cardShape)
                    else Modifier.border(1.3.dp, funkyColors.line, cardShape)
                )
                .padding(2.5.dp)
                .clip(RoundedCornerShape(15.5.dp))
                .background(funkyColors.soft)
                .combinedClickable(
                    onClick = onOpenStory,
                    onLongClick = onOpenProfile
                )
                .testTag("story_avatar_${author.uid}")
        ) {
            StoryCardPreview(
                item = latestStory,
                fallbackAvatar = avatarUrl,
                contentDesc = author.name
            )

            // Small circular DP overlaid inside the bottom of the square story card
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(funkyColors.surface)
                    .border(1.6.dp, funkyColors.surface, CircleShape)
                    .clip(CircleShape)
            ) {
                UserAvatarImage(
                    avatarUrl = avatarUrl,
                    contentDescription = author.name,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Top-right presence dot strictly on story square tiles (green = online, grey = offline)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 1.dp, y = (-1).dp)
                .size(13.dp)
                .clip(CircleShape)
                .background(dotColor)
                .border(2.dp, funkyColors.bg, CircleShape)
                .testTag("story_presence_dot_${author.uid}")
        )
    }
}

@Composable
private fun FollowedOnlineCircleTile(
    avatarUrl: String?,
    isSpeaking: Boolean,
    contentDesc: String,
    uid: String,
    onClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val borderBrush = if (isSpeaking) {
        Brush.sweepGradient(listOf(Color(0xFFBBEF1F), Color(0xFFF59E0B), Color(0xFFBBEF1F)))
    } else null

    Box(
        modifier = Modifier
            .size(62.dp)
            .clip(CircleShape)
            .then(
                if (borderBrush != null) Modifier.border(2.dp, borderBrush, CircleShape)
                else Modifier.border(1.2.dp, funkyColors.line.copy(alpha = 0.72f), CircleShape)
            )
            .padding(if (isSpeaking) 2.5.dp else 1.5.dp)
            .clip(CircleShape)
            .background(funkyColors.soft)
            .clickable { onClick() }
            .testTag("followed_online_circle_$uid"),
        contentAlignment = Alignment.Center
    ) {
        UserAvatarImage(
            avatarUrl = avatarUrl,
            contentDescription = contentDesc,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun StoryCardPreview(
    item: StoryItem,
    fallbackAvatar: String?,
    contentDesc: String
) {
    if (item.type.equals("text", ignoreCase = true)) {
        val pair = STORY_GRADIENT_PRESETS.getOrElse(item.bg) { STORY_GRADIENT_PRESETS.first() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(pair.first, pair.second))),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = item.text.orEmpty(),
                fontSize = 9.5.sp,
                lineHeight = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
            )
        }
    } else {
        val modelUrl = item.url?.takeIf { it.isNotBlank() } ?: fallbackAvatar
        Box(modifier = Modifier.fillMaxSize()) {
            if (!modelUrl.isNullOrBlank()) {
                AsyncImage(
                    model = modelUrl,
                    contentDescription = contentDesc,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF1E293B), Color(0xFF0F172A))
                            )
                        )
                )
            }
            // Subtle bottom gradient so the small DP stands out crisply
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))
                        )
                    )
            )
        }
    }
}
