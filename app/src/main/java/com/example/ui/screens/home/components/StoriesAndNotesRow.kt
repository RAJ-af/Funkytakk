package com.example.ui.screens.home.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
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
import com.example.hub.HubAvailability
import com.example.stories.StoryAuthor
import com.example.stories.UserNote
import com.example.ui.components.FunkyPlusIcon
import com.example.ui.theme.LocalFunkyColors

private data class StoryStripPerson(
    val uid: String,
    val name: String,
    val avatar: String?,
    val storyAuthor: StoryAuthor?,
    val note: UserNote?
)

@Composable
fun StoriesAndNotesRow(
    currentUserProfile: UserProfile,
    authors: List<StoryAuthor>,
    notes: List<UserNote>,
    hubAvailability: HubAvailability,
    onOpenStoryViewer: (authorUid: String) -> Unit,
    onOpenCreateStory: () -> Unit,
    onOpenNoteEditor: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val isHubAvailable = hubAvailability == HubAvailability.Available
    val currentUid = currentUserProfile.uid

    val ownAuthor = remember(authors, currentUid) {
        authors.firstOrNull { it.uid == currentUid }
    }
    val ownNote = remember(notes, currentUid) {
        notes.firstOrNull { it.uid == currentUid }
    }

    // Build ordered followed items: unseen stories -> seen stories -> note-only friends
    val followedEntries = remember(authors, notes, currentUid) {
        val notesByUid = notes.filter { it.uid != currentUid }.associateBy { it.uid }
        val authorsByUid = authors.filter { it.uid != currentUid }.associateBy { it.uid }
        val allUids = (authorsByUid.keys + notesByUid.keys).toList()

        allUids.map { uid ->
            val sa = authorsByUid[uid]
            val nt = notesByUid[uid]
            StoryStripPerson(
                uid = uid,
                name = sa?.name ?: nt?.name ?: "Friend",
                avatar = sa?.avatar ?: nt?.avatar,
                storyAuthor = sa,
                note = nt
            )
        }.sortedWith(
            compareBy<StoryStripPerson> { it.storyAuthor == null }
                .thenBy { it.storyAuthor?.allSeen ?: true }
                .thenByDescending { maxOf(it.storyAuthor?.latestMs ?: 0L, it.note?.tsMs ?: 0L) }
        )
    }

    val activeRingBrush = remember(funkyColors.mango, funkyColors.secondaryAccent) {
        Brush.sweepGradient(
            listOf(
                funkyColors.mango,
                funkyColors.secondaryAccent,
                Color(0xFFEC4899),
                funkyColors.mango
            )
        )
    }

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 4.dp)
            .testTag("stories_notes_row"),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        // 1. Self ("Your story" + Note speech bubble)
        item(key = "self_story_tile") {
            val hasOwnStories = ownAuthor != null && ownAuthor.items.isNotEmpty()
            val ringBorderBrush: Brush? = when {
                !isHubAvailable -> null
                hasOwnStories && !ownAuthor!!.allSeen -> activeRingBrush
                else -> null
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(74.dp)
            ) {
                // Note speech bubble above avatar
                NoteSpeechBubble(
                    note = ownNote,
                    placeholder = if (isHubAvailable) stringResource(R.string.stories_add_note_prompt)
                    else stringResource(R.string.stories_back_soon),
                    enabled = isHubAvailable,
                    isSelf = true,
                    onClick = { if (isHubAvailable) onOpenNoteEditor() }
                )

                Spacer(modifier = Modifier.height(4.dp))

                Box(modifier = Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    val avatarShape = CircleShape
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .clip(avatarShape)
                            .then(
                                when {
                                    ringBorderBrush != null -> Modifier.border(2.5.dp, ringBorderBrush, avatarShape)
                                    hasOwnStories -> Modifier.border(1.8.dp, funkyColors.line, avatarShape)
                                    else -> Modifier.border(1.dp, funkyColors.line, avatarShape)
                                }
                            )
                            .padding(3.5.dp)
                            .clip(avatarShape)
                            .background(funkyColors.soft)
                            .clickable(enabled = hasOwnStories || isHubAvailable) {
                                if (hasOwnStories) {
                                    onOpenStoryViewer(currentUid)
                                } else if (isHubAvailable) {
                                    onOpenCreateStory()
                                }
                            }
                            .testTag("your_story_avatar"),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = currentUserProfile.avatar ?: ownAuthor?.avatar,
                            contentDescription = stringResource(R.string.stories_your_story),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(avatarShape)
                        )
                    }

                    // + badge on bottom-right
                    val addStoryCd = stringResource(R.string.cd_story_add)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (isHubAvailable) funkyColors.mango else funkyColors.soft)
                            .border(2.dp, funkyColors.surface, CircleShape)
                            .clickable(enabled = isHubAvailable) { onOpenCreateStory() }
                            .semantics { contentDescription = addStoryCd }
                            .testTag("your_story_add_badge"),
                        contentAlignment = Alignment.Center
                    ) {
                        FunkyPlusIcon(
                            color = if (isHubAvailable) funkyColors.onMango else funkyColors.mute,
                            modifier = Modifier.size(11.dp),
                            strokeWidth = 2.4f
                        )
                    }
                }

                Spacer(modifier = Modifier.height(5.dp))

                Text(
                    text = if (!isHubAvailable && !hasOwnStories) stringResource(R.string.stories_back_soon)
                    else stringResource(R.string.stories_your_story),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isHubAvailable || hasOwnStories) funkyColors.ink else funkyColors.mute,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }

        // 2. Followed authors & notes
        items(followedEntries, key = { it.uid }) { person ->
            val sa = person.storyAuthor
            val hasStories = sa != null && sa.items.isNotEmpty()
            val showUnseenGradient = hasStories && isHubAvailable && !sa!!.allSeen

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(74.dp)
            ) {
                if (person.note != null) {
                    NoteSpeechBubble(
                        note = person.note,
                        placeholder = null,
                        enabled = false,
                        isSelf = false,
                        onClick = {}
                    )
                } else {
                    Spacer(modifier = Modifier.height(34.dp))
                }

                Spacer(modifier = Modifier.height(4.dp))

                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .then(
                            when {
                                showUnseenGradient -> Modifier.border(2.5.dp, activeRingBrush, CircleShape)
                                hasStories -> Modifier.border(1.8.dp, funkyColors.line, CircleShape)
                                else -> Modifier.border(1.dp, funkyColors.line.copy(alpha = 0.6f), CircleShape)
                            }
                        )
                        .padding(3.5.dp)
                        .clip(CircleShape)
                        .background(funkyColors.soft)
                        .clickable(enabled = hasStories) {
                            if (hasStories) onOpenStoryViewer(person.uid)
                        }
                        .testTag("story_avatar_${person.uid}"),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = person.avatar,
                        contentDescription = person.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                }

                Spacer(modifier = Modifier.height(5.dp))

                Text(
                    text = person.name,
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

@Composable
private fun NoteSpeechBubble(
    note: UserNote?,
    placeholder: String?,
    enabled: Boolean,
    isSelf: Boolean,
    onClick: () -> Unit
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
    if (display.isBlank()) {
        Spacer(modifier = Modifier.height(34.dp))
        return
    }

    val cdEdit = stringResource(R.string.cd_story_note_edit)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (note != null) funkyColors.surface else funkyColors.soft.copy(alpha = 0.9f),
            border = BorderStroke(
                width = 0.8.dp,
                color = if (note != null) funkyColors.line else funkyColors.line.copy(alpha = 0.7f)
            ),
            shadowElevation = if (note != null) 2.dp else 0.dp,
            modifier = Modifier
                .widthIn(min = 52.dp, max = 78.dp)
                .heightIn(min = 28.dp)
                .clip(RoundedCornerShape(12.dp))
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
                fontWeight = if (note != null) FontWeight.SemiBold else FontWeight.Normal,
                color = if (note != null) funkyColors.ink else funkyColors.mute,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
            )
        }
        // Subtle speech-bubble tail dot
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(if (note != null) funkyColors.surface else funkyColors.soft)
                .border(0.6.dp, funkyColors.line.copy(alpha = 0.7f), CircleShape)
        )
    }
}
