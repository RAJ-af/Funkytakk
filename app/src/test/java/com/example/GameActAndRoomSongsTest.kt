package com.example

import com.example.audio.AudioCoordinator
import com.example.audio.AudioOwner
import com.example.hub.GameActions
import com.example.songs.RoomSongLogic
import com.example.songs.RoomSongState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameActAndRoomSongsTest {

    // -----------------------------------------------------------------------
    // game:act Exact Payload Contract Tests
    // -----------------------------------------------------------------------

    @Test
    fun xoPlace_buildsExactLowercasePayload() {
        val action = GameActions.xoPlace(4)
        assertEquals("place", action.getString("type"))
        assertEquals(4, action.getInt("cell"))
        assertEquals(2, action.length())
    }

    @Test
    fun snakesRoll_buildsExactLowercasePayload() {
        val action = GameActions.snakesRoll()
        assertEquals("roll", action.getString("type"))
        assertEquals(1, action.length())
    }

    @Test
    fun ludoRollAndMove_buildExactLowercasePayloads() {
        val roll = GameActions.ludoRoll()
        assertEquals("roll", roll.getString("type"))
        assertEquals(1, roll.length())

        val move = GameActions.ludoMove(2)
        assertEquals("move", move.getString("type"))
        assertEquals(2, move.getInt("token"))
        assertEquals(2, move.length())
    }

    @Test
    fun carromShoot_buildsExactLowercasePayloadWithNumbers() {
        val shoot = GameActions.carromShoot(x = 512.5, angle = -1.2, power = 0.85)
        assertEquals("shoot", shoot.getString("type"))
        assertEquals(512.5, shoot.getDouble("x"), 0.0001)
        assertEquals(-1.2, shoot.getDouble("angle"), 0.0001)
        assertEquals(0.85, shoot.getDouble("power"), 0.0001)
        assertEquals(4, shoot.length())
    }

    @Test
    fun quietRefusalErrors_matchSpecList() {
        assertTrue(GameActions.isQuietRefusal("not_your_turn"))
        assertTrue(GameActions.isQuietRefusal("bad_phase"))
        assertTrue(GameActions.isQuietRefusal("illegal_move"))
        assertTrue(GameActions.isQuietRefusal("not_playing"))
        assertTrue(GameActions.isQuietRefusal("in_flight"))
        assertFalse(GameActions.isQuietRefusal("bad_action"))
        assertFalse(GameActions.isQuietRefusal("timeout"))
    }

    // -----------------------------------------------------------------------
    // Room Songs Pure Logic Tests
    // -----------------------------------------------------------------------

    @Test
    fun mapMimeToExt_allowsMp3M4aOgg_rejectsWav() {
        assertEquals("mp3", RoomSongLogic.mapMimeToExt("audio/mpeg", "song.mp3"))
        assertEquals("m4a", RoomSongLogic.mapMimeToExt("audio/mp4", "track.m4a"))
        assertEquals("ogg", RoomSongLogic.mapMimeToExt("audio/ogg", "clip.ogg"))
        assertNull(RoomSongLogic.mapMimeToExt("audio/wav", "beat.wav"))
        assertNull(RoomSongLogic.mapMimeToExt("audio/x-wav", "beat.wav"))
        assertNull(RoomSongLogic.mapMimeToExt("application/octet-stream", "beat.wav"))
        assertEquals("mp3", RoomSongLogic.mapMimeToExt("application/octet-stream", "fallback.mp3"))
    }

    @Test
    fun sanitizeSongTitle_stripsExtensionAndCapsAt80Chars() {
        assertEquals("My Favorite Track", RoomSongLogic.sanitizeSongTitle("My Favorite Track.mp3"))
        assertEquals("Untitled Song", RoomSongLogic.sanitizeSongTitle("   "))
        val longName = "a".repeat(120) + ".m4a"
        assertEquals(80, RoomSongLogic.sanitizeSongTitle(longName).length)
    }

    @Test
    fun mapRoomSongError_mapsAllSpecCodes() {
        assertEquals("Use MP3, M4A or OGG", RoomSongLogic.mapRoomSongError("bad_ext"))
        assertTrue(RoomSongLogic.mapRoomSongError("library_full").contains("full"))
        assertTrue(RoomSongLogic.mapRoomSongError("daily_limit").contains("Daily"))
        assertTrue(RoomSongLogic.mapRoomSongError("song_in_use").contains("playing"))
        assertTrue(RoomSongLogic.mapRoomSongError("hub_unreachable").contains("unreachable"))
        assertTrue(RoomSongLogic.mapRoomSongError("not_allowed").contains("host"))
    }

    @Test
    fun clockOffsetSync_andDriftThreshold() {
        val state = RoomSongState(
            roomId = "room-1",
            trackId = "t-1",
            songUrl = "https://example.invalid/signed",
            title = "Test",
            durationMs = 180_000L,
            status = "playing",
            positionMs = 10_000L,
            updatedAtMs = 100_000L,
            serverNowMs = 102_000L,
            localReceivedElapsedMs = 50_000L
        )
        // 3s after receiving -> server time is 105_000 -> elapsed since update is 5_000 -> target 15_000
        val target = RoomSongLogic.computeTargetPositionMs(state, localNowElapsedMs = 53_000L)
        assertEquals(15_000L, target)
        assertFalse(RoomSongLogic.shouldSeekForDrift(currentPositionMs = 14_000L, targetPositionMs = 15_000L))
        assertTrue(RoomSongLogic.shouldSeekForDrift(currentPositionMs = 13_000L, targetPositionMs = 15_000L))
    }

    @Test
    fun parseRoomSongState_andLibraryJson() {
        val rawState = JSONObject(
            """
            {
              "room_id": "r123",
              "track_id": "trk1",
              "song_url": "https://r2.example.invalid/s",
              "title": "Chill Vibes",
              "duration_ms": 205000,
              "status": "playing",
              "position_ms": 12000,
              "updated_at_ms": 999000,
              "server_now_ms": 1000000,
              "started_by": "Raj",
              "queue": [
                {"id": "q1", "title": "Next One", "duration_ms": 180000, "added_by": "Aarav"}
              ]
            }
            """.trimIndent()
        )
        val parsed = RoomSongLogic.parseRoomSongState(rawState, localReceivedElapsedMs = 5000L)!!
        assertEquals("r123", parsed.roomId)
        assertTrue(parsed.isPlaying)
        assertTrue(parsed.hasActiveOrQueued)
        assertEquals(1, parsed.queue.size)
        assertEquals("Aarav", parsed.queue.first().addedBy)

        val libJson = JSONObject(
            """
            {
              "songs": [
                {"id": "s1", "title": "Song One", "ext": "mp3", "size_bytes": 1024, "duration_ms": 90000}
              ],
              "limits": {"max_songs": 5, "daily_max": null, "uploaded_today": 1, "max_file_mb": 15}
            }
            """.trimIndent()
        )
        val lib = RoomSongLogic.parseSongLibraryJson(libJson)
        assertEquals(1, lib.songs.size)
        assertEquals(5, lib.limits.maxSongs)
        assertNull(lib.limits.dailyMax)
    }

    @Test
    fun audioCoordinator_enforcesPriorityAndMicDucking() {
        val callWins = AudioCoordinator.evaluate(
            isInDirectCall = true,
            isScreenShareAudioActive = true,
            isVoiceRoomActive = true,
            isMicOn = false
        )
        assertEquals(AudioOwner.DIRECT_CALL, callWins.owner)
        assertFalse(callWins.canPlaySong)
        assertEquals(0f, AudioCoordinator.computeEffectiveSongVolume(1f, false, callWins), 0.001f)

        val shareWins = AudioCoordinator.evaluate(
            isInDirectCall = false,
            isScreenShareAudioActive = true,
            isVoiceRoomActive = true,
            isMicOn = false
        )
        assertEquals(AudioOwner.SCREEN_SHARE_AUDIO, shareWins.owner)
        assertFalse(shareWins.canPlaySong)

        val micDucks = AudioCoordinator.evaluate(
            isInDirectCall = false,
            isScreenShareAudioActive = false,
            isVoiceRoomActive = true,
            isMicOn = true
        )
        assertEquals(AudioOwner.VOICE_ROOM, micDucks.owner)
        assertTrue(micDucks.canPlaySong)
        assertEquals(0.30f, AudioCoordinator.computeEffectiveSongVolume(1f, false, micDucks), 0.001f)
        assertEquals(0f, AudioCoordinator.computeEffectiveSongVolume(1f, true, micDucks), 0.001f)
    }
}
