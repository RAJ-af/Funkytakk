package com.example.ui.screens.voiceroom

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.screens.RoomTheme

@Composable
fun YeetalkRoomThemeBackdrop(
    rawTheme: RoomTheme,
    isRoomDarkMode: Boolean,
    modifier: Modifier = Modifier,
    serverTheme: com.example.voiceroom.ServerRoomTheme? = null
) {
    if (serverTheme != null) {
        ServerRoomThemeBackdrop(
            theme = serverTheme,
            modifier = modifier.fillMaxSize()
        )
        return
    }
    Box(modifier = modifier.fillMaxSize()) {
        if (rawTheme.isStarryNight) {
            YeetalkStarryNightBackdrop(modifier = Modifier.fillMaxSize())
        } else if (rawTheme.bgImageResId != null) {
            Box(modifier = Modifier.fillMaxSize()) {
                Image(
                    painter = painterResource(id = rawTheme.bgImageResId),
                    contentDescription = "Theme Wallpaper background",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    rawTheme.startColor.copy(alpha = 0.40f),
                                    rawTheme.endColor.copy(alpha = 0.75f)
                                )
                            )
                        )
                )
            }
        } else if (isRoomDarkMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(rawTheme.startColor, rawTheme.endColor)
                        )
                    )
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    if (w > 0f && h > 0f) {
                        val topCenter = Offset(w * 0.14f, h * 0.10f)
                        val bottomCenter = Offset(w * 0.88f, h * 0.82f)
                        val topRadius = maxOf(w, h) * 0.52f
                        val bottomRadius = maxOf(w, h) * 0.56f
                        val topAlpha = if (rawTheme.isNeonLuxe) 0.10f else 0.08f
                        val bottomAlpha = if (rawTheme.isNeonLuxe) 0.10f else 0.07f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    rawTheme.accentColor.copy(alpha = topAlpha),
                                    rawTheme.accentColor.copy(alpha = topAlpha * 0.28f),
                                    Color.Transparent
                                ),
                                center = topCenter,
                                radius = topRadius
                            ),
                            center = topCenter,
                            radius = topRadius
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    rawTheme.secondaryGlowColor.copy(alpha = bottomAlpha),
                                    rawTheme.secondaryGlowColor.copy(alpha = bottomAlpha * 0.25f),
                                    Color.Transparent
                                ),
                                center = bottomCenter,
                                radius = bottomRadius
                            ),
                            center = bottomCenter,
                            radius = bottomRadius
                        )
                    }
                }
            }
        } else if (rawTheme.isNeonLuxe) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(rawTheme.startColor, rawTheme.endColor)
                        )
                    )
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    if (w > 0f && h > 0f) {
                        val topCenter = Offset(w * 0.16f, h * 0.10f)
                        val bottomCenter = Offset(w * 0.86f, h * 0.84f)
                        val topRadius = maxOf(w, h) * 0.50f
                        val bottomRadius = maxOf(w, h) * 0.52f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFBBEF1F).copy(alpha = 0.14f),
                                    Color(0xFFBBEF1F).copy(alpha = 0.04f),
                                    Color.Transparent
                                ),
                                center = topCenter,
                                radius = topRadius
                            ),
                            center = topCenter,
                            radius = topRadius
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    rawTheme.secondaryGlowColor.copy(alpha = 0.07f),
                                    Color.Transparent
                                ),
                                center = bottomCenter,
                                radius = bottomRadius
                            ),
                            center = bottomCenter,
                            radius = bottomRadius
                        )
                    }
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                Image(
                    painter = painterResource(id = R.drawable.chill_vibes_room_bg_1781561393087),
                    contentDescription = "Room background",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    rawTheme.startColor.copy(alpha = 0.55f),
                                    rawTheme.endColor.copy(alpha = 0.88f)
                                )
                            )
                        )
                )
            }
        }

        val darkScrimBase = if (rawTheme.isNeonLuxe) Color(0xFF0D0303) else Color(0xFF060912)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (rawTheme.isDark) {
                        Brush.verticalGradient(
                            0.0f to darkScrimBase.copy(alpha = 0.42f),
                            0.20f to darkScrimBase.copy(alpha = 0.14f),
                            0.55f to darkScrimBase.copy(alpha = 0.24f),
                            1.0f to darkScrimBase.copy(alpha = 0.72f)
                        )
                    } else {
                        Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.28f),
                            0.22f to Color.Transparent,
                            0.62f to Color.White.copy(alpha = 0.48f),
                            1.0f to Color.White.copy(alpha = 0.88f)
                        )
                    }
                )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YeetalkRoomModalSheetsHost(
    showReactionsBar: Boolean,
    onDismissReactions: () -> Unit,
    onReactionSelect: (url: String, unicode: String) -> Unit,
    showMoreFeaturesSheet: Boolean,
    moreSheetState: SheetState,
    onDismissMore: () -> Unit,
    currentThemeIndex: Int,
    isDarkMode: Boolean,
    isCurrentUserHost: Boolean,
    screenShareEnabled: Boolean,
    isScreenSharing: Boolean,
    roomGamesEnabled: Boolean,
    realPeopleCount: Int,
    pendingRequestsCount: Int,
    unreadDmCount: Int,
    isEightSeatLayout: Boolean,
    onThemeSelect: (Int) -> Unit,
    onToggleLayoutSwitch: () -> Unit,
    onClearScreenClick: () -> Unit,
    onInviteClick: () -> Unit,
    onPeopleClick: () -> Unit,
    onMessagesClick: () -> Unit,
    onBubbleClick: () -> Unit,
    onEditRoomClick: () -> Unit,
    onScreenShareClick: () -> Unit,
    onGamesClick: () -> Unit,
    onReportClick: () -> Unit,
    onLeaveClick: () -> Unit,
    hubBoardGamesAvailable: Boolean,
    onStartBoardGameQuick: (gameId: String, maxPlayers: Int) -> Unit,
    isCurrentUserListener: Boolean,
    isSpeakerRequestPending: Boolean,
    onRequestMicClick: () -> Unit,
    showHotRankingSheet: Boolean,
    onDismissHotRanking: () -> Unit,
    currentRoomId: String,
    currentRoomTitle: String,
    currentRoomShortId: String,
    currentRoomTag: String,
    currentRoomAvatarUrl: String,
    currentRoomHeat: Int,
    onHotRoomClick: (roomId: String) -> Unit,
    onHotRankingGiftClick: () -> Unit,
    roomThemesEnabled: Boolean = false,
    showServerThemeSheet: Boolean = false,
    serverThemeCatalog: List<com.example.voiceroom.ServerRoomTheme> = emptyList(),
    activeRoomThemeKey: String = com.example.voiceroom.RoomThemesRepository.DEFAULT_THEME_KEY,
    previewThemeKey: String? = null,
    onOpenServerThemePicker: () -> Unit = {},
    onDismissServerThemePicker: () -> Unit = {},
    onPreviewThemeChange: (String?) -> Unit = {},
    onServerThemeApplied: (String) -> Unit = {},
    roomSongsEnabled: Boolean = true,
    onMusicClick: () -> Unit = {}
) {
    if (showReactionsBar) {
        val emojiSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissReactions,
            sheetState = emojiSheetState,
            containerColor = Color(0xFF0C142B),
            dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.28f)) },
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            YeetalkEmojiDrawerContent(onReactionSelect = onReactionSelect)
        }
    }

    if (showMoreFeaturesSheet) {
        ModalBottomSheet(
            onDismissRequest = onDismissMore,
            sheetState = moreSheetState,
            containerColor = Color(0xFF0C142B),
            dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.28f)) },
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            YeetalkRoomMenuSheetContent(
                currentThemeIndex = currentThemeIndex,
                isDarkMode = isDarkMode,
                isCurrentUserHost = isCurrentUserHost,
                screenShareEnabled = screenShareEnabled,
                isScreenSharing = isScreenSharing,
                roomGamesEnabled = roomGamesEnabled,
                realPeopleCount = realPeopleCount,
                pendingRequestsCount = pendingRequestsCount,
                unreadDmCount = unreadDmCount,
                isEightSeatLayout = isEightSeatLayout,
                onThemeSelect = onThemeSelect,
                onToggleLayoutSwitch = onToggleLayoutSwitch,
                onClearScreenClick = onClearScreenClick,
                onInviteClick = onInviteClick,
                onPeopleClick = onPeopleClick,
                onMessagesClick = onMessagesClick,
                onBubbleClick = onBubbleClick,
                onEditRoomClick = onEditRoomClick,
                onScreenShareClick = onScreenShareClick,
                onGamesClick = onGamesClick,
                onReportClick = onReportClick,
                onLeaveClick = onLeaveClick,
                onDismiss = onDismissMore,
                hubBoardGamesAvailable = hubBoardGamesAvailable,
                onStartBoardGameQuick = onStartBoardGameQuick,
                isCurrentUserListener = isCurrentUserListener,
                isSpeakerRequestPending = isSpeakerRequestPending,
                onRequestMicClick = onRequestMicClick,
                roomThemesEnabled = roomThemesEnabled,
                onOpenServerThemePicker = onOpenServerThemePicker,
                roomSongsEnabled = roomSongsEnabled,
                onMusicClick = onMusicClick
            )
        }
    }

    if (showServerThemeSheet && isCurrentUserHost && roomThemesEnabled) {
        RoomThemePickerSheet(
            roomId = currentRoomId,
            themes = serverThemeCatalog,
            activeRoomThemeKey = activeRoomThemeKey,
            previewThemeKey = previewThemeKey,
            onPreviewThemeChange = onPreviewThemeChange,
            onAppliedTheme = onServerThemeApplied,
            onDismiss = onDismissServerThemePicker
        )
    }

    if (showHotRankingSheet) {
        val rankingSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissHotRanking,
            sheetState = rankingSheetState,
            containerColor = Color(0xFF0C1328),
            dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.28f)) },
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            YeetalkHotRankingSheetContent(
                currentRoomId = currentRoomId,
                currentRoomTitle = currentRoomTitle,
                currentRoomShortId = currentRoomShortId,
                currentRoomTag = currentRoomTag,
                currentRoomAvatarUrl = currentRoomAvatarUrl,
                currentRoomHeat = currentRoomHeat,
                onRoomClick = onHotRoomClick,
                onSendGiftClick = onHotRankingGiftClick
            )
        }
    }
}
