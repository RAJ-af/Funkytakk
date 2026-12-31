package com.example.ui.components

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.example.R
import com.example.repository.GamificationJsonParser
import com.example.repository.GamificationStatus
import com.example.ui.theme.LocalFunkyColors
import kotlin.math.PI
import kotlin.math.sin

internal val StreakMilestones = listOf(3, 7, 14, 30, 60, 100)
internal val StreakOverlayMilestones = listOf(3, 7, 14, 30)

internal val StreakDeepVoid = Color(0xFF070202)
internal val StreakDarkCrimson = Color(0xFF3A0904)
internal val StreakRadiantCrimson = Color(0xFFC2260A)
internal val StreakEmberBright = Color(0xFFFF5222)
internal val StreakEmberGold = Color(0xFFFFB280)

/**
 * Ensures status bar (time, WiFi, battery) and navigation bar icons stay crisp white
 * while a full-screen dark streak surface is visible — even when the app is in Light mode.
 */
@Composable
internal fun ForceLightSystemBarsEffect(active: Boolean) {
    val view = LocalView.current
    val restoreLightBars = !LocalFunkyColors.current.isDark
    DisposableEffect(view, active, restoreLightBars) {
        if (!active || view.isInEditMode) {
            return@DisposableEffect onDispose {}
        }
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevLightStatus = controller?.isAppearanceLightStatusBars ?: restoreLightBars
        val prevLightNav = controller?.isAppearanceLightNavigationBars ?: restoreLightBars
        if (controller != null) {
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
        onDispose {
            controller?.isAppearanceLightStatusBars = prevLightStatus
            controller?.isAppearanceLightNavigationBars = prevLightNav
        }
    }
}

/**
 * Edge-to-edge atmospheric ember canvas that draws behind the status bar and gesture bar.
 */
@Composable
internal fun StreakAtmosphericBackdrop(
    floatPhase: Float,
    flameFlicker: Float,
    haloPulse: Float,
    focusCenterY: Float = 0.42f,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val cx = w * 0.50f
        val cy = h * focusCenterY

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    StreakDeepVoid,
                    StreakDarkCrimson.copy(alpha = 0.78f),
                    StreakRadiantCrimson.copy(alpha = 0.46f),
                    StreakDarkCrimson.copy(alpha = 0.76f),
                    Color(0xFF0E0302)
                )
            )
        )

        val beamAlpha = 0.11f + (haloPulse - 0.94f) * 0.28f
        val topLeftBeam = Path().apply {
            moveTo(0f, h * 0.06f)
            lineTo(w * 0.52f, cy)
            lineTo(w * 0.36f, cy + h * 0.06f)
            lineTo(0f, h * 0.22f)
            close()
        }
        drawPath(
            path = topLeftBeam,
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, StreakEmberBright.copy(alpha = beamAlpha)),
                start = Offset(0f, h * 0.08f),
                end = Offset(cx, cy)
            )
        )

        val topRightBeam = Path().apply {
            moveTo(w, h * 0.06f)
            lineTo(w * 0.48f, cy)
            lineTo(w * 0.64f, cy + h * 0.06f)
            lineTo(w, h * 0.22f)
            close()
        }
        drawPath(
            path = topRightBeam,
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, StreakEmberBright.copy(alpha = beamAlpha)),
                start = Offset(w, h * 0.08f),
                end = Offset(cx, cy)
            )
        )

        val bottomLeftBeam = Path().apply {
            moveTo(w * 0.48f, cy)
            lineTo(0f, h * 0.78f)
            lineTo(0f, h * 0.92f)
            lineTo(w * 0.56f, cy + h * 0.03f)
            close()
        }
        drawPath(
            path = bottomLeftBeam,
            brush = Brush.linearGradient(
                colors = listOf(StreakEmberBright.copy(alpha = beamAlpha * 0.85f), Color.Transparent),
                start = Offset(cx, cy),
                end = Offset(0f, h * 0.85f)
            )
        )

        val bottomRightBeam = Path().apply {
            moveTo(w * 0.52f, cy)
            lineTo(w, h * 0.78f)
            lineTo(w, h * 0.92f)
            lineTo(w * 0.44f, cy + h * 0.03f)
            close()
        }
        drawPath(
            path = bottomRightBeam,
            brush = Brush.linearGradient(
                colors = listOf(StreakEmberBright.copy(alpha = beamAlpha * 0.85f), Color.Transparent),
                start = Offset(cx, cy),
                end = Offset(w, h * 0.85f)
            )
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    StreakEmberBright.copy(alpha = 0.62f),
                    StreakRadiantCrimson.copy(alpha = 0.42f),
                    StreakDarkCrimson.copy(alpha = 0.16f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = size.minDimension * 0.66f * haloPulse
            ),
            center = Offset(cx, cy),
            radius = size.minDimension * 0.66f * haloPulse
        )

        // Subtle ambient rising embers
        for (i in 0 until 14) {
            val rx = ((i * 73 + 19) % 100) / 100f
            val baseRy = ((i * 41 + 11) % 80) / 100f + 0.08f
            val drift = ((floatPhase / (2f * PI.toFloat())) + i * 0.13f) % 1f
            val px = w * (0.10f + rx * 0.80f) + sin((floatPhase + i).toDouble()).toFloat() * 9f
            val py = h * ((baseRy - drift * 0.14f + 1f) % 0.86f + 0.07f)
            val twinkle = (0.22f + 0.78f * ((sin((flameFlicker + i * 1.1f).toDouble()) + 1.0) * 0.5).toFloat())
            val r = (1.2f + (i % 3) * 0.85f).dp.toPx()
            drawCircle(
                color = StreakEmberGold.copy(alpha = twinkle * 0.48f),
                radius = r,
                center = Offset(px, py)
            )
        }
    }
}

@Composable
internal fun StreakGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.10f),
                        Color(0xFF1A0704).copy(alpha = 0.68f)
                    )
                )
            )
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.26f),
                        Color.White.copy(alpha = 0.07f)
                    )
                ),
                shape = shape
            )
    ) {
        content()
    }
}

@Composable
internal fun StreakCloseCircleButton(
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "streakCloseScale"
    )
    val closeCd = stringResource(R.string.daily_streak_cd_close)

    Box(
        modifier = modifier
            .size(48.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f))
            .border(
                width = 0.8.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.10f))
                ),
                shape = CircleShape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .semantics { contentDescription = closeCd }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(14.dp)) {
            val stroke = 2.dp.toPx()
            drawLine(
                color = Color.White.copy(alpha = 0.92f),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color.White.copy(alpha = 0.92f),
                start = Offset(size.width, 0f),
                end = Offset(0f, size.height),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
internal fun StreakWeekStripCard(
    daySlots: List<StreakDaySlot>,
    haloPulse: Float,
    modifier: Modifier = Modifier,
    title: String? = null,
    summaryText: String? = null
) {
    StreakGlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 24.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 15.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!title.isNullOrBlank() || !summaryText.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!title.isNullOrBlank()) {
                        Text(
                            text = title,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.62f),
                            letterSpacing = 1.1.sp
                        )
                    }
                    if (!summaryText.isNullOrBlank()) {
                        Text(
                            text = summaryText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = StreakEmberGold.copy(alpha = 0.92f)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                daySlots.forEach { slot ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = slot.letter,
                            fontSize = 12.sp,
                            fontWeight = if (slot.isToday) FontWeight.ExtraBold else FontWeight.SemiBold,
                            color = when {
                                slot.isToday -> Color.White
                                slot.completed -> Color.White.copy(alpha = 0.85f)
                                else -> Color.White.copy(alpha = 0.45f)
                            },
                            textAlign = TextAlign.Center
                        )

                        Box(
                            modifier = Modifier.size(38.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (slot.isToday) {
                                // Subtle pulsing iOS focus halo ring around Today
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .scale(0.95f + (haloPulse - 0.94f) * 0.45f)
                                        .clip(CircleShape)
                                        .border(
                                            width = 1.5.dp,
                                            color = if (slot.completed) {
                                                StreakEmberGold.copy(alpha = 0.55f)
                                            } else {
                                                Color.White.copy(alpha = 0.45f)
                                            },
                                            shape = CircleShape
                                        )
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(31.dp)
                                    .clip(CircleShape)
                                    .then(
                                        when {
                                            slot.isToday && slot.completed -> Modifier
                                                .background(
                                                    Brush.radialGradient(
                                                        listOf(Color(0xFFFF7A45), Color(0xFFE6320B))
                                                    )
                                                )
                                                .border(
                                                    1.dp,
                                                    Color(0xFFFFC9B0).copy(alpha = 0.78f),
                                                    CircleShape
                                                )
                                            slot.completed -> Modifier
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(
                                                            StreakEmberBright.copy(alpha = 0.46f),
                                                            StreakRadiantCrimson.copy(alpha = 0.56f)
                                                        )
                                                    )
                                                )
                                                .border(
                                                    0.8.dp,
                                                    StreakEmberGold.copy(alpha = 0.35f),
                                                    CircleShape
                                                )
                                            slot.isToday -> Modifier
                                                .background(Color.White.copy(alpha = 0.14f))
                                                .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                                            else -> Modifier
                                                .background(Color.White.copy(alpha = 0.06f))
                                                .border(0.75.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (slot.completed) {
                                    StreakCheckGlyph(
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = if (slot.isToday) 0.75f else 0.28f))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StreakCheckGlyph(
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
                width = w * 0.17f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
internal fun StreakMilestoneStrip(
    currentStreak: Int,
    bestStreak: Int,
    milestones: List<Int> = StreakOverlayMilestones,
    modifier: Modifier = Modifier
) {
    val maxReached = maxOf(currentStreak, bestStreak)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        milestones.forEach { target ->
            val unlocked = maxReached >= target
            val isNext = !unlocked && milestones.firstOrNull { it > maxReached } == target
            val chipShape = RoundedCornerShape(16.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(chipShape)
                    .background(
                        when {
                            unlocked -> Brush.verticalGradient(
                                listOf(
                                    StreakEmberBright.copy(alpha = 0.34f),
                                    StreakRadiantCrimson.copy(alpha = 0.28f)
                                )
                            )
                            isNext -> Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.10f),
                                    Color.White.copy(alpha = 0.05f)
                                )
                            )
                            else -> Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.05f),
                                    Color.White.copy(alpha = 0.02f)
                                )
                            )
                        }
                    )
                    .border(
                        width = if (unlocked || isNext) 0.9.dp else 0.7.dp,
                        color = when {
                            unlocked -> StreakEmberGold.copy(alpha = 0.58f)
                            isNext -> Color.White.copy(alpha = 0.26f)
                            else -> Color.White.copy(alpha = 0.10f)
                        },
                        shape = chipShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "${target}d",
                        fontSize = 13.5.sp,
                        fontWeight = if (unlocked) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = when {
                            unlocked -> Color.White
                            isNext -> Color.White.copy(alpha = 0.85f)
                            else -> Color.White.copy(alpha = 0.38f)
                        }
                    )
                    Box(
                        modifier = Modifier
                            .size(width = if (unlocked) 14.dp else 6.dp, height = 3.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    unlocked -> StreakEmberGold
                                    isNext -> Color.White.copy(alpha = 0.38f)
                                    else -> Color.White.copy(alpha = 0.14f)
                                }
                            )
                    )
                }
            }
        }
    }
}

@Composable
internal fun StreakPressCapsuleButton(
    text: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    showChevron: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "streakCtaScale"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .scale(scale)
            .clip(RoundedCornerShape(100.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF1F0D0B).copy(alpha = 0.94f),
                        Color(0xFF0A0404).copy(alpha = 0.98f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.44f),
                        Color.White.copy(alpha = 0.14f)
                    )
                ),
                shape = RoundedCornerShape(100.dp)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                letterSpacing = (-0.2).sp
            )
            if (showChevron) {
                Text(
                    text = "›",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.offset(y = (-1).dp)
                )
            }
        }
    }
}

@Composable
internal fun StreakHeroFlame(
    phase: Float,
    modifier: Modifier = Modifier
) {
    val sway = sin(phase.toDouble()).toFloat() * 0.06f
    val tipStretch = 1f + sin((phase * 1.6f).toDouble()).toFloat() * 0.05f
    val flameCd = stringResource(R.string.daily_streak_cd_flame)
    Canvas(
        modifier = modifier.semantics { contentDescription = flameCd }
    ) {
        val w = size.width
        val h = size.height

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFF6D3B).copy(alpha = 0.58f),
                    Color(0xFFFF2E00).copy(alpha = 0.24f),
                    Color.Transparent
                ),
                center = Offset(w * 0.5f, h * 0.58f),
                radius = w * 0.58f
            ),
            center = Offset(w * 0.5f, h * 0.58f),
            radius = w * 0.58f
        )

        val outerPath = Path().apply {
            val tipX = w * (0.50f + sway)
            val tipY = h * (0.08f / tipStretch)
            moveTo(tipX, tipY)
            cubicTo(w * 0.72f, h * 0.26f, w * 0.89f, h * 0.48f, w * 0.80f, h * 0.75f)
            cubicTo(w * 0.72f, h * 0.92f, w * 0.28f, h * 0.92f, w * 0.20f, h * 0.75f)
            cubicTo(w * 0.11f, h * 0.48f, w * 0.30f, h * 0.28f, tipX, tipY)
            close()
        }
        drawPath(
            path = outerPath,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFFF9A6C), Color(0xFFFF4B22), Color(0xFFD81E05))
            )
        )

        val innerPath = Path().apply {
            val tipX = w * (0.48f - sway * 0.5f)
            val tipY = h * 0.36f
            moveTo(tipX, tipY)
            cubicTo(w * 0.64f, h * 0.52f, w * 0.70f, h * 0.68f, w * 0.62f, h * 0.82f)
            cubicTo(w * 0.54f, h * 0.90f, w * 0.42f, h * 0.90f, w * 0.36f, h * 0.80f)
            cubicTo(w * 0.30f, h * 0.66f, w * 0.36f, h * 0.50f, tipX, tipY)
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

/**
 * Full-screen iOS-inspired Streak detail view launched when the user taps their streak pill.
 * Uses pure client-side GamificationStatus already in memory — zero network calls.
 */
@Composable
fun StreakDetailDialog(
    status: GamificationStatus,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.let { win ->
                win.setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                win.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
                WindowCompat.setDecorFitsSystemWindows(win, false)
                val controller = WindowCompat.getInsetsController(win, win.decorView)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
        BackHandler { onDismiss() }

        val numberScale = remember { Animatable(0.72f) }
        LaunchedEffect(Unit) {
            numberScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }

        val infiniteTransition = rememberInfiniteTransition(label = "streakDetail")
        val floatPhase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "detailFloatPhase"
        )
        val flameFlicker by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "detailFlameFlicker"
        )
        val haloPulse by infiniteTransition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.07f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "detailHaloPulse"
        )

        val daySlots = remember(status.streakDays, status.claimedToday) {
            StreakCalendarStripHelper.computeDaySlots(
                streakDays = status.streakDays,
                windowSize = 7,
                todayCompleted = status.claimedToday
            )
        }
        val completedThisWeek = remember(daySlots) { daySlots.count { it.completed } }
        val maxReached = maxOf(status.streakDays, status.bestStreak)
        val nextMilestone = remember(maxReached) { StreakMilestones.firstOrNull { it > maxReached } }
        val levelFraction = remember(status) { GamificationJsonParser.computeProgressFraction(status) }
        val flameBobDp = sin(floatPhase.toDouble()).toFloat() * 4f

        val heroSubtitle = when {
            status.claimedToday && status.streakDays > 0 -> stringResource(R.string.daily_streak_checked_in_today)
            status.streakDays > 0 -> stringResource(R.string.daily_streak_keep_it_going)
            else -> stringResource(R.string.daily_streak_start_today)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StreakDeepVoid)
                .testTag("streak_detail_screen")
        ) {
            StreakAtmosphericBackdrop(
                floatPhase = floatPhase,
                flameFlicker = flameFlicker,
                haloPulse = haloPulse,
                focusCenterY = 0.30f
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
            ) {
                // Top Bar (clear of status bar time/WiFi & display cutout)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StreakCloseCircleButton(
                        onClick = onDismiss,
                        testTag = "streak_detail_close_button"
                    )

                    Text(
                        text = stringResource(R.string.daily_streak_screen_title),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = (-0.2).sp
                    )

                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = Color.White.copy(alpha = 0.10f),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.22f))
                    ) {
                        Text(
                            text = stringResource(R.string.daily_streak_best_format, status.bestStreak),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = StreakEmberGold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .align(Alignment.CenterHorizontally)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(modifier = Modifier.height(10.dp))

                    Box(
                        modifier = Modifier
                            .offset(y = flameBobDp.dp)
                            .size(86.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        StreakHeroFlame(
                            phase = flameFlicker,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.scale(numberScale.value)
                    ) {
                        Text(
                            text = "${status.streakDays}",
                            style = TextStyle(
                                fontSize = 86.sp,
                                lineHeight = 88.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = (-2.5).sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = Color.White
                        )
                        Text(
                            text = if (status.streakDays == 1) {
                                stringResource(R.string.daily_streak_subtitle_new_streak)
                            } else {
                                stringResource(R.string.daily_streak_subtitle_ongoing)
                            },
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.94f),
                            letterSpacing = (-0.2).sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = heroSubtitle,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.68f),
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    // 7-day frosted glass weekly strip
                    StreakWeekStripCard(
                        daySlots = daySlots,
                        haloPulse = haloPulse,
                        title = stringResource(R.string.daily_streak_this_week),
                        summaryText = "$completedThisWeek/7",
                        modifier = Modifier.testTag("streak_detail_week_card")
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // 2-column iOS-style stat tiles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StreakGlassCard(
                            modifier = Modifier.weight(1f),
                            cornerRadius = 22.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.daily_streak_best_label),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.60f)
                                )
                                Text(
                                    text = stringResource(R.string.daily_streak_days_value_format, status.bestStreak),
                                    style = TextStyle(
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.12f))
                                ) {
                                    val ratio = if (status.bestStreak > 0) {
                                        (status.streakDays.toFloat() / status.bestStreak.toFloat()).coerceIn(0.08f, 1f)
                                    } else {
                                        0f
                                    }
                                    if (ratio > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(ratio)
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.horizontalGradient(
                                                        listOf(StreakEmberBright, StreakEmberGold)
                                                    )
                                                )
                                        )
                                    }
                                }
                            }
                        }

                        StreakGlassCard(
                            modifier = Modifier.weight(1f),
                            cornerRadius = 22.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.daily_streak_level_label),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.60f)
                                )
                                Text(
                                    text = "Lv ${status.level}",
                                    style = TextStyle(
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = Color.White,
                                    maxLines = 1
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.12f))
                                ) {
                                    if (levelFraction > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(levelFraction.coerceIn(0.06f, 1f))
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.horizontalGradient(
                                                        listOf(StreakEmberGold, Color.White.copy(alpha = 0.92f))
                                                    )
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Milestones frosted card
                    StreakGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("streak_detail_milestones_card"),
                        cornerRadius = 24.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 15.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.daily_streak_milestones_title),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = if (nextMilestone != null) {
                                        stringResource(
                                            R.string.daily_streak_next_milestone_format,
                                            (nextMilestone - maxReached).coerceAtLeast(1),
                                            nextMilestone
                                        )
                                    } else {
                                        stringResource(R.string.daily_streak_all_milestones_unlocked)
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StreakEmberGold.copy(alpha = 0.90f)
                                )
                            }

                            StreakMilestoneStrip(
                                currentStreak = status.streakDays,
                                bestStreak = status.bestStreak,
                                milestones = StreakMilestones.take(3)
                            )
                            StreakMilestoneStrip(
                                currentStreak = status.streakDays,
                                bestStreak = status.bestStreak,
                                milestones = StreakMilestones.drop(3)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                }

                // Bottom capsule CTA clear of navigation bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 8.dp, bottom = 14.dp)
                ) {
                    StreakPressCapsuleButton(
                        text = stringResource(R.string.daily_streak_done),
                        onClick = onDismiss,
                        testTag = "streak_detail_done_button"
                    )
                }
            }
        }
    }
}
