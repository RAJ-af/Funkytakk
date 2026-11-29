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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lightweight animated river-flow topographic gradient background inspired by FunkyTalk's
 * obsidian-to-amber-gold flowing ribbon aesthetic. Designed with low allocation overhead
 * (single infinite phase float + reusable Path) so it stays smooth on low-end devices.
 */
@Composable
fun RiverFlowBackground(
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "riverFlowTransition")
    val flowPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "riverFlowPhase"
    )

    val ribbonPath = remember { Path() }

    val layerColors = remember {
        listOf(
            Color(0xFF140D04),
            Color(0xFF281605),
            Color(0xFF472506),
            Color(0xFF6D3907),
            Color(0xFF965109),
            Color(0xFFBE6D0B),
            Color(0xFFDF8C0E),
            Color(0xFFF4AA12),
            Color(0xFFFFC522),
            Color(0xFFFFD84A)
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF060608))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            // Soft obsidian-to-warm-umber base gradient
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to Color(0xFF050507),
                    0.46f to Color(0xFF0B0908),
                    1.0f to Color(0xFF241404)
                )
            )

            // Smooth S-curve diagonal river ribbons flowing slowly down-left to bottom-right
            val layerCount = layerColors.size
            for (i in 0 until layerCount) {
                val progress = i.toFloat() / (layerCount - 1).toFloat()
                val baseYLeft = h * (0.34f + progress * 0.50f)
                val baseYRight = h * (0.62f + progress * 0.44f)

                val waveA = sin(flowPhase + i * 0.55f) * (h * 0.022f)
                val waveB = cos(flowPhase * 0.85f + i * 0.42f) * (h * 0.026f)
                val waveC = sin(flowPhase * 1.15f + i * 0.70f) * (h * 0.018f)

                ribbonPath.reset()
                ribbonPath.moveTo(-w * 0.05f, baseYLeft + waveA)
                ribbonPath.cubicTo(
                    w * 0.28f,
                    baseYLeft - h * 0.06f + waveB,
                    w * 0.56f,
                    (baseYLeft + baseYRight) * 0.52f + h * 0.05f + waveC,
                    w * 1.05f,
                    baseYRight + waveA * 0.7f
                )
                ribbonPath.lineTo(w * 1.05f, h * 1.05f)
                ribbonPath.lineTo(-w * 0.05f, h * 1.05f)
                ribbonPath.close()

                drawPath(
                    path = ribbonPath,
                    color = layerColors[i].copy(alpha = if (i == 0) 0.72f else 0.86f)
                )
            }

            // Subtle warm river highlight crest near bottom-left-center
            val glowShiftX = cos(flowPhase * 0.5f) * (w * 0.04f)
            val glowShiftY = sin(flowPhase * 0.5f) * (h * 0.02f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFE57F).copy(alpha = 0.24f),
                        Color(0xFFF59E0B).copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.32f + glowShiftX, h * 0.88f + glowShiftY),
                    radius = w * 0.65f
                ),
                radius = w * 0.65f,
                center = Offset(w * 0.32f + glowShiftX, h * 0.88f + glowShiftY)
            )
        }
    }
}
