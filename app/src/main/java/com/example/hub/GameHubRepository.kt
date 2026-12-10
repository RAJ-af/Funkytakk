package com.example.hub

import android.content.Context
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.AppFlagsRepository
import com.example.BuildConfig
import com.example.R
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.socket.client.Ack
import io.socket.client.IO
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.URI
import kotlin.coroutines.resume
import kotlin.random.Random

/**
 * Single shared Socket.IO v4 client used by BOTH the Games Hub and Stories/Notes.
 * Strictly obeys graceful hub-down rules:
 * - Never blocks chat, voice rooms, or profile on hub connectivity.
 * - Single source of truth: [availability].
 * - Exponential foreground-only backoff (2s -> 4s -> 8s -> ... 60s max with jitter).
 * - Zero intrusive popups or error dialogs when unavailable.
 */
object GameHubRepository {
    private const val TAG = "GameHubRepository"
    private const val TOKEN_REFRESH_THRESHOLD_MS = 5L * 60L * 1000L
    private const val HUB_CALL_TIMEOUT_MS = 8_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectMutex = Mutex()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var cachedToken: HubTokenResponse? = null

    @Volatile
    private var isForeground: Boolean = true

    @Volatile
    private var consecutiveNonExpiredErrors: Int = 0

    @Volatile
    private var lifecycleRegistered: Boolean = false

    @Volatile
    private var reconnectJob: Job? = null

    @Volatile
    private var tokenRefreshJob: Job? = null

    @Volatile
    private var flagsObserverJob: Job? = null

    private val _availability = MutableStateFlow(HubAvailability.Unavailable)
    val availability: StateFlow<HubAvailability> = _availability.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _serverClockOffsetMs = MutableStateFlow(0L)
    val serverClockOffsetMs: StateFlow<Long> = _serverClockOffsetMs.asStateFlow()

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

    fun currentServerNowMs(): Long = System.currentTimeMillis() + _serverClockOffsetMs.value

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx

        if (!lifecycleRegistered) {
            lifecycleRegistered = true
            scope.launch(Dispatchers.Main) {
                ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                    override fun onStart(owner: LifecycleOwner) {
                        isForeground = true
                        onForeground()
                    }

                    override fun onStop(owner: LifecycleOwner) {
                        isForeground = false
                        onBackground()
                    }
                })
            }
        }

        if (flagsObserverJob == null) {
            flagsObserverJob = scope.launch {
                AppFlagsRepository.flags.collect { flags ->
                    if (!flags.gamesHubEnabled) {
                        markUnavailable("games_hub_enabled=false")
                        disconnectSocketInternal()
                    } else if (isForeground && SupabaseSessionManager.getUserId(ctx) != null) {
                        ensureConnected()
                    }
                }
            }
        }
    }

    fun onSignedIn(context: Context) {
        init(context)
        if (AppFlagsRepository.flags.value.gamesHubEnabled && isForeground) {
            scope.launch { ensureConnected() }
        }
    }

    fun onSignedOut() {
        cachedToken = null
        consecutiveNonExpiredErrors = 0
        clearGameSessionState()
        markUnavailable("signed_out")
        disconnectSocketInternal()
    }

    private fun onForeground() {
        val ctx = appContext ?: return
        if (!AppFlagsRepository.flags.value.gamesHubEnabled) {
            markUnavailable("flag_disabled")
            return
        }
        if (SupabaseSessionManager.getUserId(ctx).isNullOrBlank()) return
        // Immediately try once on foreground
        reconnectJob?.cancel()
        scope.launch {
            ensureConnected(forceTokenRefresh = isTokenExpiringSoon())
        }
    }

    private fun onBackground() {
        reconnectJob?.cancel()
        reconnectJob = null
        tokenRefreshJob?.cancel()
        tokenRefreshJob = null
    }

    fun clearGameSessionState() {
        _roomState.value = null
        _gameStateJson.value = null
        _gameOver.value = null
        _searchingGame.value = null
    }

    private fun isTokenExpiringSoon(): Boolean {
        val token = cachedToken ?: return true
        return (token.expiresAtMs - System.currentTimeMillis()) < TOKEN_REFRESH_THRESHOLD_MS
    }

    suspend fun fetchToken(forceRefresh: Boolean = false): HubTokenResponse? {
        val ctx = appContext ?: return null
        if (!AppFlagsRepository.flags.value.gamesHubEnabled) {
            markUnavailable("flag_disabled")
            return null
        }

        val current = cachedToken
        if (!forceRefresh && current != null && !isTokenExpiringSoon()) {
            return current
        }

        val uid = SupabaseSessionManager.getUserId(ctx)
        if (uid.isNullOrBlank()) return null

        return withTimeoutOrNull(HUB_CALL_TIMEOUT_MS) {
            try {
                SupabaseSessionManager.ensureActiveSession(ctx)
                var bearer = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                    ?: SupabaseSessionManager.getAccessToken(ctx)?.let { "Bearer $it" }
                    ?: return@withTimeoutOrNull null

                var resp = SupabaseClient.api.getGameToken(auth = bearer)
                if (resp.code() == 401) {
                    val refreshed = SupabaseSessionManager.forceRefreshSession(ctx)
                    if (!refreshed.isNullOrBlank()) {
                        bearer = "Bearer $refreshed"
                        resp = SupabaseClient.api.getGameToken(auth = bearer)
                    }
                }

                if (!resp.isSuccessful) {
                    val code = resp.code()
                    val errText = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
                    logHubNonFatal("game-token HTTP $code: $errText")
                    if (code == 403 || code == 503) {
                        markUnavailable("game-token_$code")
                    }
                    return@withTimeoutOrNull null
                }

                val raw = resp.body()?.string()?.trim().orEmpty()
                val json = JSONObject(raw)
                val token = json.optString("token")
                val url = json.optString("url")
                val expiresIn = json.optLong("expires_in", 3600L).coerceAtLeast(60L)
                if (token.isBlank() || url.isBlank()) {
                    logHubNonFatal("game-token missing token/url")
                    markUnavailable("invalid_token_payload")
                    return@withTimeoutOrNull null
                }

                val expiresAtMs = System.currentTimeMillis() +
                    (if (expiresIn > 86_400L) expiresIn else expiresIn * 1000L)
                val res = HubTokenResponse(token = token, expiresAtMs = expiresAtMs, url = url)
                cachedToken = res
                scheduleProactiveTokenRefresh(res)
                res
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                logHubNonFatal("game-token exception", t)
                markUnavailable("game-token_network")
                null
            }
        } ?: run {
            logHubNonFatal("game-token timeout")
            markUnavailable("game-token_timeout")
            null
        }
    }

    private fun scheduleProactiveTokenRefresh(token: HubTokenResponse) {
        tokenRefreshJob?.cancel()
        val delayMs = (token.expiresAtMs - System.currentTimeMillis() - TOKEN_REFRESH_THRESHOLD_MS)
            .coerceAtLeast(30_000L)
        tokenRefreshJob = scope.launch {
            delay(delayMs)
            if (isForeground && AppFlagsRepository.flags.value.gamesHubEnabled) {
                val fresh = fetchToken(forceRefresh = true)
                if (fresh != null && _isConnected.value) {
                    // Refresh socket auth seamlessly on next connect or if needed
                    reconnectWithFreshToken(fresh)
                }
            }
        }
    }

    suspend fun ensureConnected(forceTokenRefresh: Boolean = false) {
        val ctx = appContext ?: return
        if (!AppFlagsRepository.flags.value.gamesHubEnabled) {
            markUnavailable("flag_disabled")
            disconnectSocketInternal()
            return
        }
        if (!isForeground || SupabaseSessionManager.getUserId(ctx).isNullOrBlank()) return

        connectMutex.withLock {
            val existing = socket
            if (!forceTokenRefresh && existing != null && existing.connected()) {
                return
            }

            val tokenInfo = fetchToken(forceRefresh = forceTokenRefresh)
            if (tokenInfo == null) {
                scheduleQuietBackoffReconnect()
                return
            }

            openSocket(tokenInfo)
        }
    }

    private suspend fun reconnectWithFreshToken(tokenInfo: HubTokenResponse) {
        connectMutex.withLock {
            openSocket(tokenInfo)
        }
    }

    private fun openSocket(tokenInfo: HubTokenResponse) {
        disconnectSocketInternal()
        try {
            val opts = IO.Options().apply {
                transports = arrayOf("websocket")
                auth = mapOf("token" to tokenInfo.token)
                reconnection = true
                reconnectionDelay = 1000L
                reconnectionDelayMax = 5000L
                timeout = HUB_CALL_TIMEOUT_MS
            }
            val newSocket = IO.socket(URI.create(tokenInfo.url), opts)
            attachListeners(newSocket)
            socket = newSocket
            newSocket.connect()
        } catch (t: Throwable) {
            logHubNonFatal("openSocket failed", t)
            consecutiveNonExpiredErrors++
            if (consecutiveNonExpiredErrors >= 3) {
                markUnavailable("socket_init_error")
            }
            scheduleQuietBackoffReconnect()
        }
    }

    private fun attachListeners(s: Socket) {
        s.on(Socket.EVENT_CONNECT) {
            consecutiveNonExpiredErrors = 0
            reconnectJob?.cancel()
            _isConnected.value = true
        }

        s.on(Socket.EVENT_DISCONNECT) { args ->
            _isConnected.value = false
            val reason = args.firstOrNull()?.toString().orEmpty()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Socket disconnected: $reason")
            }
            if (isForeground && AppFlagsRepository.flags.value.gamesHubEnabled && reason != "io client disconnect") {
                scheduleQuietBackoffReconnect()
            }
        }

        s.on(Socket.EVENT_CONNECT_ERROR) { args ->
            _isConnected.value = false
            val rawErr = args.firstOrNull()?.toString().orEmpty()
            logHubNonFatal("connect_error: $rawErr")
            if (rawErr.contains("expired", ignoreCase = true)) {
                scope.launch {
                    val fresh = fetchToken(forceRefresh = true)
                    if (fresh != null && isForeground) {
                        reconnectWithFreshToken(fresh)
                    } else {
                        scheduleQuietBackoffReconnect()
                    }
                }
            } else {
                consecutiveNonExpiredErrors++
                if (consecutiveNonExpiredErrors >= 3) {
                    markUnavailable("connect_error_3x")
                    // Disconnect internal SO reconnection and rely on foreground-only exponential backoff
                    s.disconnect()
                    scheduleQuietBackoffReconnect()
                }
            }
        }

        s.on("hub:ready") { args ->
            consecutiveNonExpiredErrors = 0
            reconnectJob?.cancel()
            _isConnected.value = true
            _availability.value = HubAvailability.Available

            val payload = (args.firstOrNull() as? JSONObject) ?: JSONObject()
            val serverNow = HubParsers.normalizeEpochMs(payload.optLong("serverNow", 0L))
            if (serverNow > 0L) {
                _serverClockOffsetMs.value = serverNow - System.currentTimeMillis()
            }

            // Handle resumed active match if any
            val resumedObj = payload.optJSONObject("resumed")
            if (resumedObj != null) {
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

            _hubReadyEvents.tryEmit(payload)
        }

        s.on("hub:kicked") {
            scope.launch {
                val msg = appContext?.getString(R.string.games_kicked_notice) ?: "Logged in elsewhere"
                _notices.tryEmit(msg)
                clearGameSessionState()
                disconnectSocketInternal()
            }
        }

        s.on("hub:shutdown") {
            val msg = appContext?.getString(R.string.games_restarting_notice) ?: "Games restarting, back in a minute"
            _notices.tryEmit(msg)
            clearGameSessionState()
            markUnavailable("hub_shutdown")
            disconnectSocketInternal()
            scheduleQuietBackoffReconnect()
        }

        s.on("room:update") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            HubParsers.parseRoomState(obj)?.let { room ->
                _roomState.value = room
                if (room.status == "waiting") {
                    _gameOver.value = null
                }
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
                _serverClockOffsetMs.value = serverNow - System.currentTimeMillis()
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

        s.on("room:closed") {
            val msg = appContext?.getString(R.string.games_room_closed) ?: "Room closed"
            _notices.tryEmit(msg)
            clearGameSessionState()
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

    private fun markUnavailable(reason: String) {
        if (_availability.value != HubAvailability.Unavailable) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "HubAvailability -> Unavailable ($reason)")
            }
        }
        _availability.value = HubAvailability.Unavailable
        _isConnected.value = false
    }

    private fun scheduleQuietBackoffReconnect() {
        val ctx = appContext ?: return
        if (!isForeground || !AppFlagsRepository.flags.value.gamesHubEnabled) return
        if (SupabaseSessionManager.getUserId(ctx).isNullOrBlank()) return
        if (reconnectJob?.isActive == true) return

        reconnectJob = scope.launch {
            var delayMs = 2_000L
            while (isActive && isForeground && AppFlagsRepository.flags.value.gamesHubEnabled) {
                val jitter = Random.nextLong(0L, (delayMs / 4L).coerceAtLeast(250L))
                delay(delayMs + jitter)
                if (!isForeground || !AppFlagsRepository.flags.value.gamesHubEnabled) break
                val existing = socket
                if (existing != null && existing.connected() && _availability.value == HubAvailability.Available) {
                    break
                }
                ensureConnected(forceTokenRefresh = isTokenExpiringSoon())
                delayMs = (delayMs * 2L).coerceAtMost(60_000L)
            }
        }
    }

    private fun disconnectSocketInternal() {
        try {
            socket?.off()
            socket?.disconnect()
        } catch (_: Throwable) {
        } finally {
            socket = null
            _isConnected.value = false
        }
    }

    // -----------------------------------------------------------------------
    // Generic Ack Emitter (8s timeout, cancelled on scope cancel)
    // -----------------------------------------------------------------------

    suspend fun emitAck(event: String, payload: JSONObject = JSONObject()): HubAck {
        val activeSocket = socket
        if (activeSocket == null || !activeSocket.connected()) {
            ensureConnected()
        }
        val readySocket = socket
        if (readySocket == null || !readySocket.connected()) {
            return HubAck(ok = false, error = "offline")
        }

        return try {
            withTimeout(HUB_CALL_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    readySocket.emit(event, payload, Ack { args ->
                        if (!cont.isActive) return@Ack
                        val resp = args.firstOrNull() as? JSONObject
                        if (resp == null) {
                            cont.resume(HubAck(ok = true))
                        } else {
                            val ok = resp.optBoolean("ok", true)
                            val err = resp.optString("error").takeIf { it.isNotBlank() && it != "null" }
                            cont.resume(HubAck(ok = ok, error = err, data = resp))
                        }
                    })
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            logHubNonFatal("emitAck($event) failed", t)
            HubAck(ok = false, error = "timeout")
        }
    }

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

    suspend fun createRoom(game: String, max: Int): HubAck {
        val ack = emitAck("room:create", JSONObject().put("game", game).put("max", max))
        if (ack.ok) {
            ack.data?.optJSONObject("room")?.let {
                HubParsers.parseRoomState(it)?.let { room -> _roomState.value = room }
            }
        }
        return ack
    }

    suspend fun joinRoom(code: String): HubAck {
        val clean = code.trim().uppercase()
        val ack = emitAck("room:join", JSONObject().put("code", clean))
        if (ack.ok) {
            ack.data?.optJSONObject("room")?.let {
                HubParsers.parseRoomState(it)?.let { room -> _roomState.value = room }
            }
        }
        return ack
    }

    suspend fun leaveRoom(): HubAck {
        val ack = emitAck("room:leave", JSONObject())
        clearGameSessionState()
        return ack
    }

    suspend fun startGame(): HubAck = emitAck("room:start", JSONObject())

    suspend fun sendGameAction(action: JSONObject): HubAck =
        emitAck("game:act", JSONObject().put("action", action))

    suspend fun sendEmote(emoji: String): HubAck =
        emitAck("room:emote", JSONObject().put("e", emoji))

    private fun logHubNonFatal(message: String, t: Throwable? = null) {
        if (BuildConfig.DEBUG) {
            Log.w(TAG, message, t)
        }
        runCatching {
            val crash = FirebaseCrashlytics.getInstance()
            crash.log("[$TAG] $message")
            if (t != null) {
                crash.recordException(t)
            }
        }
    }
}
