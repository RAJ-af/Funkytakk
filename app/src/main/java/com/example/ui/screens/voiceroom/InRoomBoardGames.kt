package com.example.ui.screens.voiceroom

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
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
import com.example.games.RoomGameRegistry
import com.example.hub.GameHubRepository
import com.example.hub.HubAvailability
import com.example.hub.HubEmoteEvent
import com.example.hub.HubGameOver
import com.example.hub.HubParsers
import com.example.hub.HubPlayer
import com.example.hub.HubRoomState
import com.example.hub.VroomGameState
import com.example.ui.components.CheapResultConfettiOverlay
import com.example.ui.screens.games.CarromGameBoard
import com.example.ui.screens.games.GameMiniArtworkBadge
import com.example.ui.screens.games.LudoGameBoard
import com.example.ui.screens.games.SnakesGameBoard
import com.example.ui.screens.games.XoGameBoard
import com.example.ui.screens.games.gameAccentColor
import com.example.ui.screens.games.gameArtworkRes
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
    hubHasBots: Boolean = false,
    onToggleSound: () -> Unit,
    onMinimize: () -> Unit,
    onTakeSeat: () -> Unit,
    onAddBot: () -> Unit = {},
    onRemoveBot: () -> Unit = {},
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
    val accent = gameAccentColor(gameId)
    val status = room?.status ?: vroom?.status ?: "waiting"
    val isLobby = status.equals("waiting", ignoreCase = true) || status.equals("lobby", ignoreCase = true)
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
                    isHost = vp.isHost,
                    isBot = vp.isBot
                )
            }.orEmpty()
        raw.sortedBy { it.seat }
    }
    val hasBotPlayer = displayPlayers.any { it.isBot }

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

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("in_room_game_stage")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Sleek floating stage utility strip (title pill + sound & minimize)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0x52090E18),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        GameMiniArtworkBadge(
                            gameId = gameId,
                            accent = accent,
                            cornerRadius = 9.dp,
                            iconSize = 16.dp,
                            modifier = Modifier.size(26.dp)
                        )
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
                                    shape = RoundedCornerShape(100.dp),
                                    color = if (status.equals("playing", ignoreCase = true)) {
                                        Color(0xFFBBEF1F).copy(alpha = 0.18f)
                                    } else {
                                        accent.copy(alpha = 0.18f)
                                    },
                                    border = BorderStroke(
                                        0.7.dp,
                                        if (status.equals("playing", ignoreCase = true)) Color(0xFFBBEF1F).copy(alpha = 0.45f)
                                        else accent.copy(alpha = 0.45f)
                                    )
                                ) {
                                    Text(
                                        text = if (status.equals("playing", ignoreCase = true)) "LIVE" else "${displayPlayers.size}/$maxPlayers",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (status.equals("playing", ignoreCase = true)) Color(0xFFBBEF1F) else Color.White,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (spectators > 0) {
                                Text(
                                    text = stringResource(R.string.room_game_spectators_format, spectators),
                                    fontSize = 10.5.sp,
                                    color = Color.White.copy(alpha = 0.60f)
                                )
                            }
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
                            .semantics { contentDescription = soundDesc }
                            .testTag("in_room_game_sound_toggle")
                    ) {
                        StageSoundIcon(
                            enabled = soundEnabled,
                            tint = if (soundEnabled) Color(0xFFBBEF1F) else Color.White.copy(alpha = 0.56f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onMinimize,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("in_room_game_minimize")
                    ) {
                        StageCollapseChevronIcon(
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

                // One-line Practice no-XP notice under the stage header when a bot is present
                if (hasBotPlayer) {
                    Text(
                        text = stringResource(R.string.room_game_practice_no_xp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF94A3B8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp)
                            .testTag("in_room_practice_no_xp_note")
                    )
                }

                // Calm reconnecting notice inside an already-open stage
                if (hubAvailability != HubAvailability.Available) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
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

                if (isLobby) {
                    InRoomWaitingLobby(
                        gameId = gameId,
                        players = displayPlayers,
                        maxPlayers = maxPlayers,
                        currentUserId = currentUserId,
                        isSeated = isSeated,
                        isHost = isHost,
                        hubHasBots = hubHasBots,
                        onTakeSeat = onTakeSeat,
                        onAddBot = onAddBot,
                        onRemoveBot = onRemoveBot,
                        onStartGame = onStartGame,
                        onLeaveSeat = onLeaveSeat,
                        onCloseGame = onCloseGame,
                        onMinimize = onMinimize,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                } else {
                    // Scrollable Stage Center (playing / ended)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
                                        accentColor = accent,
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
                                            compactMode = false,
                                            soundEnabled = soundEnabled,
                                            onPlaceCell = { cell ->
                                                onSendAction(JSONObject().put("i", cell)) {}
                                            }
                                        )
                                    } else {
                                        StageBoardLoading(accent)
                                    }
                                }
                                "snakes" -> {
                                    if (snakesState != null) {
                                        SnakesGameBoard(
                                            state = snakesState,
                                            mySeat = mySeat,
                                            compactMode = false,
                                            soundEnabled = soundEnabled,
                                            onRoll = {
                                                onSendAction(JSONObject().put("roll", 1)) {}
                                            }
                                        )
                                    } else {
                                        StageBoardLoading(accent)
                                    }
                                }
                                "ludo" -> {
                                    if (ludoState != null) {
                                        LudoGameBoard(
                                            state = ludoState,
                                            mySeat = mySeat,
                                            compactMode = false,
                                            soundEnabled = soundEnabled,
                                            onRoll = {
                                                onSendAction(JSONObject().put("roll", 1)) {}
                                            },
                                            onMoveToken = { tokenIdx ->
                                                onSendAction(JSONObject().put("t", tokenIdx)) {}
                                            }
                                        )
                                    } else {
                                        StageBoardLoading(accent)
                                    }
                                }
                                "carrom" -> {
                                    if (carromState != null) {
                                        CarromGameBoard(
                                            state = carromState,
                                            mySeat = mySeat,
                                            players = displayPlayers,
                                            blockedFeedbackTrigger = blockedFeedbackTrigger,
                                            compactMode = false,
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
                                        StageBoardLoading(accent)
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
                                        color = Color.White.copy(alpha = 0.07f),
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

                    // Stage Footer Controls (playing / ended)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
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
                                shape = RoundedCornerShape(100.dp),
                                color = Color.White.copy(alpha = 0.08f)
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

        if (!isLobby && resolvedOver) {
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

@Composable
private fun YeetalkGameHeroCrest(
    gameId: String,
    gameTitle: String,
    maxPlayers: Int,
    accent: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier.size(132.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.52f), Color.Transparent)
                    ),
                    radius = size.width * 0.52f
                )
            }
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .shadow(14.dp, RoundedCornerShape(28.dp), clip = false)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0xFF0F172A))
                    .border(
                        width = 2.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                Color(0xFFFDE68A),
                                accent,
                                Color.White.copy(alpha = 0.72f)
                            )
                        ),
                        shape = RoundedCornerShape(28.dp)
                    )
            ) {
                Image(
                    painter = painterResource(id = gameArtworkRes(gameId)),
                    contentDescription = gameTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.18f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.25f)
                                )
                            )
                        )
                )
            }
        }

        Text(
            text = gameTitle,
            fontSize = 26.sp,
            fontWeight = FontWeight.Black,
            color = Color(0xFFFDE047),
            letterSpacing = 0.4.sp
        )
        Surface(
            shape = RoundedCornerShape(100.dp),
            color = Color.White.copy(alpha = 0.14f),
            border = BorderStroke(0.85.dp, accent.copy(alpha = 0.52f))
        ) {
            Text(
                text = "${maxPlayers}P Live Board",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.94f),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InRoomWaitingLobby(
    gameId: String,
    players: List<HubPlayer>,
    maxPlayers: Int,
    currentUserId: String,
    isSeated: Boolean,
    isHost: Boolean,
    hubHasBots: Boolean,
    onTakeSeat: () -> Unit,
    onAddBot: () -> Unit,
    onRemoveBot: () -> Unit,
    onStartGame: () -> Unit,
    onLeaveSeat: () -> Unit,
    onCloseGame: () -> Unit,
    onMinimize: () -> Unit,
    modifier: Modifier = Modifier
) {
    val canAddBot = isHost && hubHasBots && players.size < maxPlayers
    val removeBotDesc = stringResource(R.string.cd_room_game_remove_bot)
    val accent = gameAccentColor(gameId)
    val gameTitle = RoomGameRegistry.titleForHubGame(gameId)

    Column(
        modifier = modifier
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        YeetalkGameHeroCrest(
            gameId = gameId,
            gameTitle = gameTitle,
            maxPlayers = maxPlayers,
            accent = accent
        )

        // Airy horizontal 4-seat circular row like Yeetalk Flight Game
        val slots = (0 until maxPlayers).toList()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top
        ) {
            slots.forEach { seatIdx ->
                val occupant = players.firstOrNull { it.seat == seatIdx }
                val isBotOccupant = occupant?.isBot == true
                val isMeOccupant = occupant != null && !isBotOccupant &&
                    occupant.uid.equals(currentUserId, ignoreCase = true)

                val slotModifier = Modifier
                    .width(74.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .let { base ->
                        when {
                            occupant == null && !isSeated -> base.clickable { onTakeSeat() }
                            isHost && isBotOccupant -> base.combinedClickable(
                                onClick = {},
                                onLongClick = onRemoveBot
                            )
                            else -> base
                        }
                    }
                    .padding(vertical = 3.dp)
                    .testTag("in_room_lobby_seat_$seatIdx")

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = slotModifier
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isBotOccupant -> Color(0xFF0E3A4D)
                                        occupant != null -> Color.White.copy(alpha = 0.16f)
                                        else -> Color(0xFF0EA5E9).copy(alpha = 0.34f)
                                    }
                                )
                                .border(
                                    width = if (isMeOccupant || isBotOccupant || occupant == null) 2.2.dp else 1.4.dp,
                                    color = when {
                                        isMeOccupant -> Color(0xFFBBEF1F)
                                        isBotOccupant -> Color(0xFF38BDF8)
                                        occupant != null -> Color.White.copy(alpha = 0.45f)
                                        else -> Color(0xFF7DD3FC).copy(alpha = 0.85f)
                                    },
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                occupant == null -> {
                                    Text(
                                        text = "+",
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White
                                    )
                                }
                                isBotOccupant -> {
                                    BotRobotAvatar(modifier = Modifier.fillMaxSize())
                                }
                                !occupant.avatar.isNullOrBlank() -> {
                                    AsyncImage(
                                        model = occupant.avatar,
                                        contentDescription = occupant.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                else -> {
                                    Text(
                                        text = occupant.name.take(1).uppercase(),
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        if (occupant?.isHost == true) {
                            Box(
                                modifier = Modifier
                                    .offset(x = 2.dp, y = (-2).dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFBBF24))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "H",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color(0xFF090D16)
                                )
                            }
                        } else if (isBotOccupant && isHost) {
                            Box(
                                modifier = Modifier
                                    .offset(x = 3.dp, y = (-3).dp)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEF4444))
                                    .border(1.dp, Color(0xFF0B1018), CircleShape)
                                    .clickable { onRemoveBot() }
                                    .semantics { contentDescription = removeBotDesc }
                                    .testTag("in_room_remove_bot_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "×",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    lineHeight = 11.sp
                                )
                            }
                        }
                    }

                    Text(
                        text = when {
                            occupant == null -> "Player${seatIdx + 1}"
                            isBotOccupant -> occupant.name.ifBlank { stringResource(R.string.room_game_practice_bot) }
                            else -> occupant.name
                        },
                        fontSize = 11.5.sp,
                        fontWeight = if (occupant != null) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (occupant != null) Color.White else Color.White.copy(alpha = 0.80f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )

                    if (isBotOccupant) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF38BDF8).copy(alpha = 0.22f),
                            border = BorderStroke(0.6.dp, Color(0xFF38BDF8).copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = stringResource(R.string.room_game_practice_chip),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF7DD3FC),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    } else if (occupant != null) {
                        Text(
                            text = if (isMeOccupant) {
                                stringResource(R.string.games_you_badge)
                            } else {
                                "Lv.${occupant.level}"
                            },
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isMeOccupant) Color(0xFFBBEF1F) else Color.White.copy(alpha = 0.60f)
                        )
                    }
                }
            }
        }

        // Play with bot chip + dual Yeetalk glowing CTA buttons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (canAddBot) {
                OutlinedButton(
                    onClick = onAddBot,
                    shape = RoundedCornerShape(100.dp),
                    border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.58f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0x470B1E30),
                        contentColor = Color(0xFF7DD3FC)
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .testTag("in_room_play_with_bot_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                    ) {
                        BotRobotAvatar(modifier = Modifier.fillMaxSize())
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.room_game_play_with_bot),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    isHost -> {
                        Button(
                            onClick = onCloseGame,
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF22D3EE),
                                contentColor = Color(0xFF06202A)
                            ),
                            border = BorderStroke(1.5.dp, Color(0xFFA5F3FC)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("in_room_close_game_button")
                        ) {
                            Text(
                                text = stringResource(R.string.room_game_exit),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    isSeated -> {
                        Button(
                            onClick = onLeaveSeat,
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF22D3EE),
                                contentColor = Color(0xFF06202A)
                            ),
                            border = BorderStroke(1.5.dp, Color(0xFFA5F3FC)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("in_room_leave_seat_button")
                        ) {
                            Text(
                                text = stringResource(R.string.room_game_leave_seat),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    else -> {
                        Button(
                            onClick = onMinimize,
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF22D3EE),
                                contentColor = Color(0xFF06202A)
                            ),
                            border = BorderStroke(1.5.dp, Color(0xFFA5F3FC)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("in_room_lobby_minimize_button")
                        ) {
                            Text(
                                text = stringResource(R.string.room_game_exit),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                when {
                    !isSeated -> {
                        Button(
                            onClick = onTakeSeat,
                            enabled = players.size < maxPlayers,
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFFACC15),
                                contentColor = Color(0xFF1F1600),
                                disabledContainerColor = Color.White.copy(alpha = 0.16f),
                                disabledContentColor = Color.White.copy(alpha = 0.48f)
                            ),
                            border = BorderStroke(1.5.dp, Color(0xFFFEF08A)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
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
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFFACC15),
                                contentColor = Color(0xFF1F1600),
                                disabledContainerColor = Color(0xFFFACC15).copy(alpha = 0.42f),
                                disabledContentColor = Color(0xFF1F1600).copy(alpha = 0.65f)
                            ),
                            border = BorderStroke(1.5.dp, Color(0xFFFEF08A)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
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
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(
                                    text = stringResource(R.string.room_game_waiting_for_host),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White.copy(alpha = 0.88f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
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
private fun StagePlayerMiniCard(
    player: HubPlayer,
    isMe: Boolean,
    isTurn: Boolean,
    deadlineMs: Long,
    turnDurationMs: Long,
    statBadge: String?,
    floatingEmote: String?,
    accentColor: Color = Color(0xFFBBEF1F),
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

    val cardBg by animateColorAsState(
        targetValue = if (isTurn) accentColor.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f),
        animationSpec = tween(220),
        label = "stageMiniBg"
    )
    val cardBorder by animateColorAsState(
        targetValue = if (isTurn) accentColor else Color.White.copy(alpha = 0.12f),
        animationSpec = tween(220),
        label = "stageMiniBorder"
    )

    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(13.dp),
            color = cardBg,
            border = BorderStroke(
                width = if (isTurn) 1.2.dp else 0.7.dp,
                color = cardBorder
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
                        when {
                            player.isBot -> {
                                BotRobotAvatar(modifier = Modifier.fillMaxSize())
                            }
                            !player.avatar.isNullOrBlank() -> {
                                AsyncImage(
                                    model = player.avatar,
                                    contentDescription = player.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            else -> {
                                Text(
                                    text = player.name.take(1).uppercase(),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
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
                            color = accentColor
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
                                .background(if (progress < 0.25f) Color(0xFFEF4444) else accentColor)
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
private fun StageBoardLoading(accent: Color = Color(0xFF38BDF8)) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            color = accent,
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
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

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
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(220)) + scaleIn(
                initialScale = 0.90f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
            )
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF131A29),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .testTag("in_room_winner_overlay")
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (winnerPlayer != null) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFBBEF1F).copy(alpha = 0.16f))
                                .border(2.dp, Color(0xFFBBEF1F), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                winnerPlayer.isBot -> {
                                    BotRobotAvatar(modifier = Modifier.fillMaxSize())
                                }
                                !winnerPlayer.avatar.isNullOrBlank() -> {
                                    AsyncImage(
                                        model = winnerPlayer.avatar,
                                        contentDescription = winnerPlayer.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                else -> {
                                    Text(
                                        text = winnerPlayer.name.take(1).uppercase(),
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = headline,
                        fontSize = 19.sp,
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
                                    containerColor = Color(0xFFBBEF1F),
                                    contentColor = Color(0xFF0D0303)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("in_room_play_again_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.games_play_again),
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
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
                                text = if (isHost) stringResource(R.string.room_game_close_short) else stringResource(R.string.room_game_minimize),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotRobotAvatar(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRect(color = Color(0xFF0C2D3E))
        // Antenna
        drawLine(
            color = Color(0xFF7DD3FC),
            start = Offset(w * 0.50f, h * 0.14f),
            end = Offset(w * 0.50f, h * 0.28f),
            strokeWidth = (w * 0.06f).coerceAtLeast(1.5f),
            cap = StrokeCap.Round
        )
        drawCircle(
            color = Color(0xFF38BDF8),
            radius = w * 0.06f,
            center = Offset(w * 0.50f, h * 0.14f)
        )
        // Ears
        drawRoundRect(
            color = Color(0xFF38BDF8),
            topLeft = Offset(w * 0.15f, h * 0.42f),
            size = Size(w * 0.08f, h * 0.20f),
            cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
        )
        drawRoundRect(
            color = Color(0xFF38BDF8),
            topLeft = Offset(w * 0.77f, h * 0.42f),
            size = Size(w * 0.08f, h * 0.20f),
            cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
        )
        // Head
        drawRoundRect(
            color = Color(0xFF7DD3FC),
            topLeft = Offset(w * 0.22f, h * 0.28f),
            size = Size(w * 0.56f, h * 0.48f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
        )
        // Visor
        drawRoundRect(
            color = Color(0xFF0F172A),
            topLeft = Offset(w * 0.29f, h * 0.38f),
            size = Size(w * 0.42f, h * 0.18f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
        )
        // Eyes
        drawCircle(
            color = Color(0xFF38BDF8),
            radius = w * 0.048f,
            center = Offset(w * 0.40f, h * 0.47f)
        )
        drawCircle(
            color = Color(0xFF38BDF8),
            radius = w * 0.048f,
            center = Offset(w * 0.60f, h * 0.47f)
        )
        // Smile / speaker grille
        drawLine(
            color = Color(0xFF0F172A),
            start = Offset(w * 0.39f, h * 0.65f),
            end = Offset(w * 0.61f, h * 0.65f),
            strokeWidth = (w * 0.055f).coerceAtLeast(1.4f),
            cap = StrokeCap.Round
        )
        // Neck / shoulders
        drawRoundRect(
            color = Color(0xFF38BDF8).copy(alpha = 0.85f),
            topLeft = Offset(w * 0.30f, h * 0.80f),
            size = Size(w * 0.40f, h * 0.14f),
            cornerRadius = CornerRadius(w * 0.07f, w * 0.07f)
        )
    }
}
