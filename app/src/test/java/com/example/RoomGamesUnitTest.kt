package com.example

import com.example.games.FruitSliceEngine
import com.example.games.FruitSliceScoreTracker
import com.example.games.Mulberry32
import com.example.games.RoomGameRegistry
import com.example.games.computeAlreadyElapsedMs
import com.example.games.extractRoomGameErrorCode
import com.example.games.mapGameErrorCodeToOutcome
import com.example.games.parseFinalizeRoomGamePayload
import com.example.games.parseJoinedRoomGamePayload
import com.example.games.parseRoomGameSessionsArray
import com.example.games.parseRoomGameTypesJson
import com.example.games.parseStartRoomGamePayload
import com.example.games.parseSubmitScoreResult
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
    fun parsers_filterFreeSupportedGames_andParseSessionsAndResults() {
        val typesRaw = """
            [
              {"key":"reflex_slice","title":"Fruit Slice","tier":"free","mode":"score","grading":"client","duration_seconds":15,"max_score":3000,"enabled":true,"sort_order":1},
              {"key":"number_guess","title":"Number Guess","tier":"free","mode":"turn","duration_seconds":15,"max_score":100,"enabled":true,"sort_order":2},
              {"key":"emoji_song","title":"Emoji Song Guess","tier":"premium","mode":"score","grading":"server","duration_seconds":96,"max_score":1200,"enabled":true,"sort_order":3}
            ]
        """.trimIndent()
        val parsedTypes = parseRoomGameTypesJson(typesRaw)
        assertEquals(1, parsedTypes.size)
        assertEquals("reflex_slice", parsedTypes.first().key)
        assertTrue(RoomGameRegistry.isSupported(parsedTypes.first().key))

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
    fun errorExtraction_handlesPostgrestSqlState_andAll16Codes() {
        // PostgREST RPC RAISE EXCEPTION returns code=P0001 and message=<error_code>
        assertEquals(
            "already_played",
            extractRoomGameErrorCode("""{"code":"P0001","details":null,"hint":null,"message":"already_played"}""")
        )
        assertEquals(
            "join_closed",
            extractRoomGameErrorCode("""{"error":"join_closed"}""")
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
            "too_early",
            "too_late",
            "unknown_game"
        )
        for (code in allCodes) {
            val extracted = extractRoomGameErrorCode("""{"code":"P0001","message":"$code"}""")
            assertEquals(code, extracted)
            val outcome = mapGameErrorCodeToOutcome(extracted)
            assertFalse("Missing friendly message for $code", outcome.userMessage.isNullOrBlank())
        }
    }
}
