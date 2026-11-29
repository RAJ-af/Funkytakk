package com.example.ui.screens.chat

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.call.DirectCallManager
import com.example.call.DirectCallPhase
import com.example.call.DirectCallUiState
import com.example.ui.components.CircleFlag
import com.example.ui.components.RiverFlowBackground
import com.example.ui.components.SecureWindow
import com.example.ui.components.SoftBlockIcon
import com.example.ui.components.SoftCheckIcon
import com.example.ui.components.SoftCloseIcon
import com.example.ui.components.SoftMicIcon
import com.example.ui.components.SoftMicOffIcon
import com.example.ui.components.SoftMinimizeCallIcon
import com.example.ui.components.SoftPhoneCallIcon
import com.example.ui.components.SoftPhoneEndIcon
import com.example.ui.components.SoftShieldIcon
import com.example.ui.components.SoftThreeDotsIcon
import com.example.ui.components.SoftVoiceWaveIcon
import com.example.ui.components.SoftVolumeIcon
import kotlinx.coroutines.launch
import java.util.Locale

private val CALL_REPORT_CATEGORIES = listOf(
    "Spam & Scam",
    "Hate Speech",
    "Harassment",
    "Inappropriate Content / NSFW",
    "Other"
)

/**
 * Full-screen 1:1 Voice Call UI rendered over Daily.co (audio-only).
 * - Uses RiverFlowBackground (pure OLED-black ambient mesh glow).
 * - Sets FLAG_SECURE via SecureWindow(forceAlways = true) to block screenshots & recording.
 * - Top-left minimize icon collapses the call into ReturnToCallBanner.
 * - No recording, no transcript, no add-person button, and never displays E2EE text.
 * - Reserves a top-right structural placeholder slot for a future Notes button.
 */
@Composable
fun DirectCallScreen(
    state: DirectCallUiState,
    onMinimize: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onHangUp: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleMute: () -> Unit,
    onBlockAndHangUp: () -> Unit
) {
    // Enforce FLAG_SECURE strictly while call screen is visible
    SecureWindow(enabled = true, forceAlways = true)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showMoreMenu by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showBlockDialog by remember { mutableStateOf(false) }

    BackHandler {
        when {
            showReportDialog -> showReportDialog = false
            showBlockDialog -> showBlockDialog = false
            showMoreMenu -> showMoreMenu = false
            state.phase == DirectCallPhase.INCOMING_RINGING -> onMinimize()
            state.phase == DirectCallPhase.ENDED -> Unit
            else -> onMinimize()
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "callScreenEffects")
    val ringPulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ringPulse"
    )
    val speakPulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "speakPulse"
    )
    val wavePhaseA by infiniteTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "waveA"
    )
    val wavePhaseB by infiniteTransition.animateFloat(
        initialValue = 0.90f,
        targetValue = 0.34f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 640, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "waveB"
    )

    val isTimerVisible = state.phase == DirectCallPhase.CONNECTED || state.phase == DirectCallPhase.RECONNECTING
    val timerFormatted = remember(state.elapsedSeconds) {
        val mins = state.elapsedSeconds / 60
        val secs = state.elapsedSeconds % 60
        String.format(Locale.US, "%d:%02d", mins, secs)
    }

    val waveLevels = remember(state.phase, state.isMuted, state.isRemoteSpeaking, wavePhaseA, wavePhaseB) {
        when {
            state.phase != DirectCallPhase.CONNECTED -> listOf(0.32f, 0.52f, 0.66f, 0.52f, 0.32f)
            state.isRemoteSpeaking -> listOf(
                (wavePhaseA * 0.72f).coerceIn(0.28f, 1f),
                wavePhaseB,
                ((wavePhaseA + wavePhaseB) * 0.58f).coerceIn(0.4f, 1f),
                wavePhaseA,
                (wavePhaseB * 0.75f).coerceIn(0.25f, 1f)
            )
            state.isMuted -> listOf(0.24f, 0.24f, 0.24f, 0.24f, 0.24f)
            else -> listOf(0.34f, 0.56f, 0.44f, 0.58f, 0.36f)
        }
    }

    val statusSubtext = remember(state.phase, state.statusText) {
        when (state.phase) {
            DirectCallPhase.OUTGOING_RINGING -> state.statusText.ifBlank { "Calling..." }
            DirectCallPhase.INCOMING_RINGING -> "Ringing..."
            DirectCallPhase.CONNECTING -> "Connecting..."
            DirectCallPhase.CONNECTED -> "Connected"
            DirectCallPhase.RECONNECTING -> "Reconnecting..."
            DirectCallPhase.ENDED -> state.statusText.ifBlank { "Call ended" }
            DirectCallPhase.IDLE -> ""
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { /* Consume background touches */ }
    ) {
        RiverFlowBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Sleek frosted Minimize pill on left, reserved 48.dp placeholder slot on right for future Notes button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF14161D).copy(alpha = 0.86f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = state.phase != DirectCallPhase.ENDED) {
                            onMinimize()
                        }
                        .testTag("direct_call_minimize_button")
                        .semantics { contentDescription = "Minimize voice call" }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        SoftMinimizeCallIcon(
                            size = 22.dp,
                            color = Color.White
                        )
                    }
                }

                // Reserved layout slot for a future "Notes" button (not built in V1)
                Spacer(
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("direct_call_notes_placeholder")
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // Center Avatar + Speaking / Ringing Halo + Country Flag Badge
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(188.dp)
            ) {
                // Soft static outer atmosphere ring
                Box(
                    modifier = Modifier
                        .size(152.dp)
                        .clip(CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.06f), CircleShape)
                )

                if (state.phase == DirectCallPhase.OUTGOING_RINGING ||
                    state.phase == DirectCallPhase.INCOMING_RINGING ||
                    state.phase == DirectCallPhase.CONNECTING ||
                    state.phase == DirectCallPhase.RECONNECTING
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val baseR = size.minDimension * 0.37f
                        val expandR = baseR + (size.minDimension * 0.13f * ringPulse)
                        drawCircle(
                            color = Color.White.copy(alpha = (1f - ringPulse) * 0.24f),
                            radius = expandR,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                } else if (state.phase == DirectCallPhase.CONNECTED && state.isRemoteSpeaking) {
                    // Subtle speaking glow ripple around avatar when remote user speaks
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r1 = size.minDimension * 0.37f + (size.minDimension * 0.12f * speakPulse)
                        val r2 = size.minDimension * 0.37f + (size.minDimension * 0.065f * ((speakPulse + 0.45f) % 1f))
                        drawCircle(
                            color = Color(0xFF34D399).copy(alpha = (1f - speakPulse) * 0.38f),
                            radius = r1,
                            style = Stroke(width = 2.4.dp.toPx())
                        )
                        drawCircle(
                            color = Color(0xFFFBBF24).copy(alpha = 0.24f),
                            radius = r2,
                            style = Stroke(width = 1.8.dp.toPx())
                        )
                    }
                }

                val avatarBorderColor by animateColorAsState(
                    targetValue = if (state.isRemoteSpeaking && state.phase == DirectCallPhase.CONNECTED) {
                        Color(0xFF34D399)
                    } else {
                        Color.White.copy(alpha = 0.18f)
                    },
                    animationSpec = tween(220),
                    label = "avatarBorder"
                )

                Box(
                    modifier = Modifier
                        .size(134.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF1F242E), Color(0xFF0E1117))
                            )
                        )
                        .border(2.dp, avatarBorderColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (!state.peerAvatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = state.peerAvatarUrl,
                            contentDescription = state.peerName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = state.peerName.take(1).uppercase(Locale.getDefault()).ifBlank { "U" },
                            color = Color.White,
                            fontSize = 46.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                val cleanCountry = state.peerCountryCode.orEmpty().trim()
                if (cleanCountry.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 22.dp, bottom = 22.dp)
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF050608))
                            .border(2.dp, Color(0xFF050608), CircleShape)
                            .padding(1.5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircleFlag(
                            countryCode = cleanCountry,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Peer name
            Text(
                text = state.peerName.ifBlank { "User" },
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .testTag("direct_call_peer_name")
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Status pill right under name when not actively connected
            if (statusSubtext.isNotBlank() && state.phase != DirectCallPhase.CONNECTED) {
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                ) {
                    Text(
                        text = statusSubtext,
                        color = Color.White.copy(alpha = 0.86f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                            .testTag("direct_call_status_text")
                    )
                }
            }

            // Tabular timer + soft voice wave icon inside sleek obsidian capsule during active/reconnecting call
            if (isTimerVisible) {
                if (state.phase == DirectCallPhase.RECONNECTING) {
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = Color(0xFF101319).copy(alpha = 0.90f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.09f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .testTag("direct_call_timer_row")
                    ) {
                        SoftVoiceWaveIcon(
                            size = 18.dp,
                            color = when {
                                state.isMuted -> Color(0xFF9CA3AF)
                                state.isRemoteSpeaking -> Color(0xFF34D399)
                                else -> Color(0xFFFFD54F)
                            },
                            levels = waveLevels
                        )
                        Text(
                            text = timerFormatted,
                            color = Color.White.copy(alpha = 0.92f),
                            style = TextStyle(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                }
            }

            if (state.isMuted && state.phase != DirectCallPhase.INCOMING_RINGING) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = Color(0xFFEF4444).copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .testTag("direct_call_muted_label")
                    ) {
                        SoftMicOffIcon(size = 13.dp, color = Color(0xFFFCA5A5))
                        Text(
                            text = "Muted",
                            color = Color(0xFFFEE2E2),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1.25f))

            // Bottom Controls
            if (state.phase == DirectCallPhase.INCOMING_RINGING) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 320.dp)
                        .padding(bottom = 18.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(70.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444))
                                .border(2.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                .clickable(onClick = onDecline)
                                .testTag("direct_call_decline_button")
                                .semantics { contentDescription = "Decline call" },
                            contentAlignment = Alignment.Center
                        ) {
                            SoftPhoneEndIcon(size = 30.dp, color = Color.White)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Decline",
                            color = Color.White.copy(alpha = 0.90f),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(70.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF22C55E))
                                .border(2.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                .clickable(onClick = onAccept)
                                .testTag("direct_call_accept_button")
                                .semantics { contentDescription = "Accept call" },
                            contentAlignment = Alignment.Center
                        ) {
                            SoftPhoneCallIcon(size = 28.dp, color = Color.White)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Accept",
                            color = Color.White.copy(alpha = 0.90f),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(36.dp),
                    color = Color(0xFF0E1015).copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                    shadowElevation = 16.dp,
                    modifier = Modifier
                        .widthIn(max = 384.dp)
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // 1. Speaker
                        val speakerBg by animateColorAsState(
                            targetValue = if (state.isSpeakerOn) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.08f),
                            animationSpec = tween(180),
                            label = "speakerBg"
                        )
                        CallControlPillItem(
                            bgColor = speakerBg,
                            label = when {
                                state.isSpeakerOn -> "Speaker"
                                state.isBluetoothConnected -> "BT"
                                else -> "Speaker"
                            },
                            labelColor = if (state.isSpeakerOn) Color(0xFFFFD54F) else Color.White.copy(alpha = 0.72f),
                            contentDescription = if (state.isSpeakerOn) "Turn off speaker" else "Turn on speaker",
                            testTag = "direct_call_speaker_button",
                            onClick = onToggleSpeaker
                        ) {
                            SoftVolumeIcon(
                                size = 23.dp,
                                color = if (state.isSpeakerOn) Color(0xFF14110A) else Color.White
                            )
                        }

                        // 2. Mute (changes color + shows "Muted" label)
                        val muteBg by animateColorAsState(
                            targetValue = if (state.isMuted) Color(0xFFEF4444) else Color.White.copy(alpha = 0.08f),
                            animationSpec = tween(180),
                            label = "muteBg"
                        )
                        CallControlPillItem(
                            bgColor = muteBg,
                            label = if (state.isMuted) "Muted" else "Mute",
                            labelColor = if (state.isMuted) Color(0xFFFCA5A5) else Color.White.copy(alpha = 0.72f),
                            contentDescription = if (state.isMuted) "Unmute microphone" else "Mute microphone",
                            testTag = "direct_call_mute_button",
                            onClick = onToggleMute
                        ) {
                            if (state.isMuted) {
                                SoftMicOffIcon(size = 22.dp, color = Color.White)
                            } else {
                                SoftMicIcon(size = 22.dp, color = Color.White)
                            }
                        }

                        // 3. More (three dots -> Report & Block)
                        Box {
                            CallControlPillItem(
                                bgColor = Color.White.copy(alpha = 0.08f),
                                label = "More",
                                labelColor = Color.White.copy(alpha = 0.72f),
                                contentDescription = "More call options",
                                testTag = "direct_call_more_button",
                                onClick = { showMoreMenu = true }
                            ) {
                                SoftThreeDotsIcon(size = 20.dp, color = Color.White)
                            }

                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                                shape = RoundedCornerShape(18.dp),
                                containerColor = Color(0xFF161922),
                                modifier = Modifier
                                    .widthIn(min = 175.dp)
                                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Report",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    leadingIcon = {
                                        SoftShieldIcon(size = 18.dp, color = Color(0xFFFBBF24))
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        showReportDialog = true
                                    },
                                    modifier = Modifier.testTag("direct_call_report_menu_item")
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    thickness = 0.6.dp,
                                    color = Color.White.copy(alpha = 0.10f)
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Block",
                                            color = Color(0xFFF87171),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    leadingIcon = {
                                        SoftBlockIcon(size = 18.dp, color = Color(0xFFF87171))
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        showBlockDialog = true
                                    },
                                    modifier = Modifier.testTag("direct_call_block_menu_item")
                                )
                            }
                        }

                        // 4. End (red button)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEF4444))
                                    .clickable(onClick = onHangUp)
                                    .testTag("direct_call_end_button")
                                    .semantics { contentDescription = "End call" },
                                contentAlignment = Alignment.Center
                            ) {
                                SoftPhoneEndIcon(size = 26.dp, color = Color.White)
                            }
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = if (state.phase == DirectCallPhase.OUTGOING_RINGING) "Cancel" else "End",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (showReportDialog) {
            CallReportDialog(
                peerName = state.peerName,
                onDismiss = { showReportDialog = false },
                onSubmit = { category, reason ->
                    scope.launch {
                        val res = DirectCallManager.reportActiveCall(context, category, reason)
                        showReportDialog = false
                        res.onSuccess {
                            Toast.makeText(context, "Report submitted", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            Toast.makeText(context, err.message ?: "Could not submit report", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        }

        if (showBlockDialog) {
            AlertDialog(
                onDismissRequest = { showBlockDialog = false },
                containerColor = Color(0xFF161922),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFD1D5DB),
                title = {
                    Text(
                        text = "Block ${state.peerName}?",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                },
                text = {
                    Text(
                        text = "This will end the call right away. Blocked users can no longer message or call you.",
                        fontSize = 14.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showBlockDialog = false
                            onBlockAndHangUp()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFEF4444),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.testTag("direct_call_confirm_block_button")
                    ) {
                        Text("Block & End", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBlockDialog = false }) {
                        Text("Cancel", color = Color(0xFF9CA3AF))
                    }
                }
            )
        }
    }
}

@Composable
private fun CallControlPillItem(
    bgColor: Color,
    label: String,
    labelColor: Color,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(bgColor)
                .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                .clickable(onClick = onClick)
                .testTag(testTag)
                .semantics { this.contentDescription = contentDescription },
            contentAlignment = Alignment.Center
        ) {
            icon()
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = label,
            color = labelColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun CallReportDialog(
    peerName: String,
    onDismiss: () -> Unit,
    onSubmit: (category: String, reason: String) -> Unit
) {
    var selectedCategory by remember { mutableStateOf(CALL_REPORT_CATEGORIES.first()) }
    var reasonText by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = Color(0xFF161922),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFE5E7EB),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SoftShieldIcon(size = 20.dp, color = Color(0xFFFBBF24))
                    Text(
                        text = "Report $peerName",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = !isSubmitting, onClick = onDismiss)
                        .semantics { contentDescription = "Close report dialog" },
                    contentAlignment = Alignment.Center
                ) {
                    SoftCloseIcon(size = 18.dp, color = Color(0xFF9CA3AF))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Select a reason for reporting this call:",
                    fontSize = 13.sp,
                    color = Color(0xFF9CA3AF)
                )
                CALL_REPORT_CATEGORIES.forEach { cat ->
                    val isSelected = selectedCategory == cat
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) Color(0xFFFBBF24).copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.08f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedCategory = cat }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = cat,
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                            if (isSelected) {
                                SoftCheckIcon(size = 16.dp, color = Color(0xFFFBBF24))
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedTextField(
                    value = reasonText,
                    onValueChange = { if (it.length <= 400) reasonText = it },
                    placeholder = {
                        Text("Optional details...", color = Color(0xFF6B7280), fontSize = 13.sp)
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFFBBF24),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                        cursorColor = Color(0xFFFBBF24)
                    ),
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!isSubmitting) {
                        isSubmitting = true
                        onSubmit(selectedCategory, reasonText.trim())
                    }
                },
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFFBBF24),
                    contentColor = Color(0xFF14110A)
                ),
                modifier = Modifier.testTag("direct_call_submit_report_button")
            ) {
                Text(if (isSubmitting) "Sending..." else "Submit Report", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting
            ) {
                Text("Cancel", color = Color(0xFF9CA3AF))
            }
        }
    )
}

/**
 * Green "Return to call" top banner shown across the app whenever the user minimizes
 * an ongoing call with the minimize button.
 */
@Composable
fun ReturnToCallBanner(
    state: DirectCallUiState,
    onExpand: () -> Unit,
    onHangUp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val durationLabel = remember(state.phase, state.elapsedSeconds) {
        when (state.phase) {
            DirectCallPhase.CONNECTED -> {
                val mins = state.elapsedSeconds / 60
                val secs = state.elapsedSeconds % 60
                String.format(Locale.US, "%d:%02d", mins, secs)
            }
            DirectCallPhase.RECONNECTING -> "Reconnecting..."
            DirectCallPhase.CONNECTING -> "Connecting..."
            DirectCallPhase.OUTGOING_RINGING -> "Calling..."
            DirectCallPhase.INCOMING_RINGING -> "Incoming..."
            else -> ""
        }
    }

    Surface(
        color = Color(0xFF16A34A),
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onExpand)
            .testTag("return_to_call_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                SoftPhoneCallIcon(size = 18.dp, color = Color.White)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Return to call · ${state.peerName}",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (durationLabel.isNotBlank()) {
                    Text(
                        text = durationLabel,
                        color = Color.White.copy(alpha = 0.94f),
                        style = TextStyle(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFEF4444))
                        .clickable(onClick = onHangUp)
                        .testTag("return_to_call_end_button")
                        .semantics { contentDescription = "End call" },
                    contentAlignment = Alignment.Center
                ) {
                    SoftPhoneEndIcon(size = 18.dp, color = Color.White)
                }
            }
        }
    }
}
