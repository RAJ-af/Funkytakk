package com.example

import androidx.compose.ui.graphics.Color
import com.example.repository.DailyCheckinResult
import com.example.repository.GamificationJsonParser
import com.example.repository.GamificationNextLevel
import com.example.repository.GamificationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamificationUnitTest {

    @Test
    fun `parseDailyCheckin parses claimed checkin with streak bonus and level up`() {
        val raw = """
            {
              "ok": true,
              "claimed": true,
              "xp_gained": 60,
              "streak_bonus": true,
              "leveled_up": true,
              "coins_reward": 25,
              "xp": 110,
              "level": 3,
              "title": "Conversationalist",
              "glow_color": "#8BC34A",
              "next_level": { "level": 4, "title": "Mentor", "min_xp": 200 },
              "xp_into_level": 10,
              "xp_for_next": 90,
              "streak_days": 7,
              "best_streak": 12,
              "claimed_today": true
            }
        """.trimIndent()

        val parsed = GamificationJsonParser.parseDailyCheckin(raw)
        assertNotNull(parsed)
        parsed!!
        assertTrue(parsed.ok)
        assertTrue(parsed.claimed)
        assertEquals(60, parsed.xpGained)
        assertTrue(parsed.streakBonus)
        assertTrue(parsed.leveledUp)
        assertEquals(25, parsed.coinsReward)
        assertEquals(110, parsed.status.xp)
        assertEquals(3, parsed.status.level)
        assertEquals("Conversationalist", parsed.status.title)
        assertEquals("#8BC34A", parsed.status.glowColorHex)
        assertNotNull(parsed.status.nextLevel)
        assertEquals(4, parsed.status.nextLevel!!.level)
        assertEquals(10, parsed.status.xpIntoLevel)
        assertEquals(90, parsed.status.xpForNext)
        assertEquals(7, parsed.status.streakDays)
        assertEquals(12, parsed.status.bestStreak)
        assertTrue(parsed.status.claimedToday)
    }

    @Test
    fun `parseDailyCheckin handles already claimed and null glow or max level`() {
        val raw = """
            {
              "ok": true,
              "claimed": false,
              "xp_gained": 0,
              "streak_bonus": false,
              "leveled_up": false,
              "coins_reward": 0,
              "xp": 5000,
              "level": 20,
              "title": "Legend",
              "glow_color": null,
              "next_level": null,
              "xp_into_level": 0,
              "xp_for_next": null,
              "streak_days": 14,
              "best_streak": 14,
              "claimed_today": true
            }
        """.trimIndent()

        val parsed = GamificationJsonParser.parseDailyCheckin(raw)
        assertNotNull(parsed)
        parsed!!
        assertFalse(parsed.claimed)
        assertFalse(parsed.leveledUp)
        assertNull(parsed.status.glowColorHex)
        assertNull(parsed.status.nextLevel)
        assertNull(parsed.status.xpForNext)
        assertEquals(1.0f, GamificationJsonParser.computeProgressFraction(parsed.status), 0.001f)
    }

    @Test
    fun `parseStatus parses get_my_gamification payload accurately`() {
        val raw = """
            {
              "xp": 35,
              "level": 1,
              "title": "Newbie",
              "glow_color": null,
              "next_level": { "level": 2, "title": "Explorer", "min_xp": 50 },
              "xp_into_level": 35,
              "xp_for_next": 50,
              "streak_days": 2,
              "best_streak": 5,
              "claimed_today": false
            }
        """.trimIndent()

        val status = GamificationJsonParser.parseStatus(raw)
        assertNotNull(status)
        status!!
        assertEquals(35, status.xp)
        assertEquals(1, status.level)
        assertEquals("Newbie", status.title)
        assertNull(status.glowColorHex)
        assertFalse(status.claimedToday)
        assertEquals(0.70f, GamificationJsonParser.computeProgressFraction(status), 0.001f)
    }

    @Test
    fun `parseServerGlowColor handles valid hex and nulls safely`() {
        assertNull(GamificationJsonParser.parseServerGlowColor(null))
        assertNull(GamificationJsonParser.parseServerGlowColor(""))
        assertNull(GamificationJsonParser.parseServerGlowColor("not-a-color"))
        assertEquals(Color(0xFF8BC34A), GamificationJsonParser.parseServerGlowColor("#8BC34A"))
        assertEquals(Color(0xFF22D3EE), GamificationJsonParser.parseServerGlowColor("22D3EE"))
    }

    @Test
    fun `computeProgressFraction clamps bounds cleanly`() {
        val zero = GamificationStatus(
            xp = 0,
            level = 1,
            xpIntoLevel = 0,
            xpForNext = 50,
            nextLevel = GamificationNextLevel(2, "Explorer", 50)
        )
        assertEquals(0f, GamificationJsonParser.computeProgressFraction(zero), 0.001f)

        val max = GamificationStatus(
            xp = 999,
            level = 10,
            xpIntoLevel = 0,
            xpForNext = null,
            nextLevel = null
        )
        assertEquals(1f, GamificationJsonParser.computeProgressFraction(max), 0.001f)
    }

    @Test
    fun `daily streak guard prevents showing celebration twice on same IST day`() {
        val claimedResult = DailyCheckinResult(
            ok = true,
            claimed = true,
            xpGained = 20,
            streakBonus = false,
            leveledUp = false,
            coinsReward = 0,
            status = GamificationStatus(streakDays = 4, claimedToday = true)
        )
        val today = "2026-12-05"
        assertTrue(com.example.repository.DailyStreakGuard.shouldCheckServerToday(null, today))
        assertTrue(com.example.repository.DailyStreakGuard.shouldCheckServerToday("2026-12-04", today))
        assertFalse(com.example.repository.DailyStreakGuard.shouldCheckServerToday(today, today))

        // First claim of today shows celebration
        assertTrue(com.example.repository.DailyStreakGuard.shouldShowStreakCelebration(claimedResult, null, today))
        assertTrue(com.example.repository.DailyStreakGuard.shouldShowStreakCelebration(claimedResult, "2026-12-04", today))
        // Already shown today -> never shows again
        assertFalse(com.example.repository.DailyStreakGuard.shouldShowStreakCelebration(claimedResult, today, today))
        // Server says claimed=false (already claimed earlier on another device/session) -> never shows
        assertFalse(
            com.example.repository.DailyStreakGuard.shouldShowStreakCelebration(
                claimedResult.copy(claimed = false),
                null,
                today
            )
        )
    }

    @Test
    fun `streak calendar strip computes 4-day rolling letters and highlights today`() {
        val fridayStreak4 = com.example.ui.components.StreakCalendarStripHelper.computeDaySlots(
            streakDays = 4,
            todayCalendarDay = java.util.Calendar.FRIDAY,
            windowSize = 4
        )
        assertEquals(listOf("T", "W", "T", "F"), fridayStreak4.map { it.letter })
        assertTrue(fridayStreak4.all { it.completed })
        assertEquals(listOf(false, false, false, true), fridayStreak4.map { it.isToday })

        val mondayStreak1 = com.example.ui.components.StreakCalendarStripHelper.computeDaySlots(
            streakDays = 1,
            todayCalendarDay = java.util.Calendar.MONDAY,
            windowSize = 4
        )
        assertEquals(listOf("F", "S", "S", "M"), mondayStreak1.map { it.letter })
        assertEquals(listOf(false, false, false, true), mondayStreak1.map { it.completed })
        assertEquals(listOf(false, false, false, true), mondayStreak1.map { it.isToday })
    }
}

