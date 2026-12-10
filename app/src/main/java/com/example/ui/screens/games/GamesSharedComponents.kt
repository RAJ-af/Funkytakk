package com.example.ui.screens.games

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.hub.GameHubRepository
import com.example.hub.HubEmoteEvent
import com.example.hub.HubPlayer
import com.example.ui.components.FunkyBackArrowIcon
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.delay

val GamesEmoteChoices = listOf("👏", "😂", "🔥", "😮", "😭", "👍", "❤️", "GG")

@Composable
fun TurnCountdownAvatar(
    avatarUrl: String?,
    displayName: String,
    isTurn: Boolean,
    deadlineMs: Long,
    turnDurationMs: Long = 25_000L,
    size: Dp = 44.dp,
    ringColor: Color? = null
) {
    val funkyColors = LocalFunkyColors.current
    val activeRingColor = ringColor ?: funkyColors.mango
    var progress by remember(isTurn, deadlineMs) { mutableFloatStateOf(if (isTurn) 1f else 0f) }

    LaunchedEffect(isTurn, deadlineMs) {
        if (!isTurn || deadlineMs <= 0L) {
            progress = 0f
            return@LaunchedEffect
        }
        while (true) {
            val remaining = (deadlineMs - GameHubRepository.currentServerNowMs()).coerceAtLeast(0L)
            progress = (remaining.toFloat() / turnDurationMs.toFloat()).coerceIn(0f, 1f)
            if (remaining <= 0L) break
            delay(80L)
        }
    }

    Box(
        modifier = Modifier.size(size + 8.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isTurn) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawArc(
                    color = activeRingColor.copy(alpha = 0.20f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = activeRingColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(funkyColors.soft)
                .border(1.dp, funkyColors.line, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = displayName.take(1).uppercase(),
                    color = funkyColors.ink,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

@Composable
fun GamePlayerCardCompact(
    player: HubPlayer,
    isMe: Boolean,
    isTurn: Boolean,
    deadlineMs: Long,
    turnDurationMs: Long = 25_000L,
    accentColor: Color? = null,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    val highlight = accentColor ?: funkyColors.mango
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = if (isTurn) highlight.copy(alpha = 0.14f) else funkyColors.glassSurfaceColor(0.86f),
        border = BorderStroke(
            width = if (isTurn) 1.2.dp else 0.8.dp,
            color = if (isTurn) highlight.copy(alpha = 0.72f) else funkyColors.line
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TurnCountdownAvatar(
                avatarUrl = player.avatar,
                displayName = player.name,
                isTurn = isTurn,
                deadlineMs = deadlineMs,
                turnDurationMs = turnDurationMs,
                size = 36.dp,
                ringColor = highlight
            )
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = player.name,
                        color = funkyColors.ink,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isMe) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(funkyColors.mango.copy(alpha = 0.22f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.games_you_badge),
                                color = funkyColors.inkAccent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = stringResource(R.string.games_level_format, player.level),
                        color = funkyColors.mute,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = "· $subtitle",
                            color = if (isTurn) highlight else funkyColors.mute,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GameTopHud(
    title: String,
    roomCode: String?,
    turnText: String?,
    isMyTurn: Boolean,
    onLeaveClick: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val funkyColors = LocalFunkyColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(funkyColors.glassSurfaceColor(0.86f))
                .border(0.8.dp, funkyColors.line, RoundedCornerShape(22.dp))
                .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { onLeaveClick() }
                    .testTag("game_leave_button"),
                contentAlignment = Alignment.Center
            ) {
                FunkyBackArrowIcon(color = funkyColors.ink, modifier = Modifier.size(18.dp))
            }
            Column {
                Text(
                    text = title,
                    color = funkyColors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                if (!roomCode.isNullOrBlank()) {
                    Text(
                        text = roomCode,
                        color = funkyColors.mute,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!turnText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (isMyTurn) funkyColors.mango.copy(alpha = 0.22f) else funkyColors.glassSurfaceColor(0.86f),
                    border = BorderStroke(
                        0.8.dp,
                        if (isMyTurn) funkyColors.mango else funkyColors.line
                    )
                ) {
                    Text(
                        text = turnText,
                        color = if (isMyTurn) funkyColors.inkAccent else funkyColors.ink,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        maxLines = 1
                    )
                }
            }
            trailingAction?.invoke()
        }
    }
}

@Composable
fun GameEmotesBar(
    onEmoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(funkyColors.glassSurfaceColor(0.86f))
            .border(0.8.dp, funkyColors.line, RoundedCornerShape(22.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GamesEmoteChoices.forEach { emoji ->
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 40.dp, minHeight = 36.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(funkyColors.soft.copy(alpha = 0.7f))
                    .clickable { onEmoteClick(emoji) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("game_emote_$emoji"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = emoji,
                    fontSize = if (emoji == "GG") 12.sp else 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
            }
        }
    }
}

@Composable
fun FloatingGameEmoteBanner(
    emoteEvent: HubEmoteEvent?,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    AnimatedVisibility(
        visible = emoteEvent != null,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
        modifier = modifier
    ) {
        if (emoteEvent != null) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = funkyColors.glassSurfaceColor(0.94f),
                border = BorderStroke(1.dp, funkyColors.mango.copy(alpha = 0.55f)),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = emoteEvent.emoji,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = funkyColors.ink
                    )
                    Text(
                        text = emoteEvent.name,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )
                }
            }
        }
    }
}

@Composable
fun GameOverOverlay(
    mySeat: Int,
    winnerSeat: Int?,
    players: List<HubPlayer>,
    isHost: Boolean,
    summaryText: String? = null,
    onPlayAgain: () -> Unit,
    onLeave: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val title = when {
        winnerSeat == null -> stringResource(R.string.games_match_draw)
        winnerSeat == mySeat -> stringResource(R.string.games_you_won)
        else -> stringResource(R.string.games_you_lost)
    }
    val winnerPlayer = winnerSeat?.let { w -> players.firstOrNull { it.seat == w } }
    val subtitle = when {
        winnerSeat != null && winnerPlayer != null && winnerSeat != mySeat ->
            stringResource(R.string.games_winner_format, winnerPlayer.name)
        else -> summaryText
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp)
                .testTag("game_over_card"),
            shape = RoundedCornerShape(26.dp),
            color = funkyColors.surface,
            border = BorderStroke(1.dp, funkyColors.line),
            shadowElevation = 14.dp
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = when {
                        winnerSeat == null -> "🤝"
                        winnerSeat == mySeat -> "🏆"
                        else -> "✨"
                    },
                    fontSize = 40.sp
                )
                Text(
                    text = title,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink,
                    textAlign = TextAlign.Center
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 13.5.sp,
                        color = funkyColors.mute,
                        textAlign = TextAlign.Center
                    )
                }
                if (!summaryText.isNullOrBlank() && summaryText != subtitle) {
                    Text(
                        text = summaryText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = funkyColors.inkAccent,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onLeave,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("game_over_leave_button"),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, funkyColors.line)
                    ) {
                        Text(
                            text = stringResource(R.string.games_leave_room),
                            color = funkyColors.ink,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (isHost) {
                        Button(
                            onClick = onPlayAgain,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("game_over_play_again_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = funkyColors.mango,
                                contentColor = funkyColors.onMango
                            )
                        ) {
                            Text(
                                text = stringResource(R.string.games_play_again),
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GameDisconnectedOverlay(
    onLeave: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    // Auto-return quietly to lobby after 60 s if hub remains unavailable
    LaunchedEffect(Unit) {
        delay(60_000L)
        onLeave()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(funkyColors.bg.copy(alpha = 0.94f))
            .padding(28.dp)
            .testTag("game_disconnected_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            CircularProgressIndicator(
                color = funkyColors.mango,
                strokeWidth = 3.dp,
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = stringResource(R.string.games_connection_lost),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = funkyColors.ink,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.games_reconnecting_return_hint),
                fontSize = 13.sp,
                color = funkyColors.mute,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(
                onClick = onLeave,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, funkyColors.line),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("game_disconnected_leave_button")
            ) {
                Text(
                    text = stringResource(R.string.games_leave_room),
                    color = funkyColors.ink,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
