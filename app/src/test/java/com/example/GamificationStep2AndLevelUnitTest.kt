package com.example

import com.example.repository.LevelCacheHelper
import com.example.repository.Step2GamificationParser
import com.example.repository.UserLevelInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamificationStep2AndLevelUnitTest {

    private val uuid1 = "11111111-1111-4111-8111-111111111111"
    private val uuid2 = "22222222-2222-4222-8222-222222222222"
    private val uuid3 = "33333333-3333-4333-8333-333333333333"

    @Test
    fun `LevelCacheHelper validates UUIDs and rejects guest or malformed IDs`() {
        assertTrue(LevelCacheHelper.isValidUuid(uuid1))
        assertTrue(LevelCacheHelper.isValidUuid("  $uuid2  "))
        assertFalse(LevelCacheHelper.isValidUuid(null))
        assertFalse(LevelCacheHelper.isValidUuid(""))
        assertFalse(LevelCacheHelper.isValidUuid("guest"))
        assertFalse(LevelCacheHelper.isValidUuid("GUEST"))
        assertFalse(LevelCacheHelper.isValidUuid("firebase_uid_abc123"))
    }

    @Test
    fun `LevelCacheHelper respects 10-minute TTL and filters deduped and in-flight IDs`() {
        val now = 1_000_000L
        val fresh = UserLevelInfo(level = 4, title = "Mentor", glowColorHex = "#38BDF8", fetchedAtMs = now - 60_000L)
        val expired = UserLevelInfo(level = 2, title = "Explorer", glowColorHex = null, fetchedAtMs = now - LevelCacheHelper.CACHE_TTL_MS - 1L)

        assertTrue(LevelCacheHelper.isFresh(fresh, now))
        assertFalse(LevelCacheHelper.isFresh(expired, now))
        assertFalse(LevelCacheHelper.isFresh(null, now))

        val filtered = LevelCacheHelper.filterUncachedIds(
            requestedIds = listOf(uuid1, uuid2, uuid3, uuid3, "guest", "", "bad-uid"),
            cache = mapOf(uuid1 to fresh, uuid3 to expired),
            inFlightIds = setOf(uuid2),
            nowMs = now
        )
        assertEquals(listOf(uuid3), filtered)
    }

    @Test
    fun `LevelCacheHelper chunks batches into at most 100 IDs`() {
        val ids = (1..235).map { idx ->
            val suffix = idx.toString().padStart(12, '0')
            "11111111-1111-4111-8111-$suffix"
        }
        val chunks = LevelCacheHelper.chunkBatchIds(ids)
        assertEquals(3, chunks.size)
        assertEquals(100, chunks[0].size)
        assertEquals(100, chunks[1].size)
        assertEquals(35, chunks[2].size)
    }

    @Test
    fun `LevelCacheHelper parseBatchResponse handles null glow_color and missing IDs`() {
        val json = """
            {
              "$uuid1": { "level": 6, "title": "Fluency Guide", "glow_color": "#A78BFA" },
              "$uuid2": { "level": 1, "title": "Newbie", "glow_color": null }
            }
        """.trimIndent()
        val now = 500_000L
        val parsed = LevelCacheHelper.parseBatchResponse(json, listOf(uuid1, uuid2, uuid3), now)

        assertEquals(3, parsed.size)
        assertEquals(6, parsed[uuid1]?.level)
        assertEquals("Fluency Guide", parsed[uuid1]?.title)
        assertEquals("#A78BFA", parsed[uuid1]?.glowColorHex)

        assertEquals(1, parsed[uuid2]?.level)
        assertNull(parsed[uuid2]?.glowColorHex)

        // Missing ID cached as Lv 1 baseline
        assertEquals(1, parsed[uuid3]?.level)
        assertEquals("Newbie", parsed[uuid3]?.title)
        assertNull(parsed[uuid3]?.glowColorHex)
        assertEquals(now, parsed[uuid3]?.fetchedAtMs)
    }

    @Test
    fun `Step2GamificationParser parses check_achievements and get_my_badges`() {
        val checkRaw = """
            {
              "ok": true,
              "new_badges": [
                {
                  "code": "first_room",
                  "name": "First Conversation",
                  "description": "Joined your first voice room",
                  "icon_url": "https://cdn.example.com/b1.png"
                }
              ]
            }
        """.trimIndent()
        val unlocked = Step2GamificationParser.parseCheckAchievements(checkRaw)
        assertEquals(1, unlocked.size)
        assertEquals("first_room", unlocked[0].code)
        assertEquals("First Conversation", unlocked[0].name)

        val badgesRaw = """
            {
              "ok": true,
              "badges": [
                {
                  "code": "first_room",
                  "name": "First Conversation",
                  "description": "Joined your first voice room",
                  "icon_url": null,
                  "earned": true,
                  "awarded_at": "2026-12-03T10:00:00Z",
                  "progress": null
                },
                {
                  "code": "streak_7",
                  "name": "Week Warrior",
                  "description": "Reach a 7-day streak",
                  "icon_url": null,
                  "earned": false,
                  "awarded_at": null,
                  "progress": { "value": 3, "threshold": 7 }
                }
              ]
            }
        """.trimIndent()
        val badges = Step2GamificationParser.parseMyBadges(badgesRaw)
        assertNotNull(badges)
        badges!!
        assertEquals(2, badges.size)
        assertTrue(badges[0].earned)
        assertNull(badges[0].progressValue)
        assertFalse(badges[1].earned)
        assertEquals(3, badges[1].progressValue)
        assertEquals(7, badges[1].progressThreshold)
    }

    @Test
    fun `Step2GamificationParser parses chests and open_chest outcomes`() {
        val chestsRaw = """
            {
              "ok": true,
              "unopened": 2,
              "chests": [
                { "id": 101, "source": "level_up", "created_at": "2026-12-03T08:00:00Z" },
                { "id": 102, "source": "referral_welcome", "created_at": "2026-12-03T09:00:00Z" }
              ]
            }
        """.trimIndent()
        val state = Step2GamificationParser.parseMyChests(chestsRaw)
        assertNotNull(state)
        state!!
        assertEquals(2, state.unopenedCount)
        assertEquals(2, state.chests.size)
        assertEquals("Level up reward", Step2GamificationParser.chestSourceLabel(state.chests[0].source))
        assertEquals("Welcome gift", Step2GamificationParser.chestSourceLabel(state.chests[1].source))

        val openSuccess = """
            {
              "ok": true,
              "reward": { "label": "40 XP Boost", "type": "xp", "value": 40, "icon": "bolt" },
              "leveled_up": true,
              "unopened_left": 1
            }
        """.trimIndent()
        val okOutcome = Step2GamificationParser.parseOpenChest(openSuccess)!!
        assertTrue(okOutcome.ok)
        assertTrue(okOutcome.leveledUp)
        assertEquals(1, okOutcome.unopenedLeft)
        assertEquals("40 XP Boost", okOutcome.reward?.label)
        assertEquals("xp", okOutcome.reward?.type)

        val openFail = """{ "ok": false, "error": "chest_not_found" }"""
        val failOutcome = Step2GamificationParser.parseOpenChest(openFail)!!
        assertFalse(failOutcome.ok)
        assertEquals("chest_not_found", failOutcome.errorCode)
        assertEquals(
            "This chest was already opened. List refreshed.",
            Step2GamificationParser.chestErrorMessage(failOutcome.errorCode)
        )
    }

    @Test
    fun `Step2GamificationParser parses referrals, errors, and sanitizes 8-char codes`() {
        val refRaw = """
            {
              "ok": true,
              "enabled": true,
              "code": "ab12cd34",
              "referred_count": 3,
              "max_rewards": 20,
              "already_used_a_code": false,
              "can_enter_code": true
            }
        """.trimIndent()
        val info = Step2GamificationParser.parseMyReferral(refRaw)!!
        assertTrue(info.enabled)
        assertEquals("AB12CD34", info.code)
        assertEquals(3, info.referredCount)
        assertEquals(20, info.maxRewards)
        assertFalse(info.alreadyUsedACode)
        assertTrue(info.canEnterCode)

        val redeemOk = Step2GamificationParser.parseRedeemReferral("""{ "ok": true, "chests_for_you": 1 }""")!!
        assertTrue(redeemOk.ok)
        assertEquals(1, redeemOk.chestsForYou)

        val redeemErr = Step2GamificationParser.parseRedeemReferral("""{ "ok": false, "error": "own_code" }""")!!
        assertFalse(redeemErr.ok)
        assertEquals("You cannot use your own code.", Step2GamificationParser.referralErrorMessage(redeemErr.errorCode))
        assertEquals("Invite codes can only be used in your first days.", Step2GamificationParser.referralErrorMessage("too_late"))

        assertEquals("AB12CD34", Step2GamificationParser.sanitizeReferralInput(" ab-12_cd 3456 "))
    }
}
