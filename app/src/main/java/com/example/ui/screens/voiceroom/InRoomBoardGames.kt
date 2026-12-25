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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.foundation.layout.widthIn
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
import com.example.ui.components.PresenceAvatar
import com.example.ui.components.SoftSettingsGearIcon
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
            // Sleek Yeetalk stage utility strip: centered "CLASSIC ⓘ" / game mode + right Sound & Gear/Minimize controls
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x47090E1A))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    GameMiniArtworkBadge(
                        gameId = gameId,
                        accent = accent,
                        cornerRadius = 7.dp,
                        iconSize = 14.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (status.equals("playing", ignoreCase = true)) {
                            "${displayPlayers.size}/$maxPlayers"
                        } else {
                            gameTitle
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 1
                    )
                }

                // Centered "CLASSIC ⓘ" label matching Yeetalk game stage
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .testTag("in_room_game_mode_header")
                ) {
                    Text(
                        text = stringResource(R.string.room_game_classic_label),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 0.8.sp
                    )
                    Box(
                        modifier = Modifier
                            .size(15.dp)
                            .clip(CircleShape)
                            .border(1.1.dp, Color.White.copy(alpha = 0.72f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "!",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) {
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
                        SoftSettingsGearIcon(
                            color = Color.White.copy(alpha = 0.90f),
                            size = 20.dp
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
                        val isActionInFlight by com.example.hub.GameHubRepository.isGameActionInFlight.collectAsState()
                        val showSlowHint by com.example.hub.GameHubRepository.showSlowGameConnectionHint.collectAsState()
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
                                                if (!isActionInFlight) {
                                                    onSendAction(com.example.hub.GameActions.xoPlace(cell)) {}
                                                }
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
                                                if (!isActionInFlight) {
                                                    onSendAction(com.example.hub.GameActions.snakesRoll()) {}
                                                }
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
                                                if (!isActionInFlight) {
                                                    onSendAction(com.example.hub.GameActions.ludoRoll()) {}
                                                }
                                            },
                                            onMoveToken = { tokenIdx ->
                                                if (!isActionInFlight) {
                                                    onSendAction(com.example.hub.GameActions.ludoMove(tokenIdx)) {}
                                                }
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
                                                if (!isActionInFlight) {
                                                    onSendAction(
                                                        com.example.hub.GameActions.carromShoot(
                                                            x = x.toDouble(),
                                                            angle = angle.toDouble(),
                                                            power = power.toDouble()
                                                        )
                                                    ) {
                                                        blockedFeedbackTrigger++
                                                    }
                                                }
                                            }
                                        )
                                    } else {
                                        StageBoardLoading(accent)
                                    }
                                }
                            }
                            if (showSlowHint) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.Black.copy(alpha = 0.72f),
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 8.dp)
                                        .testTag("game_slow_connection_hint")
                                ) {
                                    Text(
                                        text = "Slow connection…",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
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

                    // Yeetalk-style fading "WATCHING" ribbon + Footer Controls
                    if (!isSeated && !isHost) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        0.0f to Color.Transparent,
                                        0.25f to Color(0xA60E2748),
                                        0.50f to Color(0xCC12335E),
                                        0.75f to Color(0xA60E2748),
                                        1.0f to Color.Transparent
                                    )
                                )
                                .padding(vertical = 7.dp)
                                .testTag("in_room_watching_banner"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                YeetalkWatchingEyeIcon(modifier = Modifier.size(18.dp))
                                Text(
                                    text = stringResource(R.string.room_game_watching_banner),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    letterSpacing = 1.sp
                                )
                            }
                        }
                    }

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
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isBotOccupant -> Brush.radialGradient(listOf(Color(0xFF0E7490), Color(0xFF0E3A4D)))
                                        occupant != null -> Brush.radialGradient(listOf(Color(0x33FFFFFF), Color(0x18FFFFFF)))
                                        else -> Brush.radialGradient(listOf(Color(0xFF38BDF8), Color(0xFF0EA5E9), Color(0xFF0284C7)))
                                    }
                                )
                                .border(
                                    width = if (isMeOccupant || isBotOccupant || occupant == null) 2.2.dp else 1.5.dp,
                                    color = when {
                                        isMeOccupant -> Color(0xFFBBEF1F)
                                        isBotOccupant -> Color(0xFF38BDF8)
                                        occupant != null -> Color.White.copy(alpha = 0.72f)
                                        else -> Color(0xFFBAE6FD)
                                    },
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                occupant == null -> {
                                    YeetalkAddPlayerPersonGlyph(
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp)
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
                        color = Color.White,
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
                    }
                }
            }
        }

        // Play with bot chip + Yeetalk Hexagonal Beveled Gold/Cyan CTA Buttons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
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

            if (!isSeated) {
                YeetalkHexBeveledButton(
                    label = stringResource(R.string.room_game_join_the_game),
                    isGold = true,
                    enabled = players.size < maxPlayers,
                    onClick = onTakeSeat,
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .testTag("in_room_take_seat_button")
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        isHost -> {
                            YeetalkHexBeveledButton(
                                label = stringResource(R.string.room_game_exit),
                                isGold = false,
                                enabled = true,
                                onClick = onCloseGame,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("in_room_close_game_button")
                            )
                        }
                        else -> {
                            YeetalkHexBeveledButton(
                                label = stringResource(R.string.room_game_exit),
                                isGold = false,
                                enabled = true,
                                onClick = onLeaveSeat,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("in_room_leave_seat_button")
                            )
                        }
                    }

                    if (isHost) {
                        YeetalkHexBeveledButton(
                            label = stringResource(R.string.room_game_start),
                            isGold = true,
                            enabled = players.size >= 2,
                            onClick = onStartGame,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("in_room_start_game_button")
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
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
private fun YeetalkHexBeveledButton(
    label: String,
    isGold: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fillColors = when {
        !enabled -> listOf(Color(0x66475569), Color(0x66334155))
        isGold -> listOf(Color(0xFFFEF08A), Color(0xFFFACC15), Color(0xFFF59E0B))
        else -> listOf(Color(0xFF67E8F9), Color(0xFF22D3EE), Color(0xFF06B6D4))
    }
    val outerRim = if (isGold) Color(0xFFFACC15) else Color(0xFF22D3EE)
    val innerRim = if (isGold) Color(0xFFFEF9C3) else Color(0xFFCFFAFE)

    Box(
        modifier = modifier
            .heightIn(min = 54.dp)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val inset = h * 0.30f
            fun hexPath(pad: Float): Path = Path().apply {
                val pi = inset - pad * 0.4f
                moveTo(pi, pad)
                lineTo(w - pi, pad)
                lineTo(w - pad, h / 2f)
                lineTo(w - pi, h - pad)
                lineTo(pi, h - pad)
                lineTo(pad, h / 2f)
                close()
            }
            val outer = hexPath(1.5.dp.toPx())
            val inner = hexPath(4.5.dp.toPx())
            drawPath(
                path = outer,
                color = outerRim.copy(alpha = if (enabled) 0.90f else 0.45f),
                style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round)
            )
            drawPath(
                path = inner,
                brush = Brush.verticalGradient(fillColors)
            )
            drawPath(
                path = inner,
                color = innerRim.copy(alpha = if (enabled) 0.92f else 0.45f),
                style = Stroke(width = 1.4.dp.toPx(), join = StrokeJoin.Round)
            )
        }
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (enabled) Color.White else Color.White.copy(alpha = 0.55f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun YeetalkAddPlayerPersonGlyph(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // Person head
        drawCircle(
            color = tint,
            radius = w * 0.17f,
            center = Offset(w * 0.44f, h * 0.34f)
        )
        // Person shoulders
        val body = Path().apply {
            moveTo(w * 0.18f, h * 0.78f)
            quadraticTo(w * 0.20f, h * 0.56f, w * 0.44f, h * 0.56f)
            quadraticTo(w * 0.62f, h * 0.56f, w * 0.66f, h * 0.78f)
            close()
        }
        drawPath(body, color = tint)
        // Plus sign on bottom right
        val sw = w * 0.09f
        drawLine(tint, Offset(w * 0.68f, h * 0.66f), Offset(w * 0.88f, h * 0.66f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.78f, h * 0.56f), Offset(w * 0.78f, h * 0.76f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
private fun YeetalkWatchingEyeIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val eye = Path().apply {
            moveTo(w * 0.08f, h * 0.50f)
            quadraticTo(w * 0.50f, h * 0.12f, w * 0.92f, h * 0.50f)
            quadraticTo(w * 0.50f, h * 0.88f, w * 0.08f, h * 0.50f)
            close()
        }
        drawPath(eye, color = Color.White)
        drawCircle(color = Color(0xFF0E2748), radius = w * 0.15f, center = Offset(w * 0.50f, h * 0.50f))
        drawCircle(color = Color.White, radius = w * 0.055f, center = Offset(w * 0.46f, h * 0.46f))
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
