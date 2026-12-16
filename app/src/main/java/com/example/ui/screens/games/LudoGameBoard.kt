package com.example.ui.screens.games

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.view.SoundEffectConstants
import androidx.compose.ui.platform.LocalView
import com.example.R
import com.example.hub.LudoGameState
import com.example.ui.theme.LocalFunkyColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// 4 Classic Ludo colors mapped to server color indices 0..3
private val LUDO_COLORS = listOf(
    Color(0xFFEF4444), // 0: Red (bottom-left)
    Color(0xFF22C55E), // 1: Green (top-left)
    Color(0xFFFACC15), // 2: Yellow (top-right)
    Color(0xFF3B82F6)  // 3: Blue (bottom-right)
)

// 52 outer track coordinates (row, col) in a 15x15 Ludo grid, starting at Red's start (13, 6) moving clockwise
private val LUDO_TRACK_52: List<Pair<Int, Int>> = listOf(
    // Red arm up (col 6: rows 13..9)
    13 to 6, 12 to 6, 11 to 6, 10 to 6, 9 to 6,
    // Left arm top-side leftwards (row 8: cols 5..0)
    8 to 5, 8 to 4, 8 to 3, 8 to 2, 8 to 1, 8 to 0,
    // Left turn up
    7 to 0, 6 to 0,
    // Green start (6, 1) moving rightwards (row 6: cols 1..5)
    6 to 1, 6 to 2, 6 to 3, 6 to 4, 6 to 5,
    // Top arm up (col 6: rows 5..0)
    5 to 6, 4 to 6, 3 to 6, 2 to 6, 1 to 6, 0 to 6,
    // Top turn right
    0 to 7, 0 to 8,
    // Yellow start (1, 8) moving down (col 8: rows 1..5)
    1 to 8, 2 to 8, 3 to 8, 4 to 8, 5 to 8,
    // Right arm rightwards (row 6: cols 9..14)
    6 to 9, 6 to 10, 6 to 11, 6 to 12, 6 to 13, 6 to 14,
    // Right turn down
    7 to 14, 8 to 14,
    // Blue start (8, 13) moving left (row 8: cols 13..9)
    8 to 13, 8 to 12, 8 to 11, 8 to 10, 8 to 9,
    // Bottom arm down (col 8: rows 9..14)
    9 to 8, 10 to 8, 11 to 8, 12 to 8, 13 to 8, 14 to 8,
    // Bottom turn left
    14 to 7, 14 to 6
)

private val LUDO_SAFE_INDICES = setOf(0, 8, 13, 21, 26, 34, 39, 47)

@Composable
fun LudoGameBoard(
    state: LudoGameState,
    mySeat: Int,
    onRoll: () -> Unit,
    onMoveToken: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compactMode: Boolean = false,
    soundEnabled: Boolean = true
) {
    val funkyColors = LocalFunkyColors.current
    val view = LocalView.current
    val isSpectator = mySeat < 0
    val isMyTurn = !isSpectator && !state.over && state.turn == mySeat
    val canRoll = isMyTurn && state.phase == "roll"
    val canMove = isMyTurn && state.phase == "move"

    val pulseTransition = rememberInfiniteTransition(label = "ludoPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "ludoTokenPulse"
    )

    // Store rendered centers of my tokens for accurate tap hit-testing
    val myTokenCenters = remember { mutableStateMapOf<Int, Offset>() }
    val boardMaxWidth = if (compactMode) 316.dp else 360.dp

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
            color = Color(0xFF0E1826),
            border = BorderStroke(1.3.dp, Color(0xFFFDE68A).copy(alpha = 0.42f))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Image(
                    painter = painterResource(id = R.drawable.img_game_ludo),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.14f,
                    modifier = Modifier.fillMaxSize()
                )
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                        .pointerInput(canMove, state.legal, state.tokens) {
                            detectTapGestures { tap ->
                                if (!canMove) return@detectTapGestures
                                val cellSize = size.width / 15f
                                var bestToken: Int? = null
                                var bestDist = cellSize * 1.15f
                                for (tokenIdx in state.legal) {
                                    val center = myTokenCenters[tokenIdx] ?: continue
                                    val d = hypot(tap.x - center.x, tap.y - center.y)
                                    if (d < bestDist) {
                                        bestDist = d
                                        bestToken = tokenIdx
                                    }
                                }
                                bestToken?.let {
                                    if (soundEnabled) {
                                        runCatching { view.playSoundEffect(SoundEffectConstants.CLICK) }
                                    }
                                    onMoveToken(it)
                                }
                            }
                        }
                        .testTag("ludo_board_canvas")
                ) {
                    val cell = size.width / 15f

                    // Draw 4 home yards (6x6 corners)
                    drawYard(0, 9, LUDO_COLORS[0], cell, Color(0xFFF8FAFC)) // Bottom-left Red
                    drawYard(0, 0, LUDO_COLORS[1], cell, Color(0xFFF8FAFC)) // Top-left Green
                    drawYard(9, 0, LUDO_COLORS[2], cell, Color(0xFFF8FAFC)) // Top-right Yellow
                    drawYard(9, 9, LUDO_COLORS[3], cell, Color(0xFFF8FAFC)) // Bottom-right Blue

                    // Draw 52 outer track cells
                    LUDO_TRACK_52.forEachIndexed { idx, (r, c) ->
                        val startColorIdx = when (idx) {
                            0 -> 0
                            13 -> 1
                            26 -> 2
                            39 -> 3
                            else -> null
                        }
                        val fillColor = when {
                            startColorIdx != null -> LUDO_COLORS[startColorIdx].copy(alpha = 0.88f)
                            LUDO_SAFE_INDICES.contains(idx) -> Color(0xFFE2E8F0).copy(alpha = 0.94f)
                            else -> Color(0xFFF8FAFC).copy(alpha = 0.90f)
                        }
                        drawRect(
                            color = fillColor,
                            topLeft = Offset(c * cell, r * cell),
                            size = Size(cell, cell)
                        )
                        drawRect(
                            color = Color(0xFF334155).copy(alpha = 0.35f),
                            topLeft = Offset(c * cell, r * cell),
                            size = Size(cell, cell),
                            style = Stroke(width = 0.8.dp.toPx())
                        )
                        if (LUDO_SAFE_INDICES.contains(idx)) {
                            drawStarEmblem(
                                center = Offset((c + 0.5f) * cell, (r + 0.5f) * cell),
                                outerRadius = cell * 0.28f,
                                color = if (startColorIdx != null) Color.White.copy(alpha = 0.92f) else Color(0xFF64748B).copy(alpha = 0.70f)
                            )
                        }
                    }

                    // Draw 4 home columns (steps 52..56)
                    for (colorIdx in 0..3) {
                        val cColor = LUDO_COLORS[colorIdx].copy(alpha = 0.84f)
                        for (step in 52..56) {
                            val (r, c) = ludoHomeColumnCoord(colorIdx, step)
                            drawRect(color = cColor, topLeft = Offset(c * cell, r * cell), size = Size(cell, cell))
                            drawRect(
                                color = Color.White.copy(alpha = 0.45f),
                                topLeft = Offset(c * cell, r * cell),
                                size = Size(cell, cell),
                                style = Stroke(0.8.dp.toPx())
                            )
                        }
                    }

                    // Center home finish triangles (cols 6..8, rows 6..8) + golden crown core
                    val cx = 7.5f * cell
                    val cy = 7.5f * cell
                    val left = 6f * cell
                    val right = 9f * cell
                    val top = 6f * cell
                    val bottom = 9f * cell
                    val pRed = Path().apply { moveTo(left, bottom); lineTo(right, bottom); lineTo(cx, cy); close() }
                    val pGreen = Path().apply { moveTo(left, top); lineTo(left, bottom); lineTo(cx, cy); close() }
                    val pYellow = Path().apply { moveTo(left, top); lineTo(right, top); lineTo(cx, cy); close() }
                    val pBlue = Path().apply { moveTo(right, top); lineTo(right, bottom); lineTo(cx, cy); close() }
                    drawPath(pRed, LUDO_COLORS[0].copy(alpha = 0.92f))
                    drawPath(pGreen, LUDO_COLORS[1].copy(alpha = 0.92f))
                    drawPath(pYellow, LUDO_COLORS[2].copy(alpha = 0.92f))
                    drawPath(pBlue, LUDO_COLORS[3].copy(alpha = 0.92f))
                    listOf(pRed, pGreen, pYellow, pBlue).forEach { p ->
                        drawPath(p, Color.White.copy(alpha = 0.55f), style = Stroke(1.dp.toPx()))
                    }
                    drawCircle(
                        brush = Brush.radialGradient(listOf(Color(0xFFFEF08A), Color(0xFFF59E0B))),
                        radius = cell * 0.44f,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = Color.White,
                        radius = cell * 0.44f,
                        center = Offset(cx, cy),
                        style = Stroke(1.3.dp.toPx())
                    )
                    drawStarEmblem(center = Offset(cx, cy), outerRadius = cell * 0.25f, color = Color(0xFF78350F))

                    // Group tokens sharing same cell so overlapping tokens offset cleanly
                    val renderedCoords = mutableListOf<Triple<Int, Int, Offset>>() // seat, tokenIdx, center
                    for (seat in 0 until state.n.coerceAtMost(state.tokens.size)) {
                        val seatColorIdx = state.colors.getOrElse(seat) { seat }.coerceIn(0, 3)
                        val seatTokens = state.tokens[seat]
                        seatTokens.forEachIndexed { tIdx, step ->
                            val baseCenter = ludoTokenBaseCoord(seatColorIdx, tIdx, step, cell)
                            renderedCoords.add(Triple(seat, tIdx, baseCenter))
                        }
                    }

                    myTokenCenters.clear()
                    val cellGroups = renderedCoords.groupBy { "${(it.third.x / (cell * 0.4f)).toInt()}_${(it.third.y / (cell * 0.4f)).toInt()}" }
                    cellGroups.values.forEach { group ->
                        group.forEachIndexed { offsetIdx, (seat, tIdx, rawCenter) ->
                            val spread = if (group.size > 1) {
                                val angle = offsetIdx * (2.0 * Math.PI / group.size)
                                Offset(
                                    (kotlin.math.cos(angle) * cell * 0.16f).toFloat(),
                                    (kotlin.math.sin(angle) * cell * 0.16f).toFloat()
                                )
                            } else Offset.Zero
                            val pos = rawCenter + spread
                            if (seat == mySeat) {
                                myTokenCenters[tIdx] = pos
                            }
                            val seatColorIdx = state.colors.getOrElse(seat) { seat }.coerceIn(0, 3)
                            val tColor = LUDO_COLORS[seatColorIdx]
                            val isLegal = canMove && seat == mySeat && state.legal.contains(tIdx)
                            val r = cell * 0.35f * if (isLegal) pulseScale else 1f

                            if (isLegal) {
                                drawCircle(
                                    color = Color(0xFFFEF08A).copy(alpha = 0.65f),
                                    radius = r + 3.5.dp.toPx(),
                                    center = pos
                                )
                            }
                            drawCircle(color = Color.Black.copy(alpha = 0.36f), radius = r, center = pos + Offset(0f, 1.8.dp.toPx()))
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(Color.White.copy(alpha = 0.65f), tColor, Color.Black.copy(alpha = 0.25f)),
                                    center = pos - Offset(r * 0.28f, r * 0.28f),
                                    radius = r * 1.45f
                                ),
                                radius = r,
                                center = pos
                            )
                            drawCircle(
                                color = if (isLegal) Color.White else Color.White.copy(alpha = 0.90f),
                                radius = r,
                                center = pos,
                                style = Stroke(width = if (isLegal) 2.2.dp.toPx() else 1.4.dp.toPx())
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.48f),
                                radius = r * 0.46f,
                                center = pos,
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                    }
                }
            }
        }

        // Dice + Roll / Move hint bar
        if (state.dice != null || !isSpectator) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = boardMaxWidth),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    state.dice?.let { d ->
                        GameDieFace(
                            value = d,
                            accent = gameAccentColor("ludo"),
                            size = if (compactMode) 40.dp else 46.dp
                        )
                    }
                    if (canMove) {
                        Text(
                            text = stringResource(R.string.games_tap_token_move),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = funkyColors.inkAccent
                        )
                    }
                }

                if (!isSpectator && (canRoll || !isMyTurn)) {
                    Button(
                        onClick = {
                            if (soundEnabled) {
                                runCatching { view.playSoundEffect(SoundEffectConstants.CLICK) }
                            }
                            onRoll()
                        },
                        enabled = canRoll,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = funkyColors.mango,
                            contentColor = funkyColors.onMango,
                            disabledContainerColor = funkyColors.soft,
                            disabledContentColor = funkyColors.mute
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("ludo_roll_button")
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

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawYard(
    colStart: Int,
    rowStart: Int,
    color: Color,
    cell: Float,
    innerSurface: Color
) {
    val left = colStart * cell
    val top = rowStart * cell
    val size6 = 6f * cell
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(color.copy(alpha = 0.94f), color.copy(alpha = 0.78f)),
            start = Offset(left, top),
            end = Offset(left + size6, top + size6)
        ),
        topLeft = Offset(left, top),
        size = Size(size6, size6),
        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.25f),
        topLeft = Offset(left, top),
        size = Size(size6, size6),
        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
        style = Stroke(1.2.dp.toPx())
    )
    drawRoundRect(
        color = innerSurface.copy(alpha = 0.96f),
        topLeft = Offset(left + cell * 0.85f, top + cell * 0.85f),
        size = Size(cell * 4.3f, cell * 4.3f),
        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
    )
    val spots = listOf(2.0f to 2.0f, 4.0f to 2.0f, 2.0f to 4.0f, 4.0f to 4.0f)
    spots.forEach { (dc, dr) ->
        val spotCenter = Offset(left + dc * cell, top + dr * cell)
        drawCircle(
            color = color.copy(alpha = 0.22f),
            radius = cell * 0.48f,
            center = spotCenter
        )
        drawCircle(
            color = color.copy(alpha = 0.55f),
            radius = cell * 0.48f,
            center = spotCenter,
            style = Stroke(1.2.dp.toPx())
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStarEmblem(
    center: Offset,
    outerRadius: Float,
    color: Color
) {
    val innerRadius = outerRadius * 0.44f
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outerRadius else innerRadius
        val angle = -PI / 2.0 + i * (PI / 5.0)
        val x = center.x + (cos(angle) * r).toFloat()
        val y = center.y + (sin(angle) * r).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path = path, color = color)
}

private fun ludoHomeColumnCoord(colorIdx: Int, step: Int): Pair<Int, Int> {
    val k = (step - 52).coerceIn(0, 4) // 0..4
    return when (colorIdx) {
        0 -> (13 - k) to 7 // Red up col 7
        1 -> 7 to (1 + k)  // Green right row 7
        2 -> (1 + k) to 7  // Yellow down col 7
        else -> 7 to (13 - k) // Blue left row 7
    }
}

private fun ludoTokenBaseCoord(colorIdx: Int, tokenIdx: Int, step: Int, cell: Float): Offset {
    if (step < 0) {
        // Base yard spots
        val (colStart, rowStart) = when (colorIdx) {
            0 -> 0 to 9
            1 -> 0 to 0
            2 -> 9 to 0
            else -> 9 to 9
        }
        val spots = listOf(2.0f to 2.0f, 4.0f to 2.0f, 2.0f to 4.0f, 4.0f to 4.0f)
        val (dc, dr) = spots[tokenIdx.coerceIn(0, 3)]
        return Offset((colStart + dc) * cell, (rowStart + dr) * cell)
    }
    if (step in 0..51) {
        val trackCell = (colorIdx * 13 + step) % 52
        val (r, c) = LUDO_TRACK_52[trackCell]
        return Offset((c + 0.5f) * cell, (r + 0.5f) * cell)
    }
    if (step in 52..56) {
        val (r, c) = ludoHomeColumnCoord(colorIdx, step)
        return Offset((c + 0.5f) * cell, (r + 0.5f) * cell)
    }
    // 57 = finished inside center triangle
    return when (colorIdx) {
        0 -> Offset(7.5f * cell, 8.25f * cell)
        1 -> Offset(6.75f * cell, 7.5f * cell)
        2 -> Offset(7.5f * cell, 6.75f * cell)
        else -> Offset(8.25f * cell, 7.5f * cell)
    }
}
