package com.example

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.CustomGradientThemeConfig
import com.example.ui.theme.GradientFlowStyle
import com.example.ui.theme.MainScreenUiMode
import com.example.ui.theme.MinimalGradientPresets
import com.example.ui.theme.MinimalSurfaceStyle
import com.example.ui.theme.UiExperimentConfig
import com.example.ui.theme.buildMinimalGradientFunkyColors
import com.example.ui.theme.contrastInkFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MinimalGradientThemeUnitTest {

    @Test
    fun dualColorMinimalGradientBuildsDarkAndLightPalettes() {
        val primary = Color(0xFF6366F1)
        val secondary = Color(0xFF22D3EE)

        val dark = buildMinimalGradientFunkyColors(
            isDark = true,
            primaryColor = primary,
            secondaryColor = secondary,
            flowStyle = GradientFlowStyle.SILK_ANGLE,
            glowIntensity = 0.8f,
            surfaceStyle = MinimalSurfaceStyle.FROSTED_GLASS
        )
        assertTrue(dark.isDark)
        assertTrue(dark.isMinimalGradient)
        assertEquals(primary, dark.mango)
        assertEquals(secondary, dark.secondaryAccent)
        assertEquals(2, dark.accentGradient.size)
        assertTrue(dark.bgGradient.size >= 2)
        assertEquals(GradientFlowStyle.SILK_ANGLE, dark.flowStyle)
        assertEquals(MinimalSurfaceStyle.FROSTED_GLASS, dark.surfaceStyle)
        assertEquals(0.8f, dark.glowIntensity, 0.001f)

        val light = buildMinimalGradientFunkyColors(
            isDark = false,
            primaryColor = primary,
            secondaryColor = secondary
        )
        assertFalse(light.isDark)
        assertTrue(light.isMinimalGradient)
        assertNotEquals(dark.bg, light.bg)
        assertNotEquals(dark.ink, light.ink)
    }

    @Test
    fun singleColorMinimalGradientLimitsToOneOrTwoColors() {
        val singleConfig = CustomGradientThemeConfig(
            primaryArgb = 0xFF64748B.toInt(),
            secondaryArgb = 0xFF64748B.toInt(),
            useSecondColor = false
        )
        assertEquals(1, singleConfig.activeColorCount)
        assertNull(singleConfig.secondaryColor)

        val dualConfig = CustomGradientThemeConfig(useSecondColor = true)
        assertEquals(2, dualConfig.activeColorCount)

        val palette = buildMinimalGradientFunkyColors(
            isDark = true,
            primaryColor = singleConfig.primaryColor,
            secondaryColor = singleConfig.secondaryColor
        )
        assertEquals(2, palette.accentGradient.size)
        assertNotEquals(singleConfig.primaryColor, palette.secondaryAccent)
    }

    @Test
    fun glowIntensityClampsAndGlassSurfaceReflectsSurfaceStyle() {
        val lowGlow = buildMinimalGradientFunkyColors(
            isDark = true,
            primaryColor = Color(0xFF6366F1),
            secondaryColor = Color(0xFF22D3EE),
            glowIntensity = -1.0f,
            surfaceStyle = MinimalSurfaceStyle.FROSTED_GLASS
        )
        val highGlow = buildMinimalGradientFunkyColors(
            isDark = true,
            primaryColor = Color(0xFF6366F1),
            secondaryColor = Color(0xFF22D3EE),
            glowIntensity = 2.0f,
            surfaceStyle = MinimalSurfaceStyle.SOFT_MATTE
        )
        assertEquals(0.25f, lowGlow.glowIntensity, 0.001f)
        assertEquals(1.0f, highGlow.glowIntensity, 0.001f)
        assertTrue(lowGlow.glassSurfaceColor().alpha < highGlow.glassSurfaceColor().alpha)
    }

    @Test
    fun contrastInkRespectsBrightAndDarkAccents() {
        assertEquals(Color(0xFF090D16), contrastInkFor(Color(0xFF22D3EE)))
        assertEquals(Color(0xFFFFFFFF), contrastInkFor(Color(0xFF4F46E5)))
    }

    @Test
    fun presetsIncludeBothDualAndSingleColorOptions() {
        assertTrue(MinimalGradientPresets.any { it.useSecondColor })
        assertTrue(MinimalGradientPresets.any { !it.useSecondColor })
        assertEquals(AppThemeStyle.values().toSet(), setOf(AppThemeStyle.CLASSIC, AppThemeStyle.MINIMAL_GRADIENT))
    }

    @Test
    fun experimentConfigGatingRespectsClassicAndPerScreenFlags() {
        val modernAll = UiExperimentConfig(uiMode = MainScreenUiMode.MODERN_MINIMAL)
        assertTrue(modernAll.isModernMinimalActive)
        assertTrue(modernAll.useModernHome)
        assertTrue(modernAll.useFloatingDock)
        assertTrue(modernAll.useModernDiscoverAndChats)
        assertTrue(modernAll.useModernProfile)

        val classicAll = modernAll.copy(uiMode = MainScreenUiMode.CLASSIC)
        assertFalse(classicAll.isModernMinimalActive)
        assertFalse(classicAll.useModernHome)
        assertFalse(classicAll.useFloatingDock)
        assertFalse(classicAll.useModernDiscoverAndChats)
        assertFalse(classicAll.useModernProfile)

        val selective = modernAll.copy(
            floatingGlassBottomBar = false,
            redesignedProfile = false
        )
        assertTrue(selective.useModernHome)
        assertFalse(selective.useFloatingDock)
        assertTrue(selective.useModernDiscoverAndChats)
        assertFalse(selective.useModernProfile)
    }

    @Test
    fun neonLuxePaletteProducesRestrainedObsidianAndIceMistThemes() {
        val dark = buildMinimalGradientFunkyColors(
            isDark = true,
            primaryColor = com.example.ui.theme.NeonLuxeVoltLime,
            secondaryColor = com.example.ui.theme.NeonLuxeCrimson,
            flowStyle = GradientFlowStyle.AURORA_GLOW,
            glowIntensity = 0.58f,
            surfaceStyle = MinimalSurfaceStyle.FROSTED_GLASS
        )
        assertTrue(dark.isNeonLuxe)
        assertEquals(com.example.ui.theme.NeonLuxeObsidian, dark.bg)
        assertEquals(Color(0xFF131317), dark.surface)
        assertEquals(com.example.ui.theme.NeonLuxeIceMist, dark.ink)
        assertEquals(com.example.ui.theme.NeonLuxeVoltLime, dark.mango)
        assertEquals(com.example.ui.theme.NeonLuxeVoltLime, dark.inkAccent)
        assertEquals(com.example.ui.theme.NeonLuxeObsidian, dark.onMango)
        assertEquals(com.example.ui.theme.NeonLuxeCrimson, dark.secondaryAccent)
        assertEquals(2, dark.accentGradient.size)
        assertEquals(3, dark.borderGradient.size)

        val light = buildMinimalGradientFunkyColors(
            isDark = false,
            primaryColor = com.example.ui.theme.NeonLuxeVoltLime,
            secondaryColor = com.example.ui.theme.NeonLuxeCrimson
        )
        assertTrue(light.isNeonLuxe)
        assertFalse(light.isDark)
        assertEquals(com.example.ui.theme.NeonLuxeIceMist, light.bg)
        assertEquals(com.example.ui.theme.NeonLuxeObsidian, light.ink)
        assertEquals(com.example.ui.theme.NeonLuxeObsidian, light.onMango)
        assertEquals(Color(0xFF5D8200), light.inkAccent)
    }

    @Test
    fun neonLuxePresetAndYeetalkRoomThemesArePresent() {
        val neonPreset = MinimalGradientPresets.firstOrNull { it.id == "neon_luxe" }
        assertEquals(0xFFBBEF1F.toInt(), neonPreset?.primaryArgb)
        assertEquals(0xFFFF0055.toInt(), neonPreset?.secondaryArgb)
        assertTrue(com.example.ui.screens.roomThemes.any { it.isNeonLuxe && it.isDark })
        assertTrue(com.example.ui.screens.roomThemes.any { it.isNeonLuxe && !it.isDark })
    }

    @Test
    fun yeetalkStageSizingKeepsSoloAvatarLargeWhenKeyboardOpens() {
        assertEquals(100, com.example.ui.screens.YeetalkStageSizing.computeAvatarSizeDp(1, isWatchingScreenShare = false, isImeVisible = false))
        assertEquals(100, com.example.ui.screens.YeetalkStageSizing.computeAvatarSizeDp(1, isWatchingScreenShare = false, isImeVisible = true))
        assertEquals(74, com.example.ui.screens.YeetalkStageSizing.computeAvatarSizeDp(3, isWatchingScreenShare = false, isImeVisible = true))
        assertEquals(64, com.example.ui.screens.YeetalkStageSizing.computeAvatarSizeDp(6, isWatchingScreenShare = false, isImeVisible = false))
        assertEquals(54, com.example.ui.screens.YeetalkStageSizing.computeAvatarSizeDp(1, isWatchingScreenShare = true, isImeVisible = false))
    }

    @Test
    fun storiesNotesDemoStateHelpersUpdateNotesStoriesAndViewedStatus() {
        val initial = com.example.ui.components.StoriesNotesDemoDefaults.createInitialItems(
            selfName = "Aarav",
            selfAvatar = "",
            selfCountry = "in"
        )
        assertTrue(initial.first().isSelf)
        assertEquals("Aarav", initial.first().displayName)

        val longNote = "x".repeat(80)
        val withNote = com.example.ui.components.StoriesNotesDemoDefaults.withUpdatedSelfNote(
            items = initial,
            noteText = longNote,
            musicTag = "Lo-fi"
        )
        assertEquals(60, withNote.first().noteText?.length)
        assertEquals("Lo-fi", withNote.first().musicTag)

        val cleared = com.example.ui.components.StoriesNotesDemoDefaults.withUpdatedSelfNote(
            items = withNote,
            noteText = "   ",
            musicTag = "Lo-fi"
        )
        assertNull(cleared.first().noteText)
        assertNull(cleared.first().musicTag)

        val slide = com.example.ui.components.DemoStorySlide(
            id = "s_1",
            gradientIndex = 0,
            caption = "Hello",
            stickerEmoji = "🔥",
            createdAtLabel = "Just now"
        )
        val withStory = com.example.ui.components.StoriesNotesDemoDefaults.withAddedSelfStory(cleared, slide)
        assertEquals(1, withStory.first().stories.size)
        assertFalse(withStory.first().isViewed)

        val viewed = com.example.ui.components.StoriesNotesDemoDefaults.withMarkedViewed(withStory, "demo_sora")
        assertTrue(viewed.first { it.id == "demo_sora" }.isViewed)
    }
}

