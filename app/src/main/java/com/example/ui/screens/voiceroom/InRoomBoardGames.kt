package com.example.ui.screens.voiceroom

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.games.RoomGameRegistry
import com.example.hub.GameHubRepository
import com.example.hub.HubAvailability
import com.example.hub.HubEmoteEvent
import com.example.hub.HubGameOver
import com.example.hub.HubParsers
import com.example.hub.HubPlayer
import com.example.hub.HubRoomState
import com.example.hub.VroomGamePlayer
import com.example.hub.VroomGameState
import com.example.ui.components.CheapResultConfettiOverlay
import com.example.ui.screens.games.CarromGameBoard
import com.example.ui.screens.games.LudoGameBoard
import com.example.ui.screens.games.SnakesGameBoard
import com.example.ui.screens.games.XoGameBoard
import kotlinx.coroutines.delay
import org.json.JSONObject

private val IN_ROOM_QUICK_EMOTES = listOf("👏", "😂", "🔥", "😮", "❤️", "GG")

@Composable
fun InRoomGameStage(
    vroom: VroomGameState?,
    room: HubRoomState?,
    gameStateJson: JSONObject?,
    gameOver: HubGameOver?,
    recentEmote: HubEmoteEvent?,
    hubAvailability: HubAvailability,
    currentUserId: String,
    soundEnabled: Boolean,
    onToggleSound: () -> Unit,
    onMinimize: () -> Unit,
    onTakeSeat: () -> Unit,
    onStartGame: () -> Unit,
    onLeaveSeat: () -> Unit,
    onCloseGame: () -> Unit,
    onSendAction: (action: JSONObject, onBlocked: () -> Unit) -> Unit,
    onSendEmote: (String) -> Unit,
    onPlayAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val gameId = room?.game ?: vroom?.game ?: return
    val gameTitle = RoomGameRegistry.titleForHubGame(gameId)
    val gameEmoji = RoomGameRegistry.emojiForHubGame(gameId)
    val status = room?.status ?: vroom?.status ?: "waiting"
    val maxPlayers = (room?.max ?: vroom?.max ?: 2).coerceAtLeast(2)
    val hostUid = room?.hostUid?.ifBlank { vroom?.hostUid.orEmpty() } ?: vroom?.hostUid.orEmpty()
    val spectators = maxOf(room?.spectators ?: 0, vroom?.spectators ?: 0)

    val displayPlayers: List<HubPlayer> = remember(room?.players, vroom?.players) {
        val raw = room?.players?.takeIf { it.isNotEmpty() }
            ?: vroom?.players?.map { vp ->
                HubPlayer(
                    uid = vp.uid,
                    name = vp.name,
                    avatar = vp.avatar,
                    level = vp.level,
                    seat = vp.seat,
                    isHost = vp.isHost
                )
            }.orEmpty()
        raw.sortedBy { it.seat }
    }

    val myPlayer = displayPlayers.firstOrNull { it.uid.equals(currentUserId, ignoreCase = true) }
    val isSeated = myPlayer != null && room != null
    val mySeat = if (isSeated) myPlayer!!.seat else -1
    val isHost = currentUserId.isNotBlank() &&
        (hostUid.equals(currentUserId, ignoreCase = true) || myPlayer?.isHost == true)

    var blockedFeedbackTrigger by remember { mutableIntStateOf(0) }

    val xoState = remember(gameId, gameStateJson) {
        if (gameId == "xo" && gameStateJson != null) HubParsers.parseXoState(gameStateJson) else null
    }
    val snakesState = remember(gameId, gameStateJson) {
        if (gameId == "snakes" && gameStateJson != null) HubParsers.parseSnakesState(gameStateJson) else null
    }
    val ludoState = remember(gameId, gameStateJson) {
        if (gameId == "ludo" && gameStateJson != null) HubParsers.parseLudoState(gameStateJson) else null
    }
    val carromState = remember(gameId, gameStateJson) {
        if (gameId == "carrom" && gameStateJson != null) HubParsers.parseCarromState(gameStateJson) else null
    }

    val currentTurnSeat = when (gameId) {
        "xo" -> xoState?.turn ?: 0
        "snakes" -> snakesState?.turn ?: 0
        "ludo" -> ludoState?.turn ?: 0
        "carrom" -> carromState?.turn ?: 0
        else -> 0
    }
    val turnDeadlineMs = when (gameId) {
        "xo" -> xoState?.deadlineMs ?: 0L
        "snakes" -> snakesState?.deadlineMs ?: 0L
        "ludo" -> ludoState?.deadlineMs ?: 0L
        "carrom" -> carromState?.deadlineMs ?: 0L
        else -> 0L
    }
    val turnDurationMs = if (gameId == "carrom") 35_000L else 25_000L

    val resolvedOver = status.equals("over", ignoreCase = true) ||
        gameOver != null ||
        (xoState?.over == true) ||
        (snakesState?.over == true) ||
        (ludoState?.over == true) ||
        (carromState?.over == true)

    val resolvedWinnerSeat = gameOver?.winner
        ?: xoState?.winner
        ?: snakesState?.winner
        ?: ludoState?.winner
        ?: carromState?.winner

    LaunchedEffect(status, currentTurnSeat, mySeat, resolvedOver) {
        if (status.equals("playing", ignoreCase = true) && !resolvedOver && mySeat >= 0 && currentTurnSeat == mySeat) {
            InRoomGameSfx.playTurnStart(soundEnabled)
        }
    }

    LaunchedEffect(resolvedOver) {
        if (resolvedOver) {
            InRoomGameSfx.playWin(soundEnabled)
        }
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color(0xF00F172A),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .testTag("in_room_game_stage")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Stage Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = gameEmoji, fontSize = 18.sp)
                        }
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = gameTitle,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (status.equals("playing", ignoreCase = true)) {
                                        Color(0xFF22C55E).copy(alpha = 0.22f)
                                    } else {
                                        Color(0xFF38BDF8).copy(alpha = 0.20f)
                                    }
                                ) {
                                    Text(
                                        text = if (status.equals("playing", ignoreCase = true)) "LIVE" else "${displayPlayers.size}/$maxPlayers",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (status.equals("playing", ignoreCase = true)) Color(0xFF86EFAC) else Color(0xFF7DD3FC),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (spectators > 0) {
                                Text(
                                    text = stringResource(R.string.room_game_spectators_format, spectators),
                                    fontSize = 10.5.sp,
                                    color = Color.White.copy(alpha = 0.62f)
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val soundDesc = stringResource(
                            if (soundEnabled) R.string.room_game_sound_on else R.string.room_game_sound_off
                        )
                        IconButton(
                            onClick = onToggleSound,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("in_room_game_sound_toggle")
                        ) {
                            StageSoundIcon(
                                enabled = soundEnabled,
                                tint = if (soundEnabled) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.55f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = onMinimize,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("in_room_game_minimize")
                        ) {
                            StageCollapseChevronIcon(
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Calm reconnecting notice inside an already-open stage
                if (hubAvailability != HubAvailability.Available) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .testTag("in_room_game_reconnecting_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFFFBBF24)
                            )
                            Text(
                                text = stringResource(R.string.room_game_reconnecting),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFFDE68A)
                            )
                        }
                    }
                }

                // Scrollable Stage Center
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (status.equals("waiting", ignoreCase = true)) {
                        InRoomWaitingLobby(
                            players = displayPlayers,
                            maxPlayers = maxPlayers,
                            currentUserId = currentUserId,
                            isSeated = isSeated,
                            isHost = isHost,
                            onTakeSeat = onTakeSeat,
                            onStartGame = onStartGame,
                            onLeaveSeat = onLeaveSeat,
                            onCloseGame = onCloseGame
                        )
                    } else {
                        // Seated Players Strip
                        if (displayPlayers.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                displayPlayers.forEach { player ->
                                    val statLabel = when (gameId) {
                                        "xo" -> if (player.seat == 0) "X" else "O"
                                        "carrom" -> "${carromState?.done?.getOrNull(player.seat)?.size ?: 0}/9"
                                        "ludo" -> {
                                            val finished = ludoState?.tokens?.getOrNull(player.seat)?.count { it >= 57 } ?: 0
                                            "$finished/4"
                                        }
                                        "snakes" -> {
                                            val pos = snakesState?.pos?.getOrNull(player.seat) ?: 1
                                            "#$pos"
                                        }
                                        else -> null
                                    }
                                    val activeEmote = recentEmote?.takeIf {
                                        it.uid.isNotBlank() && it.uid.equals(player.uid, ignoreCase = true)
                                    }?.emoji
                                    StagePlayerMiniCard(
                                        player = player,
                                        isMe = player.uid.equals(currentUserId, ignoreCase = true),
                                        isTurn = !resolvedOver && player.seat == currentTurnSeat,
                                        deadlineMs = turnDeadlineMs,
                                        turnDurationMs = turnDurationMs,
                                        statBadge = statLabel,
                                        floatingEmote = activeEmote,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        // Square Board
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            when (gameId) {
                                "xo" -> {
                                    if (xoState != null) {
                                        XoGameBoard(
                                            state = xoState,
                                            mySeat = mySeat,
                                            compactMode = true,
                                            soundEnabled = soundEnabled,
                                            onPlaceCell = { cell ->
                                                onSendAction(JSONObject().put("i", cell)) {}
                                            }
                                        )
                                    } else {
                                        StageBoardLoading()
                                    }
                                }
                                "snakes" -> {
                                    if (snakesState != null) {
                                        SnakesGameBoard(
                                            state = snakesState,
                                            mySeat = mySeat,
                                            compactMode = true,
                                            soundEnabled = soundEnabled,
                                            onRoll = {
                                                onSendAction(JSONObject().put("roll", 1)) {}
                                            }
                                        )
                                    } else {
                                        StageBoardLoading()
                                    }
                                }
                                "ludo" -> {
                                    if (ludoState != null) {
                                        LudoGameBoard(
                                            state = ludoState,
                                            mySeat = mySeat,
                                            compactMode = true,
                                            soundEnabled = soundEnabled,
                                            onRoll = {
                                                onSendAction(JSONObject().put("roll", 1)) {}
                                            },
                                            onMoveToken = { tokenIdx ->
                                                onSendAction(JSONObject().put("t", tokenIdx)) {}
                                            }
                                        )
                                    } else {
                                        StageBoardLoading()
                                    }
                                }
                                "carrom" -> {
                                    if (carromState != null) {
                                        CarromGameBoard(
                                            state = carromState,
                                            mySeat = mySeat,
                                            players = displayPlayers,
                                            blockedFeedbackTrigger = blockedFeedbackTrigger,
                                            compactMode = true,
                                            soundEnabled = soundEnabled,
                                            onShoot = { x, angle, power ->
                                                val act = JSONObject()
                                                    .put("x", x.toDouble())
                                                    .put("angle", angle.toDouble())
                                                    .put("power", power.toDouble())
                                                onSendAction(act) {
                                                    blockedFeedbackTrigger++
                                                }
                                            }
                                        )
                                    } else {
                                        StageBoardLoading()
                                    }
                                }
                            }
                        }

                        // Quick Emote Row (for seated players)
                        if (isSeated) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                            ) {
                                IN_ROOM_QUICK_EMOTES.forEach { emoji ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color.White.copy(alpha = 0.08f),
                                        border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.12f)),
                                        modifier = Modifier
                                            .heightIn(min = 38.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                InRoomGameSfx.playTap(view, soundEnabled)
                                                onSendEmote(emoji)
                                            }
                                            .testTag("in_room_emote_${emoji}")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = emoji,
                                                fontSize = if (emoji == "GG") 11.5.sp else 14.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Stage Footer Controls
                if (!status.equals("waiting", ignoreCase = true)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onMinimize,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("in_room_footer_minimize")
                        ) {
                            Text(
                                text = stringResource(R.string.room_game_minimize),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                        }

                        if (!isSeated && !isHost) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.07f)
                            ) {
                                Text(
                                    text = stringResource(R.string.room_game_watch),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF7DD3FC),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        when {
                            isHost -> {
                                TextButton(
                                    onClick = onCloseGame,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("in_room_footer_close")
                                ) {
                                    Text(
                                        text = stringResource(R.string.room_game_close),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFFCA5A5)
                                    )
                                }
                            }
                            isSeated -> {
                                TextButton(
                                    onClick = onLeaveSeat,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("in_room_footer_leave_seat")
                                ) {
                                    Text(
                                        text = stringResource(R.string.room_game_leave_seat),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFFCA5A5)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (resolvedOver) {
                InRoomWinnerOverlay(
                    mySeat = mySeat,
                    winnerSeat = resolvedWinnerSeat,
                    players = displayPlayers,
                    isHost = isHost,
                    onPlayAgain = onPlayAgain,
                    onClose = if (isHost) onCloseGame else onMinimize
                )
            }
        }
    }
}

@Composable
private fun InRoomWaitingLobby(
    players: List<HubPlayer>,
    maxPlayers: Int,
    currentUserId: String,
    isSeated: Boolean,
    isHost: Boolean,
    onTakeSeat: () -> Unit,
    onStartGame: () -> Unit,
    onLeaveSeat: () -> Unit,
    onCloseGame: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Circular player seat grid
        val slots = (0 until maxPlayers).toList()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top
        ) {
            slots.forEach { seatIdx ->
                val occupant = players.firstOrNull { it.seat == seatIdx } ?: players.getOrNull(seatIdx)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .width(74.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = occupant == null && !isSeated) { onTakeSeat() }
                        .padding(vertical = 4.dp)
                        .testTag("in_room_lobby_seat_$seatIdx")
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(
                                    if (occupant != null) Color.White.copy(alpha = 0.12f)
                                    else Color(0xFF38BDF8).copy(alpha = 0.10f)
                                )
                                .border(
                                    width = if (occupant?.uid.equals(currentUserId, ignoreCase = true)) 2.dp else 1.dp,
                                    color = when {
                                        occupant?.uid.equals(currentUserId, ignoreCase = true) -> Color(0xFF38BDF8)
                                        occupant != null -> Color.White.copy(alpha = 0.25f)
                                        else -> Color(0xFF38BDF8).copy(alpha = 0.45f)
                                    },
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (occupant != null) {
                                if (!occupant.avatar.isNullOrBlank()) {
                                    AsyncImage(
                                        model = occupant.avatar,
                                        contentDescription = occupant.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = occupant.name.take(1).uppercase(),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White
                                    )
                                }
                            } else {
                                Text(
                                    text = "+",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF7DD3FC)
                                )
                            }
                        }

                        if (occupant?.isHost == true) {
                            Box(
                                modifier = Modifier
                                    .offset(x = 2.dp, y = (-2).dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFBBF24))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "H",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color(0xFF090D16)
                                )
                            }
                        }
                    }

                    Text(
                        text = occupant?.name ?: stringResource(R.string.room_game_waiting_slot),
                        fontSize = 11.5.sp,
                        fontWeight = if (occupant != null) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (occupant != null) Color.White else Color.White.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    if (occupant != null) {
                        Text(
                            text = if (occupant.uid.equals(currentUserId, ignoreCase = true)) {
                                stringResource(R.string.games_you_badge)
                            } else {
                                "Lv.${occupant.level}"
                            },
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (occupant.uid.equals(currentUserId, ignoreCase = true)) {
                                Color(0xFF7DD3FC)
                            } else {
                                Color.White.copy(alpha = 0.50f)
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Action Buttons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when {
                !isSeated -> {
                    Button(
                        onClick = onTakeSeat,
                        enabled = players.size < maxPlayers,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF38BDF8),
                            contentColor = Color(0xFF090D16),
                            disabledContainerColor = Color.White.copy(alpha = 0.12f),
                            disabledContentColor = Color.White.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("in_room_take_seat_button")
                    ) {
                        Text(
                            text = stringResource(R.string.room_game_take_seat),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }
                }
                isHost -> {
                    Button(
                        onClick = onStartGame,
                        enabled = players.size >= 2,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFBBF24),
                            contentColor = Color(0xFF090D16),
                            disabledContainerColor = Color.White.copy(alpha = 0.12f),
                            disabledContentColor = Color.White.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("in_room_start_game_button")
                    ) {
                        Text(
                            text = stringResource(R.string.room_game_start),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }
                }
                else -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.room_game_waiting_for_host),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.72f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                }
            }

            if (isHost) {
                OutlinedButton(
                    onClick = onCloseGame,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("in_room_close_game_button")
                ) {
                    Text(
                        text = stringResource(R.string.room_game_close),
                        color = Color(0xFFFCA5A5),
                        fontWeight = FontWeight.Bold
                    )
                }
            } else if (isSeated) {
                OutlinedButton(
                    onClick = onLeaveSeat,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("in_room_leave_seat_button")
                ) {
                    Text(
                        text = stringResource(R.string.room_game_leave_seat),
                        color = Color.White.copy(alpha = 0.85f),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun StagePlayerMiniCard(
    player: HubPlayer,
    isMe: Boolean,
    isTurn: Boolean,
    deadlineMs: Long,
    turnDurationMs: Long,
    statBadge: String?,
    floatingEmote: String?,
    modifier: Modifier = Modifier
) {
    var progress by remember(isTurn, deadlineMs) { mutableFloatStateOf(1f) }

    LaunchedEffect(isTurn, deadlineMs) {
        if (!isTurn || deadlineMs <= 0L) {
            progress = 1f
            return@LaunchedEffect
        }
        while (true) {
            val remaining = (deadlineMs - GameHubRepository.currentServerNowMs()).coerceAtLeast(0L)
            progress = (remaining.toFloat() / turnDurationMs.toFloat()).coerceIn(0f, 1f)
            if (remaining <= 0L) break
            delay(250L)
        }
    }

    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isTurn) Color(0xFFFBBF24).copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f),
            border = BorderStroke(
                width = if (isTurn) 1.2.dp else 0.7.dp,
                color = if (isTurn) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.12f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!player.avatar.isNullOrBlank()) {
                            AsyncImage(
                                model = player.avatar,
                                contentDescription = player.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = player.name.take(1).uppercase(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                    Text(
                        text = if (isMe) stringResource(R.string.games_you_badge) else player.name,
                        fontSize = 10.5.sp,
                        fontWeight = if (isTurn || isMe) FontWeight.Bold else FontWeight.Medium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!statBadge.isNullOrBlank()) {
                        Text(
                            text = statBadge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF7DD3FC)
                        )
                    }
                }
                if (isTurn && deadlineMs > 0L) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .height(2.5.dp)
                                .clip(CircleShape)
                                .background(if (progress < 0.25f) Color(0xFFEF4444) else Color(0xFFFBBF24))
                        )
                    }
                }
            }
        }

        PlayerFloatingEmoteBubble(
            emoji = floatingEmote,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 4.dp, y = (-10).dp)
        )
    }
}

@Composable
private fun StageBoardLoading() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            color = Color(0xFF38BDF8),
            modifier = Modifier.size(30.dp)
        )
    }
}

@Composable
private fun InRoomWinnerOverlay(
    mySeat: Int,
    winnerSeat: Int?,
    players: List<HubPlayer>,
    isHost: Boolean,
    onPlayAgain: () -> Unit,
    onClose: () -> Unit
) {
    val winnerPlayer = winnerSeat?.let { s -> players.firstOrNull { it.seat == s } }
    val iWon = mySeat >= 0 && winnerSeat != null && mySeat == winnerSeat
    val headline = when {
        winnerSeat == null -> stringResource(R.string.games_match_draw)
        iWon -> stringResource(R.string.games_you_won)
        else -> stringResource(R.string.games_winner_format, winnerPlayer?.name ?: "Player")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD9090D16))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center
    ) {
        if (winnerSeat != null) {
            CheapResultConfettiOverlay(modifier = Modifier.fillMaxSize())
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF131D31),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .testTag("in_room_winner_overlay")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (winnerPlayer != null) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFBBF24).copy(alpha = 0.18f))
                            .border(2.dp, Color(0xFFFBBF24), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!winnerPlayer.avatar.isNullOrBlank()) {
                            AsyncImage(
                                model = winnerPlayer.avatar,
                                contentDescription = winnerPlayer.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = winnerPlayer.name.take(1).uppercase(),
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White
                            )
                        }
                    }
                }
                Text(
                    text = headline,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isHost) {
                        Button(
                            onClick = onPlayAgain,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFFBBF24),
                                contentColor = Color(0xFF090D16)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("in_room_play_again_button")
                        ) {
                            Text(
                                text = stringResource(R.string.games_play_again),
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onClose,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("in_room_winner_close_button")
                    ) {
                        Text(
                            text = if (isHost) stringResource(R.string.room_game_close) else stringResource(R.string.room_game_minimize),
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
