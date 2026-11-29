package com.example

import com.example.realtime.RoomScreenShareManager
import com.example.call.DirectCallManager
import com.example.ui.components.AppNetworkManager
import com.example.util.ErrorMapper
import com.example.util.ToastDeduper
import com.example.util.networkOnlyExceptionHandler
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.EmptyCoroutineContext

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineResilienceUnitTest {

    @Test
    fun `isCapabilitiesOnline requires both internet and validated capabilities`() {
        assertTrue(AppNetworkManager.isCapabilitiesOnline(hasInternet = true, hasValidated = true))
        assertFalse(AppNetworkManager.isCapabilitiesOnline(hasInternet = true, hasValidated = false))
        assertFalse(AppNetworkManager.isCapabilitiesOnline(hasInternet = false, hasValidated = true))
        assertFalse(AppNetworkManager.isCapabilitiesOnline(hasInternet = false, hasValidated = false))
    }

    @Test
    fun `extractJsonErrorCode and mapMomentsError behave deterministically`() {
        assertEquals("daily_quota_reached", ErrorMapper.extractJsonErrorCode("""{"error":"daily_quota_reached"}"""))
        assertEquals("host_away", ErrorMapper.extractJsonErrorCode("""{"code":"host_away"}"""))
        assertNull(ErrorMapper.extractJsonErrorCode("""{}"""))
        assertNull(ErrorMapper.extractJsonErrorCode("plain text error"))

        assertEquals("viewer_limit", RoomScreenShareManager.extractErrorCodeFromJson("""{"error":"viewer_limit"}"""))
        assertEquals("callee_busy", DirectCallManager.extractErrorCode("""{"error":"callee_busy"}"""))

        assertEquals(
            ErrorMapper.MSG_NO_INTERNET,
            ErrorMapper.mapMomentsError(UnknownHostException("supabase.co"), isOnline = true)
        )
        assertEquals(
            ErrorMapper.MSG_NO_INTERNET,
            ErrorMapper.mapMomentsError(SocketTimeoutException("timeout"), isOnline = true)
        )
        assertEquals(
            ErrorMapper.MSG_NO_INTERNET,
            ErrorMapper.mapMomentsError(IllegalStateException("generic"), isOnline = false)
        )
        assertEquals(
            ErrorMapper.MSG_MOMENTS_RETRY,
            ErrorMapper.mapMomentsError(IllegalStateException("unexpected"), isOnline = true)
        )
    }

    @Test
    fun `networkOnlyExceptionHandler absorbs network errors and delegates non-network bugs`() {
        val previousDefault = Thread.getDefaultUncaughtExceptionHandler()
        var delegatedThrowable: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            delegatedThrowable = throwable
        }
        try {
            val handler = networkOnlyExceptionHandler("OfflineResilienceUnitTest")

            // Network exceptions must be absorbed silently without crashing
            handler.handleException(EmptyCoroutineContext, UnknownHostException("api.example.com"))
            handler.handleException(EmptyCoroutineContext, ConnectException("unreachable"))
            handler.handleException(EmptyCoroutineContext, SocketTimeoutException("read timed out"))
            handler.handleException(EmptyCoroutineContext, IOException("reset"))
            handler.handleException(EmptyCoroutineContext, CancellationException("cancelled"))
            assertNull(delegatedThrowable)

            // Real non-network bugs must STILL surface via the uncaught handler
            val realBug = IllegalStateException("invariant violated")
            handler.handleException(EmptyCoroutineContext, realBug)
            assertNotNull(delegatedThrowable)
            assertSame(realBug, delegatedThrowable)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previousDefault)
        }
    }

    @Test
    fun `ToastDeduper suppresses duplicate keys within cooldown window`() {
        val key = "offline_toast_test_${System.nanoTime()}"
        assertTrue(ToastDeduper.shouldEmit(key, cooldownMs = 2_500L, nowMs = 10_000L))
        assertFalse(ToastDeduper.shouldEmit(key, cooldownMs = 2_500L, nowMs = 11_000L))
        assertFalse(ToastDeduper.shouldEmit(key, cooldownMs = 2_500L, nowMs = 12_499L))
        assertTrue(ToastDeduper.shouldEmit(key, cooldownMs = 2_500L, nowMs = 12_500L))
        assertFalse(ToastDeduper.shouldEmit("   ", cooldownMs = 2_500L, nowMs = 20_000L))
    }
}
