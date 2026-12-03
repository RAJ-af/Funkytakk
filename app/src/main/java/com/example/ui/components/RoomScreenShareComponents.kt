package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import co.daily.model.MediaStreamTrack
import co.daily.view.VideoView
import com.example.realtime.ScreenShareRole
import kotlinx.coroutines.delay

@Composable
private fun PulsingLiveDot(
    color: Color = Color(0xFFEF4444),
    size: Dp = 8.dp
) {
    val transition = rememberInfiniteTransition(label = "live_dot")
    val pulse by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.22f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "live_dot_scale"
    )
    val glowAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "live_dot_alpha"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size + 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(size + 4.dp)
                .scale(pulse)
                .alpha(glowAlpha * 0.45f)
                .clip(CircleShape)
                .background(color)
        )
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color)
        )
    }
}

/**
 * Safe-share pre-flight dialog with mandatory 3-2-1 countdown before launching MediaProjection.
 */
@Composable
fun SafeShareCountdownDialog(
    isDarkMode: Boolean,
    onContinueToCapture: () -> Unit,
    onDismiss: () -> Unit
) {
    var secondsLeft by remember { mutableIntStateOf(3) }

    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1000L)
            secondsLeft -= 1
        }
        onContinueToCapture()
    }

    val containerColor = if (isDarkMode) Color(0xFF141B2D) else Color.White
    val titleColor = if (isDarkMode) Color.White else Color(0xFF0F172A)
    val bodyColor = if (isDarkMode) Color(0xFFCBD5E1) else Color(0xFF475569)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = containerColor,
        shape = RoundedCornerShape(28.dp),
        icon = {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFFF59E0B).copy(alpha = 0.24f),
                                Color(0xFFEC4899).copy(alpha = 0.18f)
                            )
                        )
                    )
                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                SoftScreenShareIcon(size = 28.dp, color = Color(0xFFF59E0B))
            }
        },
        title = {
            Text(
                text = "Share your screen",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                color = titleColor
            )
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Everything on your screen will be visible behind the room. Close private chats and notifications first.",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = bodyColor
                )
                Spacer(modifier = Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF59E0B).copy(alpha = 0.14f))
                        .border(1.5.dp, Color(0xFFF59E0B), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = secondsLeft.coerceAtLeast(1).toString(),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFF59E0B),
                        modifier = Modifier.testTag("safe_share_countdown_value")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onContinueToCapture,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFF59E0B),
                    contentColor = Color.Black
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("safe_share_continue_button")
            ) {
                Text(
                    text = if (secondsLeft > 0) "Starting in $secondsLeft..." else "Continue",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("safe_share_cancel_button")
            ) {
                Text(
                    text = "Cancel",
                    color = bodyColor,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    )
}

/**
 * Compact header button shown ONLY to the room host when `screen_share_enabled` is true.
 */
@Composable
fun HostScreenShareHeaderButton(
    role: ScreenShareRole,
    isConnecting: Boolean,
    cardBgColor: Color,
    cardBorderColor: Color,
    primaryTextColor: Color,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit
) {
    val isSharing = role == ScreenShareRole.SHARING
    val bgColor = if (isSharing) Color(0xFFEF4444).copy(alpha = 0.22f) else cardBgColor
    val borderColor = if (isSharing) Color(0xFFEF4444).copy(alpha = 0.8f) else cardBorderColor

    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(bgColor, CircleShape)
            .border(1.dp, borderColor, CircleShape)
            .clickable(enabled = !isConnecting) {
                if (isSharing) onStopClick() else onStartClick()
            }
            .testTag(if (isSharing) "host_stop_screen_share_button" else "host_screen_share_button"),
        contentAlignment = Alignment.Center
    ) {
        if (isSharing) {
            SoftStopCircleIcon(size = 20.dp, color = Color(0xFFEF4444))
        } else {
            SoftScreenShareIcon(size = 19.dp, color = primaryTextColor)
        }
    }
}

/**
 * Sleek glassmorphic status pill shown to the Host while screen sharing is live.
 */
@Composable
fun HostScreenShareActiveBanner(
    isConnecting: Boolean,
    viewerCount: Int,
    isDarkMode: Boolean,
    onStopClick: () -> Unit
) {
    val containerBrush = if (isDarkMode) {
        Brush.horizontalGradient(
            listOf(Color(0xFF28121B).copy(alpha = 0.90f), Color(0xFF171324).copy(alpha = 0.88f))
        )
    } else {
        Brush.horizontalGradient(
            listOf(Color(0xFFFEF2F2).copy(alpha = 0.96f), Color(0xFFFFF1F2).copy(alpha = 0.96f))
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = if (isDarkMode) 0.45f else 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(containerBrush)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                PulsingLiveDot(color = Color(0xFFEF4444), size = 8.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = if (isConnecting) "Starting screen share..." else "Sharing your screen",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDarkMode) Color.White else Color(0xFF7F1D1D),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isConnecting) "Setting up live stream" else "$viewerCount watching · Voice audio stays in room",
                        fontSize = 11.sp,
                        color = if (isDarkMode) Color(0xFFFCA5A5) else Color(0xFF991B1B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onStopClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFEF4444),
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .defaultMinSize(minWidth = 64.dp, minHeight = 38.dp)
                    .testTag("host_banner_stop_share_button")
            ) {
                Text("Stop", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Modern Yeetalk-style opt-in live card shown to viewers when `room_screen_shares.status == 'active'`.
 * Does NOT join Daily until the user taps Watch.
 */
@Composable
fun ViewerScreenShareBanner(
    hostName: String,
    isDarkMode: Boolean,
    onWatchClick: () -> Unit
) {
    val bgBrush = if (isDarkMode) {
        Brush.horizontalGradient(
            listOf(Color(0xFF141B2E).copy(alpha = 0.90f), Color(0xFF23182B).copy(alpha = 0.88f))
        )
    } else {
        Brush.horizontalGradient(
            listOf(Color(0xFFFFFBEB).copy(alpha = 0.97f), Color(0xFFFFF7ED).copy(alpha = 0.97f))
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .testTag("viewer_screen_share_banner"),
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = if (isDarkMode) 0.50f else 0.65f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgBrush)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF59E0B).copy(alpha = 0.18f))
                        .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    SoftTvWatchIcon(size = 18.dp, color = Color(0xFFF59E0B))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PulsingLiveDot(color = Color(0xFFEF4444), size = 6.dp)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "$hostName is live",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDarkMode) Color.White else Color(0xFF0F172A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "Watch screen share in room background",
                        fontSize = 11.sp,
                        color = if (isDarkMode) Color(0xFFCBD5E1) else Color(0xFF64748B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Button(
                onClick = onWatchClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFF59E0B),
                    contentColor = Color.Black
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .defaultMinSize(minWidth = 76.dp, minHeight = 40.dp)
                    .testTag("viewer_watch_screen_share_button")
            ) {
                Text("Watch", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

/**
 * Full-bleed background Daily VideoView stage (Yeetalk-style).
 * Only ONE VideoView instance exists at any time in VoiceRoomScreen—both while
 * room HUD overlays are visible and when slid right into Clean Screen Mode.
 */
@Composable
fun ViewerBackgroundScreenShareLayer(
    hostName: String,
    isConnecting: Boolean,
    remoteScreenTrack: MediaStreamTrack?,
    useFillMode: Boolean,
    scrimAlphaFraction: Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("viewer_background_screen_share_layer"),
        contentAlignment = Alignment.Center
    ) {
        if (remoteScreenTrack != null) {
            val scaleMode = if (useFillMode) {
                VideoView.VideoScaleMode.FILL
            } else {
                VideoView.VideoScaleMode.FIT
            }
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        videoScaleMode = scaleMode
                        track = remoteScreenTrack
                    }
                },
                update = { view ->
                    if (view.videoScaleMode != scaleMode) {
                        view.videoScaleMode = scaleMode
                    }
                    if (view.track != remoteScreenTrack) {
                        view.track = remoteScreenTrack
                    }
                },
                onRelease = { view ->
                    view.track = null
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF171E36), Color(0xFF06080F))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color(0xFFF59E0B),
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = if (isConnecting) "Connecting to $hostName's screen..." else "Waiting for $hostName's screen...",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Swipe → anytime for a clean full view",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Translucent vignette scrim for room UI readability (fades to 0 as user slides UI right)
        val clampedScrim = scrimAlphaFraction.coerceIn(0f, 1f)
        if (clampedScrim > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF05070E).copy(alpha = 0.62f * clampedScrim),
                                Color(0xFF05070E).copy(alpha = 0.22f * clampedScrim),
                                Color(0xFF05070E).copy(alpha = 0.34f * clampedScrim),
                                Color(0xFF05070E).copy(alpha = 0.72f * clampedScrim)
                            )
                        )
                    )
            )
        }
    }
}

/**
 * Compact modern floating HUD pill shown inside the room UI while watching screen share in background.
 * Gives instant access to Fit/Fill, one-tap Clear UI (or Swipe ->), and Stop Watching.
 */
@Composable
fun ViewerScreenShareLiveBar(
    hostName: String,
    isConnecting: Boolean,
    useFillMode: Boolean,
    onToggleScaleMode: () -> Unit,
    onClearUiClick: () -> Unit,
    onStopWatching: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .testTag("viewer_screen_share_stage"),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF0B101E).copy(alpha = 0.74f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        color = Color(0xFFF59E0B),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                } else {
                    PulsingLiveDot(color = Color(0xFFEF4444), size = 7.dp)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = if (isConnecting) "Connecting $hostName..." else "$hostName's screen",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Swipe → to clear screen",
                        color = Color(0xFFCBD5E1),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onToggleScaleMode)
                        .testTag("viewer_scale_toggle_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AspectRatio,
                            contentDescription = "Toggle Fit or Fill",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (useFillMode) "Fill" else "Fit",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onClearUiClick)
                        .testTag("viewer_clear_ui_button")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = "Hide room UI",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFEF4444).copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.72f)),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 52.dp, minHeight = 36.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onStopWatching)
                        .testTag("viewer_stop_screen_share_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SoftStopCircleIcon(size = 13.dp, color = Color(0xFFFCA5A5))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Stop",
                            color = Color(0xFFFECACA),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean Screen Mode overlay displayed after swiping right (->) to hide the room HUD.
 * - Tap anywhere to show/hide floating mini controls (auto-hides after 3.5s).
 * - Swipe left (<-) anywhere or tap the subtle edge pill / "Chat" button to slide room UI back in.
 */
@Composable
fun ViewerScreenShareCleanOverlay(
    hostName: String,
    isConnecting: Boolean,
    hasRemoteTrack: Boolean,
    useFillMode: Boolean,
    canUseMic: Boolean,
    isMicOn: Boolean,
    onToggleScaleMode: () -> Unit,
    onToggleMic: () -> Unit,
    onRestoreUi: () -> Unit,
    onStopWatching: () -> Unit,
    modifier: Modifier = Modifier
) {
    var controlsVisible by remember { mutableStateOf(true) }

    LaunchedEffect(controlsVisible, hasRemoteTrack) {
        if (controlsVisible && hasRemoteTrack) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                controlsVisible = !controlsVisible
            }
            .testTag("viewer_screen_share_clean_overlay")
    ) {
        val showHud = controlsVisible || !hasRemoteTrack || isConnecting

        // Subtle persistent edge restore pill when floating controls auto-hide
        AnimatedVisibility(
            visible = !showHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 10.dp, bottomEnd = 10.dp),
                color = Color(0xFF0B101E).copy(alpha = 0.45f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 56.dp)
                    .clip(RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 10.dp, bottomEnd = 10.dp))
                    .clickable(onClick = onRestoreUi)
                    .testTag("viewer_clean_edge_restore_pill")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = "Show room UI",
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Chat",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Top floating live badge
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.68f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF0B101E).copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PulsingLiveDot(color = Color(0xFFEF4444), size = 7.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "$hostName's screen",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF0B101E).copy(alpha = 0.66f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    Text(
                        text = "← Swipe for chat",
                        color = Color(0xFFE2E8F0),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Bottom sleek floating glass control bar
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.74f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(30.dp),
                    color = Color(0xFF101626).copy(alpha = 0.90f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRestoreUi,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.14f),
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("viewer_clean_restore_ui_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Show room chat",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Show UI", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = onToggleScaleMode,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.14f),
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("viewer_clean_scale_toggle")
                        ) {
                            Text(
                                text = if (useFillMode) "Fill" else "Fit",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (canUseMic) {
                            IconButton(
                                onClick = onToggleMic,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isMicOn) Color(0xFFF59E0B) else Color(0xFF334155)
                                    )
                                    .testTag("viewer_clean_mic_button")
                            ) {
                                Icon(
                                    imageVector = if (isMicOn) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                                    contentDescription = if (isMicOn) "Mute mic" else "Unmute mic",
                                    tint = if (isMicOn) Color.Black else Color.White
                                )
                            }
                        }

                        Button(
                            onClick = onStopWatching,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFEF4444),
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("viewer_clean_stop_button")
                        ) {
                            Text("Stop", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
    }
}
