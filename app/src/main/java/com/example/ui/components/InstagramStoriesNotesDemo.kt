package com.example.ui.components

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.contrastInkFor
import kotlinx.coroutines.delay

@Immutable
data class DemoStorySlide(
    val id: String,
    val gradientIndex: Int,
    val caption: String,
    val stickerEmoji: String,
    val createdAtLabel: String
)

@Immutable
data class DemoUserNoteAndStory(
    val id: String,
    val displayName: String,
    val avatarUrl: String,
    val countryCode: String,
    val noteText: String? = null,
    val musicTag: String? = null,
    val stories: List<DemoStorySlide> = emptyList(),
    val isViewed: Boolean = false,
    val isSelf: Boolean = false
)

val storyDemoGradientPalettes: List<List<Color>> = listOf(
    listOf(Color(0xFF1A0933), Color(0xFFFF0055), Color(0xFFBBEF1F)),
    listOf(Color(0xFF833AB4), Color(0xFFFD1D1D), Color(0xFFFCB045)),
    listOf(Color(0xFF0F172A), Color(0xFF1D4ED8), Color(0xFF06B6D4)),
    listOf(Color(0xFF3B0764), Color(0xFFDB2777), Color(0xFFF43F5E)),
    listOf(Color(0xFF064E3B), Color(0xFF059669), Color(0xFFA3E635))
)

object StoriesNotesDemoDefaults {
    fun createInitialItems(
        selfName: String,
        selfAvatar: String,
        selfCountry: String
    ): List<DemoUserNoteAndStory> = listOf(
        DemoUserNoteAndStory(
            id = "self_demo",
            displayName = selfName.ifBlank { "Your note" },
            avatarUrl = selfAvatar,
            countryCode = selfCountry.ifBlank { "in" },
            noteText = null,
            musicTag = null,
            stories = emptyList(),
            isViewed = false,
            isSelf = true
        ),
        DemoUserNoteAndStory(
            id = "demo_sora",
            displayName = "Sora",
            avatarUrl = "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=300",
            countryCode = "jp",
            noteText = "JLPT N3 prep ☕",
            musicTag = "🎧 Shibuya Lo-fi",
            stories = listOf(
                DemoStorySlide(
                    id = "s_sora_1",
                    gradientIndex = 1,
                    caption = "Morning kanji flashcards before Tokyo café shift 🇯🇵",
                    stickerEmoji = "☕",
                    createdAtLabel = "1h"
                ),
                DemoStorySlide(
                    id = "s_sora_2",
                    gradientIndex = 2,
                    caption = "Looking for English voice room buddies tonight!",
                    stickerEmoji = "🎙️",
                    createdAtLabel = "42m"
                )
            )
        ),
        DemoUserNoteAndStory(
            id = "demo_minji",
            displayName = "Minji",
            avatarUrl = "https://images.unsplash.com/photo-1517841905240-472988babdf9?w=300",
            countryCode = "kr",
            noteText = "KO ↔ EN chat?",
            musicTag = "🎵 Seoul Rain",
            stories = listOf(
                DemoStorySlide(
                    id = "s_minji_1",
                    gradientIndex = 0,
                    caption = "Late night Hangul practice in Seoul ✨",
                    stickerEmoji = "✨",
                    createdAtLabel = "2h"
                )
            )
        ),
        DemoUserNoteAndStory(
            id = "demo_lucas",
            displayName = "Lucas",
            avatarUrl = "https://images.unsplash.com/photo-1506794778202-cad84cf45f1d?w=300",
            countryCode = "es",
            noteText = "Hola! Voice soon",
            musicTag = null,
            stories = listOf(
                DemoStorySlide(
                    id = "s_lucas_1",
                    gradientIndex = 3,
                    caption = "Madrid sunset walk — practicing Hindi phrases today!",
                    stickerEmoji = "🔥",
                    createdAtLabel = "4h"
                )
            ),
            isViewed = true
        ),
        DemoUserNoteAndStory(
            id = "demo_amira",
            displayName = "Amira",
            avatarUrl = "https://images.unsplash.com/photo-1524504388940-b1c1722653e1?w=300",
            countryCode = "fr",
            noteText = "Paris café 📚",
            musicTag = "☕ Acoustic",
            stories = listOf(
                DemoStorySlide(
                    id = "s_amira_1",
                    gradientIndex = 4,
                    caption = "French pronunciation tips ready — join my room!",
                    stickerEmoji = "💬",
                    createdAtLabel = "5h"
                )
            )
        )
    )

    fun withUpdatedSelfNote(
        items: List<DemoUserNoteAndStory>,
        noteText: String?,
        musicTag: String?
    ): List<DemoUserNoteAndStory> {
        val trimmed = noteText?.trim()?.take(60)?.takeIf { it.isNotEmpty() }
        return items.map { item ->
            if (item.isSelf) item.copy(noteText = trimmed, musicTag = if (trimmed != null) musicTag else null)
            else item
        }
    }

    fun withAddedSelfStory(
        items: List<DemoUserNoteAndStory>,
        slide: DemoStorySlide
    ): List<DemoUserNoteAndStory> = items.map { item ->
        if (item.isSelf) item.copy(stories = item.stories + slide, isViewed = false)
        else item
    }

    fun withMarkedViewed(
        items: List<DemoUserNoteAndStory>,
        userId: String
    ): List<DemoUserNoteAndStory> = items.map { item ->
        if (item.id == userId) item.copy(isViewed = true) else item
    }
}

@Stable
class StoriesNotesDemoHolder(
    initialItems: List<DemoUserNoteAndStory>,
    val selfName: String,
    val selfAvatarUrl: String
) {
    var items by mutableStateOf(initialItems)
    var showNoteComposer by mutableStateOf(false)
    var showStoryComposer by mutableStateOf(false)
    var activeStoryUserId by mutableStateOf<String?>(null)
    var inspectedNoteUser by mutableStateOf<DemoUserNoteAndStory?>(null)

    val isStoryViewerVisible: Boolean
        get() = activeStoryUserId != null
}

@Composable
fun rememberStoriesNotesDemoHolder(
    selfName: String,
    selfAvatarUrl: String,
    selfCountryCode: String
): StoriesNotesDemoHolder {
    return remember(selfName, selfAvatarUrl, selfCountryCode) {
        StoriesNotesDemoHolder(
            initialItems = StoriesNotesDemoDefaults.createInitialItems(
                selfName = selfName,
                selfAvatar = selfAvatarUrl,
                selfCountry = selfCountryCode
            ),
            selfName = selfName.ifBlank { "You" },
            selfAvatarUrl = selfAvatarUrl
        )
    }
}

/**
 * Instagram-inspired horizontal Stories + Floating Notes strip.
 */
@Composable
fun InstagramNotesAndStoriesTray(
    holder: StoriesNotesDemoHolder,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    val items = holder.items

    val storyRingBrush = remember(funkyColors.isNeonLuxe, funkyColors.mango, funkyColors.secondaryAccent) {
        if (funkyColors.isNeonLuxe) {
            Brush.sweepGradient(
                listOf(Color(0xFFBBEF1F), Color(0xFFFF0055), Color(0xFF22D3EE), Color(0xFFBBEF1F))
            )
        } else {
            Brush.sweepGradient(
                listOf(Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF), Color(0xFF515BD4), Color(0xFFF58529))
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 6.dp)
            .testTag("instagram_notes_stories_strip")
    ) {
        // Subtle header row with quick "+ Note" & "+ Story" chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Notes & Stories",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = funkyColors.ink
                )
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = funkyColors.mango.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "PREVIEW",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.inkAccent,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = funkyColors.glassSurfaceColor(),
                    border = BorderStroke(0.8.dp, funkyColors.line),
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .clickable { holder.showNoteComposer = true }
                        .testTag("ig_quick_post_note_chip")
                ) {
                    Text(
                        text = "+ Note",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = funkyColors.ink,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = funkyColors.glassSurfaceColor(),
                    border = BorderStroke(0.8.dp, funkyColors.line),
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .clickable { holder.showStoryComposer = true }
                        .testTag("ig_quick_post_story_chip")
                ) {
                    Text(
                        text = "+ Story",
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
            verticalAlignment = Alignment.Bottom
        ) {
            itemsIndexed(
                items = items,
                key = { _, item -> item.id }
            ) { _, entry ->
                InstagramStoryNoteItem(
                    entry = entry,
                    storyRingBrush = storyRingBrush,
                    onNoteBubbleClick = {
                        if (entry.isSelf) holder.showNoteComposer = true
                        else holder.inspectedNoteUser = entry
                    },
                    onAvatarClick = {
                        if (entry.isSelf) {
                            if (entry.stories.isNotEmpty()) {
                                holder.activeStoryUserId = entry.id
                            } else {
                                holder.showStoryComposer = true
                            }
                        } else if (entry.stories.isNotEmpty()) {
                            holder.activeStoryUserId = entry.id
                        } else {
                            holder.inspectedNoteUser = entry
                        }
                    },
                    onAddStoryBadgeClick = { holder.showStoryComposer = true }
                )
            }
        }
    }
}

/**
 * Full-screen Story Viewer + Composer sheets rendered at root Box level.
 */
@Composable
fun InstagramStoriesNotesOverlays(
    holder: StoriesNotesDemoHolder
) {
    val context = LocalContext.current
    val items = holder.items
    val selfItem = items.firstOrNull { it.isSelf }

    if (holder.showNoteComposer) {
        PostNoteDemoSheet(
            selfName = holder.selfName,
            selfAvatarUrl = holder.selfAvatarUrl,
            initialNote = selfItem?.noteText.orEmpty(),
            initialMusic = selfItem?.musicTag,
            onShare = { newNote, newMusic ->
                holder.items = StoriesNotesDemoDefaults.withUpdatedSelfNote(holder.items, newNote, newMusic)
                holder.showNoteComposer = false
                Toast.makeText(context, "Note shared to preview!", Toast.LENGTH_SHORT).show()
            },
            onClear = {
                holder.items = StoriesNotesDemoDefaults.withUpdatedSelfNote(holder.items, null, null)
                holder.showNoteComposer = false
            },
            onDismiss = { holder.showNoteComposer = false }
        )
    }

    if (holder.showStoryComposer) {
        PostStoryDemoSheet(
            selfName = holder.selfName,
            selfAvatarUrl = holder.selfAvatarUrl,
            onShareStory = { slide ->
                holder.items = StoriesNotesDemoDefaults.withAddedSelfStory(holder.items, slide)
                holder.showStoryComposer = false
                Toast.makeText(context, "Story added to your ring!", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { holder.showStoryComposer = false }
        )
    }

    holder.inspectedNoteUser?.let { peer ->
        NoteDetailReplySheet(
            user = peer,
            onSendReply = { replyText ->
                holder.inspectedNoteUser = null
                Toast.makeText(context, "Replied to ${peer.displayName}: \"$replyText\"", Toast.LENGTH_SHORT).show()
            },
            onViewStory = if (peer.stories.isNotEmpty()) {
                {
                    holder.inspectedNoteUser = null
                    holder.activeStoryUserId = peer.id
                }
            } else null,
            onDismiss = { holder.inspectedNoteUser = null }
        )
    }

    holder.activeStoryUserId?.let { startId ->
        StoryViewerOverlay(
            users = items.filter { it.stories.isNotEmpty() },
            initialUserId = startId,
            onMarkViewed = { uid ->
                holder.items = StoriesNotesDemoDefaults.withMarkedViewed(holder.items, uid)
            },
            onReplySent = { user, text ->
                Toast.makeText(context, "Sent \"$text\" to ${user.displayName}", Toast.LENGTH_SHORT).show()
            },
            onClose = { holder.activeStoryUserId = null }
        )
    }
}

@Composable
private fun InstagramStoryNoteItem(
    entry: DemoUserNoteAndStory,
    storyRingBrush: Brush,
    onNoteBubbleClick: () -> Unit,
    onAvatarClick: () -> Unit,
    onAddStoryBadgeClick: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val bubbleBg = if (funkyColors.isDark) Color(0xFF1F232F) else Color.White
    val bubbleBorder = if (funkyColors.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE2E8F0)
    val hasStories = entry.stories.isNotEmpty()
    val hasNote = !entry.noteText.isNullOrBlank()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(78.dp)
            .testTag("ig_story_item_${entry.id}")
    ) {
        // Overlapping Thought Bubble + Avatar container
        Box(
            modifier = Modifier
                .width(78.dp)
                .height(98.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            // Avatar + Story Ring at bottom
            Box(
                modifier = Modifier.size(68.dp),
                contentAlignment = Alignment.Center
            ) {
                val ringModifier = when {
                    hasStories && !entry.isViewed -> Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .border(2.4.dp, storyRingBrush, CircleShape)
                        .padding(3.5.dp)
                    hasStories && entry.isViewed -> Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .border(1.4.dp, funkyColors.mute.copy(alpha = 0.4f), CircleShape)
                        .padding(3.5.dp)
                    else -> Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .border(1.dp, funkyColors.line, CircleShape)
                        .padding(3.dp)
                }

                Box(
                    modifier = ringModifier
                        .clip(CircleShape)
                        .clickable { onAvatarClick() },
                    contentAlignment = Alignment.Center
                ) {
                    PresenceAvatar(
                        avatarUrl = entry.avatarUrl,
                        size = 58.dp,
                        countryCode = entry.countryCode.ifBlank { null },
                        showFlagBadge = false,
                        enableFrameAnimation = false
                    )
                }

                // Bottom-right "+" Story composer badge for self
                if (entry.isSelf) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 1.dp, y = 1.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(funkyColors.mango)
                            .border(2.dp, funkyColors.bg, CircleShape)
                            .clickable { onAddStoryBadgeClick() }
                            .testTag("ig_add_story_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black,
                            color = funkyColors.onMango,
                            lineHeight = 14.sp
                        )
                    }
                }
            }

            // Floating Thought Bubble anchored cleanly over top of avatar
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 1.dp)
                    .clickable { onNoteBubbleClick() },
                contentAlignment = Alignment.BottomStart
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = bubbleBg,
                        border = BorderStroke(0.8.dp, bubbleBorder),
                        shadowElevation = 4.dp,
                        modifier = Modifier.widthIn(min = 52.dp, max = 76.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = when {
                                    hasNote -> entry.noteText!!
                                    entry.isSelf -> "Note..."
                                    else -> "Active"
                                },
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = if (hasNote) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (hasNote) funkyColors.ink else funkyColors.mute,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            if (!entry.musicTag.isNullOrBlank()) {
                                Text(
                                    text = entry.musicTag,
                                    fontSize = 8.5.sp,
                                    color = funkyColors.inkAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    // Classic IG 2-dot thought-bubble tail
                    Row(
                        modifier = Modifier.offset(x = (-12).dp, y = (-2).dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(bubbleBg)
                                .border(0.6.dp, bubbleBorder, CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .offset(y = 4.dp)
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(bubbleBg)
                                .border(0.5.dp, bubbleBorder, CircleShape)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = if (entry.isSelf) "Your note" else entry.displayName,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (entry.isSelf) funkyColors.mute else funkyColors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostNoteDemoSheet(
    selfName: String,
    selfAvatarUrl: String,
    initialNote: String,
    initialMusic: String?,
    onShare: (String, String?) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    var noteInput by remember { mutableStateOf(initialNote) }
    var selectedMusic by remember { mutableStateOf(initialMusic) }
    val musicOptions = remember { listOf("🎧 Lo-fi", "☕ Chill", "📚 Studying", "🌙 Late Night") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = funkyColors.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 8.dp)
                .padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "New Note",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
                Text(
                    text = "${noteInput.length}/60",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = funkyColors.mute
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Live Instagram Note Bubble Preview above Avatar
            Box(
                modifier = Modifier.height(132.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                PresenceAvatar(
                    avatarUrl = selfAvatarUrl,
                    size = 78.dp,
                    showFlagBadge = false,
                    enableFrameAnimation = false
                )
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (funkyColors.isDark) Color(0xFF232836) else Color.White,
                    border = BorderStroke(1.dp, funkyColors.line),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(min = 110.dp, max = 210.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = noteInput.ifBlank { "Share a thought with $selfName's friends..." },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (noteInput.isBlank()) funkyColors.mute else funkyColors.ink,
                            textAlign = TextAlign.Center,
                            maxLines = 2
                        )
                        if (!selectedMusic.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = selectedMusic!!,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.inkAccent
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = noteInput,
                onValueChange = { if (it.length <= 60) noteInput = it },
                placeholder = { Text("Share what you're practicing...") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ig_note_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                musicOptions.forEach { tag ->
                    val isSel = selectedMusic == tag
                    FilterChip(
                        selected = isSel,
                        onClick = { selectedMusic = if (isSel) null else tag },
                        label = { Text(tag, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (initialNote.isNotBlank()) {
                    OutlinedButton(
                        onClick = onClear,
                        shape = RoundedCornerShape(100.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Delete", fontWeight = FontWeight.Bold)
                    }
                }
                Button(
                    onClick = { onShare(noteInput, selectedMusic) },
                    enabled = noteInput.isNotBlank(),
                    shape = RoundedCornerShape(100.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = funkyColors.mango,
                        contentColor = funkyColors.onMango
                    ),
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 48.dp)
                        .testTag("ig_share_note_button")
                ) {
                    Text("Share", fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostStoryDemoSheet(
    selfName: String,
    selfAvatarUrl: String,
    onShareStory: (DemoStorySlide) -> Unit,
    onDismiss: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    var caption by remember { mutableStateOf("") }
    var gradientIdx by remember { mutableStateOf(0) }
    var selectedSticker by remember { mutableStateOf("✨") }
    val stickers = remember { listOf("✨", "🔥", "☕", "🎧", "💬", "🎙️") }
    val selectedColors = storyDemoGradientPalettes[gradientIdx]

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = funkyColors.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 8.dp)
                .padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Create Story Preview",
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = funkyColors.ink,
                modifier = Modifier.align(Alignment.Start)
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 9:16 Compact Story Canvas Preview
            Box(
                modifier = Modifier
                    .width(176.dp)
                    .height(236.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(selectedColors))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(22.dp))
                    .padding(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PresenceAvatar(
                        avatarUrl = selfAvatarUrl,
                        size = 26.dp,
                        showFlagBadge = false,
                        enableFrameAnimation = false
                    )
                    Text(
                        text = selfName,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = selectedSticker, fontSize = 30.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.Black.copy(alpha = 0.42f)
                    ) {
                        Text(
                            text = caption.ifBlank { "What are you learning today?" },
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            maxLines = 4,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Backdrop gradient dots + Stickers
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    storyDemoGradientPalettes.forEachIndexed { i, colors ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(colors))
                                .border(
                                    width = if (i == gradientIdx) 2.5.dp else 1.dp,
                                    color = if (i == gradientIdx) funkyColors.ink else Color.White.copy(alpha = 0.4f),
                                    shape = CircleShape
                                )
                                .clickable { gradientIdx = i }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    stickers.forEach { st ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(if (selectedSticker == st) funkyColors.mango.copy(alpha = 0.25f) else Color.Transparent)
                                .clickable { selectedSticker = st },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = st, fontSize = 16.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = caption,
                onValueChange = { if (it.length <= 120) caption = it },
                placeholder = { Text("Add a caption to your story...") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ig_story_caption_input")
            )

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = {
                    onShareStory(
                        DemoStorySlide(
                            id = "self_${System.currentTimeMillis()}",
                            gradientIndex = gradientIdx,
                            caption = caption.ifBlank { "Practicing live today!" },
                            stickerEmoji = selectedSticker,
                            createdAtLabel = "Just now"
                        )
                    )
                },
                shape = RoundedCornerShape(100.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = funkyColors.mango,
                    contentColor = funkyColors.onMango
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("ig_share_story_button")
            ) {
                Text("Share to Story", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteDetailReplySheet(
    user: DemoUserNoteAndStory,
    onSendReply: (String) -> Unit,
    onViewStory: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    var replyText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = funkyColors.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 10.dp)
                .padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PresenceAvatar(
                avatarUrl = user.avatarUrl,
                size = 64.dp,
                countryCode = user.countryCode,
                showFlagBadge = true,
                enableFrameAnimation = false
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = user.displayName,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.ink
            )
            if (!user.noteText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = funkyColors.soft,
                    border = BorderStroke(1.dp, funkyColors.line)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = user.noteText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.ink,
                            textAlign = TextAlign.Center
                        )
                        if (!user.musicTag.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = user.musicTag,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.inkAccent
                            )
                        }
                    }
                }
            }

            if (onViewStory != null) {
                Spacer(modifier = Modifier.height(10.dp))
                TextButton(onClick = onViewStory) {
                    Text(
                        text = "View ${user.displayName}'s Story →",
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.inkAccent
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = replyText,
                    onValueChange = { replyText = it },
                    placeholder = { Text("Reply to ${user.displayName}'s note...") },
                    singleLine = true,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { if (replyText.isNotBlank()) onSendReply(replyText.trim()) },
                    enabled = replyText.isNotBlank(),
                    shape = RoundedCornerShape(100.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = funkyColors.mango,
                        contentColor = funkyColors.onMango
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Send", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun StoryViewerOverlay(
    users: List<DemoUserNoteAndStory>,
    initialUserId: String,
    onMarkViewed: (String) -> Unit,
    onReplySent: (DemoUserNoteAndStory, String) -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    var userIdx by remember(initialUserId) {
        mutableStateOf(users.indexOfFirst { it.id == initialUserId }.coerceAtLeast(0))
    }
    var slideIdx by remember(userIdx) { mutableStateOf(0) }
    var isPaused by remember { mutableStateOf(false) }
    var replyText by remember { mutableStateOf("") }
    var burstEmoji by remember { mutableStateOf<String?>(null) }

    val currentUser = users.getOrNull(userIdx)
    val slides = currentUser?.stories.orEmpty()
    val currentSlide = slides.getOrNull(slideIdx)

    LaunchedEffect(users.isEmpty(), currentUser == null, currentSlide == null) {
        if (users.isEmpty() || currentUser == null || currentSlide == null) {
            onClose()
        }
    }
    if (currentUser == null || currentSlide == null) {
        return
    }

    val progress = remember(userIdx, slideIdx) { Animatable(0f) }

    LaunchedEffect(currentUser.id) {
        onMarkViewed(currentUser.id)
    }

    fun advanceNext() {
        if (slideIdx + 1 < slides.size) {
            slideIdx++
        } else if (userIdx + 1 < users.size) {
            userIdx++
        } else {
            onClose()
        }
    }

    fun goPrevious() {
        if (slideIdx > 0) {
            slideIdx--
        } else if (userIdx > 0) {
            userIdx--
        }
    }

    LaunchedEffect(userIdx, slideIdx, isPaused, replyText.isNotBlank()) {
        if (!isPaused && replyText.isBlank()) {
            val remainingMs = ((1f - progress.value) * 4500f).toInt().coerceAtLeast(100)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = remainingMs, easing = LinearEasing)
            )
            if (progress.value >= 0.99f) {
                advanceNext()
            }
        }
    }

    LaunchedEffect(burstEmoji) {
        if (burstEmoji != null) {
            delay(900)
            burstEmoji = null
        }
    }

    val gradientColors = storyDemoGradientPalettes[currentSlide.gradientIndex % storyDemoGradientPalettes.size]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(50f)
            .background(Brush.verticalGradient(gradientColors))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag("ig_story_viewer_overlay")
    ) {
        // Left / Right tap navigation & long-press pause zone
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(userIdx, slideIdx) {
                    detectTapGestures(
                        onPress = {
                            isPaused = true
                            tryAwaitRelease()
                            isPaused = false
                        },
                        onTap = { offset ->
                            if (offset.x < size.width * 0.30f) {
                                goPrevious()
                            } else {
                                advanceNext()
                            }
                        }
                    )
                }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top multi-segment progress bar + User Header
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    slides.forEachIndexed { idx, _ ->
                        val frac = when {
                            idx < slideIdx -> 1f
                            idx == slideIdx -> progress.value
                            else -> 0f
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(2.6.dp)
                                .clip(RoundedCornerShape(100.dp))
                                .background(Color.White.copy(alpha = 0.32f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(frac)
                                    .fillMaxHeight()
                                    .background(Color.White)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PresenceAvatar(
                            avatarUrl = currentUser.avatarUrl,
                            size = 34.dp,
                            countryCode = currentUser.countryCode,
                            showFlagBadge = true,
                            enableFrameAnimation = false
                        )
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (currentUser.isSelf) "Your story" else currentUser.displayName,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = currentSlide.createdAtLabel,
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.72f)
                                )
                            }
                            if (!currentUser.musicTag.isNullOrBlank()) {
                                Text(
                                    text = currentUser.musicTag,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.28f))
                            .clickable { onClose() }
                            .testTag("ig_story_close_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        SoftCloseIcon(size = 15.dp, color = Color.White)
                    }
                }
            }

            // Centerpiece Story Caption + Sticker
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(text = currentSlide.stickerEmoji, fontSize = 54.sp)
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.Black.copy(alpha = 0.36f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                ) {
                    Text(
                        text = currentSlide.caption,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        lineHeight = 27.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
                    )
                }

                AnimatedVisibility(
                    visible = burstEmoji != null,
                    enter = fadeIn() + scaleIn(initialScale = 0.5f),
                    exit = fadeOut() + scaleOut(targetScale = 1.4f)
                ) {
                    Text(
                        text = burstEmoji.orEmpty(),
                        fontSize = 62.sp,
                        modifier = Modifier.padding(top = 18.dp)
                    )
                }
            }

            // Bottom Instagram Story Reply Pill + Quick Reactions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                        .clip(RoundedCornerShape(100.dp))
                        .background(Color.Black.copy(alpha = 0.32f))
                        .border(1.dp, Color.White.copy(alpha = 0.32f), RoundedCornerShape(100.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 14.sp, color = Color.White),
                        cursorBrush = SolidColor(Color.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (replyText.isNotBlank()) {
                                    onReplySent(currentUser, replyText.trim())
                                    replyText = ""
                                }
                            }
                        ),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (replyText.isEmpty()) {
                                Text(
                                    text = "Send message...",
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 14.sp
                                )
                            }
                            inner()
                        }
                    )
                }

                listOf("❤️", "🔥", "😂").forEach { emoji ->
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.28f))
                            .clickable {
                                burstEmoji = emoji
                                onReplySent(currentUser, emoji)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = emoji, fontSize = 18.sp)
                    }
                }
            }
        }
    }
}
