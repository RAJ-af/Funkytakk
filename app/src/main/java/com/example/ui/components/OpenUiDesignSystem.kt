package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.songs.RoomSongState
import com.example.ui.theme.LocalAppDarkTheme
import com.example.ui.theme.LocalFunkyColors

/**
 * Shared Open UI Remix motion tokens grounded in 21ar/open-ui physics patterns:
 *  - Snappy spring release on taps (no robotic linear easing)
 *  - Smooth non-jarring morph spring for the Live Pulse Island
 *  - Elastic sliding spring for the bottom floating dock capsule
 */
object OpenUiMotion {
    fun <T> pillMorphSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> dockSlideSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> tapSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessHigh
    )
}

/**
 * Subtle tactile compression on press inspired by Bevel / Duolingo interaction guides.
 */
fun Modifier.openUiPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.965f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = OpenUiMotion.tapSpring(),
        label = "openUiPressScale"
    )
    this.scale(scale)
}

// ---------------------------------------------------------------------------
// Live Pulse Island State & Pure Priority Resolver (100% Real App State)
// ---------------------------------------------------------------------------

enum class OpenUiPulseKind {
    ACTIVE_SONG,
    PENDING_MIC_REQUESTS,
    ACTIVE_VOICE_ROOM,
    GAME_ACTIVITY,
    OFFLINE,
    IDLE_LIVE_PULSE
}

@Immutable
data class OpenUiPulseIslandState(
    val kind: OpenUiPulseKind,
    val title: String,
    val subtitle: String,
    val badgeText: String?,
    val ctaLabel: String,
    val isAnimating: Boolean
)

/**
 * Pure resolver mapping live FunkyTalk state into the top morphing Live Pulse Island.
 * Strict priority ensures urgent/live context surfaces first with zero fake data:
 *   1. Active room song (playing or paused)
 *   2. Pending mic requests (when user is host)
 *   3. Connected voice room (active audio session)
 *   4. Game hub queue / active lobby
 *   5. Offline status notice
 *   6. Idle ambient live count (real room + online friend totals)
 */
fun resolveOpenUiPulseIslandState(
    isOnline: Boolean,
    activeRoomId: String?,
    activeRoomTitle: String?,
    isMicOn: Boolean,
    isActiveRoomHost: Boolean,
    pendingMicRequestCount: Int,
    songState: RoomSongState?,
    searchingGameName: String?,
    activeGameLobbyName: String?,
    liveRoomCount: Int,
    onlineFriendsCount: Int
): OpenUiPulseIslandState {
    if (songState != null && !songState.isStopped) {
        val cleanTitle = songState.title.trim().ifBlank { "Room Track" }
        val statusLabel = if (songState.isPlaying) "Playing" else "Paused"
        val hostNote = songState.startedBy.trim().takeIf { it.isNotBlank() }?.let { "by $it" }
            ?: activeRoomTitle?.trim()?.takeIf { it.isNotBlank() }
            ?: "In active voice room"
        return OpenUiPulseIslandState(
            kind = OpenUiPulseKind.ACTIVE_SONG,
            title = cleanTitle,
            subtitle = "$statusLabel · $hostNote",
            badgeText = if (songState.isPlaying) "♪" else "II",
            ctaLabel = "Open Room",
            isAnimating = songState.isPlaying
        )
    }

    if (!activeRoomId.isNullOrBlank() && isActiveRoomHost && pendingMicRequestCount > 0) {
        val reqLabel = if (pendingMicRequestCount == 1) "1 mic request" else "$pendingMicRequestCount mic requests"
        val roomLabel = activeRoomTitle?.trim()?.takeIf { it.isNotBlank() } ?: "Your live room"
        return OpenUiPulseIslandState(
            kind = OpenUiPulseKind.PENDING_MIC_REQUESTS,
            title = reqLabel,
            subtitle = "Waiting in $roomLabel",
            badgeText = "+$pendingMicRequestCount",
            ctaLabel = "Review",
            isAnimating = true
        )
    }

    if (!activeRoomId.isNullOrBlank()) {
        val roomLabel = activeRoomTitle?.trim()?.takeIf { it.isNotBlank() } ?: "Voice Circle"
        val micLabel = if (isMicOn) "Mic live" else "Mic muted"
        return OpenUiPulseIslandState(
            kind = OpenUiPulseKind.ACTIVE_VOICE_ROOM,
            title = roomLabel,
            subtitle = "Connected · $micLabel",
            badgeText = if (isMicOn) "ON" else "MUTE",
            ctaLabel = "Return",
            isAnimating = true
        )
    }

    val cleanSearching = searchingGameName?.trim()?.takeIf { it.isNotBlank() }
    val cleanLobby = activeGameLobbyName?.trim()?.takeIf { it.isNotBlank() }
    if (cleanSearching != null || cleanLobby != null) {
        val gameName = (cleanSearching ?: cleanLobby ?: "Game").replaceFirstChar { it.uppercase() }
        return OpenUiPulseIslandState(
            kind = OpenUiPulseKind.GAME_ACTIVITY,
            title = if (cleanSearching != null) "Finding $gameName match" else "$gameName lobby open",
            subtitle = if (cleanSearching != null) "Searching for players…" else "Tap to jump back in",
            badgeText = "LIVE",
            ctaLabel = "Open Games",
            isAnimating = cleanSearching != null
        )
    }

    if (!isOnline) {
        return OpenUiPulseIslandState(
            kind = OpenUiPulseKind.OFFLINE,
            title = "Offline mode",
            subtitle = "Showing saved rooms & chats until connection returns",
            badgeText = null,
            ctaLabel = "Chats",
            isAnimating = false
        )
    }

    val safeRooms = liveRoomCount.coerceAtLeast(0)
    val safeFriends = onlineFriendsCount.coerceAtLeast(0)
    return if (safeRooms > 0 || safeFriends > 0) {
        val roomPart = if (safeRooms == 1) "1 live room" else "$safeRooms live rooms"
        val friendPart = if (safeFriends == 1) "1 online" else "$safeFriends online"
        OpenUiPulseIslandState(
            kind = OpenUiPulseKind.IDLE_LIVE_PULSE,
            title = if (safeRooms > 0) roomPart else friendPart,
            subtitle = if (safeRooms > 0 && safeFriends > 0) {
                "$friendPart · jump into a circle"
            } else if (safeRooms > 0) {
                "Tap to join or start your own"
            } else {
                "Friends are active right now"
            },
            badgeText = if (safeRooms > 0) "$safeRooms" else null,
            ctaLabel = if (safeRooms > 0) "Explore" else "Start Room",
            isAnimating = safeRooms > 0
        )
    } else {
        OpenUiPulseIslandState(
            kind = OpenUiPulseKind.IDLE_LIVE_PULSE,
            title = "Quiet right now",
            subtitle = "Start a voice circle or invite friends",
            badgeText = null,
            ctaLabel = "Start Room",
            isAnimating = false
        )
    }
}

// ---------------------------------------------------------------------------
// Open UI Morphing Pulse Island (Remixed Dynamic Island for FunkyTalk)
// ---------------------------------------------------------------------------

@Composable
fun OpenUiMorphingPulseIsland(
    state: OpenUiPulseIslandState,
    onPrimaryAction: () -> Unit,
    onSecondaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    var expanded by remember { mutableStateOf(false) }

    val borderBrush = when (state.kind) {
        OpenUiPulseKind.ACTIVE_SONG,
        OpenUiPulseKind.ACTIVE_VOICE_ROOM,
        OpenUiPulseKind.PENDING_MIC_REQUESTS -> funkyColors.accentBorderBrush(0.68f)
        OpenUiPulseKind.GAME_ACTIVITY -> Brush.horizontalGradient(
            listOf(funkyColors.ok.copy(alpha = 0.65f), funkyColors.mango.copy(alpha = 0.55f))
        )
        OpenUiPulseKind.OFFLINE -> Brush.horizontalGradient(
            listOf(funkyColors.danger.copy(alpha = 0.45f), funkyColors.line)
        )
        OpenUiPulseKind.IDLE_LIVE_PULSE -> Brush.horizontalGradient(
            listOf(funkyColors.line, funkyColors.line)
        )
    }

    val containerBg = funkyColors.glassSurfaceColor(if (isDark) 0.90f else 0.95f)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = OpenUiMotion.pillMorphSpring(),
        label = "pulseIslandChevron"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(if (expanded) 24.dp else 999.dp),
            color = containerBg,
            border = BorderStroke(1.dp, borderBrush),
            shadowElevation = if (isDark) 4.dp else 6.dp,
            modifier = Modifier
                .widthIn(min = 190.dp, max = 560.dp)
                .then(if (expanded) Modifier.fillMaxWidth() else Modifier)
                .animateContentSize(animationSpec = OpenUiMotion.pillMorphSpring())
                .clip(RoundedCornerShape(if (expanded) 24.dp else 999.dp))
                .clickable { expanded = !expanded }
                .semantics { contentDescription = "Live Pulse: ${state.title}" }
                .testTag("open_ui_pulse_island")
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = if (expanded) 12.dp else 7.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.heightIn(min = 34.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    // Left live glyph (remixed from Threads Vinyl Slide + active voice bars)
                    when (state.kind) {
                        OpenUiPulseKind.ACTIVE_SONG -> OpenUiVinylMiniDisc(
                            isPlaying = state.isAnimating,
                            accentColor = funkyColors.mango,
                            secondaryColor = funkyColors.secondaryAccent,
                            modifier = Modifier.size(22.dp)
                        )
                        OpenUiPulseKind.ACTIVE_VOICE_ROOM -> OpenUiAudioBarsIcon(
                            color = funkyColors.inkAccent,
                            isAnimating = state.isAnimating,
                            modifier = Modifier.size(20.dp)
                        )
                        OpenUiPulseKind.PENDING_MIC_REQUESTS -> OpenUiDotPulse(
                            color = funkyColors.secondaryAccent,
                            isAnimating = true,
                            size = 10.dp
                        )
                        OpenUiPulseKind.GAME_ACTIVITY -> OpenUiDotPulse(
                            color = funkyColors.ok,
                            isAnimating = state.isAnimating,
                            size = 10.dp
                        )
                        OpenUiPulseKind.OFFLINE -> OpenUiDotPulse(
                            color = funkyColors.danger,
                            isAnimating = false,
                            size = 9.dp
                        )
                        OpenUiPulseKind.IDLE_LIVE_PULSE -> OpenUiDotPulse(
                            color = if (state.isAnimating) funkyColors.ok else funkyColors.mute,
                            isAnimating = state.isAnimating,
                            size = 9.dp
                        )
                    }

                    // Cross-sliding count/title inspired by Threads Shot 0609
                    AnimatedContent(
                        targetState = state.title,
                        transitionSpec = {
                            (slideInVertically(OpenUiMotion.pillMorphSpring()) { it / 2 } + fadeIn()) togetherWith
                                (slideOutVertically(OpenUiMotion.pillMorphSpring()) { -it / 2 } + fadeOut())
                        },
                        modifier = Modifier.weight(1f, fill = expanded),
                        label = "pulseIslandTitle"
                    ) { text ->
                        Text(
                            text = text,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    state.badgeText?.takeIf { it.isNotBlank() }?.let { badge ->
                        val isUrgent = state.kind == OpenUiPulseKind.PENDING_MIC_REQUESTS ||
                            state.kind == OpenUiPulseKind.ACTIVE_SONG
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (isUrgent) funkyColors.secondaryAccent
                                    else funkyColors.soft
                                )
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = badge,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = if (isUrgent) Color.White else funkyColors.inkAccent,
                                maxLines = 1
                            )
                        }
                    }

                    OpenUiChevronIcon(
                        color = funkyColors.mute,
                        modifier = Modifier
                            .size(14.dp)
                            .rotate(chevronRotation)
                    )
                }

                if (expanded) {
                    Text(
                        text = state.subtitle,
                        fontSize = 12.sp,
                        color = funkyColors.mute,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OpenUiTactileButton(
                            text = state.ctaLabel,
                            onClick = {
                                expanded = false
                                onPrimaryAction()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_ui_pulse_primary_cta")
                        )
                        if (onSecondaryAction != null && !secondaryActionLabel.isNullOrBlank()) {
                            Surface(
                                onClick = {
                                    expanded = false
                                    onSecondaryAction()
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = funkyColors.soft,
                                border = BorderStroke(1.dp, funkyColors.line),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("open_ui_pulse_secondary_cta")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = secondaryActionLabel,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = funkyColors.ink,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Open UI Floating Pill Dock (Remixed from Kann Curvy Bottom Tab Shots 0998)
// ---------------------------------------------------------------------------

@Immutable
data class OpenUiDockTabItem(
    val id: String,
    val label: String,
    val badgeCount: Int = 0,
    val icon: @Composable (tint: Color, isSelected: Boolean) -> Unit
)

@Composable
fun OpenUiFloatingPillDock(
    items: List<OpenUiDockTabItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    val dockBg = funkyColors.glassSurfaceColor(if (isDark) 0.92f else 0.96f)
    val badgeBg = if (funkyColors.isNeonLuxe) funkyColors.secondaryAccent else funkyColors.danger
    val selectedIndex = items.indexOfFirst {
        it.id == selectedId || (it.id == "discover" && selectedId == "rooms")
    }.coerceAtLeast(0)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = if (items.size >= 6) 10.dp else 18.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .testTag("open_ui_floating_dock"),
            shape = RoundedCornerShape(30.dp),
            color = dockBg,
            border = BorderStroke(1.dp, funkyColors.accentBorderBrush(if (isDark) 0.30f else 0.22f)),
            shadowElevation = if (isDark) 10.dp else 12.dp
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 5.dp)
            ) {
                val slotWidth = maxWidth / items.size
                val pillWidth = (slotWidth - 6.dp).coerceAtLeast(40.dp)
                val pillOffsetX by animateDpAsState(
                    targetValue = (slotWidth * selectedIndex) + ((slotWidth - pillWidth) / 2),
                    animationSpec = OpenUiMotion.dockSlideSpring(),
                    label = "openUiDockPillOffset"
                )

                // Shared elastic sliding capsule indicator
                Box(
                    modifier = Modifier
                        .offset(x = pillOffsetX)
                        .width(pillWidth)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(funkyColors.accentBrush())
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEachIndexed { idx, item ->
                        val isSelected = idx == selectedIndex
                        val interactionSource = remember { MutableInteractionSource() }
                        val iconTint = if (isSelected) funkyColors.onMango else funkyColors.mute
                        val iconScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.08f else 1.0f,
                            animationSpec = OpenUiMotion.tapSpring(),
                            label = "dockIconScale_${item.id}"
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    onClick = { onSelect(item.id) }
                                )
                                .openUiPressScale(interactionSource, pressedScale = 0.90f)
                                .semantics { contentDescription = item.label }
                                .testTag("dock_tab_${item.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier.scale(iconScale),
                                contentAlignment = Alignment.Center
                            ) {
                                item.icon(iconTint, isSelected)

                                if (item.badgeCount > 0) {
                                    val displayBadge = if (item.badgeCount > 99) "99+" else item.badgeCount.toString()
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 10.dp, y = (-7).dp)
                                            .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                                            .clip(CircleShape)
                                            .background(badgeBg)
                                            .border(1.5.dp, dockBg, CircleShape)
                                            .padding(horizontal = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = displayBadge,
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Black,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Open UI Tactile Button & Surface Card (Duolingo / Bevel / Fold Inspired)
// ---------------------------------------------------------------------------

@Composable
fun OpenUiTactileButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false
) {
    val funkyColors = LocalFunkyColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(999.dp)
    val bgBrush = if (enabled) funkyColors.accentBrush()
    else Brush.horizontalGradient(listOf(funkyColors.soft, funkyColors.soft))

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .openUiPressScale(interactionSource, pressedScale = 0.96f)
            .clip(shape)
            .background(bgBrush)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = if (compact) 14.dp else 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = if (compact) 12.sp else 13.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (enabled) funkyColors.onMango else funkyColors.mute,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun OpenUiRemixSurfaceCard(
    modifier: Modifier = Modifier,
    accentBorder: Boolean = false,
    cornerRadius: Dp = 22.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val isDark = LocalAppDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = if (accentBorder) funkyColors.accentBorderBrush(0.36f)
    else Brush.linearGradient(listOf(funkyColors.line, funkyColors.line))

    Surface(
        shape = shape,
        color = funkyColors.glassSurfaceColor(),
        border = BorderStroke(1.dp, borderBrush),
        shadowElevation = if (isDark) 2.dp else 4.dp,
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier
                        .openUiPressScale(interactionSource, pressedScale = 0.975f)
                        .clip(shape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick
                        )
                } else {
                    Modifier
                }
            )
    ) {
        content()
    }
}

// ---------------------------------------------------------------------------
// Pure Canvas Micro-Icons (Zero material.icons Imports)
// ---------------------------------------------------------------------------

@Composable
fun OpenUiDotPulse(
    color: Color,
    isAnimating: Boolean,
    size: Dp = 9.dp,
    modifier: Modifier = Modifier
) {
    val scale = if (isAnimating) {
        val transition = rememberInfiniteTransition(label = "openUiDotPulse")
        val s by transition.animateFloat(
            initialValue = 1f,
            targetValue = 1.65f,
            animationSpec = infiniteRepeatable(
                animation = tween(1100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dotScale"
        )
        s
    } else 1f

    val haloAlpha = if (isAnimating) {
        ((1.65f - scale) / 0.65f).coerceIn(0f, 0.45f)
    } else 0f

    Canvas(modifier = modifier.size(size * 1.8f)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val coreRadius = (size.toPx() / 2f).coerceAtLeast(2f)
        if (haloAlpha > 0f) {
            drawCircle(
                color = color.copy(alpha = haloAlpha),
                radius = coreRadius * scale,
                center = center
            )
        }
        drawCircle(
            color = color,
            radius = coreRadius,
            center = center
        )
    }
}

@Composable
fun OpenUiAudioBarsIcon(
    color: Color,
    isAnimating: Boolean,
    modifier: Modifier = Modifier
) {
    val phase = if (isAnimating) {
        val transition = rememberInfiniteTransition(label = "openUiBars")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(720, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "barPhase"
        )
        p
    } else 0.35f

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val barWidth = w * 0.2f
        val gap = (w - (barWidth * 3f)) / 2f
        val heights = listOf(
            (0.32f + 0.56f * phase).coerceIn(0.24f, 0.96f),
            (0.92f - 0.50f * phase).coerceIn(0.24f, 0.96f),
            (0.45f + 0.45f * phase).coerceIn(0.24f, 0.96f)
        )
        heights.forEachIndexed { idx, frac ->
            val bh = h * frac
            val left = idx * (barWidth + gap)
            val top = (h - bh) / 2f
            drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(barWidth, bh),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun OpenUiVinylMiniDisc(
    isPlaying: Boolean,
    accentColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier
) {
    val rotation = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "openUiVinylSpin")
        val deg by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "vinylDeg"
        )
        deg
    } else 0f

    Canvas(modifier = modifier.rotate(rotation)) {
        val r = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(color = Color(0xFF151518), radius = r, center = center)
        drawCircle(
            color = accentColor.copy(alpha = 0.55f),
            radius = r * 0.78f,
            center = center,
            style = Stroke(width = 1.2f)
        )
        drawArc(
            color = secondaryColor.copy(alpha = 0.75f),
            startAngle = -35f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = Offset(center.x - r * 0.78f, center.y - r * 0.78f),
            size = Size(r * 1.56f, r * 1.56f),
            style = Stroke(width = 2.0f, cap = StrokeCap.Round)
        )
        drawCircle(color = accentColor, radius = r * 0.30f, center = center)
        drawCircle(color = Color(0xFF0D0303), radius = r * 0.11f, center = center)
    }
}

@Composable
fun OpenUiChevronIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.35f)
            lineTo(w * 0.50f, h * 0.68f)
            lineTo(w * 0.82f, h * 0.35f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = (size.minDimension * 0.14f).coerceAtLeast(1.8f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}
