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
import androidx.compose.material.icons.outlined.VpnKey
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
    val unreadStoryReactions by com.example.stories.StoriesNotesRepository.unreadReactionCount.collectAsState()
    val totalBellUnread = unreadNotifications + unreadStoryReactions
    val chestsState by com.example.repository.AchievementsChestReferralRepository.chestsState.collectAsState()
    val funkyColors = LocalFunkyColors.current
    val uiExperiments = LocalUiExperiments.current
    val isModern = uiExperiments.useModernHome
    val isOpenUiHome = uiExperiments.useRemixedHome

    if (isOpenUiHome) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            val isCompactWidth = maxWidth < 360.dp
            val iconVisualSize = if (isCompactWidth) 34.dp else 38.dp
            val iconShape = RoundedCornerShape(13.dp)
            val subtleBg = funkyColors.glassSurfaceColor(if (funkyColors.isDark) 0.78f else 0.92f)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(
                                    style = SpanStyle(
                                        color = funkyColors.ink,
                                        fontWeight = FontWeight.Black,
                                        fontSize = if (isCompactWidth) 20.sp else 22.sp,
                                        letterSpacing = (-0.6).sp
                                    )
                                ) { append("Funky") }
                                withStyle(
                                    style = SpanStyle(
                                        color = funkyColors.inkAccent,
                                        fontWeight = FontWeight.Black,
                                        fontSize = if (isCompactWidth) 20.sp else 22.sp,
                                        letterSpacing = (-0.6).sp
                                    )
                                ) { append("Talk") }
                            },
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(funkyColors.secondaryAccent)
                        )
                    }
                    if (!isCompactWidth) {
                        Text(
                            text = "Open UI · live voice lounges",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = funkyColors.mute,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }

                // Compact visual icons inside guaranteed 48dp touch targets (never clips on 360dp!)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    if (chestsState.unopenedCount > 0) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clickable { onOpenChests() }
                                .semantics { contentDescription = "Mystery chests" }
                                .testTag("home_mystery_chest_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(iconVisualSize)
                                    .clip(iconShape)
                                    .background(subtleBg)
                                    .border(0.8.dp, funkyColors.line, iconShape),
                                contentAlignment = Alignment.Center
                            ) {
                                com.example.ui.components.SoftGiftBoxIcon(
                                    size = 17.dp,
                                    color = funkyColors.inkAccent
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = (-3).dp, y = 4.dp)
                                    .clip(CircleShape)
                                    .background(funkyColors.secondaryAccent)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                    .heightIn(min = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (chestsState.unopenedCount > 99) "99+" else "${chestsState.unopenedCount}",
                                    color = androidx.compose.ui.graphics.Color.White,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable {
                                com.example.stories.StoriesNotesRepository.clearReactionBadge()
                                onOpenNotifications()
                            }
                            .testTag("home_notification_bell_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(iconVisualSize)
                                .clip(iconShape)
                                .background(subtleBg)
                                .border(0.8.dp, funkyColors.line, iconShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Notifications,
                                contentDescription = "Notifications",
                                tint = if (totalBellUnread > 0) funkyColors.ink else funkyColors.mute,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (totalBellUnread > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = (-4).dp, y = 5.dp)
                                    .clip(CircleShape)
                                    .background(funkyColors.secondaryAccent)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                    .heightIn(min = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (totalBellUnread > 99) "99+" else "$totalBellUnread",
                                    color = androidx.compose.ui.graphics.Color.White,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable { onOpenEvents() }
                            .testTag("home_events_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(iconVisualSize)
                                .clip(iconShape)
                                .background(subtleBg)
                                .border(0.8.dp, funkyColors.line, iconShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Event,
                                contentDescription = "Funky Events",
                                tint = funkyColors.ink,
                                modifier = Modifier.size(18.dp)
                            )
                            if (hasActiveEvents) {
                                Box(
                                    modifier = Modifier
                                        .size(6.5.dp)
                                        .align(Alignment.TopEnd)
                                        .offset(x = (-5).dp, y = 5.dp)
                                        .clip(CircleShape)
                                        .background(funkyColors.secondaryAccent)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable(enabled = isOnline) { onJoinWithCode() }
                            .semantics { contentDescription = "Join room with code" }
                            .testTag("home_join_code_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(iconVisualSize)
                                .clip(iconShape)
                                .background(if (isOnline) subtleBg else funkyColors.soft)
                                .border(0.8.dp, funkyColors.line, iconShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VpnKey,
                                contentDescription = null,
                                tint = if (isOnline) funkyColors.ink else funkyColors.mute,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable(enabled = isOnline) { onCreateRoom() }
                            .semantics { contentDescription = "Create live room" }
                            .testTag("home_create_room_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(iconVisualSize)
                                .clip(iconShape)
                                .then(
                                    if (isOnline) Modifier.background(funkyColors.accentBrush())
                                    else Modifier.background(funkyColors.soft).border(0.8.dp, funkyColors.line, iconShape)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            FunkyHomeIcon(
                                color = if (isOnline) funkyColors.onMango else funkyColors.mute,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.0f
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val pillBg = if (isModern) funkyColors.soft.copy(alpha = if (funkyColors.isDark) 0.72f else 0.90f) else funkyColors.surface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (isModern) 18.dp else 20.dp,
                vertical = if (isModern) 10.dp else 12.dp
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(
                            style = SpanStyle(
                                color = funkyColors.ink,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = if (isModern) 23.sp else 28.sp,
                                letterSpacing = if (isModern) (-0.6).sp else 0.sp
                            )
                        ) {
                            append("Funky")
                        }
                        withStyle(
                            style = SpanStyle(
                                color = funkyColors.inkAccent,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = if (isModern) 23.sp else 28.sp,
                                letterSpacing = if (isModern) (-0.6).sp else 0.sp
                            )
                        ) {
                            append("Talk")
                        }
                    },
                    maxLines = 1
                )
                if (isModern) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(funkyColors.secondaryAccent)
                    )
                }
            }
            if (!isModern) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "Talk. Learn. Connect.",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = funkyColors.mute
                    )
                    FunkyHeartIcon(
                        color = funkyColors.inkAccent,
                        modifier = Modifier.size(13.dp)
                    )
                }
            } else {
                Text(
                    text = "Live voice lounges",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = funkyColors.mute,
                    maxLines = 1
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isModern) 2.dp else 8.dp)
        ) {
            val iconShape = if (isModern) RoundedCornerShape(12.dp) else CircleShape
            val visualSize = if (isModern) 38.dp else 48.dp

            if (chestsState.unopenedCount > 0) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable { onOpenChests() }
                        .semantics { contentDescription = "Mystery chests" }
                        .testTag("home_mystery_chest_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(visualSize)
                            .clip(iconShape)
                            .background(pillBg)
                            .then(
                                if (isModern) Modifier else Modifier.border(
                                    1.dp,
                                    funkyColors.inkAccent.copy(alpha = 0.55f),
                                    iconShape
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        com.example.ui.components.SoftGiftBoxIcon(
                            size = if (isModern) 18.dp else 20.dp,
                            color = funkyColors.inkAccent
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = if (isModern) (-4).dp else (-3).dp, y = if (isModern) 4.dp else 3.dp)
                            .clip(CircleShape)
                            .background(funkyColors.secondaryAccent)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                            .heightIn(min = 15.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (chestsState.unopenedCount > 99) "99+" else "${chestsState.unopenedCount}",
                            color = androidx.compose.ui.graphics.Color.White,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }

            // Notification Bell
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable {
                        com.example.stories.StoriesNotesRepository.clearReactionBadge()
                        onOpenNotifications()
                    }
                    .testTag("home_notification_bell_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(visualSize)
                        .clip(iconShape)
                        .background(pillBg)
                        .then(if (isModern) Modifier else Modifier.border(1.dp, funkyColors.line, iconShape)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = "Notifications",
                        tint = if (totalBellUnread > 0) funkyColors.ink else funkyColors.mute,
                        modifier = Modifier.size(if (isModern) 19.dp else 20.dp)
                    )
                }
                if (totalBellUnread > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = if (isModern) (-5).dp else (-4).dp, y = if (isModern) 5.dp else 4.dp)
                            .clip(CircleShape)
                            .background(funkyColors.secondaryAccent)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                            .heightIn(min = 15.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (totalBellUnread > 99) "99+" else "$totalBellUnread",
                            color = androidx.compose.ui.graphics.Color.White,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }

            // Events button
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable { onOpenEvents() }
                    .testTag("home_events_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(visualSize)
                        .clip(iconShape)
                        .background(pillBg)
                        .then(if (isModern) Modifier else Modifier.border(1.dp, funkyColors.line, iconShape)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Event,
                        contentDescription = "Funky Events",
                        tint = if (isModern) funkyColors.ink else funkyColors.mango,
                        modifier = Modifier.size(if (isModern) 19.dp else 20.dp)
                    )
                    if (hasActiveEvents) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .align(Alignment.TopEnd)
                                .offset(x = (-6).dp, y = 6.dp)
                                .clip(CircleShape)
                                .background(funkyColors.secondaryAccent)
                        )
                    }
                }
            }

            // Join with Code button
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(enabled = isOnline) { onJoinWithCode() }
                    .semantics { contentDescription = "Join room with code" }
                    .testTag("home_join_code_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(visualSize)
                        .clip(iconShape)
                        .background(if (isOnline) pillBg else funkyColors.soft)
                        .then(if (isModern) Modifier else Modifier.border(1.dp, funkyColors.line, iconShape)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VpnKey,
                        contentDescription = null,
                        tint = if (isOnline) funkyColors.ink else funkyColors.mute,
                        modifier = Modifier.size(if (isModern) 18.dp else 19.dp)
                    )
                }
            }

            // Create Room gradient button
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(enabled = isOnline) { onCreateRoom() }
                    .testTag("home_create_room_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(visualSize)
                        .clip(iconShape)
                        .then(
                            when {
                                !isOnline -> Modifier
                                    .background(funkyColors.soft)
                                    .border(1.dp, funkyColors.line, iconShape)
                                funkyColors.isMinimalGradient || isModern -> Modifier.background(funkyColors.accentBrush())
                                else -> Modifier.background(funkyColors.mango)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    FunkyHomeIcon(
                        color = if (isOnline) funkyColors.onMango else funkyColors.mute,
                        modifier = Modifier.size(if (isModern) 18.dp else 20.dp),
                        strokeWidth = 2.0f
                    )
                }
            }
        }
    }
}
