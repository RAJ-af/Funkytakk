package com.example.hub

import android.content.Context
import android.os.SystemClock
import com.example.AppFlagsRepository
import com.example.GameRoomPassRequest
import com.example.R
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import io.socket.client.Socket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Domain repository for Games Hub & Voice Room board games backed by [HubClient] as the
 * single source of truth for socket connectivity, `hub:hello` handshake, and `hubCall` RPCs.
 */
object GameHubRepository {
    private const val PASS_REFRESH_THRESHOLD_MS = 10L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var initialized = false

    val hubState: StateFlow<HubState> = HubClient.state
    val availability: StateFlow<HubAvailability> = HubClient.availability
    val isConnected: StateFlow<Boolean> = HubClient.isConnected
    val serverClockOffsetMs: StateFlow<Long> = HubClient.serverClockOffsetMs

    private val _roomState = MutableStateFlow<HubRoomState?>(null)
    val roomState: StateFlow<HubRoomState?> = _roomState.asStateFlow()

    private val _gameStateJson = MutableStateFlow<JSONObject?>(null)
    val gameStateJson: StateFlow<JSONObject?> = _gameStateJson.asStateFlow()

    private val _gameOver = MutableStateFlow<HubGameOver?>(null)
    val gameOver: StateFlow<HubGameOver?> = _gameOver.asStateFlow()

    private val _searchingGame = MutableStateFlow<String?>(null)
    val searchingGame: StateFlow<String?> = _searchingGame.asStateFlow()

    private val _recentEmote = MutableSharedFlow<HubEmoteEvent>(extraBufferCapacity = 24)
    val recentEmote: SharedFlow<HubEmoteEvent> = _recentEmote.asSharedFlow()

    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val notices: SharedFlow<String> = _notices.asSharedFlow()

    private val _hubReadyEvents = MutableSharedFlow<JSONObject>(extraBufferCapacity = 8)
    val hubReadyEvents: SharedFlow<JSONObject> = _hubReadyEvents.asSharedFlow()

    private val _resumedToGame = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val resumedToGame: SharedFlow<String> = _resumedToGame.asSharedFlow()

    private val _feedUpdates = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 64)
    val feedUpdates: SharedFlow<Pair<String, String>> = _feedUpdates.asSharedFlow()

    private val _storyReactedEvents = MutableSharedFlow<JSONObject>(extraBufferCapacity = 32)
    val storyReactedEvents: SharedFlow<JSONObject> = _storyReactedEvents.asSharedFlow()

    private val _vroomState = MutableStateFlow<VroomGameState?>(null)
    val vroomState: StateFlow<VroomGameState?> = _vroomState.asStateFlow()

    @Volatile
    private var watchedVoiceRoomId: String? = null

    @Volatile
    private var watchedVoiceRole: String? = null

    @Volatile
    private var watchedPass: String? = null

    @Volatile
    private var watchedPassExpiresAtMs: Long = 0L

    @Volatile
    private var passRefreshJob: Job? = null

    fun currentServerNowMs(): Long = HubClient.currentServerNowMs()

    fun hasFeature(feature: String): Boolean = HubClient.hasFeature(feature)

    fun canUseBots(): Boolean = HubClient.hasFeature("bots")

    fun canPlayRoomBoardGame(gameId: String): Boolean = HubClient.hasRoomGameFeature(gameId)

    fun canPlayLobbyGame(gameId: String): Boolean = HubClient.hasLobbyGameFeature(gameId)

    fun reconnectNow() = HubClient.reconnectNow()

    fun init(context: Context) {
        val ctx = context.applicationContext
        HubClient.init(ctx)
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            initialized = true

            HubClient.registerSocketListenerConfigurator { socket ->
                attachDomainListeners(socket)
            }

            scope.launch {
                launch {
                    HubClient.readyEvents.collect { ready ->
                        val rawObj = runCatching {
                            if (ready.rawPayload.isNotBlank()) JSONObject(ready.rawPayload) else JSONObject()
                        }.getOrDefault(JSONObject())
                        _hubReadyEvents.tryEmit(rawObj)
                        reWatchActiveVoiceRoomOnReady()
                    }
                }
                launch {
                    HubClient.resumedPayloads.collect { resumedObj ->
                        applyResumedPayload(resumedObj)
                    }
                }
            }
        }
    }

    fun onSignedIn(context: Context) {
        init(context)
        HubClient.onSignedIn(context)
    }

    fun onSignedOut() {
        clearVoiceWatchInternal()
        clearGameSessionState()
        HubClient.onSignedOut()
    }

    fun clearGameSessionState() {
        _roomState.value = null
        _gameStateJson.value = null
        _gameOver.value = null
        _searchingGame.value = null
    }

    suspend fun ensureConnected(forceTokenRefresh: Boolean = false) {
        HubClient.ensureConnected(forceTokenRefresh = forceTokenRefresh)
    }

    private fun attachDomainListeners(s: Socket) {
        s.on("hub:kicked") {
            com.example.diagnostics.CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "HUB_GAME",
                source = "GameHubRepository",
                message = "Hub session kicked (signed in elsewhere)",
                detail = "watchedRoom=$watchedVoiceRoomId activeGameRoom=${_roomState.value?.code.orEmpty()}"
            )
            scope.launch {
                val ctx = HubClient.currentContext()
                val msg = ctx?.getString(R.string.games_kicked_notice) ?: "Logged in elsewhere"
                _notices.tryEmit(msg)
                clearGameSessionState()
                HubClient.disconnectSocketInternal()
            }
        }

        s.on("hub:shutdown") {
            com.example.diagnostics.CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "HUB_GAME",
                source = "GameHubRepository",
                message = "Game Hub restarting (hub:shutdown)",
                detail = "watchedRoom=$watchedVoiceRoomId activeGameRoom=${_roomState.value?.code.orEmpty()}"
            )
            val ctx = HubClient.currentContext()
            val msg = ctx?.getString(R.string.games_restarting_notice) ?: "Games restarting, back in a minute"
            _notices.tryEmit(msg)
            clearGameSessionState()
        }

        s.on("room:update") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            HubParsers.parseRoomState(obj)?.let { room ->
                _roomState.value = room
                if (room.status == "waiting" || room.status == "playing") {
                    _gameOver.value = null
                }
                val currentVroom = _vroomState.value
                if (currentVroom != null && currentVroom.code == room.code) {
                    _vroomState.value = currentVroom.copy(
                        status = room.status,
                        hostUid = room.hostUid,
                        spectators = room.spectators.coerceAtLeast(0),
                        players = room.players.map { p ->
                            VroomGamePlayer(
                                uid = p.uid,
                                name = p.name,
                                avatar = p.avatar,
                                level = p.level,
                                seat = p.seat,
                                isHost = p.isHost,
                                isBot = p.isBot
                            )
                        }
                    )
                }
            }
        }

        s.on("vroom:game") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val parsed = HubParsers.parseVroomGameState(obj)
            val watched = watchedVoiceRoomId
            if (parsed == null) {
                val eventRoomId = obj.optString("link")
                    .ifBlank { obj.optString("roomId") }
                    .ifBlank { obj.optString("voiceRoomId") }
                if (watched == null || eventRoomId.isBlank() || eventRoomId == watched) {
                    val closed = obj.optBoolean("closed", false)
                    val status = obj.optString("status")
                    if (closed || status in listOf("none", "closed")) {
                        clearGameSessionState()
                    } else if (status.isNotBlank()) {
                        com.example.diagnostics.CrashAndErrorReporter.recordRoomOrGameVerbose(
                            isError = false,
                            category = "HUB_GAME",
                            source = "GameHubRepository",
                            message = "Unrecognized vroom:game payload",
                            detail = "watched=$watched status=$status keys=${obj.keys().asSequence().toList().take(12)}"
                        )
                    }
                    _vroomState.value = null
                }
                return@on
            }
            if (watched != null && parsed.roomId.isNotBlank() && parsed.roomId != watched) {
                return@on
            }
            _vroomState.value = parsed
            val activeRoom = _roomState.value
            if ((parsed.status == "waiting" || parsed.status == "playing") &&
                (activeRoom == null || activeRoom.code == parsed.code)
            ) {
                _gameOver.value = null
            }
            if (activeRoom != null && activeRoom.code == parsed.code) {
                _roomState.value = activeRoom.copy(
                    status = parsed.status,
                    hostUid = parsed.hostUid,
                    spectators = parsed.spectators,
                    players = parsed.players.map { p ->
                        HubPlayer(
                            uid = p.uid,
                            name = p.name,
                            avatar = p.avatar,
                            level = p.level,
                            seat = p.seat,
                            isHost = p.isHost,
                            isBot = p.isBot
                        )
                    }
                )
            }
        }

        s.on("match:found") { args ->
            _searchingGame.value = null
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val roomObj = obj.optJSONObject("room") ?: obj
            HubParsers.parseRoomState(roomObj)?.let { _roomState.value = it }
            if (obj.has("state")) {
                _gameStateJson.value = obj
            }
        }

        s.on("game:state") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val serverNow = HubParsers.normalizeEpochMs(obj.optLong("serverNow", 0L))
            if (serverNow > 0L) {
                HubClient.updateServerClockOffset(serverNow)
            }
            _gameStateJson.value = obj
            _gameOver.value = null
        }

        s.on("game:over") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val winner = if (obj.has("winner") && !obj.isNull("winner")) obj.optInt("winner") else null
            val reason = obj.optString("reason").takeIf { it.isNotBlank() && it != "null" }
            _gameOver.value = HubGameOver(winner = winner, reason = reason, raw = obj)
        }

        s.on("room:emote") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val uid = obj.optString("uid")
            val name = obj.optString("name").ifBlank { "Player" }
            val emoji = obj.optString("e").ifBlank { obj.optString("emoji") }
            if (emoji.isNotBlank()) {
                _recentEmote.tryEmit(HubEmoteEvent(uid = uid, name = name, emoji = emoji))
            }
        }

        s.on("room:closed") { args ->
            val obj = args.firstOrNull() as? JSONObject
            val closedCode = obj?.optString("code")?.takeIf { it.isNotBlank() && it != "null" }
            val activeCode = _roomState.value?.code
            if (closedCode == null || activeCode == null || closedCode == activeCode) {
                val msg = HubClient.currentContext()?.getString(R.string.games_room_closed) ?: "Room closed"
                _notices.tryEmit(msg)
                clearGameSessionState()
            }
            if (closedCode == null || _vroomState.value?.code == closedCode) {
                _vroomState.value = null
            }
        }

        s.on("feed:update") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val uid = obj.optString("uid")
            val kind = obj.optString("kind", "story")
            if (uid.isNotBlank()) {
                _feedUpdates.tryEmit(uid to kind)
            }
        }

        s.on("story:reacted") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            _storyReactedEvents.tryEmit(obj)
        }
    }

    private fun applyResumedPayload(resumedObj: JSONObject) {
        val roomObj = resumedObj.optJSONObject("room") ?: resumedObj
        HubParsers.parseRoomState(roomObj)?.let { room ->
            _roomState.value = room
            resumedObj.optJSONObject("state")?.let { st ->
                _gameStateJson.value = JSONObject().apply {
                    put("state", st)
                    if (resumedObj.has("deadline")) put("deadline", resumedObj.opt("deadline"))
                    if (resumedObj.has("serverNow")) put("serverNow", resumedObj.opt("serverNow"))
                }
            }
            _resumedToGame.tryEmit(room.game)
        }
    }

    private suspend fun reWatchActiveVoiceRoomOnReady() {
        val activeVoiceRoom = watchedVoiceRoomId ?: return
        val activeVoiceRole = watchedVoiceRole ?: return
        if (!HubClient.isAppInForeground()) return
        val ctx = HubClient.currentContext() ?: return
        val pass = fetchVoiceRoomPass(ctx, activeVoiceRoom, forceRefresh = isWatchedPassExpiringSoon())
        if (!pass.isNullOrBlank() && watchedVoiceRoomId == activeVoiceRoom) {
            val ack = emitAck(
                "vroom:watch",
                JSONObject()
                    .put("roomId", activeVoiceRoom)
                    .put("pass", pass)
                    .put("role", watchedVoiceRole ?: activeVoiceRole)
            )
            if (ack.ok) {
                val vObj = ack.data?.optJSONObject("vroom") ?: ack.data?.optJSONObject("game")
                if (vObj != null) {
                    _vroomState.value = HubParsers.parseVroomGameState(vObj)
                }
            } else {
                com.example.diagnostics.CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = false,
                    category = "HUB_GAME",
                    source = "GameHubRepository",
                    message = "vroom:watch failed on reconnect",
                    detail = "roomId=$activeVoiceRoom role=$activeVoiceRole error=${ack.error}"
                )
            }
        } else if (pass.isNullOrBlank()) {
            com.example.diagnostics.CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "HUB_PASS",
                source = "GameHubRepository",
                message = "Skipped vroom:watch on reconnect because room pass was unavailable",
                detail = "roomId=$activeVoiceRoom role=$activeVoiceRole"
            )
        }
    }

    // -----------------------------------------------------------------------
    // Unified Ack Emitter (delegated to HubClient.hubCall)
    // -----------------------------------------------------------------------

    suspend fun hubCall(
        event: String,
        payload: JSONObject = JSONObject(),
        timeoutMs: Long = HubClient.DEFAULT_CALL_TIMEOUT_MS
    ): HubResult = HubClient.hubCall(event, payload, timeoutMs)

    suspend fun emitAck(
        event: String,
        payload: JSONObject = JSONObject(),
        timeoutMs: Long = HubClient.DEFAULT_CALL_TIMEOUT_MS
    ): HubAck = HubClient.hubCall(event, payload, timeoutMs).toAck()

    // -----------------------------------------------------------------------
    // Games API
    // -----------------------------------------------------------------------

    suspend fun quickJoin(game: String): HubAck {
        _searchingGame.value = game
        val ack = emitAck("quick:join", JSONObject().put("game", game))
        if (!ack.ok) {
            _searchingGame.value = null
        }
        return ack
    }

    suspend fun quickCancel(): HubAck {
        _searchingGame.value = null
        return emitAck("quick:cancel", JSONObject())
    }

    suspend fun createRoom(game: String, max: Int, linkVoiceRoomId: String? = null): HubAck {
        val payload = JSONObject().put("game", game).put("max", max)
        val ctx = HubClient.currentContext()
        if (!linkVoiceRoomId.isNullOrBlank() && ctx != null) {
            val pass = fetchVoiceRoomPass(ctx, linkVoiceRoomId, forceRefresh = isWatchedPassExpiringSoon())
            if (pass.isNullOrBlank()) {
                com.example.diagnostics.CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = false,
                    category = "HUB_PASS",
                    source = "GameHubRepository",
                    message = "createRoom aborted: missing voice room pass",
                    detail = "game=$game voiceRoomId=$linkVoiceRoomId"
                )
                return HubAck(ok = false, error = "not_in_voice_room")
            }
            payload.put("link", linkVoiceRoomId)
            payload.put("voiceRoomId", linkVoiceRoomId)
            payload.put("pass", pass)
        }
        var ack = emitAck("room:create", payload)
        if (!ack.ok && ack.error == "not_in_voice_room" && !linkVoiceRoomId.isNullOrBlank() && ctx != null) {
            val freshPass = fetchVoiceRoomPass(ctx, linkVoiceRoomId, forceRefresh = true)
            if (!freshPass.isNullOrBlank()) {
                emitAck(
                    "vroom:watch",
                    JSONObject()
                        .put("roomId", linkVoiceRoomId)
                        .put("pass", freshPass)
                        .put("role", watchedVoiceRole ?: "host")
                )
                payload.put("pass", freshPass)
                ack = emitAck("room:create", payload)
            }
        }
        if (ack.ok) {
            val roomObj = ack.data?.optJSONObject("room")
            roomObj?.let {
                HubParsers.parseRoomState(it)?.let { room ->
                    _roomState.value = room
                    if (!linkVoiceRoomId.isNullOrBlank()) {
                        val vroomObj = ack.data?.optJSONObject("vroom")
                        _vroomState.value = HubParsers.parseVroomGameState(vroomObj)
                            ?: VroomGameState(
                                roomId = linkVoiceRoomId,
                                code = room.code,
                                game = room.game,
                                max = room.max,
                                hostUid = room.hostUid,
                                status = room.status,
                                players = room.players.map { p ->
                                    VroomGamePlayer(
                                        uid = p.uid,
                                        name = p.name,
                                        avatar = p.avatar,
                                        level = p.level,
                                        seat = p.seat,
                                        isHost = p.isHost,
                                        isBot = p.isBot
                                    )
                                },
                                spectators = room.spectators
                            )
                    }
                }
            }
        }
        return ack
    }

    suspend fun joinRoom(code: String): HubAck {
        val clean = code.trim().uppercase()
        val ack = emitAck("room:join", JSONObject().put("code", clean))
        if (ack.ok) {
            applyJoinedRoomPayload(ack.data)
        }
        return ack
    }

    suspend fun joinRoomInVoice(code: String, voiceRoomId: String): HubAck {
        val ctx = HubClient.currentContext() ?: return HubAck(ok = false, error = "offline")
        val clean = code.trim().uppercase()
        val pass = fetchVoiceRoomPass(ctx, voiceRoomId, forceRefresh = isWatchedPassExpiringSoon())
            ?: return HubAck(ok = false, error = "not_in_voice_room")
        var ack = emitAck(
            "room:join",
            JSONObject()
                .put("code", clean)
                .put("voiceRoomId", voiceRoomId)
                .put("pass", pass)
        )
        if (!ack.ok && ack.error == "not_in_voice_room") {
            val refreshed = fetchVoiceRoomPass(ctx, voiceRoomId, forceRefresh = true)
            if (!refreshed.isNullOrBlank()) {
                emitAck(
                    "vroom:watch",
                    JSONObject()
                        .put("roomId", voiceRoomId)
                        .put("pass", refreshed)
                        .put("role", watchedVoiceRole ?: "listener")
                )
                ack = emitAck(
                    "room:join",
                    JSONObject()
                        .put("code", clean)
                        .put("voiceRoomId", voiceRoomId)
                        .put("pass", refreshed)
                )
            }
        }
        if (ack.ok) {
            applyJoinedRoomPayload(ack.data)
        }
        return ack
    }

    suspend fun spectateRoom(code: String): HubAck {
        val clean = code.trim().uppercase()
        val ack = emitAck("room:spectate", JSONObject().put("code", clean))
        if (ack.ok) {
            applyJoinedRoomPayload(ack.data)
        }
        return ack
    }

    suspend fun spectateRoomInVoice(code: String, voiceRoomId: String): HubAck {
        val ctx = HubClient.currentContext() ?: return HubAck(ok = false, error = "offline")
        val clean = code.trim().uppercase()
        val pass = fetchVoiceRoomPass(ctx, voiceRoomId, forceRefresh = isWatchedPassExpiringSoon())
            ?: return HubAck(ok = false, error = "not_in_voice_room")
        var ack = emitAck(
            "room:spectate",
            JSONObject()
                .put("code", clean)
                .put("voiceRoomId", voiceRoomId)
                .put("pass", pass)
        )
        if (!ack.ok && ack.error == "not_in_voice_room") {
            val refreshed = fetchVoiceRoomPass(ctx, voiceRoomId, forceRefresh = true)
            if (!refreshed.isNullOrBlank()) {
                emitAck(
                    "vroom:watch",
                    JSONObject()
                        .put("roomId", voiceRoomId)
                        .put("pass", refreshed)
                        .put("role", watchedVoiceRole ?: "listener")
                )
                ack = emitAck(
                    "room:spectate",
                    JSONObject()
                        .put("code", clean)
                        .put("voiceRoomId", voiceRoomId)
                        .put("pass", refreshed)
                )
            }
        }
        if (ack.ok) {
            applyJoinedRoomPayload(ack.data)
        }
        return ack
    }

    private fun applyJoinedRoomPayload(data: JSONObject?) {
        if (data == null) return
        val roomObj = data.optJSONObject("room") ?: data
        HubParsers.parseRoomState(roomObj)?.let { room ->
            _roomState.value = room
            if (room.status == "waiting") {
                _gameOver.value = null
            }
        }
        if (data.has("state")) {
            val st = data.optJSONObject("state")
            if (st != null) {
                _gameStateJson.value = JSONObject().apply {
                    put("state", st)
                    if (data.has("deadline")) put("deadline", data.opt("deadline"))
                    if (data.has("serverNow")) put("serverNow", data.opt("serverNow"))
                }
            } else {
                _gameStateJson.value = data
            }
        }
    }

    suspend fun leaveRoom(): HubAck {
        val ack = emitAck("room:leave", JSONObject())
        clearGameSessionState()
        return ack
    }

    suspend fun closeRoom(): HubAck {
        val activeCode = _roomState.value?.code ?: _vroomState.value?.code
        var ack = emitAck("room:close", JSONObject().apply {
            if (!activeCode.isNullOrBlank()) put("code", activeCode)
        })
        if (!ack.ok && ack.error != "not_host") {
            ack = emitAck("room:leave", JSONObject())
        }
        clearGameSessionState()
        if (activeCode == null || _vroomState.value?.code == activeCode) {
            _vroomState.value = null
        }
        return ack
    }

    suspend fun startGame(): HubAck {
        val ack = emitAck("room:start", JSONObject())
        if (ack.ok) {
            _gameOver.value = null
        }
        return ack
    }

    suspend fun emitGameStart(): HubAck = startGame()

    suspend fun addBot(): HubAck = emitAck("room:add_bot", JSONObject())

    suspend fun removeBot(): HubAck = emitAck("room:remove_bot", JSONObject())

    suspend fun emitLeaveGame(): HubAck = leaveRoom()

    suspend fun sendGameAction(action: JSONObject): HubAck =
        emitAck("game:act", JSONObject().put("action", action))

    suspend fun sendEmote(emoji: String): HubAck =
        emitAck("room:emote", JSONObject().put("e", emoji))

    // -----------------------------------------------------------------------
    // Voice Room Game Watch & Pass Lifecycle
    // -----------------------------------------------------------------------

    fun watchVoiceRoom(context: Context, voiceRoomId: String, role: String) {
        if (voiceRoomId.isBlank()) return
        val ctx = context.applicationContext
        init(ctx)
        val changedRoom = watchedVoiceRoomId != voiceRoomId
        if (changedRoom) {
            passRefreshJob?.cancel()
            watchedPass = null
            watchedPassExpiresAtMs = 0L
            _vroomState.value = null
        }
        watchedVoiceRoomId = voiceRoomId
        watchedVoiceRole = role

        scope.launch {
            if (!AppFlagsRepository.flags.value.gamesHubEnabled) return@launch
            ensureConnected()
            val pass = fetchVoiceRoomPass(ctx, voiceRoomId, forceRefresh = changedRoom)
            if (pass.isNullOrBlank() || watchedVoiceRoomId != voiceRoomId) return@launch
            if (HubClient.currentSocket()?.connected() == true) {
                val ack = emitAck(
                    "vroom:watch",
                    JSONObject()
                        .put("roomId", voiceRoomId)
                        .put("pass", pass)
                        .put("role", watchedVoiceRole ?: role)
                )
                if (ack.ok) {
                    val vObj = ack.data?.optJSONObject("vroom") ?: ack.data?.optJSONObject("game")
                    if (vObj != null) {
                        _vroomState.value = HubParsers.parseVroomGameState(vObj)
                    }
                }
            }
        }
    }

    fun onVoiceRoleChanged(role: String) {
        val roomId = watchedVoiceRoomId ?: return
        if (watchedVoiceRole == role) return
        watchedVoiceRole = role
        val ctx = HubClient.currentContext() ?: return
        scope.launch {
            val pass = fetchVoiceRoomPass(ctx, roomId, forceRefresh = isWatchedPassExpiringSoon()) ?: return@launch
            if (watchedVoiceRoomId == roomId && HubClient.currentSocket()?.connected() == true) {
                emitAck(
                    "vroom:watch",
                    JSONObject()
                        .put("roomId", roomId)
                        .put("pass", pass)
                        .put("role", role)
                )
            }
        }
    }

    fun unwatchVoiceRoom(voiceRoomId: String? = null) {
        val currentRoom = watchedVoiceRoomId ?: return
        if (voiceRoomId != null && voiceRoomId != currentRoom) return
        val activeLinked = _roomState.value?.voiceRoomId == currentRoom
        clearVoiceWatchInternal()
        scope.launch {
            if (activeLinked) {
                emitAck("room:leave", JSONObject())
                clearGameSessionState()
            }
            if (HubClient.currentSocket()?.connected() == true) {
                emitAck(
                    "vroom:unwatch",
                    JSONObject()
                        .put("room", currentRoom)
                        .put("roomId", currentRoom)
                )
            }
        }
    }

    private fun clearVoiceWatchInternal() {
        passRefreshJob?.cancel()
        passRefreshJob = null
        watchedVoiceRoomId = null
        watchedVoiceRole = null
        watchedPass = null
        watchedPassExpiresAtMs = 0L
        _vroomState.value = null
    }

    private fun isWatchedPassExpiringSoon(): Boolean {
        val pass = watchedPass ?: return true
        if (pass.isBlank()) return true
        return (watchedPassExpiresAtMs - System.currentTimeMillis()) < PASS_REFRESH_THRESHOLD_MS
    }

    private suspend fun fetchVoiceRoomPass(
        ctx: Context,
        voiceRoomId: String,
        forceRefresh: Boolean = false
    ): String? {
        if (!forceRefresh && watchedVoiceRoomId == voiceRoomId && !isWatchedPassExpiringSoon()) {
            return watchedPass
        }
        val uid = SupabaseSessionManager.getUserId(ctx)
        if (uid.isNullOrBlank()) return null

        val startMs = SystemClock.elapsedRealtime()
        return withTimeoutOrNull(HubClient.DEFAULT_CALL_TIMEOUT_MS) {
            try {
                SupabaseSessionManager.ensureActiveSession(ctx)
                var bearer = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                    ?: SupabaseSessionManager.getAccessToken(ctx)?.let { "Bearer $it" }
                    ?: run {
                        HubClient.recordRoomPassTelemetry(null, watchedVoiceRole, SystemClock.elapsedRealtime() - startMs, false, "no_session")
                        HubClient.recordWarning("game-room-pass aborted: no active session", "voiceRoomId=$voiceRoomId role=$watchedVoiceRole")
                        return@withTimeoutOrNull null
                    }

                var resp = SupabaseClient.api.getGameRoomPass(
                    auth = bearer,
                    body = GameRoomPassRequest(room_id = voiceRoomId)
                )
                if (resp.code() == 401) {
                    val refreshed = SupabaseSessionManager.forceRefreshSession(ctx)
                    if (!refreshed.isNullOrBlank()) {
                        bearer = "Bearer $refreshed"
                        resp = SupabaseClient.api.getGameRoomPass(
                            auth = bearer,
                            body = GameRoomPassRequest(room_id = voiceRoomId)
                        )
                    }
                }
                val elapsed = SystemClock.elapsedRealtime() - startMs
                val code = resp.code()
                if (!resp.isSuccessful) {
                    val errText = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
                    HubClient.recordRoomPassTelemetry(code, watchedVoiceRole, elapsed, false, "http_$code: ${errText.take(120)}")
                    HubClient.recordFailure("game-room-pass HTTP $code: $errText")
                    return@withTimeoutOrNull null
                }
                val raw = resp.body()?.string()?.trim().orEmpty()
                val json = JSONObject(raw)
                val pass = json.optString("pass")
                val roleFromServer = json.optString("role").takeIf { it.isNotBlank() && it != "null" }
                    ?: watchedVoiceRole
                if (pass.isBlank()) {
                    HubClient.recordRoomPassTelemetry(code, roleFromServer, elapsed, false, "missing_pass")
                    HubClient.recordWarning("game-room-pass response missing pass", "voiceRoomId=$voiceRoomId http=$code")
                    return@withTimeoutOrNull null
                }
                val rawExp = json.optLong("exp", 0L)
                val expiresAtMs = if (rawExp > 0L) {
                    HubParsers.normalizeEpochMs(rawExp)
                } else {
                    val expIn = json.optLong("expires_in", 3600L).coerceAtLeast(120L)
                    System.currentTimeMillis() + expIn * 1000L
                }
                if (watchedVoiceRoomId == voiceRoomId || watchedVoiceRoomId == null) {
                    watchedPass = pass
                    watchedPassExpiresAtMs = expiresAtMs
                    schedulePassRefresh(ctx, voiceRoomId, expiresAtMs)
                }
                HubClient.recordRoomPassTelemetry(code, roleFromServer, elapsed, true, "ok")
                pass
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                HubClient.recordRoomPassTelemetry(
                    null,
                    watchedVoiceRole,
                    SystemClock.elapsedRealtime() - startMs,
                    false,
                    HubProtocolLogic.formatThrowableReason(t)
                )
                HubClient.recordFailure("game-room-pass exception", t)
                null
            }
        } ?: run {
            HubClient.recordRoomPassTelemetry(
                null,
                watchedVoiceRole,
                SystemClock.elapsedRealtime() - startMs,
                false,
                "timeout"
            )
            HubClient.recordFailure("game-room-pass timeout")
            null
        }
    }

    private fun schedulePassRefresh(ctx: Context, voiceRoomId: String, expiresAtMs: Long) {
        passRefreshJob?.cancel()
        val delayMs = (expiresAtMs - System.currentTimeMillis() - PASS_REFRESH_THRESHOLD_MS)
            .coerceAtLeast(30_000L)
        passRefreshJob = scope.launch {
            delay(delayMs)
            if (HubClient.isAppInForeground() && watchedVoiceRoomId == voiceRoomId && AppFlagsRepository.flags.value.gamesHubEnabled) {
                val fresh = fetchVoiceRoomPass(ctx, voiceRoomId, forceRefresh = true)
                val role = watchedVoiceRole
                if (!fresh.isNullOrBlank() && !role.isNullOrBlank() && HubClient.currentSocket()?.connected() == true) {
                    emitAck(
                        "vroom:watch",
                        JSONObject()
                            .put("roomId", voiceRoomId)
                            .put("pass", fresh)
                            .put("role", role)
                    )
                }
            }
        }
    }
}
