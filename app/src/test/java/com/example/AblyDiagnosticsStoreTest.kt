package com.example

import com.example.realtime.AblyDiagnosticEvent
import com.example.realtime.AblyDiagnosticsSnapshot
import com.example.realtime.AblyDiagnosticsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class AblyDiagnosticsStoreTest {

    @Test
    fun mapEventTypeMapsProtocolNamesToHumanLabels() {
        assertEquals("typing", AblyDiagnosticsStore.mapEventType("typing"))
        assertEquals("delivered", AblyDiagnosticsStore.mapEventType("ack"))
        assertEquals("seen", AblyDiagnosticsStore.mapEventType("read"))
        assertEquals("msg", AblyDiagnosticsStore.mapEventType("msg"))
        assertEquals("delivered", AblyDiagnosticsStore.mapEventType(" ACK "))
        assertEquals("unknown", AblyDiagnosticsStore.mapEventType(null))
    }

    @Test
    fun appendEventBoundedKeepsNewestFirstAndCapsAtTwenty() {
        var list = emptyList<AblyDiagnosticEvent>()
        for (i in 1..25) {
            list = AblyDiagnosticsStore.appendEventBounded(
                list,
                AblyDiagnosticEvent(
                    timestampMs = i.toLong(),
                    direction = if (i % 2 == 0) "publish" else "receive",
                    type = "typing",
                    ok = true,
                    detail = "OK-$i"
                )
            )
        }
        assertEquals(AblyDiagnosticsStore.MAX_EVENTS, list.size)
        assertEquals("OK-25", list.first().detail)
        assertEquals("OK-6", list.last().detail)
    }

    @Test
    fun sanitizeErrorMessageRedactsJwtAndLongSecrets() {
        val fakeJwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJ4LWFibHktY2FwYWJpbGl0eSI6Int9In0.sig_part_here"
        val cleaned = AblyDiagnosticsStore.sanitizeErrorMessage("Auth failed token=$fakeJwt")
        assertTrue(cleaned != null)
        assertFalse(cleaned!!.contains("eyJhbG"))
        assertTrue(cleaned.contains("[redacted]"))

        val longMsg = "x".repeat(20) + " " + "a".repeat(200)
        val cleanedLong = AblyDiagnosticsStore.sanitizeErrorMessage(longMsg)
        assertTrue(cleanedLong != null && cleanedLong.contains("[redacted]"))
    }

    @Test
    fun extractPeersCountFromExplicitJsonFields() {
        assertEquals(
            7,
            AblyDiagnosticsStore.extractPeersCountFromTokenResponse(
                rawJson = """{"token":"ignored","peers_count":7}""",
                tokenJwt = null,
                ownUid = "me"
            )
        )
        assertEquals(
            3,
            AblyDiagnosticsStore.extractPeersCountFromTokenResponse(
                rawJson = """{"token":"ignored","peers":["a","b","c"]}""",
                tokenJwt = null,
                ownUid = "me"
            )
        )
    }

    @Test
    fun extractPeersCountFromAblyJwtCapabilityExcludesOwnInbox() {
        val header = b64Url("""{"alg":"HS256","typ":"JWT"}""")
        val cap = """{"inbox:me-uid":["subscribe"],"inbox:peer-1":["publish"],"inbox:peer-2":["publish"],"inbox:peer-3":["subscribe"]}"""
        val payloadJson = """{"x-ably-clientId":"me-uid","x-ably-capability":${quoteJsonString(cap)}}"""
        val jwt = "$header.${b64Url(payloadJson)}.sig"

        val count = AblyDiagnosticsStore.extractPeersCountFromTokenResponse(
            rawJson = """{"token":"$jwt"}""",
            tokenJwt = jwt,
            ownUid = "me-uid"
        )
        assertEquals(2, count)
        assertNull(
            AblyDiagnosticsStore.extractPeersCountFromTokenResponse(
                rawJson = """{}""",
                tokenJwt = "not-a-jwt",
                ownUid = "me-uid"
            )
        )
    }

    @Test
    fun snapshotAndEventExposeNoTokenOrMessageTextFields() {
        val snapshotFields = AblyDiagnosticsSnapshot::class.java.declaredFields.map { it.name.lowercase() }
        val eventFields = AblyDiagnosticEvent::class.java.declaredFields.map { it.name.lowercase() }
        val forbidden = listOf("jwt", "ciphertext", "plaintext", "body", "payload", "secret", "password")
        for (term in forbidden) {
            assertFalse("Snapshot leaked $term", snapshotFields.any { it.contains(term) })
            assertFalse("Event leaked $term", eventFields.any { it.contains(term) })
        }
    }

    private fun b64Url(raw: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray(Charsets.UTF_8))

    private fun quoteJsonString(raw: String): String =
        "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
