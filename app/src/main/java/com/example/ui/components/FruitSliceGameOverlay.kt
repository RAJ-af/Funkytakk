package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.games.FruitSliceEngine
import com.example.games.FruitSliceScoreTracker
import com.example.games.FruitVisualKind
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val MAX_TRAIL_POINTS = 14
private const val TRAIL_LIFETIME_MS = 180L
private const val MAX_HALVES = 18
private const val MAX_PARTICLES = 36
private const val MAX_POPUPS = 10

/**
 * Low-end-friendly (Galaxy M02) Fruit Slice game view.
 * - Single Compose Canvas with pre-allocated fixed arrays (zero per-frame heap allocations).
 * - Closed-form projectile trajectories from a deterministic seeded schedule.
 * - 3-2-1 countdown (<= 2.4s) followed by the 15s run, then invokes [onFinished] immediately.
 */
@Composable
fun FruitSliceGameOverlay(
    seed: Long,
    durationSeconds: Int,
    maxScore: Int,
    alreadyElapsedMs: Long,
    soundEnabled: Boolean,
    onToggleSound: () -> Unit,
    onFinished: (finalScore: Int) -> Unit,
    onExitRequested: () -> Unit
) {
    val schedule = remember(seed, durationSeconds) {
        FruitSliceEngine.generateSchedule(seed, durationSeconds)
    }
    val scoreTracker = remember(seed, maxScore) {
        FruitSliceScoreTracker(maxScoreCap = maxScore)
    }
    val slicedFlags = remember(schedule) { BooleanArray(schedule.items.size) }

    // Pre-allocated swipe trail ring buffer
    val trailX = remember { FloatArray(MAX_TRAIL_POINTS) }
    val trailY = remember { FloatArray(MAX_TRAIL_POINTS) }
    val trailTs = remember { LongArray(MAX_TRAIL_POINTS) }
    var trailCount by remember { mutableIntStateOf(0) }
    var trailHead by remember { mutableIntStateOf(0) }

    // Pre-allocated sliced half pools
    val halfActive = remember { BooleanArray(MAX_HALVES) }
    val halfX = remember { FloatArray(MAX_HALVES) }
    val halfY = remember { FloatArray(MAX_HALVES) }
    val halfVx = remember { FloatArray(MAX_HALVES) }
    val halfVy = remember { FloatArray(MAX_HALVES) }
    val halfRot = remember { FloatArray(MAX_HALVES) }
    val halfRotSpeed = remember { FloatArray(MAX_HALVES) }
    val halfIsLeft = remember { BooleanArray(MAX_HALVES) }
    val halfKindIdx = remember { IntArray(MAX_HALVES) }
    val halfRadius = remember { FloatArray(MAX_HALVES) }
    var nextHalfSlot by remember { mutableIntStateOf(0) }

    // Pre-allocated juice droplet particle pool
    val partActive = remember { BooleanArray(MAX_PARTICLES) }
    val partX = remember { FloatArray(MAX_PARTICLES) }
    val partY = remember { FloatArray(MAX_PARTICLES) }
    val partVx = remember { FloatArray(MAX_PARTICLES) }
    val partVy = remember { FloatArray(MAX_PARTICLES) }
    val partLife = remember { FloatArray(MAX_PARTICLES) }
    val partColor = remember { IntArray(MAX_PARTICLES) }
    var nextPartSlot by remember { mutableIntStateOf(0) }

    // Pre-allocated floating score popups
    val popActive = remember { BooleanArray(MAX_POPUPS) }
    val popX = remember { FloatArray(MAX_POPUPS) }
    val popY = remember { FloatArray(MAX_POPUPS) }
    val popLife = remember { FloatArray(MAX_POPUPS) }
    val popText = remember { Array(MAX_POPUPS) { "" } }
    val popColor = remember { IntArray(MAX_POPUPS) }
    var nextPopSlot by remember { mutableIntStateOf(0) }

    // Pre-allocated Paints (zero allocation inside Canvas draw)
    val emojiPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
        }
    }
    val bombGlowPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    }
    val popupPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    }

    val totalDurationMs = durationSeconds * 1000L
    val startScheduleOffsetMs = if (alreadyElapsedMs > 1_000L) {
        alreadyElapsedMs.coerceAtMost((totalDurationMs - 3_000L).coerceAtLeast(0L))
    } else {
        0L
    }
    val activePlayDurationMs = (totalDurationMs - startScheduleOffsetMs).coerceAtLeast(3_000L)
    val beatMs = if (alreadyElapsedMs > 1_000L) 320L else 780L

    var countdownNumber by remember { mutableIntStateOf(3) }
    var isRunning by remember { mutableStateOf(false) }
    var runFinished by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }

    var currentRunElapsedMs by remember { mutableLongStateOf(startScheduleOffsetMs) }
    var lastFrameTimeMs by remember { mutableLongStateOf(0L) }
    var uiScore by remember { mutableIntStateOf(0) }
    var uiCombo by remember { mutableIntStateOf(0) }
    var uiSecondsLeft by remember {
        mutableIntStateOf(((activePlayDurationMs + 999L) / 1000L).toInt())
    }
    var canvasWidthPx by remember { mutableIntStateOf(1) }
    var canvasHeightPx by remember { mutableIntStateOf(1) }

    BackHandler(enabled = !runFinished) {
        showLeaveConfirm = true
    }

    // Pre-run 3-2-1 countdown (at most 2.34s, shortened on late rejoin)
    LaunchedEffect(seed) {
        countdownNumber = 3
        delay(beatMs)
        countdownNumber = 2
        delay(beatMs)
        countdownNumber = 1
        delay(beatMs)
        countdownNumber = 0
        isRunning = true
    }

    // Fixed-overhead frame loop driven by display vsync (30fps Galaxy M02 or 120fps identical physics)
    LaunchedEffect(isRunning) {
        if (!isRunning || runFinished) return@LaunchedEffect
        val runStartMono = SystemClock.elapsedRealtime()
        lastFrameTimeMs = runStartMono

        while (!runFinished) {
            withFrameNanos { _ ->
                val nowMono = SystemClock.elapsedRealtime()
                val dtSec = ((nowMono - lastFrameTimeMs).coerceIn(1L, 60L)) / 1000f
                lastFrameTimeMs = nowMono

                val playWallMs = nowMono - runStartMono
                val scheduleClockMs = startScheduleOffsetMs + playWallMs
                currentRunElapsedMs = scheduleClockMs

                val remMs = (activePlayDurationMs - playWallMs).coerceAtLeast(0L)
                uiSecondsLeft = ((remMs + 999L) / 1000L).toInt()

                // Advance pooled halves
                for (i in 0 until MAX_HALVES) {
                    if (halfActive[i]) {
                        halfVy[i] += 2.6f * dtSec
                        halfX[i] += halfVx[i] * dtSec
                        halfY[i] += halfVy[i] * dtSec
                        halfRot[i] += halfRotSpeed[i] * dtSec
                        if (halfY[i] > 1.25f) halfActive[i] = false
                    }
                }

                // Advance pooled particles
                for (i in 0 until MAX_PARTICLES) {
                    if (partActive[i]) {
                        partLife[i] -= dtSec * 1.9f
                        if (partLife[i] <= 0f) {
                            partActive[i] = false
                        } else {
                            partVy[i] += 1.6f * dtSec
                            partX[i] += partVx[i] * dtSec
                            partY[i] += partVy[i] * dtSec
                        }
                    }
                }

                // Advance floating score popups
                for (i in 0 until MAX_POPUPS) {
                    if (popActive[i]) {
                        popLife[i] -= dtSec * 1.45f
                        if (popLife[i] <= 0f) {
                            popActive[i] = false
                        } else {
                            popY[i] -= 0.14f * dtSec
                        }
                    }
                }

                if (playWallMs >= activePlayDurationMs) {
                    runFinished = true
                }
            }
        }

        FruitSliceSoundEffects.playFinish(soundEnabled)
        onFinished(scoreTracker.score)
    }

    fun spawnSlicedFx(
        itemX: Float,
        itemY: Float,
        radius: Float,
        kind: FruitVisualKind,
        label: String,
        labelColor: Int
    ) {
        if (!kind.isBomb) {
            val kindOrdinal = kind.ordinal
            for (side in 0..1) {
                val slot = nextHalfSlot
                nextHalfSlot = (nextHalfSlot + 1) % MAX_HALVES
                halfActive[slot] = true
                halfX[slot] = itemX + (if (side == 0) -0.015f else 0.015f)
                halfY[slot] = itemY
                halfVx[slot] = if (side == 0) -0.22f else 0.22f
                halfVy[slot] = -0.35f
                halfRot[slot] = if (side == 0) -14f else 14f
                halfRotSpeed[slot] = if (side == 0) -190f else 190f
                halfIsLeft[slot] = (side == 0)
                halfKindIdx[slot] = kindOrdinal
                halfRadius[slot] = radius
            }
        }

        val argb = if (kind.isBomb) Color(0xFFEF4444).toArgb() else kind.juiceColor.toArgb()
        val burstCount = if (kind.isBomb) 10 else 7
        for (p in 0 until burstCount) {
            val slot = nextPartSlot
            nextPartSlot = (nextPartSlot + 1) % MAX_PARTICLES
            val angle = (2.0 * PI * p) / burstCount
            val speed = if (kind.isBomb) 0.42f else 0.30f
            partActive[slot] = true
            partX[slot] = itemX
            partY[slot] = itemY
            partVx[slot] = (cos(angle) * speed).toFloat()
            partVy[slot] = (sin(angle) * speed).toFloat() - 0.12f
            partLife[slot] = 1f
            partColor[slot] = argb
        }

        val pSlot = nextPopSlot
        nextPopSlot = (nextPopSlot + 1) % MAX_POPUPS
        popActive[pSlot] = true
        popX[pSlot] = itemX.coerceIn(0.14f, 0.86f)
        popY[pSlot] = (itemY - 0.04f).coerceIn(0.12f, 0.88f)
        popLife[pSlot] = 1f
        popText[pSlot] = label
        popColor[pSlot] = labelColor
    }

    fun checkSwipeSegment(x1: Float, y1: Float, x2: Float, y2: Float) {
        if (!isRunning || runFinished) return
        val w = canvasWidthPx.coerceAtLeast(1).toFloat()
        val h = canvasHeightPx.coerceAtLeast(1).toFloat()
        val aspect = h / w
        val elapsedInt = currentRunElapsedMs.toInt()
        val nowMono = SystemClock.elapsedRealtime()

        for (i in schedule.items.indices) {
            if (slicedFlags[i]) continue
            val item = schedule.items[i]
            if (elapsedInt < item.spawnTimeMs) break // items are sorted by spawnTimeMs
            val pos = item.positionAt(elapsedInt) ?: continue
            if (item.isExpiredAt(elapsedInt)) continue

            val hitRadius = item.radiusNorm * 1.15f
            if (FruitSliceEngine.segmentIntersectsCircle(x1, y1, x2, y2, pos.first, pos.second, hitRadius, aspect)) {
                slicedFlags[i] = true
                val outcome = scoreTracker.onItemSliced(item.kind.isBomb, nowMono)
                uiScore = outcome.newTotalScore
                uiCombo = outcome.comboCount

                if (outcome.isBomb) {
                    FruitSliceSoundEffects.playBomb(soundEnabled)
                    spawnSlicedFx(
                        itemX = pos.first,
                        itemY = pos.second,
                        radius = item.radiusNorm,
                        kind = item.kind,
                        label = "-15 \uD83D\uDCA5",
                        labelColor = Color(0xFFFCA5A5).toArgb()
                    )
                } else {
                    FruitSliceSoundEffects.playSlice(soundEnabled, outcome.isComboBonus)
                    val label = if (outcome.isComboBonus) {
                        "+${outcome.deltaPoints} COMBO x${outcome.comboCount}"
                    } else {
                        "+10"
                    }
                    val color = if (outcome.isComboBonus) Color(0xFFFDE047).toArgb() else Color.White.toArgb()
                    spawnSlicedFx(
                        itemX = pos.first,
                        itemY = pos.second,
                        radius = item.radiusNorm,
                        kind = item.kind,
                        label = label,
                        labelColor = color
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0F172A),
                        Color(0xFF1E1B4B),
                        Color(0xFF0F172A)
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("fruit_slice_game_overlay")
    ) {
        // Single Canvas gameplay surface
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isRunning, runFinished) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        canvasWidthPx = size.width.coerceAtLeast(1)
                        canvasHeightPx = size.height.coerceAtLeast(1)
                        scoreTracker.startNewSwipe()

                        var prevNormX = (down.position.x / canvasWidthPx).coerceIn(0f, 1f)
                        var prevNormY = (down.position.y / canvasHeightPx).coerceIn(0f, 1f)
                        val downTs = SystemClock.elapsedRealtime()
                        trailX[0] = prevNormX
                        trailY[0] = prevNormY
                        trailTs[0] = downTs
                        trailHead = 1
                        trailCount = 1

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            val curNormX = (change.position.x / canvasWidthPx).coerceIn(0f, 1f)
                            val curNormY = (change.position.y / canvasHeightPx).coerceIn(0f, 1f)
                            val slot = trailHead % MAX_TRAIL_POINTS
                            trailX[slot] = curNormX
                            trailY[slot] = curNormY
                            trailTs[slot] = SystemClock.elapsedRealtime()
                            trailHead = (trailHead + 1) % MAX_TRAIL_POINTS
                            if (trailCount < MAX_TRAIL_POINTS) trailCount++

                            checkSwipeSegment(prevNormX, prevNormY, curNormX, curNormY)
                            prevNormX = curNormX
                            prevNormY = curNormY
                        }
                        scoreTracker.endSwipe()
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            canvasWidthPx = w.toInt().coerceAtLeast(1)
            canvasHeightPx = h.toInt().coerceAtLeast(1)
            val elapsedInt = currentRunElapsedMs.toInt()
            val nowMono = SystemClock.elapsedRealtime()

            // 1. Draw flying unsliced fruits & bombs
            if (isRunning) {
                for (i in schedule.items.indices) {
                    if (slicedFlags[i]) continue
                    val item = schedule.items[i]
                    if (elapsedInt < item.spawnTimeMs) break
                    val pos = item.positionAt(elapsedInt) ?: continue
                    if (item.isExpiredAt(elapsedInt)) continue

                    val cx = pos.first * w
                    val cy = pos.second * h
                    val rPx = item.radiusNorm * w
                    val tSec = (elapsedInt - item.spawnTimeMs) / 1000f
                    val deg = item.rotationStartDeg + item.rotationSpeedDeg * tSec

                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        if (item.kind.isBomb) {
                            bombGlowPaint.color = 0x55EF4444
                            nc.drawCircle(cx, cy, rPx * 1.15f, bombGlowPaint)
                        }
                        emojiPaint.textSize = rPx * 1.95f
                        nc.save()
                        nc.translate(cx, cy)
                        nc.rotate(deg)
                        nc.drawText(item.kind.emoji, 0f, rPx * 0.65f, emojiPaint)
                        nc.restore()
                    }
                }
            }

            // 2. Draw pooled sliced fruit halves
            for (i in 0 until MAX_HALVES) {
                if (!halfActive[i]) continue
                val cx = halfX[i] * w
                val cy = halfY[i] * h
                val rPx = halfRadius[i] * w
                val kind = FruitVisualKind.entries[halfKindIdx[i]]
                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    emojiPaint.textSize = rPx * 1.95f
                    nc.save()
                    nc.translate(cx, cy)
                    nc.rotate(halfRot[i])
                    if (halfIsLeft[i]) {
                        nc.clipRect(-rPx * 1.2f, -rPx * 1.2f, 0f, rPx * 1.2f)
                    } else {
                        nc.clipRect(0f, -rPx * 1.2f, rPx * 1.2f, rPx * 1.2f)
                    }
                    nc.drawText(kind.emoji, 0f, rPx * 0.65f, emojiPaint)
                    nc.restore()
                }
            }

            // 3. Draw pooled juice droplets
            for (i in 0 until MAX_PARTICLES) {
                if (!partActive[i]) continue
                val alpha = partLife[i].coerceIn(0f, 1f)
                val cx = partX[i] * w
                val cy = partY[i] * h
                drawCircle(
                    color = Color(partColor[i]).copy(alpha = alpha),
                    radius = (4.dp.toPx() * (0.5f + alpha * 0.7f)),
                    center = Offset(cx, cy)
                )
            }

            // 4. Draw glowing swipe trail from ring buffer
            if (trailCount >= 2) {
                val oldestIdx = if (trailCount == MAX_TRAIL_POINTS) trailHead else 0
                for (step in 1 until trailCount) {
                    val idxPrev = (oldestIdx + step - 1) % MAX_TRAIL_POINTS
                    val idxCurr = (oldestIdx + step) % MAX_TRAIL_POINTS
                    val age = nowMono - trailTs[idxCurr]
                    if (age > TRAIL_LIFETIME_MS || (nowMono - trailTs[idxPrev]) > TRAIL_LIFETIME_MS) continue
                    val lifeFrac = (1f - age.toFloat() / TRAIL_LIFETIME_MS).coerceIn(0f, 1f)
                    val p1 = Offset(trailX[idxPrev] * w, trailY[idxPrev] * h)
                    val p2 = Offset(trailX[idxCurr] * w, trailY[idxCurr] * h)
                    // Outer cyan glow + bright white core
                    drawLine(
                        color = Color(0xFF38BDF8).copy(alpha = lifeFrac * 0.55f),
                        start = p1,
                        end = p2,
                        strokeWidth = 14.dp.toPx() * lifeFrac,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color.White.copy(alpha = lifeFrac * 0.95f),
                        start = p1,
                        end = p2,
                        strokeWidth = 5.dp.toPx() * lifeFrac,
                        cap = StrokeCap.Round
                    )
                }
            }

            // 5. Draw floating score popups
            for (i in 0 until MAX_POPUPS) {
                if (!popActive[i]) continue
                val alpha = (popLife[i] * 255f).toInt().coerceIn(0, 255)
                val px = popX[i] * w
                val py = popY[i] * h
                drawIntoCanvas { canvas ->
                    popupPaint.color = (popColor[i] and 0x00FFFFFF) or (alpha shl 24)
                    popupPaint.textSize = 20.sp.toPx()
                    canvas.nativeCanvas.drawText(popText[i], px, py, popupPaint)
                }
            }
        }

        // Top HUD bar (Score, Countdown timer, Sound toggle OFF by default, Leave button)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Leave round safely without submitting
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                        .clickable { showLeaveConfirm = true }
                        .testTag("fruit_slice_exit_button"),
                    contentAlignment = Alignment.Center
                ) {
                    SoftCloseIcon(size = 20.dp, color = Color.White)
                }

                // Live Score Pill
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(24.dp))
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = uiScore.toString(),
                        color = Color(0xFFFDE047),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.testTag("fruit_slice_score_text")
                    )
                    Text(
                        text = if (uiCombo >= 2) "COMBO x$uiCombo" else "FRUIT SLICE",
                        color = if (uiCombo >= 2) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.78f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Right cluster: Sound toggle + Timer pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (soundEnabled) Color(0xFF10B981).copy(alpha = 0.22f)
                                else Color.White.copy(alpha = 0.12f)
                            )
                            .border(
                                1.dp,
                                if (soundEnabled) Color(0xFF10B981) else Color.White.copy(alpha = 0.22f),
                                CircleShape
                            )
                            .clickable(onClick = onToggleSound)
                            .testTag("fruit_slice_sound_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (soundEnabled) "\uD83D\uDD0A" else "\uD83D\uDD07",
                            fontSize = 18.sp
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (uiSecondsLeft <= 3) Color(0xFFEF4444).copy(alpha = 0.85f)
                                else Color.White.copy(alpha = 0.14f)
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${uiSecondsLeft}s",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.testTag("fruit_slice_timer_text")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val progressFraction = if (!isRunning) {
                1f
            } else {
                (1f - (currentRunElapsedMs - startScheduleOffsetMs).toFloat() / activePlayDurationMs.toFloat())
                    .coerceIn(0f, 1f)
            }
            LinearProgressIndicator(
                progress = { progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (uiSecondsLeft <= 3) Color(0xFFF87171) else Color(0xFF38BDF8),
                trackColor = Color.White.copy(alpha = 0.15f)
            )
        }

        // Pre-run 3-2-1 countdown overlay
        if (!isRunning && countdownNumber > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "\uD83C\uDF49 Fruit Slice",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Swipe fruits (+10), chain combos (+5), avoid \uD83D\uDCA3 (-15)",
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF38BDF8).copy(alpha = 0.22f))
                            .border(2.5.dp, Color(0xFF38BDF8), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = countdownNumber.toString(),
                            color = Color.White,
                            fontSize = 42.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.testTag("fruit_slice_countdown_number")
                        )
                    }
                }
            }
        }

        if (showLeaveConfirm) {
            AlertDialog(
                onDismissRequest = { showLeaveConfirm = false },
                containerColor = Color(0xFF1E293B),
                shape = RoundedCornerShape(22.dp),
                title = {
                    Text(
                        text = "Leave Fruit Slice?",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )
                },
                text = {
                    Text(
                        text = "If you exit now, your score will not be submitted for this round.",
                        color = Color(0xFFCBD5E1),
                        fontSize = 14.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showLeaveConfirm = false
                            onExitRequested()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFEF4444),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.testTag("fruit_slice_confirm_leave_button")
                    ) {
                        Text("Leave Round", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showLeaveConfirm = false }) {
                        Text("Keep Playing", color = Color(0xFF38BDF8), fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }
    }
}
