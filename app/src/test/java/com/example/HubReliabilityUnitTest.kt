package com.example

import com.example.hub.HubCallLogEntry
import com.example.hub.HubParsers
import com.example.hub.HubProtocolLogic
import com.example.hub.HubResult
import com.example.hub.HubState
import com.example.hub.RoomPassCallTelemetry
import com.example.hub.TokenCallTelemetry
import com.example.stories.PendingNoteOutbox
import com.example.stories.PendingTextStoryOutbox
import com.example.stories.StoriesKitMapper
import com.example.stories.StoriesNotesRepository
import com.example.stories.StoriesOutboxLogic
import com.example.stories.StoriesParsers
import com.example.stories.StoryAuthor
import com.example.stories.StoryItem
import com.example.stories.UserNote
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HubReliabilityUnitTest {

    @Test
    fun appFlags_parsesGamesHubUrlAndEnabledFlags() {
        val parsed = AppFlagsRepository.parseFlagsJson(
            """{"games_hub_enabled":true,"games_hub_url":"https://hub.example.org:443","room_games_enabled":true}"""
        )!!
        assertTrue(parsed.gamesHubEnabled)
        assertEquals("https://hub.example.org:443", parsed.gamesHubUrl)
        assertTrue(parsed.roomGamesEnabled)
    }

    @Test
    fun evaluateHelloResult_transitionsReadyAndLegacyCleanly() {
        val readyPayload = JSONObject().apply {
            put("ok", true)
            put("version", 3)
            put("features", JSONArray(listOf("games", "vroom", "stories", "notes", "carrom", "ludo")))
            put("games", JSONArray(listOf("ludo", "carrom", "snakes", "xo")))
        }
        val readyState = HubProtocolLogic.evaluateHelloResult(HubResult.Ok(readyPayload))
        assertTrue(readyState is HubState.Ready)
        readyState as HubState.Ready
        assertEquals(3, readyState.version)
        assertTrue(HubProtocolLogic.hasFeature(readyState, "stories"))
        assertTrue(HubProtocolLogic.hasFeature(readyState, "notes"))
        assertTrue(HubProtocolLogic.hasRoomGameFeature(readyState, "carrom"))
        assertTrue(HubProtocolLogic.hasLobbyGameFeature(readyState, "ludo"))
        assertFalse(HubProtocolLogic.hasRoomGameFeature(readyState, "chess"))

        // Legacy v2 -> Legacy state
        val legacyPayload = JSONObject().put("ok", true).put("version", 2)
        val legacyV2 = HubProtocolLogic.evaluateHelloResult(HubResult.Ok(legacyPayload))
        assertTrue(legacyV2 is HubState.Legacy)
        assertEquals(2, (legacyV2 as HubState.Legacy).version)

        // 5s hello timeout -> Legacy state
        val helloTimeout = HubProtocolLogic.evaluateHelloResult(HubResult.Err("timeout"))
        assertTrue(helloTimeout is HubState.Legacy)
        assertEquals("hello_timeout_5s", (helloTimeout as HubState.Legacy).reason)

        // Unsupported -> Legacy state
        val unsupported = HubProtocolLogic.evaluateHelloResult(HubResult.Err("unsupported"))
        assertTrue(unsupported is HubState.Legacy)
    }

    @Test
    fun featureGate_deniesWhenReadyMissingSpecificFeature() {
        val partialReady = HubState.Ready(
            version = 3,
            features = setOf("games", "stories"),
            games = listOf("ludo")
        )
        assertTrue(HubProtocolLogic.hasFeature(partialReady, "stories"))
        assertFalse(HubProtocolLogic.hasFeature(partialReady, "notes"))
        assertFalse(HubProtocolLogic.hasRoomGameFeature(partialReady, "ludo"))
        assertTrue(HubProtocolLogic.hasLobbyGameFeature(partialReady, "ludo"))
        assertFalse(HubProtocolLogic.hasLobbyGameFeature(partialReady, "carrom"))
    }

    @Test
    fun appendCallEntry_keepsLatest30EntriesAndFormatsDiagnosticsReport() {
        var entries = emptyList<HubCallLogEntry>()
        for (i in 1..40) {
            entries = HubProtocolLogic.appendCallEntry(
                entries,
                HubCallLogEntry(
                    timestampMs = 1_700_000_000_000L + i * 100L,
                    event = "event_$i",
                    payloadBytes = i * 4,
                    result = if (i % 5 == 0) "timeout" else "ok",
                    latencyMs = 45L + i
                )
            )
        }
        assertEquals(HubProtocolLogic.MAX_CALL_HISTORY, entries.size)
        assertEquals("event_11", entries.first().event)
        assertEquals("event_40", entries.last().event)

        val report = HubProtocolLogic.formatDiagnosticsReport(
            flags = AppFlags(gamesHubEnabled = true, gamesHubUrl = "https://hub.example.org", roomGamesEnabled = true),
            state = HubState.Ready(version = 3, features = setOf("games", "vroom", "stories", "notes")),
            socketConnected = true,
            lastConnectError = null,
            lastHelloPayload = """{"ok":true,"version":3}""",
            pingLatencyMs = 42L,
            tokenTelemetry = TokenCallTelemetry(1_700_000_000_000L, 200, 120L, true, "ok"),
            roomPassTelemetry = RoomPassCallTelemetry(1_700_000_000_100L, 200, "host", 95L, true, "ok"),
            recentCalls = entries
        )
        assertTrue(report.contains("games_hub_enabled: true"))
        assertTrue(report.contains("games_hub_url: https://hub.example.org"))
        assertTrue(report.contains("game-token: http=200"))
        assertTrue(report.contains("game-room-pass: http=200 role=host"))
        assertTrue(report.contains("Last 30 Hub Calls"))
    }

    @Test
    fun storiesOutboxLogic_roundTripsAndPrunesAfter24Hours() {
        val now = 1_750_000_000_000L
        val freshNote = PendingNoteOutbox(uid = "u1", text = "Hello!", emoji = "✨", createdAtMs = now - 3_600_000L)
        val expiredNote = PendingNoteOutbox(uid = "u1", text = "Old", emoji = "", createdAtMs = now - StoriesOutboxLogic.OUTBOX_TTL_MS - 1L)
        val parsedNotes = StoriesOutboxLogic.notesFromJson(StoriesOutboxLogic.notesToJson(listOf(freshNote, expiredNote)))
        val prunedNotes = StoriesOutboxLogic.pruneExpiredNotes(parsedNotes, now)
        assertEquals(1, prunedNotes.size)
        assertEquals("Hello!", prunedNotes.first().text)

        val freshStory = PendingTextStoryOutbox(localId = "l1", uid = "u1", text = "Story", bgIndex = 2, createdAtMs = now - 60_000L)
        val expiredStory = PendingTextStoryOutbox(localId = "l2", uid = "u1", text = "Old", bgIndex = 0, createdAtMs = now - StoriesOutboxLogic.OUTBOX_TTL_MS - 500L)
        val parsedStories = StoriesOutboxLogic.storiesFromJson(StoriesOutboxLogic.storiesToJson(listOf(freshStory, expiredStory)))
        val prunedStories = StoriesOutboxLogic.pruneExpiredStories(parsedStories, now)
        assertEquals(1, prunedStories.size)
        assertEquals("l1", prunedStories.first().localId)

        assertTrue(StoriesOutboxLogic.isTransientFailureCode("offline"))
        assertTrue(StoriesOutboxLogic.isTransientFailureCode("timeout"))
        assertTrue(StoriesOutboxLogic.isTransientFailureCode("legacy"))
        assertFalse(StoriesOutboxLogic.isTransientFailureCode("bad_request"))
    }

    @Test
    fun parseRoomAndVroom_parsesBotPlayerAndHubV4BotsFeature() {
        val helloV4 = JSONObject().apply {
            put("ok", true)
            put("version", 4)
            put("features", JSONArray(listOf("games", "vroom", "bots", "stories", "notes", "xo", "ludo", "snakes", "carrom")))
        }
        val stateV4 = HubProtocolLogic.evaluateHelloResult(HubResult.Ok(helloV4))
        assertTrue(stateV4 is HubState.Ready)
        assertTrue(HubProtocolLogic.hasFeature(stateV4, "bots"))
        assertTrue(HubProtocolLogic.hasRoomGameFeature(stateV4, "carrom"))

        val roomJson = JSONObject().apply {
            put("code", "ROOM42")
            put("game", "carrom")
            put("max", 2)
            put("hostUid", "u1")
            put("status", "lobby")
            put("voiceRoomId", "vr-1")
            put(
                "players",
                JSONArray().apply {
                    put(JSONObject().put("uid", "u1").put("name", "Aarav").put("seat", 0).put("isHost", true))
                    put(JSONObject().put("uid", "bot:0").put("name", "").put("avatar", "https://ignored").put("seat", 1).put("bot", true))
                }
            )
        }
        val parsedRoom = HubParsers.parseRoomState(roomJson)!!
        assertEquals("waiting", parsedRoom.status)
        assertEquals(2, parsedRoom.players.size)
        val human = parsedRoom.players[0]
        val bot = parsedRoom.players[1]
        assertFalse(human.isBot)
        assertTrue(human.isHost)
        assertTrue(bot.isBot)
        assertFalse(bot.isHost)
        assertEquals("Practice Bot", bot.name)
        assertEquals(null, bot.avatar)

        val vroomJson = JSONObject(roomJson.toString()).apply {
            put("status", "ended")
        }
        val parsedVroom = HubParsers.parseVroomGameState(vroomJson)!!
        assertEquals("over", parsedVroom.status)
        assertEquals(2, parsedVroom.players.size)
        assertTrue(parsedVroom.players[1].isBot)
        assertEquals("Practice Bot", parsedVroom.players[1].name)
        assertEquals(null, parsedVroom.players[1].avatar)
    }

    @Test
    fun storiesProtocol_parsesFeedAuthorsAndUploadUrlResponse() {
        val feedJson = JSONObject().apply {
            put(
                "authors",
                JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("uid", "u2")
                            put("name", "Maya")
                            put("allSeen", false)
                            put(
                                "items",
                                JSONArray().apply {
                                    put(
                                        JSONObject().apply {
                                            put("id", "st-1")
                                            put("type", "image")
                                            put("url", "https://cdn.example/1.jpg")
                                            put("seen", false)
                                            put("mine", "🔥")
                                            put("views", 12)
                                            put("ts", 1_750_000_000L)
                                        }
                                    )
                                }
                            )
                        }
                    )
                }
            )
        }
        val authors = StoriesParsers.parseFeedAuthors(feedJson)
        assertEquals(1, authors.size)
        assertEquals("u2", authors[0].uid)
        assertEquals("st-1", authors[0].items[0].id)
        assertEquals("🔥", authors[0].items[0].mine)
        assertEquals(12, authors[0].items[0].views)

        val fallbackAuthors = StoriesParsers.parseFeedAuthors(
            JSONObject().put("stories", feedJson.getJSONArray("authors"))
        )
        assertEquals(1, fallbackAuthors.size)

        val uploadJson = JSONObject().apply {
            put("id", "up-123")
            put("putUrl", "https://r2.example/put/up-123?sig=1")
            put("publicUrl", "https://cdn.example/up-123.jpg")
            put("headers", JSONObject().put("Content-Type", "image/jpeg").put("Authorization", "should-strip"))
        }
        val parsedUpload = StoriesParsers.parseUploadUrlResponse(uploadJson)
        assertNotNull(parsedUpload)
        assertEquals("up-123", parsedUpload!!.id)
        assertEquals("https://r2.example/put/up-123?sig=1", parsedUpload.putUrl)
        assertEquals("image/jpeg", parsedUpload.headers["Content-Type"])
        assertFalse(parsedUpload.headers.containsKey("Authorization"))
    }

    @Test
    fun storiesKitMapper_ordersTilesCorrectlyAndNeverMapsGenericFallbackError() {
        val seenAuthor = StoryAuthor(
            uid = "u-seen",
            name = "SeenFriend",
            allSeen = true,
            latestMs = 5000L,
            items = listOf(StoryItem(id = "s1", type = "text", text = "hi", seen = true, tsMs = 5000L))
        )
        val unseenAuthor = StoryAuthor(
            uid = "u-unseen",
            name = "UnseenFriend",
            allSeen = false,
            latestMs = 2000L,
            items = listOf(StoryItem(id = "s2", type = "text", text = "yo", seen = false, tsMs = 2000L))
        )
        val emojiOnlyNote = UserNote(uid = "u-note-only", name = "NoteFriend", text = "", emoji = "☕", tsMs = 4000L)
        val emptyNote = UserNote(uid = "u-empty", name = "Empty", text = "", emoji = "", tsMs = 4000L)

        val tiles = StoriesKitMapper.buildStoryTiles(
            currentUid = "me",
            selfName = "Aarav",
            selfAvatar = "https://cdn.example/me.jpg",
            authors = listOf(seenAuthor, unseenAuthor),
            notes = listOf(emojiOnlyNote, emptyNote)
        )
        assertEquals(4, tiles.size)
        assertEquals("me", tiles[0].uid)
        assertTrue(tiles[0].isMe)
        assertEquals("u-unseen", tiles[1].uid)
        assertEquals("u-seen", tiles[2].uid)
        assertEquals("u-note-only", tiles[3].uid)
        assertEquals("☕", tiles[3].noteText)
        assertNull(tiles[3].noteEmoji)

        val viewerAuthors = StoriesKitMapper.toViewerAuthors(listOf(seenAuthor, unseenAuthor), currentUid = "me")
        assertEquals(listOf("u-unseen", "u-seen"), viewerAuthors.map { it.uid })

        val errorCodes = listOf(
            "bad_type", "unsupported_format", "too_large", "too_many",
            "daily_limit", "media_not_configured", "put_failed", "video_too_long"
        )
        errorCodes.forEach { code ->
            val msg = StoriesNotesRepository.localizedStoryErrorMessage(null, code)
            assertTrue("Expected non-blank message for $code", msg.isNotBlank())
            assertFalse("Must never show old generic error for $code", msg.contains("Could not upload story right now"))
        }
    }
}
