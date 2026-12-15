package com.example.ui.screens.games

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.view.SoundEffectConstants
import androidx.compose.ui.platform.LocalView
import com.example.hub.XoGameState
import com.example.ui.theme.LocalFunkyColors

@Composable
fun XoGameBoard(
    state: XoGameState,
    mySeat: Int,
    onPlaceCell: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compactMode: Boolean = false,
    soundEnabled: Boolean = true
) {
    val funkyColors = LocalFunkyColors.current
    val view = LocalView.current
    val isMyTurn = mySeat >= 0 && !state.over && state.turn == mySeat
    val xColor = funkyColors.mango
    val oColor = if (funkyColors.isNeonLuxe) funkyColors.secondaryAccent else Color(0xFF38BDF8)
    val boardBorderColor by animateColorAsState(
        targetValue = if (isMyTurn) gameAccentColor("xo").copy(alpha = 0.55f) else funkyColors.line,
        animationSpec = tween(220),
        label = "xoBoardBorder"
    )

    val lineProgress = remember { Animatable(0f) }
    LaunchedEffect(state.line) {
        if (state.line.size >= 2) {
            lineProgress.snapTo(0f)
            lineProgress.animateTo(1f, tween(340))
        } else {
            lineProgress.snapTo(0f)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compactMode) 12.dp else 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = if (compactMode) 280.dp else 340.dp)
                .aspectRatio(1f),
            shape = RoundedCornerShape(if (compactMode) 20.dp else 28.dp),
            color = funkyColors.glassSurfaceColor(0.88f),
            border = BorderStroke(if (isMyTurn) 1.3.dp else 1.dp, boardBorderColor)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (compactMode) 12.dp else 18.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    for (row in 0 until 3) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (col in 0 until 3) {
                                val cellIdx = row * 3 + col
                                val cellVal = state.board.getOrNull(cellIdx)
                                val isWinningCell = state.line.contains(cellIdx)
                                val markScale by animateFloatAsState(
                                    targetValue = if (cellVal != null) 1f else 0.5f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    ),
                                    label = "xoMarkScale_$cellIdx"
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(
                                            when {
                                                isWinningCell && cellVal == 0 -> xColor.copy(alpha = 0.22f)
                                                isWinningCell && cellVal == 1 -> oColor.copy(alpha = 0.22f)
                                                else -> funkyColors.soft.copy(alpha = 0.72f)
                                            }
                                        )
                                        .border(
                                            width = if (isWinningCell) 1.5.dp else 0.8.dp,
                                            color = when {
                                                isWinningCell && cellVal == 0 -> xColor
                                                isWinningCell && cellVal == 1 -> oColor
                                                else -> funkyColors.line
                                            },
                                            shape = RoundedCornerShape(18.dp)
                                        )
                                        .clickable(enabled = isMyTurn && cellVal == null) {
                                            if (soundEnabled) {
                                                runCatching { view.playSoundEffect(SoundEffectConstants.CLICK) }
                                            }
                                            onPlaceCell(cellIdx)
                                        }
                                        .testTag("xo_cell_$cellIdx"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    when (cellVal) {
                                        0 -> Text(
                                            text = "X",
                                            fontSize = if (compactMode) 32.sp else 38.sp,
                                            fontWeight = FontWeight.Black,
                                            color = xColor,
                                            modifier = Modifier.graphicsLayer {
                                                scaleX = markScale
                                                scaleY = markScale
                                            }
                                        )
                                        1 -> Text(
                                            text = "O",
                                            fontSize = if (compactMode) 32.sp else 38.sp,
                                            fontWeight = FontWeight.Black,
                                            color = oColor,
                                            modifier = Modifier.graphicsLayer {
                                                scaleX = markScale
                                                scaleY = markScale
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.line.size >= 2 && lineProgress.value > 0f) {
                    val startCell = state.line.first()
                    val endCell = state.line.last()
                    val winnerSeat = state.winner
                    val strikeColor = if (winnerSeat == 1) oColor else xColor
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cellW = size.width / 3f
                        val cellH = size.height / 3f
                        val sx = (startCell % 3 + 0.5f) * cellW
                        val sy = (startCell / 3 + 0.5f) * cellH
                        val ex = (endCell % 3 + 0.5f) * cellW
                        val ey = (endCell / 3 + 0.5f) * cellH
                        val curX = sx + (ex - sx) * lineProgress.value
                        val curY = sy + (ey - sy) * lineProgress.value
                        drawLine(
                            color = strikeColor,
                            start = Offset(sx, sy),
                            end = Offset(curX, curY),
                            strokeWidth = 6.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }
    }
}
