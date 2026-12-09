package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ui.theme.AppThemeManager
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.MainScreenUiMode
import com.example.ui.theme.NeonLuxeCrimson
import com.example.ui.theme.NeonLuxeVoltLime
import com.example.ui.theme.UiExperimentManager
import com.example.ui.theme.isNeonLuxePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeonLuxeThemeRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppThemeManager.resetForTesting(context, clearPrefs = true)
        UiExperimentManager.resetForTesting(context, clearPrefs = true)
    }

    @Test
    fun firstLaunchDefaultsToNeonLuxeDarkAndSnapshotsClassicRollbackBackup() {
        AppThemeManager.init(context)
        UiExperimentManager.init(context)

        assertEquals(AppThemeStyle.MINIMAL_GRADIENT, AppThemeManager.themeStyle.value)
        assertTrue(AppThemeManager.isDarkTheme.value)
        assertEquals(MainScreenUiMode.MODERN_MINIMAL, UiExperimentManager.config.value.uiMode)

        val grad = AppThemeManager.customGradientConfig.value
        assertTrue(isNeonLuxePalette(grad.primaryArgb, grad.secondaryArgb, grad.useSecondColor))

        val backup = AppThemeManager.rollbackBackup.value
        assertNotNull(backup)
        assertEquals(AppThemeStyle.CLASSIC, backup?.themeStyle)
        assertFalse(backup?.isDark ?: true)
        assertEquals(MainScreenUiMode.CLASSIC, backup?.uiMode)
    }

    @Test
    fun upgradeFromExistingClassicThemeSnapshotsPriorStateAndRestoresCleanly() {
        // Simulate a user who previously had Classic Dark + Classic UI before Neon Luxe update
        context.applicationContext.getSharedPreferences("funky_talk_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("app_theme_style", AppThemeStyle.CLASSIC.name)
            .putBoolean("app_dark_theme", true)
            .putString("exp_main_ui_mode", MainScreenUiMode.CLASSIC.name)
            .commit()

        AppThemeManager.init(context)
        UiExperimentManager.init(context)

        assertEquals(AppThemeStyle.MINIMAL_GRADIENT, AppThemeManager.themeStyle.value)
        assertTrue(AppThemeManager.isDarkTheme.value)
        val backup = AppThemeManager.rollbackBackup.value
        assertNotNull(backup)
        assertEquals(AppThemeStyle.CLASSIC, backup?.themeStyle)
        assertTrue(backup?.isDark ?: false)
        assertEquals(MainScreenUiMode.CLASSIC, backup?.uiMode)

        // One-tap restore brings back the user's prior Classic Dark + Classic UI
        assertTrue(AppThemeManager.restoreThemeBackup(context))
        assertEquals(AppThemeStyle.CLASSIC, AppThemeManager.themeStyle.value)
        assertTrue(AppThemeManager.isDarkTheme.value)
        assertEquals(MainScreenUiMode.CLASSIC, UiExperimentManager.config.value.uiMode)

        // And the backup now points to Neon Luxe so the user can toggle forward again
        val swappedBackup = AppThemeManager.rollbackBackup.value
        assertEquals(AppThemeStyle.MINIMAL_GRADIENT, swappedBackup?.themeStyle)
        assertTrue(
            isNeonLuxePalette(
                swappedBackup!!.gradientConfig.primaryArgb,
                swappedBackup.gradientConfig.secondaryArgb,
                swappedBackup.gradientConfig.useSecondColor
            )
        )
    }

    @Test
    fun neonLuxeWorksInBothOldClassicAndNewMinimalUiWithOneTapClassicRollback() {
        AppThemeManager.init(context)
        UiExperimentManager.init(context)

        // Apply Neon Luxe to Old Classic UI
        AppThemeManager.applyNeonLuxeTheme(context, isDark = true, uiMode = MainScreenUiMode.CLASSIC)
        assertEquals(AppThemeStyle.MINIMAL_GRADIENT, AppThemeManager.themeStyle.value)
        assertEquals(MainScreenUiMode.CLASSIC, UiExperimentManager.config.value.uiMode)
        assertEquals(NeonLuxeVoltLime, AppThemeManager.customGradientConfig.value.primaryColor)
        assertEquals(NeonLuxeCrimson, AppThemeManager.customGradientConfig.value.secondaryColor)

        // Switch to Neon Mist Light on New Minimalist UI
        AppThemeManager.applyNeonLuxeTheme(context, isDark = false, uiMode = MainScreenUiMode.MODERN_MINIMAL)
        assertFalse(AppThemeManager.isDarkTheme.value)
        assertEquals(MainScreenUiMode.MODERN_MINIMAL, UiExperimentManager.config.value.uiMode)

        // One-tap Rollback to Original Classic Light
        AppThemeManager.rollbackToClassicOriginal(context, isDark = false)
        assertEquals(AppThemeStyle.CLASSIC, AppThemeManager.themeStyle.value)
        assertFalse(AppThemeManager.isDarkTheme.value)
        assertEquals(MainScreenUiMode.CLASSIC, UiExperimentManager.config.value.uiMode)
    }
}
