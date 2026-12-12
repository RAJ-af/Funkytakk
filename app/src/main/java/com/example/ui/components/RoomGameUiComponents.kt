package com.example.ui.components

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.games.BoardGameOption
import com.example.games.EmojiSongSubmitResult
import com.example.games.RoomGameRegistry
import com.example.games.RoomGameResultEntry
import com.example.games.RoomGameSession
import com.example.games.RoomGameType
import com.example.games.parseIsoTimestampMs
import kotlinx.coroutines.delay

/**
 * Compact header button shown ONLY to the room host when `room_games_enabled` is true.
 */
@Composable
fun HostGamesHeaderButton(
    hasLiveSession: Boolean,
    cardBgColor: Color,
    cardBorderColor: Color,
    primaryTextColor: Color,
    onClick: () -> Unit
) {
    val bgColor = if (hasLiveSession) Color(0xFF10B981).copy(alpha = 0.18f) else cardBgColor
    val borderColor = if (hasLiveSession) Color(0xFF10B981).copy(alpha = 0.75f) else cardBorderColor
    val iconColor = if (hasLiveSession) Color(0xFF10B981) else primaryTextColor

    Box(
        modifier = Modifier
            .size(48.dp)
            .shadow(2.dp, CircleShape)
            .clip(CircleShape)
            .background(bgColor, CircleShape)
            .border(1.dp, borderColor, CircleShape)
            .clickable(onClick = onClick)
            .testTag("host_room_games_button"),
        contentAlignment = Alignment.Center
    ) {
        SoftGamepadIcon(size = 20.dp, color = iconColor)
    }
}

/**
 * Host bottom sheet listing enabled free score games (e.g. Fruit Slice).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomGamesPickerSheet(
    games: List<RoomGameType>,
    isLoading: Boolean,
    isStarting: Boolean,
    errorMessage: String?,
    isDarkMode: Boolean,
    onSelectGame: (RoomGameType) -> Unit,
    onRetryLoad: () -> Unit,
    onDismiss: () -> Unit,
    hubBoardGamesAvailable: Boolean = false,
    isHubBoardReady: Boolean = true,
    onStartBoardGame: (gameId: String, maxPlayers: Int) -> Unit = { _, _ -> }
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetBg = if (isDarkMode) Color(0xFF0F172A) else Color.White
    val primaryText = if (isDarkMode) Color.White else Color(0xFF0F172A)
    val secondaryText = if (isDarkMode) Color(0xFF94A3B8) else Color(0xFF64748B)
    val cardBg = if (isDarkMode) Color(0xFF1E293B) else Color(0xFFF8FAFC)
    val cardBorder = if (isDarkMode) Color.White.copy(alpha = 0.12f) else Color(0xFFE2E8F0)
    val selectedMaxByGame = remember {
        mutableStateMapOf<String, Int>().apply {
            RoomGameRegistry.boardGameOptions.forEach { put(it.hubId, it.defaultMax) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("room_games_picker_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF10B981).copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    SoftGamepadIcon(size = 22.dp, color = Color(0xFF10B981))
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Party Games",
                        color = primaryText,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Everyone in the room plays together",
                        color = secondaryText,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hubBoardGamesAvailable) {
                    item(key = "board_games_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.room_board_games_header),
                                color = secondaryText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (!isHubBoardReady) {
                                Text(
                                    text = stringResource(R.string.hub_waking_up_games),
                                    color = secondaryText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                    items(RoomGameRegistry.boardGameOptions, key = { "board_${it.hubId}" }) { option ->
                        val chosenMax = selectedMaxByGame[option.hubId] ?: option.defaultMax
                        BoardGamePickerRow(
                            option = option,
                            chosenMax = chosenMax,
                            isStarting = isStarting,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            onSelectMax = { maxP -> selectedMaxByGame[option.hubId] = maxP },
                            onStart = { onStartBoardGame(option.hubId, chosenMax) }
                        )
                    }
                    if (games.isNotEmpty() || isLoading || !errorMessage.isNullOrBlank()) {
                        item(key = "party_games_header") {
                            Text(
                                text = "Quick Party Rounds",
                                color = secondaryText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                            )
                        }
                    }
                }

                when {
                    isLoading -> {
                        item(key = "loading_games") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(96.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = Color(0xFF10B981),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                    !errorMessage.isNullOrBlank() -> {
                        item(key = "error_games") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(cardBg)
                                    .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = errorMessage,
                                    color = primaryText,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = onRetryLoad,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                                ) {
                                    Text("Retry", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    games.isEmpty() && !hubBoardGamesAvailable -> {
                        item(key = "empty_games") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(cardBg)
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No games available right now.",
                                    color = secondaryText,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                    else -> {
                        items(games, key = { "party_${it.key}" }) { game ->
                            val meta = RoomGameRegistry.get(game.key)
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isStarting) { onSelectGame(game) }
                                    .testTag("room_game_option_${game.key}"),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = cardBg),
                                border = BorderStroke(1.dp, cardBorder)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color(0xFF10B981).copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = meta?.emoji ?: "\uD83C\uDFAE",
                                            fontSize = 24.sp
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = game.title,
                                                color = primaryText,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (game.tier == "premium") {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = Color(0xFFF59E0B).copy(alpha = 0.18f),
                                                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.55f))
                                                ) {
                                                    Text(
                                                        text = "\uD83D\uDC51",
                                                        fontSize = 11.sp,
                                                        modifier = Modifier
                                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                                            .testTag("room_game_premium_crown_${game.key}")
                                                    )
                                                }
                                            }
                                        }
                                        val descText = if (game.mode == "turn") {
                                            meta?.subtitle ?: "Turn-based room game"
                                        } else {
                                            "${game.durationSeconds}s round • ${meta?.subtitle ?: "Highest score wins"}"
                                        }
                                        Text(
                                            text = descText,
                                            color = secondaryText,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Button(
                                        onClick = { onSelectGame(game) },
                                        enabled = !isStarting,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF10B981),
                                            contentColor = Color.White
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        if (isStarting) {
                                            CircularProgressIndicator(
                                                color = Color.White,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        } else {
                                            Text("Start", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardGamePickerRow(
    option: BoardGameOption,
    chosenMax: Int,
    isStarting: Boolean,
    primaryText: Color,
    secondaryText: Color,
    cardBg: Color,
    cardBorder: Color,
    onSelectMax: (Int) -> Unit,
    onStart: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("room_board_option_${option.hubId}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF38BDF8).copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = option.emoji, fontSize = 22.sp)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = option.title,
                    color = primaryText,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = option.subtitle,
                    color = secondaryText,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    option.playerCounts.forEach { count ->
                        val selected = chosenMax == count
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) Color(0xFF38BDF8).copy(alpha = 0.22f) else Color.Transparent,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) Color(0xFF38BDF8) else cardBorder
                            ),
                            modifier = Modifier
                                .clickable(enabled = option.playerCounts.size > 1) { onSelectMax(count) }
                                .testTag("room_board_${option.hubId}_${count}p")
                        ) {
                            Text(
                                text = "${count}P",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Color(0xFF38BDF8) else secondaryText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onStart,
                enabled = !isStarting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF38BDF8),
                    contentColor = Color(0xFF090D16)
                ),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("room_board_start_${option.hubId}")
            ) {
                Text(
                    text = stringResource(R.string.room_game_start),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

/**
 * Room-wide banner shown when an open party game session exists.
 */
@Composable
fun RoomGameInviteBanner(
    session: RoomGameSession,
    serverClockOffsetMs: Long,
    hasSubmittedThisSession: Boolean,
    mySubmittedScore: Int?,
    isJoining: Boolean,
    isDarkMode: Boolean,
    onPlayClick: () -> Unit
) {
    val joinUntilMs = remember(session.joinUntil) { parseIsoTimestampMs(session.joinUntil) }
    var secondsLeft by remember(session.id, session.joinUntil, serverClockOffsetMs) {
        mutableStateOf(
            if (joinUntilMs == null) 20
            else (((joinUntilMs - (System.currentTimeMillis() + serverClockOffsetMs)) + 999L) / 1000L)
                .toInt()
                .coerceAtLeast(0)
        )
    }

    LaunchedEffect(session.id, joinUntilMs, serverClockOffsetMs) {
        if (joinUntilMs == null) return@LaunchedEffect
        while (true) {
            val rem = (((joinUntilMs - (System.currentTimeMillis() + serverClockOffsetMs)) + 999L) / 1000L)
                .toInt()
                .coerceAtLeast(0)
            secondsLeft = rem
            if (rem <= 0) break
            delay(500L)
        }
    }

    val containerColor = if (isDarkMode) Color(0xFF0E2923) else Color(0xFFECFDF5)
    val borderColor = Color(0xFF10B981).copy(alpha = 0.55f)
    val titleColor = if (isDarkMode) Color.White else Color(0xFF064E3B)
    val subtitleColor = if (isDarkMode) Color(0xFF6EE7B7) else Color(0xFF047857)
    val emoji = RoomGameRegistry.emojiFor(session.gameType)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("room_game_invite_banner"),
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
                        .background(Color(0xFF10B981).copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = emoji, fontSize = 20.sp)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    val headline = when {
                        hasSubmittedThisSession -> "${session.title} • Waiting for others..."
                        secondsLeft > 0 -> "${session.title} is starting. Play!"
                        else -> "${session.title} round in progress"
                    }
                    val subline = when {
                        hasSubmittedThisSession ->
                            "Your score: ${mySubmittedScore ?: 0} • Results coming soon"
                        secondsLeft > 0 ->
                            "Join closes in ${secondsLeft}s • ${session.durationSeconds}s run"
                        else ->
                            "Join closed • Waiting for results"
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

            if (!hasSubmittedThisSession && secondsLeft > 0) {
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onPlayClick,
                    enabled = !isJoining,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF10B981),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("room_game_play_button")
                ) {
                    if (isJoining) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text("Play", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

/**
 * Overlay card shown after submitting a score until `room_game_sessions.status == "finished"`.
 */
@Composable
fun RoomGameWaitingCard(
    gameTitle: String,
    submittedScore: Int,
    rankSoFar: Int?,
    emojiSongSummary: EmojiSongSubmitResult? = null,
    isSubmitting: Boolean,
    isDarkMode: Boolean,
    onMinimize: () -> Unit
) {
    val bgColor = if (isDarkMode) Color(0xFF1E293B) else Color.White
    val primaryText = if (isDarkMode) Color.White else Color(0xFF0F172A)
    val secondaryText = if (isDarkMode) Color(0xFF94A3B8) else Color(0xFF64748B)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .testTag("room_game_waiting_card"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = bgColor,
            shadowElevation = 16.dp,
            border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(
                    color = Color(0xFF10B981),
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = if (isSubmitting) "Submitting..." else "Waiting for others...",
                    color = primaryText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (emojiSongSummary != null && !isSubmitting) {
                    Text(
                        text = "${emojiSongSummary.score} pts • ${emojiSongSummary.correctCount} of ${emojiSongSummary.totalQuestions} correct" +
                            (rankSoFar?.let { " • #$it so far" } ?: ""),
                        color = secondaryText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("emoji_song_summary_text")
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    val resultsByQ = remember(emojiSongSummary.results) {
                        emojiSongSummary.results.associateBy { it.q }
                    }
                    val markList = remember(emojiSongSummary) {
                        val ids = emojiSongSummary.questionOrderIds
                        if (ids.isNotEmpty()) {
                            ids.take(8).map { qid -> resultsByQ[qid]?.correct == true }
                        } else {
                            emojiSongSummary.results.take(8).map { it.correct }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.testTag("emoji_song_summary_marks")
                    ) {
                        markList.forEach { isCorrect ->
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isCorrect) Color(0xFF10B981).copy(alpha = 0.2f)
                                        else Color(0xFFEF4444).copy(alpha = 0.18f)
                                    )
                                    .border(
                                        1.dp,
                                        if (isCorrect) Color(0xFF10B981) else Color(0xFFEF4444),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isCorrect) "\u2713" else "\u2715",
                                    color = if (isCorrect) Color(0xFF10B981) else Color(0xFFEF4444),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "$gameTitle • Your score: $submittedScore" +
                            (rankSoFar?.let { " (Currently #$it)" } ?: ""),
                        color = secondaryText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(
                    onClick = onMinimize,
                    modifier = Modifier.testTag("room_game_waiting_minimize_button")
                ) {
                    Text(
                        text = "Back to room while waiting",
                        color = Color(0xFF10B981),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

/**
 * Final round result sheet with winner announcement, Top 3 highlight, Top 10 list,
 * "You are #N" badge, and lightweight Canvas confetti (stops automatically to save battery).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomGameResultSheet(
    session: RoomGameSession,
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

    val myEntry = remember(session.results, currentUserId) {
        session.results.firstOrNull {
            currentUserId.isNotBlank() && it.userId.equals(currentUserId, ignoreCase = true)
        }
    }
    val winnerEntry = remember(session) {
        session.results.firstOrNull {
            !session.winnerId.isNullOrBlank() && it.userId.equals(session.winnerId, ignoreCase = true)
        } ?: session.results.firstOrNull()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("room_game_result_sheet")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (session.results.isNotEmpty()) {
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
                    text = "${RoomGameRegistry.emojiFor(session.gameType)} ${session.title} Results",
                    color = primaryText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(10.dp))

                // Winner announcement card
                if (winnerEntry != null) {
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
                                    text = "Winner: ${winnerEntry.name}",
                                    color = primaryText,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${winnerEntry.score} pts • ${session.playerCount.coerceAtLeast(session.results.size)} players",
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
                            text = "No scores were submitted in this round.",
                            color = secondaryText,
                            fontSize = 14.sp
                        )
                    }
                }

                // Player rank badge ("You are #N")
                if (myEntry != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF10B981).copy(alpha = 0.15f))
                            .border(1.dp, Color(0xFF10B981).copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("room_game_my_rank_badge")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "You are #${myEntry.rank}",
                                color = if (isDarkMode) Color(0xFF6EE7B7) else Color(0xFF065F46),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "${myEntry.score} pts",
                                color = if (isDarkMode) Color(0xFF6EE7B7) else Color(0xFF065F46),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (session.results.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Leaderboard (Top ${session.results.size.coerceAtMost(10)})",
                        color = secondaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(session.results.take(10), key = { "${it.rank}_${it.userId}" }) { entry ->
                            ResultRowItem(
                                entry = entry,
                                isMe = currentUserId.isNotBlank() && entry.userId.equals(currentUserId, ignoreCase = true),
                                cardBg = cardBg,
                                borderColor = borderColor,
                                primaryText = primaryText,
                                secondaryText = secondaryText
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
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
                                .testTag("room_game_play_again_button")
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
                            .testTag("room_game_result_done_button")
                    ) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultRowItem(
    entry: RoomGameResultEntry,
    isMe: Boolean,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color
) {
    val medal = when (entry.rank) {
        1 -> "\uD83E\uDD47"
        2 -> "\uD83E\uDD48"
        3 -> "\uD83E\uDD49"
        else -> "#${entry.rank}"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isMe) Color(0xFF10B981).copy(alpha = 0.12f) else cardBg)
            .border(
                1.dp,
                if (isMe) Color(0xFF10B981).copy(alpha = 0.55f) else borderColor,
                RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = medal,
            fontSize = if (entry.rank <= 3) 18.sp else 13.sp,
            fontWeight = FontWeight.ExtraBold,
            color = primaryText,
            modifier = Modifier.width(34.dp)
        )
        Text(
            text = if (isMe) "${entry.name} (You)" else entry.name,
            color = primaryText,
            fontSize = 14.sp,
            fontWeight = if (entry.rank <= 3 || isMe) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${entry.score} pts",
            color = if (entry.rank <= 3) Color(0xFFF59E0B) else secondaryText,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

/**
 * Low-cost pre-allocated Canvas confetti (16 particles, runs max 3.5s then rests).
 */
@Composable
fun CheapResultConfettiOverlay(modifier: Modifier = Modifier) {
    val count = 16
    val xs = remember { FloatArray(count) { ((it * 73) % 100) / 100f } }
    val ys = remember { FloatArray(count) { -(((it * 19) % 45) / 100f) } }
    val speeds = remember { FloatArray(count) { 0.35f + (it % 4) * 0.12f } }
    val colors = remember {
        arrayOf(
            Color(0xFFF59E0B),
            Color(0xFF10B981),
            Color(0xFF38BDF8),
            Color(0xFFF43F5E),
            Color(0xFFA855F7)
        )
    }
    var elapsedSec by remember { mutableLongStateOf(0L) }
    var active by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val start = System.currentTimeMillis()
        var last = start
        while (active) {
            withFrameNanos {
                val now = System.currentTimeMillis()
                val dt = ((now - last).coerceIn(1L, 60L)) / 1000f
                last = now
                for (i in 0 until count) {
                    ys[i] += speeds[i] * dt
                    if (ys[i] > 1.1f) ys[i] = -0.1f
                }
                elapsedSec = now - start
                if (elapsedSec > 3_500L) active = false
            }
        }
    }

    if (active) {
        Canvas(modifier = modifier) {
            val w = size.width
            val h = size.height
            val fade = (1f - (elapsedSec / 3_500f)).coerceIn(0f, 1f)
            for (i in 0 until count) {
                val color = colors[i % colors.size].copy(alpha = fade * 0.85f)
                drawRect(
                    color = color,
                    topLeft = Offset(xs[i] * w, ys[i] * h),
                    size = Size(8.dp.toPx(), 5.dp.toPx())
                )
            }
        }
    }
}
