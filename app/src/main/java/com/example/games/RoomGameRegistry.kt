package com.example.games

import androidx.compose.runtime.Composable
import com.example.ui.components.EmojiSongGameOverlay
import com.example.ui.components.FruitSliceGameOverlay

data class RegisteredRoomGame(
    val key: String,
    val title: String,
    val subtitle: String,
    val emoji: String,
    val mode: String = "score", // "score" | "turn"
    val content: (@Composable (
        run: ActiveGameRun,
        soundEnabled: Boolean,
        onToggleSound: () -> Unit,
        onFinishedScore: (finalScore: Int) -> Unit,
        onSubmitEmojiAnswers: (List<EmojiSongAnswerSubmit>) -> Unit,
        onExitRequested: () -> Unit
    ) -> Unit)? = null
)

/**
 * Extensible client plugin registry for Voice Room party games.
 * Any backend game types whose keys are not yet registered here are filtered out safely.
 */
object RoomGameRegistry {
    const val KEY_FRUIT_SLICE = "reflex_slice"
    const val KEY_NUMBER_GUESS = "number_guess"
    const val KEY_EMOJI_SONG = "emoji_song"

    private val games: Map<String, RegisteredRoomGame> = mapOf(
        KEY_FRUIT_SLICE to RegisteredRoomGame(
            key = KEY_FRUIT_SLICE,
            title = "Fruit Slice",
            subtitle = "Swipe flying fruit combos in 15s",
            emoji = "\uD83C\uDF49",
            mode = "score",
            content = { run, soundEnabled, onToggleSound, onFinishedScore, _, onExitRequested ->
                FruitSliceGameOverlay(
                    seed = run.seed,
                    durationSeconds = run.durationSeconds,
                    maxScore = run.maxScore,
                    alreadyElapsedMs = run.alreadyElapsedMs,
                    soundEnabled = soundEnabled,
                    onToggleSound = onToggleSound,
                    onFinished = onFinishedScore,
                    onExitRequested = onExitRequested
                )
            }
        ),
        KEY_NUMBER_GUESS to RegisteredRoomGame(
            key = KEY_NUMBER_GUESS,
            title = "Number Guess",
            subtitle = "Take turns guessing 1–100 (15s/turn)",
            emoji = "\uD83D\uDD22",
            mode = "turn",
            content = null
        ),
        KEY_EMOJI_SONG to RegisteredRoomGame(
            key = KEY_EMOJI_SONG,
            title = "Emoji Song Guess",
            subtitle = "8 Hindi song emoji clues • 12s each",
            emoji = "\uD83C\uDFB5",
            mode = "score",
            content = { run, _, _, _, onSubmitEmojiAnswers, onExitRequested ->
                val payload = run.emojiQuestions
                if (payload != null) {
                    EmojiSongGameOverlay(
                        payload = payload,
                        alreadyElapsedMs = run.alreadyElapsedMs,
                        onSubmitAnswers = onSubmitEmojiAnswers,
                        onExitRequested = onExitRequested
                    )
                }
            }
        )
    )

    fun get(key: String): RegisteredRoomGame? = games[key]

    fun isSupported(key: String): Boolean = games.containsKey(key)

    fun isTurnBased(key: String): Boolean = games[key]?.mode == "turn" || key == KEY_NUMBER_GUESS

    fun supportedKeys(): Set<String> = games.keys

    fun titleFor(key: String): String = games[key]?.title ?: when (key) {
        KEY_FRUIT_SLICE -> "Fruit Slice"
        KEY_NUMBER_GUESS -> "Number Guess"
        KEY_EMOJI_SONG -> "Emoji Song Guess"
        else -> "Party Game"
    }

    fun emojiFor(key: String): String = games[key]?.emoji ?: "\uD83C\uDFAE"
}
