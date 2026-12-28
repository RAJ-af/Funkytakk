package com.example

import com.example.data.AppBootstrapHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppBootstrapHelperTest {

    @Test
    fun parseResponse_mixedTypesAndErrors_parsesCorrectly() {
        val raw = """
            {
              "versions": {
                "flags": "v1",
                "groups": "v2",
                "unread_notifications": "v3",
                "active_call": "v4",
                "ban": "v5"
              },
              "data": {
                "flags": {"maintenance": false},
                "groups": [{"id": "g1"}],
                "unread_notifications": 3,
                "active_call": null
              },
              "errors": ["ban"]
            }
        """.trimIndent()

        val parsed = AppBootstrapHelper.parseResponse(raw)
        assertNotNull(parsed)
        parsed!!

        assertEquals("v1", parsed.versions["flags"])
        assertEquals("v5", parsed.versions["ban"])
        assertEquals("3", parsed.data["unread_notifications"])
        assertEquals("null", parsed.data["active_call"])
        assertTrue(parsed.data["flags"]!!.contains("maintenance"))
        assertTrue(parsed.data["groups"]!!.contains("g1"))
        assertEquals(setOf("ban"), parsed.errors)
        assertFalse(parsed.data.containsKey("ban"))
    }

    @Test
    fun parseResponse_malformedOrNonObject_returnsNull() {
        assertNull(AppBootstrapHelper.parseResponse(null))
        assertNull(AppBootstrapHelper.parseResponse(""))
        assertNull(AppBootstrapHelper.parseResponse("[]"))
        assertNull(AppBootstrapHelper.parseResponse("{not json"))
        assertNull(AppBootstrapHelper.parseResponse("123"))
    }

    @Test
    fun merge_unchangedSection_preservesCachedDataAndVersion() {
        val cachedVersions = mapOf(
            AppBootstrapHelper.SEC_FLAGS to "h_flags_1",
            AppBootstrapHelper.SEC_GHOST to "h_ghost_1"
        )
        val cachedData = mapOf(
            AppBootstrapHelper.SEC_FLAGS to """{"a":true}""",
            AppBootstrapHelper.SEC_GHOST to """{"enabled":true}"""
        )
        val response = AppBootstrapHelper.BootstrapResponse(
            versions = mapOf(
                AppBootstrapHelper.SEC_FLAGS to "h_flags_1",
                AppBootstrapHelper.SEC_GHOST to "h_ghost_1"
            ),
            data = emptyMap(),
            errors = emptySet()
        )

        val merged = AppBootstrapHelper.merge(cachedVersions, cachedData, response)

        assertEquals("""{"a":true}""", merged.data[AppBootstrapHelper.SEC_FLAGS])
        assertEquals("h_flags_1", merged.versions[AppBootstrapHelper.SEC_FLAGS])
        assertEquals("""{"enabled":true}""", merged.data[AppBootstrapHelper.SEC_GHOST])
        assertEquals("h_ghost_1", merged.versions[AppBootstrapHelper.SEC_GHOST])
        assertTrue(merged.changedSections.isEmpty())
        assertTrue(merged.erroredSections.isEmpty())
        assertTrue(AppBootstrapHelper.SEC_FLAGS in merged.unchangedSections)
        assertTrue(AppBootstrapHelper.SEC_GHOST in merged.unchangedSections)
    }

    @Test
    fun merge_erroredSection_keepsOldDataAndVersionEvenIfPayloadAndVersionPresent() {
        val cachedVersions = mapOf(AppBootstrapHelper.SEC_BAN to "old_v")
        val cachedData = mapOf(AppBootstrapHelper.SEC_BAN to """{"banned":false}""")
        val response = AppBootstrapHelper.BootstrapResponse(
            versions = mapOf(AppBootstrapHelper.SEC_BAN to "new_v"),
            data = mapOf(AppBootstrapHelper.SEC_BAN to """{"banned":true}"""),
            errors = setOf(AppBootstrapHelper.SEC_BAN)
        )

        val merged = AppBootstrapHelper.merge(cachedVersions, cachedData, response)

        assertEquals("""{"banned":false}""", merged.data[AppBootstrapHelper.SEC_BAN])
        assertEquals("old_v", merged.versions[AppBootstrapHelper.SEC_BAN])
        assertEquals(setOf(AppBootstrapHelper.SEC_BAN), merged.erroredSections)
        assertFalse(merged.changedSections.containsKey(AppBootstrapHelper.SEC_BAN))
    }

    @Test
    fun merge_changedSection_updatesDataAndVersionAtomically() {
        val cachedVersions = mapOf(
            AppBootstrapHelper.SEC_UNREAD_NOTIFICATIONS to "v1",
            AppBootstrapHelper.SEC_FLAGS to "f1"
        )
        val cachedData = mapOf(
            AppBootstrapHelper.SEC_UNREAD_NOTIFICATIONS to "1",
            AppBootstrapHelper.SEC_FLAGS to """{"old":true}"""
        )
        val response = AppBootstrapHelper.BootstrapResponse(
            versions = mapOf(AppBootstrapHelper.SEC_UNREAD_NOTIFICATIONS to "v2"),
            data = mapOf(
                AppBootstrapHelper.SEC_UNREAD_NOTIFICATIONS to "5",
                AppBootstrapHelper.SEC_FLAGS to """{"new":true}"""
            ),
            errors = emptySet()
        )

        val merged = AppBootstrapHelper.merge(cachedVersions, cachedData, response)

        assertEquals("5", merged.data[AppBootstrapHelper.SEC_UNREAD_NOTIFICATIONS])
        assertEquals("v2", merged.versions[AppBootstrapHelper.SEC_UNREAD_NOTIFICATIONS])
        assertEquals("""{"new":true}""", merged.data[AppBootstrapHelper.SEC_FLAGS])
        assertFalse(merged.versions.containsKey(AppBootstrapHelper.SEC_FLAGS))
        assertEquals(
            setOf(AppBootstrapHelper.SEC_UNREAD_NOTIFICATIONS, AppBootstrapHelper.SEC_FLAGS),
            merged.changedSections.keys
        )
    }

    @Test
    fun merge_unchangedWithoutCachedData_doesNotStoreOrphanVersion() {
        val response = AppBootstrapHelper.BootstrapResponse(
            versions = mapOf(AppBootstrapHelper.SEC_GROUPS to "g_hash"),
            data = emptyMap(),
            errors = emptySet()
        )

        val merged = AppBootstrapHelper.merge(emptyMap(), emptyMap(), response)

        assertFalse(merged.versions.containsKey(AppBootstrapHelper.SEC_GROUPS))
        assertFalse(merged.data.containsKey(AppBootstrapHelper.SEC_GROUPS))
    }

    @Test
    fun buildKnownMap_sendsOnlyCoreAndRequestedExtrasWithCachedData() {
        val versions = mapOf(
            AppBootstrapHelper.SEC_FLAGS to "f1",
            AppBootstrapHelper.SEC_BAN to "b1",
            AppBootstrapHelper.SEC_MISSIONS to "m1",
            AppBootstrapHelper.SEC_CHESTS to "c1",
            "unknown_section" to "u1"
        )
        val data = mapOf(
            AppBootstrapHelper.SEC_FLAGS to "{}",
            // SEC_BAN intentionally missing cached data
            AppBootstrapHelper.SEC_MISSIONS to "{}",
            AppBootstrapHelper.SEC_CHESTS to "{}",
            "unknown_section" to "{}"
        )

        val known = AppBootstrapHelper.buildKnownMap(
            cachedVersions = versions,
            cachedData = data,
            extraRequested = listOf(AppBootstrapHelper.SEC_MISSIONS)
        )

        assertEquals(
            mapOf(
                AppBootstrapHelper.SEC_FLAGS to "f1",
                AppBootstrapHelper.SEC_MISSIONS to "m1"
            ),
            known
        )
    }

    @Test
    fun stringMapRoundTrip_andParseUnreadCount() {
        val map = mapOf("flags" to "abc", "groups" to "xyz")
        val json = AppBootstrapHelper.serializeStringMap(map)
        assertEquals(map, AppBootstrapHelper.parseStringMap(json))
        assertTrue(AppBootstrapHelper.parseStringMap("invalid").isEmpty())

        assertEquals(3, AppBootstrapHelper.parseUnreadCount("3"))
        assertEquals(3, AppBootstrapHelper.parseUnreadCount("3.0"))
        assertEquals(0, AppBootstrapHelper.parseUnreadCount("0"))
        assertEquals(0, AppBootstrapHelper.parseUnreadCount("-2"))
        assertNull(AppBootstrapHelper.parseUnreadCount("null"))
        assertNull(AppBootstrapHelper.parseUnreadCount(""))
        assertNull(AppBootstrapHelper.parseUnreadCount("abc"))
    }
}
