package com.example.ui.screens.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.NotificationsManager
import com.example.ui.components.FunkyHeartIcon
import com.example.ui.components.FunkyHomeIcon
import com.example.ui.components.FunkyLockIcon
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.LocalUiExperiments

@Composable
fun HomeHeader(
    hasActiveEvents: Boolean = false,
    isOnline: Boolean = true,
    onOpenEvents: () -> Unit,
    onOpenNotifications: () -> Unit = {},
    onOpenChests: () -> Unit = {},
    onCreateRoom: () -> Unit,
    onJoinWithCode: () -> Unit
) {
    val unreadNotifications by NotificationsManager.unreadCount.collectAsState()
    val chestsState by com.example.repository.AchievementsChestReferralRepository.chestsState.collectAsState()
    val funkyColors = LocalFunkyColors.current
    val uiExperiments = LocalUiExperiments.current
    val isModern = uiExperiments.useModernHome

    val pillBg = if (isModern) funkyColors.glassSurfaceColor() else funkyColors.surface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = if (isModern) 14.dp else 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(
                            style = SpanStyle(
                                color = funkyColors.ink,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = if (isModern) 26.sp else 28.sp,
                                letterSpacing = if (isModern) (-0.6).sp else 0.sp
                            )
                        ) {
                            append("Funky")
                        }
                        withStyle(
                            style = SpanStyle(
                                color = funkyColors.mango,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = if (isModern) 26.sp else 28.sp,
                                letterSpacing = if (isModern) (-0.6).sp else 0.sp
                            )
                        ) {
                            append("Talk")
                        }
                    }
                )
                if (isModern) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(funkyColors.accentBrush())
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = if (isModern) "Speak · Listen · Connect" else "Talk. Learn. Connect.",
                    fontSize = if (isModern) 12.sp else 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = funkyColors.mute
                )
                if (!isModern) {
                    FunkyHeartIcon(
                        color = funkyColors.mango,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val iconShape = if (isModern) RoundedCornerShape(16.dp) else CircleShape

            if (chestsState.unopenedCount > 0) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(iconShape)
                        .background(pillBg)
                        .border(1.dp, funkyColors.mango.copy(alpha = 0.55f), iconShape)
                        .clickable { onOpenChests() }
                        .semantics { contentDescription = "Mystery chests" }
                        .testTag("home_mystery_chest_button"),
                    contentAlignment = Alignment.Center
                ) {
                    com.example.ui.components.SoftGiftBoxIcon(
                        size = 20.dp,
                        color = funkyColors.mango
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = (-3).dp, y = 3.dp)
                            .clip(CircleShape)
                            .background(funkyColors.mango)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                            .heightIn(min = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (chestsState.unopenedCount > 99) "99+" else "${chestsState.unopenedCount}",
                            color = funkyColors.onMango,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }

            // Notification Bell
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(iconShape)
                    .background(pillBg)
                    .border(1.dp, funkyColors.line, iconShape)
                    .clickable { onOpenNotifications() }
                    .testTag("home_notification_bell_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Notifications,
                    contentDescription = "Notifications",
                    tint = if (unreadNotifications > 0) funkyColors.ink else funkyColors.mute,
                    modifier = Modifier.size(20.dp)
                )
                if (unreadNotifications > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = (-4).dp, y = 4.dp)
                            .clip(CircleShape)
                            .background(funkyColors.accentBrush())
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                            .heightIn(min = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (unreadNotifications > 99) "99+" else "$unreadNotifications",
                            color = funkyColors.onMango,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }

            // Events button
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(iconShape)
                    .background(pillBg)
                    .border(1.dp, funkyColors.line, iconShape)
                    .clickable { onOpenEvents() }
                    .testTag("home_events_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Event,
                    contentDescription = "Funky Events",
                    tint = funkyColors.mango,
                    modifier = Modifier.size(20.dp)
                )
                if (hasActiveEvents) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .align(Alignment.TopEnd)
                            .offset(x = (-9).dp, y = 9.dp)
                            .clip(CircleShape)
                            .background(funkyColors.mango)
                    )
                }
            }

            // Join with Code button
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(iconShape)
                    .background(if (isOnline) pillBg else funkyColors.soft)
                    .border(1.dp, funkyColors.line, iconShape)
                    .clickable(enabled = isOnline) { onJoinWithCode() }
                    .semantics { contentDescription = "Join room with code" }
                    .testTag("home_join_code_button"),
                contentAlignment = Alignment.Center
            ) {
                FunkyLockIcon(
                    color = if (isOnline) funkyColors.ink else funkyColors.mute,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Create Room gradient button
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(iconShape)
                    .then(
                        when {
                            !isOnline -> Modifier
                                .background(funkyColors.soft)
                                .border(1.dp, funkyColors.line, iconShape)
                            funkyColors.isMinimalGradient || isModern -> Modifier.background(funkyColors.accentBrush())
                            else -> Modifier.background(funkyColors.mango)
                        }
                    )
                    .clickable(enabled = isOnline) { onCreateRoom() }
                    .testTag("home_create_room_button"),
                contentAlignment = Alignment.Center
            ) {
                FunkyHomeIcon(
                    color = if (isOnline) funkyColors.onMango else funkyColors.mute,
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.0f
                )
            }
        }
    }
}
