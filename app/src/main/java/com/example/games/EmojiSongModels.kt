package com.example.games

import org.json.JSONArray
import org.json.JSONObject

data class EmojiSongQuestion(
    val n: Int,
    val q: Int,
    val clue: String,
    val options: List<String>
)

data class EmojiSongQuestionsPayload(
    val sessionId: String,
    val secondsPerQuestion: Int,
    val questions: List<EmojiSongQuestion>
)

data class EmojiSongAnswerSubmit(
    val q: Int,
    val a: Int,
    val ms: Long
)

data class EmojiSongQuestionMark(
    val q: Int,
    val correct: Boolean
)

data class EmojiSongSubmitResult(
    val accepted: Boolean,
    val score: Int,
    val correctCount: Int,
    val totalQuestions: Int,
    val questionOrderIds: List<Int>,
    val results: List<EmojiSongQuestionMark>,
    val rankSoFar: Int?
)

internal fun parseEmojiSongQuestionsPayload(raw: String): EmojiSongQuestionsPayload? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("{")) return null
    return try {
        val obj = JSONObject(trimmed)
        val sessionId = obj.optString("session_id").trim()
        val secondsPerQ = obj.optInt("seconds_per_question", 12).coerceIn(5, 30)
        val arr = obj.optJSONArray("questions") ?: return null
        val questions = ArrayList<EmojiSongQuestion>(arr.length())
        for (i in 0 until arr.length()) {
            val qObj = arr.optJSONObject(i) ?: continue
            val n = qObj.optInt("n", i + 1)
            val q = qObj.optInt("q", -1)
            val clue = qObj.optString("clue").trim()
            val optsArr = qObj.optJSONArray("options") ?: continue
            val options = ArrayList<String>(optsArr.length())
            for (j in 0 until optsArr.length()) {
                val optText = optsArr.optString(j).trim()
                if (optText.isNotBlank()) options.add(optText)
            }
            if (q >= 0 && clue.isNotBlank() && options.size == 4) {
                questions.add(EmojiSongQuestion(n = n, q = q, clue = clue, options = options))
            }
        }
        if (sessionId.isBlank() || questions.isEmpty()) return null
        EmojiSongQuestionsPayload(
            sessionId = sessionId,
            secondsPerQuestion = secondsPerQ,
            questions = questions.sortedBy { it.n }
        )
    } catch (_: Exception) {
        null
    }
}

internal fun parseEmojiSongSubmitResult(
    raw: String,
    questionOrderIds: List<Int> = emptyList()
): EmojiSongSubmitResult? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("{")) return null
    return try {
        val obj = JSONObject(trimmed)
        if (!obj.has("accepted") && !obj.has("score")) return null
        val accepted = obj.optBoolean("accepted", true)
        val score = obj.optInt("score", 0).coerceAtLeast(0)
        val correctCount = obj.optInt("correct_count", 0).coerceAtLeast(0)
        val rank = if (obj.has("rank_so_far") && !obj.isNull("rank_so_far")) {
            obj.optInt("rank_so_far").coerceAtLeast(1)
        } else null

        val marks = ArrayList<EmojiSongQuestionMark>()
        val resArr = obj.optJSONArray("results")
        if (resArr != null) {
            for (i in 0 until resArr.length()) {
                val item = resArr.optJSONObject(i) ?: continue
                val q = item.optInt("q", -1)
                val correct = item.optBoolean("correct", false)
                if (q >= 0) {
                    marks.add(EmojiSongQuestionMark(q = q, correct = correct))
                }
            }
        }
        val totalQ = maxOf(questionOrderIds.size, marks.size).coerceAtLeast(8)
        EmojiSongSubmitResult(
            accepted = accepted,
            score = score,
            correctCount = correctCount,
            totalQuestions = totalQ,
            questionOrderIds = if (questionOrderIds.isNotEmpty()) questionOrderIds else marks.map { it.q },
            results = marks,
            rankSoFar = rank
        )
    } catch (_: Exception) {
        null
    }
}
