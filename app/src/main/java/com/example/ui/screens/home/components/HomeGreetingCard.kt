package com.example.ui.screens.home.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.UserProfile
import com.example.ui.components.FunkySendIcon
import com.example.ui.theme.LocalAppDarkTheme
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.LocalUiExperiments
import java.util.Calendar

private enum class TimeOfDay {
    MORNING, AFTERNOON, EVENING, NIGHT
}

private data class GreetingConfig(
    val greeting: String,
    val subtitle: String,
    val accentColor: Color,
    val containerBg: Color,
    val sheenBg: Color,
    val borderColor: Color,
    val timeOfDay: TimeOfDay
)

@Composable
fun HomeGreetingCard(
    currentUserProfile: UserProfile,
    greetingText: String? = null,
    onOpenLeaderboard: (() -> Unit)? = null,
    onOpenSpinOffers: (() -> Unit)? = null
) {
    val calendar = remember { Calendar.getInstance() }
    val hour = calendar.get(Calendar.HOUR_OF_DAY)
    val isDark = LocalAppDarkTheme.current
    val funkyColors = LocalFunkyColors.current
    val uiExperiments = LocalUiExperiments.current

    val config = remember(hour, isDark, funkyColors) {
        when {
            hour in 5..11 -> GreetingConfig(
                greeting = "Good Morning",
                subtitle = "Start your day with a fun conversation",
                accentColor = if (isDark) funkyColors.mango else Color(0xFFF59E0B),
                containerBg = if (isDark) funkyColors.surface else Color(0xFFFFFBEB),
                sheenBg = if (isDark) Color(0xFF2B2212) else Color(0xFFFEF3C7),
                borderColor = if (isDark) funkyColors.line else Color(0xFFFDE68A).copy(alpha = 0.8f),
                timeOfDay = TimeOfDay.MORNING
            )
            hour in 12..16 -> GreetingConfig(
                greeting = "Good Afternoon",
                subtitle = "Take a break and practice with friends",
                accentColor = if (isDark) funkyColors.mango else Color(0xFFD97706),
                containerBg = if (isDark) funkyColors.surface else Color(0xFFFFFDF5),
                sheenBg = if (isDark) Color(0xFF292114) else Color(0xFFFEF9C3),
                borderColor = if (isDark) funkyColors.line else Color(0xFFFCD34D).copy(alpha = 0.7f),
                timeOfDay = TimeOfDay.AFTERNOON
            )
            hour in 17..20 -> GreetingConfig(
                greeting = "Good Evening",
                subtitle = "Unwind and connect in lively voice circles",
                accentColor = if (isDark) Color(0xFFFB923C) else Color(0xFFEA580C),
                containerBg = if (isDark) funkyColors.surface else Color(0xFFFFF7ED),
                sheenBg = if (isDark) Color(0xFF2C1D14) else Color(0xFFFFEDD5),
                borderColor = if (isDark) funkyColors.line else Color(0xFFFED7AA).copy(alpha = 0.8f),
                timeOfDay = TimeOfDay.EVENING
            )
            else -> GreetingConfig(
                greeting = "Good Night",
                subtitle = "Night owls are practicing speaking right now",
                accentColor = if (isDark) Color(0xFFA5B4FC) else Color(0xFF6366F1),
                containerBg = if (isDark) funkyColors.surface else Color(0xFFF6F6FD),
                sheenBg = if (isDark) Color(0xFF1D2136) else Color(0xFFE0E7FF),
                borderColor = if (isDark) funkyColors.line else Color(0xFFC7D2FE).copy(alpha = 0.8f),
                timeOfDay = TimeOfDay.NIGHT
            )
        }
    }

    val finalGreeting = if (!greetingText.isNullOrBlank() && greetingText != "Good Morning") {
        greetingText
    } else {
        config.greeting
    }

    val displayGreetName = (currentUserProfile.displayName?.ifBlank { null }
        ?: currentUserProfile.username?.ifBlank { null }
        ?: "Friend")

    val effectiveAccent = if (funkyColors.isMinimalGradient) funkyColors.mango else config.accentColor

    // OPEN UI REMIX: Tactile editorial greeting + hairline accent quick pills
    if (uiExperiments.useRemixedHome) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            com.example.ui.components.OpenUiRemixSurfaceCard(
                accentBorder = uiExperiments.useRemixedCards,
                cornerRadius = 22.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(funkyColors.softAccentBrush(if (isDark) 0.24f else 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        TimeOfDaySymbol(
                            timeOfDay = config.timeOfDay,
                            color = funkyColors.inkAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "$finalGreeting, $displayGreetName",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = funkyColors.ink,
                            letterSpacing = (-0.25).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = config.subtitle,
                            fontSize = 11.5.sp,
                            color = funkyColors.mute,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (onOpenLeaderboard != null && onOpenSpinOffers != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    com.example.ui.components.OpenUiRemixSurfaceCard(
                        cornerRadius = 16.dp,
                        onClick = onOpenLeaderboard,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("home_leaderboard_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_crown_filled),
                                contentDescription = "Live Leaderboard",
                                tint = funkyColors.inkAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Leaderboard",
                                color = funkyColors.ink,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            com.example.ui.components.OpenUiDotPulse(
                                color = funkyColors.ok,
                                isAnimating = true,
                                size = 6.dp
                            )
                        }
                    }

                    com.example.ui.components.OpenUiRemixSurfaceCard(
                        cornerRadius = 16.dp,
                        onClick = onOpenSpinOffers,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("home_spin_offers_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_gift),
                                contentDescription = "Special Offers Spin",
                                tint = funkyColors.secondaryAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Spin Offers",
                                color = funkyColors.ink,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "NEW",
                                color = funkyColors.secondaryAccent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        return
    }

    // MODERN MINIMALIST EDITORIAL GREETING + COMPACT UTILITY PILL STRIP
    if (uiExperiments.useModernHome) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(funkyColors.soft.copy(alpha = if (isDark) 0.85f else 0.92f)),
                    contentAlignment = Alignment.Center
                ) {
                    TimeOfDaySymbol(
                        timeOfDay = config.timeOfDay,
                        color = funkyColors.inkAccent,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = finalGreeting,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink,
                            letterSpacing = (-0.2).sp
                        )
                        Text(
                            text = ", $displayGreetName",
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.inkAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    Text(
                        text = config.subtitle,
                        fontSize = 11.5.sp,
                        color = funkyColors.mute,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (onOpenLeaderboard != null && onOpenSpinOffers != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = onOpenLeaderboard,
                        shape = RoundedCornerShape(14.dp),
                        color = funkyColors.glassSurfaceColor(),
                        border = BorderStroke(1.dp, funkyColors.line),
                        shadowElevation = 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("home_leaderboard_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_crown_filled),
                                contentDescription = "Live Leaderboard",
                                tint = funkyColors.inkAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Leaderboard",
                                color = funkyColors.ink,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(funkyColors.ok)
                            )
                        }
                    }

                    Surface(
                        onClick = onOpenSpinOffers,
                        shape = RoundedCornerShape(14.dp),
                        color = funkyColors.glassSurfaceColor(),
                        border = BorderStroke(1.dp, funkyColors.line),
                        shadowElevation = 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("home_spin_offers_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_gift),
                                contentDescription = "Special Offers Spin",
                                tint = funkyColors.secondaryAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Spin Offers",
                                color = funkyColors.ink,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "NEW",
                                color = funkyColors.secondaryAccent,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
            }
        }
        return
    }

    // CLASSIC (OLD) GREETING CARD
    val cardBorder = if (funkyColors.isMinimalGradient) funkyColors.line else config.borderColor
    val cardBgBrush = if (funkyColors.isMinimalGradient) {
        Brush.horizontalGradient(
            colors = listOf(
                funkyColors.soft.copy(alpha = if (isDark) 0.72f else 0.85f),
                funkyColors.surface.copy(alpha = if (isDark) 0.88f else 0.96f)
            )
        )
    } else {
        Brush.horizontalGradient(
            colors = listOf(config.sheenBg.copy(alpha = 0.6f), config.containerBg)
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 6.dp)
            .shadow(if (isDark) 2.dp else 3.dp, RoundedCornerShape(24.dp)),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardBgBrush)
                .padding(horizontal = 18.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(effectiveAccent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                TimeOfDaySymbol(
                    timeOfDay = config.timeOfDay,
                    color = effectiveAccent,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = finalGreeting,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = funkyColors.ink
                    )
                    Text(
                        text = ", $displayGreetName",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = effectiveAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = config.subtitle,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = funkyColors.mute
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(effectiveAccent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                FunkySendIcon(
                    color = effectiveAccent,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(-35f)
                )
            }
        }
    }
}

@Composable
private fun TimeOfDaySymbol(
    timeOfDay: TimeOfDay,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val center = Offset(w / 2, h / 2)

        when (timeOfDay) {
            TimeOfDay.MORNING, TimeOfDay.AFTERNOON -> {
                val sunRadius = w * 0.26f
                drawCircle(
                    color = color,
                    radius = sunRadius,
                    center = center
                )
                val rayCount = 8
                val innerRay = sunRadius + 2.5.dp.toPx()
                val outerRay = sunRadius + 5.5.dp.toPx()
                for (i in 0 until rayCount) {
                    val angle = (i * 360f / rayCount) * (Math.PI / 180f)
                    val sx = center.x + innerRay * Math.cos(angle).toFloat()
                    val sy = center.y + innerRay * Math.sin(angle).toFloat()
                    val ex = center.x + outerRay * Math.cos(angle).toFloat()
                    val ey = center.y + outerRay * Math.sin(angle).toFloat()
                    drawLine(
                        color = color,
                        start = Offset(sx, sy),
                        end = Offset(ex, ey),
                        strokeWidth = 1.8.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
            TimeOfDay.EVENING -> {
                val sunRadius = w * 0.28f
                drawArc(
                    color = color,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(center.x - sunRadius, center.y - sunRadius),
                    size = Size(sunRadius * 2, sunRadius * 2)
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.12f, center.y + 1.dp.toPx()),
                    end = Offset(w * 0.88f, center.y + 1.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = color.copy(alpha = 0.5f),
                    start = Offset(w * 0.25f, center.y + 5.dp.toPx()),
                    end = Offset(w * 0.75f, center.y + 5.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            TimeOfDay.NIGHT -> {
                val moonPath = Path().apply {
                    moveTo(w * 0.65f, h * 0.15f)
                    cubicTo(
                        w * 0.25f, h * 0.25f,
                        w * 0.25f, h * 0.75f,
                        w * 0.65f, h * 0.85f
                    )
                    cubicTo(
                        w * 0.40f, h * 0.70f,
                        w * 0.40f, h * 0.30f,
                        w * 0.65f, h * 0.15f
                    )
                    close()
                }
                drawPath(
                    path = moonPath,
                    color = color
                )
                val starX = w * 0.78f
                val starY = h * 0.32f
                drawLine(
                    color = color,
                    start = Offset(starX - 2.5.dp.toPx(), starY),
                    end = Offset(starX + 2.5.dp.toPx(), starY),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = color,
                    start = Offset(starX, starY - 2.5.dp.toPx()),
                    end = Offset(starX, starY + 2.5.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
