package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.games.NumberGuessEntry
import com.example.games.NumberGuessGameState
import com.example.games.NumberGuessPlayer
import com.example.games.mapNumberGuessEndReason
import com.example.games.parseIsoTimestampMs
import com.example.realtime.VoiceRoomRealtimeManager
import kotlinx.coroutines.delay

/**
 * Room-wide banner for turn-based Number Guess (both join lobby and live watch/reopen bar).
 */
@Composable
fun NumberGuessRoomBanner(
    gameState: NumberGuessGameState,
    currentUserId: String,
    serverClockOffsetMs: Long,
    isJoining: Boolean,
    isDarkMode: Boolean,
    onJoinClick: () -> Unit,
    onOpenGameClick: () -> Unit
) {
    val isJoined = remember(gameState.players, currentUserId) {
        currentUserId.isNotBlank() && gameState.players.any { it.userId.equals(currentUserId, ignoreCase = true) }
    }
    val joinUntilMs = remember(gameState.joinUntil) { parseIsoTimestampMs(gameState.joinUntil) }
    var secondsLeft by remember(gameState.gameId, gameState.joinUntil, serverClockOffsetMs) {
        mutableIntStateOf(
            if (joinUntilMs == null) 20
            else (((joinUntilMs - (System.currentTimeMillis() + serverClockOffsetMs)) + 999L) / 1000L)
                .toInt()
                .coerceAtLeast(0)
        )
    }

    LaunchedEffect(gameState.gameId, gameState.status, joinUntilMs, serverClockOffsetMs) {
        if (gameState.status != "open" || joinUntilMs == null) return@LaunchedEffect
        while (true) {
            val rem = (((joinUntilMs - (System.currentTimeMillis() + serverClockOffsetMs)) + 999L) / 1000L)
                .toInt()
                .coerceAtLeast(0)
            secondsLeft = rem
            if (rem <= 0) break
            delay(400L)
        }
    }

    val containerColor = if (isDarkMode) Color(0xFF102235) else Color(0xFFEFF6FF)
    val borderColor = Color(0xFF38BDF8).copy(alpha = 0.55f)
    val titleColor = if (isDarkMode) Color.White else Color(0xFF0F172A)
    val subtitleColor = if (isDarkMode) Color(0xFF7DD3FC) else Color(0xFF0369A1)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("number_guess_room_banner"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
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
                        .background(Color(0xFF38BDF8).copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "\uD83D\uDD22", fontSize = 20.sp)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    val headline = when {
                        gameState.status == "open" && isJoined -> "Number Guess • You're in!"
                        gameState.status == "open" -> "Number Guess! Join"
                        else -> "Number Guess • Range ${gameState.lo}–${gameState.hi}"
                    }
                    val turnHolder = gameState.currentPlayerName ?: "Next player"
                    val subline = when {
                        gameState.status == "open" && secondsLeft > 0 ->
                            "Starts in ${secondsLeft}s • ${gameState.players.size} joined"
                        gameState.status == "open" ->
                            "Starting round..."
                        else ->
                            "$turnHolder's turn • Turn ${gameState.turnNo}/40"
                    }
                    Text(
                        text = headline,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subline,
                        fontSize = 11.sp,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (gameState.status == "open" && !isJoined && secondsLeft > 0) {
                Button(
                    onClick = onJoinClick,
                    enabled = !isJoining,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF0284C7),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("number_guess_join_button")
                ) {
                    if (isJoining) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text("Join", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            } else {
                Button(
                    onClick = onOpenGameClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isJoined) Color(0xFF10B981) else Color(0xFF38BDF8),
                        contentColor = if (isJoined) Color.White else Color(0xFF0F172A)
                    ),
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("number_guess_open_button")
                ) {
                    val label = when {
                        gameState.status == "open" && isJoined -> "Lobby"
                        isJoined -> "Play"
                        else -> "Watch"
                    }
                    Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

/**
 * Turn-based Number Guess interactive & spectator overlay (lightweight for Galaxy M02).
 */
@Composable
fun NumberGuessGameOverlay(
    gameState: NumberGuessGameState,
    allGuesses: List<NumberGuessEntry>,
    currentUserId: String,
    serverClockOffsetMs: Long,
    isSubmittingGuess: Boolean,
    lastFeedbackResult: String?,
    lastFeedbackTurnNo: Int,
    onSubmitGuess: (Int) -> Unit,
    onMinimize: () -> Unit
) {
    val isJoinedPlayer = remember(gameState.players, currentUserId) {
        currentUserId.isNotBlank() && gameState.players.any { it.userId.equals(currentUserId, ignoreCase = true) }
    }
    val isMyTurn = gameState.status == "playing" &&
        isJoinedPlayer &&
        !gameState.currentPlayerId.isNullOrBlank() &&
        gameState.currentPlayerId.equals(currentUserId, ignoreCase = true)

    var selectedNumber by remember(gameState.turnNo, gameState.currentPlayerId) {
        mutableStateOf<Int?>(null)
    }

    val takenNumbers = remember(allGuesses) {
        allGuesses.mapNotNull { it.guess }.toSet()
    }

    val turnDeadlineMs = remember(gameState.turnDeadline) { parseIsoTimestampMs(gameState.turnDeadline) }
    val turnTotalMs = (gameState.turnSeconds.coerceIn(5, 60)) * 1000L
    var turnRemainingMs by remember(gameState.gameId, gameState.turnNo, gameState.turnDeadline, serverClockOffsetMs) {
        mutableLongStateOf(
            if (turnDeadlineMs == null) turnTotalMs
            else (turnDeadlineMs - (System.currentTimeMillis() + serverClockOffsetMs)).coerceIn(0L, turnTotalMs)
        )
    }

    LaunchedEffect(gameState.gameId, gameState.status, gameState.turnNo, turnDeadlineMs, serverClockOffsetMs) {
        if (gameState.status != "playing" || turnDeadlineMs == null) return@LaunchedEffect
        while (true) {
            val rem = (turnDeadlineMs - (System.currentTimeMillis() + serverClockOffsetMs)).coerceAtLeast(0L)
            turnRemainingMs = rem
            if (rem <= 0L) break
            delay(150L)
        }
    }

    val turnSecondsLeft = ((turnRemainingMs + 999L) / 1000L).toInt().coerceAtLeast(0)
    val turnFraction = (turnRemainingMs.toFloat() / turnTotalMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)

    // Brief feedback pill on each new guess
    val showFeedbackPill = lastFeedbackResult in setOf("higher", "lower") &&
        lastFeedbackTurnNo >= 0 &&
        (gameState.turnNo - lastFeedbackTurnNo) in 0..1

    BackHandler(onBack = onMinimize)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF070D19), Color(0xFF0F172A), Color(0xFF090E1A))
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("number_guess_game_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onMinimize,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.09f))
                        .testTag("number_guess_minimize_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Minimize game to room",
                        tint = Color.White
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "\uD83D\uDD22 Number Guess",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (gameState.status == "open") {
                            "Waiting for players (${gameState.players.size})..."
                        } else {
                            "Turn ${gameState.turnNo} of 40" + if (!isJoinedPlayer) " • Watching" else ""
                        },
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (turnSecondsLeft <= 4 && gameState.status == "playing") {
                        Color(0xFFEF4444).copy(alpha = 0.2f)
                    } else {
                        Color(0xFF38BDF8).copy(alpha = 0.16f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (turnSecondsLeft <= 4 && gameState.status == "playing") Color(0xFFEF4444) else Color(0xFF38BDF8)
                    )
                ) {
                    Text(
                        text = if (gameState.status == "playing") "${turnSecondsLeft}s" else "Open",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Shrinking Range Bar (1..100 -> lo..hi)
            ShrinkingRangeBar(
                rangeMin = gameState.rangeMin,
                rangeMax = gameState.rangeMax,
                lo = gameState.lo,
                hi = gameState.hi
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Players horizontal strip with active ring timer
            if (gameState.players.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(gameState.players, key = { it.userId }) { player ->
                        val isTurn = gameState.status == "playing" &&
                            !gameState.currentPlayerId.isNullOrBlank() &&
                            player.userId.equals(gameState.currentPlayerId, ignoreCase = true)
                        NumberGuessPlayerChip(
                            player = player,
                            isMe = player.userId.equals(currentUserId, ignoreCase = true),
                            isCurrentTurn = isTurn,
                            turnFraction = if (isTurn) turnFraction else 0f
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Animated Higher / Lower hint pill
            AnimatedVisibility(visible = showFeedbackPill) {
                val isHigher = lastFeedbackResult == "higher"
                val pillColor = if (isHigher) Color(0xFF38BDF8) else Color(0xFFF59E0B)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = pillColor.copy(alpha = 0.2f),
                        border = BorderStroke(1.5.dp, pillColor)
                    ) {
                        Text(
                            text = if (isHigher) "\u25B2 HIGHER" else "\u25BC LOWER",
                            color = pillColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .padding(horizontal = 18.dp, vertical = 6.dp)
                                .testTag("number_guess_hint_pill")
                        )
                    }
                }
            }

            if (isMyTurn) {
                // Interactive 1..100 Grid + Confirm button
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF10B981).copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Text(
                        text = "Your turn! Pick a number between ${gameState.lo} and ${gameState.hi}",
                        color = Color(0xFF6EE7B7),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("number_guess_grid"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(100, key = { it + 1 }) { idx ->
                        val num = idx + 1
                        val isTaken = takenNumbers.contains(num)
                        val inRange = num in gameState.lo..gameState.hi
                        val isSelected = selectedNumber == num

                        val cellBg = when {
                            isTaken -> Color(0xFF111827)
                            isSelected -> Color(0xFF10B981)
                            inRange -> Color(0xFF1E293B)
                            else -> Color(0xFF0F172A)
                        }
                        val cellBorder = when {
                            isTaken -> Color.White.copy(alpha = 0.05f)
                            isSelected -> Color(0xFF6EE7B7)
                            inRange -> Color(0xFF38BDF8).copy(alpha = 0.45f)
                            else -> Color.White.copy(alpha = 0.08f)
                        }
                        val cellText = when {
                            isTaken -> Color(0xFF475569)
                            isSelected -> Color.White
                            inRange -> Color.White
                            else -> Color(0xFF64748B)
                        }

                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(cellBg)
                                .border(if (isSelected) 2.dp else 1.dp, cellBorder, RoundedCornerShape(12.dp))
                                .clickable(enabled = !isTaken && !isSubmittingGuess) {
                                    selectedNumber = num
                                }
                                .testTag("number_cell_$num"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = num.toString(),
                                color = cellText,
                                fontSize = 15.sp,
                                fontWeight = if (isSelected || inRange) FontWeight.ExtraBold else FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = { selectedNumber?.let(onSubmitGuess) },
                    enabled = selectedNumber != null && !isSubmittingGuess,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF10B981),
                        contentColor = Color.White,
                        disabledContainerColor = Color(0xFF1E293B),
                        disabledContentColor = Color(0xFF64748B)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("number_guess_confirm_button")
                ) {
                    if (isSubmittingGuess) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Text(
                            text = selectedNumber?.let { "Confirm Guess: $it" } ?: "Tap a number above",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            } else {
                // Waiting / Spectator Live Feed
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                ) {
                    val waitLabel = if (gameState.status == "open") {
                        "Lobby open — waiting for join window to finish"
                    } else {
                        "Waiting for ${gameState.currentPlayerName ?: "current player"} to guess..."
                    }
                    Text(
                        text = waitLabel,
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }

                Text(
                    text = "Live Guesses",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 6.dp)
                )

                val feed = remember(allGuesses) { allGuesses.asReversed() }
                if (feed.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No guesses yet. First turn is live!",
                            color = Color(0xFF64748B),
                            fontSize = 14.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("number_guess_live_feed"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(feed, key = { "${it.turnNo}_${it.userId}" }) { entry ->
                            NumberGuessFeedRow(
                                entry = entry,
                                players = gameState.players,
                                currentUserId = currentUserId
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShrinkingRangeBar(
    rangeMin: Int,
    rangeMax: Int,
    lo: Int,
    hi: Int
) {
    val span = (rangeMax - rangeMin).coerceAtLeast(1).toFloat()
    val startFraction by animateFloatAsState(
        targetValue = ((lo - rangeMin) / span).coerceIn(0f, 1f),
        animationSpec = tween(250),
        label = "rangeStart"
    )
    val endFraction by animateFloatAsState(
        targetValue = ((hi - rangeMin) / span).coerceIn(0f, 1f),
        animationSpec = tween(250),
        label = "rangeEnd"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Range: $lo — $hi",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "${(hi - lo + 1).coerceAtLeast(1)} left",
                    color = Color(0xFF7DD3FC),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.White.copy(alpha = 0.10f))
            ) {
                val barWidth = maxWidth
                val activeWidth = (barWidth * (endFraction - startFraction).coerceAtLeast(0.03f))
                Box(
                    modifier = Modifier
                        .offset(x = barWidth * startFraction)
                        .width(activeWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF38BDF8), Color(0xFF10B981))
                            )
                        )
                )
            }
        }
    }
}

@Composable
private fun NumberGuessPlayerChip(
    player: NumberGuessPlayer,
    isMe: Boolean,
    isCurrentTurn: Boolean,
    turnFraction: Float
) {
    val bgColor = if (isCurrentTurn) Color(0xFF10B981).copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f)
    val borderColor = if (isCurrentTurn) Color(0xFF10B981) else Color.White.copy(alpha = 0.12f)
    val initial = player.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "P"

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(if (isCurrentTurn) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(32.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isCurrentTurn) {
                    CircularProgressIndicator(
                        progress = { turnFraction },
                        modifier = Modifier.size(32.dp),
                        color = Color(0xFF10B981),
                        trackColor = Color.White.copy(alpha = 0.15f),
                        strokeWidth = 2.5.dp
                    )
                }
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (isCurrentTurn) Color(0xFF10B981) else Color(0xFF334155)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initial,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = if (isMe) "${player.name} (You)" else player.name,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = if (isCurrentTurn) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${player.turnsTaken} turns",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
private fun NumberGuessFeedRow(
    entry: NumberGuessEntry,
    players: List<NumberGuessPlayer>,
    currentUserId: String
) {
    val playerName = remember(entry.userId, players, currentUserId) {
        val base = players.firstOrNull { it.userId.equals(entry.userId, ignoreCase = true) }?.name
            ?: VoiceRoomRealtimeManager.getUserSnippet(entry.userId)?.name
            ?: "Player"
        if (currentUserId.isNotBlank() && entry.userId.equals(currentUserId, ignoreCase = true)) {
            "$base (You)"
        } else base
    }
    val label = when (entry.result) {
        "higher" -> "$playerName said ${entry.guess ?: "?"}: Higher \u25B2"
        "lower" -> "$playerName said ${entry.guess ?: "?"}: Lower \u25BC"
        "correct" -> "$playerName guessed ${entry.guess ?: "?"} — Winner!"
        "timeout" -> "$playerName missed their turn \u23F1"
        else -> "$playerName guessed ${entry.guess ?: "?"}"
    }
    val accent = when (entry.result) {
        "higher" -> Color(0xFF38BDF8)
        "lower" -> Color(0xFFF59E0B)
        "correct" -> Color(0xFF10B981)
        else -> Color(0xFF94A3B8)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "#${entry.turnNo}",
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Winner & revealed-secret modal bottom sheet when Number Guess finishes or is cancelled.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NumberGuessResultSheet(
    state: NumberGuessGameState,
    currentUserId: String,
    isHost: Boolean,
    isDarkMode: Boolean,
    onPlayAgain: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetBg = if (isDarkMode) Color(0xFF0F172A) else Color.White
    val primaryText = if (isDarkMode) Color.White else Color(0xFF0F172A)
    val secondaryText = if (isDarkMode) Color(0xFF94A3B8) else Color(0xFF64748B)
    val cardBg = if (isDarkMode) Color(0xFF1E293B) else Color(0xFFF8FAFC)
    val borderColor = if (isDarkMode) Color.White.copy(alpha = 0.12f) else Color(0xFFE2E8F0)

    val hasWinner = state.status == "finished" && !state.winnerId.isNullOrBlank()
    val iWon = hasWinner && currentUserId.isNotBlank() && state.winnerId.equals(currentUserId, ignoreCase = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("number_guess_result_sheet")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (hasWinner) {
                CheapResultConfettiOverlay(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp)
            ) {
                Text(
                    text = "\uD83D\uDD22 Number Guess Result",
                    color = primaryText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (hasWinner) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFFF59E0B).copy(alpha = if (isDarkMode) 0.24f else 0.16f),
                                        Color(0xFF10B981).copy(alpha = if (isDarkMode) 0.22f else 0.14f)
                                    )
                                )
                            )
                            .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                            .padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "\uD83C\uDFC6", fontSize = 30.sp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (iWon) "You won!" else "Winner: ${state.winnerName ?: "Player"}",
                                    color = primaryText,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Guessed in ${state.turnNo} turns • ${state.players.size} players",
                                    color = secondaryText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(cardBg)
                            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
                            .padding(16.dp)
                    ) {
                        Text(
                            text = mapNumberGuessEndReason(state.endReason),
                            color = primaryText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                state.revealedSecret?.let { secret ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF38BDF8).copy(alpha = 0.14f))
                            .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("number_guess_revealed_secret")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Secret Number",
                                color = if (isDarkMode) Color(0xFF7DD3FC) else Color(0xFF0369A1),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = secret.toString(),
                                color = if (isDarkMode) Color.White else Color(0xFF0F172A),
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isHost) {
                        Button(
                            onClick = onPlayAgain,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF10B981),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("number_guess_play_again_button")
                        ) {
                            Text("Play Again", fontWeight = FontWeight.Bold)
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDarkMode) Color(0xFF334155) else Color(0xFFE2E8F0),
                            contentColor = primaryText
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("number_guess_result_done_button")
                    ) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
