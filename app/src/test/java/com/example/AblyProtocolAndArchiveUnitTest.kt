package com.example

import com.example.realtime.AblyProtocolHelper
import com.example.ui.screens.home.models.DirectChat
import com.example.ui.screens.home.tabs.splitArchivedConversations
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AblyProtocolAndArchiveUnitTest {

    @Test
    fun ablyProtocolHelper_normalizesChannelsAndIncludesAllFourEvents() {
        assertEquals(
            setOf("msg", "typing", "ack", "read"),
            AblyProtocolHelper.ALL_EVENT_NAMES.toSet()
        )
        assertEquals(
            "inbox:550e8400-e29b-41d4-a716-446655440000",
            AblyProtocolHelper.formatInboxChannel("  550E8400-E29B-41D4-A716-446655440000 ")
        )
        assertEquals("", AblyProtocolHelper.formatInboxChannel("   "))
        assertEquals("abc-123", AblyProtocolHelper.normalizeUid(" ABC-123 "))
    }

    @Test
    fun ablyProtocolHelper_readPayloadRoundTripCapsAndMergesOfflineBatches() {
        val raw = AblyProtocolHelper.buildReadPayloadJson(
            upToCid = "cid_3",
            cids = listOf("cid_1", " cid_2 ", "cid_1", "", "cid_3")
        )
        val parsed = AblyProtocolHelper.parseReadPayload(JSONObject(raw))
        assertNotNull(parsed)
        assertEquals("cid_3", parsed!!.upToCid)
        assertEquals(listOf("cid_1", "cid_2", "cid_3"), parsed.cids)

        // Falls back to legacy `cid` field if `upToCid` is absent
        val legacy = AblyProtocolHelper.parseReadPayload(JSONObject("""{"cid":"cid_legacy"}"""))
        assertNotNull(legacy)
        assertEquals("cid_legacy", legacy!!.upToCid)
        assertEquals(listOf("cid_legacy"), legacy.cids)

        // Caps at MAX_READ_BATCH_CIDS keeping the most recent items
        val overCap = (1..75).map { "m_$it" }
        val cappedJson = AblyProtocolHelper.buildReadPayloadJson(upToCid = "m_75", cids = overCap)
        val cappedParsed = AblyProtocolHelper.parseReadPayload(JSONObject(cappedJson))!!
        assertEquals(AblyProtocolHelper.MAX_READ_BATCH_CIDS, cappedParsed.cids.size)
        assertEquals("m_26", cappedParsed.cids.first())
        assertEquals("m_75", cappedParsed.cids.last())

        // Offline pending queue coalesces multiple messages while offline
        val step1 = AblyProtocolHelper.mergePendingRead(null, upToCid = "c1", cids = listOf("c1"))
        val step2 = AblyProtocolHelper.mergePendingRead(step1, upToCid = "c3", cids = listOf("c2", "c3"))
        assertNotNull(step2)
        assertEquals("c3", step2!!.upToCid)
        assertEquals(listOf("c1", "c2", "c3"), step2.cids)
        assertNull(AblyProtocolHelper.mergePendingRead(null, upToCid = " ", cids = emptyList()))
    }

    @Test
    fun ablyProtocolHelper_enforcesMonotonicStatusAndReadReceiptsToggleMask() {
        assertTrue(AblyProtocolHelper.canAdvanceOutgoingStatus("SENDING", "SENT"))
        assertTrue(AblyProtocolHelper.canAdvanceOutgoingStatus("SENT", "DELIVERED"))
        assertTrue(AblyProtocolHelper.canAdvanceOutgoingStatus("DELIVERED", "READ"))
        assertTrue(AblyProtocolHelper.canAdvanceOutgoingStatus("SENT", "READ"))

        // READ must never revert back to DELIVERED, SENT, or SENDING
        assertFalse(AblyProtocolHelper.canAdvanceOutgoingStatus("READ", "DELIVERED"))
        assertFalse(AblyProtocolHelper.canAdvanceOutgoingStatus("READ", "SENT"))
        assertFalse(AblyProtocolHelper.canAdvanceOutgoingStatus("READ", "SENDING"))
        assertFalse(AblyProtocolHelper.canAdvanceOutgoingStatus("DELIVERED", "SENT"))

        // Privacy Read Receipts switch masks READ -> DELIVERED when OFF
        assertEquals("READ", AblyProtocolHelper.effectiveOutgoingDisplayStatus("READ", readReceiptsEnabled = true))
        assertEquals("DELIVERED", AblyProtocolHelper.effectiveOutgoingDisplayStatus("READ", readReceiptsEnabled = false))
        assertEquals("DELIVERED", AblyProtocolHelper.effectiveOutgoingDisplayStatus("DELIVERED", readReceiptsEnabled = false))
        assertEquals("SENT", AblyProtocolHelper.effectiveOutgoingDisplayStatus("SENT", readReceiptsEnabled = false))
    }

    @Test
    fun splitArchivedConversations_movesBetweenActiveAndArchivedLists() {
        val c1 = DirectChat("chat_1", "Alice", "", "Hi", "10:00", 1, "online", "en")
        val c2 = DirectChat("chat_2", "Bob", "", "Hey", "10:05", 0, "offline", "es")
        val c3 = DirectChat("group_3", "Study Group", "", "Yo", "10:10", 2, "online", "Group")
        val all = listOf(c1, c2, c3)

        val (active1, archived1) = splitArchivedConversations(all, setOf("chat_2", "group_3"))
        assertEquals(listOf("chat_1"), active1.map { it.id })
        assertEquals(listOf("chat_2", "group_3"), archived1.map { it.id })

        // Unarchiving restores to active list
        val (active2, archived2) = splitArchivedConversations(all, setOf("group_3"))
        assertEquals(listOf("chat_1", "chat_2"), active2.map { it.id })
        assertEquals(listOf("group_3"), archived2.map { it.id })
    }
}
