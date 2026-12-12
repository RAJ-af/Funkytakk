package com.example.ui.screens.home.components

import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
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
import com.example.stories.StoriesNotesRepository
import com.example.stories.StoryAuthor
import com.example.stories.UserNote
import com.example.ui.components.FunJokeDialog
import com.example.ui.components.FunkyPlusIcon
import com.example.ui.components.FunkySmileyIcon
import com.example.ui.components.PresenceAvatar
import com.example.ui.screens.home.models.FollowedFriend
import com.example.ui.screens.home.models.GoldDark
import com.example.ui.theme.LocalAppDarkTheme
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.launch

private data class MergedFriendTrayItem(
    val uid: String,
    val name: String,
    val avatar: String?,
    val friend: FollowedFriend?,
    val storyAuthor: StoryAuthor?,
    val note: UserNote?
)

/**
 * Unified Instagram-inspired "Friends" horizontal strip on Home:
 * merges Self ("You" + Note bubble + + story badge + long-press options),
 * "Fun Jokes" quick trigger, and Followed Friends (Stories ring + Note bubble + live online status).
 */
@OptIn(ExperimentalFoundationApi::class)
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    val isHubAvailable = hubAvailability == HubAvailability.Available
    val hasPendingOutbox by StoriesNotesRepository.hasPendingOutbox.collectAsState()
    val currentUid = currentUserProfile.uid
    var showJokeDialog by remember { mutableStateOf(false) }

    if (showJokeDialog) {
        FunJokeDialog(onDismiss = { showJokeDialog = false })
    }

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

    val ownAuthor = remember(authors, currentUid) {
        authors.firstOrNull { it.uid == currentUid }
    }
    val ownNote = remember(notes, currentUid) {
        notes.firstOrNull { it.uid == currentUid }
    }

    val onlineCount = remember(activeFriendsList) { activeFriendsList.count { it.isOnline } }

    val mergedFriends = remember(activeFriendsList, authors, notes, currentUid) {
        val friendByUid = activeFriendsList.filter { it.id.isNotBlank() }.associateBy { it.id }
        val authorsByUid = authors.filter { it.uid != currentUid }.associateBy { it.uid }
        val notesByUid = notes.filter { it.uid != currentUid }.associateBy { it.uid }
        val orderedUids = linkedSetOf<String>().apply {
            activeFriendsList.forEach { if (it.id.isNotBlank() && it.id != currentUid) add(it.id) }
            authorsByUid.keys.forEach { add(it) }
            notesByUid.keys.forEach { add(it) }
        }
        orderedUids.map { uid ->
            val fr = friendByUid[uid]
            val sa = authorsByUid[uid]
            val nt = notesByUid[uid]
            MergedFriendTrayItem(
                uid = uid,
                name = fr?.name ?: sa?.name ?: nt?.name ?: "Friend",
                avatar = fr?.avatarUrl ?: sa?.avatar ?: nt?.avatar,
                friend = fr,
                storyAuthor = sa,
                note = nt
            )
        }.sortedWith(
            compareByDescending<MergedFriendTrayItem> { it.friend?.isOnline == true }
                .thenBy { it.storyAuthor == null }
                .thenBy { it.storyAuthor?.allSeen ?: true }
                .thenByDescending { maxOf(it.storyAuthor?.latestMs ?: 0L, it.note?.tsMs ?: 0L) }
        )
    }

    val storyRingBrush = remember {
        Brush.sweepGradient(
            listOf(
                Color(0xFFBBEF1F),
                Color(0xFFFF7A00),
                Color(0xFFFFB627),
                Color(0xFFBBEF1F)
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 6.dp)
            .testTag("stories_notes_row")
    ) {
        // Unified "Friends" section header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.friends_section_title),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.ink
            )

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
            } else if (activeFriendsList.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .background(funkyColors.soft, RoundedCornerShape(100.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.friends_all_offline),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = funkyColors.mute
                    )
                }
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            // 1. Self ("You" + Instagram floating Note bubble + long-press menu)
            item(key = "self_story_tile") {
                SelfStoryNoteTile(
                    avatarUrl = currentUserProfile.avatar ?: ownAuthor?.avatar,
                    ownAuthor = ownAuthor,
                    ownNote = ownNote,
                    isHubAvailable = isHubAvailable,
                    hasPendingOutbox = hasPendingOutbox,
                    storyRingBrush = storyRingBrush,
                    onOpenOwnStory = { onOpenStoryViewer(currentUid) },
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

            // 2. Fun Jokes quick tile (aligned cleanly on the same avatar baseline)
            item(key = "fun_jokes_tile") {
                FunJokesTrayTile(onClick = { showJokeDialog = true })
            }

            // 3. Followed friends (Stories + Notes + Live presence)
            items(mergedFriends, key = { it.uid }) { entry ->
                val sa = entry.storyAuthor
                val fr = entry.friend
                val hasStories = sa != null && sa.items.isNotEmpty()
                val showUnseenGradient = hasStories && isHubAvailable && !sa!!.allSeen

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(74.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        val ringModifier = when {
                            showUnseenGradient -> Modifier.border(2.5.dp, storyRingBrush, CircleShape)
                            hasStories -> Modifier.border(1.8.dp, funkyColors.line, CircleShape)
                            else -> Modifier.border(1.dp, funkyColors.line.copy(alpha = 0.65f), CircleShape)
                        }

                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .align(Alignment.BottomCenter)
                                .clip(CircleShape)
                                .then(ringModifier)
                                .padding(3.dp)
                                .clip(CircleShape)
                                .background(funkyColors.soft)
                                .combinedClickable(
                                    enabled = hasStories || (fr != null && fr.id.isNotBlank()),
                                    onClick = {
                                        if (hasStories) {
                                            onOpenStoryViewer(entry.uid)
                                        } else if (fr != null && fr.id.isNotBlank()) {
                                            onFriendClick(fr)
                                        }
                                    },
                                    onLongClick = {
                                        if (fr != null && fr.id.isNotBlank()) {
                                            onFriendClick(fr)
                                        }
                                    }
                                )
                                .testTag("story_avatar_${entry.uid}"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (fr != null) {
                                PresenceAvatar(
                                    avatarUrl = entry.avatar,
                                    size = 58.dp,
                                    isSpeaking = fr.isSpeaking,
                                    isOnline = fr.isOnline,
                                    countryCode = fr.flagCode,
                                    showFlagBadge = true,
                                    userId = entry.uid,
                                    enableFrameAnimation = false
                                )
                            } else {
                                AsyncImage(
                                    model = entry.avatar,
                                    contentDescription = entry.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                )
                            }
                        }

                        if (entry.note != null) {
                            InstagramThoughtBubble(
                                note = entry.note,
                                placeholder = null,
                                isSelf = false,
                                enabled = false,
                                onClick = {},
                                modifier = Modifier.align(Alignment.TopCenter)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    if (fr != null && entry.uid.isNotBlank()) {
                        com.example.store.DecoratedUserName(
                            userId = entry.uid,
                            name = entry.name,
                            fontSize = 11.5.sp,
                            fontWeight = if (showUnseenGradient || fr.isOnline) FontWeight.Bold else FontWeight.Medium,
                            defaultColor = if (fr.isOnline || hasStories) funkyColors.ink else funkyColors.mute
                        )
                    } else {
                        Text(
                            text = entry.name,
                            fontSize = 11.5.sp,
                            fontWeight = if (showUnseenGradient) FontWeight.Bold else FontWeight.Medium,
                            color = funkyColors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (fr?.isOnline == true) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            if (fr.isSpeaking) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_mic),
                                    contentDescription = null,
                                    tint = GoldDark,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                            Text(
                                text = if (fr.isSpeaking) "Speaking" else "Online",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (fr.isSpeaking) GoldDark else if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Instagram-inspired Notes & Stories tray for the Messages tab,
 * powered strictly by live StoriesNotesRepository data.
 */
@Composable
fun MessagesNotesStoriesStrip(
    currentUserId: String,
    currentUserAvatarUrl: String,
    authors: List<StoryAuthor>,
    notes: List<UserNote>,
    hubAvailability: HubAvailability,
    onOpenStoryViewer: (authorUid: String) -> Unit,
    onOpenCreateStory: () -> Unit,
    onOpenNoteEditor: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val funkyColors = LocalFunkyColors.current
    val isHubAvailable = hubAvailability == HubAvailability.Available
    val hasPendingOutbox by StoriesNotesRepository.hasPendingOutbox.collectAsState()

    val ownAuthor = remember(authors, currentUserId) {
        authors.firstOrNull { it.uid == currentUserId }
    }
    val ownNote = remember(notes, currentUserId) {
        notes.firstOrNull { it.uid == currentUserId }
    }

    val friendItems = remember(authors, notes, currentUserId) {
        val authorsByUid = authors.filter { it.uid != currentUserId }.associateBy { it.uid }
        val notesByUid = notes.filter { it.uid != currentUserId }.associateBy { it.uid }
        (authorsByUid.keys + notesByUid.keys).map { uid ->
            val sa = authorsByUid[uid]
            val nt = notesByUid[uid]
            MergedFriendTrayItem(
                uid = uid,
                name = sa?.name ?: nt?.name ?: "Friend",
                avatar = sa?.avatar ?: nt?.avatar,
                friend = null,
                storyAuthor = sa,
                note = nt
            )
        }.sortedWith(
            compareBy<MergedFriendTrayItem> { it.storyAuthor == null }
                .thenBy { it.storyAuthor?.allSeen ?: true }
                .thenByDescending { maxOf(it.storyAuthor?.latestMs ?: 0L, it.note?.tsMs ?: 0L) }
        )
    }

    val storyRingBrush = remember {
        Brush.sweepGradient(
            listOf(
                Color(0xFFBBEF1F),
                Color(0xFFFF7A00),
                Color(0xFFFFB627),
                Color(0xFFBBEF1F)
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp)
            .testTag("messages_notes_stories_strip")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.story_messages_notes_title),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.ink
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = onOpenNoteEditor,
                    shape = RoundedCornerShape(100.dp),
                    color = funkyColors.glassSurfaceColor(),
                    border = BorderStroke(0.8.dp, funkyColors.line),
                    modifier = Modifier.testTag("messages_quick_post_note_chip")
                ) {
                    Text(
                        text = stringResource(R.string.story_add_note_chip),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = funkyColors.ink,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    onClick = onOpenCreateStory,
                    shape = RoundedCornerShape(100.dp),
                    color = funkyColors.glassSurfaceColor(),
                    border = BorderStroke(0.8.dp, funkyColors.line),
                    modifier = Modifier.testTag("messages_quick_post_story_chip")
                ) {
                    Text(
                        text = stringResource(R.string.story_add_story_chip),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = funkyColors.inkAccent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            item(key = "messages_self_note_story") {
                SelfStoryNoteTile(
                    avatarUrl = currentUserAvatarUrl.ifBlank { ownAuthor?.avatar },
                    ownAuthor = ownAuthor,
                    ownNote = ownNote,
                    isHubAvailable = isHubAvailable,
                    hasPendingOutbox = hasPendingOutbox,
                    storyRingBrush = storyRingBrush,
                    onOpenOwnStory = { onOpenStoryViewer(currentUserId) },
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

            items(friendItems, key = { it.uid }) { entry ->
                val sa = entry.storyAuthor
                val hasStories = sa != null && sa.items.isNotEmpty()
                val showUnseenGradient = hasStories && isHubAvailable && !sa!!.allSeen

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(74.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .align(Alignment.BottomCenter)
                                .clip(CircleShape)
                                .then(
                                    when {
                                        showUnseenGradient -> Modifier.border(2.5.dp, storyRingBrush, CircleShape)
                                        hasStories -> Modifier.border(1.8.dp, funkyColors.line, CircleShape)
                                        else -> Modifier.border(1.dp, funkyColors.line.copy(alpha = 0.6f), CircleShape)
                                    }
                                )
                                .padding(3.5.dp)
                                .clip(CircleShape)
                                .background(funkyColors.soft)
                                .clickable(enabled = hasStories) {
                                    if (hasStories) onOpenStoryViewer(entry.uid)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = entry.avatar,
                                contentDescription = entry.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        }

                        if (entry.note != null) {
                            InstagramThoughtBubble(
                                note = entry.note,
                                placeholder = null,
                                isSelf = false,
                                enabled = false,
                                onClick = {},
                                modifier = Modifier.align(Alignment.TopCenter)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = entry.name,
                        fontSize = 11.5.sp,
                        fontWeight = if (showUnseenGradient) FontWeight.Bold else FontWeight.Medium,
                        color = funkyColors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SelfStoryNoteTile(
    avatarUrl: String?,
    ownAuthor: StoryAuthor?,
    ownNote: UserNote?,
    isHubAvailable: Boolean,
    hasPendingOutbox: Boolean,
    storyRingBrush: Brush,
    onOpenOwnStory: () -> Unit,
    onOpenCreateStory: () -> Unit,
    onOpenNoteEditor: () -> Unit,
    onDeleteNote: () -> Unit
) {
    val context = LocalContext.current
    val funkyColors = LocalFunkyColors.current
    val hasOwnStories = ownAuthor != null && ownAuthor.items.isNotEmpty()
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

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(if (hasPendingOutbox) 86.dp else 74.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .align(Alignment.BottomCenter),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .then(
                            when {
                                hasOwnStories && (isHubAvailable || hasPendingOutbox) && !ownAuthor!!.allSeen ->
                                    Modifier.border(2.5.dp, storyRingBrush, CircleShape)
                                hasOwnStories ->
                                    Modifier.border(1.8.dp, funkyColors.line, CircleShape)
                                else ->
                                    Modifier.border(1.dp, funkyColors.line, CircleShape)
                            }
                        )
                        .padding(3.5.dp)
                        .clip(CircleShape)
                        .background(funkyColors.soft)
                        .combinedClickable(
                            enabled = true,
                            onClick = {
                                if (hasOwnStories) onOpenOwnStory() else onOpenNoteEditor()
                            },
                            onLongClick = {
                                showLongPressMenu = true
                            }
                        )
                        .testTag("your_story_avatar"),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = stringResource(R.string.stories_you_label),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                }

                // Bottom-right + story badge (ALWAYS clickable)
                val addStoryCd = stringResource(R.string.cd_story_add)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(funkyColors.mango)
                        .border(2.dp, funkyColors.surface, CircleShape)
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

            InstagramThoughtBubble(
                note = ownNote,
                placeholder = stringResource(R.string.story_note_prompt_short),
                isSelf = true,
                enabled = true,
                onClick = onOpenNoteEditor,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = stringResource(R.string.stories_you_label),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = funkyColors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        if (hasPendingOutbox) {
            Spacer(modifier = Modifier.height(2.dp))
            Surface(
                shape = RoundedCornerShape(100.dp),
                color = funkyColors.mango.copy(alpha = 0.16f),
                border = BorderStroke(0.6.dp, funkyColors.mango.copy(alpha = 0.45f)),
                modifier = Modifier.testTag("your_story_pending_chip")
            ) {
                Text(
                    text = stringResource(R.string.outbox_will_post_when_connected),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = funkyColors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                )
            }
        }
    }
}

@Composable
private fun FunJokesTrayTile(onClick: () -> Unit) {
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    val isModern = com.example.ui.theme.LocalUiExperiments.current.useModernHome
    val infiniteTransition = rememberInfiniteTransition(label = "joke_shimmer")
    val shimmerScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "jokePulse"
    )

    val ringBrush = if (isModern || funkyColors.isMinimalGradient) {
        Brush.sweepGradient(listOf(funkyColors.mango, funkyColors.secondaryAccent, funkyColors.mango))
    } else {
        Brush.sweepGradient(
            listOf(Color(0xFFFFB627), Color(0xFFFB923C), Color(0xFFF43F5E), Color(0xFF8B5CF6), Color(0xFFFFB627))
        )
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable { onClick() }
            .width(74.dp)
            .testTag("fun_jokes_tray_tile")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .align(Alignment.BottomCenter),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .scale(shimmerScale)
                        .clip(CircleShape)
                        .background(ringBrush)
                        .padding(2.5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(if (isDark || isModern || funkyColors.isMinimalGradient) funkyColors.soft else Color(0xFFFFFBEB)),
                        contentAlignment = Alignment.Center
                    ) {
                        FunkySmileyIcon(
                            color = funkyColors.mango,
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.0f
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(funkyColors.accentBrush())
                        .border(1.5.dp, funkyColors.surface, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_sparkle),
                        contentDescription = stringResource(R.string.fun_jokes_title),
                        tint = funkyColors.onMango,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.fun_jokes_title),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = funkyColors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = stringResource(R.string.fun_jokes_subtitle),
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isDark || isModern || funkyColors.isMinimalGradient) funkyColors.mango else Color(0xFFD97706),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun InstagramThoughtBubble(
    note: UserNote?,
    placeholder: String?,
    isSelf: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    val display = when {
        note != null -> buildString {
            if (note.text.isNotBlank()) append(note.text.trim())
            if (note.emoji.isNotBlank()) {
                if (isNotEmpty()) append(' ')
                append(note.emoji.trim())
            }
        }
        placeholder != null -> placeholder
        else -> ""
    }
    if (display.isBlank()) return

    val bubbleBg = if (note != null) funkyColors.surface else funkyColors.soft.copy(alpha = 0.94f)
    val bubbleBorder = if (note != null) funkyColors.line else funkyColors.line.copy(alpha = 0.7f)
    val cdEdit = stringResource(R.string.cd_story_note_edit)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = bubbleBg,
            border = BorderStroke(0.8.dp, bubbleBorder),
            shadowElevation = if (note != null) 3.dp else 0.dp,
            modifier = Modifier
                .widthIn(min = 50.dp, max = 76.dp)
                .clip(RoundedCornerShape(14.dp))
                .then(
                    if (isSelf && enabled) {
                        Modifier
                            .clickable { onClick() }
                            .semantics { contentDescription = cdEdit }
                            .testTag("your_note_bubble")
                    } else Modifier
                )
        ) {
            Text(
                text = display,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = if (note != null) FontWeight.SemiBold else FontWeight.Medium,
                color = if (note != null) funkyColors.ink else funkyColors.mute,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
            )
        }
        Row(
            modifier = Modifier.offset(x = (-10).dp, y = (-1).dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(bubbleBg)
                    .border(0.6.dp, bubbleBorder, CircleShape)
            )
            Box(
                modifier = Modifier
                    .offset(y = 3.dp)
                    .size(3.5.dp)
                    .clip(CircleShape)
                    .background(bubbleBg)
                    .border(0.5.dp, bubbleBorder, CircleShape)
            )
        }
    }
}
