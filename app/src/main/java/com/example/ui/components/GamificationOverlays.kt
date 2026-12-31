package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.repository.DailyCheckinResult
import com.example.repository.GamificationJsonParser
import com.example.repository.GamificationStatus
import com.example.ui.theme.LocalFunkyColors
import com.example.ui.theme.LocalUiExperiments
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

data class StreakDaySlot(
    val letter: String,
    val completed: Boolean,
    val isToday: Boolean
)

object StreakCalendarStripHelper {
    private val dayLetters = mapOf(
        Calendar.SUNDAY to "S",
        Calendar.MONDAY to "M",
        Calendar.TUESDAY to "T",
        Calendar.WEDNESDAY to "W",
        Calendar.THURSDAY to "T",
        Calendar.FRIDAY to "F",
        Calendar.SATURDAY to "S"
    )

    fun currentIstDayOfWeek(): Int {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
        return cal.get(Calendar.DAY_OF_WEEK)
    }

    /**
     * Builds the rolling streak strip ending on [todayCalendarDay] (1 = Sun .. 7 = Sat).
     * When [todayCompleted] is false, today's slot renders as pending while preceding days
     * reflect [streakDays].
     */
    fun computeDaySlots(
        streakDays: Int,
        todayCalendarDay: Int = currentIstDayOfWeek(),
        windowSize: Int = 4,
        todayCompleted: Boolean = true
    ): List<StreakDaySlot> {
        val safeWindow = windowSize.coerceIn(4, 7)
        val clampedStreak = streakDays.coerceAtLeast(0)
        return (0 until safeWindow).map { offset ->
            val daysBack = (safeWindow - 1) - offset
            // Calendar.SUNDAY..SATURDAY is 1..7
            val zeroBasedToday = (todayCalendarDay - Calendar.SUNDAY).coerceIn(0, 6)
            val targetZeroBased = ((zeroBasedToday - daysBack) % 7 + 7) % 7
            val calDay = Calendar.SUNDAY + targetZeroBased
            val letter = dayLetters[calDay] ?: "D"
            val isToday = daysBack == 0
            val completed = if (todayCompleted) {
                daysBack < clampedStreak.coerceAtLeast(1)
            } else {
                daysBack in 1..clampedStreak
            }
            StreakDaySlot(
                letter = letter,
                completed = completed,
                isToday = isToday
            )
        }
    }
}

/**
 * Full-screen iOS-inspired Fire daily streak celebration.
 * Shown strictly once per IST day when server claim_daily_checkin() marks claimed = true.
 */
@Composable
fun DailyCheckinStreakOverlay(
    result: DailyCheckinResult?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = result != null) {
        onDismiss()
    }
    // Keep status bar time/WiFi & navigation bar icons crisp white even in Light mode
    ForceLightSystemBarsEffect(active = result != null)

    AnimatedVisibility(
        visible = result != null,
        enter = fadeIn(tween(260)) + scaleIn(
            initialScale = 0.94f,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
        ),
        exit = fadeOut(tween(200)) + scaleOut(targetScale = 0.96f, animationSpec = tween(180)),
        modifier = modifier.fillMaxSize()
    ) {
        if (result != null) {
            val numberScale = remember(result) { Animatable(0.55f) }
            LaunchedEffect(result) {
                numberScale.snapTo(0.55f)
                numberScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.58f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }

            val infiniteTransition = rememberInfiniteTransition(label = "streakCelebration")
            val floatPhase by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = (2f * PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 3200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "floatPhase"
            )
            val flameFlicker by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = (2f * PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1150, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "flameFlicker"
            )
            val haloPulse by infiniteTransition.animateFloat(
                initialValue = 0.94f,
                targetValue = 1.08f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "haloPulse"
            )

            val flameBobDp = sin(floatPhase.toDouble()).toFloat() * 4.5f
            val daySlots = remember(result.status.streakDays) {
                StreakCalendarStripHelper.computeDaySlots(
                    streakDays = result.status.streakDays,
                    windowSize = 7,
                    todayCompleted = true
                )
            }
            val completedThisWeek = remember(daySlots) { daySlots.count { it.completed } }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(StreakDeepVoid)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .testTag("daily_checkin_streak_toast")
            ) {
                StreakAtmosphericBackdrop(
                    floatPhase = floatPhase,
                    flameFlicker = flameFlicker,
                    haloPulse = haloPulse,
                    focusCenterY = 0.41f
                )

                // Full-screen safe content column (clear of time/WiFi status bar, cutout, and gesture bar)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Top bar with subtle best-streak pill & frosted dismiss button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 460.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = Color.White.copy(alpha = 0.10f),
                            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.22f))
                        ) {
                            Text(
                                text = stringResource(R.string.daily_streak_best_format, maxOf(result.status.bestStreak, result.status.streakDays)),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = StreakEmberGold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }

                        StreakCloseCircleButton(
                            onClick = onDismiss,
                            testTag = "daily_streak_close_button"
                        )
                    }

                    // Center Hero: Animated Flame + Giant Tabular Streak Number + Dynamic Subtitle + Reward Pills
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .offset(y = flameBobDp.dp)
                                .size(82.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            StreakHeroFlame(
                                phase = flameFlicker,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.scale(numberScale.value)
                        ) {
                            Text(
                                text = "${result.status.streakDays}",
                                style = TextStyle(
                                    fontSize = 104.sp,
                                    lineHeight = 104.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = (-3).sp,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (result.status.streakDays <= 1) {
                                    stringResource(R.string.daily_streak_subtitle_new_streak)
                                } else {
                                    stringResource(R.string.daily_streak_subtitle_ongoing)
                                },
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = 0.95f),
                                letterSpacing = (-0.2).sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        if (result.xpGained > 0 || result.streakBonus) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (result.xpGained > 0) {
                                    Surface(
                                        shape = RoundedCornerShape(100.dp),
                                        color = Color.White.copy(alpha = 0.12f),
                                        border = BorderStroke(0.9.dp, Color.White.copy(alpha = 0.28f))
                                    ) {
                                        Text(
                                            text = stringResource(R.string.daily_streak_xp_format, result.xpGained),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 5.5.dp)
                                        )
                                    }
                                }
                                if (result.streakBonus) {
                                    Surface(
                                        shape = RoundedCornerShape(100.dp),
                                        color = StreakEmberBright.copy(alpha = 0.24f),
                                        border = BorderStroke(0.9.dp, StreakEmberGold.copy(alpha = 0.72f))
                                    ) {
                                        Text(
                                            text = stringResource(R.string.daily_streak_bonus_badge),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFFFDFC2),
                                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 5.5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Bottom Frosted 7-Day Card + Milestone Chips + Tactile Continue Capsule
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp)
                            .padding(bottom = 8.dp)
                    ) {
                        StreakWeekStripCard(
                            daySlots = daySlots,
                            haloPulse = haloPulse,
                            title = stringResource(R.string.daily_streak_this_week),
                            summaryText = "$completedThisWeek/7",
                            modifier = Modifier.testTag("daily_streak_day_strip_card")
                        )

                        StreakMilestoneStrip(
                            currentStreak = result.status.streakDays,
                            bestStreak = result.status.bestStreak
                        )

                        Spacer(modifier = Modifier.height(2.dp))

                        StreakPressCapsuleButton(
                            text = stringResource(R.string.daily_streak_continue),
                            onClick = onDismiss,
                            showChevron = true,
                            testTag = "daily_streak_continue_button"
                        )
                    }
                }
            }
        }
    }
}

private fun buildRoundedStarPath(
    cx: Float,
    cy: Float,
    outerRadius: Float,
    innerRadius: Float,
    points: Int
): Path {
    val path = Path()
    val totalVertices = points * 2
    val vertices = ArrayList<Offset>(totalVertices)
    val startAngle = -PI / 2.0
    for (i in 0 until totalVertices) {
        val angle = startAngle + i * (PI / points)
        val r = if (i % 2 == 0) outerRadius else innerRadius
        vertices.add(
            Offset(
                x = cx + (cos(angle) * r).toFloat(),
                y = cy + (sin(angle) * r).toFloat()
            )
        )
    }

    // Smooth corner rounding via quadratic Beziers between midpoints
    val roundness = 0.28f
    for (i in 0 until totalVertices) {
        val prev = vertices[(i - 1 + totalVertices) % totalVertices]
        val curr = vertices[i]
        val next = vertices[(i + 1) % totalVertices]

        val pIn = Offset(
            x = curr.x + (prev.x - curr.x) * roundness,
            y = curr.y + (prev.y - curr.y) * roundness
        )
        val pOut = Offset(
            x = curr.x + (next.x - curr.x) * roundness,
            y = curr.y + (next.y - curr.y) * roundness
        )
        if (i == 0) {
            path.moveTo(pIn.x, pIn.y)
        } else {
            path.lineTo(pIn.x, pIn.y)
        }
        path.quadraticTo(curr.x, curr.y, pOut.x, pOut.y)
    }
    path.close()
    return path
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
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .navigationBarsPadding()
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
                        RoyalLevelBadge(
                            level = result.status.level,
                            badgeWidth = 104.dp
                        )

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

                        val haptic = LocalHapticFeedback.current
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(100.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = com.example.ui.theme.contrastInkFor(accentColor)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("level_up_continue_button")
                        ) {
                            Text(
                                text = "Continue",
                                fontSize = 15.sp,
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
    val readableAccent = serverGlow ?: funkyColors.inkAccent
    val targetFraction = remember(status) { GamificationJsonParser.computeProgressFraction(status) }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "xpBarFraction"
    )
    val isMaxLevel = status.nextLevel == null || status.xpForNext == null
    var showStreakDetail by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    val cardBorder = when {
        serverGlow != null -> Brush.linearGradient(
            listOf(serverGlow.copy(alpha = 0.50f), funkyColors.secondaryAccent.copy(alpha = 0.30f))
        )
        else -> Brush.linearGradient(listOf(funkyColors.line, funkyColors.line))
    }

    if (showStreakDetail) {
        StreakDetailDialog(
            status = status,
            onDismiss = { showStreakDetail = false }
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("profile_level_card"),
        shape = RoundedCornerShape(if (isModernProfile) 18.dp else 18.dp),
        color = if (isModernProfile) funkyColors.glassSurfaceColor() else funkyColors.surface,
        border = BorderStroke(1.dp, cardBorder),
        shadowElevation = if (isModernProfile) 0.dp else 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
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
                    RoyalLevelBadge(
                        level = status.level,
                        badgeWidth = 52.dp
                    )
                    Text(
                        text = status.title,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (funkyColors.isDark) funkyColors.ink else readableAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
                    .height(7.dp)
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
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showStreakDetail = true
                    },
                    shape = RoundedCornerShape(100.dp),
                    color = StreakEmberBright.copy(alpha = if (funkyColors.isDark) 0.16f else 0.10f),
                    border = BorderStroke(
                        width = 0.8.dp,
                        color = StreakEmberBright.copy(alpha = if (funkyColors.isDark) 0.36f else 0.24f)
                    ),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(min = 48.dp)
                        .testTag("profile_streak_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "🔥 ${status.streakDays}d streak",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (funkyColors.isDark) StreakEmberGold else Color(0xFFC8350E),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "· Best ${status.bestStreak} ›",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.ink.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isMaxLevel) "Max level" else "${status.xpIntoLevel} / ${status.xpForNext}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isMaxLevel) readableAccent else funkyColors.mute
                )
            }
        }
    }
}

/**
 * Non-blocking achievement unlock popup showing one newly unlocked badge at a time from queue.
 */
@Composable
fun NewBadgePopupOverlay(
    badge: com.example.repository.NewUnlockedBadge?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val funkyColors = LocalFunkyColors.current
    LaunchedEffect(badge?.code) {
        if (badge != null) {
            delay(3600L)
            onDismiss()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 14.dp, start = 20.dp, end = 20.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = badge != null,
            enter = slideInVertically(
                initialOffsetY = { -it },
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
            ) + fadeIn(tween(220)),
            exit = slideOutVertically(
                targetOffsetY = { -it },
                animationSpec = tween(200)
            ) + fadeOut(tween(180))
        ) {
            if (badge != null) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = funkyColors.glassSurfaceColor(if (funkyColors.isDark) 0.94f else 0.97f),
                    border = BorderStroke(
                        1.dp,
                        if (funkyColors.isMinimalGradient) funkyColors.accentBorderBrush(0.55f)
                        else Brush.linearGradient(listOf(funkyColors.mango.copy(alpha = 0.6f), funkyColors.line))
                    ),
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .widthIn(max = 380.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { onDismiss() }
                        .testTag("new_badge_popup_card")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(funkyColors.mango.copy(alpha = 0.16f))
                                .border(1.dp, funkyColors.mango.copy(alpha = 0.45f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!badge.iconUrl.isNullOrBlank() &&
                                (badge.iconUrl.startsWith("http://") || badge.iconUrl.startsWith("https://"))
                            ) {
                                coil.compose.AsyncImage(
                                    model = badge.iconUrl,
                                    contentDescription = badge.name,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape),
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                )
                            } else {
                                EmblemVectorBadge(
                                    badgeCode = badge.code,
                                    size = 24.dp,
                                    tint = funkyColors.mango
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "New badge unlocked: ${badge.name}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = funkyColors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (badge.description.isNotBlank()) {
                                Text(
                                    text = badge.description,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = funkyColors.mute,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
