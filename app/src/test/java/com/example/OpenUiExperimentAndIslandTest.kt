package com.example

import com.example.songs.RoomSongState
import com.example.ui.components.OpenUiPulseKind
import com.example.ui.components.resolveOpenUiPulseIslandState
import com.example.ui.theme.MainScreenUiMode
import com.example.ui.theme.UiExperimentConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenUiExperimentAndIslandTest {

    // -----------------------------------------------------------------------
    // Rollbackable UI Mode Routing Tests
    // -----------------------------------------------------------------------

    @Test
    fun openUiRemix_enablesBothModernCompatibilityAndOpenUiFlags() {
        val cfg = UiExperimentConfig(uiMode = MainScreenUiMode.OPEN_UI_REMIX)
        assertTrue(cfg.isOpenUiRemixActive)
        assertFalse(cfg.isModernMinimalActive)
        assertFalse(cfg.isClassicActive)
        assertTrue(cfg.useModernHome)
        assertTrue(cfg.useFloatingDock)
        assertTrue(cfg.useModernDiscoverAndChats)
        assertTrue(cfg.useModernProfile)
        assertTrue(cfg.useLivingIsland)
        assertTrue(cfg.useRemixedHome)
        assertTrue(cfg.useRemixedDock)
        assertTrue(cfg.useRemixedCards)
    }

    @Test
    fun modernMinimal_keepsOpenUiFlagsOffAndModernFlagsOn() {
        val cfg = UiExperimentConfig(uiMode = MainScreenUiMode.MODERN_MINIMAL)
        assertTrue(cfg.isModernMinimalActive)
        assertFalse(cfg.isOpenUiRemixActive)
        assertTrue(cfg.useModernHome)
        assertTrue(cfg.useFloatingDock)
        assertTrue(cfg.useModernDiscoverAndChats)
        assertTrue(cfg.useModernProfile)
        assertFalse(cfg.useLivingIsland)
        assertFalse(cfg.useRemixedHome)
        assertFalse(cfg.useRemixedDock)
        assertFalse(cfg.useRemixedCards)
    }

    @Test
    fun classicRollback_disablesBothModernAndOpenUiFlags() {
        val cfg = UiExperimentConfig(uiMode = MainScreenUiMode.CLASSIC)
        assertTrue(cfg.isClassicActive)
        assertFalse(cfg.isModernMinimalActive)
        assertFalse(cfg.isOpenUiRemixActive)
        assertFalse(cfg.useModernHome)
        assertFalse(cfg.useFloatingDock)
        assertFalse(cfg.useModernDiscoverAndChats)
        assertFalse(cfg.useModernProfile)
        assertFalse(cfg.useLivingIsland)
        assertFalse(cfg.useRemixedHome)
        assertFalse(cfg.useRemixedDock)
        assertFalse(cfg.useRemixedCards)
    }

    @Test
    fun granularOpenUiToggles_allowTurningOffIslandOnly() {
        val cfg = UiExperimentConfig(
            uiMode = MainScreenUiMode.OPEN_UI_REMIX,
            openUiLivingIsland = false,
            openUiRemixedHome = true,
            openUiRemixedDock = true,
            openUiRemixedCards = true
        )
        assertFalse(cfg.useLivingIsland)
        assertTrue(cfg.useRemixedHome)
        assertTrue(cfg.useRemixedDock)
        assertTrue(cfg.useRemixedCards)
    }

    // -----------------------------------------------------------------------
    // Live Pulse Island Strict Priority Resolver Tests (100% Real State)
    // -----------------------------------------------------------------------

    @Test
    fun pulseIsland_activePlayingSongTakesTopPriority() {
        val song = RoomSongState(
            roomId = "room-1",
            trackId = "track-42",
            title = "Midnight Lo-Fi",
            status = "playing",
            startedBy = "Aarav"
        )
        val state = resolveOpenUiPulseIslandState(
            isOnline = true,
            activeRoomId = "room-1",
            activeRoomTitle = "English Chill",
            isMicOn = true,
            isActiveRoomHost = true,
            pendingMicRequestCount = 3,
            songState = song,
            searchingGameName = "ludo",
            activeGameLobbyName = "xo",
            liveRoomCount = 8,
            onlineFriendsCount = 12
        )
        assertEquals(OpenUiPulseKind.ACTIVE_SONG, state.kind)
        assertEquals("Midnight Lo-Fi", state.title)
        assertEquals("♪", state.badgeText)
        assertEquals("Open Room", state.ctaLabel)
        assertTrue(state.isAnimating)
    }

    @Test
    fun pulseIsland_stoppedSongFallsThroughToHostMicRequests() {
        val stopped = RoomSongState(roomId = "room-1", trackId = null, status = "stopped")
        val state = resolveOpenUiPulseIslandState(
            isOnline = true,
            activeRoomId = "room-1",
            activeRoomTitle = "Hindi Adda",
            isMicOn = false,
            isActiveRoomHost = true,
            pendingMicRequestCount = 2,
            songState = stopped,
            searchingGameName = null,
            activeGameLobbyName = null,
            liveRoomCount = 4,
            onlineFriendsCount = 5
        )
        assertEquals(OpenUiPulseKind.PENDING_MIC_REQUESTS, state.kind)
        assertEquals("2 mic requests", state.title)
        assertEquals("+2", state.badgeText)
        assertEquals("Review", state.ctaLabel)
        assertTrue(state.isAnimating)
    }

    @Test
    fun pulseIsland_nonHostInActiveRoomShowsVoiceRoomState() {
        val state = resolveOpenUiPulseIslandState(
            isOnline = true,
            activeRoomId = "room-2",
            activeRoomTitle = "Korean Practice",
            isMicOn = false,
            isActiveRoomHost = false,
            pendingMicRequestCount = 5,
            songState = null,
            searchingGameName = null,
            activeGameLobbyName = null,
            liveRoomCount = 3,
            onlineFriendsCount = 2
        )
        assertEquals(OpenUiPulseKind.ACTIVE_VOICE_ROOM, state.kind)
        assertEquals("Korean Practice", state.title)
        assertEquals("MUTE", state.badgeText)
        assertEquals("Return", state.ctaLabel)
        assertTrue(state.isAnimating)
    }

    @Test
    fun pulseIsland_searchingGameShowsGameActivity() {
        val state = resolveOpenUiPulseIslandState(
            isOnline = true,
            activeRoomId = null,
            activeRoomTitle = null,
            isMicOn = false,
            isActiveRoomHost = false,
            pendingMicRequestCount = 0,
            songState = null,
            searchingGameName = "ludo",
            activeGameLobbyName = null,
            liveRoomCount = 2,
            onlineFriendsCount = 4
        )
        assertEquals(OpenUiPulseKind.GAME_ACTIVITY, state.kind)
        assertEquals("Finding Ludo match", state.title)
        assertEquals("Open Games", state.ctaLabel)
        assertTrue(state.isAnimating)
    }

    @Test
    fun pulseIsland_offlineShowsCalmNoticeWithNoFakeCounts() {
        val state = resolveOpenUiPulseIslandState(
            isOnline = false,
            activeRoomId = null,
            activeRoomTitle = null,
            isMicOn = false,
            isActiveRoomHost = false,
            pendingMicRequestCount = 0,
            songState = null,
            searchingGameName = null,
            activeGameLobbyName = null,
            liveRoomCount = 5,
            onlineFriendsCount = 9
        )
        assertEquals(OpenUiPulseKind.OFFLINE, state.kind)
        assertEquals("Offline mode", state.title)
        assertNull(state.badgeText)
        assertFalse(state.isAnimating)
    }

    @Test
    fun pulseIsland_idleZeroRoomsDoesNotFakeActivity() {
        val state = resolveOpenUiPulseIslandState(
            isOnline = true,
            activeRoomId = null,
            activeRoomTitle = null,
            isMicOn = false,
            isActiveRoomHost = false,
            pendingMicRequestCount = 0,
            songState = null,
            searchingGameName = null,
            activeGameLobbyName = null,
            liveRoomCount = 0,
            onlineFriendsCount = 0
        )
        assertEquals(OpenUiPulseKind.IDLE_LIVE_PULSE, state.kind)
        assertEquals("Quiet right now", state.title)
        assertEquals("Start Room", state.ctaLabel)
        assertNull(state.badgeText)
        assertFalse(state.isAnimating)
    }

    @Test
    fun pulseIsland_idleWithRealRoomsShowsRealCounts() {
        val state = resolveOpenUiPulseIslandState(
            isOnline = true,
            activeRoomId = null,
            activeRoomTitle = null,
            isMicOn = false,
            isActiveRoomHost = false,
            pendingMicRequestCount = 0,
            songState = null,
            searchingGameName = null,
            activeGameLobbyName = null,
            liveRoomCount = 6,
            onlineFriendsCount = 11
        )
        assertEquals(OpenUiPulseKind.IDLE_LIVE_PULSE, state.kind)
        assertEquals("6 live rooms", state.title)
        assertEquals("6", state.badgeText)
        assertEquals("Explore", state.ctaLabel)
        assertTrue(state.isAnimating)
    }
}
