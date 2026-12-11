package com.example.games

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.max

data class RoomGameType(
    val key: String,
    val title: String,
    val tier: String = "free",
    val mode: String? = null,
    val grading: String? = null,
    val durationSeconds: Int = 15,
    val maxScore: Int = 3000,
    val enabled: Boolean = true,
    val sortOrder: Int = 0
)

data class RoomGameResultEntry(
    val userId: String,
    val name: String,
    val score: Int,
    val rank: Int
)

data class RoomGameSession(
    val id: String,
    val roomId: String,
    val hostId: String,
    val gameType: String,
    val title: String,
    val durationSeconds: Int,
    val maxScore: Int,
    val status: String,
    val joinUntil: String,
    val winnerId: String? = null,
    val winnerScore: Int? = null,
    val playerCount: Int = 0,
    val results: List<RoomGameResultEntry> = emptyList()
)

data class StartRoomGamePayload(
    val sessionId: String,
    val gameType: String,
    val title: String,
    val durationSeconds: Int,
    val joinUntil: String
)

data class JoinedRoomGamePayload(
    val sessionId: String,
    val gameType: String,
    val seed: Long,
    val durationSeconds: Int,
    val joinedAt: String,
    val serverNow: String
)

data class SubmitRoomGameResult(
    val accepted: Boolean,
    val score: Int,
    val rankSoFar: Int?
)

data class FinalizeRoomGamePayload(
    val status: String,
    val winnerId: String?,
    val winnerScore: Int?,
    val results: List<RoomGameResultEntry>
)

enum class RoomGamePhase {
    IDLE,
    PLAYING,
    WAITING_RESULTS
}

data class ActiveGameRun(
    val sessionId: String,
    val roomId: String,
    val gameType: String,
    val title: String,
    val seed: Long,
    val durationSeconds: Int,
    val maxScore: Int,
    val alreadyElapsedMs: Long,
    val clientJoinedMonoMs: Long,
    val emojiQuestions: EmojiSongQuestionsPayload? = null
)

data class RoomGameUiState(
    val activeRoomId: String? = null,
    val availableGames: List<RoomGameType> = emptyList(),
    val isLoadingGames: Boolean = false,
    val gamesLoadError: String? = null,
    val isStartingGame: Boolean = false,
    val isJoiningGame: Boolean = false,
    val isSubmittingScore: Boolean = false,
    val activeSession: RoomGameSession? = null,
    val phase: RoomGamePhase = RoomGamePhase.IDLE,
    val activeRun: ActiveGameRun? = null,
    val submittedSessionId: String? = null,
    val mySubmittedScore: Int? = null,
    val myRankSoFar: Int? = null,
    val emojiSongSummary: EmojiSongSubmitResult? = null,
    val resultSheetSession: RoomGameSession? = null,
    val serverClockOffsetMs: Long = 0L,
    val showGamesPickerSheet: Boolean = false,
    val soundEnabled: Boolean = false
)

sealed class RoomGameNotice {
    data class ToastMessage(val message: String) : RoomGameNotice()
    data class ReauthRequired(val message: String) : RoomGameNotice()
}

data class RoomGameErrorOutcome(
    val code: String,
    val userMessage: String?,
    val hideFeature: Boolean = false,
    val clearActiveSession: Boolean = false,
    val markAlreadyPlayed: Boolean = false,
    val refreshSession: Boolean = false,
    val requiresReauth: Boolean = false
)

private val KNOWN_GAME_ERROR_CODES = listOf(
    "games_disabled",
    "host_only",
    "host_away",
    "room_ended",
    "game_in_progress",
    "user_restricted",
    "not_in_room",
    "join_closed",
    "game_ended",
    "vip_required",
    "already_played",
    "not_joined",
    "invalid_score",
    "invalid_answers",
    "too_early",
    "too_late",
    "bank_too_small",
    "unknown_game",
    "use_graded_submit",
    "not_your_turn",
    "turn_expired",
    "invalid_guess",
    "number_taken"
)

internal fun parseIsoTimestampMs(iso: String?): Long? {
    val clean = iso?.trim().orEmpty()
    if (clean.isBlank()) return null
    return try {
        Instant.parse(clean).toEpochMilli()
    } catch (_: Exception) {
        try {
            OffsetDateTime.parse(clean).toInstant().toEpochMilli()
        } catch (_: Exception) {
            try {
                // Handle space separator e.g. "2026-11-28 12:00:00+00"
                val normalized = clean.replace(' ', 'T').let {
                    if (it.endsWith("+00")) "${it}:00" else it
                }
                OffsetDateTime.parse(normalized).toInstant().toEpochMilli()
            } catch (_: Exception) {
                null
            }
        }
    }
}

internal fun computeAlreadyElapsedMs(joinedAtIso: String?, serverNowIso: String?): Long {
    val joinedMs = parseIsoTimestampMs(joinedAtIso) ?: return 0L
    val serverNowMs = parseIsoTimestampMs(serverNowIso) ?: return 0L
    return max(0L, serverNowMs - joinedMs)
}

internal fun parseRoomGameTypesJson(raw: String): List<RoomGameType> {
    val trimmed = raw.trim()
    if (trimmed.isBlank() || !trimmed.startsWith("[")) return emptyList()
    return try {
        val arr = JSONArray(trimmed)
        val out = ArrayList<RoomGameType>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val key = obj.optString("key").trim()
            val title = obj.optString("title").trim()
            val tier = obj.optString("tier", "free").trim().lowercase()
            val mode = obj.optString("mode").trim().takeIf { it.isNotBlank() && it != "null" }?.lowercase()
            val grading = obj.optString("grading").trim().takeIf { it.isNotBlank() && it != "null" }?.lowercase()
            val enabled = obj.optBoolean("enabled", true)
            if (key.isBlank() || title.isBlank() || !enabled) continue
            if (tier !in setOf("free", "premium")) continue
            if (mode != null && mode !in setOf("score", "turn", "hub")) continue
            if (grading != null && grading !in setOf("client", "server")) continue
            out.add(
                RoomGameType(
                    key = key,
                    title = title,
                    tier = tier,
                    mode = mode,
                    grading = grading,
                    durationSeconds = obj.optInt("duration_seconds", 15).coerceIn(5, 600),
                    maxScore = obj.optInt("max_score", 3000).coerceAtLeast(1),
                    enabled = enabled,
                    sortOrder = obj.optInt("sort_order", i)
                )
            )
        }
        out.sortedBy { it.sortOrder }
    } catch (_: Exception) {
        emptyList()
    }
}

internal fun parseRoomGameResults(rawResults: Any?): List<RoomGameResultEntry> {
    if (rawResults == null || rawResults == JSONObject.NULL) return emptyList()
    val arr: JSONArray = when (rawResults) {
        is JSONArray -> rawResults
        is String -> {
            val s = rawResults.trim()
            if (!s.startsWith("[")) return emptyList()
            try {
                JSONArray(s)
            } catch (_: Exception) {
                return emptyList()
            }
        }
        else -> return emptyList()
    }
    val out = ArrayList<RoomGameResultEntry>(arr.length())
    for (i in 0 until arr.length()) {
        val item = arr.optJSONObject(i) ?: continue
        val userId = item.optString("user_id").trim()
        val name = item.optString("name").trim().ifBlank { "Player" }
        val score = item.optInt("score", 0).coerceAtLeast(0)
        val rank = item.optInt("rank", i + 1).coerceAtLeast(1)
        out.add(
            RoomGameResultEntry(
                userId = userId,
                name = name,
                score = score,
                rank = rank
            )
        )
    }
    return out.sortedWith(compareBy<RoomGameResultEntry> { it.rank }.thenByDescending { it.score })
}

internal fun parseRoomGameSession(
    obj: JSONObject,
    titleResolver: (String) -> String = { RoomGameRegistry.titleFor(it) }
): RoomGameSession? {
    val id = obj.optString("id").trim()
    val roomId = obj.optString("room_id").trim()
    val gameType = obj.optString("game_type").trim()
    if (id.isBlank() || roomId.isBlank() || gameType.isBlank()) return null

    val rawTitle = obj.optString("title").trim().takeIf { it.isNotBlank() && it != "null" }
    val resolvedTitle = rawTitle ?: titleResolver(gameType)

    val winnerId = obj.optString("winner_id").trim().takeIf { it.isNotBlank() && it != "null" }
    val winnerScore = if (obj.has("winner_score") && !obj.isNull("winner_score")) {
        obj.optInt("winner_score")
    } else null

    return RoomGameSession(
        id = id,
        roomId = roomId,
        hostId = obj.optString("host_id").trim(),
        gameType = gameType,
        title = resolvedTitle,
        durationSeconds = obj.optInt("duration_seconds", 15).coerceIn(5, 600),
        maxScore = obj.optInt("max_score", 3000).coerceAtLeast(1),
        status = obj.optString("status", "open").trim().lowercase(),
        joinUntil = obj.optString("join_until").trim(),
        winnerId = winnerId,
        winnerScore = winnerScore,
        playerCount = obj.optInt("player_count", 0).coerceAtLeast(0),
        results = parseRoomGameResults(obj.opt("results"))
    )
}

internal fun parseRoomGameSessionsArray(
    raw: String,
    titleResolver: (String) -> String = { RoomGameRegistry.titleFor(it) }
): List<RoomGameSession> {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return emptyList()
    return try {
        when {
            trimmed.startsWith("[") -> {
                val arr = JSONArray(trimmed)
                (0 until arr.length()).mapNotNull { idx ->
                    arr.optJSONObject(idx)?.let { parseRoomGameSession(it, titleResolver) }
                }
            }
            trimmed.startsWith("{") -> {
                listOfNotNull(parseRoomGameSession(JSONObject(trimmed), titleResolver))
            }
            else -> emptyList()
        }
    } catch (_: Exception) {
        emptyList()
    }
}

internal fun parseStartRoomGamePayload(raw: String): StartRoomGamePayload? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("{")) return null
    return try {
        val obj = JSONObject(trimmed)
        val sessionId = obj.optString("session_id").trim()
        val gameType = obj.optString("game_type").trim()
        if (sessionId.isBlank() || gameType.isBlank()) return null
        StartRoomGamePayload(
            sessionId = sessionId,
            gameType = gameType,
            title = obj.optString("title").trim().ifBlank { RoomGameRegistry.titleFor(gameType) },
            durationSeconds = obj.optInt("duration_seconds", 15).coerceIn(5, 600),
            joinUntil = obj.optString("join_until").trim()
        )
    } catch (_: Exception) {
        null
    }
}

internal fun parseJoinedRoomGamePayload(raw: String): JoinedRoomGamePayload? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("{")) return null
    return try {
        val obj = JSONObject(trimmed)
        val sessionId = obj.optString("session_id").trim()
        val gameType = obj.optString("game_type").trim()
        if (sessionId.isBlank() || gameType.isBlank()) return null
        val seedLong = if (!obj.has("seed") || obj.isNull("seed")) {
            0L
        } else {
            when (val rawSeed = obj.opt("seed")) {
                is Number -> rawSeed.toLong()
                is String -> rawSeed.trim().toLongOrNull() ?: rawSeed.hashCode().toLong()
                else -> 0L
            }
        }
        JoinedRoomGamePayload(
            sessionId = sessionId,
            gameType = gameType,
            seed = seedLong,
            durationSeconds = obj.optInt("duration_seconds", 15).coerceIn(5, 600),
            joinedAt = obj.optString("joined_at").trim(),
            serverNow = obj.optString("server_now").trim()
        )
    } catch (_: Exception) {
        null
    }
}

internal fun parseSubmitScoreResult(raw: String): SubmitRoomGameResult? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("{")) return null
    return try {
        val obj = JSONObject(trimmed)
        if (!obj.has("accepted") && !obj.has("score")) return null
        val rank = if (obj.has("rank_so_far") && !obj.isNull("rank_so_far")) {
            obj.optInt("rank_so_far").coerceAtLeast(1)
        } else null
        SubmitRoomGameResult(
            accepted = obj.optBoolean("accepted", true),
            score = obj.optInt("score", 0).coerceAtLeast(0),
            rankSoFar = rank
        )
    } catch (_: Exception) {
        null
    }
}

internal fun parseFinalizeRoomGamePayload(raw: String): FinalizeRoomGamePayload? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("{")) return null
    return try {
        val obj = JSONObject(trimmed)
        val status = obj.optString("status").trim().lowercase()
        if (status.isBlank()) return null
        val winnerId = obj.optString("winner_id").trim().takeIf { it.isNotBlank() && it != "null" }
        val winnerScore = if (obj.has("winner_score") && !obj.isNull("winner_score")) {
            obj.optInt("winner_score")
        } else null
        FinalizeRoomGamePayload(
            status = status,
            winnerId = winnerId,
            winnerScore = winnerScore,
            results = parseRoomGameResults(obj.opt("results"))
        )
    } catch (_: Exception) {
        null
    }
}

/**
 * Extracts Supabase / PostgREST error code from JSON (`{"code":"P0001","message":"already_played"}`
 * or `{"error":"join_closed"}`) or raw text. Ignores 5-char SQLSTATE codes like `P0001`.
 */
internal fun extractRoomGameErrorCode(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isBlank()) return null

    if (trimmed.startsWith("{")) {
        try {
            val obj = JSONObject(trimmed)
            val errField = obj.optString("error").trim().lowercase()
            if (errField.isNotBlank() && errField != "null") {
                KNOWN_GAME_ERROR_CODES.firstOrNull { errField == it || errField.contains(it) }
                    ?.let { return it }
            }
            val msgField = obj.optString("message").trim().lowercase()
            if (msgField.isNotBlank() && msgField != "null") {
                KNOWN_GAME_ERROR_CODES.firstOrNull { msgField == it || msgField.contains(it) }
                    ?.let { return it }
                if (msgField.contains("jwt") || msgField.contains("expired") || msgField.contains("unauthenticated")) {
                    return "unauthenticated"
                }
            }
            val codeField = obj.optString("code").trim().lowercase()
            if (codeField.isNotBlank() && codeField != "null") {
                KNOWN_GAME_ERROR_CODES.firstOrNull { codeField == it }
                    ?.let { return it }
            }
        } catch (_: Exception) {
            // Fall through to plain-text scan
        }
    }

    val lower = trimmed.lowercase()
    KNOWN_GAME_ERROR_CODES.firstOrNull { lower.contains(it) }?.let { return it }
    if (lower.contains("jwt") || lower.contains("unauthenticated")) return "unauthenticated"
    return null
}

internal fun mapGameErrorCodeToOutcome(
    code: String?,
    httpCode: Int? = null
): RoomGameErrorOutcome {
    val normalized = code?.trim()?.lowercase().orEmpty()
    return when (normalized) {
        "games_disabled" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Games are currently turned off.",
            hideFeature = true,
            clearActiveSession = true
        )
        "host_only" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Only the host can start a game"
        )
        "host_away" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Host is away right now"
        )
        "room_ended" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "This room has ended",
            clearActiveSession = true
        )
        "game_in_progress" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "A game is already running",
            refreshSession = true
        )
        "user_restricted" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "You can't join games right now"
        )
        "not_in_room" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Join the room first to play"
        )
        "join_closed" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "You're late, watch this round",
            refreshSession = true
        )
        "game_ended" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "This round has already ended",
            refreshSession = true
        )
        "vip_required" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "VIP hosts only"
        )
        "already_played" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "You already played this round",
            markAlreadyPlayed = true
        )
        "not_joined" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "You didn't join this round in time"
        )
        "invalid_score" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Score couldn't be verified"
        )
        "invalid_answers" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Answers couldn't be verified"
        )
        "too_early" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Round hasn't finished yet"
        )
        "too_late" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Your run took too long"
        )
        "bank_too_small" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Game is being updated"
        )
        "not_your_turn" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Wait for your turn"
        )
        "turn_expired" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Too slow, turn skipped",
            refreshSession = true
        )
        "invalid_guess" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Pick a number between 1 and 100"
        )
        "number_taken" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Someone already said that number"
        )
        "unknown_game", "use_graded_submit" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "This game isn't available yet"
        )
        "unauthenticated" -> RoomGameErrorOutcome(
            code = normalized,
            userMessage = "Please sign in again to play",
            requiresReauth = true
        )
        else -> when (httpCode) {
            401 -> RoomGameErrorOutcome(
                code = "http_401",
                userMessage = "Please sign in again to play",
                requiresReauth = true
            )
            403 -> RoomGameErrorOutcome(
                code = "http_403",
                userMessage = "You can't do that right now"
            )
            else -> RoomGameErrorOutcome(
                code = normalized.ifBlank { "unknown" },
                userMessage = "Something went wrong. Try again"
            )
        }
    }
}
