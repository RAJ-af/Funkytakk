package com.example.games

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Deterministic 32-bit PRNG (Mulberry32).
 * Given the same 64-bit server seed, every player device produces the exact same
 * sequence of spawns, positions, launch speeds, and fruit/bomb types.
 */
class Mulberry32(seed: Long) {
    private var state: Int

    init {
        val folded = (seed xor (seed ushr 32)).toInt()
        state = if (folded == 0) 0x6D2B79F5 else folded
    }

    fun nextInt(): Int {
        state += 0x6D2B79F5
        var t = state
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        return t xor (t ushr 14)
    }

    /** Returns a float uniformly in [0f, 1f). */
    fun nextFloat(): Float {
        val unsigned = nextInt().toLong() and 0xFFFFFFFFL
        return (unsigned ushr 8).toFloat() / 16_777_216f
    }

    fun nextRange(min: Float, max: Float): Float = min + (max - min) * nextFloat()

    /** Inclusive integer range [minInclusive, maxInclusive]. */
    fun nextIntRange(minInclusive: Int, maxInclusive: Int): Int {
        if (maxInclusive <= minInclusive) return minInclusive
        val span = maxInclusive - minInclusive + 1
        val unsigned = nextInt().toLong() and 0xFFFFFFFFL
        return minInclusive + (unsigned % span.toLong()).toInt()
    }
}

enum class FruitVisualKind(
    val emoji: String,
    val juiceColor: Color,
    val points: Int,
    val isBomb: Boolean = false
) {
    WATERMELON("\uD83C\uDF49", Color(0xFFEF4444), 10),
    ORANGE("\uD83C\uDF4A", Color(0xFFF97316), 10),
    APPLE("\uD83C\uDF4E", Color(0xFFDC2626), 10),
    LEMON("\uD83C\uDF4B", Color(0xFFFACC15), 10),
    GRAPES("\uD83C\uDF47", Color(0xFFA855F7), 10),
    STRAWBERRY("\uD83C\uDF53", Color(0xFFF43F5E), 10),
    KIWI("\uD83E\uDD5D", Color(0xFF84CC16), 10),
    BOMB("\uD83D\uDCA3", Color(0xFF334155), -15, isBomb = true);

    companion object {
        val FRUITS = arrayOf(WATERMELON, ORANGE, APPLE, LEMON, GRAPES, STRAWBERRY, KIWI)
    }
}

/**
 * Immutable spawn entry in normalized [0..1] screen coordinates.
 * Closed-form projectile equation keeps physics identical across 30fps and 120fps devices:
 *   x(t) = startX + vx * t
 *   y(t) = START_Y + vy * t + 0.5f * gravity * t * t
 */
data class FruitSpawnItem(
    val id: Int,
    val spawnTimeMs: Int,
    val startX: Float,
    val vx: Float,
    val vy: Float,
    val gravity: Float,
    val radiusNorm: Float,
    val rotationStartDeg: Float,
    val rotationSpeedDeg: Float,
    val kind: FruitVisualKind
) {
    fun positionAt(elapsedRunMs: Int): Pair<Float, Float>? {
        val dtMs = elapsedRunMs - spawnTimeMs
        if (dtMs < 0) return null
        val t = dtMs / 1000f
        val x = startX + vx * t
        val y = FruitSliceEngine.START_Y + vy * t + 0.5f * gravity * t * t
        return x to y
    }

    fun isExpiredAt(elapsedRunMs: Int): Boolean {
        val dtMs = elapsedRunMs - spawnTimeMs
        if (dtMs < 250) return false
        val t = dtMs / 1000f
        val y = FruitSliceEngine.START_Y + vy * t + 0.5f * gravity * t * t
        return vy + gravity * t > 0f && y > 1.15f
    }
}

data class FruitSliceSchedule(
    val durationSeconds: Int,
    val items: List<FruitSpawnItem>,
    val totalFruits: Int,
    val totalBombs: Int,
    val seedTheoreticalMaxScore: Int
)

object FruitSliceEngine {
    const val START_Y = 1.08f
    const val FRUIT_POINTS = 10
    const val COMBO_EXTRA_POINTS = 5
    const val COMBO_WINDOW_MS = 300L
    const val BOMB_PENALTY = 15

    /**
     * Absolute ceiling for any 15s schedule:
     * Phase 1 (5 waves x max 3) + Phase 2 (7 waves x max 4) + Phase 3 (8 waves x max 6) = 91 fruits max.
     * Even if every fruit were sliced inside a single continuous <=300ms swipe with 0 bombs:
     *   91 * 10 + (91 - 1) * 5 = 910 + 450 = 1360 < 3000.
     */
    const val MAX_FRUITS_IN_15S = 91
    const val ABSOLUTE_MAX_SCORE_15S = 1360

    fun generateSchedule(seed: Long, durationSeconds: Int = 15): FruitSliceSchedule {
        val clampedDuration = durationSeconds.coerceIn(5, 60)
        val durationMs = clampedDuration * 1000
        val rng = Mulberry32(seed)
        val items = ArrayList<FruitSpawnItem>(112)
        var nextId = 0
        var fruitCount = 0
        var bombCount = 0

        // Wave timetable proportional to durationSeconds (exact canonical timetable at 15s)
        val timeScale = clampedDuration / 15f

        data class WaveSpec(val startMs: Int, val stepMs: Int, val waves: Int, val minF: Int, val maxF: Int, val bombProb: Float, val gravity: Float, val peakMin: Float, val peakMax: Float)

        val phases = listOf(
            // Phase 1: Warm-up (0.4s .. 4.2s) -> 5 waves, 2..3 fruits = max 15
            WaveSpec((400 * timeScale).toInt(), (950 * timeScale).toInt(), 5, 2, 3, 0.25f, 2.35f, 0.20f, 0.36f),
            // Phase 2: Escalation (5.0s .. 9.2s) -> 7 waves, 3..4 fruits = max 28
            WaveSpec((5000 * timeScale).toInt(), (700 * timeScale).toInt(), 7, 3, 4, 0.40f, 2.65f, 0.16f, 0.33f),
            // Phase 3: Rush Finale (9.75s .. 13.39s) -> 8 waves, 4..6 fruits = max 48 (leaves 1.6s tail before 15.0s)
            WaveSpec((9750 * timeScale).toInt(), (520 * timeScale).toInt(), 8, 4, 6, 0.55f, 2.95f, 0.14f, 0.30f)
        )

        val latestSpawnMs = max(500, durationMs - 1400)

        for (phase in phases) {
            for (w in 0 until phase.waves) {
                val baseWaveTime = phase.startMs + w * phase.stepMs
                if (baseWaveTime > latestSpawnMs) continue
                val fruitsInWave = rng.nextIntRange(phase.minF, phase.maxF)

                for (f in 0 until fruitsInWave) {
                    val jitterMs = rng.nextIntRange(0, 140)
                    val spawnMs = (baseWaveTime + f * 55 + jitterMs).coerceAtMost(latestSpawnMs)
                    val startX = rng.nextRange(0.14f, 0.86f)
                    val targetCenterOffset = (0.5f - startX) * rng.nextRange(0.25f, 0.72f)
                    val peakY = rng.nextRange(phase.peakMin, phase.peakMax)
                    val vy = -sqrt(2f * phase.gravity * (START_Y - peakY))
                    val totalAirTime = (2f * abs(vy)) / phase.gravity
                    val vx = targetCenterOffset / totalAirTime.coerceAtLeast(0.8f)
                    val radius = rng.nextRange(0.068f, 0.086f)
                    val kind = FruitVisualKind.FRUITS[rng.nextIntRange(0, FruitVisualKind.FRUITS.size - 1)]

                    items.add(
                        FruitSpawnItem(
                            id = nextId++,
                            spawnTimeMs = spawnMs,
                            startX = startX,
                            vx = vx,
                            vy = vy,
                            gravity = phase.gravity,
                            radiusNorm = radius,
                            rotationStartDeg = rng.nextRange(-25f, 25f),
                            rotationSpeedDeg = rng.nextRange(-130f, 130f),
                            kind = kind
                        )
                    )
                    fruitCount++
                }

                // Deterministic optional bomb per wave
                if (rng.nextFloat() < phase.bombProb) {
                    val spawnMs = (baseWaveTime + rng.nextIntRange(40, 220)).coerceAtMost(latestSpawnMs)
                    val startX = rng.nextRange(0.18f, 0.82f)
                    val targetOffset = (0.5f - startX) * rng.nextRange(0.2f, 0.65f)
                    val peakY = rng.nextRange(phase.peakMin + 0.04f, phase.peakMax + 0.04f)
                    val vy = -sqrt(2f * phase.gravity * (START_Y - peakY))
                    val airTime = (2f * abs(vy)) / phase.gravity
                    val vx = targetOffset / airTime.coerceAtLeast(0.8f)

                    items.add(
                        FruitSpawnItem(
                            id = nextId++,
                            spawnTimeMs = spawnMs,
                            startX = startX,
                            vx = vx,
                            vy = vy,
                            gravity = phase.gravity,
                            radiusNorm = 0.072f,
                            rotationStartDeg = 0f,
                            rotationSpeedDeg = rng.nextRange(-90f, 90f),
                            kind = FruitVisualKind.BOMB
                        )
                    )
                    bombCount++
                }
            }
        }

        items.sortBy { it.spawnTimeMs }
        val scheduleTheoreticalMax = if (fruitCount == 0) {
            0
        } else {
            fruitCount * FRUIT_POINTS + (fruitCount - 1) * COMBO_EXTRA_POINTS
        }

        return FruitSliceSchedule(
            durationSeconds = clampedDuration,
            items = items,
            totalFruits = fruitCount,
            totalBombs = bombCount,
            seedTheoreticalMaxScore = scheduleTheoreticalMax
        )
    }

    /**
     * Aspect-aware segment-to-circle hit test in normalized [0..1] coordinates.
     * Scales Y delta by (height / width) so circular fruit hitboxes match visual rendering.
     */
    fun segmentIntersectsCircle(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        cx: Float,
        cy: Float,
        radiusX: Float,
        aspectHeightOverWidth: Float
    ): Boolean {
        val scaleY = aspectHeightOverWidth.coerceIn(0.5f, 3.0f)
        val ax = x1
        val ay = y1 * scaleY
        val bx = x2
        val by = y2 * scaleY
        val px = cx
        val py = cy * scaleY

        val abx = bx - ax
        val aby = by - ay
        val abLenSq = abx * abx + aby * aby
        val closestT = if (abLenSq <= 1e-7f) {
            0f
        } else {
            (((px - ax) * abx + (py - ay) * aby) / abLenSq).coerceIn(0f, 1f)
        }
        val closestX = ax + closestT * abx
        val closestY = ay + closestT * aby
        val dx = px - closestX
        val dy = py - closestY
        return (dx * dx + dy * dy) <= (radiusX * radiusX)
    }
}

/**
 * Pure score + 0.3s multi-slice combo tracker.
 * Rules:
 * - Fruit slice = +10
 * - Extra fruits sliced within the SAME continuous swipe within 300ms of previous fruit = +5 each
 * - Bomb slice = -15 (score clamped >= 0, resets current combo streak)
 */
class FruitSliceScoreTracker(private val maxScoreCap: Int = 3000) {
    var score: Int = 0
        private set

    var fruitsSliced: Int = 0
        private set

    var bombsHit: Int = 0
        private set

    var currentSwipeComboCount: Int = 0
        private set

    private var lastFruitSliceTimeMs: Long = Long.MIN_VALUE

    data class SliceOutcome(
        val deltaPoints: Int,
        val comboCount: Int,
        val isComboBonus: Boolean,
        val isBomb: Boolean,
        val newTotalScore: Int
    )

    fun startNewSwipe() {
        currentSwipeComboCount = 0
        lastFruitSliceTimeMs = Long.MIN_VALUE
    }

    fun endSwipe() {
        currentSwipeComboCount = 0
        lastFruitSliceTimeMs = Long.MIN_VALUE
    }

    fun onItemSliced(isBomb: Boolean, nowElapsedMs: Long): SliceOutcome {
        return if (isBomb) {
            bombsHit++
            currentSwipeComboCount = 0
            lastFruitSliceTimeMs = Long.MIN_VALUE
            val prev = score
            score = (score - FruitSliceEngine.BOMB_PENALTY).coerceAtLeast(0)
            SliceOutcome(
                deltaPoints = score - prev, // negative or 0 if already 0
                comboCount = 0,
                isComboBonus = false,
                isBomb = true,
                newTotalScore = score
            )
        } else {
            fruitsSliced++
            val withinCombo = lastFruitSliceTimeMs != Long.MIN_VALUE &&
                (nowElapsedMs - lastFruitSliceTimeMs) <= FruitSliceEngine.COMBO_WINDOW_MS
            currentSwipeComboCount = if (withinCombo) currentSwipeComboCount + 1 else 1
            lastFruitSliceTimeMs = nowElapsedMs

            val delta = FruitSliceEngine.FRUIT_POINTS +
                if (currentSwipeComboCount >= 2) FruitSliceEngine.COMBO_EXTRA_POINTS else 0
            score = (score + delta).coerceIn(0, maxScoreCap)
            SliceOutcome(
                deltaPoints = delta,
                comboCount = currentSwipeComboCount,
                isComboBonus = currentSwipeComboCount >= 2,
                isBomb = false,
                newTotalScore = score
            )
        }
    }
}
