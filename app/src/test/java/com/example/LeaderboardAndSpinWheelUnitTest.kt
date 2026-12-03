package com.example

import com.example.leaderboard.LeaderboardBoardResult
import com.example.leaderboard.LeaderboardRepository
import com.example.store.SpinWheelRepository
import com.example.store.SpinWheelResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LeaderboardAndSpinWheelUnitTest {

    @Test
    fun `parseBoardsJson handles dynamic arbitrary tabs in server order`() {
        val raw = """
            [
              { "id": 12, "title": "Popular", "metric": "followers", "period": "all_time" },
              { "id": 27, "title": "Weekend Champions", "metric": "minutes_in_rooms", "period": "weekly" },
              { "id": 5, "title": "Most Logins", "metric": "logins", "period": "all_time" }
            ]
        """.trimIndent()

        val boards = LeaderboardRepository.parseBoardsJson(raw)
        assertEquals(3, boards.size)
        assertEquals(12L, boards[0].id)
        assertEquals("Popular", boards[0].title)
        assertEquals("Weekend Champions", boards[1].title)
        assertEquals(5L, boards[2].id)
    }

    @Test
    fun `parseBoardsJson returns empty list on empty or invalid payload`() {
        assertTrue(LeaderboardRepository.parseBoardsJson("[]").isEmpty())
        assertTrue(LeaderboardRepository.parseBoardsJson("invalid").isEmpty())
    }

    @Test
    fun `parseLeaderboardJson preserves server ranks and scores with fewer than 3 rows`() {
        val raw = """
            {
              "ok": true,
              "board": { "id": 12, "title": "Popular", "metric": "followers", "period": "all_time" },
              "generated_at": "2026-12-03T10:00:00Z",
              "rows": [
                { "rank": 1, "user_id": "u1", "username": "alice", "profile_name": "Alice Wonder", "avatar_url": "", "score": 420, "followers": 1 },
                { "rank": 2, "user_id": "u2", "username": "bob", "profile_name": "Bob", "avatar_url": "https://cdn/bob.png", "score": 310, "followers": 0 }
              ]
            }
        """.trimIndent()

        val parsed = LeaderboardRepository.parseLeaderboardJson(raw)
        assertTrue(parsed is LeaderboardBoardResult.Success)
        val success = parsed as LeaderboardBoardResult.Success
        assertEquals(2, success.rows.size)
        assertEquals(1, success.rows[0].rank)
        assertEquals("Alice Wonder", success.rows[0].displayName)
        assertEquals("alice", success.rows[0].username)
        assertEquals(420L, success.rows[0].score)
        assertEquals(1, success.rows[0].followers)
        assertEquals(2, success.rows[1].rank)
        assertEquals("https://cdn/bob.png", success.rows[1].avatarUrl)
    }

    @Test
    fun `parseLeaderboardJson detects board_not_found error`() {
        val raw = """{ "ok": false, "error": "board_not_found" }"""
        val parsed = LeaderboardRepository.parseLeaderboardJson(raw)
        assertEquals(LeaderboardBoardResult.BoardNotFound, parsed)
    }

    @Test
    fun `formatFollowersCount uses singular only for 1`() {
        assertEquals("0 followers", LeaderboardRepository.formatFollowersCount(0))
        assertEquals("1 follower", LeaderboardRepository.formatFollowersCount(1))
        assertEquals("2 followers", LeaderboardRepository.formatFollowersCount(2))
        assertEquals("0 followers", LeaderboardRepository.formatFollowersCount(-3))
    }

    @Test
    fun `parseSpinWheelJson parses closed and open payloads and nullable colors`() {
        val raw = """
            {
              "ok": true,
              "code": "special_offers",
              "title": "Lucky Weekend Offers",
              "is_open": true,
              "closed_title": "Custom Closed Title",
              "closed_message": "Come back later",
              "spins_per_day": 3,
              "spins_used_today": 1,
              "spins_left": 2,
              "items": [
                { "id": 3, "label": "50% OFF", "icon": "coin", "color": null },
                { "id": 4, "label": "+100", "icon": "heart", "color": "#FF5588" },
                { "id": 5, "label": "Mystery", "icon": "unknown_icon", "color": "#22C55E" }
              ]
            }
        """.trimIndent()

        val cfg = SpinWheelRepository.parseSpinWheelJson(raw)
        assertNotNull(cfg)
        requireNotNull(cfg)
        assertTrue(cfg.isOpen)
        assertEquals("Lucky Weekend Offers", cfg.title)
        assertEquals(2, cfg.spinsLeft)
        assertEquals(3, cfg.items.size)
        assertEquals("50% OFF", cfg.items[0].label)
        assertNull(cfg.items[0].colorHex)
        assertEquals("heart", cfg.items[1].icon)
        assertEquals("#FF5588", cfg.items[1].colorHex)
    }

    @Test
    fun `parseSpinResultJson parses success and all server error codes`() {
        val okRaw = """
            {
              "ok": true,
              "item": {
                "id": 9,
                "label": "+250",
                "icon": "bolt",
                "color": "#FACC15",
                "reward_type": "coins",
                "reward_value": 250
              },
              "index": 4,
              "spins_left": 0
            }
        """.trimIndent()

        val okRes = SpinWheelRepository.parseSpinResultJson(okRaw)
        assertTrue(okRes is SpinWheelResult.Success)
        val success = okRes as SpinWheelResult.Success
        assertEquals(4, success.index)
        assertEquals(0, success.spinsLeft)
        assertEquals("coins", success.item.rewardType)
        assertEquals(250, success.item.rewardValue)

        assertEquals(
            SpinWheelResult.WheelClosed,
            SpinWheelRepository.parseSpinResultJson("""{"ok":false,"error":"wheel_closed"}""")
        )
        assertEquals(
            SpinWheelResult.DailyLimit,
            SpinWheelRepository.parseSpinResultJson("""{"ok":false,"error":"daily_limit"}""")
        )
        assertEquals(
            SpinWheelResult.WheelNotReady,
            SpinWheelRepository.parseSpinResultJson("""{"ok":false,"error":"wheel_not_ready"}""")
        )
        val unknown = SpinWheelRepository.parseSpinResultJson("""{"ok":false,"error":"unexpected"}""")
        assertTrue(unknown is SpinWheelResult.Error)
        assertFalse((unknown as SpinWheelResult.Error).message.isBlank())
    }

    @Test
    fun `formatSpinRewardMessage formats all reward types per spec`() {
        assertEquals(
            "You won +100 coins!",
            SpinWheelRepository.formatSpinRewardMessage("coins", 100)
        )
        assertEquals(
            "40% off your next coin purchase (valid 7 days)",
            SpinWheelRepository.formatSpinRewardMessage("discount_percent", 40)
        )
        assertEquals(
            "3x coins on your next purchase (valid 7 days)",
            SpinWheelRepository.formatSpinRewardMessage("coin_multiplier", 3)
        )
        assertEquals(
            "Better luck next time",
            SpinWheelRepository.formatSpinRewardMessage("nothing", 0)
        )
    }

    @Test
    fun `computeTargetRotation aligns every slice index under top pointer at -90 degrees`() {
        for (count in 2..12) {
            val sweep = 360f / count.toFloat()
            for (targetIdx in 0 until count) {
                val targetRot = SpinWheelRepository.computeTargetRotation(
                    currentRotationDeg = 137.5f,
                    targetIndex = targetIdx,
                    sliceCount = count,
                    extraTurns = 6
                )
                val finalScreenAngle = (-90f + targetIdx * sweep + targetRot)
                val normalized = (((finalScreenAngle + 90f) % 360f) + 360f) % 360f
                val distFromTop = minOf(normalized, 360f - normalized)
                assertTrue(
                    "Expected slice $targetIdx/$count to land at -90deg top pointer, offset=$distFromTop",
                    abs(distFromTop) < 0.01f
                )
            }
        }
    }

    @Test
    fun `parseHexColorArgbOrNull parses valid 6 and 8 digit hex codes`() {
        assertEquals(0xFFFF5588L, SpinWheelRepository.parseHexColorArgbOrNull("#FF5588"))
        assertEquals(0x8022C55EL, SpinWheelRepository.parseHexColorArgbOrNull("8022C55E"))
        assertNull(SpinWheelRepository.parseHexColorArgbOrNull(null))
        assertNull(SpinWheelRepository.parseHexColorArgbOrNull("not-hex"))
    }
}
