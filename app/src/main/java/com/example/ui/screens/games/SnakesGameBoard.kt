package com.example.ui.screens.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.view.SoundEffectConstants
import androidx.compose.ui.platform.LocalView
import com.example.R
import com.example.hub.SnakesGameState
import com.example.ui.theme.LocalFunkyColors
import kotlin.math.abs

private val SNAKES_SEAT_COLORS = listOf(
    Color(0xFFBBEF1F),
    Color(0xFFFF0055),
    Color(0xFF38BDF8),
    Color(0xFFF59E0B)
)

@Composable
fun SnakesGameBoard(
    state: SnakesGameState,
    mySeat: Int,
    onRoll: () -> Unit,
    modifier: Modifier = Modifier,
    compactMode: Boolean = false,
    soundEnabled: Boolean = true
) {
    val funkyColors = LocalFunkyColors.current
    val view = LocalView.current
    val textMeasurer = rememberTextMeasurer()
    val isSpectator = mySeat < 0
    val isMyTurn = !isSpectator && !state.over && state.turn == mySeat
    val boardMaxWidth = if (compactMode) 316.dp else 360.dp

    // Smooth animated token positions per seat
    val animatedPositions = remember(state.n) {
        List(state.n.coerceAtLeast(4)) { Animatable(1f) }
    }
    var activeViaNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.pos, state.last) {
        val last = state.last
        if (last != null && last.seat in animatedPositions.indices) {
            val anim = animatedPositions[last.seat]
            val targetPos = state.pos.getOrNull(last.seat)?.toFloat() ?: last.to.toFloat()
            val intermediate = (last.from + last.dice).coerceIn(1, 100).toFloat()
            if (last.via != null && abs(intermediate - targetPos) > 0.5f) {
                anim.snapTo(last.from.toFloat().coerceIn(1f, 100f))
                anim.animateTo(intermediate, tween(340))
                activeViaNotice = last.via
                anim.animateTo(targetPos.coerceIn(1f, 100f), tween(460))
            } else {
                anim.animateTo(targetPos.coerceIn(1f, 100f), tween(420))
                activeViaNotice = last.via
            }
        }
        state.pos.forEachIndexed { idx, p ->
            if (idx in animatedPositions.indices && (last == null || last.seat != idx)) {
                animatedPositions[idx].animateTo(p.toFloat().coerceIn(1f, 100f), tween(300))
            }
        }
    }

    val ladderLabel = stringResource(R.string.games_snakes_ladder_boost)
    val snakeLabel = stringResource(R.string.games_snakes_snake_drop)
    val viaText = when {
        activeViaNotice.equals("ladder", ignoreCase = true) -> ladderLabel
        activeViaNotice.equals("snake", ignoreCase = true) -> snakeLabel
        else -> null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compactMode) 4.dp else 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compactMode) 6.dp else 10.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = boardMaxWidth)
                .aspectRatio(1f)
                .shadow(12.dp, RoundedCornerShape(if (compactMode) 18.dp else 24.dp), clip = false),
            shape = RoundedCornerShape(if (compactMode) 18.dp else 24.dp),
            color = Color(0xFF0A241E),
            border = BorderStroke(1.3.dp, Color(0xFF34D399).copy(alpha = 0.45f))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Image(
                    painter = painterResource(id = R.drawable.img_game_snakes),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.16f,
                    modifier = Modifier.fillMaxSize()
                )
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                ) {
                    val cellW = size.width / 10f
                    val cellH = size.height / 10f

                    for (sq in 1..100) {
                        val center = snakesSquareCenter(sq, cellW, cellH)
                        val topLeft = Offset(center.x - cellW / 2f, center.y - cellH / 2f)
                        val tileColor = when {
                            sq == 100 -> Color(0xFFFACC15).copy(alpha = 0.85f)
                            sq == 1 -> Color(0xFF38BDF8).copy(alpha = 0.78f)
                            sq % 4 == 0 -> Color(0xFF10B981).copy(alpha = 0.48f)
                            sq % 4 == 1 -> Color(0xFF065F46).copy(alpha = 0.56f)
                            sq % 4 == 2 -> Color(0xFFFEF3C7).copy(alpha = 0.78f)
                            else -> Color(0xFF0F766E).copy(alpha = 0.52f)
                        }
                        val numColor = when {
                            sq == 100 || sq == 1 -> Color(0xFF090D16)
                            sq % 4 == 2 -> Color(0xFF1E293B)
                            else -> Color.White.copy(alpha = 0.90f)
                        }
                        drawRoundRect(
                            color = tileColor,
                            topLeft = Offset(topLeft.x + 1.dp.toPx(), topLeft.y + 1.dp.toPx()),
                            size = Size(cellW - 2.dp.toPx(), cellH - 2.dp.toPx()),
                            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                        )
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.18f),
                            topLeft = Offset(topLeft.x + 1.dp.toPx(), topLeft.y + 1.dp.toPx()),
                            size = Size(cellW - 2.dp.toPx(), cellH - 2.dp.toPx()),
                            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                            style = Stroke(0.6.dp.toPx())
                        )
                        drawCellNumber(textMeasurer, sq, topLeft, cellW, numColor)
                    }

                    // Visual highlight for active ladder/snake jump
                    val last = state.last
                    if (last != null && last.via != null) {
                        val jumpFrom = (last.from + last.dice).coerceIn(1, 100)
                        val pStart = snakesSquareCenter(jumpFrom, cellW, cellH)
                        val pEnd = snakesSquareCenter(last.to.coerceIn(1, 100), cellW, cellH)
                        val isLadder = last.via.equals("ladder", ignoreCase = true)
                        val jumpColor = if (isLadder) Color(0xFF4ADE80) else Color(0xFFF87171)
                        val path = Path().apply {
                            moveTo(pStart.x, pStart.y)
                            quadraticTo(
                                (pStart.x + pEnd.x) / 2f + if (isLadder) 0f else 18.dp.toPx(),
                                (pStart.y + pEnd.y) / 2f,
                                pEnd.x,
                                pEnd.y
                            )
                        }
                        drawPath(
                            path = path,
                            color = jumpColor.copy(alpha = 0.30f),
                            style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawPath(
                            path = path,
                            color = jumpColor.copy(alpha = 0.90f),
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }

                    // Draw 3D glossy tokens
                    for (seat in 0 until state.n.coerceAtMost(animatedPositions.size)) {
                        val posVal = animatedPositions[seat].value.coerceIn(1f, 100f)
                        val sqLow = posVal.toInt().coerceIn(1, 100)
                        val sqHigh = (sqLow + 1).coerceIn(1, 100)
                        val frac = posVal - sqLow
                        val c1 = snakesSquareCenter(sqLow, cellW, cellH)
                        val c2 = snakesSquareCenter(sqHigh, cellW, cellH)
                        val cx = c1.x + (c2.x - c1.x) * frac + ((seat % 2) * 2 - 1) * (cellW * 0.14f)
                        val cy = c1.y + (c2.y - c1.y) * frac + ((seat / 2) * 2 - 1) * (cellH * 0.12f)
                        val tokenColor = SNAKES_SEAT_COLORS[seat % SNAKES_SEAT_COLORS.size]
                        val r = cellW * 0.24f
                        val center = Offset(cx, cy)
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.42f),
                            radius = r,
                            center = Offset(cx, cy + 1.8.dp.toPx())
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(Color.White.copy(alpha = 0.60f), tokenColor, Color.Black.copy(alpha = 0.28f)),
                                center = center - Offset(r * 0.25f, r * 0.25f),
                                radius = r * 1.4f
                            ),
                            radius = r,
                            center = center
                        )
                        drawCircle(
                            color = Color.White,
                            radius = r,
                            center = center,
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }
                }
            }
        }

        // Dice & Roll Action Row
        if (state.dice != null || !viaText.isNullOrBlank() || !isSpectator) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = boardMaxWidth),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.dice?.let { d ->
                        GameDieFace(
                            value = d,
                            accent = gameAccentColor("snakes"),
                            size = if (compactMode) 40.dp else 46.dp
                        )
                    }
                    if (!viaText.isNullOrBlank()) {
                        Text(
                            text = viaText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.inkAccent
                        )
                    }
                }

                if (!isSpectator) {
                    Button(
                        onClick = {
                            if (soundEnabled) {
                                runCatching { view.playSoundEffect(SoundEffectConstants.CLICK) }
                            }
                            onRoll()
                        },
                        enabled = isMyTurn,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = funkyColors.mango,
                            contentColor = funkyColors.onMango,
                            disabledContainerColor = funkyColors.soft,
                            disabledContentColor = funkyColors.mute
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("snakes_roll_button")
                    ) {
                        Text(
                            text = stringResource(R.string.games_roll_dice),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}

private fun snakesSquareCenter(square: Int, cellW: Float, cellH: Float): Offset {
    val zeroBased = (square - 1).coerceIn(0, 99)
    val rowFromBottom = zeroBased / 10
    val colInRow = zeroBased % 10
    val visualCol = if (rowFromBottom % 2 == 0) colInRow else (9 - colInRow)
    val visualRow = 9 - rowFromBottom
    return Offset(
        x = (visualCol + 0.5f) * cellW,
        y = (visualRow + 0.5f) * cellH
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCellNumber(
    measurer: TextMeasurer,
    num: Int,
    topLeft: Offset,
    cellW: Float,
    color: Color
) {
    val result = measurer.measure(
        text = num.toString(),
        style = TextStyle(
            color = color.copy(alpha = 0.90f),
            fontSize = if (cellW < 80f) 7.5.sp else 9.sp,
            fontWeight = FontWeight.Bold
        )
    )
    drawText(
        textLayoutResult = result,
        topLeft = Offset(topLeft.x + 3.dp.toPx(), topLeft.y + 2.dp.toPx())
    )
}
