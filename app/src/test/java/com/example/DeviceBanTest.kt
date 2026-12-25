package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.security.AdminBanResult
import com.example.security.DeviceBanManager
import com.example.security.DeviceSignalsCollector
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeviceBanTest {

    @After
    fun tearDown() {
        DeviceBanManager.clearBanState()
    }

    @Test
    fun `sha256Hex returns lowercase 64-char hex digest`() {
        val hash = DeviceSignalsCollector.sha256Hex("hello")
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            hash
        )
        assertTrue(Regex("^[0-9a-f]{64}$").matches(hash))
    }

    @Test
    fun `collectSignals emits hashed device_key that persists across session clear`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val s1 = DeviceSignalsCollector.collectSignals(context)
        assertNotNull(s1.device_key)
        assertTrue(Regex("^[0-9a-f]{64}$").matches(s1.device_key!!))
        s1.android_id?.let { assertTrue(Regex("^[0-9a-f]{64}$").matches(it)) }
        s1.widevine_id?.let { assertTrue(Regex("^[0-9a-f]{64}$").matches(it)) }

        SupabaseSessionManager.clearSession(context)
        val s2 = DeviceSignalsCollector.collectSignals(context)
        assertEquals(s1.device_key, s2.device_key)
    }

    @Test
    fun `evaluateIsEmulator detects emulator fingerprints and allows physical phones`() {
        assertTrue(
            DeviceSignalsCollector.evaluateIsEmulator(
                fingerprint = "google/sdk_gphone64_arm64/emu64a:14/UE1A",
                model = "sdk_gphone64_arm64",
                manufacturer = "Google",
                hardware = "ranchu",
                product = "sdk_gphone64_arm64",
                brand = "google",
                device = "emu64a"
            )
        )
        assertTrue(
            DeviceSignalsCollector.evaluateIsEmulator(
                fingerprint = "generic/vbox86p/vbox86p",
                model = "Genymotion Custom Phone",
                manufacturer = "Genymotion",
                hardware = "vbox86",
                product = "vbox86p",
                brand = "generic",
                device = "generic"
            )
        )
        assertFalse(
            DeviceSignalsCollector.evaluateIsEmulator(
                fingerprint = "samsung/m02qins/m02q:11/RP1A.200720.012",
                model = "SM-M022G",
                manufacturer = "samsung",
                hardware = "mt6739",
                product = "m02qins",
                brand = "samsung",
                device = "m02q"
            )
        )
    }

    @Test
    fun `evaluateIsCloned detects secondary user id, repackaged name, and non-owner dataDir`() {
        val pkg = BuildConfig.APPLICATION_ID
        assertFalse(
            DeviceSignalsCollector.evaluateIsCloned(
                androidUid = 10245,
                isSystemUser = true,
                actualPackageName = pkg,
                expectedPackageName = pkg,
                dataDirPath = "/data/user/0/$pkg"
            )
        )
        assertTrue(
            DeviceSignalsCollector.evaluateIsCloned(
                androidUid = 10010245,
                isSystemUser = true,
                actualPackageName = pkg,
                expectedPackageName = pkg,
                dataDirPath = "/data/user/0/$pkg"
            )
        )
        assertTrue(
            DeviceSignalsCollector.evaluateIsCloned(
                androidUid = 10245,
                isSystemUser = false,
                actualPackageName = pkg,
                expectedPackageName = pkg,
                dataDirPath = "/data/user/0/$pkg"
            )
        )
        assertTrue(
            DeviceSignalsCollector.evaluateIsCloned(
                androidUid = 10245,
                isSystemUser = true,
                actualPackageName = "com.clone.parallel",
                expectedPackageName = pkg,
                dataDirPath = "/data/user/0/$pkg"
            )
        )
        assertTrue(
            DeviceSignalsCollector.evaluateIsCloned(
                androidUid = 10245,
                isSystemUser = true,
                actualPackageName = pkg,
                expectedPackageName = pkg,
                dataDirPath = "/data/user/999/$pkg"
            )
        )
    }

    @Test
    fun `hasSignatureMismatch normalizes colons and ignores blank expected config`() {
        assertFalse(DeviceSignalsCollector.hasSignatureMismatch("", listOf("abcd")))
        val normalized = DeviceSignalsCollector.normalizeCertSha256("AA:BB:CC DD")
        assertEquals("aabbccdd", normalized)
        assertFalse(DeviceSignalsCollector.hasSignatureMismatch(normalized, listOf("aabbccdd")))
        assertTrue(DeviceSignalsCollector.hasSignatureMismatch(normalized, listOf("11223344")))
    }

    @Test
    fun `verify firebase token request serializes signals and meta`() {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter(VerifyFirebaseTokenRequest::class.java)
        val json = adapter.toJson(
            VerifyFirebaseTokenRequest(
                firebase_token = "fb-tok-123",
                device = VerifyDevicePayload("dev-id-123456", "Pixel 8", "Android 14", "0.9.0-beta2"),
                kind = SupabaseSessionManager.KIND_LOGIN,
                signals = DeviceSignalsPayload(
                    widevine_id = "a".repeat(64),
                    android_id = "b".repeat(64),
                    device_key = "c".repeat(64)
                ),
                meta = DeviceMetaPayload(
                    brand = "google",
                    model = "Pixel 8",
                    os_version = "14",
                    app_version = "0.9.0-beta2",
                    is_emulator = false,
                    is_cloned = false,
                    sig_mismatch = false
                )
            )
        )
        assertTrue(json.contains("\"signals\":{"))
        assertTrue(json.contains("\"widevine_id\":\"${"a".repeat(64)}\""))
        assertTrue(json.contains("\"meta\":{"))
        assertTrue(json.contains("\"is_emulator\":false"))
    }

    @Test
    fun `verifyTokenWithBackoff stops immediately without retry on 403 account_banned and device_banned`() = runTest {
        val payload = VerifyDevicePayload("dev-id-12345678", "Pixel 8", "Android 14", "0.9.0-beta2")

        var accountCalls = 0
        val accountRes = SupabaseSessionManager.verifyTokenWithBackoff(
            firebaseIdToken = "fake-jwt",
            devicePayload = payload,
            kind = SupabaseSessionManager.KIND_LOGIN
        ) {
            accountCalls++
            val err = """{"error":"account_banned","scope":"account","reason":"Severe harassment","expires_at":"2026-12-31T12:00:00Z"}"""
                .toResponseBody("application/json".toMediaType())
            Response.error(403, err)
        }
        assertEquals(1, accountCalls)
        assertTrue(accountRes is SupabaseSessionManager.ExchangeResult.Banned)
        val accountBan = (accountRes as SupabaseSessionManager.ExchangeResult.Banned).banState
        assertEquals("account_banned", accountBan.error)
        assertFalse(accountBan.isDeviceBan)
        assertEquals("Severe harassment", accountBan.reason)
        assertEquals("2026-12-31T12:00:00Z", accountBan.expiresAt)

        var deviceCalls = 0
        val deviceRes = SupabaseSessionManager.verifyTokenWithBackoff(
            firebaseIdToken = "fake-jwt",
            devicePayload = payload,
            kind = SupabaseSessionManager.KIND_LOGIN
        ) {
            deviceCalls++
            val err = """{"code":"device_banned","scope":"device","reason":"Evading ban","expires_at":null}"""
                .toResponseBody("application/json".toMediaType())
            Response.error(403, err)
        }
        assertEquals(1, deviceCalls)
        assertTrue(deviceRes is SupabaseSessionManager.ExchangeResult.Banned)
        val deviceBan = (deviceRes as SupabaseSessionManager.ExchangeResult.Banned).banState
        assertTrue(deviceBan.isDeviceBan)
        assertTrue(deviceBan.isPermanent)
        assertEquals("Evading ban", deviceBan.reason)
    }

    @Test
    fun `parseRegisterSignalsResponse distinguishes observe mode would_block from active block`() {
        val observe = DeviceBanManager.parseRegisterSignalsResponse(
            """{"allowed":true,"blocked":false,"would_block":true,"scope":"device","reason":"test"}"""
        )
        assertTrue(observe.allowed)
        assertTrue(observe.wouldBlock)
        assertNull(observe.banState)

        val blocked = DeviceBanManager.parseRegisterSignalsResponse(
            """{"allowed":false,"blocked":true,"would_block":true,"scope":"device","reason":"Banned phone","expires_at":null}"""
        )
        assertFalse(blocked.allowed)
        assertNotNull(blocked.banState)
        assertTrue(blocked.banState!!.isDeviceBan)
        assertTrue(blocked.banState!!.isPermanent)
    }

    @Test
    fun `buildRegisterSignalsRequestBody omits null signals and formats p_signals and p_meta`() {
        val body = DeviceBanManager.buildRegisterSignalsRequestBody(
            signals = DeviceSignalsPayload(widevine_id = null, android_id = "b".repeat(64), device_key = "c".repeat(64)),
            meta = DeviceMetaPayload(brand = "samsung", is_emulator = false, is_cloned = false, sig_mismatch = false)
        )
        val buffer = Buffer()
        body.writeTo(buffer)
        val json = JSONObject(buffer.readUtf8())
        val sig = json.getJSONObject("p_signals")
        assertFalse(sig.has("widevine_id"))
        assertEquals("b".repeat(64), sig.getString("android_id"))
        assertEquals("c".repeat(64), sig.getString("device_key"))
        assertEquals("samsung", json.getJSONObject("p_meta").getString("brand"))
    }

    @Test
    fun `formatAdminBanOutcome and formatAdminBanError report exact messages`() {
        assertEquals(
            "Ban saved, but ban enforcement is not switched on yet.",
            DeviceBanManager.formatAdminBanOutcome(
                AdminBanResult(
                    accountBanEnforced = false,
                    noDeviceSignalsRecorded = false,
                    expiresAt = null,
                    permanent = true
                )
            )
        )
        assertEquals(
            "No device recorded for this user yet, only the account was banned.",
            DeviceBanManager.formatAdminBanOutcome(
                AdminBanResult(
                    accountBanEnforced = true,
                    noDeviceSignalsRecorded = true,
                    expiresAt = "2027-01-01T00:00:00Z",
                    permanent = false
                )
            )
        )
        assertEquals(
            "Permanently banned",
            DeviceBanManager.formatAdminBanOutcome(
                AdminBanResult(
                    accountBanEnforced = true,
                    noDeviceSignalsRecorded = false,
                    expiresAt = null,
                    permanent = true
                )
            )
        )

        val cases = listOf(
            "admin_required" to "Admin permission is required for this action.",
            "cannot_ban_self" to "You cannot ban your own account.",
            "cannot_ban_admin" to "Admin and superadmin accounts cannot be banned.",
            "nothing_to_ban" to "Enable at least one ban target (account or device).",
            "target_user_not_found" to "Target user was not found.",
            "duration_must_be_1_to_87600_hours_or_null_for_permanent" to "Duration must be 1 to 87,600 hours, or Permanent."
        )
        for ((code, expected) in cases) {
            assertEquals(expected, DeviceBanManager.formatAdminBanError("""{"message":"$code"}""", 400))
        }
    }

    @Test
    fun `parseAdminBanList parses active bans flexibly`() {
        val list = DeviceBanManager.parseAdminBanList(
            """[
              {
                "user_id": "u-1",
                "username": "bad_actor",
                "profile_name": "Bad Actor",
                "reason": "Spam",
                "created_at": "2026-12-20T10:00:00Z",
                "expires_at": null,
                "device_banned": true
              }
            ]"""
        )
        assertEquals(1, list.size)
        assertEquals("u-1", list[0].userId)
        assertEquals("bad_actor", list[0].username)
        assertEquals("Bad Actor", list[0].profileName)
        assertEquals("Spam", list[0].reason)
        assertNull(list[0].expiresAt)
        assertTrue(list[0].deviceBanned)
    }
}
