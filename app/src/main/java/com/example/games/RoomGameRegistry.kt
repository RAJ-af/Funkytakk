package com.example.games

import androidx.compose.runtime.Composable
import com.example.ui.components.EmojiSongGameOverlay
import com.example.ui.components.FruitSliceGameOverlay

data class RegisteredRoomGame(
    val key: String,
    val title: String,
    val subtitle: String,
    val emoji: String,
    val mode: String = "score", // "score" | "turn" | "hub"
    val content: (@Composable (
        run: ActiveGameRun,
        soundEnabled: Boolean,
        onToggleSound: () -> Unit,
        onFinishedScore: (finalScore: Int) -> Unit,
        onSubmitEmojiAnswers: (List<EmojiSongAnswerSubmit>) -> Unit,
        onExitRequested: () -> Unit
    ) -> Unit)? = null
)

data class BoardGameOption(
    val hubId: String,
    val key: String,
    val title: String,
    val subtitle: String,
    val emoji: String,
    val defaultMax: Int,
    val playerCounts: List<Int>
)

/**
 * Extensible client plugin registry for Voice Room party games & hub board games.
 * Any backend game types whose keys are not yet registered here are filtered out safely.
 */
object RoomGameRegistry {
    const val KEY_FRUIT_SLICE = "reflex_slice"
    const val KEY_NUMBER_GUESS = "number_guess"
    const val KEY_EMOJI_SONG = "emoji_song"

    const val KEY_HUB_LUDO = "hub_ludo"
    const val KEY_HUB_CARROM = "hub_carrom"
    const val KEY_HUB_SNAKES = "hub_snakes"
    const val KEY_HUB_XO = "hub_xo"

    val boardGameOptions: List<BoardGameOption> = listOf(
        BoardGameOption(
            hubId = "ludo",
            key = KEY_HUB_LUDO,
            title = "Ludo",
            subtitle = "Roll & race tokens with the room",
            emoji = "\uD83C\uDFB2",
            defaultMax = 4,
            playerCounts = listOf(2, 3, 4)
        ),
        BoardGameOption(
            hubId = "carrom",
            key = KEY_HUB_CARROM,
            title = "Carrom",
            subtitle = "Classic 2-player strike & pocket",
            emoji = "\uD83C\uDFAF",
            defaultMax = 2,
            playerCounts = listOf(2)
        ),
        BoardGameOption(
            hubId = "snakes",
            key = KEY_HUB_SNAKES,
            title = "Snakes & Ladders",
            subtitle = "Climb ladders to square 100",
            emoji = "\uD83E\uDE9C",
            defaultMax = 4,
            playerCounts = listOf(2, 3, 4)
        ),
        BoardGameOption(
            hubId = "xo",
            key = KEY_HUB_XO,
            title = "Tic-Tac-Toe",
            subtitle = "Quick 2-player 3×3 duel",
            emoji = "❌",
            defaultMax = 2,
            playerCounts = listOf(2)
        )
    )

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
        ),
        KEY_HUB_LUDO to RegisteredRoomGame(
            key = KEY_HUB_LUDO,
            title = "Ludo",
            subtitle = "Roll & race tokens with the room",
            emoji = "\uD83C\uDFB2",
            mode = "hub",
            content = null
        ),
        KEY_HUB_CARROM to RegisteredRoomGame(
            key = KEY_HUB_CARROM,
            title = "Carrom",
            subtitle = "Classic 2-player strike & pocket",
            emoji = "\uD83C\uDFAF",
            mode = "hub",
            content = null
        ),
        KEY_HUB_SNAKES to RegisteredRoomGame(
            key = KEY_HUB_SNAKES,
            title = "Snakes & Ladders",
            subtitle = "Climb ladders to square 100",
            emoji = "\uD83E\uDE9C",
            mode = "hub",
            content = null
        ),
        KEY_HUB_XO to RegisteredRoomGame(
            key = KEY_HUB_XO,
            title = "Tic-Tac-Toe",
            subtitle = "Quick 2-player 3×3 duel",
            emoji = "❌",
            mode = "hub",
            content = null
        )
    )

    fun get(key: String): RegisteredRoomGame? = games[key]

    fun isSupported(key: String): Boolean = games.containsKey(key)

    fun isTurnBased(key: String): Boolean = games[key]?.mode == "turn" || key == KEY_NUMBER_GUESS

    fun isHubBoardGame(key: String): Boolean =
        games[key]?.mode == "hub" || hubGameIdFor(key) != null

    fun hubGameIdFor(key: String): String? = when (key) {
        KEY_HUB_LUDO, "ludo" -> "ludo"
        KEY_HUB_CARROM, "carrom" -> "carrom"
        KEY_HUB_SNAKES, "snakes" -> "snakes"
        KEY_HUB_XO, "xo" -> "xo"
        else -> null
    }

    fun titleForHubGame(gameId: String): String = when (gameId) {
        "ludo" -> "Ludo"
        "carrom" -> "Carrom"
        "snakes" -> "Snakes & Ladders"
        "xo" -> "Tic-Tac-Toe"
        else -> gameId.replaceFirstChar { it.uppercase() }
    }

    fun emojiForHubGame(gameId: String): String = when (gameId) {
        "ludo" -> "\uD83C\uDFB2"
        "carrom" -> "\uD83C\uDFAF"
        "snakes" -> "\uD83E\uDE9C"
        "xo" -> "❌"
        else -> "\uD83C\uDFAE"
    }

    fun supportedKeys(): Set<String> = games.keys

    fun titleFor(key: String): String = games[key]?.title ?: when (key) {
        KEY_FRUIT_SLICE -> "Fruit Slice"
        KEY_NUMBER_GUESS -> "Number Guess"
        KEY_EMOJI_SONG -> "Emoji Song Guess"
        KEY_HUB_LUDO -> "Ludo"
        KEY_HUB_CARROM -> "Carrom"
        KEY_HUB_SNAKES -> "Snakes & Ladders"
        KEY_HUB_XO -> "Tic-Tac-Toe"
        else -> "Party Game"
    }

    fun emojiFor(key: String): String = games[key]?.emoji ?: "\uD83C\uDFAE"
}
