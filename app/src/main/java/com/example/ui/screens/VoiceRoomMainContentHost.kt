package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.AuthViewModel
import com.example.ModerationManager
import com.example.MyModerationStatus
import com.example.SpeakerRequestItem
import com.example.games.NumberGuessManager
import com.example.games.NumberGuessUiState
import com.example.games.RoomGamePhase
import com.example.games.RoomGamesManager
import com.example.games.RoomGameUiState
import com.example.hub.GameHubRepository
import com.example.hub.HubAvailability
import com.example.hub.HubEmoteEvent
import com.example.hub.HubErrorMapper
import com.example.hub.HubGameOver
import com.example.hub.HubRoomState
import com.example.hub.VroomGameState
import com.example.realtime.RoomMicController
import com.example.realtime.RoomScreenShareManager
import com.example.realtime.RoomScreenShareUiState
import com.example.realtime.ScreenShareRole
import com.example.ui.components.FunkyLockIcon
import com.example.ui.components.HostScreenShareActiveBanner
import com.example.ui.components.NumberGuessRoomBanner
import com.example.ui.components.RoomGameInviteBanner
import com.example.ui.components.SoftHourglassIcon
import com.example.ui.components.SoftShareIcon
import com.example.ui.components.SoftWarningIcon
import com.example.ui.components.ViewerScreenShareBanner
import com.example.ui.components.ViewerScreenShareLiveBar
import com.example.ui.screens.voiceroom.CompactGameChatOverlay
import com.example.ui.screens.voiceroom.InRoomGameMiniBar
import com.example.ui.screens.voiceroom.InRoomGameStage
import com.example.ui.screens.voiceroom.YeetalkCompactSpeakerStrip
import com.example.util.ToastDeduper
import com.example.voice.VoiceConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun VoiceRoomTopBannersSection(
    context: Context,
    effectiveDarkMode: Boolean,
    hostAwaySecondsLeft: Int?,
    isPrivateRoomState: Boolean,
    joinCodeState: String,
    voiceConnectionState: VoiceConnectionState,
    onRetryVoice: () -> Unit,
    isHost: Boolean,
    pendingSpeakerRequests: List<SpeakerRequestItem>,
    viewModel: AuthViewModel?,
    onShowPeopleSheet: () -> Unit
) {
    if (hostAwaySecondsLeft != null && hostAwaySecondsLeft > 0) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            shape = RoundedCornerShape(18.dp),
            color = if (effectiveDarkMode) Color(0xD9291E0B) else Color(0xFFFEF3C7),
            border = BorderStroke(0.9.dp, Color(0xFFF59E0B).copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SoftHourglassIcon(
                    size = 16.dp,
                    color = if (effectiveDarkMode) Color(0xFFFBBF24) else Color(0xFFB45309)
                )
                Spacer(modifier = Modifier.width(10.dp))
                val mins = hostAwaySecondsLeft / 60
                val secs = hostAwaySecondsLeft % 60
                Text(
                    text = "Host is away · closes in ${String.format("%d:%02d", mins, secs)}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (effectiveDarkMode) Color(0xFFFDE68A) else Color(0xFFB45309)
                )
            }
        }
    }

    if (isPrivateRoomState) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            shape = RoundedCornerShape(18.dp),
            color = if (effectiveDarkMode) Color(0xCC0D1424) else Color.White.copy(alpha = 0.90f),
            border = BorderStroke(
                width = 0.9.dp,
                color = if (effectiveDarkMode) Color(0xFFFBBF24).copy(alpha = 0.35f) else Color(0xFFFDE68A)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF59E0B).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        FunkyLockIcon(
                            color = if (effectiveDarkMode) Color(0xFFFBBF24) else Color(0xFFB45309),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Private Room Code",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (effectiveDarkMode) Color.White.copy(alpha = 0.65f) else Color(0xFF64748B)
                        )
                        Text(
                            text = joinCodeState.ifEmpty { "------" },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (effectiveDarkMode) Color.White else Color(0xFF0F172A),
                            letterSpacing = 2.sp
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (effectiveDarkMode) Color.White.copy(alpha = 0.12f) else Color(0xFFF1F5F9))
                        .clickable {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = ClipData.newPlainText("Join Code", joinCodeState)
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, "Join code copied! Share with your friends.", Toast.LENGTH_SHORT).show()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    SoftShareIcon(
                        size = 16.dp,
                        color = if (effectiveDarkMode) Color.White else Color(0xFF0F172A)
                    )
                }
            }
        }
    }

    when (voiceConnectionState) {
        is VoiceConnectionState.Connecting -> {
            VoiceConnectionBanner(
                text = "Connecting voice...",
                backgroundColor = Color(0xCC0D1424),
                textColor = Color(0xFFCBD5E1),
                isLoading = true
            )
        }
        is VoiceConnectionState.Reconnecting -> {
            VoiceConnectionBanner(
                text = "Reconnecting voice...",
                backgroundColor = Color(0xD9451A03),
                textColor = Color(0xFFFDE68A),
                isLoading = true
            )
        }
        is VoiceConnectionState.Failed -> {
            VoiceConnectionBanner(
                text = voiceConnectionState.reason.ifBlank { "Voice connection failed, tap to retry" },
                backgroundColor = Color(0xE07F1D1D),
                textColor = Color(0xFFFECACA),
                showRetry = true,
                onRetry = onRetryVoice
            )
        }
        else -> {}
    }

    if (isHost && pendingSpeakerRequests.isNotEmpty()) {
        val firstReq = pendingSpeakerRequests.first()
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            shape = RoundedCornerShape(18.dp),
            color = if (effectiveDarkMode) Color(0xDB1C160C) else Color(0xFFFFFBEB),
            border = BorderStroke(
                width = 0.9.dp,
                color = ChillGoldIcon.copy(alpha = 0.72f)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(contentAlignment = Alignment.BottomEnd) {
                        AsyncImage(
                            model = firstReq.requesterAvatar,
                            contentDescription = firstReq.requesterName,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .background(ChillGoldIcon, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            CustomRaisedHandIcon(
                                tint = Color.Black,
                                modifier = Modifier.size(9.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (pendingSpeakerRequests.size > 1) {
                                "${firstReq.requesterName} +${pendingSpeakerRequests.size - 1} more"
                            } else {
                                firstReq.requesterName
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (effectiveDarkMode) Color.White else Color(0xFF0F172A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Requested to speak",
                            fontSize = 11.sp,
                            color = if (effectiveDarkMode) Color.White.copy(alpha = 0.68f) else Color(0xFF92400E)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (effectiveDarkMode) Color.White.copy(alpha = 0.12f) else Color(0xFFF1F5F9)
                            )
                            .clickable {
                                viewModel?.respondToSpeakerRequest(firstReq.id, false, context)
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Decline",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (effectiveDarkMode) Color.White.copy(alpha = 0.80f) else Color(0xFF475569)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(ChillGoldIcon)
                            .clickable {
                                viewModel?.respondToSpeakerRequest(firstReq.id, true, context)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Accept",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF1E1B18)
                        )
                    }

                    if (pendingSpeakerRequests.size > 1) {
                        Text(
                            text = "All",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = ChillGoldIcon,
                            modifier = Modifier
                                .clickable(onClick = onShowPeopleSheet)
                                .padding(horizontal = 4.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun VoiceRoomScreenShareAndGameBanners(
    context: Context,
    scope: CoroutineScope,
    effectiveDarkMode: Boolean,
    activeRoomId: String,
    currentUserId: String,
    isCurrentUserHost: Boolean,
    hostName: String,
    screenShareEnabled: Boolean,
    screenShareState: RoomScreenShareUiState,
    isWatchingScreenShare: Boolean,
    screenShareUseFillMode: Boolean,
    onToggleScaleMode: () -> Unit,
    onSetScreenShareUiCleared: (Boolean) -> Unit,
    hasInRoomBoardGame: Boolean,
    isInRoomStageMinimized: Boolean,
    isInRoomStageExpanded: Boolean,
    activeBoardVroom: VroomGameState?,
    isMyTurnInBoard: Boolean,
    isHostInBoard: Boolean,
    isSeatedInBoard: Boolean,
    onOpenBoardGame: () -> Unit,
    onBoardStageDismissed: () -> Unit,
    roomGamesEnabled: Boolean,
    roomGameState: RoomGameUiState,
    numberGuessState: NumberGuessUiState
) {
    if (screenShareEnabled) {
        if (isCurrentUserHost && (screenShareState.role == ScreenShareRole.SHARING || screenShareState.isConnecting)) {
            HostScreenShareActiveBanner(
                isConnecting = screenShareState.isConnecting,
                viewerCount = screenShareState.remoteViewerCount,
                isDarkMode = effectiveDarkMode,
                onStopClick = {
                    RoomScreenShareManager.stopSessionAsync(context, "host_banner_stop")
                }
            )
        } else if (isWatchingScreenShare) {
            ViewerScreenShareLiveBar(
                hostName = hostName,
                isConnecting = screenShareState.isConnecting,
                useFillMode = screenShareUseFillMode,
                onToggleScaleMode = onToggleScaleMode,
                onClearUiClick = { onSetScreenShareUiCleared(true) },
                onStopWatching = {
                    onSetScreenShareUiCleared(false)
                    RoomScreenShareManager.stopSessionAsync(context, "viewer_stop_button")
                }
            )
        } else if (!isCurrentUserHost && screenShareState.activeShareRow != null) {
            ViewerScreenShareBanner(
                hostName = hostName,
                isDarkMode = effectiveDarkMode,
                onWatchClick = {
                    val shareId = screenShareState.activeShareRow?.id.orEmpty()
                    if (shareId.isNotBlank() && activeRoomId.isNotBlank()) {
                        onSetScreenShareUiCleared(false)
                        RoomScreenShareManager.startWatchingScreenShare(
                            context = context,
                            roomId = activeRoomId,
                            shareId = shareId
                        )
                    }
                }
            )
        }
    }

    if (hasInRoomBoardGame && isInRoomStageMinimized && !isInRoomStageExpanded) {
        activeBoardVroom?.let { miniVroom ->
            InRoomGameMiniBar(
                vroom = miniVroom,
                isMyTurn = isMyTurnInBoard,
                isHost = isHostInBoard,
                isSeated = isSeatedInBoard,
                onOpen = onOpenBoardGame,
                onCloseOrLeave = {
                    scope.launch {
                        if (isHostInBoard) {
                            GameHubRepository.closeRoom()
                        } else {
                            GameHubRepository.emitLeaveGame()
                        }
                        onBoardStageDismissed()
                    }
                }
            )
            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    if (roomGamesEnabled && roomGameState.phase != RoomGamePhase.PLAYING) {
        roomGameState.activeSession?.let { liveGameSession ->
            RoomGameInviteBanner(
                session = liveGameSession,
                serverClockOffsetMs = roomGameState.serverClockOffsetMs,
                hasSubmittedThisSession = roomGameState.submittedSessionId == liveGameSession.id,
                mySubmittedScore = roomGameState.mySubmittedScore,
                isJoining = roomGameState.isJoiningGame,
                isDarkMode = effectiveDarkMode,
                onPlayClick = {
                    RoomGamesManager.joinGame(context, liveGameSession.id)
                }
            )
        }
        if (!numberGuessState.isOverlayOpen) {
            numberGuessState.gameState?.let { liveNumberGame ->
                NumberGuessRoomBanner(
                    gameState = liveNumberGame,
                    currentUserId = currentUserId,
                    serverClockOffsetMs = numberGuessState.serverClockOffsetMs,
                    isJoining = numberGuessState.isJoining,
                    isDarkMode = effectiveDarkMode,
                    onJoinClick = {
                        NumberGuessManager.joinGame(context, liveNumberGame.gameId)
                    },
                    onOpenGameClick = {
                        NumberGuessManager.openOverlay()
                    }
                )
            }
        }
    }
}

@Composable
internal fun VoiceRoomInRoomGameStageSection(
    context: Context,
    scope: CoroutineScope,
    speakers: List<ChillRoomSpeaker>,
    currentUserId: String,
    activeRoomId: String,
    isListenerInRoom: Boolean,
    isSpeakerRequestPending: Boolean,
    isMicOn: Boolean,
    onRequestSpeakerSeat: () -> Unit,
    onLaunchMicPermission: () -> Unit,
    onSelectPerson: (ModerationTargetUser) -> Unit,
    activeBoardVroom: VroomGameState?,
    linkedHubRoom: HubRoomState?,
    hubGameStateJson: org.json.JSONObject?,
    hubGameOver: HubGameOver?,
    inRoomRecentEmote: HubEmoteEvent?,
    hubAvailability: HubAvailability,
    hubBoardGamesAvailable: Boolean,
    isHostInBoard: Boolean,
    inRoomBoardSoundEnabled: Boolean,
    hubHasBots: Boolean,
    onToggleSound: () -> Unit,
    onMinimize: () -> Unit,
    onCloseOrLeave: () -> Unit,
    renderedMessages: List<ChillRoomMessage>,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        YeetalkCompactSpeakerStrip(
            speakers = speakers,
            onSpeakerClick = { sp ->
                if (sp.userId.isNotBlank() && sp.userId != currentUserId) {
                    onSelectPerson(
                        ModerationTargetUser(
                            userId = sp.userId,
                            name = sp.name,
                            imageUrl = sp.imageUrl,
                            flagCode = sp.flagCode,
                            role = if (sp.isHost) "host" else "speaker"
                        )
                    )
                }
            },
            isListener = isListenerInRoom,
            isSpeakerRequestPending = isSpeakerRequestPending,
            isMicOn = isMicOn,
            onQuickMicAction = {
                if (isListenerInRoom) {
                    onRequestSpeakerSeat()
                } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    onLaunchMicPermission()
                } else {
                    RoomMicController.toggleMic(context)
                }
            }
        )
        Spacer(modifier = Modifier.height(4.dp))
        InRoomGameStage(
            vroom = activeBoardVroom,
            room = linkedHubRoom,
            gameStateJson = hubGameStateJson,
            gameOver = hubGameOver,
            recentEmote = inRoomRecentEmote,
            hubAvailability = hubAvailability,
            currentUserId = currentUserId,
            soundEnabled = inRoomBoardSoundEnabled,
            hubHasBots = hubHasBots,
            onToggleSound = onToggleSound,
            onMinimize = onMinimize,
            onTakeSeat = {
                val code = activeBoardVroom?.code.orEmpty()
                if (code.isNotBlank() && activeRoomId.isNotBlank() && hubBoardGamesAvailable) {
                    scope.launch {
                        val ack = GameHubRepository.joinRoomInVoice(code, activeRoomId)
                        if (!ack.ok) {
                            HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                                ToastDeduper.showOnce(context, msg)
                            }
                        }
                    }
                }
            },
            onAddBot = {
                if (isHostInBoard && hubBoardGamesAvailable) {
                    scope.launch {
                        val ack = GameHubRepository.addBot()
                        if (!ack.ok && ack.error !in setOf("room_full", "not_lobby", "not_host")) {
                            HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                                ToastDeduper.showOnce(context, msg)
                            }
                        }
                    }
                }
            },
            onRemoveBot = {
                if (isHostInBoard && hubBoardGamesAvailable) {
                    scope.launch {
                        val ack = GameHubRepository.removeBot()
                        if (!ack.ok && ack.error !in setOf("not_lobby", "not_host", "no_bot")) {
                            HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                                ToastDeduper.showOnce(context, msg)
                            }
                        }
                    }
                }
            },
            onStartGame = {
                scope.launch {
                    val ack = GameHubRepository.emitGameStart()
                    if (!ack.ok) {
                        HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                            ToastDeduper.showOnce(context, msg)
                        }
                    }
                }
            },
            onLeaveSeat = {
                scope.launch {
                    GameHubRepository.emitLeaveGame()
                    onCloseOrLeave()
                }
            },
            onCloseGame = {
                scope.launch {
                    GameHubRepository.closeRoom()
                    onCloseOrLeave()
                }
            },
            onSendAction = { action, onBlocked ->
                scope.launch {
                    val ack = GameHubRepository.sendGameAction(action)
                    if (!ack.ok) {
                        when {
                            ack.error?.equals("blocked", ignoreCase = true) == true -> onBlocked()
                            com.example.hub.GameActions.isQuietRefusal(ack.error) -> Unit
                            ack.error?.equals("bad_action", ignoreCase = true) == true -> {
                                ToastDeduper.showOnce(context, "Try again")
                            }
                            else -> {
                                HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                                    ToastDeduper.showOnce(context, msg)
                                }
                            }
                        }
                    }
                }
            },
            onSendEmote = { emoji ->
                scope.launch {
                    GameHubRepository.sendEmote(emoji)
                }
            },
            onPlayAgain = {
                if (isHostInBoard && hubBoardGamesAvailable) {
                    scope.launch {
                        val ack = GameHubRepository.emitGameStart()
                        if (!ack.ok) {
                            HubErrorMapper.mapAckError(context, ack.error)?.let { msg ->
                                ToastDeduper.showOnce(context, msg)
                            }
                        }
                    }
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )
        CompactGameChatOverlay(recentMessages = renderedMessages)
    }
}

@Composable
internal fun VoiceRoomModerationAndEmojiBanners(
    showEmojiPicker: Boolean,
    fluentEmojis: List<Pair<String, String>>,
    isDarkTheme: Boolean,
    onEmojiSelected: (String) -> Unit,
    myModerationStatus: MyModerationStatus?
) {
    AnimatedVisibility(visible = showEmojiPicker) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .background(
                    if (isDarkTheme) Color(0xFF1E293B).copy(alpha = 0.95f) else Color.White.copy(alpha = 0.95f),
                    RoundedCornerShape(20.dp)
                )
                .border(
                    1.dp,
                    if (isDarkTheme) Color.White.copy(alpha = 0.15f) else Color(0xFFF3F4F6),
                    RoundedCornerShape(20.dp)
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(fluentEmojis.size) { index ->
                val (url, unicode) = fluentEmojis[index]
                AsyncImage(
                    model = url,
                    contentDescription = "Emoji",
                    modifier = Modifier
                        .size(42.dp)
                        .clickable { onEmojiSelected(unicode) }
                )
            }
        }
    }

    if (myModerationStatus?.action_type == "warning" && ModerationManager.isActionActive(myModerationStatus)) {
        Surface(
            color = Color(0xFFFEF3C7),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, Color(0xFFFDE68A)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 2.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SoftWarningIcon(size = 16.dp, color = Color(0xFFD97706))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Community Warning Active (1h): Messaging disabled. ${myModerationStatus.reason?.let { "($it)" } ?: ""}",
                    fontSize = 11.sp,
                    color = Color(0xFF92400E),
                    fontWeight = FontWeight.Medium
                )
            }
        }
    } else if (myModerationStatus?.action_type == "mute" && ModerationManager.isActionActive(myModerationStatus)) {
        Surface(
            color = Color(0xFFF3F4F6),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 2.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FunkyLockIcon(color = Color(0xFF4B5563), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Moderation Mute: Outgoing messages are disabled.",
                    fontSize = 11.sp,
                    color = Color(0xFF374151),
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
