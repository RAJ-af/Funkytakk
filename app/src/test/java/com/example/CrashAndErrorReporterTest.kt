package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.diagnostics.CrashAndErrorReporter
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrashAndErrorReporterTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CrashAndErrorReporter.resetAdminState()
        CrashAndErrorReporter.clearIssues()
    }

    @After
    fun tearDown() {
        CrashAndErrorReporter.resetAdminState()
        CrashAndErrorReporter.clearIssues()
    }

    @Test
    fun `non-admin cannot enable verbose mode or export verbose diagnostics`() {
        CrashAndErrorReporter.recordBreadcrumb("NAV", "home -> moments")
        CrashAndErrorReporter.recordNonFatal(
            source = "UnitTest",
            message = "Sample failure Bearer secret_token_1234567890",
            throwable = IllegalStateException("Outer", IllegalArgumentException("RootCause"))
        )

        // Attempt to turn on verbose mode without admin privileges
        CrashAndErrorReporter.setVerboseMode(true)
        assertFalse(CrashAndErrorReporter.isAdmin.value)
        assertFalse(CrashAndErrorReporter.isVerboseMode.value)

        val report = CrashAndErrorReporter.buildDiagnosticsReportText(
            context = context,
            verbose = true
        )
        assertFalse("Non-admin report must not include ADMIN VERBOSE MODE header", report.contains("ADMIN VERBOSE MODE"))
        assertFalse("Non-admin report must not include Runtime & Environment dump", report.contains("Runtime & Environment"))
        assertFalse("Non-admin report must not include Recent Breadcrumbs", report.contains("Recent Breadcrumbs"))
        assertFalse("Tokens must always be redacted", report.contains("secret_token_1234567890"))
    }

    @Test
    fun `verified admin can toggle verbose mode and sees redacted verbose report`() {
        CrashAndErrorReporter.recordBreadcrumb("NAV", "splash -> home")
        CrashAndErrorReporter.recordNonFatal(
            source = "MomentsStore",
            message = "Test error user@example.com token=abc123456",
            throwable = ExceptionInInitializerError(IllegalStateException("TypeToken missing"))
        )

        CrashAndErrorReporter.setAdminAccessForTesting(true)
        CrashAndErrorReporter.setVerboseMode(true)
        assertTrue(CrashAndErrorReporter.isAdmin.value)
        assertTrue(CrashAndErrorReporter.isVerboseMode.value)

        val verboseReport = CrashAndErrorReporter.buildDiagnosticsReportText(context)
        assertTrue(verboseReport.contains("[ADMIN VERBOSE MODE]"))
        assertTrue(verboseReport.contains("Runtime & Environment (Admin Verbose):"))
        assertTrue(verboseReport.contains("Recent Breadcrumbs"))
        assertTrue(verboseReport.contains("Cause Chain:"))
        assertTrue(verboseReport.contains("Full Trace:"))
        assertFalse("Emails must remain redacted even in verbose mode", verboseReport.contains("user@example.com"))
        assertFalse("Tokens must remain redacted even in verbose mode", verboseReport.contains("abc123456"))

        // Revoking / logging out immediately disables verbose mode
        CrashAndErrorReporter.resetAdminState()
        assertFalse(CrashAndErrorReporter.isAdmin.value)
        assertFalse(CrashAndErrorReporter.isVerboseMode.value)
    }

    @Test
    fun `room and game warnings and errors persist across reload and redact secrets`() {
        CrashAndErrorReporter.setContextAndReloadForTesting(context)
        CrashAndErrorReporter.clearIssues()

        CrashAndErrorReporter.recordWarning(
            source = "GameHub",
            message = "Turn rejected not_your_turn Bearer secret_bearer_999"
        )
        CrashAndErrorReporter.recordRoomOrGameVerbose(
            isError = false,
            category = "ROOM_GAME",
            source = "CarromBoard",
            message = "Socket reconnecting for user@example.com",
            detail = "roomId=room-42, jwt=eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjMifQ.sig123, secret=my_api_secret"
        )
        CrashAndErrorReporter.recordRoomOrGameVerbose(
            isError = true,
            category = "VOICE_SESSION",
            source = "AgoraVoiceEngine",
            message = "Token expired token=tok_live_888",
            detail = "roomId=room-42",
            throwable = IllegalStateException("Agora failed", RuntimeException("Auth401"))
        )

        val beforeReload = CrashAndErrorReporter.issues.value
        assertTrue("Expected 3 recorded issues, got ${beforeReload.size}", beforeReload.size == 3)
        assertTrue(beforeReload.any { it.severity == "WARNING" && it.source == "GameHub" })
        assertTrue(beforeReload.any { it.severity == "WARNING" && it.source == "CarromBoard" })
        assertTrue(beforeReload.any { it.severity == "ERROR" && it.source == "AgoraVoiceEngine" })

        val crumbsBefore = CrashAndErrorReporter.breadcrumbs.value
        assertTrue(crumbsBefore.any { it.category == "ROOM_GAME" })
        assertTrue(crumbsBefore.any { it.category == "VOICE_SESSION" })

        // Simulate process restart by reloading directly from SharedPreferences
        CrashAndErrorReporter.setContextAndReloadForTesting(context)

        val reloadedIssues = CrashAndErrorReporter.issues.value
        val reloadedCrumbs = CrashAndErrorReporter.breadcrumbs.value
        assertTrue("Expected 3 reloaded issues after restart, got ${reloadedIssues.size}", reloadedIssues.size == 3)
        assertTrue(reloadedCrumbs.any { it.category == "ROOM_GAME" && it.detail.contains("room-42") })
        assertTrue(reloadedCrumbs.any { it.category == "VOICE_SESSION" && it.detail.contains("room-42") })

        CrashAndErrorReporter.setAdminAccessForTesting(true)
        CrashAndErrorReporter.setVerboseMode(true)
        val report = CrashAndErrorReporter.buildDiagnosticsReportText(context)
        assertTrue(report.contains("[WARNING]"))
        assertTrue(report.contains("[ERROR]"))
        assertTrue(report.contains("ROOM_GAME"))
        assertTrue(report.contains("VOICE_SESSION"))
        assertTrue(report.contains("Auth401"))
        assertFalse("Bearer token must be redacted", report.contains("secret_bearer_999"))
        assertFalse("Email must be redacted", report.contains("user@example.com"))
        assertFalse("JWT must be redacted", report.contains("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"))
        assertFalse("Secret key must be redacted", report.contains("my_api_secret"))
        assertFalse("Token param must be redacted", report.contains("tok_live_888"))
    }
}

