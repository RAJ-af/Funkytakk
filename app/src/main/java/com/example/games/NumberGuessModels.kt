package com.example.games

import org.json.JSONArray
import org.json.JSONObject

data class NumberGuessPlayer(
    val userId: String,
    val name: String,
    val turnsTaken: Int = 0
)

data class NumberGuessEntry(
    val turnNo: Int,
    val userId: String,
    val guess: Int?,
    val result: String // "higher" | "lower" | "correct" | "timeout"
)

data class NumberGuessGameState(
    val gameId: String,
    val roomId: String,
    val status: String, // "open" | "playing" | "finished" | "cancelled"
    val rangeMin: Int = 1,
    val rangeMax: Int = 100,
    val lo: Int = 1,
    val hi: Int = 100,
    val turnSeconds: Int = 15,
    val turnNo: Int = 0,
    val joinUntil: String = "",
    val turnDeadline: String? = null,
    val serverNow: String? = null,
    val currentPlayerId: String? = null,
    val currentPlayerName: String? = null,
    val winnerId: String? = null,
    val winnerName: String? = null,
    val revealedSecret: Int? = null,
    val endReason: String? = null,
    val players: List<NumberGuessPlayer> = emptyList(),
    val recentGuesses: List<NumberGuessEntry> = emptyList()
)

data class SubmitNumberGuessOutcome(
    val result: String, // "higher" | "lower" | "correct"
    val state: NumberGuessGameState
)

data class NumberGuessUiState(
    val activeRoomId: String? = null,
    val gameState: NumberGuessGameState? = null,
    val allGuesses: List<NumberGuessEntry> = emptyList(),
    val isStarting: Boolean = false,
    val isJoining: Boolean = false,
    val isSubmittingGuess: Boolean = false,
    val isOverlayOpen: Boolean = false,
    val resultSheetState: NumberGuessGameState? = null,
    val lastFeedbackResult: String? = null, // "higher" | "lower" | "correct"
    val lastFeedbackTurnNo: Int = -1,
    val serverClockOffsetMs: Long = 0L
)

internal fun parseNumberGuessGameState(
    raw: String,
    fallbackPlayers: List<NumberGuessPlayer> = emptyList(),
    fallbackRecentGuesses: List<NumberGuessEntry> = emptyList()
): NumberGuessGameState? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("{")) return null
    return try {
        parseNumberGuessGameStateObject(JSONObject(trimmed), fallbackPlayers, fallbackRecentGuesses)
    } catch (_: Exception) {
        null
    }
}

internal fun parseNumberGuessGameStateObject(
    obj: JSONObject,
    fallbackPlayers: List<NumberGuessPlayer> = emptyList(),
    fallbackRecentGuesses: List<NumberGuessEntry> = emptyList()
): NumberGuessGameState? {
    val gameId = obj.optString("game_id").trim().ifBlank { obj.optString("id").trim() }
    val roomId = obj.optString("room_id").trim()
    if (gameId.isBlank() || roomId.isBlank()) return null

    val players = parseNumberGuessPlayers(obj.optJSONArray("players")).ifEmpty { fallbackPlayers }
    val recent = parseNumberGuessEntries(obj.optJSONArray("recent_guesses")).ifEmpty { fallbackRecentGuesses }

    val turnDeadline = obj.optString("turn_deadline").trim().takeIf { it.isNotBlank() && it != "null" }
    val serverNow = obj.optString("server_now").trim().takeIf { it.isNotBlank() && it != "null" }
    val currentPlayerId = obj.optString("current_player_id").trim().takeIf { it.isNotBlank() && it != "null" }
    val currentPlayerName = obj.optString("current_player_name").trim().takeIf { it.isNotBlank() && it != "null" }
        ?: currentPlayerId?.let { cid -> players.firstOrNull { it.userId.equals(cid, ignoreCase = true) }?.name }
    val winnerId = obj.optString("winner_id").trim().takeIf { it.isNotBlank() && it != "null" }
    val winnerName = obj.optString("winner_name").trim().takeIf { it.isNotBlank() && it != "null" }
        ?: winnerId?.let { wid -> players.firstOrNull { it.userId.equals(wid, ignoreCase = true) }?.name }
    val revealedSecret = if (obj.has("revealed_secret") && !obj.isNull("revealed_secret")) {
        obj.optInt("revealed_secret")
    } else null
    val endReason = obj.optString("end_reason").trim().takeIf { it.isNotBlank() && it != "null" }

    return NumberGuessGameState(
        gameId = gameId,
        roomId = roomId,
        status = obj.optString("status", "open").trim().lowercase(),
        rangeMin = obj.optInt("range_min", 1).coerceAtLeast(1),
        rangeMax = obj.optInt("range_max", 100).coerceAtLeast(1),
        lo = obj.optInt("lo", 1).coerceIn(1, 100),
        hi = obj.optInt("hi", 100).coerceIn(1, 100),
        turnSeconds = obj.optInt("turn_seconds", 15).coerceIn(5, 60),
        turnNo = obj.optInt("turn_no", 0).coerceAtLeast(0),
        joinUntil = obj.optString("join_until").trim(),
        turnDeadline = turnDeadline,
        serverNow = serverNow,
        currentPlayerId = currentPlayerId,
        currentPlayerName = currentPlayerName,
        winnerId = winnerId,
        winnerName = winnerName,
        revealedSecret = revealedSecret,
        endReason = endReason,
        players = players,
        recentGuesses = recent
    )
}

internal fun mergeNumberGameRowIntoState(
    existing: NumberGuessGameState?,
    rowObj: JSONObject
): NumberGuessGameState? {
    val parsedRow = parseNumberGuessGameStateObject(
        obj = rowObj,
        fallbackPlayers = existing?.players ?: emptyList(),
        fallbackRecentGuesses = existing?.recentGuesses ?: emptyList()
    ) ?: return null

    if (existing == null || existing.gameId != parsedRow.gameId) return parsedRow

    return parsedRow.copy(
        players = parsedRow.players.ifEmpty { existing.players },
        recentGuesses = parsedRow.recentGuesses.ifEmpty { existing.recentGuesses },
        currentPlayerName = parsedRow.currentPlayerName
            ?: parsedRow.currentPlayerId?.let { cid ->
                existing.players.firstOrNull { it.userId.equals(cid, ignoreCase = true) }?.name
            },
        winnerName = parsedRow.winnerName
            ?: parsedRow.winnerId?.let { wid ->
                existing.players.firstOrNull { it.userId.equals(wid, ignoreCase = true) }?.name
            },
        serverNow = parsedRow.serverNow ?: existing.serverNow
    )
}

internal fun parseSubmitNumberGuessOutcome(raw: String): SubmitNumberGuessOutcome? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("{")) return null
    return try {
        val obj = JSONObject(trimmed)
        val result = obj.optString("result").trim().lowercase()
        val stateObj = obj.optJSONObject("state") ?: return null
        val state = parseNumberGuessGameStateObject(stateObj) ?: return null
        if (result.isBlank()) return null
        SubmitNumberGuessOutcome(result = result, state = state)
    } catch (_: Exception) {
        null
    }
}

internal fun parseNumberGuessPlayers(arr: JSONArray?): List<NumberGuessPlayer> {
    if (arr == null) return emptyList()
    val out = ArrayList<NumberGuessPlayer>(arr.length())
    for (i in 0 until arr.length()) {
        val item = arr.optJSONObject(i) ?: continue
        val uid = item.optString("user_id").trim()
        if (uid.isBlank()) continue
        val name = item.optString("name").trim().ifBlank { "Player" }
        val turns = item.optInt("turns_taken", 0).coerceAtLeast(0)
        out.add(NumberGuessPlayer(userId = uid, name = name, turnsTaken = turns))
    }
    return out
}

internal fun parseNumberGuessEntries(arr: JSONArray?): List<NumberGuessEntry> {
    if (arr == null) return emptyList()
    val out = ArrayList<NumberGuessEntry>(arr.length())
    for (i in 0 until arr.length()) {
        val item = arr.optJSONObject(i) ?: continue
        val turnNo = item.optInt("turn_no", 0)
        val uid = item.optString("user_id").trim()
        val guess = if (item.has("guess") && !item.isNull("guess")) item.optInt("guess") else null
        val result = item.optString("result").trim().lowercase()
        if (result.isNotBlank()) {
            out.add(NumberGuessEntry(turnNo = turnNo, userId = uid, guess = guess, result = result))
        }
    }
    return out.sortedBy { it.turnNo }
}

internal fun parseNumberGuessEntriesArrayRaw(raw: String): List<NumberGuessEntry> {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("[")) return emptyList()
    return try {
        parseNumberGuessEntries(JSONArray(trimmed))
    } catch (_: Exception) {
        emptyList()
    }
}

internal fun mergeNumberGuessEntries(
    existing: List<NumberGuessEntry>,
    incoming: List<NumberGuessEntry>
): List<NumberGuessEntry> {
    if (incoming.isEmpty()) return existing
    val byTurn = LinkedHashMap<Int, NumberGuessEntry>(existing.size + incoming.size)
    for (e in existing) byTurn[e.turnNo] = e
    for (e in incoming) byTurn[e.turnNo] = e
    return byTurn.values.sortedBy { it.turnNo }
}

internal fun mapNumberGuessEndReason(endReason: String?): String {
    return when (endReason?.trim()?.lowercase()) {
        "guessed" -> "Secret number was guessed!"
        "max_turns" -> "40 turns finished with no winner."
        "not_enough_players" -> "Not enough players joined this round."
        "players_left" -> "Players left before the round could finish."
        "abandoned" -> "Game timed out due to inactivity."
        "room_ended" -> "This room has ended."
        else -> "Round ended."
    }
}
