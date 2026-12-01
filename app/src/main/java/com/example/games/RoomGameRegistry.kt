package com.example.games

import androidx.compose.runtime.Composable
import com.example.ui.components.FruitSliceGameOverlay

data class RegisteredRoomGame(
    val key: String,
    val title: String,
    val subtitle: String,
    val emoji: String,
    val content: @Composable (
        seed: Long,
        durationSeconds: Int,
        maxScore: Int,
        alreadyElapsedMs: Long,
        soundEnabled: Boolean,
        onToggleSound: () -> Unit,
        onFinished: (finalScore: Int) -> Unit,
        onExitRequested: () -> Unit
    ) -> Unit
)

/**
 * Extensible client plugin registry for Voice Room party games.
 * Adding another score-based game requires only registering a new [RegisteredRoomGame] entry here.
 * Any backend game types whose keys are not yet registered here are filtered out safely.
 */
object RoomGameRegistry {
    const val KEY_FRUIT_SLICE = "reflex_slice"

    private val games: Map<String, RegisteredRoomGame> = mapOf(
        KEY_FRUIT_SLICE to RegisteredRoomGame(
            key = KEY_FRUIT_SLICE,
            title = "Fruit Slice",
            subtitle = "Swipe flying fruit combos in 15s",
            emoji = "\uD83C\uDF49",
            content = { seed, durationSeconds, maxScore, alreadyElapsedMs, soundEnabled, onToggleSound, onFinished, onExitRequested ->
                FruitSliceGameOverlay(
                    seed = seed,
                    durationSeconds = durationSeconds,
                    maxScore = maxScore,
                    alreadyElapsedMs = alreadyElapsedMs,
                    soundEnabled = soundEnabled,
                    onToggleSound = onToggleSound,
                    onFinished = onFinished,
                    onExitRequested = onExitRequested
                )
            }
        )
    )

    fun get(key: String): RegisteredRoomGame? = games[key]

    fun isSupported(key: String): Boolean = games.containsKey(key)

    fun supportedKeys(): Set<String> = games.keys

    fun titleFor(key: String): String = games[key]?.title ?: when (key) {
        KEY_FRUIT_SLICE -> "Fruit Slice"
        else -> "Party Game"
    }

    fun emojiFor(key: String): String = games[key]?.emoji ?: "\uD83C\uDFAE"
}
