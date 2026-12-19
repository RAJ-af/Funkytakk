package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.realtime.AblyManager
import com.example.repository.BlockRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GhostModeRepositoryTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        GhostModeRepository.resetForLogout(context)
        AppFlagsRepository.init(context)
        AppFlagsRepository.clearDebugOverrides()
        ChatPreferencesManager.resetForLogout()
        BlockRepository.resetForLogout()
        AblyManager.resetTypingStateForTest()
    }

    @After
    fun tearDown() {
        GhostModeRepository.resetForLogout(context)
        AppFlagsRepository.clearDebugOverrides()
        ChatPreferencesManager.resetForLogout()
        BlockRepository.resetForLogout()
        SupabaseSessionManager.clearSession(context)
        AblyManager.resetTypingStateForTest()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun parseGhostModeJson_parsesActiveAndExpiredVipStates() {
        val activeJson = """
            {
              "feature_enabled": true,
              "requires_vip": true,
              "can_use": true,
              "enabled": true,
              "active": true,
              "since": "2026-12-17T10:15:30Z"
            }
        """.trimIndent()
        val active = GhostModeRepository.parseGhostModeJson(activeJson)
        assertEquals(true, active?.featureEnabled)
        assertEquals(true, active?.requiresVip)
        assertEquals(true, active?.canUse)
        assertEquals(true, active?.enabled)
        assertEquals(true, active?.active)
        assertEquals("2026-12-17T10:15:30Z", active?.since)

        val expiredVipJson = """
            {
              "feature_enabled": true,
              "requires_vip": true,
              "can_use": false,
              "enabled": true,
              "active": false,
              "since": null
            }
        """.trimIndent()
        val expired = GhostModeRepository.parseGhostModeJson(expiredVipJson)
        assertEquals(true, expired?.featureEnabled)
        assertEquals(true, expired?.requiresVip)
        assertEquals(false, expired?.canUse)
        assertEquals(true, expired?.enabled)
        assertEquals(false, expired?.active)
        assertNull(expired?.since)

        assertNull(GhostModeRepository.parseGhostModeJson(null))
        assertNull(GhostModeRepository.parseGhostModeJson("not-json"))
    }

    @Test
    fun parseSetGhostModeError_mapsVipDisabledAndUnauth() {
        assertEquals(
            GhostModeSetResult.VipRequired,
            GhostModeRepository.parseSetGhostModeError(400, """{"message":"vip_required"}""")
        )
        assertEquals(
            GhostModeSetResult.GhostDisabled,
            GhostModeRepository.parseSetGhostModeError(400, """{"message":"ghost_disabled"}""")
        )
        assertEquals(
            GhostModeSetResult.Unauthenticated,
            GhostModeRepository.parseSetGhostModeError(401, """{"message":"unauthenticated"}""")
        )
    }

    @Test
    fun ghostActive_suppressesTypingReadReceiptsAndPresence() {
        AppFlagsRepository.setDebugChatAblyOverride(true)
        ChatPreferencesManager.setReadReceiptsEnabled(context, true)
        SupabaseSessionManager.setSession(
            context = context,
            accessToken = "tok",
            userId = "11111111-1111-1111-1111-111111111111"
        )
        val peerId = "22222222-2222-2222-2222-222222222222"

        GhostModeRepository.setStateForTest(
            GhostModeState(
                featureEnabled = true,
                requiresVip = false,
                canUse = true,
                enabled = true,
                active = true,
                since = "2026-12-17T10:15:30Z"
            )
        )

        assertTrue(GhostModeRepository.shouldSuppressAblyPresence())
        assertTrue(GhostModeRepository.shouldSuppressTypingIndicator())
        assertTrue(GhostModeRepository.shouldSuppressReadReceipts())
        assertFalse(AblyManager.shouldAllowPresencePublish())
        assertFalse(AblyManager.sendTyping(context, peerId, nowMs = 10_000L))

        AblyManager.publishReadAsync(context, peerId, upToCid = "cid_1", cids = listOf("cid_1"))
        assertTrue(AblyManager.pendingReadsSnapshot().isEmpty())

        // Once Ghost Mode is inactive (e.g., off or VIP expired), outbound signals resume normally
        GhostModeRepository.setStateForTest(
            GhostModeState(
                featureEnabled = true,
                requiresVip = true,
                canUse = false,
                enabled = true,
                active = false,
                since = null
            )
        )
        assertFalse(GhostModeRepository.shouldSuppressAblyPresence())
        assertFalse(GhostModeRepository.shouldSuppressTypingIndicator())
        assertFalse(GhostModeRepository.shouldSuppressReadReceipts())
        assertTrue(AblyManager.shouldAllowPresencePublish())
        assertTrue(AblyManager.sendTyping(context, peerId, nowMs = 20_000L))
    }
}
