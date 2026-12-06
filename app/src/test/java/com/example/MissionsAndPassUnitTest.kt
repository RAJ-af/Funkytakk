package com.example

import com.example.repository.MissionsAndPassParser
import com.example.repository.PassTierStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MissionsAndPassUnitTest {

    @Test
    fun `parseDailyMissions handles active season and null season`() {
        val activeJson = """
            {
              "ok": true,
              "day": "2026-12-04",
              "season": { "id": 1, "title": "Spanish Season 1", "language": "Spanish" },
              "missions": [
                {
                  "code": "join_room",
                  "title": "Join a Spanish room",
                  "target": 1,
                  "progress": 1,
                  "done": true,
                  "claimed": false,
                  "xp": 10,
                  "pass_xp": 30
                },
                {
                  "code": "speak_minutes",
                  "title": "Spend 10 minutes speaking",
                  "target": 10,
                  "progress": 4,
                  "done": false,
                  "claimed": false,
                  "xp": 20,
                  "pass_xp": 50
                },
                {
                  "code": "daily_checkin",
                  "title": "Check in today",
                  "target": 1,
                  "progress": 1,
                  "done": true,
                  "claimed": true,
                  "xp": 5,
                  "pass_xp": 15
                }
              ]
            }
        """.trimIndent()

        val parsed = MissionsAndPassParser.parseDailyMissions(activeJson)
        assertNotNull(parsed)
        assertEquals("2026-12-04", parsed!!.day)
        assertEquals("Spanish Season 1", parsed.season?.title)
        assertEquals("Spanish", parsed.season?.language)
        assertEquals(3, parsed.missions.size)
        assertEquals(2, parsed.completedCount)
        assertEquals(1, parsed.claimableCount)
        assertEquals(0.4f, parsed.missions[1].progressFraction, 0.001f)
        assertTrue(parsed.missions[2].claimed)

        val noSeasonJson = """
            {
              "ok": true,
              "day": "2026-12-05",
              "season": null,
              "missions": []
            }
        """.trimIndent()
        val parsedNoSeason = MissionsAndPassParser.parseDailyMissions(noSeasonJson)
        assertNotNull(parsedNoSeason)
        assertNull(parsedNoSeason!!.season)
        assertTrue(parsedNoSeason.missions.isEmpty())
    }

    @Test
    fun `parseClaimMission parses success and error responses`() {
        val okRaw = """{ "ok": true, "xp": 15, "pass_xp": 30, "leveled_up": true }"""
        val ok = MissionsAndPassParser.parseClaimMission(okRaw)
        assertNotNull(ok)
        assertTrue(ok!!.ok)
        assertEquals(15, ok.xp)
        assertEquals(30, ok.passXp)
        assertTrue(ok.leveledUp)

        val errRaw = """{ "ok": false, "error": "not_completed" }"""
        val err = MissionsAndPassParser.parseClaimMission(errRaw)
        assertNotNull(err)
        assertFalse(err!!.ok)
        assertEquals("not_completed", err.errorCode)
    }

    @Test
    fun `parseLanguagePass handles inactive, live, and ended grace period states`() {
        val inactiveRaw = """{ "ok": true, "active": false }"""
        val inactive = MissionsAndPassParser.parseLanguagePass(inactiveRaw)
        assertNotNull(inactive)
        assertFalse(inactive!!.active)
        assertFalse(inactive.live)

        val activeRaw = """
            {
              "ok": true,
              "active": true,
              "live": true,
              "season": {
                "id": 7,
                "code": "jp_s1",
                "title": "Japanese Season 1",
                "language": "Japanese",
                "starts_at": "2026-12-01T00:00:00Z",
                "ends_at": "2026-12-31T00:00:00Z",
                "seconds_left": 1051200
              },
              "pass_xp": 250,
              "tier": 2,
              "tier_xp": 120,
              "max_tier": 20,
              "xp_into_tier": 60,
              "tiers": [
                { "tier": 2, "reward_type": "chest", "reward_value": 1, "reward_label": "Mystery Chest", "status": "claimable" },
                { "tier": 1, "reward_type": "xp", "reward_value": 25, "reward_label": "+25 XP", "status": "claimed" },
                { "tier": 3, "reward_type": "coins", "reward_value": 50, "reward_label": "+50 Coins", "status": "locked" }
              ]
            }
        """.trimIndent()
        val active = MissionsAndPassParser.parseLanguagePass(activeRaw)
        assertNotNull(active)
        assertTrue(active!!.active)
        assertTrue(active.live)
        assertEquals("Japanese Season 1", active.season?.title)
        assertEquals("Japanese", active.season?.language)
        assertEquals(2, active.tier)
        assertEquals(0.5f, active.tierProgressFraction, 0.001f)
        assertEquals(1, active.claimableCount)
        // Sorted by tier ascending
        assertEquals(listOf(1, 2, 3), active.tiers.map { it.tier })
        assertEquals(PassTierStatus.CLAIMED, active.tiers[0].status)
        assertEquals(PassTierStatus.CLAIMABLE, active.tiers[1].status)
        assertEquals(PassTierStatus.LOCKED, active.tiers[2].status)

        val graceRaw = """
            {
              "ok": true,
              "active": true,
              "live": false,
              "season": { "id": 7, "code": "jp_s1", "title": "Japanese Season 1", "language": "Japanese", "seconds_left": 0 },
              "pass_xp": 250,
              "tier": 2,
              "tier_xp": 120,
              "max_tier": 20,
              "xp_into_tier": 60,
              "tiers": [
                { "tier": 2, "reward_type": "badge", "reward_value": 1, "reward_label": "Season Badge", "status": "claimable" }
              ]
            }
        """.trimIndent()
        val grace = MissionsAndPassParser.parseLanguagePass(graceRaw)
        assertNotNull(grace)
        assertTrue(grace!!.active)
        assertFalse(grace.live)
        assertEquals(1, grace.claimableCount)
    }

    @Test
    fun `parseClaimPassTier parses reward and errors`() {
        val okRaw = """
            {
              "ok": true,
              "tier": 2,
              "reward": { "type": "chest", "value": 1, "label": "Mystery Chest" },
              "leveled_up": false
            }
        """.trimIndent()
        val ok = MissionsAndPassParser.parseClaimPassTier(okRaw)
        assertNotNull(ok)
        assertTrue(ok!!.ok)
        assertEquals(2, ok.tier)
        assertEquals("chest", ok.reward?.type)
        assertEquals("Mystery Chest", ok.reward?.label)
        assertFalse(ok.leveledUp)

        val errRaw = """{ "ok": false, "error": "tier_not_reached" }"""
        val err = MissionsAndPassParser.parseClaimPassTier(errRaw)
        assertNotNull(err)
        assertFalse(err!!.ok)
        assertEquals("tier_not_reached", err.errorCode)
    }

    @Test
    fun `formatSecondsLeft renders days hours minutes and ended cleanly`() {
        assertEquals("Ended", MissionsAndPassParser.formatSecondsLeft(5000L, live = false))
        assertEquals("Ended", MissionsAndPassParser.formatSecondsLeft(0L, live = true))
        assertEquals("12d 4h left", MissionsAndPassParser.formatSecondsLeft((12L * 24 + 4) * 3600L, live = true))
        assertEquals("5h 30m left", MissionsAndPassParser.formatSecondsLeft((5L * 60 + 30) * 60L, live = true))
        assertEquals("18m left", MissionsAndPassParser.formatSecondsLeft(18L * 60L, live = true))
    }
}
