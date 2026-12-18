package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

val StoryWatchPink = Color(0xFFFF3D87)
private val StoryFoldPinkLight = Color(0xFFFFB8D7)
private val StoryFoldPinkMid = Color(0xFFFF599A)
private val StoryFoldPinkDeep = Color(0xFFFF1E6E)
private val StoryFoldPinkSeenLight = Color(0xFFF9A8D4)
private val StoryFoldPinkSeenDeep = Color(0xFFDB2777)

/**
 * Circular avatar shape with a top-right diagonal corner cut-off so the background shows
 * cleanly behind the 3D pink folded dog-ear story flap.
 */
class CircularPageFoldShape(
    private val cutFraction: Float = 0.36f
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val circlePath = Path().apply {
            addOval(Rect(0f, 0f, size.width, size.height))
        }
        val foldSize = size.width * cutFraction
        val cutTriangle = Path().apply {
            moveTo(size.width - foldSize, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, foldSize)
            close()
        }
        val result = Path().apply {
            op(circlePath, cutTriangle, PathOperation.Difference)
        }
        return Outline.Generic(result)
    }
}

/**
 * Renders the top-right 3D pink page-fold ("dog-ear") flap overlay onto a circular avatar.
 */
@Composable
fun StoryPageFoldOverlay(
    hasUnseenStory: Boolean,
    modifier: Modifier = Modifier,
    cutFraction: Float = 0.36f,
    foldBadgeTestTag: String? = null
) {
    val topColor = if (hasUnseenStory) StoryFoldPinkLight else StoryFoldPinkSeenLight
    val midColor = if (hasUnseenStory) StoryFoldPinkMid else StoryFoldPinkSeenLight
    val tipColor = if (hasUnseenStory) StoryFoldPinkDeep else StoryFoldPinkSeenDeep

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .then(if (foldBadgeTestTag != null) Modifier.testTag(foldBadgeTestTag) else Modifier)
    ) {
        val w = size.width
        val h = size.height
        val foldSize = w * cutFraction
        val leftX = w - foldSize
        val bottomY = foldSize

        val circleClip = Path().apply {
            addOval(Rect(0f, 0f, w, h))
        }
        val flapPath = Path().apply {
            moveTo(leftX, 0f)
            lineTo(leftX, bottomY)
            lineTo(w, bottomY)
            close()
        }
        val shadowPath = Path().apply {
            val sx = leftX - 2.2.dp.toPx()
            val sy = bottomY + 2.8.dp.toPx()
            moveTo(leftX - 1.dp.toPx(), 1.dp.toPx())
            lineTo(sx, sy)
            lineTo(w, bottomY + 2.8.dp.toPx())
            lineTo(w, bottomY)
            close()
        }

        clipPath(circleClip) {
            drawPath(
                path = shadowPath,
                color = Color.Black.copy(alpha = 0.34f)
            )
        }

        drawPath(
            path = flapPath,
            brush = Brush.linearGradient(
                colors = listOf(topColor, midColor, tipColor),
                start = Offset(w - foldSize * 0.35f, foldSize * 0.35f),
                end = Offset(leftX, bottomY)
            )
        )

        drawLine(
            color = Color.White.copy(alpha = 0.55f),
            start = Offset(leftX, 0.6.dp.toPx()),
            end = Offset(w - 0.6.dp.toPx(), bottomY),
            strokeWidth = 1.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawPath(
            path = flapPath,
            color = Color.Black.copy(alpha = 0.14f),
            style = Stroke(width = 0.6.dp.toPx(), join = StrokeJoin.Round)
        )
    }
}
