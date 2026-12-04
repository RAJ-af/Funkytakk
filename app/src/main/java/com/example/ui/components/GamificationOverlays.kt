package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.repository.DailyCheckinResult
import com.example.repository.GamificationJsonParser
import com.example.repository.GamificationStatus
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.LocalUiExperiments
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Non-blocking 3-second daily check-in streak toast displayed at the top of the screen.
 */
@Composable
fun DailyCheckinStreakOverlay(
    result: DailyCheckinResult?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    LaunchedEffect(result) {
        if (result != null) {
            delay(3000L)
            onDismiss()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 12.dp, start = 20.dp, end = 20.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = result != null,
            enter = slideInVertically(
                initialOffsetY = { -it },
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
            ) + fadeIn(tween(220)),
            exit = slideOutVertically(
                targetOffsetY = { -it },
                animationSpec = tween(220)
            ) + fadeOut(tween(180))
        ) {
            if (result != null) {
                val serverGlow = remember(result.status.glowColorHex) {
                    GamificationJsonParser.parseServerGlowColor(result.status.glowColorHex)
                }
                val accent = serverGlow ?: funkyColors.mango
                val borderBrush = if (serverGlow != null) {
                    Brush.linearGradient(listOf(serverGlow.copy(alpha = 0.65f), funkyColors.secondaryAccent.copy(alpha = 0.45f)))
                } else if (funkyColors.isMinimalGradient) {
                    funkyColors.accentBorderBrush(0.5f)
                } else {
                    Brush.linearGradient(listOf(funkyColors.mango.copy(alpha = 0.5f), funkyColors.line))
                }

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = funkyColors.glassSurfaceColor(if (funkyColors.isDark) 0.92f else 0.96f),
                    border = BorderStroke(1.dp, borderBrush),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onDismiss() }
                        .testTag("daily_checkin_streak_toast")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "🔥",
                                fontSize = 15.sp
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Day ${result.status.streakDays} streak 🔥  +${result.xpGained} XP",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = funkyColors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (result.streakBonus) {
                                Text(
                                    text = "7-day bonus!",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accent
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class ConfettiParticle(
    val startXRatio: Float,
    val startYRatio: Float,
    val vx: Float,
    val vy: Float,
    val sizeDp: Float,
    val initialRotation: Float,
    val spinSpeed: Float,
    val colorIndex: Int
)

/**
 * Celebratory level-up overlay with lightweight Canvas confetti animation.
 */
@Composable
fun LevelUpCelebrationOverlay(
    result: DailyCheckinResult?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    val confettiProgress = remember { Animatable(0f) }

    LaunchedEffect(result) {
        if (result != null) {
            confettiProgress.snapTo(0f)
            confettiProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 2600, easing = LinearEasing)
            )
        }
    }

    val particles = remember(result) {
        if (result == null) emptyList()
        else List(42) { idx ->
            val rnd = Random(idx * 97 + result.status.level * 13)
            ConfettiParticle(
                startXRatio = 0.15f + rnd.nextFloat() * 0.70f,
                startYRatio = 0.25f + rnd.nextFloat() * 0.20f,
                vx = (rnd.nextFloat() - 0.5f) * 520f,
                vy = -320f - rnd.nextFloat() * 380f,
                sizeDp = 6f + rnd.nextFloat() * 6f,
                initialRotation = rnd.nextFloat() * 360f,
                spinSpeed = (rnd.nextFloat() - 0.5f) * 720f,
                colorIndex = idx
            )
        }
    }

    AnimatedVisibility(
        visible = result != null,
        enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.9f, animationSpec = spring(dampingRatio = 0.75f)),
        exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.92f),
        modifier = modifier.fillMaxSize()
    ) {
        if (result != null) {
            val serverGlow = remember(result.status.glowColorHex) {
                GamificationJsonParser.parseServerGlowColor(result.status.glowColorHex)
            }
            val accentColor = serverGlow ?: funkyColors.mango
            val confettiPalette = remember(accentColor, funkyColors.secondaryAccent) {
                listOf(
                    accentColor,
                    funkyColors.secondaryAccent,
                    Color(0xFFF59E0B),
                    Color(0xFF10B981),
                    Color(0xFFEC4899),
                    Color(0xFF38BDF8)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.48f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    ),
                contentAlignment = Alignment.Center
            ) {
                // Smooth Canvas confetti burst behind & around card
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(1f)
                ) {
                    val t = confettiProgress.value
                    val gravity = 980f
                    val alpha = if (t > 0.75f) ((1f - t) / 0.25f).coerceIn(0f, 1f) else 1f
                    particles.forEach { p ->
                        val x = size.width * p.startXRatio + p.vx * t + sin(t * 9f + p.startXRatio * 6f) * 16f
                        val y = size.height * p.startYRatio + p.vy * t + 0.5f * gravity * t * t
                        if (y in -40f..(size.height + 40f)) {
                            val angle = p.initialRotation + p.spinSpeed * t
                            val pxSize = p.sizeDp.dp.toPx()
                            val color = confettiPalette[p.colorIndex % confettiPalette.size].copy(alpha = alpha)
                            rotate(degrees = angle, pivot = Offset(x, y)) {
                                drawRect(
                                    color = color,
                                    topLeft = Offset(x - pxSize / 2f, y - pxSize * 0.32f),
                                    size = Size(pxSize, pxSize * 0.64f)
                                )
                            }
                        }
                    }
                }

                // Centered Level-Up Card
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = funkyColors.surface,
                    border = BorderStroke(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                accentColor.copy(alpha = 0.85f),
                                funkyColors.secondaryAccent.copy(alpha = 0.55f)
                            )
                        )
                    ),
                    shadowElevation = 18.dp,
                    modifier = Modifier
                        .padding(horizontal = 28.dp)
                        .widthIn(max = 330.dp)
                        .zIndex(2f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .testTag("level_up_celebration_card")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(accentColor, funkyColors.secondaryAccent)
                                    )
                                )
                                .border(2.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Lv ${result.status.level}",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White
                            )
                        }

                        Text(
                            text = "Level Up!",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accentColor,
                            letterSpacing = 0.8.sp
                        )

                        Text(
                            text = "Level ${result.status.level} · ${result.status.title}",
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.ink,
                            textAlign = TextAlign.Center
                        )

                        if (result.coinsReward > 0) {
                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = accentColor.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "+${result.coinsReward} coins",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = accentColor,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(100.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = com.example.ui.theme.contrastInkFor(accentColor)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("level_up_continue_button")
                        ) {
                            Text(
                                text = "Continue",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Own-profile Level & Daily Streak card designed cleanly for both Modern Minimalist & Classic UI.
 */
@Composable
fun ProfileLevelCard(
    status: GamificationStatus,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    val isModernProfile = LocalUiExperiments.current.useModernProfile
    val serverGlow = remember(status.glowColorHex) {
        GamificationJsonParser.parseServerGlowColor(status.glowColorHex)
    }
    val accentColor = serverGlow ?: funkyColors.mango
    val targetFraction = remember(status) { GamificationJsonParser.computeProgressFraction(status) }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "xpBarFraction"
    )
    val isMaxLevel = status.nextLevel == null || status.xpForNext == null

    val cardBorder = when {
        serverGlow != null -> Brush.linearGradient(
            listOf(serverGlow.copy(alpha = 0.55f), funkyColors.secondaryAccent.copy(alpha = 0.35f))
        )
        isModernProfile && funkyColors.isMinimalGradient -> funkyColors.accentBorderBrush(0.35f)
        else -> Brush.linearGradient(listOf(funkyColors.line, funkyColors.line))
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("profile_level_card"),
        shape = RoundedCornerShape(if (isModernProfile) 22.dp else 18.dp),
        color = if (isModernProfile) funkyColors.glassSurfaceColor() else funkyColors.surface,
        border = BorderStroke(1.dp, cardBorder),
        shadowElevation = if (isModernProfile) 2.dp else 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Level",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.mute
                    )
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = accentColor.copy(alpha = if (funkyColors.isDark) 0.22f else 0.14f),
                        border = BorderStroke(0.8.dp, accentColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "Lv ${status.level} · ${status.title}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (funkyColors.isDark) Color.White else accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = "${status.xp} XP",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = funkyColors.ink
                )
            }

            // Progress bar: xp_into_level / xp_for_next (full bar at Max level)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(funkyColors.soft)
            ) {
                val fillFraction = if (animatedFraction <= 0f) 0f else animatedFraction.coerceIn(0.03f, 1f)
                if (fillFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fillFraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(100.dp))
                            .background(
                                if (serverGlow != null) {
                                    Brush.horizontalGradient(listOf(serverGlow, accentColor.copy(alpha = 0.85f)))
                                } else {
                                    funkyColors.accentBrush()
                                }
                            )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🔥 ${status.streakDays} day streak (best ${status.bestStreak})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = funkyColors.ink.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isMaxLevel) "Max level" else "${status.xpIntoLevel} / ${status.xpForNext}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isMaxLevel) accentColor else funkyColors.mute
                )
            }
        }
    }
}
