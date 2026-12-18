package com.example.ui.screens.voiceroom

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.PresenceAvatar
import kotlin.math.cos
import kotlin.math.sin

@Immutable
private data class StarPoint(
    val xFrac: Float,
    val yFrac: Float,
    val radiusDp: Float,
    val baseAlpha: Float,
    val twinkles: Boolean,
    val tint: Color
)

/**
 * High-fidelity Yeetalk Starry Night pine-forest + Milky Way backdrop.
 * Matches the atmospheric midnight twilight gradient, soft diagonal Milky Way nebula veil,
 * twinkling starfield, pine ridge silhouette, and moonlit foreground hills.
 */
@Composable
fun YeetalkStarryNightBackdrop(
    modifier: Modifier = Modifier
) {
    val stars = remember {
        val list = ArrayList<StarPoint>(120)
        var seed = 48151623L
        fun nextFloat(): Float {
            seed = (seed * 6364136223846793005L + 1442695040888963407L)
            val v = ((seed ushr 16) and 0xFFFFL).toFloat() / 65535f
            return v
        }
        val tints = listOf(
            Color.White,
            Color(0xFFDCEBFF),
            Color(0xFFFFF4D6),
            Color(0xFFBAE6FD)
        )
        repeat(118) { idx ->
            val x = nextFloat()
            val y = nextFloat() * 0.72f
            val r = 0.65f + nextFloat() * 1.35f
            val a = 0.30f + nextFloat() * 0.65f
            val twinkles = idx % 7 == 0
            val tint = tints[idx % tints.size]
            list.add(StarPoint(x, y, r, a, twinkles, tint))
        }
        list.toList()
    }

    val infiniteTransition = rememberInfiniteTransition(label = "yeetalkStarrySky")
    val twinkle by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "starTwinkle"
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("yeetalk_starry_night_backdrop")
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // 1. Midnight indigo -> twilight blue vertical sky gradient
        drawRect(
            brush = Brush.verticalGradient(
                0.00f to Color(0xFF060B18),
                0.28f to Color(0xFF0C1732),
                0.58f to Color(0xFF17274C),
                0.76f to Color(0xFF1F3058),
                1.00f to Color(0xFF090F1E)
            )
        )

        // 2. Soft Milky Way diagonal nebula band from top-right to lower-center-left
        val nebulaSteps = listOf(
            Triple(Offset(w * 0.74f, h * 0.22f), w * 0.56f, 0.14f),
            Triple(Offset(w * 0.60f, h * 0.37f), w * 0.58f, 0.20f),
            Triple(Offset(w * 0.50f, h * 0.50f), w * 0.62f, 0.24f),
            Triple(Offset(w * 0.42f, h * 0.63f), w * 0.58f, 0.22f),
            Triple(Offset(w * 0.34f, h * 0.72f), w * 0.46f, 0.14f)
        )
        nebulaSteps.forEach { (center, radius, alpha) ->
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF6B85BA).copy(alpha = alpha),
                        Color(0xFF395082).copy(alpha = alpha * 0.52f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                ),
                center = center,
                radius = radius
            )
        }

        // Subtle warm dust core inside Milky Way
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF93A8D6).copy(alpha = 0.18f),
                    Color.Transparent
                ),
                center = Offset(w * 0.48f, h * 0.56f),
                radius = w * 0.28f
            ),
            center = Offset(w * 0.48f, h * 0.56f),
            radius = w * 0.28f
        )

        // 3. Starfield + subtle shooting star top-right
        stars.forEach { s ->
            val a = if (s.twinkles) (s.baseAlpha * twinkle).coerceIn(0.15f, 1f) else s.baseAlpha
            val cx = s.xFrac * w
            val cy = s.yFrac * h
            val rPx = s.radiusDp.dp.toPx()
            drawCircle(
                color = s.tint.copy(alpha = a),
                radius = rPx,
                center = Offset(cx, cy)
            )
            if (rPx > 1.6f.dp.toPx()) {
                drawCircle(
                    color = s.tint.copy(alpha = a * 0.26f),
                    radius = rPx * 2.4f,
                    center = Offset(cx, cy)
                )
            }
        }

        // Subtle shooting star streak top-right (matching reference)
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.42f),
                    Color.White.copy(alpha = 0.0f)
                ),
                start = Offset(w * 0.99f, h * 0.185f),
                end = Offset(w * 0.80f, h * 0.245f)
            ),
            start = Offset(w * 0.99f, h * 0.185f),
            end = Offset(w * 0.80f, h * 0.245f),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round
        )

        // 4. Distant dark ridge behind pines
        val farRidge = Path().apply {
            moveTo(0f, h * 0.72f)
            quadraticTo(w * 0.22f, h * 0.67f, w * 0.48f, h * 0.73f)
            quadraticTo(w * 0.76f, h * 0.76f, w, h * 0.69f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(farRidge, color = Color(0xFF0A1123).copy(alpha = 0.85f))

        // 5. Pine treeline silhouettes framing horizon & edges
        val pineColorFar = Color(0xFF070D1C)
        val pineColorNear = Color(0xFF040813)

        // Center-distant mini pines along horizon
        val horizonBaseY = h * 0.765f
        val midTrees = 18
        for (i in 0..midTrees) {
            val tx = (i.toFloat() / midTrees) * w
            val dip = sin(i * 0.42f) * h * 0.014f
            val treeH = h * (0.045f + 0.025f * ((i * 7) % 5) / 4f)
            drawPineSilhouette(
                apex = Offset(tx, horizonBaseY - treeH - dip),
                baseY = h * 0.82f,
                halfWidth = w * 0.038f,
                color = pineColorFar
            )
        }

        // Tall foreground left & right framing pines (exact Yeetalk composition)
        val leftPines = listOf(
            Triple(0.02f, 0.23f, 0.075f),
            Triple(0.08f, 0.19f, 0.062f),
            Triple(0.15f, 0.145f, 0.055f),
            Triple(0.22f, 0.11f, 0.048f),
            Triple(0.28f, 0.085f, 0.040f)
        )
        val rightPines = listOf(
            Triple(0.98f, 0.24f, 0.078f),
            Triple(0.91f, 0.20f, 0.064f),
            Triple(0.84f, 0.15f, 0.056f),
            Triple(0.77f, 0.11f, 0.046f),
            Triple(0.71f, 0.082f, 0.040f)
        )
        (leftPines + rightPines).forEach { (xFrac, heightFrac, widthFrac) ->
            val baseY = h * 0.79f
            drawPineSilhouette(
                apex = Offset(w * xFrac, baseY - h * heightFrac),
                baseY = baseY + h * 0.04f,
                halfWidth = w * widthFrac,
                color = pineColorNear
            )
        }

        // 6. Moonlit snowy/misty hillside floor
        val valleyHill = Path().apply {
            moveTo(0f, h * 0.79f)
            quadraticTo(w * 0.30f, h * 0.76f, w * 0.62f, h * 0.80f)
            quadraticTo(w * 0.84f, h * 0.82f, w, h * 0.77f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(
            path = valleyHill,
            brush = Brush.verticalGradient(
                0f to Color(0xFF28355E),
                0.45f to Color(0xFF1A2546),
                1f to Color(0xFF0A1021)
            )
        )

        // Foreground darker slope & soft grass silhouette along bottom
        val frontSlope = Path().apply {
            moveTo(0f, h * 0.855f)
            quadraticTo(w * 0.45f, h * 0.89f, w, h * 0.835f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(
            path = frontSlope,
            brush = Brush.verticalGradient(
                0f to Color(0xFF121A34),
                0.5f to Color(0xFF0A1022),
                1f to Color(0xFF060A15)
            )
        )

        // Crisp dark grass blades across bottom horizon edge
        val grassBaseY = h * 0.995f
        val bladeCount = 34
        for (i in 0 until bladeCount) {
            val bx = (i.toFloat() / bladeCount) * w
            val lean = cos(i * 0.9f) * w * 0.022f
            val tipY = h * (0.875f + 0.045f * ((i * 5) % 4) / 3f)
            val blade = Path().apply {
                moveTo(bx - 3.dp.toPx(), grassBaseY)
                quadraticTo(bx + lean * 0.5f, (grassBaseY + tipY) * 0.5f, bx + lean, tipY)
                quadraticTo(bx + lean * 0.45f + 2.dp.toPx(), (grassBaseY + tipY) * 0.52f, bx + 4.dp.toPx(), grassBaseY)
                close()
            }
            drawPath(blade, color = Color(0xFF050812).copy(alpha = 0.86f))
        }
    }
}

private fun DrawScope.drawPineSilhouette(
    apex: Offset,
    baseY: Float,
    halfWidth: Float,
    color: Color
) {
    val totalH = (baseY - apex.y).coerceAtLeast(10f)
    val tiers = 4
    val treePath = Path().apply {
        moveTo(apex.x, apex.y)
        for (t in 1..tiers) {
            val frac = t.toFloat() / tiers
            val yTier = apex.y + totalH * frac
            val wTier = halfWidth * (0.28f + 0.72f * frac)
            lineTo(apex.x + wTier, yTier)
            if (t < tiers) {
                lineTo(apex.x + wTier * 0.42f, yTier - totalH * 0.04f)
            }
        }
        lineTo(apex.x - halfWidth, baseY)
        for (t in tiers - 1 downTo 1) {
            val frac = t.toFloat() / tiers
            val yTier = apex.y + totalH * frac
            val wTier = halfWidth * (0.28f + 0.72f * frac)
            lineTo(apex.x - wTier * 0.42f, yTier - totalH * 0.04f)
            lineTo(apex.x - wTier, yTier)
        }
        close()
    }
    drawPath(path = treePath, color = color)
}

/**
 * Golden translucent room announcement ribbon (matching Yeetalk broadcast/milestone banner).
 * Only rendered when a real gift/milestone/system announcement is active.
 */
@Composable
fun YeetalkAnnouncementBanner(
    visible: Boolean,
    leadName: String,
    leadAvatarUrl: String?,
    leadCountryCode: String?,
    messageBody: String,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible && messageBody.isNotBlank(),
        enter = fadeIn(tween(240)),
        exit = fadeOut(tween(240)),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .testTag("yeetalk_announcement_banner"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xCC5C4212),
                                Color(0xD98B681E),
                                Color(0xCC5C4212)
                            )
                        )
                    )
                    .border(
                        width = 1.1.dp,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFFFDE68A).copy(alpha = 0.70f),
                                Color(0xFFFACC15),
                                Color(0xFFFDE68A).copy(alpha = 0.70f)
                            )
                        ),
                        shape = RoundedCornerShape(22.dp)
                    )
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PresenceAvatar(
                    avatarUrl = leadAvatarUrl,
                    size = 30.dp,
                    isOnline = true,
                    countryCode = leadCountryCode?.ifBlank { null },
                    showFlagBadge = !leadCountryCode.isNullOrBlank(),
                    enableFrameAnimation = false
                )
                Text(
                    text = buildAnnotatedString {
                        if (leadName.isNotBlank()) {
                            withStyle(SpanStyle(color = Color(0xFFFDE047), fontWeight = FontWeight.ExtraBold)) {
                                append(leadName)
                                append(" ")
                            }
                        }
                        withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)) {
                            append(messageBody)
                        }
                    },
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Floating bottom-right "Return" pill rendered in Yeetalk Clear-Screen mode so the user can
 * restore full Voice Room HUD controls in one tap.
 */
@Composable
fun YeetalkClearScreenOverlay(
    onRestoreHud: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(end = 16.dp, bottom = 18.dp),
        contentAlignment = Alignment.BottomEnd
    ) {
        Surface(
            onClick = onRestoreHud,
            shape = RoundedCornerShape(24.dp),
            color = Color(0xAD0D1528),
            border = BorderStroke(0.9.dp, Color.White.copy(alpha = 0.22f)),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("room_clear_screen_return_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                YeetalkReturnStageGlyph(
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.room_clear_screen_return),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

/**
 * Rounded-document with enter-arrow glyph matching Yeetalk's "Return" & minimized-stage button.
 */
@Composable
fun YeetalkReturnStageGlyph(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Outer rounded doc
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.14f, h * 0.12f),
            size = Size(w * 0.72f, h * 0.76f),
            cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
            style = stroke
        )
        // Two text lines
        drawLine(
            color = tint,
            start = Offset(w * 0.30f, h * 0.34f),
            end = Offset(w * 0.68f, h * 0.34f),
            strokeWidth = w * 0.10f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.30f, h * 0.52f),
            end = Offset(w * 0.56f, h * 0.52f),
            strokeWidth = w * 0.10f,
            cap = StrokeCap.Round
        )
        // Return arrow bottom-right
        drawLine(
            color = tint,
            start = Offset(w * 0.52f, h * 0.72f),
            end = Offset(w * 0.86f, h * 0.72f),
            strokeWidth = w * 0.10f,
            cap = StrokeCap.Round
        )
        val tip = Path().apply {
            moveTo(w * 0.66f, h * 0.60f)
            lineTo(w * 0.50f, h * 0.72f)
            lineTo(w * 0.66f, h * 0.84f)
        }
        drawPath(path = tip, color = tint, style = stroke)
    }
}
