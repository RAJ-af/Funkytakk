package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.diagnostics.CrashAndErrorReporter
import com.example.diagnostics.RestoreDiagnosticLogStore
import com.example.service.RestoreProgressTracker
import com.example.stories.StoriesNotesRepository
import com.example.ui.screens.chat.RestoreChatBackupScreen
import com.example.ui.screens.stories.CreateStorySheet
import com.example.ui.screens.stories.NoteEditorSheet
import com.example.ui.theme.MyApplicationTheme
import com.example.util.BackupProvider
import kotlinx.coroutines.delay
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RestoreAndInstantStoriesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        RestoreDiagnosticLogStore.clear(context)
        RestoreProgressTracker.reset()
        CrashAndErrorReporter.clearIssues()
        ActiveUserManager.clear()
        SupabaseSessionManager.clearSession(context)
        StoriesNotesRepository.clearOnSignOut()
    }

    @After
    fun tearDown() {
        RestoreProgressTracker.reset()
        RestoreDiagnosticLogStore.clear(context)
        CrashAndErrorReporter.clearIssues()
        StoriesNotesRepository.clearOnSignOut()
    }

    @Test
    fun diagnosticLogStore_redactsSecretsAndPersistsAcrossCalls() {
        RestoreDiagnosticLogStore.append(
            context = context,
            stage = "KEY",
            detail = "token=secretToken123 Bearer abc.def.ghi https://r2.example.com/bucket/file?X-Amz-Signature=deadbeef password=MySecretPass9"
        )
        val logs = RestoreDiagnosticLogStore.logs.value
        assertTrue(logs.isNotEmpty())
        val line = logs.last()
        assertFalse(line.contains("secretToken123"))
        assertFalse(line.contains("abc.def.ghi"))
        assertFalse(line.contains("deadbeef"))
        assertFalse(line.contains("MySecretPass9"))
        assertTrue(line.contains("[KEY]"))

        RestoreDiagnosticLogStore.recordFailureAndReport(
            context = context,
            stage = "watchdog_timeout",
            errorMessage = "Restore timed out after 5 minutes",
            timedOut = true,
            lastPercent = 2
        )
        val report = RestoreDiagnosticLogStore.buildReportText(context, "Timed out at 2%")
        assertTrue(report.contains("Timed out at 2%"))
        assertTrue(CrashAndErrorReporter.issues.value.any { it.source.contains("ChatRestore") || it.message.contains("Watchdog") })
    }

    @Test
    fun restoreWatchdog_timesOutStalledRestore_andSavesVerboseErrorLogs() {
        RestoreProgressTracker.startInProcessRestore(
            context = context,
            vaultPassword = "",
            provider = BackupProvider.CLOUD_B2,
            timeoutMs = 150L
        ) { _, _, _, onProgress ->
            onProgress(2, "Downloading backup metadata...")
            delay(5_000L)
            true
        }

        val deadline = System.currentTimeMillis() + 3_000L
        while (System.currentTimeMillis() < deadline) {
            val state = RestoreProgressTracker.progress.value
            if (!state.isRestoring && state.error != null) break
            Thread.sleep(25L)
        }

        val finalState = RestoreProgressTracker.progress.value
        assertFalse(finalState.isRestoring)
        assertTrue(finalState.timedOut)
        assertTrue(finalState.error?.contains("5 minutes") == true)

        val savedLogs = RestoreDiagnosticLogStore.logs.value
        assertTrue(savedLogs.any { it.contains("FAILURE") || it.contains("TIMEOUT") || it.contains("timed out", ignoreCase = true) })
        assertTrue(CrashAndErrorReporter.issues.value.isNotEmpty())
    }

    @Test
    fun restoreScreen_displaysErrorBoxWithVerboseLogs_and_triggersReportDialog() {
        RestoreDiagnosticLogStore.append(context, "CLOUD", "Downloading snapshot chunk 1 (2%)")
        RestoreDiagnosticLogStore.recordFailureAndReport(
            context = context,
            stage = "watchdog_timeout",
            errorMessage = "Restore did not finish within 5 minutes (stalled at 2%). Saved verbose logs below so you can report this issue.",
            timedOut = true,
            lastPercent = 2
        )
        RestoreProgressTracker.update(2, "Downloading backup...")
        RestoreProgressTracker.fail(
            error = "Restore did not finish within 5 minutes (stalled at 2%).",
            timedOut = true
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                RestoreChatBackupScreen(
                    onRestoreSuccess = {},
                    onSkipRestore = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("restore_error_box").assertIsDisplayed()
        composeTestRule.onNodeWithTag("restore_error_logs_panel").assertExists()
        composeTestRule.onNodeWithTag("restore_copy_logs_btn").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("restore_report_error_btn").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("restore_retry_error_btn").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("restore_report_error_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(CrashAndErrorReporter.showReportDialog.value)
    }

    @Test
    fun noteEditorSheet_showsInstaShareButton_noOfflineDelay_and_postsOptimistically() {
        StoriesNotesRepository.init(context)
        StoriesNotesRepository.updateSelfProfileMeta("note_user_1", "Raj", null)
        var dismissed = false

        composeTestRule.setContent {
            MyApplicationTheme {
                NoteEditorSheet(
                    existingNote = null,
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("note_share_button").assertExists()
        composeTestRule.onNodeWithText("Will post when connected").assertDoesNotExist()

        composeTestRule.onNodeWithTag("note_text_input").performTextInput("Instant vibe!")
        composeTestRule.onNodeWithTag("note_share_button").performClick()
        composeTestRule.waitForIdle()

        assertTrue(dismissed)
        assertTrue(StoriesNotesRepository.notes.value.any { it.text == "Instant vibe!" })
    }

    @Test
    fun createStorySheet_shows3DUi_noConnecting_and_postsTextStoryInstantly() {
        StoriesNotesRepository.init(context)
        StoriesNotesRepository.updateSelfProfileMeta("story_user_1", "Raj", null)
        var dismissed = false

        composeTestRule.setContent {
            MyApplicationTheme {
                CreateStorySheet(
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Connecting").assertDoesNotExist()
        composeTestRule.onNodeWithText("Offline Queue").assertDoesNotExist()
        composeTestRule.onNodeWithTag("story_top_share_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("story_photo_camera_btn").assertExists()
        composeTestRule.onNodeWithTag("story_photo_gallery_btn").assertExists()
        composeTestRule.onNodeWithTag("story_media_post_button").assertIsDisplayed()

        composeTestRule.onNodeWithTag("story_tab_text").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("story_text_composer_input").performTextInput("Hello 3D Insta Studio")
        composeTestRule.onNodeWithTag("story_text_post_button").performClick()
        composeTestRule.waitForIdle()

        assertTrue(dismissed)
        assertTrue(
            StoriesNotesRepository.authors.value.any { author ->
                author.items.any { it.text == "Hello 3D Insta Studio" }
            }
        )
    }
}
