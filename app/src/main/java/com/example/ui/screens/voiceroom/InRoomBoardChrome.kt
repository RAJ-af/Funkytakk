package com.example.ui.screens.voiceroom

import android.media.AudioManager
import android.media.ToneGenerator
import android.view.SoundEffectConstants
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.games.RoomGameRegistry
import com.example.hub.VroomGameState
import com.example.ui.components.PresenceAvatar
import com.example.ui.screens.ChillRoomMessage
import com.example.ui.screens.ChillRoomSpeaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Lightweight game SFX that never modifies AudioManager mode or interrupts Agora voice audio.
 */
object InRoomGameSfx {
    private val sfxScope = CoroutineScope(Dispatchers.Default)

    fun playTap(view: View?, enabled: Boolean) {
        if (!enabled) return
        runCatching { view?.playSoundEffect(SoundEffectConstants.CLICK) }
    }

    fun playTurnStart(enabled: Boolean) {
        if (!enabled) return
        playToneSafe(ToneGenerator.TONE_PROP_BEEP, 70)
    }

    fun playWin(enabled: Boolean) {
        if (!enabled) return
        playToneSafe(ToneGenerator.TONE_PROP_ACK, 160)
    }

    private fun playToneSafe(toneType: Int, durationMs: Int) {
        sfxScope.launch {
            runCatching {
                val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 18)
                try {
                    tg.startTone(toneType, durationMs)
                    delay(durationMs + 40L)
                } finally {
                    tg.release()
                }
            }
        }
    }
}

/**
 * Compact 44dp single-row speaker strip shown above the expanded Yeetalk board game stage.
 */
@Composable
fun YeetalkCompactSpeakerStrip(
    speakers: List<ChillRoomSpeaker>,
    onSpeakerClick: (ChillRoomSpeaker) -> Unit,
    modifier: Modifier = Modifier
) {
    if (speakers.isEmpty()) return
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .testTag("yeetalk_compact_speaker_strip"),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(speakers, key = { it.userId.ifBlank { it.name } }) { speaker ->
            val speakingActive = speaker.isSpeaking && !speaker.isMuted && !speaker.isHostAway
            val ringColor = when {
                speakingActive -> Color(0xFF38BDF8)
                speaker.isHost -> Color(0xFFFBBF24).copy(alpha = 0.65f)
                else -> Color.White.copy(alpha = 0.22f)
            }
            val desc = speaker.name.ifBlank { "Speaker" }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0x660F172A))
                    .border(1.dp, ringColor, RoundedCornerShape(20.dp))
                    .clickable { onSpeakerClick(speaker) }
                    .padding(start = 3.dp, end = 8.dp, top = 3.dp, bottom = 3.dp)
                    .semantics { contentDescription = desc },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    PresenceAvatar(
                        avatarUrl = speaker.imageUrl,
                        size = 28.dp,
                        isSpeaking = speakingActive,
                        isOnline = !speaker.isHostAway,
                        countryCode = null,
                        userId = speaker.userId,
                        showFlagBadge = false,
                        enableFrameAnimation = false
                    )
                    if (speaker.isMuted || speaker.isHostAway) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0F172A))
                                .border(0.8.dp, Color.White.copy(alpha = 0.4f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEF4444))
                            )
                        }
                    }
                }
                Text(
                    text = speaker.name,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(56.dp)
                )
            }
        }
    }
}

/**
 * Floating translucent Yeetalk banner shown above the bottom bar when a room board game is active
 * while the stage is closed.
 */
@Composable
fun InRoomGameBanner(
    vroom: VroomGameState,
    currentUserId: String,
    isDarkMode: Boolean,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gameTitle = RoomGameRegistry.titleForHubGame(vroom.game)
    val gameEmoji = RoomGameRegistry.emojiForHubGame(vroom.game)
    val isSeated = vroom.players.any { it.uid.equals(currentUserId, ignoreCase = true) }
    val isPlaying = vroom.status.equals("playing", ignoreCase = true)
    val isFull = vroom.players.size >= vroom.max

    val headline = if (isPlaying) {
        stringResource(R.string.room_game_banner_playing_format, gameTitle)
    } else {
        stringResource(R.string.room_game_banner_players_format, gameTitle, vroom.players.size, vroom.max)
    }
    val subText = if (vroom.players.isNotEmpty()) {
        vroom.players.joinToString(", ") { it.name }
    } else {
        stringResource(R.string.room_game_waiting_slot)
    }
    val buttonLabel = when {
        isSeated -> stringResource(R.string.room_game_open)
        !isPlaying && !isFull -> stringResource(R.string.room_game_join)
        else -> stringResource(R.string.room_game_watch)
    }
    val accent = when {
        isSeated -> Color(0xFF38BDF8)
        !isPlaying && !isFull -> Color(0xFF22C55E)
        else -> Color(0xFFFBBF24)
    }

    val containerBg = if (isDarkMode) Color(0xDC0F172A) else Color(0xE8141E30)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = containerBg,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clickable { onActionClick() }
            .testTag("in_room_game_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f))
                    .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(text = gameEmoji, fontSize = 18.sp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headline,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subText,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = onActionClick,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color(0xFF090D16)
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("in_room_game_banner_action")
            ) {
                Text(
                    text = buttonLabel,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

sealed interface InRoomInlinePillState {
    data class Starting(
        val gameId: String,
        val gameTitle: String,
        val maxPlayers: Int
    ) : InRoomInlinePillState

    data object OnlyHost : InRoomInlinePillState

    data class WakingUp(
        val gameId: String,
        val maxPlayers: Int
    ) : InRoomInlinePillState
}

/**
 * Calm inline status pill anchored above the Voice Room bottom bar so board-game taps
 * always respond within 300ms without popups or red error text.
 */
@Composable
fun InRoomGameStatusPill(
    state: InRoomInlinePillState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xEC0F172A),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("in_room_game_status_pill")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (state) {
                is InRoomInlinePillState.Starting -> {
                    androidx.compose.material3.CircularProgressIndicator(
                        color = Color(0xFF38BDF8),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.hub_starting_game_format, state.gameTitle),
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                is InRoomInlinePillState.OnlyHost -> {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFBBF24))
                    )
                    Text(
                        text = stringResource(R.string.hub_only_host_start),
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                is InRoomInlinePillState.WakingUp -> {
                    androidx.compose.material3.CircularProgressIndicator(
                        color = Color(0xFFFBBF24),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.hub_waking_up_games),
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("in_room_game_pill_retry")
                    ) {
                        Text(
                            text = stringResource(R.string.hub_retry_action),
                            color = Color(0xFF38BDF8),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

/**
 * 64dp minimized floating pill docked cleanly below the top header when stage is minimized.
 */
@Composable
fun InRoomGameMiniBar(
    vroom: VroomGameState,
    isMyTurn: Boolean,
    isHost: Boolean,
    isSeated: Boolean,
    onOpen: () -> Unit,
    onCloseOrLeave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gameTitle = RoomGameRegistry.titleForHubGame(vroom.game)
    val gameEmoji = RoomGameRegistry.emojiForHubGame(vroom.game)
    val statusText = when {
        isMyTurn -> stringResource(R.string.games_your_turn)
        vroom.status.equals("playing", ignoreCase = true) ->
            stringResource(R.string.room_game_banner_playing_format, gameTitle)
        else -> "${vroom.players.size}/${vroom.max} players"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xE00F172A),
        border = BorderStroke(
            width = 1.dp,
            color = if (isMyTurn) Color(0xFFFBBF24).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.14f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp, max = 64.dp)
            .padding(horizontal = 12.dp)
            .clickable { onOpen() }
            .testTag("in_room_game_minibar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = gameEmoji, fontSize = 19.sp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = gameTitle,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = statusText,
                    fontSize = 11.sp,
                    fontWeight = if (isMyTurn) FontWeight.Bold else FontWeight.Medium,
                    color = if (isMyTurn) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF38BDF8),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpen() }
                    .testTag("in_room_game_minibar_open")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.room_game_open),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF090D16)
                    )
                }
            }
            if (isHost || isSeated) {
                TextButton(
                    onClick = onCloseOrLeave,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("in_room_game_minibar_exit")
                ) {
                    Text(
                        text = if (isHost) stringResource(R.string.room_game_close) else stringResource(R.string.room_game_leave),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFCA5A5)
                    )
                }
            }
        }
    }
}

/**
 * Compact 3-line translucent chat feed layered cleanly above the bottom bar while game stage is open.
 */
@Composable
fun CompactGameChatOverlay(
    recentMessages: List<ChillRoomMessage>,
    modifier: Modifier = Modifier
) {
    val lines = recentMessages.filter { it.text.isNotBlank() }.take(3).reversed()
    if (lines.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .testTag("compact_game_chat_overlay"),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        horizontalAlignment = Alignment.Start
    ) {
        lines.forEach { msg ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0x78090F1C),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f))
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(
                            SpanStyle(
                                color = Color(0xFF7DD3FC),
                                fontWeight = FontWeight.Bold
                            )
                        ) {
                            append(msg.senderName.ifBlank { "User" })
                            append(": ")
                        }
                        withStyle(SpanStyle(color = Color.White.copy(alpha = 0.92f))) {
                            append(msg.text)
                        }
                    },
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun PlayerFloatingEmoteBubble(
    emoji: String?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = !emoji.isNullOrBlank(),
        enter = fadeIn() + scaleIn(initialScale = 0.7f),
        exit = fadeOut() + scaleOut(targetScale = 0.7f),
        modifier = modifier
    ) {
        Surface(
            shape = CircleShape,
            color = Color(0xEB0F172A),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
            shadowElevation = 4.dp
        ) {
            Text(
                text = emoji.orEmpty(),
                fontSize = 16.sp,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
internal fun StageSoundIcon(
    enabled: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val speakerPath = Path().apply {
            moveTo(w * 0.16f, h * 0.38f)
            lineTo(w * 0.36f, h * 0.38f)
            lineTo(w * 0.56f, h * 0.20f)
            lineTo(w * 0.56f, h * 0.80f)
            lineTo(w * 0.36f, h * 0.62f)
            lineTo(w * 0.16f, h * 0.62f)
            close()
        }
        drawPath(speakerPath, color = tint)
        val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (enabled) {
            drawArc(
                color = tint,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(w * 0.48f, h * 0.28f),
                size = androidx.compose.ui.geometry.Size(w * 0.32f, h * 0.44f),
                style = stroke
            )
        } else {
            drawLine(
                color = tint,
                start = Offset(w * 0.68f, h * 0.34f),
                end = Offset(w * 0.88f, h * 0.66f),
                strokeWidth = w * 0.10f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = tint,
                start = Offset(w * 0.88f, h * 0.34f),
                end = Offset(w * 0.68f, h * 0.66f),
                strokeWidth = w * 0.10f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
internal fun StageCollapseChevronIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.36f)
            lineTo(w * 0.50f, h * 0.66f)
            lineTo(w * 0.78f, h * 0.36f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
