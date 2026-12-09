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
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
     * Builds the 4-day rolling streak strip ending on [todayCalendarDay] (1 = Sun .. 7 = Sat).
     * Today is always highlighted on the rightmost slot when streak >= 1.
     */
    fun computeDaySlots(
        streakDays: Int,
        todayCalendarDay: Int = currentIstDayOfWeek(),
        windowSize: Int = 4
    ): List<StreakDaySlot> {
        val safeWindow = windowSize.coerceIn(4, 7)
        val clampedStreak = streakDays.coerceAtLeast(1)
        return (0 until safeWindow).map { offset ->
            val daysBack = (safeWindow - 1) - offset
            // Calendar.SUNDAY..SATURDAY is 1..7
            val zeroBasedToday = (todayCalendarDay - Calendar.SUNDAY).coerceIn(0, 6)
            val targetZeroBased = ((zeroBasedToday - daysBack) % 7 + 7) % 7
            val calDay = Calendar.SUNDAY + targetZeroBased
            val letter = dayLetters[calDay] ?: "D"
            val isToday = daysBack == 0
            val completed = daysBack < clampedStreak
            StreakDaySlot(
                letter = letter,
                completed = completed,
                isToday = isToday
            )
        }
    }
}

/**
 * Full-screen animated Fire daily streak celebration matching reference aesthetic.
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
            val numberScale = remember(result) { Animatable(0.45f) }
            LaunchedEffect(result) {
                numberScale.snapTo(0.45f)
                numberScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.56f,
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
                StreakCalendarStripHelper.computeDaySlots(streakDays = result.status.streakDays)
            }

            val deepVoid = Color(0xFF060101)
            val darkCrimson = Color(0xFF3E0703)
            val radiantCrimson = Color(0xFFC22108)
            val emberBright = Color(0xFFFF461A)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(deepVoid)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .testTag("daily_checkin_streak_toast")
            ) {
                // Fiery radial spotlight + crisp diagonal stage beams + subtle rising embers
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val cx = w * 0.50f
                    val cy = h * 0.44f

                    // Base top-to-bottom atmospheric crimson wash
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                deepVoid,
                                darkCrimson.copy(alpha = 0.72f),
                                radiantCrimson.copy(alpha = 0.55f),
                                darkCrimson.copy(alpha = 0.78f),
                                Color(0xFF140302)
                            )
                        )
                    )

                    // Geometric angled spotlight beams crossing at center (reference aesthetic)
                    val beamAlpha = 0.14f + (haloPulse - 0.94f) * 0.35f
                    val topLeftBeam = Path().apply {
                        moveTo(0f, h * 0.08f)
                        lineTo(w * 0.52f, cy)
                        lineTo(w * 0.38f, cy + h * 0.06f)
                        lineTo(0f, h * 0.24f)
                        close()
                    }
                    drawPath(
                        path = topLeftBeam,
                        brush = Brush.linearGradient(
                            colors = listOf(Color.Transparent, emberBright.copy(alpha = beamAlpha)),
                            start = Offset(0f, h * 0.10f),
                            end = Offset(cx, cy)
                        )
                    )

                    val topRightBeam = Path().apply {
                        moveTo(w, h * 0.08f)
                        lineTo(w * 0.48f, cy)
                        lineTo(w * 0.62f, cy + h * 0.06f)
                        lineTo(w, h * 0.24f)
                        close()
                    }
                    drawPath(
                        path = topRightBeam,
                        brush = Brush.linearGradient(
                            colors = listOf(Color.Transparent, emberBright.copy(alpha = beamAlpha)),
                            start = Offset(w, h * 0.10f),
                            end = Offset(cx, cy)
                        )
                    )

                    val bottomLeftBeam = Path().apply {
                        moveTo(w * 0.48f, cy)
                        lineTo(0f, h * 0.80f)
                        lineTo(0f, h * 0.92f)
                        lineTo(w * 0.56f, cy + h * 0.03f)
                        close()
                    }
                    drawPath(
                        path = bottomLeftBeam,
                        brush = Brush.linearGradient(
                            colors = listOf(emberBright.copy(alpha = beamAlpha * 0.9f), Color.Transparent),
                            start = Offset(cx, cy),
                            end = Offset(0f, h * 0.86f)
                        )
                    )

                    val bottomRightBeam = Path().apply {
                        moveTo(w * 0.52f, cy)
                        lineTo(w, h * 0.80f)
                        lineTo(w, h * 0.92f)
                        lineTo(w * 0.44f, cy + h * 0.03f)
                        close()
                    }
                    drawPath(
                        path = bottomRightBeam,
                        brush = Brush.linearGradient(
                            colors = listOf(emberBright.copy(alpha = beamAlpha * 0.9f), Color.Transparent),
                            start = Offset(cx, cy),
                            end = Offset(w, h * 0.86f)
                        )
                    )

                    // Warm central fiery radial spotlight
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                emberBright.copy(alpha = 0.72f),
                                radiantCrimson.copy(alpha = 0.48f),
                                darkCrimson.copy(alpha = 0.20f),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = size.minDimension * 0.68f * haloPulse
                        ),
                        center = Offset(cx, cy),
                        radius = size.minDimension * 0.68f * haloPulse
                    )

                    // Subtle ember particles floating cleanly
                    for (i in 0 until 16) {
                        val rx = ((i * 73 + 19) % 100) / 100f
                        val baseRy = ((i * 41 + 11) % 80) / 100f + 0.08f
                        val drift = ((floatPhase / (2f * PI.toFloat())) + i * 0.13f) % 1f
                        val px = w * (0.12f + rx * 0.76f) + sin((floatPhase + i).toDouble()).toFloat() * 10f
                        val py = h * ((baseRy - drift * 0.14f + 1f) % 0.88f + 0.06f)
                        val twinkle = (0.25f + 0.75f * ((sin((flameFlicker + i * 1.1f).toDouble()) + 1.0) * 0.5).toFloat())
                        val r = (1.3f + (i % 3) * 0.9f).dp.toPx()
                        drawCircle(
                            color = Color(0xFFFFB280).copy(alpha = twinkle * 0.58f),
                            radius = r,
                            center = Offset(px, py)
                        )
                    }
                }

                // Vertical layout: Top Animated Flame -> Giant Centered Streak Number + "New streak" -> Day Strip Card -> Continue > CTA
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Top Animated Fire Icon
                    Box(
                        modifier = Modifier
                            .padding(top = 26.dp)
                            .offset(y = flameBobDp.dp)
                            .size(72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedStreakFlame(
                            phase = flameFlicker,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Center Hero: Giant Bold Number + "New streak"
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .scale(numberScale.value)
                    ) {
                        Text(
                            text = "${result.status.streakDays}",
                            fontSize = 104.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            lineHeight = 106.sp,
                            letterSpacing = (-2).sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.daily_streak_subtitle_new_streak),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.95f),
                            textAlign = TextAlign.Center
                        )

                        if (result.streakBonus) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, Color(0xFFFFB280).copy(alpha = 0.65f))
                            ) {
                                Text(
                                    text = stringResource(R.string.daily_streak_bonus_badge),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFFD8B0),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    // Bottom Frosted Day-Tracker Card + Single "Continue >" Button
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 360.dp)
                            .padding(bottom = 12.dp)
                    ) {
                        // Frosted Day Strip Card (T W T F + Checkmarks)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(Color(0xFF1A0704).copy(alpha = 0.72f))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("daily_streak_day_strip_card"),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceAround,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                daySlots.forEach { slot ->
                                    Text(
                                        text = slot.letter,
                                        fontSize = 13.sp,
                                        fontWeight = if (slot.isToday) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (slot.isToday) Color.White else Color.White.copy(alpha = 0.80f),
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.width(34.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color(0xFF310904).copy(alpha = 0.75f),
                                                Color(0xFF6B1609).copy(alpha = 0.85f)
                                            )
                                        )
                                    )
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceAround,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                daySlots.forEach { slot ->
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .then(
                                                if (slot.isToday) {
                                                    Modifier
                                                        .clip(CircleShape)
                                                        .background(
                                                            Brush.radialGradient(
                                                                listOf(Color(0xFFFF6D3B), Color(0xFFE9320B))
                                                            )
                                                        )
                                                        .border(
                                                            1.dp,
                                                            Color(0xFFFFB296).copy(alpha = 0.65f),
                                                            CircleShape
                                                        )
                                                } else Modifier
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (slot.completed) {
                                            StreakCheckmarkIcon(
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.White.copy(alpha = 0.28f))
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Single Glossy Dark Capsule CTA: "Continue  >"
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .clip(RoundedCornerShape(100.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color(0xFF1A0C0B).copy(alpha = 0.94f),
                                            Color(0xFF080404).copy(alpha = 0.98f)
                                        )
                                    )
                                )
                                .border(
                                    width = 1.1.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.42f),
                                            Color.White.copy(alpha = 0.14f)
                                        )
                                    ),
                                    shape = RoundedCornerShape(100.dp)
                                )
                                .clickable { onDismiss() }
                                .testTag("daily_streak_continue_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.daily_streak_continue),
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = ">",
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreakCheckmarkIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.54f)
            lineTo(w * 0.42f, h * 0.78f)
            lineTo(w * 0.84f, h * 0.26f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(
                width = w * 0.16f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
private fun AnimatedStreakFlame(
    phase: Float,
    modifier: Modifier = Modifier
) {
    val sway = sin(phase.toDouble()).toFloat() * 0.06f
    val tipStretch = 1f + sin((phase * 1.6f).toDouble()).toFloat() * 0.05f
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Ambient warm radial glow behind 3D flame
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFF6D3B).copy(alpha = 0.56f),
                    Color(0xFFFF2E00).copy(alpha = 0.24f),
                    Color.Transparent
                ),
                center = Offset(w * 0.5f, h * 0.58f),
                radius = w * 0.56f
            ),
            center = Offset(w * 0.5f, h * 0.58f),
            radius = w * 0.56f
        )

        // Outer sculpted 3D-style coral-red flame body
        val outerPath = Path().apply {
            val tipX = w * (0.50f + sway)
            val tipY = h * (0.08f / tipStretch)
            moveTo(tipX, tipY)
            cubicTo(
                w * 0.72f, h * 0.26f,
                w * 0.89f, h * 0.48f,
                w * 0.80f, h * 0.75f
            )
            cubicTo(
                w * 0.72f, h * 0.92f,
                w * 0.28f, h * 0.92f,
                w * 0.20f, h * 0.75f
            )
            cubicTo(
                w * 0.11f, h * 0.48f,
                w * 0.30f, h * 0.28f,
                tipX, tipY
            )
            close()
        }
        drawPath(
            path = outerPath,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFFF9A6C), Color(0xFFFF4B22), Color(0xFFD81E05))
            )
        )

        // Soft glossy white-hot inner flame core
        val innerPath = Path().apply {
            val tipX = w * (0.48f - sway * 0.5f)
            val tipY = h * 0.36f
            moveTo(tipX, tipY)
            cubicTo(
                w * 0.64f, h * 0.52f,
                w * 0.70f, h * 0.68f,
                w * 0.62f, h * 0.82f
            )
            cubicTo(
                w * 0.54f, h * 0.90f,
                w * 0.42f, h * 0.90f,
                w * 0.36f, h * 0.80f
            )
            cubicTo(
                w * 0.30f, h * 0.66f,
                w * 0.36f, h * 0.50f,
                tipX, tipY
            )
            close()
        }
        drawPath(
            path = innerPath,
            brush = Brush.verticalGradient(
                colors = listOf(Color.White, Color(0xFFFFD8C2), Color(0xFFFF7A52))
            )
        )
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
    val readableAccent = serverGlow ?: funkyColors.inkAccent
    val targetFraction = remember(status) { GamificationJsonParser.computeProgressFraction(status) }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "xpBarFraction"
    )
    val isMaxLevel = status.nextLevel == null || status.xpForNext == null

    val cardBorder = when {
        serverGlow != null -> Brush.linearGradient(
            listOf(serverGlow.copy(alpha = 0.50f), funkyColors.secondaryAccent.copy(alpha = 0.30f))
        )
        else -> Brush.linearGradient(listOf(funkyColors.line, funkyColors.line))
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
                    Text(
                        text = "Level",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = funkyColors.mute
                    )
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = accentColor.copy(alpha = if (funkyColors.isDark) 0.16f else 0.14f),
                        border = BorderStroke(0.8.dp, readableAccent.copy(alpha = 0.38f))
                    ) {
                        Text(
                            text = "Lv ${status.level} · ${status.title}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (funkyColors.isDark) funkyColors.ink else readableAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.5.dp)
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
