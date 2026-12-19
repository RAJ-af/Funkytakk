package com.example.ui.screens.voiceroom

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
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
import com.example.ui.screens.CustomReactionSmileIcon
import com.example.ui.screens.CustomRaisedHandIcon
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
 * Modern Frosted YeeTalk Room Top Header:
 * - Left glass capsule: Back + Room Title & subtle ID chip + Room Tools icon
 * - Right status pills: Breathing live flame heat pill + People drawer pill (with host pending badge)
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
    modifier: Modifier = Modifier,
    heatCount: Int = 0,
    onHotRankingClick: () -> Unit = onToolsClick
) {
    val pillBg = when {
        currentTheme.isNeonLuxe && currentTheme.isDark -> Color(0xBD090E18)
        currentTheme.isNeonLuxe -> currentTheme.cardBgColor
        currentTheme.isDark -> Color(0x73060B18)
        else -> Color.White.copy(alpha = 0.88f)
    }
    val pillBorder = when {
        currentTheme.isNeonLuxe -> currentTheme.cardBorderColor
        currentTheme.isDark -> Color.White.copy(alpha = 0.10f)
        else -> Color(0xFFE2E8F0)
    }
    val textColor = if (currentTheme.isDark) Color.White else currentTheme.primaryTextColor
    val subTextColor = if (currentTheme.isDark) Color.White.copy(alpha = 0.68f) else currentTheme.secondaryTextColor

    val liveTransition = rememberInfiniteTransition(label = "roomLiveDot")
    val liveDotAlpha by liveTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "liveDotAlpha"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left frosted capsule matching Yeetalk: < | Title + ID:code | Briefcase
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = pillBg,
            border = BorderStroke(0.75.dp, pillBorder),
            shadowElevation = if (currentTheme.isDark) 0.dp else 3.dp,
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(end = 8.dp)
                .heightIn(min = 48.dp)
        ) {
            Row(
                modifier = Modifier.padding(start = 6.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable { onBackClick() }
                        .testTag("room_header_back_button"),
                    contentAlignment = Alignment.Center
                ) {
                    SoftBackIcon(size = 15.dp, color = textColor)
                }

                Spacer(modifier = Modifier.width(4.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .widthIn(min = 56.dp, max = 160.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onTitleClick() }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = roomTitle,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 16.sp
                    )
                    Text(
                        text = "ID:$displayShortCode",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = subTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        letterSpacing = 0.2.sp
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { onToolsClick() }
                        .testTag("room_header_tools_button"),
                    contentAlignment = Alignment.Center
                ) {
                    CustomBriefcaseOutlineIcon(
                        tint = textColor.copy(alpha = 0.92f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Right cluster: Hot ranking flame pill + People drawer pill
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = onHotRankingClick,
                shape = RoundedCornerShape(22.dp),
                color = pillBg,
                border = BorderStroke(0.75.dp, pillBorder),
                shadowElevation = if (currentTheme.isDark) 0.dp else 2.dp,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("room_header_hot_ranking_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (heatCount > 0) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .alpha(liveDotAlpha)
                                .clip(CircleShape)
                                .background(Color(0xFF22C55E))
                        )
                    }
                    YeetalkMiniFlameIcon(
                        useNeonLuxe = currentTheme.isNeonLuxe,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (heatCount > 0) "$heatCount" else "-",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                        maxLines = 1
                    )
                }
            }

            Surface(
                onClick = onPeopleCountClick,
                shape = RoundedCornerShape(22.dp),
                color = pillBg,
                border = BorderStroke(
                    width = 0.75.dp,
                    color = if (isCurrentUserHost && pendingRequestsCount > 0) {
                        ChillGoldIcon.copy(alpha = 0.72f)
                    } else {
                        pillBorder
                    }
                ),
                shadowElevation = if (currentTheme.isDark) 0.dp else 2.dp,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("room_header_people_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    SoftGroupIcon(
                        size = 15.dp,
                        color = textColor.copy(alpha = 0.94f)
                    )
                    Text(
                        text = "$realPeopleCount",
                        fontSize = 13.sp,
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
}

/**
 * Compact middle Listeners strip (preserved for callers).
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
        currentTheme.isDark -> Color(0xAD090E18)
        else -> Color.White.copy(alpha = 0.84f)
    }
    val pillBorder = when {
        currentTheme.isNeonLuxe -> currentTheme.cardBorderColor
        currentTheme.isDark -> Color.White.copy(alpha = 0.12f)
        else -> Color(0xFFE2E8F0)
    }
    val iconColor = currentTheme.primaryTextColor

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .heightIn(min = 44.dp)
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
 * Modern Right Slide-Over Participants Drawer:
 * Rounded left edge, clean Group Chat launch card, Talkers & Audience count chips,
 * clean language pills (no underlines), and host Mic+ / Kick controls.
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
    modifier: Modifier = Modifier,
    attachedGroup: VoiceRoomAttachedGroup? = null,
    currentUserId: String = "",
    isGroupJoining: Boolean = false,
    isUserAlreadyInAttachedGroup: Boolean = false,
    attachedGroupJoinStatus: String? = null,
    onJoinAttachedGroupClick: () -> Unit = {},
    onOpenAttachedGroupClick: () -> Unit = {},
    onRemoveAttachedGroupClick: () -> Unit = {}
) {
    BackHandler(enabled = visible) {
        onDismiss()
    }

    val drawerDark = currentTheme.isDark || currentTheme.isNeonLuxe
    val drawerBg = when {
        currentTheme.isNeonLuxe && currentTheme.isDark -> Color(0xFF0A0D16)
        currentTheme.isDark -> Color(0xFF0B1324)
        else -> Color(0xFFF8FAFC)
    }
    val cardBg = if (drawerDark) Color.White.copy(alpha = 0.06f) else Color.White
    val cardBorder = if (drawerDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE2E8F0)
    val textPrimary = if (drawerDark) Color.White else Color(0xFF0F172A)
    val textMuted = if (drawerDark) Color.White.copy(alpha = 0.60f) else Color(0xFF64748B)
    val accentTeal = if (currentTheme.isNeonLuxe) currentTheme.accentColor else Color(0xFF38BDF8)
    val rowButtonBg = if (drawerDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE2E8F0)

    val refreshRotation by animateFloatAsState(
        targetValue = if (isRefreshing) 360f else 0f,
        animationSpec = tween(durationMillis = 500, easing = LinearEasing),
        label = "drawerRefreshSpin"
    )

    val drawerShape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.50f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
                    .testTag("room_people_drawer_scrim")
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(250)),
            exit = slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(210)),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.78f)
                    .widthIn(min = 276.dp, max = 340.dp)
                    .clip(drawerShape)
                    .background(drawerBg)
                    .border(width = 0.9.dp, color = cardBorder, shape = drawerShape)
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.room_drawer_group_chat),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = textMuted,
                        letterSpacing = 0.5.sp
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(cardBg)
                            .border(0.7.dp, cardBorder, CircleShape)
                            .clickable { onDismiss() },
                        contentAlignment = Alignment.Center
                    ) {
                        SoftCloseIcon(size = 13.dp, color = textMuted)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (attachedGroup == null) {
                    Surface(
                        onClick = {
                            onDismiss()
                            onAddGroupChatClick()
                        },
                        shape = RoundedCornerShape(18.dp),
                        color = accentTeal.copy(alpha = if (drawerDark) 0.13f else 0.10f),
                        border = BorderStroke(0.9.dp, accentTeal.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("drawer_add_group_chat_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(accentTeal.copy(alpha = 0.18f))
                                    .border(1.1.dp, accentTeal.copy(alpha = 0.78f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(16.dp)) {
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val arm = size.minDimension * 0.36f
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

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.room_drawer_add_group_chat),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textPrimary
                                )
                                Text(
                                    text = "Hold a group (1+ member) to join directly",
                                    fontSize = 11.sp,
                                    color = textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                } else {
                    val canManageHold = isCurrentUserHost ||
                        (currentUserId.isNotBlank() && attachedGroup.holderUserId.equals(currentUserId, ignoreCase = true))
                    val permColor = if (!attachedGroup.approveNewMembers) Color(0xFF10B981) else Color(0xFFF59E0B)
                    val isAlreadyMember = isUserAlreadyInAttachedGroup || attachedGroupJoinStatus == "joined"
                    val isRequested = !isAlreadyMember && attachedGroupJoinStatus == "requested"

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = accentTeal.copy(alpha = if (drawerDark) 0.11f else 0.08f),
                        border = BorderStroke(0.95.dp, accentTeal.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("drawer_held_group_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(accentTeal.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (attachedGroup.avatarUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = attachedGroup.avatarUrl,
                                            contentDescription = attachedGroup.groupName,
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = attachedGroup.groupName.take(1).uppercase(),
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = accentTeal
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = attachedGroup.groupName,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.room_group_held_by_format,
                                            attachedGroup.holderName.ifBlank { "Member" }
                                        ) + " · " + stringResource(
                                            R.string.room_group_members_format,
                                            attachedGroup.memberCount.coerceAtLeast(1)
                                        ),
                                        fontSize = 10.5.sp,
                                        color = textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = permColor.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (!attachedGroup.approveNewMembers) R.string.room_group_direct_join_badge
                                            else R.string.room_group_approval_badge
                                        ),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = permColor,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }

                                Surface(
                                    onClick = {
                                        when {
                                            isGroupJoining -> {}
                                            isAlreadyMember -> {
                                                onDismiss()
                                                onOpenAttachedGroupClick()
                                            }
                                            isRequested -> {}
                                            else -> onJoinAttachedGroupClick()
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = when {
                                        isAlreadyMember -> Color(0xFF10B981)
                                        isRequested -> Color(0xFFF59E0B).copy(alpha = 0.22f)
                                        else -> accentTeal
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .testTag("drawer_held_group_action_button")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                isGroupJoining -> "Joining…"
                                                isAlreadyMember -> stringResource(R.string.room_group_open_chat)
                                                isRequested -> stringResource(R.string.room_group_requested)
                                                attachedGroup.approveNewMembers -> stringResource(R.string.room_group_request_join)
                                                else -> stringResource(R.string.room_group_join_now)
                                            },
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = when {
                                                isRequested -> Color(0xFFFBBF24)
                                                else -> Color(0xFF090D16)
                                            }
                                        )
                                    }
                                }
                            }

                            if (canManageHold) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.room_group_change),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accentTeal,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                onDismiss()
                                                onAddGroupChatClick()
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.room_group_remove),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFF87171),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onRemoveAttachedGroupClick() }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "header_talkers") {
                        Text(
                            text = stringResource(R.string.room_drawer_talkers_format, talkers.size),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = textMuted,
                            letterSpacing = 0.3.sp
                        )
                    }

                    items(
                        items = talkers,
                        key = { "talker_${it.userId.ifBlank { it.name }}" }
                    ) { talker ->
                        YeetalkDrawerPersonRow(
                            person = talker,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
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

                    if (isCurrentUserHost && pendingRequests.isNotEmpty()) {
                        item(key = "header_pending_requests") {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Mic Requests (${pendingRequests.size})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = ChillGoldIcon
                            )
                        }
                        items(
                            items = pendingRequests,
                            key = { "req_${it.id}" }
                        ) { req ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = ChillGoldIcon.copy(alpha = if (drawerDark) 0.12f else 0.14f),
                                border = BorderStroke(0.8.dp, ChillGoldIcon.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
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
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(rowButtonBg)
                                            .clickable { onRespondToSpeakerRequest(req.id, false) }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text("No", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = textMuted)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(ChillGoldIcon)
                                            .clickable { onRespondToSpeakerRequest(req.id, true) }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text("Allow", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF1E1B18))
                                    }
                                }
                            }
                        }
                    }

                    item(key = "header_audience") {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.room_drawer_audience_format, audience.size),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = textMuted,
                                letterSpacing = 0.3.sp
                            )
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(cardBg)
                                    .border(0.7.dp, cardBorder, CircleShape)
                                    .clickable { onRefreshAudience() }
                                    .testTag("drawer_refresh_audience_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                YeetalkRefreshArrowIcon(
                                    tint = textPrimary.copy(alpha = 0.85f),
                                    rotationDeg = refreshRotation,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    if (audience.isEmpty()) {
                        item(key = "empty_audience") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cardBg,
                                border = BorderStroke(0.7.dp, cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "No listeners yet",
                                    fontSize = 12.5.sp,
                                    color = textMuted.copy(alpha = 0.80f),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                                )
                            }
                        }
                    } else {
                        items(
                            items = audience,
                            key = { "aud_${it.userId.ifBlank { it.name }}" }
                        ) { listener ->
                            YeetalkDrawerPersonRow(
                                person = listener,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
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
    cardBg: Color,
    cardBorder: Color,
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
    Surface(
        onClick = onRowClick,
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(0.7.dp, cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PresenceAvatar(
                avatarUrl = person.avatarUrl,
                size = 40.dp,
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
                    Text(
                        text = person.name,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    com.example.ui.components.RoyalLevelBadge(
                        level = person.level,
                        badgeWidth = 42.dp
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
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                }

                val nativeCodes = person.nativeLanguages.map(::toYeetalkLangCode).filter { it.isNotBlank() }.distinct().take(2)
                val learningCodes = person.learningLanguages.map(::toYeetalkLangCode).filter { it.isNotBlank() }.distinct().take(3)
                val leftCode = nativeCodes.joinToString(" ").ifBlank { "EN" }
                val rightCode = learningCodes.joinToString(" ").ifBlank { "HI" }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (drawerDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF1F5F9))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = leftCode,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = textMuted,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "⇄",
                        fontSize = 10.sp,
                        color = textMuted
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (drawerDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF1F5F9))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = rightCode,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (showAudienceHostControls) {
                Spacer(modifier = Modifier.width(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEF4444).copy(alpha = if (drawerDark) 0.16f else 0.12f))
                            .clickable { onKickUserClick() }
                            .testTag("drawer_kick_user_${person.userId}"),
                        contentAlignment = Alignment.Center
                    ) {
                        SoftCloseIcon(
                            size = 12.dp,
                            color = Color(0xFFEF4444)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Modern Frosted 5-column Reaction Picker Grid.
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
    val sheetBg = if (isDark) Color(0xEC0D121E) else Color.White.copy(alpha = 0.96f)
    val sheetBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE2E8F0)
    val tileBg = if (isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF8FAFC)
    val textColor = if (isDark) Color.White else Color(0xFF0F172A)
    val subColor = if (isDark) Color.White.copy(alpha = 0.65f) else Color(0xFF64748B)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = sheetBg,
        border = BorderStroke(0.9.dp, sheetBorder),
        shadowElevation = if (isDark) 0.dp else 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("yeetalk_reaction_grid")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
            Text(
                text = stringResource(R.string.room_reactions_title),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = textColor
            )
            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                emojis.chunked(5).forEachIndexed { rowIdx, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEachIndexed { colIdx, (url, unicode) ->
                            val label = reactionLabels.getOrElse(rowIdx * 5 + colIdx) { "React" }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(tileBg)
                                    .clickable { onEmojiSelect(url, unicode) }
                                    .padding(vertical = 8.dp)
                            ) {
                                AsyncImage(
                                    model = url,
                                    contentDescription = label,
                                    modifier = Modifier.size(32.dp)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = label,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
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
}

/**
 * Modern Minimalist Bottom Control Dock:
 * Frosted input capsule ("Say something...") + refined tactile circular controls
 * (Mic/Apply, DM, React, More, Gift) with 48dp hit targets.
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
    modifier: Modifier = Modifier,
    hasMinimizedGame: Boolean = false,
    onRestoreGameClick: () -> Unit = {},
    visualTransformation: VisualTransformation = VisualTransformation.None,
    chatFieldValue: TextFieldValue? = null,
    onChatFieldValueChange: ((TextFieldValue) -> Unit)? = null
) {
    val pillBg = when {
        currentTheme.isNeonLuxe && currentTheme.isDark -> Color(0xC2090E18)
        currentTheme.isNeonLuxe -> currentTheme.cardBgColor
        currentTheme.isDark -> Color(0x73060B18)
        else -> Color.White.copy(alpha = 0.92f)
    }
    val pillBorder = when {
        isImeVisible -> currentTheme.accentColor.copy(alpha = 0.85f)
        currentTheme.isNeonLuxe -> currentTheme.cardBorderColor
        currentTheme.isDark -> Color.White.copy(alpha = 0.12f)
        else -> Color(0xFFE2E8F0)
    }
    val iconTint = when {
        currentTheme.isNeonLuxe -> currentTheme.primaryTextColor.copy(alpha = 0.94f)
        currentTheme.isDark -> Color.White.copy(alpha = 0.94f)
        else -> Color(0xFF1E293B)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("room_bottom_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // Frosted composer capsule
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = pillBg,
            border = BorderStroke(0.9.dp, pillBorder),
            shadowElevation = if (currentTheme.isDark) 0.dp else 2.dp,
            modifier = Modifier
                .weight(1f)
                .padding(end = 2.dp)
                .heightIn(min = 44.dp)
                .clickable(enabled = !isChatBlocked) {
                    try {
                        focusRequester.requestFocus()
                    } catch (_: Exception) {}
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val effectiveText = chatFieldValue?.text ?: chatInputValue
                if (chatFieldValue != null && onChatFieldValueChange != null) {
                    BasicTextField(
                        value = chatFieldValue,
                        onValueChange = onChatFieldValueChange,
                        enabled = !isChatBlocked,
                        visualTransformation = visualTransformation,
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
                            onSend = { onSendMessage(chatFieldValue.text) }
                        ),
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (chatFieldValue.text.isEmpty()) {
                                    Text(
                                        text = chatPlaceholder,
                                        color = currentTheme.secondaryTextColor.copy(alpha = 0.88f),
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                } else {
                    BasicTextField(
                        value = chatInputValue,
                        onValueChange = onChatInputChange,
                        enabled = !isChatBlocked,
                        visualTransformation = visualTransformation,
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
                                        color = currentTheme.secondaryTextColor.copy(alpha = 0.88f),
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }

                if (isImeVisible || effectiveText.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable { onToggleEmojiPicker() },
                        contentAlignment = Alignment.Center
                    ) {
                        CustomMoodSmileOutline(
                            tint = if (showEmojiPicker) currentTheme.accentColor else currentTheme.secondaryTextColor,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    if (effectiveText.isNotBlank()) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    if (currentTheme.isNeonLuxe) {
                                        Brush.linearGradient(listOf(Color(0xFFBBEF1F), Color(0xFFD6F95D)))
                                    } else {
                                        Brush.linearGradient(listOf(currentTheme.accentColor, ChillPurpleAccent))
                                    }
                                )
                                .clickable { onSendMessage(effectiveText) }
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
        }

        if (!isImeVisible) {
            if (isListener) {
                val applyBg = if (isSpeakerRequestPending) {
                    Color(0xFFF59E0B).copy(alpha = 0.24f)
                } else {
                    currentTheme.accentColor.copy(alpha = if (currentTheme.isDark) 0.20f else 0.14f)
                }
                val applyBorder = if (isSpeakerRequestPending) {
                    Color(0xFFFBBF24).copy(alpha = 0.68f)
                } else {
                    currentTheme.accentColor.copy(alpha = 0.52f)
                }
                val applyTint = if (isSpeakerRequestPending) {
                    Color(0xFFFBBF24)
                } else if (currentTheme.isDark) {
                    Color(0xFF7DD3FC)
                } else {
                    currentTheme.accentColor
                }
                YeetalkBottomCircleButton(
                    bgColor = applyBg,
                    borderColor = applyBorder,
                    enabled = !isSpeakerRequestSubmitting,
                    onClick = onMicOrApplyClick,
                    testTagName = "room_mic_toggle_button"
                ) {
                    if (isSpeakerRequestPending) {
                        CustomPendingHourglassIcon(tint = applyTint, modifier = Modifier.size(17.dp))
                    } else {
                        CustomRaisedHandIcon(tint = applyTint, modifier = Modifier.size(17.dp))
                    }
                }
            } else {
                val micBg = if (isMicOn) {
                    Color(0xFF10B981).copy(alpha = if (currentTheme.isDark) 0.28f else 0.18f)
                } else {
                    pillBg
                }
                val micBorder = if (isMicOn) {
                    Color(0xFF34D399).copy(alpha = 0.78f)
                } else {
                    Color(0xFFF87171).copy(alpha = 0.48f)
                }
                val micTint = if (isMicOn) Color(0xFF34D399) else Color(0xFFF87171)
                YeetalkBottomCircleButton(
                    bgColor = micBg,
                    borderColor = micBorder,
                    enabled = true,
                    onClick = onMicOrApplyClick,
                    testTagName = "room_mic_toggle_button"
                ) {
                    CustomMicIcon(tint = micTint, isMuted = !isMicOn, modifier = Modifier.size(17.dp))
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
                            .offset(x = (-4).dp, y = 5.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (currentTheme.isNeonLuxe) currentTheme.secondaryGlowColor else Color(0xFFEF4444))
                            .border(1.2.dp, Color.White, CircleShape)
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

            if (hasMinimizedGame) {
                YeetalkBottomCircleButton(
                    bgColor = pillBg,
                    borderColor = Color(0xFF38BDF8).copy(alpha = 0.55f),
                    onClick = onRestoreGameClick,
                    testTagName = "room_restore_game_button"
                ) {
                    YeetalkReturnStageGlyph(
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            // Clean 3D vibrant red-gold gift box (exact Yeetalk bottom-right dock)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onGiftClick() }
                    .testTag("room_gift_button"),
                contentAlignment = Alignment.Center
            ) {
                Yeetalk3DGiftIcon(
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    }
}

@Composable
fun Yeetalk3DGiftIcon(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // Box body (crimson-red 3D box)
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color(0xFFFB3D64), Color(0xFFCC173D))),
            topLeft = Offset(w * 0.14f, h * 0.42f),
            size = Size(w * 0.72f, h * 0.48f),
            cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
        )
        // Lid
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color(0xFFFF6B8A), Color(0xFFE11D48))),
            topLeft = Offset(w * 0.08f, h * 0.28f),
            size = Size(w * 0.84f, h * 0.18f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
        )
        // Golden vertical ribbon
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color(0xFFFEF08A), Color(0xFFF59E0B))),
            topLeft = Offset(w * 0.42f, h * 0.28f),
            size = Size(w * 0.16f, h * 0.62f),
            cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
        )
        // Bow loops left & right
        val leftBow = Path().apply {
            moveTo(w * 0.48f, h * 0.28f)
            cubicTo(w * 0.26f, h * 0.06f, w * 0.18f, h * 0.24f, w * 0.44f, h * 0.30f)
            close()
        }
        val rightBow = Path().apply {
            moveTo(w * 0.52f, h * 0.28f)
            cubicTo(w * 0.74f, h * 0.06f, w * 0.82f, h * 0.24f, w * 0.56f, h * 0.30f)
            close()
        }
        drawPath(leftBow, color = Color(0xFFFDE047))
        drawPath(rightBow, color = Color(0xFFFACC15))
        drawCircle(
            color = Color(0xFFFEF9C3),
            radius = w * 0.075f,
            center = Offset(w * 0.50f, h * 0.27f)
        )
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
            .size(46.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled) { onClick() }
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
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
    val isArtworkTile: Boolean = false,
    val testTagName: String,
    val icon: @Composable () -> Unit,
    val onClick: () -> Unit
)

/**
 * Clean, structured Modern Room More Sheet:
 * Uniform 52dp rounded-square tiles, consistent badge treatment, sleek atmosphere swatches,
 * and clear section separation.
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
    onStartBoardGameQuick: (gameId: String, maxPlayers: Int) -> Unit = { _, _ -> },
    isCurrentUserListener: Boolean = false,
    isSpeakerRequestPending: Boolean = false,
    onRequestMicClick: () -> Unit = {}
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
        isDarkMode -> Color.White.copy(alpha = 0.66f)
        else -> Color(0xFF64748B)
    }
    val tileBg = when {
        isNeonLuxeSheet -> activeTheme!!.cardBgColor
        isDarkMode -> Color.White.copy(alpha = 0.08f)
        else -> Color(0xFFF1F5F9)
    }
    val tileBorder = if (isDarkMode) Color.White.copy(alpha = 0.10f) else Color(0xFFE2E8F0)
    val highlightAccent = activeTheme?.accentColor ?: Color(0xFFFBBF24)

    val gameActions = buildList {
        if (isCurrentUserHost && roomGamesEnabled) {
            add(
                MoreActionItem(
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
                        isArtworkTile = true,
                        testTagName = "more_action_board_${opt.hubId}",
                        icon = {
                            com.example.ui.screens.games.GameMiniArtworkBadge(
                                gameId = opt.hubId,
                                accent = com.example.ui.screens.games.gameAccentColor(opt.hubId),
                                cornerRadius = 15.dp,
                                iconSize = 24.dp,
                                modifier = Modifier.size(50.dp)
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
        if (isCurrentUserListener && !isCurrentUserHost) {
            add(
                MoreActionItem(
                    label = if (isSpeakerRequestPending) "Requested" else "Request Mic",
                    testTagName = "more_action_request_mic",
                    icon = {
                        if (isSpeakerRequestPending) {
                            CustomPendingHourglassIcon(tint = Color(0xFFFBBF24), modifier = Modifier.size(20.dp))
                        } else {
                            CustomRaisedHandIcon(tint = Color(0xFF38BDF8), modifier = Modifier.size(20.dp))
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
                icon = { Soft3DFloatingBubble(modifier = Modifier.size(24.dp)) },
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
                icon = { Soft3DReportShield(modifier = Modifier.size(22.dp)) },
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
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (gameActions.isNotEmpty()) {
            YeetalkMoreSectionGrid(
                title = stringResource(R.string.room_more_game_section),
                items = gameActions,
                isDarkMode = isDarkMode,
                textColor = textColor,
                mutedColor = mutedColor,
                tileBg = tileBg,
                tileBorder = tileBorder
            )
        }

        YeetalkMoreSectionGrid(
            title = stringResource(R.string.room_more_tools_section),
            items = toolActions,
            isDarkMode = isDarkMode,
            textColor = textColor,
            mutedColor = mutedColor,
            tileBg = tileBg,
            tileBorder = tileBorder
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.room_theme_section),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                letterSpacing = 0.2.sp
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                roomThemes.forEachIndexed { i, theme ->
                    val isSel = i == currentThemeIndex
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onThemeSelect(i) }
                            .padding(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Brush.verticalGradient(listOf(theme.startColor, theme.endColor)))
                                .border(
                                    width = if (isSel) 2.2.dp else 1.dp,
                                    color = if (isSel) theme.accentColor else tileBorder,
                                    shape = RoundedCornerShape(16.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (theme.isNeonLuxe) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFBBEF1F))
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(6.dp)
                                        .size(7.dp)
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
                        val displayLabel = when {
                            theme.isStarryNight -> "Starry"
                            theme.isNeonLuxe -> if (theme.isDark) "Neon Luxe" else "Neon Mist"
                            else -> theme.name.replace(Regex("^[^\\p{L}\\p{N}]+\\s*"), "").split(" ").firstOrNull().orEmpty()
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

        HorizontalDivider(color = tileBorder)

        YeetalkMoreSectionGrid(
            title = stringResource(R.string.room_more_setup_section),
            items = setupActions,
            isDarkMode = isDarkMode,
            textColor = textColor,
            mutedColor = mutedColor,
            tileBg = tileBg,
            tileBorder = tileBorder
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
    tileBg: Color,
    tileBorder: Color
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            letterSpacing = 0.2.sp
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
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { item.onClick() }
                            .padding(vertical = 4.dp)
                            .testTag(item.testTagName)
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            if (item.isArtworkTile) {
                                Box(
                                    modifier = Modifier.size(50.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    item.icon()
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (item.isDestructive) Color(0xFFEF4444).copy(alpha = if (isDarkMode) 0.16f else 0.10f)
                                            else tileBg
                                        )
                                        .border(
                                            width = 0.75.dp,
                                            color = if (item.isDestructive) Color(0xFFEF4444).copy(alpha = 0.30f) else tileBorder,
                                            shape = RoundedCornerShape(16.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    item.icon()
                                }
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
