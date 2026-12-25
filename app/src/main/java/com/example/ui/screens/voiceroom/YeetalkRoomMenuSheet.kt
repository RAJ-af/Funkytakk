package com.example.ui.screens.voiceroom

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.games.RoomGameRegistry
import com.example.ui.components.FunkyPlayIcon
import com.example.ui.components.Soft3DFloatingBubble
import com.example.ui.components.Soft3DLeaveDoor
import com.example.ui.components.Soft3DReportShield
import com.example.ui.components.SoftGroupIcon
import com.example.ui.components.SoftMoonIcon
import com.example.ui.components.SoftSettingsGearIcon
import com.example.ui.components.SoftShareIcon
import com.example.ui.components.SoftSparkleIcon
import com.example.ui.components.SoftSunIcon
import com.example.ui.screens.ChillGoldIcon
import com.example.ui.screens.CustomChatBubbleIcon
import com.example.ui.screens.CustomPendingHourglassIcon
import com.example.ui.screens.CustomRaisedHandIcon
import com.example.ui.screens.games.GameMiniArtworkBadge
import com.example.ui.screens.games.gameAccentColor
import com.example.ui.screens.roomThemes

private data class YeetalkMenuItem(
    val label: String,
    val badgeText: String? = null,
    val isArtwork: Boolean = false,
    val isActive: Boolean = false,
    val testTagName: String,
    val icon: @Composable () -> Unit,
    val onClick: () -> Unit
)

/**
 * Exact Yeetalk-style "☰" Room Menu dark navy modal sheet:
 * - Room game: real PNG board games + party games
 * - Room Tools: Request Mic / Screen Share / People / Messages / Bubble / Clear Screen / Decoration (inline Starry Night & themes)
 * - Room setup: Layout Switch (1-seat <-> 8-seat) / Invite / Edit Room / Report / Exit
 * Every visible control has a real, functional handler (no fake VIP upsells or dead-end buttons).
 */
@Composable
fun YeetalkRoomMenuSheetContent(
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
    onDismiss: () -> Unit,
    hubBoardGamesAvailable: Boolean = false,
    onStartBoardGameQuick: (gameId: String, maxPlayers: Int) -> Unit = { _, _ -> },
    isCurrentUserListener: Boolean = false,
    isSpeakerRequestPending: Boolean = false,
    onRequestMicClick: () -> Unit = {},
    roomThemesEnabled: Boolean = false,
    onOpenServerThemePicker: () -> Unit = {},
    roomSongsEnabled: Boolean = true,
    onMusicClick: () -> Unit = {}
) {
    var showDecorationThemes by remember { mutableStateOf(false) }

    val textColor = Color.White
    val mutedColor = Color.White.copy(alpha = 0.66f)
    val circleBg = Color(0xFF18223D)
    val circleBorder = Color.White.copy(alpha = 0.10f)

    val gameItems = buildList {
        if (isCurrentUserHost && roomGamesEnabled) {
            add(
                YeetalkMenuItem(
                    label = "Party Games",
                    testTagName = "more_action_games",
                    icon = { SoftSparkleIcon(size = 22.dp, color = ChillGoldIcon) },
                    onClick = {
                        onDismiss()
                        onGamesClick()
                    }
                )
            )
        }
        if (hubBoardGamesAvailable) {
            RoomGameRegistry.boardGameOptions.forEach { opt ->
                val shortLabel = when (opt.hubId) {
                    "ludo" -> "Flight Ludo"
                    "snakes" -> "Snakes"
                    "xo" -> "XO"
                    else -> opt.title.substringBefore(" ")
                }
                add(
                    YeetalkMenuItem(
                        label = shortLabel,
                        badgeText = "${opt.defaultMax}P",
                        isArtwork = true,
                        testTagName = "more_action_board_${opt.hubId}",
                        icon = {
                            GameMiniArtworkBadge(
                                gameId = opt.hubId,
                                accent = gameAccentColor(opt.hubId),
                                cornerRadius = 15.dp,
                                iconSize = 24.dp,
                                modifier = Modifier.size(52.dp)
                            )
                        },
                        onClick = {
                            onDismiss()
                            onStartBoardGameQuick(opt.hubId, opt.defaultMax)
                        }
                    )
                )
            }
        }
    }

    val toolItems = buildList {
        if (isCurrentUserListener && !isCurrentUserHost) {
            add(
                YeetalkMenuItem(
                    label = if (isSpeakerRequestPending) "Requested" else "Request Mic",
                    testTagName = "more_action_request_mic",
                    icon = {
                        if (isSpeakerRequestPending) {
                            CustomPendingHourglassIcon(tint = Color(0xFFFBBF24), modifier = Modifier.size(21.dp))
                        } else {
                            CustomRaisedHandIcon(tint = Color(0xFF38BDF8), modifier = Modifier.size(21.dp))
                        }
                    },
                    onClick = {
                        onDismiss()
                        onRequestMicClick()
                    }
                )
            )
        }
        if (isCurrentUserHost && screenShareEnabled) {
            add(
                YeetalkMenuItem(
                    label = if (isScreenSharing) "Stop Share" else "Share screen",
                    isActive = isScreenSharing,
                    testTagName = "more_action_screen_share",
                    icon = {
                        FunkyPlayIcon(
                            color = if (isScreenSharing) Color(0xFFEF4444) else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    onClick = {
                        onDismiss()
                        onScreenShareClick()
                    }
                )
            )
        }
        add(
            YeetalkMenuItem(
                label = "People",
                badgeText = if (isCurrentUserHost && pendingRequestsCount > 0) "+$pendingRequestsCount" else "$realPeopleCount",
                testTagName = "more_action_people",
                icon = { SoftGroupIcon(size = 20.dp, color = Color.White) },
                onClick = {
                    onDismiss()
                    onPeopleClick()
                }
            )
        )
        add(
            YeetalkMenuItem(
                label = "Messages",
                badgeText = if (unreadDmCount > 0) "$unreadDmCount" else null,
                testTagName = "more_action_messages",
                icon = { CustomChatBubbleIcon(tint = Color.White, modifier = Modifier.size(20.dp)) },
                onClick = {
                    onDismiss()
                    onMessagesClick()
                }
            )
        )
        if (roomSongsEnabled) {
            add(
                YeetalkMenuItem(
                    label = stringResource(R.string.room_song_title_music),
                    testTagName = "more_action_music",
                    icon = {
                        com.example.ui.screens.songs.SongNoteIcon(
                            color = Color(0xFFFFB627),
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    onClick = {
                        onDismiss()
                        onMusicClick()
                    }
                )
            )
        }
        if (roomThemesEnabled) {
            if (isCurrentUserHost) {
                add(
                    YeetalkMenuItem(
                        label = stringResource(R.string.room_theme_menu_label),
                        testTagName = "more_action_server_theme",
                        icon = { YeetalkShirtOutlineIcon(tint = Color.White, modifier = Modifier.size(21.dp)) },
                        onClick = {
                            onDismiss()
                            onOpenServerThemePicker()
                        }
                    )
                )
            }
        } else {
            add(
                YeetalkMenuItem(
                    label = "Decoration",
                    isActive = showDecorationThemes,
                    testTagName = "more_action_decoration",
                    icon = { YeetalkShirtOutlineIcon(tint = Color.White, modifier = Modifier.size(21.dp)) },
                    onClick = { showDecorationThemes = !showDecorationThemes }
                )
            )
        }
        add(
            YeetalkMenuItem(
                label = stringResource(R.string.room_clear_screen),
                testTagName = "more_action_clear_screen",
                icon = { YeetalkClearScreenOutlineIcon(tint = Color.White, modifier = Modifier.size(21.dp)) },
                onClick = {
                    onDismiss()
                    onClearScreenClick()
                }
            )
        )
        add(
            YeetalkMenuItem(
                label = "Bubble",
                testTagName = "more_action_bubble",
                icon = { Soft3DFloatingBubble(modifier = Modifier.size(24.dp)) },
                onClick = {
                    onDismiss()
                    onBubbleClick()
                }
            )
        )
    }

    val setupItems = buildList {
        add(
            YeetalkMenuItem(
                label = stringResource(R.string.room_layout_switch),
                badgeText = if (isEightSeatLayout) "8" else "1",
                isActive = isEightSeatLayout,
                testTagName = "more_action_layout_switch",
                icon = { YeetalkLayoutSwitchIcon(tint = Color.White, modifier = Modifier.size(22.dp)) },
                onClick = { onToggleLayoutSwitch() }
            )
        )
        add(
            YeetalkMenuItem(
                label = "Share",
                testTagName = "more_action_invite",
                icon = { SoftShareIcon(size = 20.dp, color = Color.White) },
                onClick = {
                    onDismiss()
                    onInviteClick()
                }
            )
        )
        if (isCurrentUserHost) {
            add(
                YeetalkMenuItem(
                    label = "Edit Room",
                    testTagName = "more_action_edit_room",
                    icon = { SoftSettingsGearIcon(size = 20.dp, color = Color.White) },
                    onClick = {
                        onDismiss()
                        onEditRoomClick()
                    }
                )
            )
        }
        add(
            YeetalkMenuItem(
                label = "Report",
                testTagName = "more_action_report",
                icon = { Soft3DReportShield(modifier = Modifier.size(22.dp)) },
                onClick = {
                    onDismiss()
                    onReportClick()
                }
            )
        )
        add(
            YeetalkMenuItem(
                label = if (isCurrentUserHost) "Leave / End" else "Exit",
                testTagName = "more_action_leave",
                icon = { Soft3DLeaveDoor(modifier = Modifier.size(22.dp)) },
                onClick = {
                    onDismiss()
                    onLeaveClick()
                }
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .padding(bottom = 16.dp)
            .testTag("yeetalk_room_menu_sheet"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (gameItems.isNotEmpty()) {
            YeetalkMenuGridSection(
                title = stringResource(R.string.room_more_game_section),
                items = gameItems,
                titleColor = textColor,
                labelColor = mutedColor,
                circleBg = circleBg,
                circleBorder = circleBorder
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        }

        YeetalkMenuGridSection(
            title = stringResource(R.string.room_more_tools_section),
            items = toolItems,
            titleColor = textColor,
            labelColor = mutedColor,
            circleBg = circleBg,
            circleBorder = circleBorder
        )

        AnimatedVisibility(visible = showDecorationThemes) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.room_theme_section),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    roomThemes.forEachIndexed { idx, theme ->
                        val isSel = idx == currentThemeIndex
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onThemeSelect(idx) }
                                .padding(2.dp)
                                .testTag("room_theme_swatch_$idx")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(Brush.verticalGradient(listOf(theme.startColor, theme.endColor)))
                                    .border(
                                        width = if (isSel) 2.2.dp else 1.dp,
                                        color = if (isSel) theme.accentColor else circleBorder,
                                        shape = RoundedCornerShape(15.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (theme.isDark) {
                                    SoftMoonIcon(
                                        size = 18.dp,
                                        color = if (theme.isStarryNight) Color(0xFFBAE6FD) else Color(0xFFFBBF24)
                                    )
                                } else {
                                    SoftSunIcon(size = 18.dp, color = Color(0xFFF59E0B))
                                }
                            }
                            Spacer(modifier = Modifier.height(5.dp))
                            val shortName = when {
                                theme.isStarryNight -> "Starry"
                                theme.isNeonLuxe -> if (theme.isDark) "Neon" else "Mist"
                                else -> theme.name.replace(Regex("^[^\\p{L}\\p{N}]+\\s*"), "").split(" ").firstOrNull().orEmpty()
                            }
                            Text(
                                text = shortName,
                                fontSize = 11.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSel) Color.White else mutedColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        YeetalkMenuGridSection(
            title = stringResource(R.string.room_more_setup_section),
            items = setupItems,
            titleColor = textColor,
            labelColor = mutedColor,
            circleBg = circleBg,
            circleBorder = circleBorder
        )
    }
}

@Composable
private fun YeetalkMenuGridSection(
    title: String,
    items: List<YeetalkMenuItem>,
    titleColor: Color,
    labelColor: Color,
    circleBg: Color,
    circleBorder: Color
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = titleColor
        )
        items.chunked(5).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowItems.forEach { item ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .testTag(item.testTagName)
                            .clickable { item.onClick() }
                            .padding(vertical = 4.dp)
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            if (item.isArtwork) {
                                Box(
                                    modifier = Modifier.size(52.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    item.icon()
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (item.isActive) Color(0xFF2563EB).copy(alpha = 0.42f) else circleBg
                                        )
                                        .border(
                                            width = if (item.isActive) 1.2.dp else 0.75.dp,
                                            color = if (item.isActive) Color(0xFF60A5FA) else circleBorder,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    item.icon()
                                }
                            }
                            if (item.badgeText != null) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = 4.dp, y = (-3).dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(ChillGoldIcon)
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = item.badgeText,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFF1E1B18)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = item.label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = labelColor,
                            textAlign = TextAlign.Center,
                            lineHeight = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                repeat(5 - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun YeetalkShirtOutlineIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.34f, h * 0.16f)
            quadraticTo(w * 0.50f, h * 0.28f, w * 0.66f, h * 0.16f)
            lineTo(w * 0.88f, h * 0.32f)
            lineTo(w * 0.78f, h * 0.50f)
            lineTo(w * 0.68f, h * 0.44f)
            lineTo(w * 0.68f, h * 0.84f)
            lineTo(w * 0.32f, h * 0.84f)
            lineTo(w * 0.32f, h * 0.44f)
            lineTo(w * 0.22f, h * 0.50f)
            lineTo(w * 0.12f, h * 0.32f)
            close()
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun YeetalkClearScreenOutlineIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.14f, h * 0.14f),
            size = Size(w * 0.72f, h * 0.72f),
            cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
            style = stroke
        )
        drawLine(tint, Offset(w * 0.30f, h * 0.36f), Offset(w * 0.70f, h * 0.36f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.30f, h * 0.56f), Offset(w * 0.56f, h * 0.56f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        val arrow = Path().apply {
            moveTo(w * 0.58f, h * 0.66f)
            lineTo(w * 0.78f, h * 0.66f)
            lineTo(w * 0.68f, h * 0.56f)
            moveTo(w * 0.78f, h * 0.66f)
            lineTo(w * 0.68f, h * 0.76f)
        }
        drawPath(arrow, color = tint, style = stroke)
    }
}

@Composable
private fun YeetalkLayoutSwitchIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawArc(
            color = tint,
            startAngle = 90f,
            sweepAngle = 210f,
            useCenter = false,
            topLeft = Offset(w * 0.14f, h * 0.24f),
            size = Size(w * 0.54f, h * 0.52f),
            style = stroke
        )
        drawLine(tint, Offset(w * 0.42f, h * 0.52f), Offset(w * 0.84f, h * 0.52f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        val rTip = Path().apply {
            moveTo(w * 0.72f, h * 0.42f)
            lineTo(w * 0.84f, h * 0.52f)
            lineTo(w * 0.72f, h * 0.62f)
        }
        drawPath(rTip, color = tint, style = stroke)
        drawLine(tint, Offset(w * 0.42f, h * 0.76f), Offset(w * 0.84f, h * 0.76f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
    }
}
