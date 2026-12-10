package com.example

import com.example.ui.chat.ChatTimelineSafetyHelper
import com.example.ui.screens.home.tabs.SelfProfileDecisionHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatAndProfileReliabilityUnitTest {

    private data class FakeMsg(
        val id: String,
        val clientId: String?,
        val timestamp: Long,
        val source: String
    )

    @Test
    fun mergeAndDeduplicateMessages_prefersPrimaryOverOptimisticWithSameClientId() {
        val persisted = FakeMsg(id = "room-1", clientId = "cid-abc", timestamp = 1000L, source = "room")
        val optimisticSameCid = FakeMsg(id = "opt-1", clientId = "cid-abc", timestamp = 999L, source = "opt")
        val optimisticDifferent = FakeMsg(id = "opt-2", clientId = "cid-xyz", timestamp = 1200L, source = "opt")

        val merged = ChatTimelineSafetyHelper.mergeAndDeduplicateMessages(
            primary = listOf(persisted),
            secondary = listOf(optimisticSameCid, optimisticDifferent),
            idSelector = { it.id },
            clientIdSelector = { it.clientId },
            timestampSelector = { it.timestamp }
        )

        assertEquals(2, merged.size)
        assertEquals("room-1", merged[0].id)
        assertEquals("room", merged[0].source)
        assertEquals("opt-2", merged[1].id)
    }

    @Test
    fun mergeAndDeduplicateMessages_deduplicatesByIdAndSortsChronologically() {
        val m2 = FakeMsg(id = "m2", clientId = null, timestamp = 2000L, source = "room")
        val m1 = FakeMsg(id = "m1", clientId = "", timestamp = 1000L, source = "room")
        val dupM1 = FakeMsg(id = "m1", clientId = null, timestamp = 1000L, source = "opt")

        val merged = ChatTimelineSafetyHelper.mergeAndDeduplicateMessages(
            primary = listOf(m2, m1),
            secondary = listOf(dupM1),
            idSelector = { it.id },
            clientIdSelector = { it.clientId },
            timestampSelector = { it.timestamp }
        )

        assertEquals(listOf("m1", "m2"), merged.map { it.id })
    }

    @Test
    fun uniqueTimelineKey_disambiguatesRepeatedDateHeadersAndBlankKeys() {
        val seen = HashSet<String>()
        assertEquals("date_Today", ChatTimelineSafetyHelper.uniqueTimelineKey("date_Today", seen))
        assertEquals("date_Today_#2", ChatTimelineSafetyHelper.uniqueTimelineKey("date_Today", seen))
        assertEquals("date_Today_#3", ChatTimelineSafetyHelper.uniqueTimelineKey("date_Today", seen))
        assertEquals("item", ChatTimelineSafetyHelper.uniqueTimelineKey("", seen))
        assertEquals("item_#2", ChatTimelineSafetyHelper.uniqueTimelineKey("   ", seen))
        assertEquals(5, seen.size)
    }

    @Test
    fun selfProfileDecisionHelper_doesNotFailOnEmptySuccessOrUsableFallback() {
        // Empty 200 response without failure exception should fall back instead of throwing generic error
        assertFalse(
            SelfProfileDecisionHelper.shouldFailWithoutFallback(
                hasPrimaryRow = false,
                hasDiscoverableRow = false,
                hasExistingPayload = false,
                hasRemoteFailure = false,
                hasUsableFallback = false
            )
        )

        // Remote error when user has valid fallback identity should still render gracefully
        assertFalse(
            SelfProfileDecisionHelper.shouldFailWithoutFallback(
                hasPrimaryRow = false,
                hasDiscoverableRow = false,
                hasExistingPayload = false,
                hasRemoteFailure = true,
                hasUsableFallback = true
            )
        )

        // Genuine failure with zero cached/fallback identity should surface retry card
        assertTrue(
            SelfProfileDecisionHelper.shouldFailWithoutFallback(
                hasPrimaryRow = false,
                hasDiscoverableRow = false,
                hasExistingPayload = false,
                hasRemoteFailure = true,
                hasUsableFallback = false
            )
        )
    }

    @Test
    fun selfProfileDecisionHelper_validatesFallbackIdentity() {
        assertFalse(SelfProfileDecisionHelper.hasUsableFallbackIdentity("guest", "Guest", "guest"))
        assertFalse(SelfProfileDecisionHelper.hasUsableFallbackIdentity("", "Alice", "alice"))
        assertFalse(SelfProfileDecisionHelper.hasUsableFallbackIdentity("uid-123", "", null))
        assertTrue(SelfProfileDecisionHelper.hasUsableFallbackIdentity("uid-123", null, "alice"))
        assertTrue(SelfProfileDecisionHelper.hasUsableFallbackIdentity("uid-123", "Alice", null))
    }
}
