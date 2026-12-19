package com.example

import com.example.voiceroom.RoomThemeAccess
import com.example.voiceroom.RoomThemeEffect
import com.example.voiceroom.RoomThemesRepository
import com.example.voiceroom.ThemeChangeError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomThemesConfigAndErrorTest {

    @Test
    fun parseThemeConfig_parsesValidV1AndFallsBackOnUnknownEffect() {
        val raw = """
            {"version":1,"background":{"type":"gradient","angle":160,"colors":["#0F0C29","#302B63","#24243E"]},
             "accent":"#8E7CFF","seat_ring":"#C3B8FF","text_mode":"light",
             "effect":"stars","effect_intensity":0.6}
        """.trimIndent()
        val parsed = RoomThemesRepository.parseThemeConfig(raw)
        assertEquals(1, parsed.version)
        assertEquals(160f, parsed.gradientAngleDegrees, 0.01f)
        assertEquals(3, parsed.colors.size)
        assertTrue(parsed.isLightText)
        assertEquals(RoomThemeEffect.STARS, parsed.effect)
        assertEquals(0.6f, parsed.effectIntensity, 0.01f)

        val unknownEffect = RoomThemesRepository.parseThemeConfig(
            """{"background":{"colors":["#111111","#222222"]},"text_mode":"dark","effect":"tornado","effect_intensity":2.5}"""
        )
        assertEquals(RoomThemeEffect.NONE, unknownEffect.effect)
        assertFalse(unknownEffect.isLightText)
        assertEquals(1f, unknownEffect.effectIntensity, 0.01f)
    }

    @Test
    fun parseThemeConfig_neverCrashesOnMalformedInput() {
        assertEquals(RoomThemesRepository.DEFAULT_THEME.config, RoomThemesRepository.parseThemeConfig(null))
        assertEquals(RoomThemesRepository.DEFAULT_THEME.config, RoomThemesRepository.parseThemeConfig(""))
        assertEquals(RoomThemesRepository.DEFAULT_THEME.config, RoomThemesRepository.parseThemeConfig("not-json"))
        val badColors = RoomThemesRepository.parseThemeConfig("""{"background":{"colors":["oops"]}}""")
        assertTrue(badColors.colors.size >= 2)
    }

    @Test
    fun parseCatalogJson_filtersInactiveSortsAndResolvesUnknownToDefault() {
        val catalogJson = """
            [
              {"key":"aurora","name":"Aurora","sort_order":2,"is_active":true,"is_premium":true,"config":{"background":{"colors":["#000000","#00FFAA"]},"effect":"aurora","effect_intensity":0.8}},
              {"key":"retired","name":"Retired","sort_order":1,"is_active":false,"is_premium":false,"config":{}},
              {"key":"default","name":"Default","sort_order":0,"is_active":true,"is_premium":false,"config":{"background":{"colors":["#0B1120","#172038"]},"effect":"none","effect_intensity":0}}
            ]
        """.trimIndent()
        val parsed = RoomThemesRepository.parseCatalogJson(catalogJson)
        assertEquals(listOf("default", "aurora"), parsed.map { it.key })
        assertTrue(parsed[1].isPremium)
        assertEquals("default", RoomThemesRepository.resolveTheme("does_not_exist", parsed).key)
        assertEquals("aurora", RoomThemesRepository.resolveTheme("aurora", parsed).key)
    }

    @Test
    fun parseThemeAccessAndErrorMapping_matchBackendContract() {
        val openAccess = RoomThemesRepository.parseThemeAccessJson("""{"premium_requires_vip":false,"can_use_premium":true}""")
        assertFalse(openAccess.shouldLockPremium)

        val lockedAccess = RoomThemesRepository.parseThemeAccessJson("""{"premium_requires_vip":true,"can_use_premium":false}""")
        assertTrue(lockedAccess.shouldLockPremium)
        assertFalse(RoomThemeAccess(premiumRequiresVip = true, canUsePremium = true).shouldLockPremium)

        assertEquals(ThemeChangeError.TooFast, RoomThemesRepository.mapSetRoomThemeError("""{"message":"too_fast"}"""))
        assertEquals("Slow down a little", ThemeChangeError.TooFast.toastMessage)
        assertEquals(ThemeChangeError.NotHost, RoomThemesRepository.mapSetRoomThemeError("not_host"))
        assertEquals("Only the host can change the theme", ThemeChangeError.NotHost.toastMessage)
        assertEquals(ThemeChangeError.VipRequired, RoomThemesRepository.mapSetRoomThemeError("vip_required"))
        assertEquals("Premium themes are for VIP hosts", ThemeChangeError.VipRequired.toastMessage)
        assertEquals(ThemeChangeError.RoomEnded, RoomThemesRepository.mapSetRoomThemeError("room_ended"))
        assertTrue(ThemeChangeError.RoomEnded.shouldCloseSheet)
        assertEquals(ThemeChangeError.Other, RoomThemesRepository.mapSetRoomThemeError("theme_not_found"))
        assertEquals("Could not change theme", ThemeChangeError.Other.toastMessage)
    }
}
