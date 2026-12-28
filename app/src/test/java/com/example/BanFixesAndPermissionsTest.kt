package com.example

import com.example.security.BanPermissionDecision
import com.example.security.DeviceBanManager
import com.example.security.DeviceBanState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BanFixesAndPermissionsTest {

    @Test
    fun parseRegisterSignals_deviceBan_mapsCorrectly() {
        val raw = """
            {
              "allowed": false,
              "blocked": true,
              "scope": "device",
              "reason": "Evading ban",
              "expires_at": "2027-01-10T12:00:00Z"
            }
        """.trimIndent()
        val outcome = DeviceBanManager.parseRegisterSignalsResponse(raw)
        assertFalse(outcome.allowed)
        assertTrue(outcome.blocked)
        val state = outcome.banState
        assertNotNull(state)
        assertTrue(state!!.isDeviceBan)
        assertFalse(state.isEmulatorBlock)
        assertFalse(state.isClonedBlock)
        assertFalse(state.isPermanent)
        assertEquals("device_banned", state.error)
        assertEquals("Evading ban", state.reason)
        assertEquals("2027-01-10T12:00:00Z", state.expiresAt)
    }

    @Test
    fun parseRegisterSignals_permanentAccountBan_mapsCorrectly() {
        val raw = """{"allowed":false,"blocked":true,"scope":"account","reason":"Severe abuse","expires_at":null}"""
        val outcome = DeviceBanManager.parseRegisterSignalsResponse(raw)
        assertFalse(outcome.allowed)
        val state = outcome.banState!!
        assertFalse(state.isDeviceBan)
        assertFalse(state.isEmulatorBlock)
        assertFalse(state.isClonedBlock)
        assertTrue(state.isPermanent)
        assertEquals("account_banned", state.error)
    }

    @Test
    fun parseRegisterSignals_emulatorAndCloned_mapCorrectly() {
        val emu = DeviceBanManager.parseRegisterSignalsResponse(
            """{"allowed":false,"blocked":true,"scope":"emulator"}"""
        )
        assertFalse(emu.allowed)
        assertTrue(emu.banState!!.isEmulatorBlock)
        assertFalse(emu.banState!!.isDeviceBan)

        val cloned = DeviceBanManager.parseRegisterSignalsResponse(
            """{"allowed":false,"blocked":true,"scope":"cloned"}"""
        )
        assertFalse(cloned.allowed)
        assertTrue(cloned.banState!!.isClonedBlock)
        assertFalse(cloned.banState!!.isDeviceBan)
    }

    @Test
    fun parseRegisterSignals_allowedTrue_returnsNullBanState() {
        val outcome = DeviceBanManager.parseRegisterSignalsResponse("""{"allowed":true,"blocked":false}""")
        assertTrue(outcome.allowed)
        assertNull(outcome.banState)
    }

    @Test
    fun parseBanPayload_handlesEmulatorAndCloned403() {
        val emu = DeviceBanManager.parseBanPayload(403, """{"error":"emulator_blocked","scope":"emulator"}""")
        assertNotNull(emu)
        assertTrue(emu!!.isEmulatorBlock)

        val cloned = DeviceBanManager.parseBanPayload(403, """{"code":"cloned_app_blocked"}""")
        assertNotNull(cloned)
        assertTrue(cloned!!.isClonedBlock)

        val device = DeviceBanManager.parseBanPayload(403, """{"error":"device_banned","scope":"device"}""")
        assertNotNull(device)
        assertTrue(device!!.isDeviceBan)
    }

    @Test
    fun formatAdminBanError_ownerOnlyMappings() {
        assertEquals(
            "Only owners can do this",
            DeviceBanManager.formatAdminBanError("""{"message":"owner_required"}""", 403)
        )
        assertEquals(
            "Owner accounts cannot be banned",
            DeviceBanManager.formatAdminBanError("""{"message":"cannot_ban_owner"}""", 400)
        )
        assertEquals(
            "Only owners can ban admins",
            DeviceBanManager.formatAdminBanError("""{"message":"cannot_ban_admin"}""", 403)
        )
        assertEquals(
            "Admin permission is required for this action.",
            DeviceBanManager.formatAdminBanError("""{"message":"admin_required"}""", 403)
        )
        assertEquals(
            "You cannot ban your own account.",
            DeviceBanManager.formatAdminBanError("""{"message":"cannot_ban_self"}""", 400)
        )
        assertEquals(
            "Enable at least one ban target (account or device).",
            DeviceBanManager.formatAdminBanError("""{"message":"nothing_to_ban"}""", 400)
        )
        assertEquals(
            "Target user was not found.",
            DeviceBanManager.formatAdminBanError("""{"message":"target_user_not_found"}""", 404)
        )
    }

    @Test
    fun evaluateBanPermission_matrix() {
        // Owner can ban normal user and admin, never owner
        assertEquals(BanPermissionDecision.ALLOWED, DeviceBanManager.evaluateBanPermission(isViewerOwner = true, targetRole = null))
        assertEquals(BanPermissionDecision.ALLOWED, DeviceBanManager.evaluateBanPermission(isViewerOwner = true, targetRole = "admin"))
        assertEquals(BanPermissionDecision.OWNER_CANNOT_BE_BANNED, DeviceBanManager.evaluateBanPermission(isViewerOwner = true, targetRole = "superadmin"))

        // Non-owner admin can ban normal user, cannot ban admin or owner
        assertEquals(BanPermissionDecision.ALLOWED, DeviceBanManager.evaluateBanPermission(isViewerOwner = false, targetRole = null))
        assertEquals(BanPermissionDecision.ONLY_OWNERS_CAN_BAN_ADMINS, DeviceBanManager.evaluateBanPermission(isViewerOwner = false, targetRole = "admin"))
        assertEquals(BanPermissionDecision.OWNER_CANNOT_BE_BANNED, DeviceBanManager.evaluateBanPermission(isViewerOwner = false, targetRole = "superadmin"))
    }

    @Test
    fun moderationManager_reportPrivacyMappings() {
        assertEquals(
            "This report is not available",
            ModerationManager.mapModerationError("""{"message":"report_not_found"}""")
        )
        assertEquals(
            "Only owners can do this.",
            ModerationManager.mapModerationError("""{"message":"owner_required"}""")
        )
        assertTrue(ModerationManager.isReportNotFoundError("report_not_found"))
        assertTrue(ModerationManager.isReportNotFoundError("This report is not available"))
        assertFalse(ModerationManager.isReportNotFoundError("network error"))
    }

    @Test
    fun deviceBanState_resetForLogout_clearsSessionCache() {
        DeviceBanManager.resetForLogout(clearActiveBanScreen = true)
        assertNull(DeviceBanManager.banState.value)
        assertFalse(DeviceBanManager.isUserInCachedBanList("1234"))
        assertEquals(
            DeviceBanState(error = "device_banned", scope = "device").isDeviceBan,
            true
        )
    }
}
