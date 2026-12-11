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
    fun storiesParsersParseAndRoundTripAuthorsAndNotesSafely() {
        val noteJson = org.json.JSONObject().apply {
            put("uid", "user_1")
            put("name", "Aarav")
            put("text", "Vibing in voice room")
            put("emoji", "🎧")
            put("ts", 1_700_000_000L)
            put("exp", 1_700_086_400L)
        }
        val parsedNote = com.example.stories.StoriesParsers.parseNote(noteJson)
        assertEquals("user_1", parsedNote?.uid)
        assertEquals("Aarav", parsedNote?.name)
        assertEquals("Vibing in voice room", parsedNote?.text)
        assertEquals("🎧", parsedNote?.emoji)
        assertEquals(1_700_000_000_000L, parsedNote?.tsMs)

        val emptyNote = com.example.stories.StoriesParsers.parseNote(
            org.json.JSONObject().put("uid", "user_2").put("text", "  ").put("emoji", "")
        )
        assertNull(emptyNote)

        val authorJson = org.json.JSONObject().apply {
            put("uid", "user_1")
            put("name", "Aarav")
            put("items", org.json.JSONArray().put(
                org.json.JSONObject().apply {
                    put("id", "s_1")
                    put("type", "text")
                    put("text", "Hello world")
                    put("bg", 2)
                    put("seen", false)
                    put("ts", 1_700_000_100L)
                    put("exp", 1_700_086_500L)
                }
            ))
        }
        val author = com.example.stories.StoriesParsers.parseAuthor(authorJson)
        assertEquals("user_1", author?.uid)
        assertEquals(1, author?.items?.size)
        assertFalse(author?.allSeen ?: true)
    }
}

