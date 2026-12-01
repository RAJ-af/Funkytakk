package com.example

import com.example.games.FruitSliceEngine
import com.example.games.FruitSliceScoreTracker
import com.example.games.Mulberry32
import com.example.games.RoomGameRegistry
import com.example.games.computeAlreadyElapsedMs
import com.example.games.extractRoomGameErrorCode
import com.example.games.mapGameErrorCodeToOutcome
import com.example.games.mapNumberGuessEndReason
import com.example.games.mergeNumberGameRowIntoState
import com.example.games.mergeNumberGuessEntries
import com.example.games.parseEmojiSongQuestionsPayload
import com.example.games.parseEmojiSongSubmitResult
import com.example.games.parseFinalizeRoomGamePayload
import com.example.games.parseJoinedRoomGamePayload
import com.example.games.parseNumberGuessGameState
import com.example.games.parseRoomGameSessionsArray
import com.example.games.parseRoomGameTypesJson
import com.example.games.parseStartRoomGamePayload
import com.example.games.parseSubmitNumberGuessOutcome
import com.example.games.parseSubmitScoreResult
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomGamesUnitTest {

    @Test
    fun appFlags_roomGamesEnabled_parsesAndFailsClosed() {
        val disabled = AppFlagsRepository.parseFlagsJson("""{"room_games_enabled":false}""")
        assertNotNull(disabled)
        assertFalse(disabled!!.roomGamesEnabled)

        val enabled = AppFlagsRepository.parseFlagsJson("""{"room_games_enabled":true,"calls_enabled":true}""")
        assertNotNull(enabled)
        assertTrue(enabled!!.roomGamesEnabled)

        val missing = AppFlagsRepository.parseFlagsJson("""{"screen_share_enabled":true}""")
        assertNotNull(missing)
        assertFalse(missing!!.roomGamesEnabled)

        assertNull(AppFlagsRepository.parseFlagsJson("invalid"))
    }

    @Test
    fun mulberry32_andSchedule_areStrictlyDeterministicAcrossDevices() {
        val a = FruitSliceEngine.generateSchedule(seed = 9876543210123L, durationSeconds = 15)
        val b = FruitSliceEngine.generateSchedule(seed = 9876543210123L, durationSeconds = 15)
        val c = FruitSliceEngine.generateSchedule(seed = 123456789L, durationSeconds = 15)

        assertEquals(a.items, b.items)
        assertEquals(a.totalFruits, b.totalFruits)
        assertEquals(a.seedTheoreticalMaxScore, b.seedTheoreticalMaxScore)
        assertNotEquals(a.items, c.items)

        // Boundary seeds (0 and Long.MIN_VALUE) must not degenerate
        val zeroSchedule = FruitSliceEngine.generateSchedule(seed = 0L, durationSeconds = 15)
        val minSchedule = FruitSliceEngine.generateSchedule(seed = Long.MIN_VALUE, durationSeconds = 15)
        assertTrue(zeroSchedule.totalFruits >= 20)
        assertTrue(minSchedule.totalFruits >= 20)
        assertNotEquals(zeroSchedule.items, minSchedule.items)
    }

    @Test
    fun schedule_fuzz5000Seeds_neverExceedsTheoreticalMaxUnder3000() {
        val rng = Mulberry32(0x13579BDF)
        var observedMaxFruits = 0
        var observedMaxScore = 0

        for (i in 0 until 5_000) {
            val seed = (rng.nextInt().toLong() shl 32) or (rng.nextInt().toLong() and 0xFFFFFFFFL)
            val schedule = FruitSliceEngine.generateSchedule(seed = seed, durationSeconds = 15)
            assertTrue(
                "Seed $seed generated ${schedule.totalFruits} fruits (> 91)",
                schedule.totalFruits <= FruitSliceEngine.MAX_FRUITS_IN_15S
            )
            assertTrue(
                "Seed $seed theoretical max ${schedule.seedTheoreticalMaxScore} >= 3000",
                schedule.seedTheoreticalMaxScore < 3000
            )
            assertTrue(
                "Seed $seed theoretical max ${schedule.seedTheoreticalMaxScore} > ${FruitSliceEngine.ABSOLUTE_MAX_SCORE_15S}",
                schedule.seedTheoreticalMaxScore <= FruitSliceEngine.ABSOLUTE_MAX_SCORE_15S
            )
            if (schedule.totalFruits > observedMaxFruits) observedMaxFruits = schedule.totalFruits
            if (schedule.seedTheoreticalMaxScore > observedMaxScore) observedMaxScore = schedule.seedTheoreticalMaxScore
        }

        assertTrue(observedMaxFruits in 60..FruitSliceEngine.MAX_FRUITS_IN_15S)
        assertTrue(observedMaxScore <= FruitSliceEngine.ABSOLUTE_MAX_SCORE_15S)
    }

    @Test
    fun hitTest_segmentIntersectsCircle_handlesSwipeAndMiss() {
        val aspect = 2.0f // 1080x2160 portrait screen
        // Horizontal swipe right through (0.5, 0.5)
        assertTrue(
            FruitSliceEngine.segmentIntersectsCircle(
                x1 = 0.2f, y1 = 0.5f,
                x2 = 0.8f, y2 = 0.5f,
                cx = 0.5f, cy = 0.5f,
                radiusX = 0.08f,
                aspectHeightOverWidth = aspect
            )
        )
        // Far away swipe misses
        assertFalse(
            FruitSliceEngine.segmentIntersectsCircle(
                x1 = 0.1f, y1 = 0.1f,
                x2 = 0.9f, y2 = 0.1f,
                cx = 0.5f, cy = 0.5f,
                radiusX = 0.08f,
                aspectHeightOverWidth = aspect
            )
        )
    }

    @Test
    fun scoreTracker_comboWindow_bombClamp_andSwipeReset() {
        val tracker = FruitSliceScoreTracker(maxScoreCap = 3000)
        tracker.startNewSwipe()

        // First slice = +10
        val s1 = tracker.onItemSliced(isBomb = false, nowElapsedMs = 1_000L)
        assertEquals(10, s1.deltaPoints)
        assertEquals(10, s1.newTotalScore)
        assertFalse(s1.isComboBonus)

        // Second slice within 0.3s (180ms later) = +15 (+10 + 5 combo)
        val s2 = tracker.onItemSliced(isBomb = false, nowElapsedMs = 1_180L)
        assertEquals(15, s2.deltaPoints)
        assertEquals(25, s2.newTotalScore)
        assertTrue(s2.isComboBonus)
        assertEquals(2, s2.comboCount)

        // Third slice after > 0.3s (450ms later) = +10 (combo resets)
        val s3 = tracker.onItemSliced(isBomb = false, nowElapsedMs = 1_630L)
        assertEquals(10, s3.deltaPoints)
        assertEquals(35, s3.newTotalScore)
        assertFalse(s3.isComboBonus)

        // New swipe starts fresh
        tracker.endSwipe()
        tracker.startNewSwipe()
        val s4 = tracker.onItemSliced(isBomb = false, nowElapsedMs = 1_700L)
        assertEquals(10, s4.deltaPoints)
        assertEquals(45, s4.newTotalScore)

        // Bomb = -15 (45 -> 30 -> 15 -> 0 -> stays 0)
        val b1 = tracker.onItemSliced(isBomb = true, nowElapsedMs = 1_750L)
        assertEquals(30, b1.newTotalScore)
        tracker.onItemSliced(isBomb = true, nowElapsedMs = 1_800L)
        tracker.onItemSliced(isBomb = true, nowElapsedMs = 1_850L)
        val b4 = tracker.onItemSliced(isBomb = true, nowElapsedMs = 1_900L)
        assertEquals(0, b4.newTotalScore)
    }

    @Test
    fun parsers_filterFreeAndPremiumSupportedGames_andParseSessionsAndResults() {
        val typesRaw = """
            [
              {"key":"reflex_slice","title":"Fruit Slice","tier":"free","mode":"score","grading":"client","duration_seconds":15,"max_score":3000,"enabled":true,"sort_order":1},
              {"key":"number_guess","title":"Number Guess","tier":"free","mode":"turn","duration_seconds":15,"max_score":100,"enabled":true,"sort_order":2},
              {"key":"emoji_song","title":"Emoji Song Guess","tier":"premium","mode":"score","grading":"server","duration_seconds":96,"max_score":1200,"enabled":true,"sort_order":3},
              {"key":"disabled_game","title":"Hidden","tier":"free","mode":"score","duration_seconds":15,"max_score":100,"enabled":false,"sort_order":4},
              {"key":"bad_tier","title":"Invalid","tier":"enterprise","mode":"score","duration_seconds":15,"max_score":100,"enabled":true,"sort_order":5}
            ]
        """.trimIndent()
        val parsedTypes = parseRoomGameTypesJson(typesRaw)
        assertEquals(3, parsedTypes.size)
        assertEquals(listOf("reflex_slice", "number_guess", "emoji_song"), parsedTypes.map { it.key })
        assertTrue(parsedTypes.all { RoomGameRegistry.isSupported(it.key) })
        assertEquals("free", parsedTypes[0].tier)
        assertEquals("turn", parsedTypes[1].mode)
        assertEquals("premium", parsedTypes[2].tier)
        assertEquals("server", parsedTypes[2].grading)
        assertTrue(RoomGameRegistry.isTurnBased("number_guess"))
        assertFalse(RoomGameRegistry.isTurnBased("emoji_song"))

        val start = parseStartRoomGamePayload(
            """{"session_id":"s1","game_type":"reflex_slice","title":"Fruit Slice","duration_seconds":15,"join_until":"2026-11-28T12:00:20Z"}"""
        )
        assertNotNull(start)
        assertEquals("s1", start!!.sessionId)

        val joined = parseJoinedRoomGamePayload(
            """{"session_id":"s1","game_type":"reflex_slice","seed":445566,"duration_seconds":15,"joined_at":"2026-11-28T12:00:05Z","server_now":"2026-11-28T12:00:11Z"}"""
        )
        assertNotNull(joined)
        assertEquals(445566L, joined!!.seed)
        assertEquals(6_000L, computeAlreadyElapsedMs(joined.joinedAt, joined.serverNow))

        // Emoji song join payload can omit seed or return null seed
        val emojiJoined = parseJoinedRoomGamePayload(
            """{"session_id":"s2","game_type":"emoji_song","seed":null,"duration_seconds":96,"joined_at":"2026-11-28T12:00:05Z","server_now":"2026-11-28T12:00:06Z"}"""
        )
        assertNotNull(emojiJoined)
        assertEquals("emoji_song", emojiJoined!!.gameType)
        assertEquals(0L, emojiJoined.seed)

        val submit = parseSubmitScoreResult("""{"accepted":true,"score":210,"rank_so_far":2}""")
        assertNotNull(submit)
        assertEquals(210, submit!!.score)
        assertEquals(2, submit.rankSoFar)

        val sessionRaw = """
            [{
              "id":"s1","room_id":"r1","host_id":"u1","game_type":"reflex_slice",
              "duration_seconds":15,"max_score":3000,"status":"finished",
              "join_until":"2026-11-28T12:00:20Z","winner_id":"u2","winner_score":345,"player_count":2,
              "results":[
                {"user_id":"u2","name":"Asha","score":345,"rank":1},
                {"user_id":"u1","name":"Ravi","score":210,"rank":2}
              ]
            }]
        """.trimIndent()
        val sessions = parseRoomGameSessionsArray(sessionRaw)
        assertEquals(1, sessions.size)
        assertEquals("finished", sessions[0].status)
        assertEquals(2, sessions[0].results.size)
        assertEquals("Asha", sessions[0].results[0].name)

        val fin = parseFinalizeRoomGamePayload(
            """{"status":"finished","winner_id":"u2","winner_score":345,"results":[{"user_id":"u2","name":"Asha","score":345,"rank":1}]}"""
        )
        assertNotNull(fin)
        assertEquals(345, fin!!.winnerScore)
    }

    @Test
    fun emojiSongParsers_preserveExactOptionOrder_andParseSummaryResults() {
        val rawQuestions = """
            {
              "session_id": "sess-emoji-1",
              "seconds_per_question": 12,
              "questions": [
                {"n": 2, "q": 14, "clue": "🌧️☔❤️🎶", "options": ["Tum Hi Ho", "Barish", "Tip Tip", "Channa Mereya"]},
                {"n": 1, "q": 42, "clue": "🚂💘🌾", "options": ["Chaiyya Chaiyya", "Tujhe Dekha", "Kesariya", "Kal Ho Naa Ho"]}
              ]
            }
        """.trimIndent()
        val payload = parseEmojiSongQuestionsPayload(rawQuestions)
        assertNotNull(payload)
        assertEquals("sess-emoji-1", payload!!.sessionId)
        assertEquals(12, payload.secondsPerQuestion)
        assertEquals(2, payload.questions.size)
        // Sorted by server n=1,2 and exact server option indices preserved
        assertEquals(42, payload.questions[0].q)
        assertEquals(listOf("Chaiyya Chaiyya", "Tujhe Dekha", "Kesariya", "Kal Ho Naa Ho"), payload.questions[0].options)
        assertEquals(14, payload.questions[1].q)
        assertEquals(listOf("Tum Hi Ho", "Barish", "Tip Tip", "Channa Mereya"), payload.questions[1].options)

        val submitRaw = """
            {
              "accepted": true,
              "score": 840,
              "correct_count": 6,
              "results": [
                {"q": 42, "correct": true},
                {"q": 14, "correct": false}
              ],
              "rank_so_far": 1
            }
        """.trimIndent()
        val summary = parseEmojiSongSubmitResult(submitRaw, questionOrderIds = listOf(42, 14, 9, 3, 7, 11, 21, 5))
        assertNotNull(summary)
        assertTrue(summary!!.accepted)
        assertEquals(840, summary.score)
        assertEquals(6, summary.correctCount)
        assertEquals(8, summary.totalQuestions)
        assertEquals(1, summary.rankSoFar)
        assertTrue(summary.results.first { it.q == 42 }.correct)
        assertFalse(summary.results.first { it.q == 14 }.correct)
    }

    @Test
    fun numberGuessParsers_andRealtimeMergers_handleTurnStateGuessesAndEndReasons() {
        val stateRaw = """
            {
              "game_id": "ng-1",
              "room_id": "room-9",
              "status": "playing",
              "range_min": 1,
              "range_max": 100,
              "lo": 24,
              "hi": 68,
              "turn_seconds": 15,
              "turn_no": 4,
              "join_until": "2026-11-28T12:00:20Z",
              "turn_deadline": "2026-11-28T12:01:05Z",
              "server_now": "2026-11-28T12:00:52Z",
              "current_player_id": "u2",
              "players": [
                {"user_id": "u1", "name": "Asha", "turns_taken": 2},
                {"user_id": "u2", "name": "Ravi", "turns_taken": 1}
              ],
              "recent_guesses": [
                {"turn_no": 2, "user_id": "u2", "guess": 68, "result": "lower"},
                {"turn_no": 1, "user_id": "u1", "guess": 24, "result": "higher"}
              ]
            }
        """.trimIndent()

        val state = parseNumberGuessGameState(stateRaw)
        assertNotNull(state)
        assertEquals("ng-1", state!!.gameId)
        assertEquals(24, state.lo)
        assertEquals(68, state.hi)
        assertEquals("Ravi", state.currentPlayerName)
        assertEquals(listOf(1, 2), state.recentGuesses.map { it.turnNo })

        // Realtime row updates only supply flat table columns without players/recent_guesses arrays;
        // mergeNumberGameRowIntoState must retain players and resolve names smoothly.
        val rowUpdate = JSONObject(
            """
            {
              "id": "ng-1",
              "room_id": "room-9",
              "status": "finished",
              "lo": 42,
              "hi": 42,
              "turn_no": 5,
              "winner_id": "u2",
              "revealed_secret": 42,
              "end_reason": "guessed"
            }
            """.trimIndent()
        )
        val merged = mergeNumberGameRowIntoState(state, rowUpdate)
        assertNotNull(merged)
        assertEquals("finished", merged!!.status)
        assertEquals("Ravi", merged.winnerName)
        assertEquals(42, merged.revealedSecret)
        assertEquals(2, merged.players.size)
        assertEquals(2, merged.recentGuesses.size)

        val submitOutcome = parseSubmitNumberGuessOutcome(
            """{"result":"higher","state":{"game_id":"ng-1","room_id":"room-9","status":"playing","lo":35,"hi":68,"turn_no":5}}"""
        )
        assertNotNull(submitOutcome)
        assertEquals("higher", submitOutcome!!.result)
        assertEquals(35, submitOutcome.state.lo)

        val mergedEntries = mergeNumberGuessEntries(
            state.recentGuesses,
            listOf(
                com.example.games.NumberGuessEntry(turnNo = 3, userId = "u1", guess = 35, result = "higher"),
                com.example.games.NumberGuessEntry(turnNo = 2, userId = "u2", guess = 68, result = "lower")
            )
        )
        assertEquals(listOf(1, 2, 3), mergedEntries.map { it.turnNo })

        assertEquals("Secret number was guessed!", mapNumberGuessEndReason("guessed"))
        assertEquals("40 turns finished with no winner.", mapNumberGuessEndReason("max_turns"))
        assertEquals("Not enough players joined this round.", mapNumberGuessEndReason("not_enough_players"))
        assertEquals("Players left before the round could finish.", mapNumberGuessEndReason("players_left"))
        assertEquals("Game timed out due to inactivity.", mapNumberGuessEndReason("abandoned"))
        assertEquals("This room has ended.", mapNumberGuessEndReason("room_ended"))
    }

    @Test
    fun errorExtraction_handlesPostgrestSqlState_andAll23Codes() {
        // PostgREST RPC RAISE EXCEPTION returns code=P0001 and message=<error_code>
        assertEquals(
            "already_played",
            extractRoomGameErrorCode("""{"code":"P0001","details":null,"hint":null,"message":"already_played"}""")
        )
        assertEquals(
            "join_closed",
            extractRoomGameErrorCode("""{"error":"join_closed"}""")
        )
        assertEquals(
            "number_taken",
            extractRoomGameErrorCode("""{"code":"P0001","message":"number_taken"}""")
        )

        val allCodes = listOf(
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
            "not_your_turn",
            "turn_expired",
            "invalid_guess",
            "number_taken",
            "unknown_game",
            "use_graded_submit"
        )
        for (code in allCodes) {
            val extracted = extractRoomGameErrorCode("""{"code":"P0001","message":"$code"}""")
            assertEquals(code, extracted)
            val outcome = mapGameErrorCodeToOutcome(extracted)
            assertFalse("Missing friendly message for $code", outcome.userMessage.isNullOrBlank())
        }
        assertEquals("VIP hosts only", mapGameErrorCodeToOutcome("vip_required").userMessage)
        assertEquals("Your run took too long", mapGameErrorCodeToOutcome("too_late").userMessage)
        assertEquals("Someone already said that number", mapGameErrorCodeToOutcome("number_taken").userMessage)
        assertEquals("Too slow, turn skipped", mapGameErrorCodeToOutcome("turn_expired").userMessage)
    }
}

