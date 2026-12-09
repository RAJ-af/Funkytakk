package com.example.ui.screens.voiceroom

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.FunkyPlayIcon
import com.example.ui.components.FunkySendIcon
import com.example.ui.components.PresenceAvatar
import com.example.ui.components.Soft3DFloatingBubble
import com.example.ui.components.Soft3DLeaveDoor
import com.example.ui.components.Soft3DReportShield
import com.example.ui.components.SoftBackIcon
import com.example.ui.components.SoftForwardArrowIcon
import com.example.ui.components.SoftGroupIcon
import com.example.ui.components.SoftMoonIcon
import com.example.ui.components.SoftSettingsGearIcon
import com.example.ui.components.SoftShareIcon
import com.example.ui.components.SoftSparkleIcon
import com.example.ui.components.SoftSunIcon
import com.example.ui.screens.ChillGoldIcon
import com.example.ui.screens.ChillPurpleAccent
import com.example.ui.screens.CustomBriefcaseOutlineIcon
import com.example.ui.screens.CustomChatBubbleIcon
import com.example.ui.screens.CustomGiftBoxIcon
import com.example.ui.screens.CustomMicIcon
import com.example.ui.screens.CustomMoodSmileOutline
import com.example.ui.screens.CustomPendingHourglassIcon
import com.example.ui.screens.CustomRaisedHandIcon
import com.example.ui.screens.CustomReactionSmileIcon
import com.example.ui.screens.RoomTheme
import com.example.ui.screens.roomThemes

@Immutable
data class YeetalkParticipantThumb(
    val userId: String,
    val name: String,
    val avatarUrl: String,
    val countryCode: String
)

/**
 * YeeTalk-inspired compact translucent room header:
 * Left capsule: Back chevron + Room Title / ID + compact tools/settings icon.
 * Right pill: Live flame/heat counter (real participant count + pending request indicator).
 */
@Composable
fun YeetalkRoomTopHeader(
    roomTitle: String,
    displayShortCode: String,
    realPeopleCount: Int,
    pendingRequestsCount: Int,
    isCurrentUserHost: Boolean,
    currentTheme: RoomTheme,
    onBackClick: () -> Unit,
    onTitleClick: () -> Unit,
    onToolsClick: () -> Unit,
    onPeopleCountClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillBg = when {
        currentTheme.isNeonLuxe -> currentTheme.cardBgColor
        currentTheme.isDark -> Color.Black.copy(alpha = 0.30f)
        else -> Color.White.copy(alpha = 0.80f)
    }
    val pillBorder = when {
        currentTheme.isNeonLuxe -> currentTheme.cardBorderColor
        currentTheme.isDark -> Color.White.copy(alpha = 0.14f)
        else -> Color.White.copy(alpha = 0.94f)
    }
    val textColor = currentTheme.primaryTextColor
    val subTextColor = currentTheme.secondaryTextColor

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(end = 10.dp)
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(pillBg)
                .border(0.8.dp, pillBorder, RoundedCornerShape(24.dp))
                .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable { onBackClick() }
                    .testTag("room_header_back_button"),
                contentAlignment = Alignment.Center
            ) {
                SoftBackIcon(size = 16.dp, color = textColor)
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(min = 56.dp, max = 168.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onTitleClick() }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = roomTitle,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "ID:$displayShortCode",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = subTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            currentTheme.isNeonLuxe && currentTheme.isDark -> currentTheme.accentColor.copy(alpha = 0.16f)
                            currentTheme.isDark -> Color.White.copy(alpha = 0.12f)
                            else -> currentTheme.accentColor.copy(alpha = 0.14f)
                        }
                    )
                    .clickable { onToolsClick() }
                    .testTag("room_header_tools_button"),
                contentAlignment = Alignment.Center
            ) {
                CustomBriefcaseOutlineIcon(
                    tint = textColor.copy(alpha = 0.90f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        // Right live flame + count pill (real active user count, or pending request cue for host)
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(pillBg)
                .border(0.8.dp, pillBorder, RoundedCornerShape(20.dp))
                .clickable { onPeopleCountClick() }
                .padding(horizontal = 11.dp, vertical = 6.dp)
                .testTag("room_header_live_pill"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            YeetalkMiniFlameIcon(
                useNeonLuxe = currentTheme.isNeonLuxe,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "$realPeopleCount",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                maxLines = 1
            )
            if (isCurrentUserHost && pendingRequestsCount > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(ChillGoldIcon)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "+$pendingRequestsCount",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF1E1B18)
                    )
                }
            }
        }
    }
}

/**
 * YeeTalk-inspired compact middle Listeners strip:
 * [👥 count] + horizontal small avatars with flag badges + trailing chevron.
 */
@Composable
fun YeetalkListenersStrip(
    realPeopleCount: Int,
    participants: List<YeetalkParticipantThumb>,
    currentTheme: RoomTheme,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillBg = when {
        currentTheme.isNeonLuxe -> currentTheme.cardBgColor
        currentTheme.isDark -> Color.Black.copy(alpha = 0.28f)
        else -> Color.White.copy(alpha = 0.78f)
    }
    val pillBorder = when {
        currentTheme.isNeonLuxe -> currentTheme.cardBorderColor
        currentTheme.isDark -> Color.White.copy(alpha = 0.10f)
        else -> Color.White.copy(alpha = 0.90f)
    }
    val iconColor = currentTheme.primaryTextColor

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(pillBg)
            .border(0.8.dp, pillBorder, RoundedCornerShape(22.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("room_listeners_strip"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SoftGroupIcon(size = 15.dp, color = iconColor.copy(alpha = 0.85f))
            Text(
                text = "$realPeopleCount",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = iconColor
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(
                items = participants.take(12),
                key = { it.userId.ifBlank { it.name } }
            ) { person ->
                PresenceAvatar(
                    avatarUrl = person.avatarUrl,
                    size = 26.dp,
                    isOnline = true,
                    countryCode = person.countryCode.ifBlank { null },
                    userId = person.userId,
                    showFlagBadge = true,
                    enableFrameAnimation = false
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        SoftForwardArrowIcon(
            size = 14.dp,
            color = iconColor.copy(alpha = 0.75f)
        )
    }
}

/**
 * YeeTalk-inspired single minimalist bottom control bar:
 * Input capsule ("Say something...") + small clean circular Mic/Apply, DM, React, More (≡), and Gift icons.
 */
@Composable
fun YeetalkBottomBar(
    chatInputValue: String,
    onChatInputChange: (String) -> Unit,
    chatPlaceholder: String,
    isChatBlocked: Boolean,
    isImeVisible: Boolean,
    showEmojiPicker: Boolean,
    onToggleEmojiPicker: () -> Unit,
    onSendMessage: (String) -> Unit,
    focusRequester: FocusRequester,
    isMicOn: Boolean,
    isListener: Boolean,
    isSpeakerRequestPending: Boolean,
    isSpeakerRequestSubmitting: Boolean,
    unreadDmCount: Int,
    currentTheme: RoomTheme,
    onMicOrApplyClick: () -> Unit,
    onDmChatClick: () -> Unit,
    onReactionsClick: () -> Unit,
    onMoreClick: () -> Unit,
    onGiftClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillBg = when {
        currentTheme.isNeonLuxe -> currentTheme.cardBgColor
        currentTheme.isDark -> Color.Black.copy(alpha = 0.34f)
        else -> Color.White.copy(alpha = 0.88f)
    }
    val pillBorder = when {
        isImeVisible -> currentTheme.accentColor.copy(alpha = 0.72f)
        currentTheme.isNeonLuxe -> currentTheme.cardBorderColor
        currentTheme.isDark -> Color.White.copy(alpha = 0.14f)
        else -> Color.White.copy(alpha = 0.96f)
    }
    val iconTint = when {
        currentTheme.isNeonLuxe -> currentTheme.primaryTextColor.copy(alpha = 0.92f)
        currentTheme.isDark -> Color.White.copy(alpha = 0.92f)
        else -> Color(0xFF1E293B)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("room_bottom_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Inline "Say something..." / "Talking..." input capsule
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(pillBg)
                .border(0.8.dp, pillBorder, RoundedCornerShape(22.dp))
                .clickable(enabled = !isChatBlocked) {
                    try {
                        focusRequester.requestFocus()
                    } catch (_: Exception) {}
                }
                .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = chatInputValue,
                onValueChange = onChatInputChange,
                enabled = !isChatBlocked,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .testTag("room_chat_input"),
                textStyle = TextStyle(
                    fontSize = 13.5.sp,
                    color = if (isChatBlocked) Color.Gray else currentTheme.primaryTextColor
                ),
                cursorBrush = SolidColor(currentTheme.accentColor),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = { onSendMessage(chatInputValue) }
                ),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (chatInputValue.isEmpty()) {
                            Text(
                                text = chatPlaceholder,
                                color = currentTheme.secondaryTextColor,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                }
            )

            if (isImeVisible || chatInputValue.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable { onToggleEmojiPicker() },
                    contentAlignment = Alignment.Center
                ) {
                    CustomMoodSmileOutline(
                        tint = if (showEmojiPicker) currentTheme.accentColor else currentTheme.secondaryTextColor,
                        modifier = Modifier.size(19.dp)
                    )
                }
                if (chatInputValue.isNotBlank()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(
                                if (currentTheme.isNeonLuxe) {
                                    Brush.linearGradient(listOf(Color(0xFFBBEF1F), Color(0xFFD6F95D)))
                                } else {
                                    Brush.linearGradient(listOf(currentTheme.accentColor, ChillPurpleAccent))
                                }
                            )
                            .clickable { onSendMessage(chatInputValue) }
                            .testTag("room_send_chat_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        FunkySendIcon(
                            color = if (currentTheme.isNeonLuxe) Color(0xFF0D0303) else Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        if (!isImeVisible) {
            // Mic or Request-to-Speak circular button
            val micBg = when {
                isListener && isSpeakerRequestPending -> Color(0xFFF59E0B).copy(alpha = 0.25f)
                isListener -> pillBg
                isMicOn -> Color(0xFF10B981).copy(alpha = if (currentTheme.isDark) 0.28f else 0.18f)
                else -> pillBg
            }
            val micTint = when {
                isListener && isSpeakerRequestPending -> Color(0xFFFBBF24)
                isListener -> iconTint
                isMicOn -> Color(0xFF34D399)
                else -> Color(0xFFF87171)
            }
            YeetalkBottomCircleButton(
                bgColor = micBg,
                borderColor = pillBorder,
                enabled = !(isListener && isSpeakerRequestSubmitting),
                onClick = onMicOrApplyClick,
                testTagName = "room_mic_toggle_button"
            ) {
                when {
                    isListener && isSpeakerRequestPending -> {
                        CustomPendingHourglassIcon(tint = micTint, modifier = Modifier.size(17.dp))
                    }
                    isListener -> {
                        CustomRaisedHandIcon(tint = micTint, modifier = Modifier.size(17.dp))
                    }
                    else -> {
                        CustomMicIcon(tint = micTint, isMuted = !isMicOn, modifier = Modifier.size(17.dp))
                    }
                }
            }

            // DM Private Messages circular button
            Box(contentAlignment = Alignment.TopEnd) {
                YeetalkBottomCircleButton(
                    bgColor = pillBg,
                    borderColor = pillBorder,
                    onClick = onDmChatClick,
                    testTagName = "room_dm_button"
                ) {
                    CustomChatBubbleIcon(tint = iconTint, modifier = Modifier.size(17.dp))
                }
                if (unreadDmCount > 0) {
                    Box(
                        modifier = Modifier
                            .offset(x = (-3).dp, y = 4.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (currentTheme.isNeonLuxe) currentTheme.secondaryGlowColor else Color(0xFFEF4444))
                            .border(1.dp, Color.White, CircleShape)
                    )
                }
            }

            // Reactions circular button
            YeetalkBottomCircleButton(
                bgColor = pillBg,
                borderColor = pillBorder,
                onClick = onReactionsClick,
                testTagName = "room_react_button"
            ) {
                CustomReactionSmileIcon(tint = iconTint, modifier = Modifier.size(17.dp))
            }

            // More (≡) circular button
            YeetalkBottomCircleButton(
                bgColor = pillBg,
                borderColor = pillBorder,
                onClick = onMoreClick,
                testTagName = "room_more_button"
            ) {
                YeetalkHamburgerLinesIcon(tint = iconTint, modifier = Modifier.size(16.dp))
            }

            // Gift circular button
            val giftPink = if (currentTheme.isNeonLuxe) currentTheme.secondaryGlowColor else Color(0xFFEC4899)
            YeetalkBottomCircleButton(
                bgColor = giftPink.copy(alpha = if (currentTheme.isDark) 0.24f else 0.14f),
                borderColor = giftPink.copy(alpha = 0.42f),
                onClick = onGiftClick,
                testTagName = "room_gift_button"
            ) {
                CustomGiftBoxIcon(
                    tint = if (currentTheme.isNeonLuxe) Color(0xFFFF4D88) else Color(0xFFF472B6),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun YeetalkBottomCircleButton(
    bgColor: Color,
    borderColor: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
    testTagName: String,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled) { onClick() }
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(bgColor)
                .border(0.8.dp, borderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

/**
 * Real-feature "More" sheet consolidating all room actions + Theme switcher with ZERO placeholders.
 */
@Composable
fun YeetalkMoreBottomSheetContent(
    currentThemeIndex: Int,
    isDarkMode: Boolean,
    isCurrentUserHost: Boolean,
    screenShareEnabled: Boolean,
    isScreenSharing: Boolean,
    roomGamesEnabled: Boolean,
    realPeopleCount: Int,
    pendingRequestsCount: Int,
    unreadDmCount: Int,
    onThemeSelect: (Int) -> Unit,
    onInviteClick: () -> Unit,
    onPeopleClick: () -> Unit,
    onMessagesClick: () -> Unit,
    onBubbleClick: () -> Unit,
    onEditRoomClick: () -> Unit,
    onScreenShareClick: () -> Unit,
    onGamesClick: () -> Unit,
    onReportClick: () -> Unit,
    onLeaveClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val activeTheme = roomThemes.getOrNull(currentThemeIndex)
    val isNeonLuxeSheet = activeTheme?.isNeonLuxe == true
    val textColor = when {
        isNeonLuxeSheet -> activeTheme!!.primaryTextColor
        isDarkMode -> Color.White
        else -> Color(0xFF0F172A)
    }
    val mutedColor = when {
        isNeonLuxeSheet -> activeTheme!!.secondaryTextColor
        isDarkMode -> Color.White.copy(alpha = 0.65f)
        else -> Color(0xFF64748B)
    }
    val tileBg = when {
        isNeonLuxeSheet -> activeTheme!!.cardBgColor
        isDarkMode -> Color.White.copy(alpha = 0.08f)
        else -> Color(0xFFF1F5F9)
    }
    val highlightAccent = activeTheme?.accentColor ?: Color(0xFFFBBF24)

    data class MoreActionItem(
        val label: String,
        val badgeText: String? = null,
        val isDestructive: Boolean = false,
        val testTagName: String,
        val icon: @Composable () -> Unit,
        val onClick: () -> Unit
    )

    val actions = buildList {
        add(
            MoreActionItem(
                label = "Invite",
                testTagName = "more_action_invite",
                icon = { SoftShareIcon(size = 20.dp, color = textColor) },
                onClick = {
                    onDismiss()
                    onInviteClick()
                }
            )
        )
        add(
            MoreActionItem(
                label = "People",
                badgeText = if (isCurrentUserHost && pendingRequestsCount > 0) "+$pendingRequestsCount" else "$realPeopleCount",
                testTagName = "more_action_people",
                icon = { SoftGroupIcon(size = 20.dp, color = textColor) },
                onClick = {
                    onDismiss()
                    onPeopleClick()
                }
            )
        )
        add(
            MoreActionItem(
                label = "Messages",
                badgeText = if (unreadDmCount > 0) "$unreadDmCount" else null,
                testTagName = "more_action_messages",
                icon = { CustomChatBubbleIcon(tint = textColor, modifier = Modifier.size(20.dp)) },
                onClick = {
                    onDismiss()
                    onMessagesClick()
                }
            )
        )
        add(
            MoreActionItem(
                label = "Bubble",
                testTagName = "more_action_bubble",
                icon = { Soft3DFloatingBubble(modifier = Modifier.size(26.dp)) },
                onClick = {
                    onDismiss()
                    onBubbleClick()
                }
            )
        )
        if (isCurrentUserHost) {
            add(
                MoreActionItem(
                    label = "Edit Room",
                    testTagName = "more_action_edit_room",
                    icon = { SoftSettingsGearIcon(size = 20.dp, color = textColor) },
                    onClick = {
                        onDismiss()
                        onEditRoomClick()
                    }
                )
            )
        }
        if (isCurrentUserHost && screenShareEnabled) {
            add(
                MoreActionItem(
                    label = if (isScreenSharing) "Stop Share" else "Share Screen",
                    testTagName = "more_action_screen_share",
                    icon = {
                        FunkyPlayIcon(
                            color = if (isScreenSharing) Color(0xFFEF4444) else Color(0xFF38BDF8),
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
        if (isCurrentUserHost && roomGamesEnabled) {
            add(
                MoreActionItem(
                    label = "Party Games",
                    testTagName = "more_action_games",
                    icon = { SoftSparkleIcon(size = 20.dp, color = ChillGoldIcon) },
                    onClick = {
                        onDismiss()
                        onGamesClick()
                    }
                )
            )
        }
        add(
            MoreActionItem(
                label = "Report",
                testTagName = "more_action_report",
                icon = { Soft3DReportShield(modifier = Modifier.size(24.dp)) },
                onClick = {
                    onDismiss()
                    onReportClick()
                }
            )
        )
        add(
            MoreActionItem(
                label = if (isCurrentUserHost) "Leave / End" else "Leave",
                isDestructive = true,
                testTagName = "more_action_leave",
                icon = { Soft3DLeaveDoor(modifier = Modifier.size(24.dp)) },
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
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 18.dp)
    ) {
        Text(
            text = stringResource(R.string.room_more_options),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )

        Spacer(modifier = Modifier.height(16.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            actions.chunked(4).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { item ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { item.onClick() }
                                .padding(vertical = 4.dp)
                                .testTag(item.testTagName)
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(15.dp))
                                        .background(
                                            if (item.isDestructive) Color(0xFFEF4444).copy(alpha = if (isDarkMode) 0.16f else 0.10f)
                                            else tileBg
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    item.icon()
                                }
                                if (item.badgeText != null) {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = 4.dp, y = (-4).dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(ChillGoldIcon)
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = item.badgeText,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFF1E1B18)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = item.label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (item.isDestructive) Color(0xFFEF4444) else mutedColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    repeat(4 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        HorizontalDivider(color = if (isDarkMode) Color.White.copy(alpha = 0.08f) else Color(0xFFE2E8F0))
        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = stringResource(R.string.room_theme_section),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            roomThemes.forEachIndexed { i, theme ->
                val isSel = i == currentThemeIndex
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onThemeSelect(i) }
                        .padding(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brush.verticalGradient(listOf(theme.startColor, theme.endColor)))
                            .border(
                                width = if (isSel) 2.dp else 1.dp,
                                color = if (isSel) theme.accentColor else (if (isDarkMode) Color.White.copy(alpha = 0.14f) else Color(0xFFE2E8F0)),
                                shape = RoundedCornerShape(14.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (theme.isNeonLuxe) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFBBEF1F))
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(theme.secondaryGlowColor)
                            )
                        }
                        if (theme.isDark) {
                            SoftMoonIcon(
                                size = 20.dp,
                                color = if (theme.isNeonLuxe) Color(0xFFEFF8FF) else Color(0xFFFBBF24)
                            )
                        } else {
                            SoftSunIcon(
                                size = 20.dp,
                                color = if (theme.isNeonLuxe) Color(0xFF0D0303) else Color(0xFFF59E0B)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    val displayLabel = if (theme.isNeonLuxe) {
                        if (theme.isDark) "Neon Luxe" else "Neon Mist"
                    } else {
                        theme.name.replace(Regex("^[^\\p{L}\\p{N}]+\\s*"), "").split(" ").firstOrNull().orEmpty()
                    }
                    Text(
                        text = displayLabel,
                        fontSize = 11.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) (if (isNeonLuxeSheet) highlightAccent else textColor) else mutedColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun YeetalkMiniFlameIcon(
    useNeonLuxe: Boolean = false,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val outer = Path().apply {
            moveTo(w * 0.54f, h * 0.06f)
            cubicTo(w * 0.78f, h * 0.28f, w * 0.90f, h * 0.52f, w * 0.78f, h * 0.78f)
            cubicTo(w * 0.68f, h * 0.94f, w * 0.30f, h * 0.94f, w * 0.20f, h * 0.74f)
            cubicTo(w * 0.12f, h * 0.52f, w * 0.30f, h * 0.30f, w * 0.54f, h * 0.06f)
            close()
        }
        drawPath(
            path = outer,
            brush = if (useNeonLuxe) {
                Brush.verticalGradient(listOf(Color(0xFFBBEF1F), Color(0xFFFF0055)))
            } else {
                Brush.verticalGradient(listOf(Color(0xFFFF8A00), Color(0xFFFB7185), Color(0xFFEC4899)))
            }
        )
        val inner = Path().apply {
            moveTo(w * 0.50f, h * 0.42f)
            cubicTo(w * 0.64f, h * 0.55f, w * 0.66f, h * 0.70f, w * 0.58f, h * 0.82f)
            cubicTo(w * 0.50f, h * 0.90f, w * 0.38f, h * 0.86f, w * 0.36f, h * 0.72f)
            cubicTo(w * 0.34f, h * 0.58f, w * 0.42f, h * 0.48f, w * 0.50f, h * 0.42f)
            close()
        }
        drawPath(
            path = inner,
            brush = if (useNeonLuxe) {
                Brush.verticalGradient(listOf(Color(0xFFEFF8FF), Color(0xFFBBEF1F)))
            } else {
                Brush.verticalGradient(listOf(Color(0xFFFFF3B0), Color(0xFFFFB703)))
            }
        )
    }
}

@Composable
private fun YeetalkHamburgerLinesIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val barH = h * 0.13f
        val r = CornerRadius(barH / 2f, barH / 2f)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.14f, h * 0.22f),
            size = Size(w * 0.72f, barH),
            cornerRadius = r
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.14f, h * 0.46f),
            size = Size(w * 0.54f, barH),
            cornerRadius = r
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.14f, h * 0.70f),
            size = Size(w * 0.72f, barH),
            cornerRadius = r
        )
    }
}
