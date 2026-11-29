package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure OLED-black ambient mesh glow background inspired by open-source Compose mesh/aurora shaders
 * (HypnoticCanvas / ComposeMeshGradient aesthetic) using pure lightweight Canvas radial passes.
 * Keeps crisp contrast behind white typography with zero harsh bands or third-party shader overhead.
 */
@Composable
fun RiverFlowBackground(
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "obsidianAmbientTransition")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "obsidianAmbientPhase"
    )

    val oledBlack = Color(0xFF040507)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(oledBlack)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            drawRect(color = oledBlack)

            // 1. Top-left deep slate-indigo ambient drift
            val topCenter = Offset(
                x = w * (0.24f + 0.08f * cos(phase)),
                y = h * (0.18f + 0.05f * sin(phase * 0.8f))
            )
            val topRadius = w * 0.92f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF1E293B).copy(alpha = 0.11f),
                        Color(0xFF312E81).copy(alpha = 0.05f),
                        Color.Transparent
                    ),
                    center = topCenter,
                    radius = topRadius
                ),
                radius = topRadius,
                center = topCenter
            )

            // 2. Mid-right whisper emerald/teal aurora drift behind avatar
            val midCenter = Offset(
                x = w * (0.78f + 0.07f * sin(phase * 0.9f)),
                y = h * (0.44f + 0.06f * cos(phase * 0.7f))
            )
            val midRadius = w * 0.86f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF065F46).copy(alpha = 0.07f),
                        Color(0xFF0F172A).copy(alpha = 0.04f),
                        Color.Transparent
                    ),
                    center = midCenter,
                    radius = midRadius
                ),
                radius = midRadius,
                center = midCenter
            )

            // 3. Bottom obsidian-amber whisper accent behind dock
            val lowCenter = Offset(
                x = w * (0.46f + 0.09f * cos(phase * 0.6f + 1.2f)),
                y = h * (0.86f + 0.03f * sin(phase))
            )
            val lowRadius = w * 0.88f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFB45309).copy(alpha = 0.06f),
                        Color(0xFF78350F).copy(alpha = 0.03f),
                        Color.Transparent
                    ),
                    center = lowCenter,
                    radius = lowRadius
                ),
                radius = lowRadius,
                center = lowCenter
            )
        }
    }
}
