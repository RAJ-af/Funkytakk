package com.example.hub

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.AppFlags
import com.example.AppFlagsRepository
import com.example.BuildConfig
import com.example.R
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.diagnostics.CrashAndErrorReporter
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
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.random.Random

/**
 * Single connection state machine for the Games / Stories / Notes Hub.
 *
 * Transitions:
 * `Idle -> Connecting -> Ready(version, features, games) | Legacy(version, reason) | Unavailable(reason)`
 */
sealed interface HubState {
    data object Idle : HubState
    data object Connecting : HubState
    data class Ready(
        val version: Int,
        val features: Set<String>,
        val games: List<String> = emptyList(),
        val rawPayload: String = ""
    ) : HubState

    data class Legacy(
        val version: Int,
        val reason: String,
        val rawPayload: String = ""
    ) : HubState

    data class Unavailable(val reason: String) : HubState
}

/**
 * Unified result returned by [HubClient.hubCall]. Never hangs and never swallows exceptions.
 */
sealed interface HubResult {
    data class Ok(val data: JSONObject? = null) : HubResult
    data class Err(val code: String, val data: JSONObject? = null) : HubResult

    fun toAck(): HubAck = when (this) {
        is Ok -> HubAck(ok = true, data = data)
        is Err -> HubAck(ok = false, error = code, data = data)
    }
}

data class TokenCallTelemetry(
    val timestampMs: Long,
    val httpCode: Int?,
    val latencyMs: Long,
    val ok: Boolean,
    val detail: String,
    val url: String? = null
)

data class RoomPassCallTelemetry(
    val timestampMs: Long,
    val httpCode: Int?,
    val role: String?,
    val latencyMs: Long,
    val ok: Boolean,
    val detail: String
)

data class HubCallLogEntry(
    val timestampMs: Long,
    val event: String,
    val payloadBytes: Int,
    val result: String,
    val latencyMs: Long
)

/**
 * Pure-Kotlin helpers for `hub:hello` parsing, feature gating, ring logging, and diagnostics report
 * generation so they can be thoroughly unit tested on the JVM without Android dependencies.
 */
object HubProtocolLogic {
    const val MIN_SUPPORTED_VERSION = 3
    const val MAX_CALL_HISTORY = 30

    fun evaluateHelloResult(result: HubResult): HubState {
        return when (result) {
            is HubResult.Err -> {
                if (result.code == "timeout" || result.code == "unsupported") {
                    val v = result.data?.optInt("version", 0) ?: 0
                    val raw = result.data?.toString().orEmpty()
                    HubState.Legacy(
                        version = v,
                        reason = if (result.code == "timeout") "hello_timeout_5s" else "unsupported",
                        rawPayload = raw
                    )
                } else {
                    val data = result.data
                    val v = data?.optInt("version", 0) ?: 0
                    if (data != null && (v in 1 until MIN_SUPPORTED_VERSION || result.code == "unsupported")) {
                        HubState.Legacy(version = v, reason = result.code, rawPayload = data.toString())
                    } else {
                        HubState.Unavailable("hello_${result.code}")
                    }
                }
            }
            is HubResult.Ok -> {
                val obj = result.data
                if (obj == null) {
                    return HubState.Legacy(version = 0, reason = "empty_hello_ack")
                }
                val ok = obj.optBoolean("ok", true)
                val err = obj.optString("error").takeIf { it.isNotBlank() && it != "null" }
                val version = obj.optInt("version", 0)
                if (!ok || err == "unsupported" || version < MIN_SUPPORTED_VERSION) {
                    return HubState.Legacy(
                        version = version,
                        reason = err ?: "version_$version",
                        rawPayload = obj.toString()
                    )
                }
                val features = parseStringSet(obj.optJSONArray("features"))
                val games = parseStringList(obj.optJSONArray("games"))
                HubState.Ready(
                    version = version,
                    features = features,
                    games = games,
                    rawPayload = obj.toString()
                )
            }
        }
    }

    fun hasFeature(state: HubState, feature: String): Boolean {
        val ready = state as? HubState.Ready ?: return false
        return ready.features.any { it.equals(feature, ignoreCase = true) }
    }

    fun hasRoomGameFeature(state: HubState, gameId: String): Boolean {
        val ready = state as? HubState.Ready ?: return false
        if (!hasFeature(ready, "vroom")) return false
        return hasSpecificGameAccess(ready, gameId)
    }

    fun hasLobbyGameFeature(state: HubState, gameId: String): Boolean {
        val ready = state as? HubState.Ready ?: return false
        if (!hasFeature(ready, "games")) return false
        return hasSpecificGameAccess(ready, gameId)
    }

    private fun hasSpecificGameAccess(ready: HubState.Ready, gameId: String): Boolean {
        val cleanId = gameId.trim().lowercase()
        if (cleanId.isEmpty()) return false
        if (ready.features.any { it.equals(cleanId, ignoreCase = true) }) return true
        if (ready.games.isNotEmpty()) {
            return ready.games.any { it.equals(cleanId, ignoreCase = true) }
        }
        return cleanId != "carrom" && ready.features.any { it.equals("games", ignoreCase = true) }
    }

    fun formatThrowableReason(arg: Any?): String {
        return when (arg) {
            is Throwable -> buildList {
                var cur: Throwable? = arg
                var guard = 0
                while (cur != null && guard < 5) {
                    val msg = cur.message?.trim().orEmpty()
                    val label = if (msg.isNotEmpty()) "${cur.javaClass.simpleName}: $msg" else cur.javaClass.simpleName
                    if (!contains(label)) add(label)
                    cur = cur.cause
                    guard++
                }
            }.joinToString(" <- ")
            null -> "unknown_connect_error"
            else -> arg.toString().ifBlank { "unknown_connect_error" }
        }
    }

    fun appendCallEntry(
        current: List<HubCallLogEntry>,
        entry: HubCallLogEntry,
        maxSize: Int = MAX_CALL_HISTORY
    ): List<HubCallLogEntry> {
        val combined = current + entry
        return if (combined.size <= maxSize) combined else combined.takeLast(maxSize)
    }

    fun stateLabel(state: HubState): String = when (state) {
        is HubState.Idle -> "Idle"
        is HubState.Connecting -> "Connecting"
        is HubState.Ready -> "Ready (v${state.version})"
        is HubState.Legacy -> "Legacy (v${state.version}: ${state.reason})"
        is HubState.Unavailable -> "Unavailable (${state.reason})"
    }

    fun formatDiagnosticsReport(
        flags: AppFlags,
        state: HubState,
        socketConnected: Boolean,
        lastConnectError: String?,
        lastHelloPayload: String?,
        pingLatencyMs: Long?,
        tokenTelemetry: TokenCallTelemetry?,
        roomPassTelemetry: RoomPassCallTelemetry?,
        recentCalls: List<HubCallLogEntry>
    ): String {
        val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        fun ts(ms: Long): String = fmt.format(Date(ms))
        return buildString {
            appendLine("=== Hub Diagnostic Report ===")
            appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            appendLine()
            appendLine("[App Flags]")
            appendLine("games_hub_enabled: ${flags.gamesHubEnabled}")
            appendLine("games_hub_url: ${flags.gamesHubUrl.ifBlank { "(unset)" }}")
            appendLine("room_games_enabled: ${flags.roomGamesEnabled}")
            appendLine()
            appendLine("[Edge Functions]")
            if (tokenTelemetry != null) {
                appendLine(
                    "game-token: http=${tokenTelemetry.httpCode ?: "-"} ms=${tokenTelemetry.latencyMs} " +
                        "ok=${tokenTelemetry.ok} detail=${tokenTelemetry.detail} at=${ts(tokenTelemetry.timestampMs)}"
                )
            } else {
                appendLine("game-token: (not called yet)")
            }
            if (roomPassTelemetry != null) {
                appendLine(
                    "game-room-pass: http=${roomPassTelemetry.httpCode ?: "-"} role=${roomPassTelemetry.role ?: "-"} " +
                        "ms=${roomPassTelemetry.latencyMs} ok=${roomPassTelemetry.ok} detail=${roomPassTelemetry.detail} at=${ts(roomPassTelemetry.timestampMs)}"
                )
            } else {
                appendLine("game-room-pass: (not called yet)")
            }
            appendLine()
            appendLine("[Socket & Hub State]")
            appendLine("hub_state: ${stateLabel(state)}")
            appendLine("socket_connected: $socketConnected")
            appendLine("ping_latency_ms: ${pingLatencyMs?.let { "${it}ms" } ?: "-"}")
            appendLine("last_connect_error: ${lastConnectError?.ifBlank { "none" } ?: "none"}")
            when (state) {
                is HubState.Ready -> {
                    appendLine("hello_version: ${state.version}")
                    appendLine("hello_features: ${state.features.sorted().joinToString(", ")}")
                    appendLine("hello_games: ${state.games.joinToString(", ").ifBlank { "(none)" }}")
                }
                is HubState.Legacy -> {
                    appendLine("hello_version: ${state.version}")
                    appendLine("legacy_reason: ${state.reason}")
                }
                else -> {}
            }
            appendLine("hub_hello_payload: ${lastHelloPayload?.ifBlank { "(none)" } ?: "(none)"}")
            appendLine()
            appendLine("[Last ${recentCalls.size} Hub Calls]")
            if (recentCalls.isEmpty()) {
                appendLine("(none)")
            } else {
                recentCalls.asReversed().forEach { c ->
                    appendLine("${ts(c.timestampMs)} | ${c.event} | ${c.payloadBytes}B | ${c.result} | ${c.latencyMs}ms")
                }
            }
        }
    }

    private fun parseStringSet(arr: JSONArray?): Set<String> {
        if (arr == null) return emptySet()
        val out = linkedSetOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotEmpty() && s != "null") out.add(s)
        }
        return out
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotEmpty() && s != "null") out.add(s)
        }
        return out
    }
}

/**
 * One source of truth for Hub socket connectivity, handshake (`hub:hello`), telemetry,
 * foreground exponential backoff, and `hubCall(event, payload, timeoutMs)`.
 */
object HubClient {
    private const val HUB_LOG_TAG = "Hub"
    private const val TOKEN_REFRESH_THRESHOLD_MS = 5L * 60L * 1000L
    private const val CONNECT_TIMEOUT_MS = 10_000L
    private const val HELLO_TIMEOUT_MS = 5_000L
    const val DEFAULT_CALL_TIMEOUT_MS = 8_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectMutex = Mutex()
    private val callHistoryLock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var cachedToken: HubTokenResponse? = null

    @Volatile
    private var isForeground: Boolean = true

    @Volatile
    private var lifecycleRegistered: Boolean = false

    @Volatile
    private var expiredRetryConsumed: Boolean = false

    @Volatile
    private var reconnectJob: Job? = null

    @Volatile
    private var tokenRefreshJob: Job? = null

    @Volatile
    private var flagsObserverJob: Job? = null

    @Volatile
    private var socketEventListener: ((Socket) -> Unit)? = null

    private val _state = MutableStateFlow<HubState>(HubState.Idle)
    val state: StateFlow<HubState> = _state.asStateFlow()

    private val _availability = MutableStateFlow(HubAvailability.Unavailable)
    val availability: StateFlow<HubAvailability> = _availability.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _serverClockOffsetMs = MutableStateFlow(0L)
    val serverClockOffsetMs: StateFlow<Long> = _serverClockOffsetMs.asStateFlow()

    private val _lastConnectError = MutableStateFlow<String?>(null)
    val lastConnectError: StateFlow<String?> = _lastConnectError.asStateFlow()

    private val _lastHelloPayload = MutableStateFlow<String?>(null)
    val lastHelloPayload: StateFlow<String?> = _lastHelloPayload.asStateFlow()

    private val _pingLatencyMs = MutableStateFlow<Long?>(null)
    val pingLatencyMs: StateFlow<Long?> = _pingLatencyMs.asStateFlow()

    private val _lastTokenTelemetry = MutableStateFlow<TokenCallTelemetry?>(null)
    val lastTokenTelemetry: StateFlow<TokenCallTelemetry?> = _lastTokenTelemetry.asStateFlow()

    private val _lastRoomPassTelemetry = MutableStateFlow<RoomPassCallTelemetry?>(null)
    val lastRoomPassTelemetry: StateFlow<RoomPassCallTelemetry?> = _lastRoomPassTelemetry.asStateFlow()

    private val callDeque = ArrayDeque<HubCallLogEntry>(HubProtocolLogic.MAX_CALL_HISTORY)
    private val _recentCalls = MutableStateFlow<List<HubCallLogEntry>>(emptyList())
    val recentCalls: StateFlow<List<HubCallLogEntry>> = _recentCalls.asStateFlow()

    private val _readyEvents = MutableSharedFlow<HubState.Ready>(extraBufferCapacity = 8)
    val readyEvents: SharedFlow<HubState.Ready> = _readyEvents.asSharedFlow()

    private val _resumedPayloads = MutableSharedFlow<JSONObject>(extraBufferCapacity = 4)
    val resumedPayloads: SharedFlow<JSONObject> = _resumedPayloads.asSharedFlow()

    fun currentServerNowMs(): Long = System.currentTimeMillis() + _serverClockOffsetMs.value

    fun updateServerClockOffset(serverNowMs: Long) {
        if (serverNowMs > 0L) {
            _serverClockOffsetMs.value = serverNowMs - System.currentTimeMillis()
        }
    }

    fun hasFeature(feature: String): Boolean = HubProtocolLogic.hasFeature(_state.value, feature)

    fun hasRoomGameFeature(gameId: String): Boolean = HubProtocolLogic.hasRoomGameFeature(_state.value, gameId)

    fun hasLobbyGameFeature(gameId: String): Boolean = HubProtocolLogic.hasLobbyGameFeature(_state.value, gameId)

    fun currentSocket(): Socket? = socket

    fun currentContext(): Context? = appContext

    fun isAppInForeground(): Boolean = isForeground

    fun registerSocketListenerConfigurator(configurator: (Socket) -> Unit) {
        socketEventListener = configurator
        socket?.let { configurator(it) }
    }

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
                        setState(HubState.Unavailable("games_hub_enabled=false"))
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
        expiredRetryConsumed = false
        reconnectJob?.cancel()
        reconnectJob = null
        tokenRefreshJob?.cancel()
        tokenRefreshJob = null
        setState(HubState.Idle)
        disconnectSocketInternal()
    }

    fun reconnectNow() {
        val ctx = appContext ?: return
        reconnectJob?.cancel()
        reconnectJob = null
        expiredRetryConsumed = false
        scope.launch {
            AppFlagsRepository.refresh(ctx)
            ensureConnected(forceTokenRefresh = true, forceNewSocket = true)
        }
    }

    fun resyncHelloOrReconnect() {
        val active = socket
        if (active != null && active.connected()) {
            launchHelloHandshake(active)
        } else {
            reconnectNow()
        }
    }

    private fun onForeground() {
        val ctx = appContext ?: return
        if (!AppFlagsRepository.flags.value.gamesHubEnabled) {
            setState(HubState.Unavailable("flag_disabled"))
            return
        }
        if (SupabaseSessionManager.getUserId(ctx).isNullOrBlank()) return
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

    fun recordRoomPassTelemetry(
        httpCode: Int?,
        role: String?,
        latencyMs: Long,
        ok: Boolean,
        detail: String
    ) {
        _lastRoomPassTelemetry.value = RoomPassCallTelemetry(
            timestampMs = System.currentTimeMillis(),
            httpCode = httpCode,
            role = role,
            latencyMs = latencyMs,
            ok = ok,
            detail = detail
        )
    }

    fun recordFailure(message: String, t: Throwable? = null) {
        logHubFailure(message, t)
    }

    fun recordWarning(message: String, detail: String = "", t: Throwable? = null) {
        logHubWarning(message, detail, t)
    }

    private fun isTokenExpiringSoon(): Boolean {
        val token = cachedToken ?: return true
        return (token.expiresAtMs - System.currentTimeMillis()) < TOKEN_REFRESH_THRESHOLD_MS
    }

    suspend fun fetchToken(forceRefresh: Boolean = false): HubTokenResponse? {
        val ctx = appContext ?: return null
        if (!AppFlagsRepository.flags.value.gamesHubEnabled) {
            setState(HubState.Unavailable("flag_disabled"))
            return null
        }

        val current = cachedToken
        if (!forceRefresh && current != null && !isTokenExpiringSoon()) {
            return current
        }

        val uid = SupabaseSessionManager.getUserId(ctx)
        if (uid.isNullOrBlank()) return null

        val startMs = SystemClock.elapsedRealtime()
        return withTimeoutOrNull(DEFAULT_CALL_TIMEOUT_MS) {
            try {
                SupabaseSessionManager.ensureActiveSession(ctx)
                var bearer = SupabaseSessionManager.getAuthenticatedBearerToken(ctx)
                    ?: SupabaseSessionManager.getAccessToken(ctx)?.let { "Bearer $it" }
                    ?: run {
                        _lastTokenTelemetry.value = TokenCallTelemetry(
                            timestampMs = System.currentTimeMillis(),
                            httpCode = null,
                            latencyMs = SystemClock.elapsedRealtime() - startMs,
                            ok = false,
                            detail = "no_session"
                        )
                        return@withTimeoutOrNull null
                    }

                var resp = SupabaseClient.api.getGameToken(auth = bearer)
                if (resp.code() == 401) {
                    val refreshed = SupabaseSessionManager.forceRefreshSession(ctx)
                    if (!refreshed.isNullOrBlank()) {
                        bearer = "Bearer $refreshed"
                        resp = SupabaseClient.api.getGameToken(auth = bearer)
                    }
                }

                val elapsed = SystemClock.elapsedRealtime() - startMs
                val code = resp.code()
                if (!resp.isSuccessful) {
                    val errText = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
                    _lastTokenTelemetry.value = TokenCallTelemetry(
                        timestampMs = System.currentTimeMillis(),
                        httpCode = code,
                        latencyMs = elapsed,
                        ok = false,
                        detail = "http_$code: ${errText.take(120)}"
                    )
                    logHubFailure("game-token HTTP $code: $errText")
                    setState(HubState.Unavailable("game-token HTTP $code"))
                    return@withTimeoutOrNull null
                }

                val raw = resp.body()?.string()?.trim().orEmpty()
                val json = JSONObject(raw)
                val token = json.optString("token")
                val url = json.optString("url")
                val expiresIn = json.optLong("expires_in", 3600L).coerceAtLeast(60L)
                if (token.isBlank() || url.isBlank()) {
                    _lastTokenTelemetry.value = TokenCallTelemetry(
                        timestampMs = System.currentTimeMillis(),
                        httpCode = code,
                        latencyMs = elapsed,
                        ok = false,
                        detail = "invalid_token_payload"
                    )
                    logHubFailure("game-token missing token/url")
                    setState(HubState.Unavailable("game-token missing token/url"))
                    return@withTimeoutOrNull null
                }

                val expiresAtMs = System.currentTimeMillis() +
                    (if (expiresIn > 86_400L) expiresIn else expiresIn * 1000L)
                val res = HubTokenResponse(token = token, expiresAtMs = expiresAtMs, url = url)
                cachedToken = res
                _lastTokenTelemetry.value = TokenCallTelemetry(
                    timestampMs = System.currentTimeMillis(),
                    httpCode = code,
                    latencyMs = elapsed,
                    ok = true,
                    detail = "ok",
                    url = url
                )
                scheduleProactiveTokenRefresh(res)
                res
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val elapsed = SystemClock.elapsedRealtime() - startMs
                _lastTokenTelemetry.value = TokenCallTelemetry(
                    timestampMs = System.currentTimeMillis(),
                    httpCode = null,
                    latencyMs = elapsed,
                    ok = false,
                    detail = HubProtocolLogic.formatThrowableReason(t)
                )
                logHubFailure("game-token exception", t)
                setState(HubState.Unavailable("game-token ${t.javaClass.simpleName}: ${t.message}"))
                null
            }
        } ?: run {
            val elapsed = SystemClock.elapsedRealtime() - startMs
            _lastTokenTelemetry.value = TokenCallTelemetry(
                timestampMs = System.currentTimeMillis(),
                httpCode = null,
                latencyMs = elapsed,
                ok = false,
                detail = "timeout"
            )
            logHubFailure("game-token timeout")
            setState(HubState.Unavailable("game-token timeout"))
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
                    connectMutex.withLock {
                        openSocket(fresh)
                    }
                }
            }
        }
    }

    suspend fun ensureConnected(
        forceTokenRefresh: Boolean = false,
        forceNewSocket: Boolean = false
    ) {
        val ctx = appContext ?: return
        if (!AppFlagsRepository.flags.value.gamesHubEnabled) {
            setState(HubState.Unavailable("flag_disabled"))
            disconnectSocketInternal()
            return
        }
        if (!isForeground || SupabaseSessionManager.getUserId(ctx).isNullOrBlank()) return

        connectMutex.withLock {
            val existing = socket
            if (!forceTokenRefresh && !forceNewSocket && existing != null && existing.connected()) {
                if (_state.value !is HubState.Ready && _state.value !is HubState.Legacy) {
                    launchHelloHandshake(existing)
                }
                return
            }

            setState(HubState.Connecting)
            val tokenInfo = fetchToken(forceRefresh = forceTokenRefresh)
            if (tokenInfo == null) {
                scheduleQuietBackoffReconnect()
                return
            }

            openSocket(tokenInfo)
        }
    }

    private fun openSocket(tokenInfo: HubTokenResponse) {
        disconnectSocketInternal()
        try {
            setState(HubState.Connecting)
            val opts = IO.Options().apply {
                transports = arrayOf("websocket")
                auth = mapOf("token" to tokenInfo.token)
                reconnection = true
                reconnectionDelay = 1500L
                reconnectionDelayMax = 5000L
                timeout = CONNECT_TIMEOUT_MS
            }
            val newSocket = IO.socket(URI.create(tokenInfo.url), opts)
            attachCoreListeners(newSocket)
            socketEventListener?.invoke(newSocket)
            socket = newSocket
            newSocket.connect()
        } catch (t: Throwable) {
            val err = HubProtocolLogic.formatThrowableReason(t)
            _lastConnectError.value = err
            logHubFailure("openSocket failed: $err", t)
            setState(HubState.Unavailable(err))
            scheduleQuietBackoffReconnect()
        }
    }

    private fun attachCoreListeners(s: Socket) {
        s.on(Socket.EVENT_CONNECT) {
            _isConnected.value = true
            reconnectJob?.cancel()
            reconnectJob = null
            if (_state.value !is HubState.Ready) {
                setState(HubState.Connecting)
            }
            launchHelloHandshake(s)
        }

        s.on(Socket.EVENT_DISCONNECT) { args ->
            _isConnected.value = false
            val reason = args.firstOrNull()?.toString().orEmpty()
            Log.i(HUB_LOG_TAG, "Socket disconnected: $reason")
            if (reason != "io client disconnect") {
                logHubWarning(
                    message = "Hub socket disconnected",
                    detail = "reason=${reason.ifBlank { "unknown" }} prevState=${_state.value::class.simpleName} foreground=$isForeground"
                )
                if (_state.value is HubState.Ready || _state.value is HubState.Connecting) {
                    setState(HubState.Unavailable(if (reason.isBlank()) "disconnected" else "disconnected: $reason"))
                }
                if (isForeground && AppFlagsRepository.flags.value.gamesHubEnabled) {
                    scheduleQuietBackoffReconnect()
                }
            }
        }

        s.on(Socket.EVENT_CONNECT_ERROR) { args ->
            _isConnected.value = false
            val fullReason = HubProtocolLogic.formatThrowableReason(args.firstOrNull())
            val throwableArg = args.firstOrNull() as? Throwable
            _lastConnectError.value = fullReason
            logHubFailure("connect_error: $fullReason", throwableArg)
            setState(HubState.Unavailable(fullReason))

            if (fullReason.contains("expired", ignoreCase = true) && !expiredRetryConsumed) {
                expiredRetryConsumed = true
                logHubWarning("Hub token expired during connect, refreshing token once", "reason=$fullReason")
                s.disconnect()
                scope.launch {
                    val fresh = fetchToken(forceRefresh = true)
                    if (fresh != null && isForeground) {
                        connectMutex.withLock { openSocket(fresh) }
                    } else {
                        scheduleQuietBackoffReconnect()
                    }
                }
            } else {
                s.disconnect()
                scheduleQuietBackoffReconnect()
            }
        }

        s.on("hub:ready") { args ->
            val payload = (args.firstOrNull() as? JSONObject) ?: return@on
            val serverNow = HubParsers.normalizeEpochMs(payload.optLong("serverNow", 0L))
            if (serverNow > 0L) {
                _serverClockOffsetMs.value = serverNow - System.currentTimeMillis()
            }
            payload.optJSONObject("resumed")?.let { _resumedPayloads.tryEmit(it) }
        }

        s.on("hub:shutdown") {
            logHubWarning("Hub server sent hub:shutdown", "prevState=${_state.value::class.simpleName}")
            setState(HubState.Unavailable("hub_shutdown"))
            disconnectSocketInternal()
            scheduleQuietBackoffReconnect()
        }
    }

    private fun launchHelloHandshake(targetSocket: Socket) {
        scope.launch {
            if (socket !== targetSocket || !targetSocket.connected()) return@launch
            val startMs = SystemClock.elapsedRealtime()
            val payload = JSONObject().put("client", "android")
            val result = emitInternal(
                targetSocket = targetSocket,
                event = "hub:hello",
                payload = payload,
                timeoutMs = HELLO_TIMEOUT_MS
            )
            if (socket !== targetSocket) return@launch

            val rttMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            if (result is HubResult.Ok) {
                _pingLatencyMs.value = rttMs
                result.data?.let { _lastHelloPayload.value = it.toString() }
            } else if (result is HubResult.Err && result.data != null) {
                _lastHelloPayload.value = result.data.toString()
            }

            val nextState = HubProtocolLogic.evaluateHelloResult(result)
            setState(nextState)
            when (nextState) {
                is HubState.Ready -> {
                    expiredRetryConsumed = false
                    _lastConnectError.value = null
                    if (result is HubResult.Ok && result.data != null) {
                        val serverNow = HubParsers.normalizeEpochMs(result.data.optLong("serverNow", 0L))
                        if (serverNow > 0L) {
                            _serverClockOffsetMs.value = serverNow - System.currentTimeMillis()
                        }
                        result.data.optJSONObject("resumed")?.let { _resumedPayloads.tryEmit(it) }
                    }
                    _readyEvents.tryEmit(nextState)
                }
                is HubState.Legacy -> {
                    logHubWarning(
                        message = "hub:hello legacy handshake (v=${nextState.version}, reason=${nextState.reason})",
                        detail = "raw=${nextState.rawPayload.take(300)}"
                    )
                }
                is HubState.Unavailable -> {
                    logHubFailure("hub:hello unavailable: ${nextState.reason}")
                    scheduleQuietBackoffReconnect()
                }
                else -> {}
            }
        }
    }

    private fun setState(next: HubState) {
        _state.value = next
        _availability.value = if (next is HubState.Ready) {
            HubAvailability.Available
        } else {
            HubAvailability.Unavailable
        }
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
                if (existing != null && existing.connected() && _state.value is HubState.Ready) {
                    break
                }
                ensureConnected(forceTokenRefresh = isTokenExpiringSoon(), forceNewSocket = true)
                delayMs = (delayMs * 2L).coerceAtMost(60_000L)
            }
        }
    }

    fun disconnectSocketInternal() {
        try {
            socket?.off()
            socket?.disconnect()
        } catch (_: Throwable) {
        } finally {
            socket = null
            _isConnected.value = false
        }
    }

    /**
     * Unified emit helper used across the entire app.
     * Always returns [HubResult.Ok] or [HubResult.Err] within [timeoutMs] and records call telemetry.
     */
    suspend fun hubCall(
        event: String,
        payload: JSONObject = JSONObject(),
        timeoutMs: Long = DEFAULT_CALL_TIMEOUT_MS
    ): HubResult {
        val activeSocket = socket
        if (activeSocket == null || !activeSocket.connected()) {
            ensureConnected()
        }
        val readySocket = socket
        if (readySocket == null || !readySocket.connected()) {
            val reason = when (val st = _state.value) {
                is HubState.Legacy -> "legacy"
                is HubState.Unavailable -> "offline"
                else -> "offline"
            }
            recordCallLog(event, payload, reason, 0L)
            logHubWarning(
                message = "hubCall($event) aborted: socket $reason",
                detail = "hubState=${_state.value::class.simpleName} payloadBytes=${runCatching { payload.toString().length }.getOrDefault(0)}"
            )
            return HubResult.Err(reason)
        }
        return emitInternal(readySocket, event, payload, timeoutMs)
    }

    private suspend fun emitInternal(
        targetSocket: Socket,
        event: String,
        payload: JSONObject,
        timeoutMs: Long
    ): HubResult {
        val startMs = SystemClock.elapsedRealtime()
        val payloadBytes = runCatching { payload.toString().toByteArray(Charsets.UTF_8).size }.getOrDefault(0)
        return try {
            val result = withTimeout(timeoutMs) {
                suspendCancellableCoroutine<HubResult> { cont ->
                    targetSocket.emit(event, payload, Ack { args ->
                        if (!cont.isActive) return@Ack
                        val resp = args.firstOrNull() as? JSONObject
                        if (resp == null) {
                            cont.resume(HubResult.Ok(null))
                        } else {
                            val ok = resp.optBoolean("ok", true)
                            val err = resp.optString("error").takeIf { it.isNotBlank() && it != "null" }
                            if (ok) {
                                cont.resume(HubResult.Ok(resp))
                            } else {
                                cont.resume(HubResult.Err(err ?: "error", resp))
                            }
                        }
                    })
                }
            }
            val latency = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            if (result is HubResult.Ok) {
                _pingLatencyMs.value = latency
                recordCallLogEntry(event, payloadBytes, "ok", latency)
            } else if (result is HubResult.Err) {
                recordCallLogEntry(event, payloadBytes, result.code, latency)
                val codeLower = result.code.lowercase(Locale.US)
                val isExpectedWarning = codeLower in setOf(
                    "not_your_turn", "blocked", "bad_move", "invalid_move", "illegal_move",
                    "room_full", "already_started", "need_players", "not_host", "no_bot",
                    "not_lobby", "game_already_open", "game_in_voice_room", "already_in_room",
                    "timeout", "offline", "legacy", "not_ready", "not_found"
                )
                val rawInfo = result.data?.toString()?.take(360).orEmpty()
                val detail = "event=$event code=${result.code} latency=${latency}ms payloadBytes=$payloadBytes" +
                    if (rawInfo.isNotBlank()) " ack=$rawInfo" else ""
                if (isExpectedWarning) {
                    logHubWarning("hubCall($event) ack warning: ${result.code}", detail)
                } else {
                    logHubFailure("hubCall($event) error: ${result.code}", detail = detail)
                }
            }
            result
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val latency = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            recordCallLogEntry(event, payloadBytes, "timeout", latency)
            logHubFailure(
                message = "hubCall($event) timeout/exception after ${latency}ms",
                t = t,
                detail = "event=$event timeoutMs=$timeoutMs latency=${latency}ms payloadBytes=$payloadBytes"
            )
            HubResult.Err("timeout")
        }
    }

    private fun recordCallLog(event: String, payload: JSONObject, result: String, latencyMs: Long) {
        val bytes = runCatching { payload.toString().toByteArray(Charsets.UTF_8).size }.getOrDefault(0)
        recordCallLogEntry(event, bytes, result, latencyMs)
    }

    private fun recordCallLogEntry(event: String, payloadBytes: Int, result: String, latencyMs: Long) {
        val entry = HubCallLogEntry(
            timestampMs = System.currentTimeMillis(),
            event = event,
            payloadBytes = payloadBytes,
            result = result,
            latencyMs = latencyMs
        )
        synchronized(callHistoryLock) {
            while (callDeque.size >= HubProtocolLogic.MAX_CALL_HISTORY) {
                callDeque.removeFirst()
            }
            callDeque.addLast(entry)
            _recentCalls.value = callDeque.toList()
        }
    }

    fun buildDiagnosticsReport(flags: AppFlags): String {
        return HubProtocolLogic.formatDiagnosticsReport(
            flags = flags,
            state = _state.value,
            socketConnected = socket?.connected() == true,
            lastConnectError = _lastConnectError.value,
            lastHelloPayload = _lastHelloPayload.value,
            pingLatencyMs = _pingLatencyMs.value,
            tokenTelemetry = _lastTokenTelemetry.value,
            roomPassTelemetry = _lastRoomPassTelemetry.value,
            recentCalls = _recentCalls.value
        )
    }

    private fun logHubFailure(message: String, t: Throwable? = null, detail: String = "") {
        Log.e(HUB_LOG_TAG, message, t)
        CrashAndErrorReporter.recordRoomOrGameVerbose(
            isError = true,
            category = "HUB_GAME",
            source = "HubClient",
            message = message,
            detail = detail.ifBlank {
                "hubState=${_state.value::class.simpleName} connected=${_isConnected.value} pingMs=${_pingLatencyMs.value ?: -1}"
            },
            throwable = t
        )
        runCatching {
            val crash = FirebaseCrashlytics.getInstance()
            crash.log("[$HUB_LOG_TAG] $message")
            crash.recordException(t ?: RuntimeException("HubFailure: $message"))
        }
    }

    private fun logHubWarning(message: String, detail: String = "", t: Throwable? = null) {
        Log.w(HUB_LOG_TAG, "$message ($detail)", t)
        CrashAndErrorReporter.recordRoomOrGameVerbose(
            isError = false,
            category = "HUB_GAME",
            source = "HubClient",
            message = message,
            detail = detail.ifBlank {
                "hubState=${_state.value::class.simpleName} connected=${_isConnected.value}"
            },
            throwable = t
        )
    }
}
