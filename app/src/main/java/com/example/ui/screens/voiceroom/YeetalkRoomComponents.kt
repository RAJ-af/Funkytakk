package com.example.ui.screens.voiceroom

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.SpeakerRequestItem
import com.example.ui.components.FunkyPlayIcon
import com.example.ui.components.FunkySendIcon
import com.example.ui.components.PresenceAvatar
import com.example.ui.components.Soft3DFloatingBubble
import com.example.ui.components.Soft3DLeaveDoor
import com.example.ui.components.Soft3DReportShield
import com.example.ui.components.SoftBackIcon
import com.example.ui.components.SoftCloseIcon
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

@Immutable
data class YeetalkDrawerParticipant(
    val userId: String,
    val name: String,
    val avatarUrl: String,
    val countryCode: String,
    val level: Int = 1,
    val isHost: Boolean = false,
    val isSpeaker: Boolean = false,
    val isMuted: Boolean = true,
    val nativeLanguages: List<String> = emptyList(),
    val learningLanguages: List<String> = emptyList()
)

private fun toYeetalkLangCode(raw: String): String {
    val clean = raw.trim()
    if (clean.isBlank()) return ""
    val lower = clean.lowercase()
    return when {
        lower.startsWith("english") || lower == "en" -> "EN"
        lower.startsWith("hindi") || lower == "hi" -> "HI"
        lower.startsWith("korean") || lower == "ko" -> "KO"
        lower.startsWith("japanese") || lower == "ja" || lower == "jp" -> "JA"
        lower.startsWith("chinese") || lower.startsWith("mandarin") || lower == "zh" || lower == "cn" -> "CN"
        lower.startsWith("spanish") || lower == "es" -> "ES"
        lower.startsWith("french") || lower == "fr" -> "FR"
        lower.startsWith("german") || lower == "de" -> "DE"
        lower.startsWith("arabic") || lower == "ar" -> "AR"
        lower.startsWith("russian") || lower == "ru" -> "RU"
        lower.startsWith("portuguese") || lower == "pt" -> "PT"
        lower.startsWith("turkish") || lower == "tr" -> "TR"
        lower.startsWith("vietnamese") || lower == "vi" -> "VI"
        lower.startsWith("thai") || lower == "th" -> "TH"
        lower.startsWith("indonesian") || lower == "id" -> "ID"
        lower.startsWith("italian") || lower == "it" -> "IT"
        lower.startsWith("armenian") || lower == "hy" -> "HY"
        clean.length <= 3 -> clean.uppercase()
        else -> clean.take(2).uppercase()
    }
}

/**
 * YeeTalk-inspired compact translucent room header:
 * Left capsule: Back chevron + Room Title / ID + briefcase/tools icon.
 * Right side: Dual frosted pills -> [🔥 count] + [👥 count] (clicking opens Right Side Drawer).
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
        currentTheme.isNeonLuxe && currentTheme.isDark -> Color(0xFF0B1020).copy(alpha = 0.62f)
        currentTheme.isNeonLuxe -> currentTheme.cardBgColor
        currentTheme.isDark -> Color(0xFF0A101E).copy(alpha = 0.48f)
        else -> Color.White.copy(alpha = 0.84f)
    }
    val pillBorder = when {
        currentTheme.isNeonLuxe -> currentTheme.cardBorderColor
        currentTheme.isDark -> Color.White.copy(alpha = 0.16f)
        else -> Color.White.copy(alpha = 0.96f)
    }
    val textColor = currentTheme.primaryTextColor
    val subTextColor = currentTheme.secondaryTextColor

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left pill: Back + Title + ID + Briefcase icon
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(end = 8.dp)
                .heightIn(min = 46.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(pillBg)
                .border(0.9.dp, pillBorder, RoundedCornerShape(24.dp))
                .padding(start = 4.dp, end = 7.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { onBackClick() }
                    .testTag("room_header_back_button"),
                contentAlignment = Alignment.Center
            ) {
                SoftBackIcon(size = 15.dp, color = textColor)
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(min = 54.dp, max = 166.dp)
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
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            currentTheme.isNeonLuxe && currentTheme.isDark -> currentTheme.accentColor.copy(alpha = 0.18f)
                            currentTheme.isDark -> Color.White.copy(alpha = 0.13f)
                            else -> currentTheme.accentColor.copy(alpha = 0.14f)
                        }
                    )
                    .clickable { onToolsClick() }
                    .testTag("room_header_tools_button"),
                contentAlignment = Alignment.Center
            ) {
                CustomBriefcaseOutlineIcon(
                    tint = textColor.copy(alpha = 0.92f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        // Right side: Dual YeeTalk pills [🔥 count] + [👥 count]
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Flame / Activity pill with subtle live dot
            Row(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(pillBg)
                    .border(0.9.dp, pillBorder, RoundedCornerShape(20.dp))
                    .clickable { onToolsClick() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("room_header_live_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (realPeopleCount > 0) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF22C55E))
                    )
                }
                YeetalkMiniFlameIcon(
                    useNeonLuxe = currentTheme.isNeonLuxe,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (realPeopleCount > 0) "$realPeopleCount" else "-",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    maxLines = 1
                )
            }

            // People Drawer pill ([👥 count] + pending badge for host)
            Row(
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(pillBg)
                    .border(0.8.dp, pillBorder, RoundedCornerShape(20.dp))
                    .clickable { onPeopleCountClick() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("room_header_people_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                SoftGroupIcon(
                    size = 14.dp,
                    color = textColor.copy(alpha = 0.90f)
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
}

/**
 * YeeTalk-inspired compact middle Listeners strip (preserved for any callers).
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
 * YeeTalk-inspired Right Slide-Over Drawer:
 * - Group Chat ("+ Add Group Chat")
 * - Talkers(N): Avatar + Flag + [Level] Name + Host badge + underlined LANG ⇄ LANG
 * - Pending Speaker Requests (for Host)
 * - Audience(N) + Refresh ↻: Listener rows + host-only mic+ (Invite to Mic) and X (Kick) buttons
 */
@Composable
fun YeetalkParticipantsSideDrawer(
    visible: Boolean,
    talkers: List<YeetalkDrawerParticipant>,
    audience: List<YeetalkDrawerParticipant>,
    pendingRequests: List<SpeakerRequestItem>,
    isCurrentUserHost: Boolean,
    isRefreshing: Boolean,
    currentTheme: RoomTheme,
    onDismiss: () -> Unit,
    onAddGroupChatClick: () -> Unit,
    onTalkerClick: (YeetalkDrawerParticipant) -> Unit,
    onAudienceClick: (YeetalkDrawerParticipant) -> Unit,
    onInviteToMicClick: (userId: String, userName: String) -> Unit,
    onKickUserClick: (userId: String, userName: String) -> Unit,
    onRespondToSpeakerRequest: (requestId: String, accept: Boolean) -> Unit,
    onRefreshAudience: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = visible) {
        onDismiss()
    }

    val drawerDark = currentTheme.isDark || currentTheme.isNeonLuxe
    val drawerBg = when {
        currentTheme.isNeonLuxe && currentTheme.isDark -> Color(0xFF0B0E17)
        currentTheme.isDark -> Color(0xFF0A142B)
        else -> Color(0xFFF8FAFC)
    }
    val textPrimary = if (drawerDark) Color.White else Color(0xFF0F172A)
    val textMuted = if (drawerDark) Color.White.copy(alpha = 0.56f) else Color(0xFF64748B)
    val accentTeal = if (currentTheme.isNeonLuxe) currentTheme.accentColor else Color(0xFF22D3EE)
    val rowButtonBg = if (drawerDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE2E8F0)

    val refreshRotation by animateFloatAsState(
        targetValue = if (isRefreshing) 360f else 0f,
        animationSpec = tween(durationMillis = 500, easing = LinearEasing),
        label = "drawerRefreshSpin"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // Scrim
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
                    .testTag("room_people_drawer_scrim")
            )
        }

        // Slide-in Right Panel
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(250)),
            exit = slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(210)),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.76f)
                    .widthIn(min = 270.dp, max = 330.dp)
                    .background(drawerBg)
                    .border(
                        width = 0.8.dp,
                        color = if (drawerDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE2E8F0),
                        shape = RoundedCornerShape(0.dp)
                    )
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .testTag("room_people_side_drawer")
            ) {
                // Group Chat Header + Add Group Chat action
                Text(
                    text = stringResource(R.string.room_drawer_group_chat),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = textMuted
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            onDismiss()
                            onAddGroupChatClick()
                        }
                        .padding(vertical = 4.dp)
                        .testTag("drawer_add_group_chat_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .border(1.4.dp, accentTeal.copy(alpha = 0.85f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(18.dp)) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val arm = size.minDimension * 0.38f
                            drawLine(
                                color = accentTeal,
                                start = Offset(cx - arm, cy),
                                end = Offset(cx + arm, cy),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = accentTeal,
                                start = Offset(cx, cy - arm),
                                end = Offset(cx, cy + arm),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.room_drawer_add_group_chat),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = accentTeal
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Talkers Section
                    item(key = "header_talkers") {
                        Text(
                            text = stringResource(R.string.room_drawer_talkers_format, talkers.size),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = textMuted
                        )
                    }

                    items(
                        items = talkers,
                        key = { "talker_${it.userId.ifBlank { it.name }}" }
                    ) { talker ->
                        YeetalkDrawerPersonRow(
                            person = talker,
                            textPrimary = textPrimary,
                            textMuted = textMuted,
                            drawerDark = drawerDark,
                            showHostBadge = talker.isHost,
                            showAudienceHostControls = false,
                            buttonBg = rowButtonBg,
                            onRowClick = { onTalkerClick(talker) },
                            onInviteToMicClick = {},
                            onKickUserClick = {}
                        )
                    }

                    // Host Pending Speaker Requests inside Drawer
                    if (isCurrentUserHost && pendingRequests.isNotEmpty()) {
                        item(key = "header_pending_requests") {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Mic Requests (${pendingRequests.size})",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = ChillGoldIcon
                            )
                        }
                        items(
                            items = pendingRequests,
                            key = { "req_${it.id}" }
                        ) { req ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (drawerDark) Color.White.copy(alpha = 0.06f) else Color.White)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PresenceAvatar(
                                    avatarUrl = req.requesterAvatar,
                                    size = 34.dp,
                                    userId = req.userId,
                                    showFlagBadge = false,
                                    enableFrameAnimation = false
                                )
                                Text(
                                    text = req.requesterName.ifBlank { "Listener" },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(rowButtonBg)
                                        .clickable { onRespondToSpeakerRequest(req.id, false) }
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Text("No", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = textMuted)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(ChillGoldIcon)
                                        .clickable { onRespondToSpeakerRequest(req.id, true) }
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Text("Allow", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1B18))
                                }
                            }
                        }
                    }

                    // Audience Header + Refresh icon
                    item(key = "header_audience") {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.room_drawer_audience_format, audience.size),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = textMuted
                            )
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { onRefreshAudience() }
                                    .testTag("drawer_refresh_audience_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                YeetalkRefreshArrowIcon(
                                    tint = textPrimary.copy(alpha = 0.85f),
                                    rotationDeg = refreshRotation,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    if (audience.isEmpty()) {
                        item(key = "empty_audience") {
                            Text(
                                text = "No listeners yet",
                                fontSize = 12.5.sp,
                                color = textMuted.copy(alpha = 0.72f),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    } else {
                        items(
                            items = audience,
                            key = { "aud_${it.userId.ifBlank { it.name }}" }
                        ) { listener ->
                            YeetalkDrawerPersonRow(
                                person = listener,
                                textPrimary = textPrimary,
                                textMuted = textMuted,
                                drawerDark = drawerDark,
                                showHostBadge = false,
                                showAudienceHostControls = isCurrentUserHost && listener.userId.isNotBlank(),
                                buttonBg = rowButtonBg,
                                onRowClick = { onAudienceClick(listener) },
                                onInviteToMicClick = {
                                    onInviteToMicClick(listener.userId, listener.name)
                                },
                                onKickUserClick = {
                                    onKickUserClick(listener.userId, listener.name)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YeetalkDrawerPersonRow(
    person: YeetalkDrawerParticipant,
    textPrimary: Color,
    textMuted: Color,
    drawerDark: Boolean,
    showHostBadge: Boolean,
    showAudienceHostControls: Boolean,
    buttonBg: Color,
    onRowClick: () -> Unit,
    onInviteToMicClick: () -> Unit,
    onKickUserClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onRowClick() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PresenceAvatar(
            avatarUrl = person.avatarUrl,
            size = 42.dp,
            isOnline = true,
            countryCode = person.countryCode.ifBlank { null },
            userId = person.userId,
            showFlagBadge = true,
            enableFrameAnimation = false
        )

        Spacer(modifier = Modifier.width(10.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Level pill badge ([1])
                if (person.isSpeaker || person.isHost) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 17.dp, minHeight = 16.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (drawerDark) Color.White.copy(alpha = 0.22f) else Color(0xFFE2E8F0))
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${person.level}",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = textPrimary
                        )
                    }
                }

                Text(
                    text = person.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                if (showHostBadge) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF7C3AED)),
                        contentAlignment = Alignment.Center
                    ) {
                        YeetalkHomeRoofIcon(
                            tint = Color.White,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }

            // Language pair line: KO ⇄ HY CN EN
            val nativeCodes = person.nativeLanguages.map(::toYeetalkLangCode).filter { it.isNotBlank() }.distinct().take(2)
            val learningCodes = person.learningLanguages.map(::toYeetalkLangCode).filter { it.isNotBlank() }.distinct().take(3)
            val leftCode = nativeCodes.joinToString(" ").ifBlank { "EN" }
            val rightCode = learningCodes.joinToString(" ").ifBlank { "HI" }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = leftCode,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textMuted,
                    textDecoration = TextDecoration.Underline,
                    maxLines = 1
                )
                Text(
                    text = "⇄",
                    fontSize = 10.sp,
                    color = textMuted
                )
                Text(
                    text = rightCode,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textMuted,
                    textDecoration = TextDecoration.Underline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (showAudienceHostControls) {
            Spacer(modifier = Modifier.width(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // mic+ Invite to Speaker Seat
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(buttonBg)
                        .clickable { onInviteToMicClick() }
                        .testTag("drawer_invite_mic_${person.userId}"),
                    contentAlignment = Alignment.Center
                ) {
                    YeetalkMicPlusVectorIcon(
                        tint = textPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // X Kick from Room
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(buttonBg)
                        .clickable { onKickUserClick() }
                        .testTag("drawer_kick_user_${person.userId}"),
                    contentAlignment = Alignment.Center
                ) {
                    SoftCloseIcon(
                        size = 13.dp,
                        color = textPrimary
                    )
                }
            }
        }
    }
}

/**
 * YeeTalk 5-column dark reaction sheet triggered by the Smiley button.
 */
@Composable
fun YeetalkReactionPickerGrid(
    emojis: List<Pair<String, String>>,
    isDark: Boolean,
    onEmojiSelect: (url: String, unicode: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val reactionLabels = remember {
        listOf("Adore", "Cool", "Fire", "Party", "Love", "Haha", "Spark", "Pop", "Star", "Ghost")
    }
    val sheetBg = if (isDark) Color(0xFF141822).copy(alpha = 0.96f) else Color.White.copy(alpha = 0.96f)
    val sheetBorder = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE2E8F0)
    val textColor = if (isDark) Color.White else Color(0xFF0F172A)
    val subColor = if (isDark) Color.White.copy(alpha = 0.65f) else Color(0xFF64748B)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(sheetBg)
            .border(1.dp, sheetBorder, RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("yeetalk_reaction_grid")
    ) {
        Text(
            text = stringResource(R.string.room_reactions_title),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            emojis.chunked(5).forEachIndexed { rowIdx, rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowItems.forEachIndexed { colIdx, (url, unicode) ->
                        val label = reactionLabels.getOrElse(rowIdx * 5 + colIdx) { "React" }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onEmojiSelect(url, unicode) }
                                .padding(vertical = 6.dp)
                        ) {
                            AsyncImage(
                                model = url,
                                contentDescription = label,
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = label,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = subColor,
                                maxLines = 1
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
        currentTheme.isNeonLuxe && currentTheme.isDark -> Color(0xFF0B1020).copy(alpha = 0.62f)
        currentTheme.isNeonLuxe -> currentTheme.cardBgColor
        currentTheme.isDark -> Color(0xFF0A101E).copy(alpha = 0.48f)
        else -> Color.White.copy(alpha = 0.90f)
    }
    val pillBorder = when {
        isImeVisible -> currentTheme.accentColor.copy(alpha = 0.78f)
        currentTheme.isNeonLuxe -> currentTheme.cardBorderColor
        currentTheme.isDark -> Color.White.copy(alpha = 0.16f)
        else -> Color.White.copy(alpha = 0.98f)
    }
    val iconTint = when {
        currentTheme.isNeonLuxe -> currentTheme.primaryTextColor.copy(alpha = 0.94f)
        currentTheme.isDark -> Color.White.copy(alpha = 0.94f)
        else -> Color(0xFF1E293B)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("room_bottom_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Inline "Say something..." / "Talking..." input capsule
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(pillBg)
                .border(0.9.dp, pillBorder, RoundedCornerShape(22.dp))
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

            YeetalkBottomCircleButton(
                bgColor = pillBg,
                borderColor = pillBorder,
                onClick = onReactionsClick,
                testTagName = "room_react_button"
            ) {
                CustomReactionSmileIcon(tint = iconTint, modifier = Modifier.size(17.dp))
            }

            YeetalkBottomCircleButton(
                bgColor = pillBg,
                borderColor = pillBorder,
                onClick = onMoreClick,
                testTagName = "room_more_button"
            ) {
                YeetalkHamburgerLinesIcon(tint = iconTint, modifier = Modifier.size(16.dp))
            }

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
            .size(48.dp)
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
                .border(0.9.dp, borderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

private data class MoreActionItem(
    val label: String,
    val badgeText: String? = null,
    val isDestructive: Boolean = false,
    val testTagName: String,
    val icon: @Composable () -> Unit,
    val onClick: () -> Unit
)

/**
 * YeeTalk-grouped "More" sheet:
 * - Room game (Party Games + Floating Bubble)
 * - Room Tools (Screen Share + Messages + People + Decoration / Theme selector)
 * - Room setup (Invite, Edit Room, Report, Leave/End)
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
    onDismiss: () -> Unit,
    hubBoardGamesAvailable: Boolean = false,
    onStartBoardGameQuick: (gameId: String, maxPlayers: Int) -> Unit = { _, _ -> }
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

    val gameActions = buildList {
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
        if (hubBoardGamesAvailable) {
            com.example.games.RoomGameRegistry.boardGameOptions.forEach { opt ->
                val shortLabel = when (opt.hubId) {
                    "snakes" -> "Snakes"
                    "xo" -> "XO"
                    else -> opt.title.substringBefore(" ")
                }
                add(
                    MoreActionItem(
                        label = shortLabel,
                        badgeText = "${opt.defaultMax}P",
                        testTagName = "more_action_board_${opt.hubId}",
                        icon = {
                            com.example.ui.screens.games.GameMiniArtworkBadge(
                                gameId = opt.hubId,
                                accent = com.example.ui.screens.games.gameAccentColor(opt.hubId),
                                cornerRadius = 14.dp,
                                iconSize = 24.dp,
                                modifier = Modifier.size(48.dp)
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

    val toolActions = buildList {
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
    }

    val setupActions = buildList {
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
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Section 1: Room game
        if (gameActions.isNotEmpty()) {
            YeetalkMoreSectionGrid(
                title = stringResource(R.string.room_more_game_section),
                items = gameActions,
                isDarkMode = isDarkMode,
                textColor = textColor,
                mutedColor = mutedColor,
                tileBg = tileBg
            )
        }

        // Section 2: Room Tools + Decoration Theme Strip
        YeetalkMoreSectionGrid(
            title = stringResource(R.string.room_more_tools_section),
            items = toolActions,
            isDarkMode = isDarkMode,
            textColor = textColor,
            mutedColor = mutedColor,
            tileBg = tileBg
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.room_theme_section),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = textColor
            )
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
                                .size(54.dp)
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
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFBBEF1F))
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(6.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(theme.secondaryGlowColor)
                                )
                            }
                            if (theme.isDark) {
                                SoftMoonIcon(
                                    size = 18.dp,
                                    color = if (theme.isNeonLuxe) Color(0xFFEFF8FF) else Color(0xFFFBBF24)
                                )
                            } else {
                                SoftSunIcon(
                                    size = 18.dp,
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

        HorizontalDivider(color = if (isDarkMode) Color.White.copy(alpha = 0.08f) else Color(0xFFE2E8F0))

        // Section 3: Room setup
        YeetalkMoreSectionGrid(
            title = stringResource(R.string.room_more_setup_section),
            items = setupActions,
            isDarkMode = isDarkMode,
            textColor = textColor,
            mutedColor = mutedColor,
            tileBg = tileBg
        )
    }
}

@Composable
private fun YeetalkMoreSectionGrid(
    title: String,
    items: List<MoreActionItem>,
    isDarkMode: Boolean,
    textColor: Color,
    mutedColor: Color,
    tileBg: Color
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
        items.chunked(4).forEach { rowItems ->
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
                            fontSize = 11.sp,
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

@Composable
private fun YeetalkMicPlusVectorIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.24f, h * 0.12f),
            size = Size(w * 0.28f, h * 0.44f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
            style = stroke
        )
        val arcPath = Path().apply {
            moveTo(w * 0.16f, h * 0.44f)
            cubicTo(w * 0.16f, h * 0.72f, w * 0.60f, h * 0.72f, w * 0.60f, h * 0.44f)
        }
        drawPath(path = arcPath, color = tint, style = stroke)
        drawLine(tint, Offset(w * 0.38f, h * 0.66f), Offset(w * 0.38f, h * 0.86f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.24f, h * 0.86f), Offset(w * 0.52f, h * 0.86f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.64f, h * 0.28f), Offset(w * 0.90f, h * 0.28f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.77f, h * 0.15f), Offset(w * 0.77f, h * 0.41f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
    }
}

@Composable
private fun YeetalkHomeRoofIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.14f)
            lineTo(w * 0.88f, h * 0.48f)
            lineTo(w * 0.76f, h * 0.48f)
            lineTo(w * 0.76f, h * 0.84f)
            lineTo(w * 0.24f, h * 0.84f)
            lineTo(w * 0.24f, h * 0.48f)
            lineTo(w * 0.12f, h * 0.48f)
            close()
        }
        drawPath(path = path, color = tint)
    }
}

@Composable
private fun YeetalkRefreshArrowIcon(
    tint: Color,
    rotationDeg: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        rotate(degrees = rotationDeg, pivot = center) {
            val stroke = Stroke(width = size.width * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawArc(
                color = tint,
                startAngle = 35f,
                sweepAngle = 285f,
                useCenter = false,
                topLeft = Offset(size.width * 0.15f, size.height * 0.15f),
                size = Size(size.width * 0.70f, size.height * 0.70f),
                style = stroke
            )
            val arrowTip = Path().apply {
                moveTo(size.width * 0.72f, size.height * 0.14f)
                lineTo(size.width * 0.88f, size.height * 0.30f)
                lineTo(size.width * 0.66f, size.height * 0.34f)
                close()
            }
            drawPath(path = arrowTip, color = tint)
        }
    }
}
