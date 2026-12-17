package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Custom 3D Canvas icons for Instagram-inspired Story/Note creation and diagnostic actions.
 * Pure Canvas drawing with layered depth, specular highlights, and zero Material Icons.
 */

@Composable
fun Story3DCameraOrb(
    size: Dp = 54.dp,
    accentStart: Color = Color(0xFFFF6B9D),
    accentEnd: Color = Color(0xFFFF9A44)
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        // Ambient 3D shadow
        drawCircle(
            color = accentStart.copy(alpha = 0.28f),
            radius = w * 0.48f,
            center = Offset(w * 0.5f, h * 0.56f)
        )

        // Glossy 3D sphere base
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accentStart, accentEnd, Color(0xFFBE123C)),
                center = Offset(w * 0.34f, h * 0.30f),
                radius = w * 0.65f
            ),
            radius = w * 0.44f,
            center = Offset(w * 0.5f, h * 0.5f)
        )

        // Top specular rim highlight
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.65f), Color.Transparent),
                center = Offset(w * 0.34f, h * 0.25f),
                radius = w * 0.28f
            ),
            radius = w * 0.26f,
            center = Offset(w * 0.35f, h * 0.26f)
        )

        // 3D Camera body (frosted white with subtle bottom lip)
        drawRoundRect(
            color = Color(0x28000000),
            topLeft = Offset(w * 0.25f, h * 0.36f),
            size = Size(w * 0.50f, h * 0.36f),
            cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
        )
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFF3E8FF))),
            topLeft = Offset(w * 0.25f, h * 0.33f),
            size = Size(w * 0.50f, h * 0.35f),
            cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
        )
        // Top shutter hump
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.38f, h * 0.26f),
            size = Size(w * 0.24f, h * 0.09f),
            cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
        )
        // Lens outer ring + glossy cyan/violet glass center
        drawCircle(
            color = Color(0xFF1F1638),
            radius = w * 0.125f,
            center = Offset(w * 0.50f, h * 0.505f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF67E8F9), Color(0xFF6366F1)),
                center = Offset(w * 0.47f, h * 0.48f),
                radius = w * 0.11f
            ),
            radius = w * 0.085f,
            center = Offset(w * 0.50f, h * 0.505f)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.85f),
            radius = w * 0.025f,
            center = Offset(w * 0.47f, h * 0.475f)
        )
    }
}

@Composable
fun Story3DGalleryOrb(size: Dp = 54.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        drawCircle(
            color = Color(0x2838BDF8),
            radius = w * 0.48f,
            center = Offset(w * 0.5f, h * 0.56f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF38BDF8), Color(0xFF6366F1), Color(0xFF3730A3)),
                center = Offset(w * 0.34f, h * 0.30f),
                radius = w * 0.65f
            ),
            radius = w * 0.44f,
            center = Offset(w * 0.5f, h * 0.5f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.62f), Color.Transparent),
                center = Offset(w * 0.35f, h * 0.26f),
                radius = w * 0.27f
            ),
            radius = w * 0.25f,
            center = Offset(w * 0.35f, h * 0.26f)
        )

        // Back tilted card
        rotate(degrees = -11f, pivot = Offset(w * 0.46f, h * 0.48f)) {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.52f),
                topLeft = Offset(w * 0.27f, h * 0.31f),
                size = Size(w * 0.38f, h * 0.34f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
            )
        }
        // Front glossy photo frame
        rotate(degrees = 6f, pivot = Offset(w * 0.52f, h * 0.52f)) {
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFE0F2FE))),
                topLeft = Offset(w * 0.33f, h * 0.34f),
                size = Size(w * 0.40f, h * 0.36f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
            )
            val hill = Path().apply {
                moveTo(w * 0.37f, h * 0.64f)
                lineTo(w * 0.48f, h * 0.49f)
                lineTo(w * 0.57f, h * 0.58f)
                lineTo(w * 0.63f, h * 0.51f)
                lineTo(w * 0.69f, h * 0.64f)
                close()
            }
            drawPath(
                path = hill,
                brush = Brush.verticalGradient(listOf(Color(0xFF0EA5E9), Color(0xFF4F46E5)))
            )
            drawCircle(
                color = Color(0xFFFBBF24),
                radius = w * 0.045f,
                center = Offset(w * 0.45f, h * 0.44f)
            )
        }
    }
}

@Composable
fun Story3DVideoReelOrb(size: Dp = 54.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        drawCircle(
            color = Color(0x2EA855F7),
            radius = w * 0.48f,
            center = Offset(w * 0.5f, h * 0.56f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFC084FC), Color(0xFF9333EA), Color(0xFF581C87)),
                center = Offset(w * 0.34f, h * 0.30f),
                radius = w * 0.65f
            ),
            radius = w * 0.44f,
            center = Offset(w * 0.5f, h * 0.5f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.65f), Color.Transparent),
                center = Offset(w * 0.34f, h * 0.25f),
                radius = w * 0.27f
            ),
            radius = w * 0.24f,
            center = Offset(w * 0.35f, h * 0.26f)
        )

        // 3D Rounded Reel Card
        drawRoundRect(
            color = Color(0x28000000),
            topLeft = Offset(w * 0.26f, h * 0.33f),
            size = Size(w * 0.48f, h * 0.38f),
            cornerRadius = CornerRadius(w * 0.11f, w * 0.11f)
        )
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFF3E8FF))),
            topLeft = Offset(w * 0.26f, h * 0.30f),
            size = Size(w * 0.48f, h * 0.38f),
            cornerRadius = CornerRadius(w * 0.11f, w * 0.11f)
        )
        // Top reel bar divider
        drawLine(
            color = Color(0xFF9333EA).copy(alpha = 0.45f),
            start = Offset(w * 0.28f, h * 0.41f),
            end = Offset(w * 0.72f, h * 0.41f),
            strokeWidth = w * 0.03f
        )
        // Play triangle
        val play = Path().apply {
            moveTo(w * 0.44f, h * 0.46f)
            lineTo(w * 0.60f, h * 0.545f)
            lineTo(w * 0.44f, h * 0.63f)
            close()
        }
        drawPath(
            path = play,
            brush = Brush.linearGradient(listOf(Color(0xFFA855F7), Color(0xFFEC4899)))
        )
    }
}

@Composable
fun Story3DTextAaOrb(size: Dp = 54.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        drawCircle(
            color = Color(0x2CF59E0B),
            radius = w * 0.48f,
            center = Offset(w * 0.5f, h * 0.56f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFDE047), Color(0xFFF97316), Color(0xFFC2410C)),
                center = Offset(w * 0.34f, h * 0.30f),
                radius = w * 0.65f
            ),
            radius = w * 0.44f,
            center = Offset(w * 0.5f, h * 0.5f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.68f), Color.Transparent),
                center = Offset(w * 0.35f, h * 0.25f),
                radius = w * 0.26f
            ),
            radius = w * 0.24f,
            center = Offset(w * 0.35f, h * 0.26f)
        )
        // Bold 'A' glyph drawn with crisp rounded strokes
        val aPath = Path().apply {
            moveTo(w * 0.33f, h * 0.66f)
            lineTo(w * 0.48f, h * 0.32f)
            lineTo(w * 0.63f, h * 0.66f)
        }
        drawPath(
            path = aPath,
            color = Color.White,
            style = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawLine(
            color = Color.White,
            start = Offset(w * 0.39f, h * 0.56f),
            end = Offset(w * 0.57f, h * 0.56f),
            strokeWidth = w * 0.075f,
            cap = StrokeCap.Round
        )
        // Sparkle dot top-right
        drawCircle(
            color = Color.White,
            radius = w * 0.042f,
            center = Offset(w * 0.70f, h * 0.34f)
        )
    }
}

@Composable
fun Story3DSendPlaneIcon(
    size: Dp = 18.dp,
    tint: Color = Color.White
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val plane = Path().apply {
            moveTo(w * 0.14f, h * 0.48f)
            lineTo(w * 0.88f, h * 0.16f)
            lineTo(w * 0.64f, h * 0.86f)
            lineTo(w * 0.47f, h * 0.56f)
            close()
        }
        drawPath(path = plane, color = tint)
        drawLine(
            color = tint.copy(alpha = 0.65f),
            start = Offset(w * 0.47f, h * 0.56f),
            end = Offset(w * 0.86f, h * 0.18f),
            strokeWidth = w * 0.07f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun Story3DErrorAlertOrb(size: Dp = 44.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(
            color = Color(0x30EF4444),
            radius = w * 0.48f,
            center = Offset(w * 0.5f, h * 0.55f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFCA5A5), Color(0xFFEF4444), Color(0xFF991B1B)),
                center = Offset(w * 0.36f, h * 0.30f),
                radius = w * 0.6f
            ),
            radius = w * 0.43f,
            center = Offset(w * 0.5f, h * 0.5f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.6f), Color.Transparent),
                center = Offset(w * 0.35f, h * 0.26f),
                radius = w * 0.22f
            ),
            radius = w * 0.21f,
            center = Offset(w * 0.35f, h * 0.26f)
        )
        drawLine(
            color = Color.White,
            start = Offset(w * 0.5f, h * 0.30f),
            end = Offset(w * 0.5f, h * 0.55f),
            strokeWidth = w * 0.095f,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = Color.White,
            radius = w * 0.052f,
            center = Offset(w * 0.5f, h * 0.69f)
        )
    }
}

@Composable
fun Story3DVolumeOrb(
    muted: Boolean,
    size: Dp = 20.dp,
    tint: Color = Color.White
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val speaker = Path().apply {
            moveTo(w * 0.16f, h * 0.38f)
            lineTo(w * 0.34f, h * 0.38f)
            lineTo(w * 0.56f, h * 0.20f)
            lineTo(w * 0.56f, h * 0.80f)
            lineTo(w * 0.34f, h * 0.62f)
            lineTo(w * 0.16f, h * 0.62f)
            close()
        }
        drawPath(path = speaker, color = tint)
        if (muted) {
            drawLine(
                color = Color(0xFFF87171),
                start = Offset(w * 0.66f, h * 0.34f),
                end = Offset(w * 0.88f, h * 0.66f),
                strokeWidth = w * 0.095f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFF87171),
                start = Offset(w * 0.88f, h * 0.34f),
                end = Offset(w * 0.66f, h * 0.66f),
                strokeWidth = w * 0.095f,
                cap = StrokeCap.Round
            )
        } else {
            val arc1 = Path().apply {
                moveTo(w * 0.66f, h * 0.36f)
                quadraticTo(w * 0.78f, h * 0.50f, w * 0.66f, h * 0.64f)
            }
            val arc2 = Path().apply {
                moveTo(w * 0.76f, h * 0.26f)
                quadraticTo(w * 0.94f, h * 0.50f, w * 0.76f, h * 0.74f)
            }
            drawPath(arc1, color = tint, style = Stroke(width = w * 0.08f, cap = StrokeCap.Round))
            drawPath(arc2, color = tint.copy(alpha = 0.78f), style = Stroke(width = w * 0.08f, cap = StrokeCap.Round))
        }
    }
}
