package com.example

import com.example.call.DirectCallManager
import com.example.service.PushNotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectCallUnitTest {

    @Test
    fun `parseFlagsJson parses calls_enabled true false and fails closed when missing or invalid`() {
        val enabled = AppFlagsRepository.parseFlagsJson(
            """{"coin_store_enabled":true,"vip_enabled":true,"min_supported_version_code":5,"screen_share_enabled":true,"calls_enabled":true}"""
        )
        assertNotNull(enabled)
        assertTrue(enabled!!.callsEnabled)

        val disabled = AppFlagsRepository.parseFlagsJson(
            """{"calls_enabled":false}"""
        )
        assertNotNull(disabled)
        assertFalse(disabled!!.callsEnabled)

        val missing = AppFlagsRepository.parseFlagsJson(
            """{"coin_store_enabled":true,"screen_share_enabled":true}"""
        )
        assertNotNull(missing)
        assertFalse(missing!!.callsEnabled)

        val wrongType = AppFlagsRepository.parseFlagsJson(
            """{"calls_enabled":"true"}"""
        )
        assertNotNull(wrongType)
        assertFalse(wrongType!!.callsEnabled)

        assertNull(AppFlagsRepository.parseFlagsJson(""))
        assertNull(AppFlagsRepository.parseFlagsJson("invalid"))
    }

    @Test
    fun `mapCallErrorCode maps all backend error codes accurately`() {
        val disabled = DirectCallManager.mapCallErrorCode("calls_disabled")
        assertTrue(disabled.hideFeature)
        assertTrue(disabled.closeQuietly)
        assertNull(disabled.userMessage)

        assertEquals(
            "You can only call people you chat with",
            DirectCallManager.mapCallErrorCode("no_conversation").userMessage
        )

        val unavailable = DirectCallManager.mapCallErrorCode("user_unavailable")
        assertEquals("This person can't be called right now", unavailable.userMessage)
        assertFalse(unavailable.userMessage!!.lowercase().contains("block"))

        assertEquals(
            "Calls are not available for your account",
            DirectCallManager.mapCallErrorCode("user_restricted").userMessage
        )
        assertEquals(
            "You're already in a call",
            DirectCallManager.mapCallErrorCode("already_in_call").userMessage
        )
        assertEquals(
            "They're on another call",
            DirectCallManager.mapCallErrorCode("callee_busy").userMessage
        )
        assertEquals(
            "Too many calls, try again in a few minutes",
            DirectCallManager.mapCallErrorCode("rate_limited").userMessage
        )
        assertEquals(
            "Calls are resting for now, try later",
            DirectCallManager.mapCallErrorCode("daily_quota_reached").userMessage
        )

        val ended = DirectCallManager.mapCallErrorCode("call_ended")
        assertTrue(ended.closeQuietly)
        assertNull(ended.userMessage)

        assertNotNull(DirectCallManager.mapCallErrorCode("call_not_found").userMessage)

        val unauth = DirectCallManager.mapCallErrorCode("unauthenticated")
        assertTrue(unauth.requiresReauth)
        assertNotNull(unauth.userMessage)

        assertEquals(
            "Couldn't connect. Try again",
            DirectCallManager.mapCallErrorCode("daily_not_configured").userMessage
        )
        assertEquals(
            "Couldn't connect. Try again",
            DirectCallManager.mapCallErrorCode("daily_room_setup_failed").userMessage
        )
        assertEquals(
            "Couldn't connect. Try again",
            DirectCallManager.mapCallErrorCode("daily_token_failed").userMessage
        )
    }

    @Test
    fun `parseStartCallSuccess parses valid call_id and ring_seconds`() {
        val valid = DirectCallManager.parseStartCallSuccess(
            """{"call_id":"call-uuid-123","ring_seconds":45,"pushed":1}"""
        )
        assertNotNull(valid)
        assertEquals("call-uuid-123", valid!!.callId)
        assertEquals(45, valid.ringSeconds)

        assertNull(DirectCallManager.parseStartCallSuccess(""))
        assertNull(DirectCallManager.parseStartCallSuccess("""{"error":"callee_busy"}"""))
    }

    @Test
    fun `parseCallTokenPayload parses Daily audio call token payload`() {
        val raw = """
            {
              "provider": "DAILY",
              "call_id": "call-uuid-999",
              "is_caller": false,
              "other_user_id": "user-caller-1",
              "daily_room_name": "ft-call-999",
              "room_url": "https://funkytalk.daily.co/ft-call-999",
              "domain": "funkytalk.daily.co",
              "token": "eyJhbGciOiJIUzI1NiJ9.token",
              "heartbeat_seconds": 20
            }
        """.trimIndent()

        val payload = DirectCallManager.parseCallTokenPayload(raw)
        assertNotNull(payload)
        assertEquals("DAILY", payload!!.provider)
        assertEquals("call-uuid-999", payload.callId)
        assertFalse(payload.isCaller)
        assertEquals("user-caller-1", payload.otherUserId)
        assertEquals("https://funkytalk.daily.co/ft-call-999", payload.roomUrl)
        assertEquals(20, payload.heartbeatSeconds)

        assertNull(DirectCallManager.parseCallTokenPayload("""{"call_id":"x"}"""))
    }

    @Test
    fun `parseActiveCallPayload handles null ringing and accepted payloads`() {
        assertNull(DirectCallManager.parseActiveCallPayload(""))
        assertNull(DirectCallManager.parseActiveCallPayload("null"))

        val ringing = DirectCallManager.parseActiveCallPayload(
            """
            {
              "call_id": "c-1",
              "status": "ringing",
              "is_caller": false,
              "created_at": "2026-11-28T10:00:00Z",
              "answered_at": null,
              "other_user_id": "u-2",
              "other_name": "Aanya",
              "other_avatar_url": "https://cdn.example.com/a.jpg",
              "other_country_code": "IN"
            }
            """.trimIndent()
        )
        assertNotNull(ringing)
        assertEquals("c-1", ringing!!.callId)
        assertEquals("ringing", ringing.status)
        assertFalse(ringing.isCaller)
        assertEquals("Aanya", ringing.otherName)
        assertEquals("IN", ringing.otherCountryCode)

        val accepted = DirectCallManager.parseActiveCallPayload(
            """
            {
              "call_id": "c-2",
              "status": "accepted",
              "is_caller": true,
              "other_user_id": "u-3",
              "other_name": ""
            }
            """.trimIndent()
        )
        assertNotNull(accepted)
        assertEquals("accepted", accepted!!.status)
        assertTrue(accepted.isCaller)
        assertEquals("User", accepted.otherName)
        assertNull(accepted.otherAvatarUrl)
    }

    @Test
    fun `parseRpcStatus and extractErrorCode handle valid and malformed strings`() {
        assertEquals("accepted", DirectCallManager.parseRpcStatus("""{"status":"ACCEPTED"}"""))
        assertEquals("ended", DirectCallManager.parseRpcStatus("\"ended\""))
        assertNull(DirectCallManager.parseRpcStatus("null"))

        assertEquals("rate_limited", DirectCallManager.extractErrorCode("""{"error":"rate_limited"}"""))
        assertNull(DirectCallManager.extractErrorCode("""{}"""))
    }

    @Test
    fun `isCallPushExpired drops stale incoming call pushes older than ring window`() {
        val now = 1_700_000_050_000L
        assertFalse(PushNotificationManager.isCallPushExpired(sentTimeMs = 0L, nowMs = now, ringSeconds = 45))
        assertFalse(PushNotificationManager.isCallPushExpired(sentTimeMs = now - 10_000L, nowMs = now, ringSeconds = 45))
        assertTrue(PushNotificationManager.isCallPushExpired(sentTimeMs = now - 46_000L, nowMs = now, ringSeconds = 45))
        assertTrue(PushNotificationManager.isCallPushExpired(sentTimeMs = now - 31_000L, nowMs = now, ringSeconds = 30))
        assertFalse(PushNotificationManager.isCallPushExpired(sentTimeMs = now - 25_000L, nowMs = now, ringSeconds = 30))
    }

    @Test
    fun `resolveStartCallTimeoutFallback continues ringing calls, resumes accepted calls, and fails when null`() {
        val ringing = com.example.call.ActiveCallPayload(
            callId = "call-1",
            status = "ringing",
            isCaller = true,
            createdAt = null,
            answeredAt = null,
            otherUserId = "peer-1",
            otherName = "Aanya",
            otherAvatarUrl = null,
            otherCountryCode = null
        )
        val ringingRes = DirectCallManager.resolveStartCallTimeoutFallback("peer-1", ringing)
        assertTrue(ringingRes is DirectCallManager.StartCallOutcome.Success)
        assertEquals("call-1", (ringingRes as DirectCallManager.StartCallOutcome.Success).payload.callId)

        val accepted = ringing.copy(callId = "call-2", status = "accepted")
        val acceptedRes = DirectCallManager.resolveStartCallTimeoutFallback("peer-1", accepted)
        assertTrue(acceptedRes is DirectCallManager.StartCallOutcome.AlreadyAccepted)
        assertEquals("call-2", (acceptedRes as DirectCallManager.StartCallOutcome.AlreadyAccepted).active.callId)

        val missingRes = DirectCallManager.resolveStartCallTimeoutFallback("peer-1", null)
        assertTrue(missingRes is DirectCallManager.StartCallOutcome.Failure)

        val wrongPeer = ringing.copy(callId = "call-3", otherUserId = "peer-other")
        val wrongPeerRes = DirectCallManager.resolveStartCallTimeoutFallback("peer-1", wrongPeer)
        assertTrue(wrongPeerRes is DirectCallManager.StartCallOutcome.Failure)
        assertEquals(
            "You're already in a call",
            (wrongPeerRes as DirectCallManager.StartCallOutcome.Failure).error.userMessage
        )
    }
}
