package com.example.ui.screens.games

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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

fun gameAccentColor(gameId: String): Color = when (gameId.lowercase()) {
    "carrom" -> Color(0xFFF59E0B)
    "ludo" -> Color(0xFF38BDF8)
    "snakes" -> Color(0xFF10B981)
    "xo" -> Color(0xFFEC4899)
    else -> Color(0xFF38BDF8)
}

@Composable
fun GameMiniArtworkBadge(
    gameId: String,
    accent: Color = gameAccentColor(gameId),
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    iconSize: Dp = 28.dp
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.24f), accent.copy(alpha = 0.08f))
                )
            )
            .border(0.9.dp, accent.copy(alpha = 0.40f), shape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(iconSize)) {
            val w = size.width
            val h = size.height
            when (gameId.lowercase()) {
                "carrom" -> {
                    drawRoundRect(
                        color = Color(0xFFD97706),
                        topLeft = Offset(w * 0.08f, h * 0.08f),
                        size = Size(w * 0.84f, h * 0.84f),
                        cornerRadius = CornerRadius(w * 0.14f, h * 0.14f),
                        style = Stroke(width = (w * 0.08f).coerceAtLeast(1.6f))
                    )
                    drawCircle(color = Color(0xFFEF4444), radius = w * 0.14f, center = Offset(w * 0.5f, h * 0.5f))
                    drawCircle(color = Color(0xFFFDF8EE), radius = w * 0.10f, center = Offset(w * 0.30f, h * 0.34f))
                    drawCircle(color = Color(0xFF334155), radius = w * 0.10f, center = Offset(w * 0.70f, h * 0.66f))
                }
                "ludo" -> {
                    val half = w * 0.41f
                    val cr = CornerRadius(w * 0.11f, h * 0.11f)
                    drawRoundRect(Color(0xFFEF4444), Offset(w * 0.06f, h * 0.06f), Size(half, half), cr)
                    drawRoundRect(Color(0xFF22C55E), Offset(w * 0.53f, h * 0.06f), Size(half, half), cr)
                    drawRoundRect(Color(0xFF3B82F6), Offset(w * 0.06f, h * 0.53f), Size(half, half), cr)
                    drawRoundRect(Color(0xFFFACC15), Offset(w * 0.53f, h * 0.53f), Size(half, half), cr)
                    drawCircle(Color.White.copy(alpha = 0.92f), radius = w * 0.10f, center = Offset(w * 0.50f, h * 0.50f))
                }
                "snakes" -> {
                    val strokeW = (w * 0.09f).coerceAtLeast(1.8f)
                    drawLine(accent, Offset(w * 0.24f, h * 0.82f), Offset(w * 0.62f, h * 0.18f), strokeWidth = strokeW, cap = StrokeCap.Round)
                    drawLine(accent, Offset(w * 0.44f, h * 0.82f), Offset(w * 0.82f, h * 0.18f), strokeWidth = strokeW, cap = StrokeCap.Round)
                    drawLine(accent.copy(alpha = 0.85f), Offset(w * 0.32f, h * 0.64f), Offset(w * 0.52f, h * 0.64f), strokeWidth = strokeW * 0.8f, cap = StrokeCap.Round)
                    drawLine(accent.copy(alpha = 0.85f), Offset(w * 0.45f, h * 0.42f), Offset(w * 0.65f, h * 0.42f), strokeWidth = strokeW * 0.8f, cap = StrokeCap.Round)
                    drawCircle(Color(0xFFF59E0B), radius = w * 0.12f, center = Offset(w * 0.24f, h * 0.26f))
                }
                else -> {
                    val strokeW = (w * 0.10f).coerceAtLeast(2.0f)
                    drawLine(Color(0xFFEC4899), Offset(w * 0.18f, h * 0.18f), Offset(w * 0.44f, h * 0.44f), strokeWidth = strokeW, cap = StrokeCap.Round)
                    drawLine(Color(0xFFEC4899), Offset(w * 0.44f, h * 0.18f), Offset(w * 0.18f, h * 0.44f), strokeWidth = strokeW, cap = StrokeCap.Round)
                    drawCircle(Color(0xFF38BDF8), radius = w * 0.14f, center = Offset(w * 0.70f, h * 0.70f), style = Stroke(width = strokeW))
                }
            }
        }
    }
}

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
                    color = activeRingColor.copy(alpha = 0.18f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = if (progress < 0.25f) Color(0xFFEF4444) else activeRingColor,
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
                .border(0.9.dp, funkyColors.line, CircleShape),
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
    val cardBg by animateColorAsState(
        targetValue = if (isTurn) highlight.copy(alpha = 0.13f) else funkyColors.glassSurfaceColor(0.86f),
        animationSpec = tween(220),
        label = "playerCardBg"
    )
    val cardBorder by animateColorAsState(
        targetValue = if (isTurn) highlight.copy(alpha = 0.72f) else funkyColors.line,
        animationSpec = tween(220),
        label = "playerCardBorder"
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = cardBg,
        border = BorderStroke(
            width = if (isTurn) 1.2.dp else 0.8.dp,
            color = cardBorder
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
                .clip(RoundedCornerShape(24.dp))
                .background(funkyColors.glassSurfaceColor(0.88f))
                .border(0.8.dp, funkyColors.line, RoundedCornerShape(24.dp))
                .padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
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
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!turnText.isNullOrBlank()) {
                val pillBg by animateColorAsState(
                    targetValue = if (isMyTurn) funkyColors.mango.copy(alpha = 0.20f) else funkyColors.glassSurfaceColor(0.86f),
                    animationSpec = tween(220),
                    label = "turnPillBg"
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = pillBg,
                    border = BorderStroke(
                        0.9.dp,
                        if (isMyTurn) funkyColors.mango.copy(alpha = 0.78f) else funkyColors.line
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isMyTurn) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(funkyColors.mango)
                            )
                        }
                        Text(
                            text = turnText,
                            color = if (isMyTurn) funkyColors.inkAccent else funkyColors.ink,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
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
            .clip(RoundedCornerShape(24.dp))
            .background(funkyColors.glassSurfaceColor(0.88f))
            .border(0.8.dp, funkyColors.line, RoundedCornerShape(24.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GamesEmoteChoices.forEach { emoji ->
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 42.dp, minHeight = 40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(funkyColors.soft.copy(alpha = 0.65f))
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
                color = funkyColors.glassSurfaceColor(0.95f),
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
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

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
            .background(Color.Black.copy(alpha = 0.58f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(220)) + scaleIn(
                initialScale = 0.90f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
            )
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp)
                    .testTag("game_over_card"),
                shape = RoundedCornerShape(28.dp),
                color = funkyColors.surface,
                border = BorderStroke(1.dp, funkyColors.line),
                shadowElevation = 14.dp
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(
                                if (winnerSeat == mySeat) funkyColors.mango.copy(alpha = 0.16f)
                                else funkyColors.soft
                            )
                            .border(
                                1.2.dp,
                                if (winnerSeat == mySeat) funkyColors.mango.copy(alpha = 0.5f) else funkyColors.line,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when {
                                winnerSeat == null -> "🤝"
                                winnerSeat == mySeat -> "🏆"
                                else -> "✨"
                            },
                            fontSize = 30.sp
                        )
                    }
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

@Composable
fun GameDieFace(
    value: Int,
    modifier: Modifier = Modifier,
    accent: Color? = null,
    size: Dp = 46.dp
) {
    val funkyColors = LocalFunkyColors.current
    val highlight = accent ?: funkyColors.mango
    val popScale = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(value) {
        popScale.snapTo(0.76f)
        popScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            )
        )
    }

    val safeValue = value.coerceIn(1, 6)
    val pipColor = funkyColors.ink
    val onePipColor = if (safeValue == 1) Color(0xFFEF4444) else pipColor

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = popScale.value
                scaleY = popScale.value
            }
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        funkyColors.surface,
                        funkyColors.soft.copy(alpha = 0.92f)
                    )
                )
            )
            .border(1.1.dp, highlight.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(7.dp)) {
            val w = this.size.width
            val h = this.size.height
            val pipR = (w * 0.115f).coerceAtLeast(2.2f)
            val left = w * 0.22f
            val midX = w * 0.50f
            val right = w * 0.78f
            val top = h * 0.22f
            val midY = h * 0.50f
            val bottom = h * 0.78f

            val pips: List<Offset> = when (safeValue) {
                1 -> listOf(Offset(midX, midY))
                2 -> listOf(Offset(left, top), Offset(right, bottom))
                3 -> listOf(Offset(left, top), Offset(midX, midY), Offset(right, bottom))
                4 -> listOf(Offset(left, top), Offset(right, top), Offset(left, bottom), Offset(right, bottom))
                5 -> listOf(Offset(left, top), Offset(right, top), Offset(midX, midY), Offset(left, bottom), Offset(right, bottom))
                else -> listOf(
                    Offset(left, top), Offset(right, top),
                    Offset(left, midY), Offset(right, midY),
                    Offset(left, bottom), Offset(right, bottom)
                )
            }
            pips.forEach { center ->
                drawCircle(
                    color = onePipColor,
                    radius = if (safeValue == 1) pipR * 1.25f else pipR,
                    center = center
                )
            }
        }
    }
}
