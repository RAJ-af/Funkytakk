package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.MentionUserRow
import com.example.hub.VroomGameState
import com.example.mentions.MentionHighlightVisualTransformation
import com.example.mentions.MentionsHelper
import com.example.mentions.MentionsRepository
import com.example.realtime.RoomScreenShareUiState
import com.example.ui.components.MentionSuggestionPopup
import com.example.ui.components.ViewerBackgroundScreenShareLayer
import com.example.ui.components.ViewerScreenShareCleanOverlay
import com.example.ui.screens.voiceroom.InRoomFullScreenGameBackdrop
import com.example.ui.screens.voiceroom.InRoomGameBanner
import com.example.ui.screens.voiceroom.YeetalkClearScreenOverlay
import com.example.ui.screens.voiceroom.YeetalkRoomThemeBackdrop
import com.example.voiceroom.ServerRoomTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

@Composable
internal fun VoiceRoomBackdropAndCleanOverlays(
    isWatchingScreenShare: Boolean,
    showFullScreenBoard: Boolean,
    activeBoardVroom: VroomGameState?,
    hostName: String,
    screenShareState: RoomScreenShareUiState,
    screenShareUseFillMode: Boolean,
    swipeFraction: Float,
    currentTheme: RoomTheme,
    isRoomDarkMode: Boolean,
    activeServerTheme: ServerRoomTheme?,
    isScreenShareUiCleared: Boolean,
    isRoomHudCleared: Boolean,
    isImeVisible: Boolean,
    canUseMic: Boolean,
    isMicOn: Boolean,
    onToggleScaleMode: () -> Unit,
    onToggleMic: () -> Unit,
    onRestoreScreenShareUi: () -> Unit,
    onStopWatchingScreenShare: () -> Unit,
    onRestoreHud: () -> Unit
) {
    if (isWatchingScreenShare) {
        ViewerBackgroundScreenShareLayer(
            hostName = hostName,
            isConnecting = screenShareState.isConnecting,
            remoteScreenTrack = screenShareState.remoteScreenTrack,
            useFillMode = screenShareUseFillMode,
            scrimAlphaFraction = 1f - swipeFraction
        )
    } else if (showFullScreenBoard && activeBoardVroom != null) {
        InRoomFullScreenGameBackdrop(
            gameId = activeBoardVroom.game,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        YeetalkRoomThemeBackdrop(
            rawTheme = currentTheme,
            isRoomDarkMode = activeServerTheme?.config?.isLightText ?: isRoomDarkMode,
            modifier = Modifier.fillMaxSize(),
            serverTheme = activeServerTheme
        )
    }

    AnimatedVisibility(
        visible = isWatchingScreenShare && isScreenShareUiCleared && !isImeVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        ViewerScreenShareCleanOverlay(
            hostName = hostName,
            isConnecting = screenShareState.isConnecting,
            hasRemoteTrack = screenShareState.remoteScreenTrack != null,
            useFillMode = screenShareUseFillMode,
            canUseMic = canUseMic,
            isMicOn = isMicOn,
            onToggleScaleMode = onToggleScaleMode,
            onToggleMic = onToggleMic,
            onRestoreUi = onRestoreScreenShareUi,
            onStopWatching = onStopWatchingScreenShare
        )
    }

    AnimatedVisibility(
        visible = isRoomHudCleared && !isWatchingScreenShare && !isImeVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        YeetalkClearScreenOverlay(onRestoreHud = onRestoreHud)
    }
}

@Composable
internal fun ColumnScope.VoiceRoomChatStageSection(
    isRoomHudCleared: Boolean,
    hasInRoomBoardGame: Boolean,
    activeBoardVroom: VroomGameState?,
    isInRoomStageMinimized: Boolean,
    effectiveDarkMode: Boolean,
    currentUserId: String,
    currentUserName: String,
    roomHostId: String?,
    activeRoomId: String,
    speakers: List<ChillRoomSpeaker>,
    hostSeat: ChillRoomSpeaker,
    speakerSeats: List<ChillRoomSpeaker>,
    isCurrentUserSpeakerOrHost: Boolean,
    isWatchingScreenShare: Boolean,
    isImeVisible: Boolean,
    isSpeakerRequestPending: Boolean,
    isSpeakerRequestSubmitting: Boolean,
    onSpeakerRequestPendingChange: (Boolean) -> Unit,
    onSpeakerRequestSubmittingChange: (Boolean) -> Unit,
    chatListState: LazyListState,
    renderedMessages: List<ChillRoomMessage>,
    messages: List<ChillRoomMessage>,
    renderedMessageCount: Int,
    onRenderedCountChange: (Int) -> Unit,
    currentTheme: RoomTheme,
    scope: CoroutineScope,
    onOpenOrJoinBoardGame: () -> Unit,
    onRequestSpeakerSeat: () -> Unit,
    onInviteUserToMic: (String, String) -> Unit
) {
    if (!isRoomHudCleared) {
        if (hasInRoomBoardGame && activeBoardVroom != null && !isInRoomStageMinimized) {
            InRoomGameBanner(
                vroom = activeBoardVroom,
                currentUserId = currentUserId,
                isDarkMode = effectiveDarkMode,
                onActionClick = onOpenOrJoinBoardGame
            )
        }

        val speakerIdsSet = remember(speakers) {
            speakers.map { it.userId }.filter { it.isNotBlank() }.toSet()
        }
        val occupiedSpeakerSeatsCount = remember(hostSeat, speakerSeats) {
            (listOf(hostSeat) + speakerSeats.filter { it.userId.isBlank() || it.userId != hostSeat.userId }).size
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (!isCurrentUserSpeakerOrHost && occupiedSpeakerSeatsCount < 8 && !isWatchingScreenShare && !isImeVisible) {
                    YeetalkListenerApplyCenterButton(
                        theme = currentTheme,
                        isDarkMode = effectiveDarkMode,
                        isSpeakerRequestPending = isSpeakerRequestPending,
                        isSubmitting = isSpeakerRequestSubmitting,
                        onClick = onRequestSpeakerSeat
                    )
                }
            }
            RoomChatPanel(
                chatListState = chatListState,
                renderedMessages = renderedMessages,
                messages = messages,
                renderedMessageCount = renderedMessageCount,
                onRenderedCountChange = onRenderedCountChange,
                currentTheme = currentTheme,
                currentUserId = currentUserId,
                currentUserName = currentUserName,
                isSpeakerRequestSubmitting = isSpeakerRequestSubmitting,
                onSpeakerRequestSubmittingChange = onSpeakerRequestSubmittingChange,
                isSpeakerRequestPending = isSpeakerRequestPending,
                onSpeakerRequestPendingChange = onSpeakerRequestPendingChange,
                activeRoomId = activeRoomId,
                scope = scope,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp, max = if (isImeVisible) 150.dp else 188.dp),
                isOverLiveVideo = isWatchingScreenShare,
                isCurrentUserSpeakerOrHost = isCurrentUserSpeakerOrHost,
                isCurrentUserHost = (currentUserId == roomHostId && currentUserId.isNotBlank()),
                speakerUserIds = speakerIdsSet,
                onInviteUserToMic = onInviteUserToMic
            )
        }
    } else {
        Spacer(modifier = Modifier.weight(1f))
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
internal class VoiceRoomBottomControlsAndModalsParams(
    val inRoomGamePill: com.example.ui.screens.voiceroom.InRoomInlinePillState?,
    val onRetryInRoomGame: (String, Int) -> Unit,
    val showEmojiPicker: Boolean,
    val fluentEmojis: List<Pair<String, String>>,
    val onEmojiSelected: (String) -> Unit,
    val myModerationStatus: com.example.MyModerationStatus?,
    val isRoomHudCleared: Boolean,
    val showFullScreenBoard: Boolean,
    val chatInputValue: String,
    val onChatInputChange: (String) -> Unit,
    val isCurrentUserSpeakerOrHost: Boolean,
    val isMicOn: Boolean,
    val isListenerInRoom: Boolean,
    val isImeVisible: Boolean,
    val onToggleEmojiPicker: () -> Unit,
    val onSendRoomMessage: (String) -> Unit,
    val focusRequester: androidx.compose.ui.focus.FocusRequester,
    val isSpeakerRequestPending: Boolean,
    val isSpeakerRequestSubmitting: Boolean,
    val unreadDmCount: Int,
    val currentTheme: RoomTheme,
    val hasMinimizedGame: Boolean,
    val onMicOrApplyClick: () -> Unit,
    val onDmChatClick: () -> Unit,
    val onReactionsClick: () -> Unit,
    val onMoreClick: () -> Unit,
    val onRestoreGameClick: () -> Unit,
    val onGiftClick: () -> Unit,
    val showReactionsBar: Boolean,
    val onDismissReactions: () -> Unit,
    val onReactionSelect: (String, String) -> Unit,
    val showMoreFeaturesSheet: Boolean,
    val moreSheetState: androidx.compose.material3.SheetState,
    val onDismissMore: () -> Unit,
    val selectedThemeIndex: Int,
    val isDarkMode: Boolean,
    val isCurrentUserHost: Boolean,
    val screenShareEnabled: Boolean,
    val isScreenSharing: Boolean,
    val roomGamesEnabled: Boolean,
    val realPeopleCount: Int,
    val pendingRequestsCount: Int,
    val isEightSeatLayout: Boolean,
    val onThemeSelect: (Int) -> Unit,
    val onToggleLayoutSwitch: () -> Unit,
    val onClearScreenClick: () -> Unit,
    val onInviteClick: () -> Unit,
    val onPeopleClick: () -> Unit,
    val onMessagesClick: () -> Unit,
    val onBubbleClick: () -> Unit,
    val onEditRoomClick: () -> Unit,
    val onScreenShareClick: () -> Unit,
    val onGamesClick: () -> Unit,
    val onReportClick: () -> Unit,
    val onLeaveClick: () -> Unit,
    val hubBoardGamesAvailable: Boolean,
    val onStartBoardGameQuick: (String, Int) -> Unit,
    val onRequestMicClick: () -> Unit,
    val showHotRankingSheet: Boolean,
    val onDismissHotRanking: () -> Unit,
    val currentRoomId: String,
    val currentRoomTitle: String,
    val currentRoomShortId: String,
    val currentRoomTag: String,
    val currentRoomAvatarUrl: String,
    val currentRoomHeat: Int,
    val onHotRoomClick: (String) -> Unit,
    val onHotRankingGiftClick: () -> Unit,
    val roomThemesEnabled: Boolean,
    val showServerThemeSheet: Boolean,
    val serverThemeCatalog: List<com.example.voiceroom.ServerRoomTheme>,
    val activeRoomThemeKey: String,
    val previewThemeKey: String?,
    val onOpenServerThemePicker: () -> Unit,
    val onDismissServerThemePicker: () -> Unit,
    val onPreviewThemeChange: (String?) -> Unit,
    val onServerThemeApplied: (String) -> Unit,
    val activeRoomIdForMentions: String = "",
    val currentUserIdForMentions: String = "",
    val roomMentionUsers: List<MentionUserRow> = emptyList(),
    val roomSongsEnabled: Boolean = true,
    val onMusicClick: () -> Unit = {}
)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun VoiceRoomBottomControlsAndModalsHost(p: VoiceRoomBottomControlsAndModalsParams) {
    AnimatedVisibility(visible = p.inRoomGamePill != null) {
        p.inRoomGamePill?.let { pill ->
            com.example.ui.screens.voiceroom.InRoomGameStatusPill(
                state = pill,
                onRetry = {
                    if (pill is com.example.ui.screens.voiceroom.InRoomInlinePillState.WakingUp) {
                        p.onRetryInRoomGame(pill.gameId, pill.maxPlayers)
                    }
                }
            )
        }
    }

    VoiceRoomModerationAndEmojiBanners(
        showEmojiPicker = p.showEmojiPicker,
        fluentEmojis = p.fluentEmojis,
        isDarkTheme = p.currentTheme.isDark,
        onEmojiSelected = p.onEmojiSelected,
        myModerationStatus = p.myModerationStatus
    )

    val isChatBlocked = com.example.ModerationManager.isMessagingBlocked(p.myModerationStatus)
    val chatPlaceholder = when {
        p.myModerationStatus?.action_type == "warning" && isChatBlocked -> "Messaging disabled"
        p.myModerationStatus?.action_type == "mute" && isChatBlocked -> "Muted by moderation"
        p.myModerationStatus?.action_type == "suspend" && isChatBlocked -> "Account suspended"
        p.isMicOn && p.isCurrentUserSpeakerOrHost -> "Talking..."
        else -> "Say something..."
    }

    if (!p.isRoomHudCleared || p.showFullScreenBoard) {
        val context = LocalContext.current
        var chatFieldValue by remember(p.activeRoomIdForMentions) { mutableStateOf(TextFieldValue(p.chatInputValue)) }
        LaunchedEffect(p.chatInputValue) {
            if (chatFieldValue.text != p.chatInputValue) {
                chatFieldValue = TextFieldValue(p.chatInputValue, TextRange(p.chatInputValue.length))
            }
        }
        val activeRoomMention = remember(chatFieldValue) {
            MentionsHelper.extractActiveMentionQuery(
                text = chatFieldValue.text,
                cursorIndex = chatFieldValue.selection.start
            )
        }
        var roomMentionResults by remember(p.activeRoomIdForMentions) { mutableStateOf<List<MentionUserRow>>(emptyList()) }
        var isRoomMentionSearching by remember(p.activeRoomIdForMentions) { mutableStateOf(false) }

        LaunchedEffect(activeRoomMention?.query, p.roomMentionUsers, p.activeRoomIdForMentions) {
            val q = activeRoomMention?.query
            if (q == null) {
                roomMentionResults = emptyList()
                isRoomMentionSearching = false
                return@LaunchedEffect
            }
            val localFiltered = p.roomMentionUsers.filter {
                it.user_id != p.currentUserIdForMentions &&
                    it.username.isNotBlank() &&
                    (q.isEmpty() || it.username.contains(q, ignoreCase = true) || (it.profile_name?.contains(q, ignoreCase = true) == true))
            }
            roomMentionResults = localFiltered
            if (localFiltered.isEmpty() && p.activeRoomIdForMentions.isNotBlank()) {
                isRoomMentionSearching = true
                delay(180)
                val remote = MentionsRepository.searchMentionableUsers(
                    context = context,
                    scope = "room",
                    scopeId = p.activeRoomIdForMentions,
                    query = q
                ).filter { it.user_id != p.currentUserIdForMentions }
                if (remote.isNotEmpty()) {
                    roomMentionResults = remote
                }
                isRoomMentionSearching = false
            } else {
                isRoomMentionSearching = false
            }
        }

        if (!isChatBlocked && activeRoomMention != null && (roomMentionResults.isNotEmpty() || isRoomMentionSearching)) {
            MentionSuggestionPopup(
                users = roomMentionResults,
                isLoading = isRoomMentionSearching,
                showEveryoneOption = false,
                surfaceColor = if (p.currentTheme.isDark) androidx.compose.ui.graphics.Color(0xE8101827) else androidx.compose.ui.graphics.Color.White,
                textColor = p.currentTheme.primaryTextColor,
                secondaryTextColor = p.currentTheme.secondaryTextColor,
                accentColor = p.currentTheme.accentColor,
                borderColor = p.currentTheme.cardBorderColor,
                onSelectUser = { user ->
                    val replaced = MentionsHelper.insertMention(
                        text = chatFieldValue.text,
                        atStartIndex = activeRoomMention.atIndex,
                        cursorIndex = chatFieldValue.selection.start,
                        username = user.username
                    )
                    chatFieldValue = TextFieldValue(replaced.first, TextRange(replaced.second))
                    p.onChatInputChange(replaced.first)
                },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        com.example.ui.screens.voiceroom.YeetalkBottomBar(
            chatInputValue = p.chatInputValue,
            onChatInputChange = p.onChatInputChange,
            chatPlaceholder = chatPlaceholder,
            isChatBlocked = isChatBlocked,
            isImeVisible = p.isImeVisible,
            showEmojiPicker = p.showEmojiPicker,
            onToggleEmojiPicker = p.onToggleEmojiPicker,
            onSendMessage = p.onSendRoomMessage,
            focusRequester = p.focusRequester,
            isMicOn = p.isMicOn,
            isListener = p.isListenerInRoom,
            isSpeakerRequestPending = p.isSpeakerRequestPending,
            isSpeakerRequestSubmitting = p.isSpeakerRequestSubmitting,
            unreadDmCount = p.unreadDmCount,
            currentTheme = p.currentTheme,
            hasMinimizedGame = p.hasMinimizedGame,
            onMicOrApplyClick = p.onMicOrApplyClick,
            onDmChatClick = p.onDmChatClick,
            onReactionsClick = p.onReactionsClick,
            onMoreClick = p.onMoreClick,
            onRestoreGameClick = p.onRestoreGameClick,
            onGiftClick = p.onGiftClick,
            visualTransformation = remember(p.currentTheme.accentColor) {
                MentionHighlightVisualTransformation(p.currentTheme.accentColor)
            },
            chatFieldValue = chatFieldValue,
            onChatFieldValueChange = { updated ->
                chatFieldValue = updated
                p.onChatInputChange(updated.text)
            }
        )
    }

    com.example.ui.screens.voiceroom.YeetalkRoomModalSheetsHost(
        showReactionsBar = p.showReactionsBar,
        onDismissReactions = p.onDismissReactions,
        onReactionSelect = p.onReactionSelect,
        showMoreFeaturesSheet = p.showMoreFeaturesSheet,
        moreSheetState = p.moreSheetState,
        onDismissMore = p.onDismissMore,
        currentThemeIndex = p.selectedThemeIndex,
        isDarkMode = p.isDarkMode,
        isCurrentUserHost = p.isCurrentUserHost,
        screenShareEnabled = p.screenShareEnabled,
        isScreenSharing = p.isScreenSharing,
        roomGamesEnabled = p.roomGamesEnabled,
        realPeopleCount = p.realPeopleCount,
        pendingRequestsCount = p.pendingRequestsCount,
        unreadDmCount = p.unreadDmCount,
        isEightSeatLayout = p.isEightSeatLayout,
        onThemeSelect = p.onThemeSelect,
        onToggleLayoutSwitch = p.onToggleLayoutSwitch,
        onClearScreenClick = p.onClearScreenClick,
        onInviteClick = p.onInviteClick,
        onPeopleClick = p.onPeopleClick,
        onMessagesClick = p.onMessagesClick,
        onBubbleClick = p.onBubbleClick,
        onEditRoomClick = p.onEditRoomClick,
        onScreenShareClick = p.onScreenShareClick,
        onGamesClick = p.onGamesClick,
        onReportClick = p.onReportClick,
        onLeaveClick = p.onLeaveClick,
        hubBoardGamesAvailable = p.hubBoardGamesAvailable,
        onStartBoardGameQuick = p.onStartBoardGameQuick,
        isCurrentUserListener = p.isListenerInRoom,
        isSpeakerRequestPending = p.isSpeakerRequestPending,
        onRequestMicClick = p.onRequestMicClick,
        showHotRankingSheet = p.showHotRankingSheet,
        onDismissHotRanking = p.onDismissHotRanking,
        currentRoomId = p.currentRoomId,
        currentRoomTitle = p.currentRoomTitle,
        currentRoomShortId = p.currentRoomShortId,
        currentRoomTag = p.currentRoomTag,
        currentRoomAvatarUrl = p.currentRoomAvatarUrl,
        currentRoomHeat = p.currentRoomHeat,
        onHotRoomClick = p.onHotRoomClick,
        onHotRankingGiftClick = p.onHotRankingGiftClick,
        roomThemesEnabled = p.roomThemesEnabled,
        showServerThemeSheet = p.showServerThemeSheet,
        serverThemeCatalog = p.serverThemeCatalog,
        activeRoomThemeKey = p.activeRoomThemeKey,
        previewThemeKey = p.previewThemeKey,
        onOpenServerThemePicker = p.onOpenServerThemePicker,
        onDismissServerThemePicker = p.onDismissServerThemePicker,
        onPreviewThemeChange = p.onPreviewThemeChange,
        onServerThemeApplied = p.onServerThemeApplied,
        roomSongsEnabled = p.roomSongsEnabled,
        onMusicClick = p.onMusicClick
    )
}
