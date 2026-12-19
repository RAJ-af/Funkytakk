package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R

/**
 * Custom Canvas Ghost Icon (zero androidx.compose.material.icons dependency).
 * Draws a smooth rounded ghost silhouette with scalloped hem and eyes.
 */
@Composable
fun GhostCanvasIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    eyeColor: Color = Color(0xFF1E1B4B),
    filled: Boolean = true
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val padX = w * 0.14f
        val left = padX
        val right = w - padX
        val midX = w * 0.5f
        val top = h * 0.10f
        val bodyBottom = h * 0.86f
        val waveDepth = h * 0.09f
        val radiusX = (right - left) / 2f
        val archCenterY = top + radiusX

        val path = Path().apply {
            moveTo(left, bodyBottom)
            lineTo(left, archCenterY)
            cubicTo(
                left, top,
                right, top,
                right, archCenterY
            )
            lineTo(right, bodyBottom)
            // 3 scalloped bottom waves (right -> left)
            val step = (right - left) / 3f
            quadraticTo(right - step * 0.5f, bodyBottom + waveDepth, right - step, bodyBottom - waveDepth * 0.35f)
            quadraticTo(midX, bodyBottom - waveDepth * 1.15f, left + step, bodyBottom - waveDepth * 0.35f)
            quadraticTo(left + step * 0.5f, bodyBottom + waveDepth, left, bodyBottom)
            close()
        }

        if (filled) {
            drawPath(path = path, color = tint)
            val eyeRadius = (w * 0.068f).coerceAtLeast(1.2f)
            val eyeY = h * 0.44f
            drawCircle(color = eyeColor, radius = eyeRadius, center = Offset(midX - w * 0.11f, eyeY))
            drawCircle(color = eyeColor, radius = eyeRadius, center = Offset(midX + w * 0.11f, eyeY))
        } else {
            drawPath(
                path = path,
                color = tint,
                style = Stroke(width = (w * 0.10f).coerceAtLeast(1.5f), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            val eyeRadius = (w * 0.06f).coerceAtLeast(1.1f)
            val eyeY = h * 0.44f
            drawCircle(color = tint, radius = eyeRadius, center = Offset(midX - w * 0.11f, eyeY))
            drawCircle(color = tint, radius = eyeRadius, center = Offset(midX + w * 0.11f, eyeY))
        }
    }
}

/**
 * Magic touch wrapper applied ONLY to the signed-in user's own avatar when Ghost Mode is active:
 * - Soft translucent fade-away & shimmer halo around the user's own avatar
 * - Tiny translucent ghost icon badge at TopStart (avoids colliding with TopEnd story fold and BottomEnd flag)
 */
@Composable
fun GhostSelfAvatarShroud(
    isGhostActive: Boolean,
    fadeTriggerSeq: Int,
    avatarSize: Dp,
    modifier: Modifier = Modifier,
    showCornerBadge: Boolean = true,
    badgeAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    val fadeBurstAlpha = remember { Animatable(1f) }
    val fadeBurstScale = remember { Animatable(1f) }

    LaunchedEffect(fadeTriggerSeq) {
        if (fadeTriggerSeq > 0 && isGhostActive) {
            fadeBurstScale.snapTo(1.06f)
            fadeBurstAlpha.snapTo(0.32f)
            fadeBurstScale.animateTo(1f, animationSpec = tween(480, easing = FastOutSlowInEasing))
            fadeBurstAlpha.animateTo(1f, animationSpec = tween(520, easing = FastOutSlowInEasing))
        }
    }

    val steadyAvatarAlpha by animateFloatAsState(
        targetValue = if (isGhostActive) 0.72f else 1f,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "GhostAvatarSteadyAlpha"
    )

    val shimmerProgress = if (isGhostActive) {
        val infinite = rememberInfiniteTransition(label = "GhostAvatarShimmer")
        val anim by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "GhostShimmerPhase"
        )
        anim
    } else {
        0f
    }

    val badgeCd = androidx.compose.ui.res.stringResource(R.string.cd_ghost_mode_badge)

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .scale(fadeBurstScale.value)
                .alpha(steadyAvatarAlpha * fadeBurstAlpha.value),
            content = content
        )

        if (isGhostActive) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(5.5f)
            ) {
                val glowColor = Color(0xFF94A3B8).copy(alpha = 0.22f + (0.18f * shimmerProgress))
                val mistBrush = Brush.sweepGradient(
                    colors = listOf(
                        Color(0xFFC7D2FE).copy(alpha = 0.14f + 0.18f * shimmerProgress),
                        Color(0xFFE2E8F0).copy(alpha = 0.34f - 0.12f * shimmerProgress),
                        Color(0xFF818CF8).copy(alpha = 0.20f + 0.14f * shimmerProgress),
                        Color(0xFFC7D2FE).copy(alpha = 0.14f + 0.18f * shimmerProgress)
                    )
                )
                drawCircle(
                    brush = mistBrush,
                    radius = size.minDimension / 2f,
                    style = Stroke(width = 2.dp.toPx())
                )
                drawCircle(
                    color = glowColor,
                    radius = (size.minDimension / 2f) * (0.94f + 0.04f * shimmerProgress),
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            if (showCornerBadge) {
                val badgeSize = (avatarSize.value * 0.34f).dp.coerceIn(16.dp, 22.dp)
                Box(
                    modifier = Modifier
                        .align(badgeAlignment)
                        .offset(x = (-2).dp, y = if (badgeAlignment == Alignment.BottomStart) 2.dp else (-2).dp)
                        .zIndex(9f)
                        .size(badgeSize)
                        .clip(CircleShape)
                        .background(Color(0xCC0F172A))
                        .border(1.2.dp, Color(0x99E2E8F0), CircleShape)
                        .padding(3.dp)
                        .semantics { contentDescription = badgeCd },
                    contentAlignment = Alignment.Center
                ) {
                    GhostCanvasIcon(
                        tint = Color(0xFFF1F5F9),
                        eyeColor = Color(0xFF0F172A),
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
