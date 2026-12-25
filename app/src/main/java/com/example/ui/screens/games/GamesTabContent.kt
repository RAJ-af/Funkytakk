package com.example.ui.screens.games

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.hub.GameActions
import com.example.hub.GameHubRepository
import com.example.hub.HubAck
import com.example.hub.HubAvailability
import com.example.hub.HubClient
import com.example.hub.HubEmoteEvent
import com.example.hub.HubErrorMapper
import com.example.hub.HubParsers
import com.example.hub.HubPlayer
import com.example.hub.HubRoomState
import com.example.hub.HubState
import com.example.ui.components.FunkyBackArrowIcon
import com.example.ui.components.FunkyCopyIcon
import com.example.ui.components.FunkyGamesIcon
import com.example.ui.components.SoftShareIcon
import com.example.ui.theme.LocalFunkyColors
import com.example.util.ToastDeduper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private data class GameCatalogEntry(
    val id: String,
    val titleRes: Int,
    val descRes: Int,
    val accent: Color,
    val supportsCustomSize: Boolean,
    val defaultMax: Int,
    val playerBadge: String
)

private val GAME_CATALOG = listOf(
    GameCatalogEntry(
        id = "carrom",
        titleRes = R.string.game_carrom_title,
        descRes = R.string.game_carrom_desc,
        accent = gameAccentColor("carrom"),
        supportsCustomSize = false,
        defaultMax = 2,
        playerBadge = "2P"
    ),
    GameCatalogEntry(
        id = "ludo",
        titleRes = R.string.game_ludo_title,
        descRes = R.string.game_ludo_desc,
        accent = gameAccentColor("ludo"),
        supportsCustomSize = true,
        defaultMax = 4,
        playerBadge = "2–4P"
    ),
    GameCatalogEntry(
        id = "snakes",
        titleRes = R.string.game_snakes_title,
        descRes = R.string.game_snakes_desc,
        accent = gameAccentColor("snakes"),
        supportsCustomSize = true,
        defaultMax = 2,
        playerBadge = "2–4P"
    ),
    GameCatalogEntry(
        id = "xo",
        titleRes = R.string.game_xo_title,
        descRes = R.string.game_xo_desc,
        accent = gameAccentColor("xo"),
        supportsCustomSize = false,
        defaultMax = 2,
        playerBadge = "2P"
    )
)

@Composable
fun GamesTabContent(
    currentUserId: String,
    onInsideRoomChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hubState by HubClient.state.collectAsState()
    val availability by GameHubRepository.availability.collectAsState()
    val roomState by GameHubRepository.roomState.collectAsState()
    val gameStateJson by GameHubRepository.gameStateJson.collectAsState()
    val gameOver by GameHubRepository.gameOver.collectAsState()
    val searchingGame by GameHubRepository.searchingGame.collectAsState()

    var activeEmoteBanner by remember { mutableStateOf<HubEmoteEvent?>(null) }
    var inlineStartingUpPill by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(hubState) {
        if (hubState is HubState.Ready) {
            inlineStartingUpPill = null
        }
    }

    LaunchedEffect(roomState) {
        onInsideRoomChange(roomState != null)
    }
    DisposableEffect(Unit) {
        onDispose { onInsideRoomChange(false) }
    }

    LaunchedEffect(Unit) {
        GameHubRepository.notices.collect { notice ->
            if (notice.isNotBlank()) {
                Toast.makeText(context, notice, Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(Unit) {
        GameHubRepository.recentEmote.collect { ev ->
            activeEmoteBanner = ev
        }
    }

    LaunchedEffect(activeEmoteBanner) {
        if (activeEmoteBanner != null) {
            delay(2200L)
            activeEmoteBanner = null
        }
    }

    LaunchedEffect(inlineStartingUpPill) {
        if (inlineStartingUpPill != null) {
            delay(4000L)
            inlineStartingUpPill = null
        }
    }

    fun showAckErrorIfMapped(ack: HubAck) {
        if (!ack.ok) {
            if (ack.error == "timeout" || ack.error == "offline" || ack.error == "legacy") {
                inlineStartingUpPill = context.getString(R.string.hub_starting_up_games)
                GameHubRepository.reconnectNow()
                return
            }
            val friendly = HubErrorMapper.mapAckError(context, ack.error)
            if (!friendly.isNullOrBlank()) {
                Toast.makeText(context, friendly, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val isGamesReady = hubState is HubState.Ready && HubClient.hasFeature("games")
    val activeRoom = roomState
    when {
        activeRoom == null && !isGamesReady -> {
            GamesCalmBreakView(
                onRetry = { GameHubRepository.reconnectNow() }
            )
        }
        activeRoom == null -> {
            Box(modifier = Modifier.fillMaxSize()) {
                GamesLobbyView(
                    searchingGame = searchingGame,
                    hubState = hubState,
                    onQuickJoin = { gameId ->
                        if (!HubClient.hasLobbyGameFeature(gameId)) {
                            inlineStartingUpPill = context.getString(R.string.hub_starting_up_games)
                            GameHubRepository.reconnectNow()
                        } else {
                            scope.launch { showAckErrorIfMapped(GameHubRepository.quickJoin(gameId)) }
                        }
                    },
                    onCancelSearch = {
                        scope.launch { GameHubRepository.quickCancel() }
                    },
                    onCreateRoom = { gameId, maxPlayers ->
                        if (!HubClient.hasLobbyGameFeature(gameId)) {
                            inlineStartingUpPill = context.getString(R.string.hub_starting_up_games)
                            GameHubRepository.reconnectNow()
                        } else {
                            scope.launch { showAckErrorIfMapped(GameHubRepository.createRoom(gameId, maxPlayers)) }
                        }
                    },
                    onJoinRoom = { code ->
                        scope.launch { showAckErrorIfMapped(GameHubRepository.joinRoom(code)) }
                    }
                )
                if (inlineStartingUpPill != null) {
                    val fc = LocalFunkyColors.current
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = fc.glassSurfaceColor(0.96f),
                        border = BorderStroke(0.8.dp, fc.line),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 20.dp, vertical = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = fc.mango
                            )
                            Text(
                                text = inlineStartingUpPill!!,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = fc.ink
                            )
                            TextButton(
                                onClick = { GameHubRepository.reconnectNow() },
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.hub_retry_action),
                                    fontWeight = FontWeight.Bold,
                                    color = fc.mango
                                )
                            }
                        }
                    }
                }
            }
        }
        activeRoom.status == "waiting" -> {
            BackHandler {
                scope.launch { GameHubRepository.leaveRoom() }
            }
            GameWaitingRoomView(
                room = activeRoom,
                currentUserId = currentUserId,
                availability = availability,
                onStartGame = {
                    scope.launch { showAckErrorIfMapped(GameHubRepository.startGame()) }
                },
                onLeaveRoom = {
                    scope.launch { GameHubRepository.leaveRoom() }
                }
            )
        }
        else -> {
            BackHandler {
                scope.launch { GameHubRepository.leaveRoom() }
            }
            ActiveGameContainerView(
                room = activeRoom,
                gameStateJson = gameStateJson,
                gameOver = gameOver,
                currentUserId = currentUserId,
                availability = availability,
                activeEmoteBanner = activeEmoteBanner,
                onSendAction = { action, onBlocked ->
                    scope.launch {
                        val ack = GameHubRepository.sendGameAction(action)
                        if (!ack.ok) {
                            when {
                                ack.error?.equals("blocked", ignoreCase = true) == true -> onBlocked()
                                GameActions.isQuietRefusal(ack.error) -> Unit
                                ack.error?.equals("bad_action", ignoreCase = true) == true -> {
                                    ToastDeduper.showOnce(context, "Try again")
                                }
                                else -> showAckErrorIfMapped(ack)
                            }
                        }
                    }
                },
                onSendEmote = { emoji ->
                    scope.launch { GameHubRepository.sendEmote(emoji) }
                },
                onPlayAgain = {
                    scope.launch { showAckErrorIfMapped(GameHubRepository.startGame()) }
                },
                onLeaveRoom = {
                    scope.launch { GameHubRepository.leaveRoom() }
                }
            )
        }
    }
}

@Composable
private fun GamesCalmBreakView(
    onRetry: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp)
            .testTag("games_hub_break_view"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = funkyColors.glassSurfaceColor(0.92f),
            border = BorderStroke(0.8.dp, funkyColors.line),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(funkyColors.soft),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.6.dp,
                        color = funkyColors.mango
                    )
                }
                Text(
                    text = stringResource(R.string.hub_starting_up_games),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = funkyColors.ink,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.hub_starting_up_games_sub),
                    fontSize = 13.5.sp,
                    color = funkyColors.mute,
                    textAlign = TextAlign.Center,
                    lineHeight = 19.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                OutlinedButton(
                    onClick = onRetry,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, funkyColors.line),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("games_starting_up_retry")
                ) {
                    Text(
                        text = stringResource(R.string.hub_retry_action),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.ink
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GamesLobbyView(
    searchingGame: String?,
    hubState: HubState,
    onQuickJoin: (String) -> Unit,
    onCancelSearch: () -> Unit,
    onCreateRoom: (gameId: String, maxPlayers: Int) -> Unit,
    onJoinRoom: (String) -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    var codeInput by remember { mutableStateOf("") }
    var createChooserForGame by remember { mutableStateOf<GameCatalogEntry?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("games_lobby_list"),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Minimalist Yeetalk-style Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.games_hub_title),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink,
                        letterSpacing = (-0.4).sp
                    )
                    Text(
                        text = stringResource(R.string.games_hub_subtitle),
                        fontSize = 13.sp,
                        color = funkyColors.mute
                    )
                }
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = funkyColors.mango.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, funkyColors.mango.copy(alpha = 0.40f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(funkyColors.mango)
                        )
                        Text(
                            text = "${GAME_CATALOG.size} Games",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink
                        )
                    }
                }
            }
        }

        // Active Quick Matchmaking Banner
        if (!searchingGame.isNullOrBlank()) {
            val titleRes = GAME_CATALOG.firstOrNull { it.id == searchingGame }?.titleRes
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = funkyColors.mango.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, funkyColors.mango.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("games_searching_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.4.dp,
                            color = funkyColors.mango
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.games_searching_match),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.ink
                            )
                            if (titleRes != null) {
                                Text(
                                    text = stringResource(titleRes),
                                    fontSize = 12.sp,
                                    color = funkyColors.mute
                                )
                            }
                        }
                        TextButton(
                            onClick = onCancelSearch,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("games_cancel_search_button")
                        ) {
                            Text(
                                text = stringResource(R.string.games_cancel_search),
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.inkAccent
                            )
                        }
                    }
                }
            }
        }

        // Compact Join-by-Code Capsule
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = funkyColors.glassSurfaceColor(0.92f),
                border = BorderStroke(0.8.dp, funkyColors.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(funkyColors.soft),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "#",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black,
                            color = funkyColors.mango
                        )
                    }
                    BasicTextField(
                        value = codeInput,
                        onValueChange = { raw ->
                            val clean = raw.filter { it.isLetterOrDigit() }.uppercase().take(5)
                            codeInput = clean
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                            color = funkyColors.ink
                        ),
                        cursorBrush = SolidColor(funkyColors.mango),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = { if (codeInput.length == 5) onJoinRoom(codeInput) }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("games_join_code_input"),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (codeInput.isEmpty()) {
                                    Text(
                                        text = "${stringResource(R.string.games_join_code)} · ${stringResource(R.string.games_enter_code_hint)}",
                                        fontSize = 13.5.sp,
                                        color = funkyColors.mute
                                    )
                                }
                                inner()
                            }
                        }
                    )

                    Button(
                        onClick = { onJoinRoom(codeInput) },
                        enabled = codeInput.length == 5,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = funkyColors.mango,
                            contentColor = funkyColors.onMango,
                            disabledContainerColor = funkyColors.soft,
                            disabledContentColor = funkyColors.mute
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("games_join_code_submit")
                    ) {
                        Text(
                            text = stringResource(R.string.games_join_action),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // 4 Clean Game Cards
        items(GAME_CATALOG, key = { it.id }) { entry ->
            val gameFeatureReady = com.example.hub.HubProtocolLogic.hasLobbyGameFeature(hubState, entry.id)
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = funkyColors.glassSurfaceColor(0.92f),
                border = BorderStroke(0.9.dp, entry.accent.copy(alpha = 0.34f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("game_card_${entry.id}")
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = gameArtworkRes(entry.id)),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.11f,
                        modifier = Modifier.matchParentSize()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        funkyColors.surface.copy(alpha = 0.88f),
                                        funkyColors.surface.copy(alpha = 0.68f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        GameMiniArtworkBadge(
                            gameId = entry.id,
                            accent = entry.accent,
                            modifier = Modifier.size(54.dp),
                            cornerRadius = 16.dp,
                            iconSize = 30.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(entry.titleRes),
                                    fontSize = 16.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = funkyColors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(100.dp),
                                    color = entry.accent.copy(alpha = 0.14f),
                                    border = BorderStroke(0.6.dp, entry.accent.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = entry.playerBadge,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = entry.accent,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                if (!gameFeatureReady) {
                                    Surface(
                                        shape = RoundedCornerShape(100.dp),
                                        color = funkyColors.soft,
                                        border = BorderStroke(0.6.dp, funkyColors.line)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.hub_starting_up_games),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = funkyColors.mute,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = stringResource(entry.descRes),
                                fontSize = 12.5.sp,
                                color = funkyColors.mute,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onQuickJoin(entry.id) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = funkyColors.mango,
                                contentColor = funkyColors.onMango
                            ),
                            modifier = Modifier
                                .weight(1.3f)
                                .heightIn(min = 48.dp)
                                .testTag("game_quick_match_${entry.id}")
                        ) {
                            Text(
                                text = stringResource(R.string.games_quick_match),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (entry.supportsCustomSize) {
                                    createChooserForGame = entry
                                } else {
                                    onCreateRoom(entry.id, entry.defaultMax)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, funkyColors.line),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("game_create_room_${entry.id}")
                        ) {
                            Text(
                                text = stringResource(R.string.games_create_room),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = funkyColors.ink
                            )
                        }
                    }
                }
            }
            }
        }
    }

    createChooserForGame?.let { entry ->
        ModalBottomSheet(
            onDismissRequest = { createChooserForGame = null },
            containerColor = funkyColors.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp, vertical = 10.dp)
                    .padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "${stringResource(entry.titleRes)} · ${stringResource(R.string.games_max_players_label)}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf(2, 3, 4).forEach { count ->
                        Button(
                            onClick = {
                                createChooserForGame = null
                                onCreateRoom(entry.id, count)
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (count == entry.defaultMax) funkyColors.mango else funkyColors.soft,
                                contentColor = if (count == entry.defaultMax) funkyColors.onMango else funkyColors.ink
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("create_room_max_$count")
                        ) {
                            Text(
                                text = "${count}P",
                                fontSize = 15.sp,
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
private fun GameWaitingRoomView(
    room: HubRoomState,
    currentUserId: String,
    availability: HubAvailability,
    onStartGame: () -> Unit,
    onLeaveRoom: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val funkyColors = LocalFunkyColors.current
    val gameTitleRes = GAME_CATALOG.firstOrNull { it.id == room.game }?.titleRes
    val gameTitle = if (gameTitleRes != null) stringResource(gameTitleRes) else room.game.uppercase()
    val isHost = room.hostUid == currentUserId ||
        room.players.firstOrNull { it.uid == currentUserId }?.isHost == true

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(funkyColors.glassSurfaceColor(0.88f))
                            .border(0.8.dp, funkyColors.line, CircleShape)
                            .clickable { onLeaveRoom() }
                            .testTag("waiting_room_leave_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        FunkyBackArrowIcon(color = funkyColors.ink, modifier = Modifier.size(18.dp))
                    }
                    GameMiniArtworkBadge(
                        gameId = room.game,
                        accent = gameAccentColor(room.game),
                        modifier = Modifier.size(42.dp),
                        cornerRadius = 12.dp,
                        iconSize = 24.dp
                    )
                    Column {
                        Text(
                            text = gameTitle,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink
                        )
                        Text(
                            text = stringResource(R.string.games_players_count_format, room.players.size, room.max),
                            fontSize = 12.sp,
                            color = funkyColors.mute
                        )
                    }
                }
            }

            // Room Code & Share Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = funkyColors.glassSurfaceColor(0.92f),
                border = BorderStroke(0.8.dp, funkyColors.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.games_room_code_label),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.mute
                        )
                        Text(
                            text = room.code,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 4.sp,
                            color = funkyColors.ink,
                            modifier = Modifier.testTag("waiting_room_code")
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(funkyColors.soft)
                                .clickable {
                                    clipboard.setText(AnnotatedString(room.code))
                                    Toast.makeText(context, context.getString(R.string.games_code_copied), Toast.LENGTH_SHORT).show()
                                }
                                .testTag("waiting_room_copy_code"),
                            contentAlignment = Alignment.Center
                        ) {
                            FunkyCopyIcon(color = funkyColors.ink, modifier = Modifier.size(18.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(funkyColors.mango.copy(alpha = 0.18f))
                                .clickable {
                                    val shareText = context.getString(R.string.games_share_invite_format, gameTitle, room.code)
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, null))
                                }
                                .testTag("waiting_room_share_code"),
                            contentAlignment = Alignment.Center
                        ) {
                            SoftShareIcon(size = 18.dp, color = funkyColors.inkAccent)
                        }
                    }
                }
            }

            // Players List (never displays email)
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(room.players, key = { it.uid }) { player ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = funkyColors.glassSurfaceColor(0.88f),
                        border = BorderStroke(0.8.dp, funkyColors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(funkyColors.soft),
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
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        color = funkyColors.ink
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = player.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = funkyColors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (player.uid == currentUserId) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(funkyColors.mango.copy(alpha = 0.20f))
                                                .padding(horizontal = 6.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.games_you_badge),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = funkyColors.inkAccent
                                            )
                                        }
                                    }
                                    if (player.isHost) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(funkyColors.soft)
                                                .padding(horizontal = 6.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.games_host_badge),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = funkyColors.mute
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.games_level_format, player.level),
                                    fontSize = 12.sp,
                                    color = funkyColors.mute
                                )
                            }
                        }
                    }
                }

                val emptySlots = (room.max - room.players.size).coerceAtLeast(0)
                items(emptySlots) { idx ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = funkyColors.soft.copy(alpha = 0.45f),
                        border = BorderStroke(0.8.dp, funkyColors.line.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(funkyColors.soft),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${room.players.size + idx + 1}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = funkyColors.mute
                                )
                            }
                            Text(
                                text = stringResource(R.string.games_waiting_players),
                                fontSize = 13.5.sp,
                                color = funkyColors.mute
                            )
                        }
                    }
                }
            }

            if (isHost) {
                Button(
                    onClick = onStartGame,
                    enabled = room.players.size >= 2,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = funkyColors.mango,
                        contentColor = funkyColors.onMango,
                        disabledContainerColor = funkyColors.soft,
                        disabledContentColor = funkyColors.mute
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("waiting_room_start_button")
                ) {
                    Text(
                        text = stringResource(R.string.games_start_game),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = funkyColors.glassSurfaceColor(0.88f),
                    border = BorderStroke(0.8.dp, funkyColors.line),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.games_waiting_host_start),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = funkyColors.mute,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 15.dp)
                    )
                }
            }
        }

        if (availability == HubAvailability.Unavailable) {
            GameDisconnectedOverlay(onLeave = onLeaveRoom)
        }
    }
}

@Composable
private fun ActiveGameContainerView(
    room: HubRoomState,
    gameStateJson: JSONObject?,
    gameOver: com.example.hub.HubGameOver?,
    currentUserId: String,
    availability: HubAvailability,
    activeEmoteBanner: HubEmoteEvent?,
    onSendAction: (JSONObject, onBlocked: () -> Unit) -> Unit,
    onSendEmote: (String) -> Unit,
    onPlayAgain: () -> Unit,
    onLeaveRoom: () -> Unit
) {
    val funkyColors = LocalFunkyColors.current
    val myPlayer = room.players.firstOrNull { it.uid == currentUserId }
    val mySeat = myPlayer?.seat ?: 0
    val isHost = room.hostUid == currentUserId || myPlayer?.isHost == true

    var showCarromRules by remember { mutableStateOf(false) }
    var blockedFeedbackTrigger by remember { mutableIntStateOf(0) }

    val gameTitleRes = GAME_CATALOG.firstOrNull { it.id == room.game }?.titleRes
    val gameTitle = if (gameTitleRes != null) stringResource(gameTitleRes) else room.game.uppercase()

    // Parse active game state once per update
    val xoState = remember(room.game, gameStateJson) {
        if (room.game == "xo" && gameStateJson != null) HubParsers.parseXoState(gameStateJson) else null
    }
    val snakesState = remember(room.game, gameStateJson) {
        if (room.game == "snakes" && gameStateJson != null) HubParsers.parseSnakesState(gameStateJson) else null
    }
    val ludoState = remember(room.game, gameStateJson) {
        if (room.game == "ludo" && gameStateJson != null) HubParsers.parseLudoState(gameStateJson) else null
    }
    val carromState = remember(room.game, gameStateJson) {
        if (room.game == "carrom" && gameStateJson != null) HubParsers.parseCarromState(gameStateJson) else null
    }

    val currentTurnSeat = when (room.game) {
        "xo" -> xoState?.turn ?: 0
        "snakes" -> snakesState?.turn ?: 0
        "ludo" -> ludoState?.turn ?: 0
        "carrom" -> carromState?.turn ?: 0
        else -> 0
    }
    val turnDeadlineMs = when (room.game) {
        "xo" -> xoState?.deadlineMs ?: 0L
        "snakes" -> snakesState?.deadlineMs ?: 0L
        "ludo" -> ludoState?.deadlineMs ?: 0L
        "carrom" -> carromState?.deadlineMs ?: 0L
        else -> 0L
    }
    val turnDurationMs = when (room.game) {
        "carrom" -> 35_000L
        else -> 25_000L
    }

    val isMyTurn = currentTurnSeat == mySeat
    val activeTurnPlayer = room.players.firstOrNull { it.seat == currentTurnSeat }
    val turnText = if (isMyTurn) {
        stringResource(R.string.games_your_turn)
    } else if (activeTurnPlayer != null) {
        stringResource(R.string.games_opponent_turn_format, activeTurnPlayer.name)
    } else null

    val opponents = room.players.filter { it.seat != mySeat }

    val resolvedOver = gameOver != null ||
        (xoState?.over == true) ||
        (snakesState?.over == true) ||
        (ludoState?.over == true) ||
        (carromState?.over == true)

    val resolvedWinnerSeat = gameOver?.winner
        ?: xoState?.winner
        ?: snakesState?.winner
        ?: ludoState?.winner
        ?: carromState?.winner

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            GameTopHud(
                title = gameTitle,
                roomCode = room.code,
                turnText = turnText,
                isMyTurn = isMyTurn,
                onLeaveClick = onLeaveRoom,
                trailingAction = if (room.game == "carrom") {
                    {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(funkyColors.glassSurfaceColor(0.86f))
                                .border(0.8.dp, funkyColors.line, CircleShape)
                                .clickable { showCarromRules = true }
                                .testTag("carrom_rules_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "?",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                color = funkyColors.ink
                            )
                        }
                    }
                } else null
            )

            // Opponents row
            if (opponents.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    opponents.forEach { opp ->
                        GamePlayerCardCompact(
                            player = opp,
                            isMe = false,
                            isTurn = !resolvedOver && opp.seat == currentTurnSeat,
                            deadlineMs = turnDeadlineMs,
                            turnDurationMs = turnDurationMs,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Center Board Area
            val isActionInFlight by GameHubRepository.isGameActionInFlight.collectAsState()
            val showSlowHint by GameHubRepository.showSlowGameConnectionHint.collectAsState()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                when (room.game) {
                    "xo" -> {
                        if (xoState != null) {
                            XoGameBoard(
                                state = xoState,
                                mySeat = mySeat,
                                onPlaceCell = { cell ->
                                    if (!isActionInFlight) {
                                        onSendAction(GameActions.xoPlace(cell)) {}
                                    }
                                }
                            )
                        } else {
                            CircularProgressIndicator(color = funkyColors.mango)
                        }
                    }
                    "snakes" -> {
                        if (snakesState != null) {
                            SnakesGameBoard(
                                state = snakesState,
                                mySeat = mySeat,
                                onRoll = {
                                    if (!isActionInFlight) {
                                        onSendAction(GameActions.snakesRoll()) {}
                                    }
                                }
                            )
                        } else {
                            CircularProgressIndicator(color = funkyColors.mango)
                        }
                    }
                    "ludo" -> {
                        if (ludoState != null) {
                            LudoGameBoard(
                                state = ludoState,
                                mySeat = mySeat,
                                onRoll = {
                                    if (!isActionInFlight) {
                                        onSendAction(GameActions.ludoRoll()) {}
                                    }
                                },
                                onMoveToken = { tokenIdx ->
                                    if (!isActionInFlight) {
                                        onSendAction(GameActions.ludoMove(tokenIdx)) {}
                                    }
                                }
                            )
                        } else {
                            CircularProgressIndicator(color = funkyColors.mango)
                        }
                    }
                    "carrom" -> {
                        if (carromState != null) {
                            CarromGameBoard(
                                state = carromState,
                                mySeat = mySeat,
                                players = room.players,
                                blockedFeedbackTrigger = blockedFeedbackTrigger,
                                onShoot = { x, angle, power ->
                                    if (!isActionInFlight) {
                                        onSendAction(
                                            GameActions.carromShoot(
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
                            CircularProgressIndicator(color = funkyColors.mango)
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

            // Bottom My Player Card + Emotes
            Column(modifier = Modifier.fillMaxWidth()) {
                if (myPlayer != null) {
                    GamePlayerCardCompact(
                        player = myPlayer,
                        isMe = true,
                        isTurn = !resolvedOver && myPlayer.seat == currentTurnSeat,
                        deadlineMs = turnDeadlineMs,
                        turnDurationMs = turnDurationMs,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                }
                GameEmotesBar(onEmoteClick = onSendEmote)
            }
        }

        FloatingGameEmoteBanner(
            emoteEvent = activeEmoteBanner,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 58.dp)
        )

        if (showCarromRules) {
            CarromRulesSheet(onDismiss = { showCarromRules = false })
        }

        if (resolvedOver) {
            GameOverOverlay(
                mySeat = mySeat,
                winnerSeat = resolvedWinnerSeat,
                players = room.players,
                isHost = isHost,
                onPlayAgain = onPlayAgain,
                onLeave = onLeaveRoom
            )
        }

        if (availability == HubAvailability.Unavailable) {
            GameDisconnectedOverlay(onLeave = onLeaveRoom)
        }
    }
}
