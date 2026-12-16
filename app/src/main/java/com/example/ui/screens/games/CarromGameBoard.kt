package com.example.ui.screens.games

import android.media.AudioManager
import android.view.SoundEffectConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.hub.CarromCoin
import com.example.hub.CarromGameState
import com.example.hub.HubPlayer
import com.example.ui.theme.LocalFunkyColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private data class CarromBodyPos(
    val id: Int,
    val color: Int, // 0 white, 1 black, 2 queen, 3 striker
    val x: Float,
    val y: Float
)

private data class PocketBurst(
    val pocketIdx: Int,
    val color: Color,
    val startMs: Long
)

@Composable
fun CarromGameBoard(
    state: CarromGameState,
    mySeat: Int,
    players: List<HubPlayer>,
    blockedFeedbackTrigger: Int,
    onShoot: (x: Float, angle: Float, power: Float) -> Unit,
    modifier: Modifier = Modifier,
    compactMode: Boolean = false,
    soundEnabled: Boolean = true
) {
    val context = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val funkyColors = LocalFunkyColors.current

    val effectiveViewSeat = if (mySeat in 0..1) mySeat else 0
    val rotate180 = effectiveViewSeat == 1
    fun toViewX(boardX: Float): Float = if (rotate180) 1000f - boardX else boardX
    fun toViewY(boardY: Float): Float = if (rotate180) 1000f - boardY else boardY
    fun toBoardX(viewX: Float): Float = if (rotate180) 1000f - viewX else viewX

    val myBaselineBoardY = state.cfg.baseY.getOrElse(effectiveViewSeat) { if (effectiveViewSeat == 1) 135f else 865f }
    val myBaselineViewY = toViewY(myBaselineBoardY) // Always near bottom (~865)
    val oppViewSeat = 1 - effectiveViewSeat
    val oppBaselineViewY = toViewY(state.cfg.baseY.getOrElse(oppViewSeat) { if (effectiveViewSeat == 1) 865f else 135f })

    val viewXMin = if (rotate180) 1000f - state.cfg.xMax else state.cfg.xMin
    val viewXMax = if (rotate180) 1000f - state.cfg.xMin else state.cfg.xMax

    // Keep track of pre-shot coins and last replayed shotNo
    var lastReplayedShotNo by remember { mutableIntStateOf(state.last?.shotNo ?: state.shotNo) }
    var isReplaying by remember { mutableStateOf(false) }
    var preShotCoins by remember { mutableStateOf(state.coins) }
    var replayBodies by remember { mutableStateOf<Map<Int, CarromBodyPos>?>(null) }
    val activeBursts = remember { mutableStateListOf<PocketBurst>() }

    // Event banner message queue
    var activeEventToast by remember { mutableStateOf<String?>(null) }

    // Blocked message banner
    LaunchedEffect(blockedFeedbackTrigger) {
        if (blockedFeedbackTrigger > 0) {
            activeEventToast = context.getString(R.string.carrom_blocked_move)
            delay(2200L)
            activeEventToast = null
        }
    }

    // Event toast helper from last.events
    fun mapCarromEventText(ev: String): String? = when (ev) {
        "foul" -> context.getString(R.string.carrom_event_foul)
        "coin_returned" -> context.getString(R.string.carrom_event_coin_returned)
        "queen_pending" -> context.getString(R.string.carrom_event_queen_pending)
        "queen_covered" -> context.getString(R.string.carrom_event_queen_covered)
        "queen_returned" -> context.getString(R.string.carrom_event_queen_returned)
        "last_coin_returned" -> context.getString(R.string.carrom_event_last_coin_returned)
        else -> null
    }

    // Replay server frames whenever state.last.shotNo advances
    LaunchedEffect(state.last?.shotNo) {
        val last = state.last
        if (last == null || last.shotNo <= lastReplayedShotNo || last.frames.isEmpty()) {
            preShotCoins = state.coins
            isReplaying = false
            replayBodies = null
            return@LaunchedEffect
        }

        lastReplayedShotNo = last.shotNo
        isReplaying = true

        // Build per-body initial positions from preShotCoins + striker at (last.x, last.sy)
        val startMap = mutableMapOf<Int, CarromBodyPos>()
        preShotCoins.forEach { c ->
            startMap[c.id] = CarromBodyPos(c.id, c.color, c.x, c.y)
        }
        startMap[19] = CarromBodyPos(19, 3, last.x, last.sy)

        // Build ordered timeline of keyframes: frame 0 = startMap, then sorted server frames
        val sortedFrames = last.frames.sortedBy { it.f }
        val maxFrame = (sortedFrames.lastOrNull()?.f ?: 1).coerceAtLeast(1)
        val frameHz = state.cfg.frameHz.coerceAtLeast(15)
        val msPerFrame = 1000.0 / frameHz.toDouble()

        // Precompute full snapshot at every keyframe step so linear interpolation is rock-solid
        val runningState = startMap.toMutableMap()
        val keyframeSnapshots = ArrayList<Pair<Int, Map<Int, CarromBodyPos>>>(sortedFrames.size + 1)
        keyframeSnapshots.add(0 to runningState.toMap())
        sortedFrames.forEach { fr ->
            fr.bodies.forEach { (id, x, y) ->
                if (x < 0f || y < 0f) {
                    runningState.remove(id)
                } else {
                    val color = when {
                        id == 19 -> 3
                        id == 18 -> 2
                        id in 9..17 -> 1
                        else -> 0
                    }
                    runningState[id] = CarromBodyPos(id, color, x, y)
                }
            }
            keyframeSnapshots.add(fr.f to runningState.toMap())
        }

        val triggeredPocketKeys = HashSet<String>()
        val startWallMs = System.currentTimeMillis()
        var segIdx = 0

        while (true) {
            val elapsedMs = System.currentTimeMillis() - startWallMs
            val curFrameF = (elapsedMs / msPerFrame).toFloat()

            // Fire pocket burst + haptic + subtle sound at pocket frame
            last.pockets.forEachIndexed { idx, p ->
                val key = "p_${idx}_${p.f}"
                if (curFrameF >= p.f && triggeredPocketKeys.add(key)) {
                    val pIdx = p.pocket ?: 0
                    val burstColor = when (p.c) {
                        2 -> Color(0xFFEF4444)
                        1 -> Color(0xFF334155)
                        else -> Color(0xFFF8FAFC)
                    }
                    activeBursts.add(PocketBurst(pIdx, burstColor, System.currentTimeMillis()))
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (soundEnabled) {
                        runCatching { view.playSoundEffect(SoundEffectConstants.CLICK) }
                    }
                }
            }
            last.strikerPocket?.let { sp ->
                val key = "sp_${sp.f}"
                if (curFrameF >= sp.f && triggeredPocketKeys.add(key)) {
                    activeBursts.add(PocketBurst(sp.pocket ?: 0, Color(0xFFF59E0B), System.currentTimeMillis()))
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }

            // Expire old bursts (>450ms)
            val nowMs = System.currentTimeMillis()
            activeBursts.removeAll { nowMs - it.startMs > 450L }

            if (curFrameF >= maxFrame.toFloat()) break

            while (segIdx + 1 < keyframeSnapshots.size && keyframeSnapshots[segIdx + 1].first < curFrameF) {
                segIdx++
            }
            val (f0, map0) = keyframeSnapshots[segIdx]
            val (f1, map1) = keyframeSnapshots[(segIdx + 1).coerceAtMost(keyframeSnapshots.lastIndex)]
            val span = (f1 - f0).coerceAtLeast(1).toFloat()
            val t = ((curFrameF - f0) / span).coerceIn(0f, 1f)

            val interpolated = mutableMapOf<Int, CarromBodyPos>()
            map1.forEach { (id, pos1) ->
                val pos0 = map0[id]
                if (pos0 != null) {
                    interpolated[id] = pos1.copy(
                        x = pos0.x + (pos1.x - pos0.x) * t,
                        y = pos0.y + (pos1.y - pos0.y) * t
                    )
                } else {
                    interpolated[id] = pos1
                }
            }
            replayBodies = interpolated
            delay(16L)
        }

        // Replay finished: snap to server truth
        activeBursts.clear()
        replayBodies = null
        preShotCoins = state.coins
        isReplaying = false

        // Show event toast(s) from last.events
        val messages = last.events.mapNotNull(::mapCarromEventText)
        if (messages.isNotEmpty()) {
            activeEventToast = messages.joinToString(" · ")
            delay(2800L)
            activeEventToast = null
        }
    }

    // Keep preShotCoins synced if state updated without a new shot (e.g., initial load or room:start)
    LaunchedEffect(state.coins, state.shotNo) {
        if (!isReplaying && state.shotNo <= lastReplayedShotNo) {
            preShotCoins = state.coins
        }
        if (state.shotNo < lastReplayedShotNo) {
            // Match restarted
            lastReplayedShotNo = state.shotNo
            preShotCoins = state.coins
        }
    }

    val isMyTurn = mySeat in 0..1 && !state.over && !isReplaying && state.turn == mySeat

    // Interactive striker position & slingshot aim state (in MY view coordinates)
    var strikerViewX by remember(effectiveViewSeat) { mutableFloatStateOf(500f) }
    var aimAngleRad by remember { mutableStateOf<Float?>(null) }
    var aimPower by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isMyTurn) {
        if (!isMyTurn) {
            aimAngleRad = null
            aimPower = 0f
        } else {
            strikerViewX = strikerViewX.coerceIn(viewXMin, viewXMax)
        }
    }

    val maxDragPx = with(density) { 260.dp.toPx() }
    val strikerHitRadiusPx = with(density) { 38.dp.toPx() }

    val bottomDoneCount = state.done.getOrNull(effectiveViewSeat)?.size ?: 0
    val topDoneCount = state.done.getOrNull(oppViewSeat)?.size ?: 0
    val boardMaxWidth = if (compactMode) 320.dp else 380.dp
    val boardCorner = if (compactMode) 18.dp else 24.dp
    val bottomLabel = if (mySeat in 0..1) {
        stringResource(R.string.games_you_badge)
    } else {
        players.firstOrNull { it.seat == effectiveViewSeat }?.name ?: "P1"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compactMode) 4.dp else 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compactMode) 6.dp else 8.dp)
    ) {
        // Queen status + pocketed count chips
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = boardMaxWidth),
            shape = RoundedCornerShape(16.dp),
            color = funkyColors.glassSurfaceColor(0.84f),
            border = BorderStroke(0.8.dp, funkyColors.line)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PocketDiscsRow(
                    label = players.firstOrNull { it.seat == oppViewSeat }?.name ?: "Opponent",
                    count = topDoneCount,
                    discColor = if (oppViewSeat == 0) Color(0xFFF8FAFC) else Color(0xFF1E293B),
                    borderColor = funkyColors.line
                )

                // Queen Status Chip
                val queenLabel = when (state.queen.st) {
                    "pending" -> stringResource(R.string.carrom_queen_pending)
                    "pocketed" -> stringResource(R.string.carrom_queen_pocketed)
                    else -> stringResource(R.string.carrom_queen_board)
                }
                val queenChipColor = when (state.queen.st) {
                    "pending" -> Color(0xFFF59E0B)
                    "pocketed" -> Color(0xFFEF4444)
                    else -> funkyColors.mute
                }
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = queenChipColor.copy(alpha = 0.15f),
                    border = BorderStroke(0.8.dp, queenChipColor.copy(alpha = 0.50f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444))
                        )
                        Text(
                            text = queenLabel,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = funkyColors.ink
                        )
                    }
                }

                PocketDiscsRow(
                    label = bottomLabel,
                    count = bottomDoneCount,
                    discColor = if (effectiveViewSeat == 0) Color(0xFFF8FAFC) else Color(0xFF1E293B),
                    borderColor = funkyColors.line
                )
            }
        }

        // Main Square 1000x1000 Carrom Board Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = boardMaxWidth)
                .aspectRatio(1f)
                .shadow(12.dp, RoundedCornerShape(boardCorner), clip = false)
                .clip(RoundedCornerShape(boardCorner)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_game_carrom),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.22f,
                modifier = Modifier.fillMaxSize()
            )
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(boardCorner))
                    .pointerInput(isMyTurn, rotate180, viewXMin, viewXMax, myBaselineViewY) {
                        var draggingAim = false
                        var dragVectorX = 0f
                        var dragVectorY = 0f

                        detectDragGestures(
                            onDragStart = { start ->
                                if (!isMyTurn) return@detectDragGestures
                                val scale = size.width / 1000f
                                val sPxX = strikerViewX * scale
                                val sPxY = myBaselineViewY * scale
                                val dist = hypot(start.x - sPxX, start.y - sPxY)
                                draggingAim = dist <= strikerHitRadiusPx * 1.45f
                                dragVectorX = start.x - sPxX
                                dragVectorY = start.y - sPxY
                            },
                            onDrag = { change, dragAmount ->
                                if (!isMyTurn) return@detectDragGestures
                                change.consume()
                                val scale = size.width / 1000f
                                if (!draggingAim) {
                                    // Horizontal positioning along baseline
                                    strikerViewX = (strikerViewX + dragAmount.x / scale)
                                        .coerceIn(viewXMin, viewXMax)
                                } else {
                                    dragVectorX += dragAmount.x
                                    dragVectorY += dragAmount.y
                                    val len = hypot(dragVectorX, dragVectorY)
                                    val p = (len / maxDragPx).coerceIn(0f, 1f)
                                    if (p < 0.05f) {
                                        aimAngleRad = null
                                        aimPower = 0f
                                    } else {
                                        val dirX = -dragVectorX
                                        val dirY = -dragVectorY
                                        val rawAngle = atan2(dirX.toDouble(), (-dirY).toDouble()).toFloat()
                                        aimAngleRad = rawAngle.coerceIn(-state.cfg.maxAngle, state.cfg.maxAngle)
                                        aimPower = p
                                    }
                                }
                            },
                            onDragEnd = {
                                if (!isMyTurn) {
                                    draggingAim = false
                                    aimAngleRad = null
                                    aimPower = 0f
                                    return@detectDragGestures
                                }
                                val angle = aimAngleRad
                                val power = aimPower
                                if (draggingAim && angle != null && power >= 0.05f) {
                                    val boardX = toBoardX(strikerViewX).coerceIn(state.cfg.xMin, state.cfg.xMax)
                                    onShoot(boardX, angle, power)
                                }
                                draggingAim = false
                                aimAngleRad = null
                                aimPower = 0f
                            },
                            onDragCancel = {
                                draggingAim = false
                                aimAngleRad = null
                                aimPower = 0f
                            }
                        )
                    }
                    .testTag("carrom_board_canvas")
            ) {
                val s = size.width / 1000f

                // Outer sculpted mahogany rim with warm highlight bevel
                drawRoundRect(
                    brush = Brush.linearGradient(
                        listOf(Color(0xFF6B3E1B), Color(0xFF47250D), Color(0xFF2B1406))
                    ),
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = CornerRadius(boardCorner.toPx(), boardCorner.toPx()),
                    alpha = 0.90f
                )
                drawRoundRect(
                    color = Color(0xFFF59E0B).copy(alpha = 0.28f),
                    topLeft = Offset(3f * s, 3f * s),
                    size = Size(size.width - 6f * s, size.height - 6f * s),
                    cornerRadius = CornerRadius(boardCorner.toPx(), boardCorner.toPx()),
                    style = Stroke(width = 2.5f * s)
                )

                // Playing surface (warm light maple wood inside 56..944 frame)
                val rim = 56f * s
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFF9EAD0).copy(alpha = 0.94f), Color(0xFFE6C592).copy(alpha = 0.94f)),
                        center = Offset(500f * s, 500f * s),
                        radius = 650f * s
                    ),
                    topLeft = Offset(rim, rim),
                    size = Size(size.width - rim * 2f, size.height - rim * 2f),
                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                )

                // Brass corner studs on frame
                listOf(
                    Offset(26f * s, 26f * s),
                    Offset(974f * s, 26f * s),
                    Offset(26f * s, 974f * s),
                    Offset(974f * s, 974f * s)
                ).forEach { stud ->
                    drawCircle(color = Color(0xFFF59E0B).copy(alpha = 0.72f), radius = 6f * s, center = stud)
                }

                // Subtle inner border line
                drawRoundRect(
                    color = Color(0xFF7C4A21).copy(alpha = 0.55f),
                    topLeft = Offset(rim + 6f * s, rim + 6f * s),
                    size = Size(size.width - (rim + 6f * s) * 2f, size.height - (rim + 6f * s) * 2f),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                    style = Stroke(width = 2.2f * s)
                )

                // 4 corner pockets with recessed rim & brass trim
                val pOffset = 94f
                val pocketCenters = listOf(
                    Offset(pOffset * s, pOffset * s),
                    Offset((1000f - pOffset) * s, pOffset * s),
                    Offset(pOffset * s, (1000f - pOffset) * s),
                    Offset((1000f - pOffset) * s, (1000f - pOffset) * s)
                )
                pocketCenters.forEach { pc ->
                    drawCircle(color = Color(0xFF47270F), radius = (state.cfg.pocketR + 6f) * s, center = pc)
                    drawCircle(color = Color(0xFFD97706).copy(alpha = 0.50f), radius = (state.cfg.pocketR + 3f) * s, center = pc, style = Stroke(width = 2f * s))
                    drawCircle(
                        brush = Brush.radialGradient(listOf(Color(0xFF05080F), Color(0xFF1E293B))),
                        radius = state.cfg.pocketR * s,
                        center = pc
                    )
                }

                // Ornate 8-point centre Carrom star mandala
                val cx = 500f * s
                val cy = 500f * s
                drawCircle(
                    color = Color(0xFFB91C1C).copy(alpha = 0.48f),
                    radius = 128f * s,
                    center = Offset(cx, cy),
                    style = Stroke(width = 3f * s)
                )
                drawCircle(
                    color = Color(0xFF7C4A21).copy(alpha = 0.30f),
                    radius = 114f * s,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.5f * s)
                )
                for (i in 0 until 8) {
                    val a = i * (PI / 4.0)
                    val tipR = 110f * s
                    val midR = 40f * s
                    val halfSpread = PI / 10.0
                    val petalPath = Path().apply {
                        moveTo(cx, cy)
                        lineTo(cx + (cos(a - halfSpread) * midR).toFloat(), cy + (sin(a - halfSpread) * midR).toFloat())
                        lineTo(cx + (cos(a) * tipR).toFloat(), cy + (sin(a) * tipR).toFloat())
                        lineTo(cx + (cos(a + halfSpread) * midR).toFloat(), cy + (sin(a + halfSpread) * midR).toFloat())
                        close()
                    }
                    drawPath(
                        path = petalPath,
                        color = if (i % 2 == 0) Color(0xFFB91C1C).copy(alpha = 0.30f) else Color(0xFF3E240E).copy(alpha = 0.24f)
                    )
                }
                drawCircle(
                    color = Color(0xFFB91C1C).copy(alpha = 0.72f),
                    radius = 28f * s,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color(0xFFFDE68A),
                    radius = 28f * s,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.5f * s)
                )

                // Two baselines (top and bottom) with end circles
                listOf(oppBaselineViewY, myBaselineViewY).forEach { by ->
                    val bTop = (by - 18f) * s
                    val bBottom = (by + 18f) * s
                    drawLine(
                        color = Color(0xFF7C4A21).copy(alpha = 0.78f),
                        start = Offset(state.cfg.xMin * s, bTop),
                        end = Offset(state.cfg.xMax * s, bTop),
                        strokeWidth = 2.2f * s
                    )
                    drawLine(
                        color = Color(0xFF7C4A21).copy(alpha = 0.78f),
                        start = Offset(state.cfg.xMin * s, bBottom),
                        end = Offset(state.cfg.xMax * s, bBottom),
                        strokeWidth = 2.2f * s
                    )
                    listOf(state.cfg.xMin, state.cfg.xMax).forEach { endX ->
                        drawCircle(
                            color = Color(0xFFDC2626).copy(alpha = 0.90f),
                            radius = 18f * s,
                            center = Offset(endX * s, by * s)
                        )
                        drawCircle(
                            color = Color(0xFFFDE68A).copy(alpha = 0.75f),
                            radius = 10f * s,
                            center = Offset(endX * s, by * s),
                            style = Stroke(width = 1.6f * s)
                        )
                        drawCircle(
                            color = Color(0xFF7C4A21),
                            radius = 18f * s,
                            center = Offset(endX * s, by * s),
                            style = Stroke(width = 2f * s)
                        )
                    }
                }

                // Pocket bursts
                activeBursts.forEach { burst ->
                    val pc = pocketCenters.getOrElse(burst.pocketIdx) { pocketCenters.first() }
                    val age = ((System.currentTimeMillis() - burst.startMs) / 450f).coerceIn(0f, 1f)
                    drawCircle(
                        color = burst.color.copy(alpha = 1f - age),
                        radius = (state.cfg.pocketR + 28f * age) * s,
                        center = pc,
                        style = Stroke(width = 4f * s)
                    )
                }

                // Coins & Striker rendering
                val bodiesToDraw: List<CarromBodyPos> = replayBodies?.values?.toList()
                    ?: buildList {
                        state.coins.forEach { c -> add(CarromBodyPos(c.id, c.color, c.x, c.y)) }
                        if (isMyTurn) {
                            add(CarromBodyPos(19, 3, toBoardX(strikerViewX), myBaselineBoardY))
                        }
                    }

                // Dotted forward aim line when pulling slingshot
                if (isMyTurn && aimAngleRad != null && aimPower >= 0.05f) {
                    val angle = aimAngleRad!!
                    val sx = strikerViewX * s
                    val sy = myBaselineViewY * s
                    val aimLen = (150f + 380f * aimPower) * s
                    val endX = sx + sin(angle) * aimLen
                    val endY = sy - cos(angle) * aimLen
                    drawLine(
                        color = Color(0xFF0F172A).copy(alpha = 0.78f),
                        start = Offset(sx, sy),
                        end = Offset(endX, endY),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                    )
                    drawCircle(
                        color = Color(0xFFFF0055).copy(alpha = 0.35f + 0.45f * aimPower),
                        radius = (state.cfg.strikerR + 12f * aimPower) * s,
                        center = Offset(sx, sy),
                        style = Stroke(width = 3f * s)
                    )
                }

                bodiesToDraw.forEach { body ->
                    val vx = toViewX(body.x) * s
                    val vy = toViewY(body.y) * s
                    val radius = if (body.color == 3) state.cfg.strikerR * s else state.cfg.coinR * s
                    val cOffset = Offset(vx, vy)
                    val highlightOffset = Offset(vx - radius * 0.28f, vy - radius * 0.28f)

                    // Drop shadow
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.32f),
                        radius = radius,
                        center = Offset(vx, vy + 3f * s)
                    )

                    when (body.color) {
                        0 -> { // White turned-wood coin
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(Color(0xFFFFFFFF), Color(0xFFF3E8D2), Color(0xFFD6C3A5)),
                                    center = highlightOffset,
                                    radius = radius * 1.4f
                                ),
                                radius = radius,
                                center = cOffset
                            )
                            drawCircle(color = Color(0xFFBFA888), radius = radius, center = cOffset, style = Stroke(2f * s))
                            drawCircle(color = Color(0xFFD6C2A3), radius = radius * 0.62f, center = cOffset, style = Stroke(1.6f * s))
                            drawCircle(color = Color(0xFFE7D7BD), radius = radius * 0.26f, center = cOffset)
                        }
                        1 -> { // Ebony black coin
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(Color(0xFF475569), Color(0xFF1E293B), Color(0xFF090D16)),
                                    center = highlightOffset,
                                    radius = radius * 1.4f
                                ),
                                radius = radius,
                                center = cOffset
                            )
                            drawCircle(color = Color(0xFF020617), radius = radius, center = cOffset, style = Stroke(2f * s))
                            drawCircle(color = Color(0xFF64748B).copy(alpha = 0.65f), radius = radius * 0.60f, center = cOffset, style = Stroke(1.5f * s))
                            drawCircle(color = Color(0xFF334155), radius = radius * 0.22f, center = cOffset)
                        }
                        2 -> { // Crimson Queen coin
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(Color(0xFFF87171), Color(0xFFDC2626), Color(0xFF7F1D1D)),
                                    center = highlightOffset,
                                    radius = radius * 1.4f
                                ),
                                radius = radius,
                                center = cOffset
                            )
                            drawCircle(color = Color(0xFF7F1D1D), radius = radius, center = cOffset, style = Stroke(2f * s))
                            drawCircle(color = Color(0xFFFDE68A).copy(alpha = 0.85f), radius = radius * 0.56f, center = cOffset, style = Stroke(1.5f * s))
                            drawCircle(color = Color(0xFFFDE047), radius = radius * 0.20f, center = cOffset)
                        }
                        else -> { // Crystalline glowing striker
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(Color(0xFFFFFFFF), Color(0xFFFEF08A), Color(0xFFF59E0B)),
                                    center = highlightOffset,
                                    radius = radius * 1.45f
                                ),
                                radius = radius,
                                center = cOffset
                            )
                            drawCircle(color = Color(0xFF0EA5E9), radius = radius * 0.72f, center = cOffset, style = Stroke(4.2f * s))
                            drawCircle(color = Color(0xFF0369A1), radius = radius, center = cOffset, style = Stroke(2.2f * s))
                            drawCircle(color = Color(0xFF38BDF8), radius = radius * 0.25f, center = cOffset)
                        }
                    }
                }
            }

            // Floating event toast over board
            androidx.compose.animation.AnimatedVisibility(
                visible = !activeEventToast.isNullOrBlank(),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF0F172A).copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f))
                ) {
                    Text(
                        text = activeEventToast.orEmpty(),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Striker positioning slider + power bar during my turn
        if (isMyTurn) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = boardMaxWidth),
                shape = RoundedCornerShape(18.dp),
                color = funkyColors.glassSurfaceColor(0.86f),
                border = BorderStroke(0.8.dp, funkyColors.line)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (aimPower >= 0.05f) {
                                "${(aimPower * 100).toInt()}%"
                            } else {
                                stringResource(R.string.carrom_aim_hint)
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (aimPower >= 0.05f) funkyColors.inkAccent else funkyColors.mute
                        )
                        if (aimPower >= 0.05f) {
                            val animatedPower by animateFloatAsState(
                                targetValue = aimPower.coerceIn(0f, 1f),
                                animationSpec = tween(75),
                                label = "carromPowerFill"
                            )
                            Box(
                                modifier = Modifier
                                    .width(92.dp)
                                    .height(7.dp)
                                    .clip(CircleShape)
                                    .background(funkyColors.soft)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(animatedPower)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                aimPower > 0.78f -> Color(0xFFFF0055)
                                                aimPower > 0.45f -> Color(0xFFF59E0B)
                                                else -> Color(0xFFBBEF1F)
                                            }
                                        )
                                )
                            }
                        }
                    }

                    Slider(
                        value = strikerViewX,
                        onValueChange = { strikerViewX = it },
                        valueRange = viewXMin..viewXMax,
                        colors = SliderDefaults.colors(
                            thumbColor = funkyColors.mango,
                            activeTrackColor = funkyColors.mango,
                            inactiveTrackColor = funkyColors.soft
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .testTag("carrom_striker_slider")
                    )
                }
            }
        }
    }
}

@Composable
private fun PocketDiscsRow(
    label: String,
    count: Int,
    discColor: Color,
    borderColor: Color
) {
    val funkyColors = LocalFunkyColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = funkyColors.mute,
            maxLines = 1
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(count.coerceAtMost(9)) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(discColor)
                        .border(0.7.dp, borderColor, CircleShape)
                )
            }
            if (count == 0) {
                Text(
                    text = "0",
                    fontSize = 10.sp,
                    color = funkyColors.mute
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarromRulesSheet(onDismiss: () -> Unit) {
    val funkyColors = LocalFunkyColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = funkyColors.surface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 8.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.carrom_rules_title),
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = funkyColors.ink
            )
            listOf(
                R.string.carrom_rule_1,
                R.string.carrom_rule_2,
                R.string.carrom_rule_3,
                R.string.carrom_rule_4,
                R.string.carrom_rule_5
            ).forEachIndexed { idx, resId ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(funkyColors.mango.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${idx + 1}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = funkyColors.inkAccent
                        )
                    }
                    Text(
                        text = stringResource(resId),
                        fontSize = 13.5.sp,
                        color = funkyColors.ink,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = funkyColors.mango,
                    contentColor = funkyColors.onMango
                )
            ) {
                Text(
                    text = stringResource(R.string.carrom_got_it),
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}
