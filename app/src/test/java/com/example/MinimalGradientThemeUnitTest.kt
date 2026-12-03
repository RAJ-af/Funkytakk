package com.example

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.CustomGradientThemeConfig
import com.example.ui.theme.YeetalkMinimalGradientPresets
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
            secondaryColor = secondary
        )
        assertTrue(dark.isDark)
        assertTrue(dark.isMinimalGradient)
        assertEquals(primary, dark.mango)
        assertEquals(secondary, dark.secondaryAccent)
        assertEquals(2, dark.accentGradient.size)
        assertTrue(dark.bgGradient.size >= 2)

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
    fun contrastInkRespectsBrightAndDarkAccents() {
        assertEquals(Color(0xFF090D16), contrastInkFor(Color(0xFF22D3EE)))
        assertEquals(Color(0xFFFFFFFF), contrastInkFor(Color(0xFF4F46E5)))
    }

    @Test
    fun presetsIncludeBothDualAndSingleColorOptions() {
        assertTrue(YeetalkMinimalGradientPresets.any { it.useSecondColor })
        assertTrue(YeetalkMinimalGradientPresets.any { !it.useSecondColor })
        assertEquals(AppThemeStyle.values().toSet(), setOf(AppThemeStyle.CLASSIC, AppThemeStyle.YEETALK_GRADIENT))
    }
}
