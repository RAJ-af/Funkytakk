package com.example.voice

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.GetRoomTokenRequest
import com.example.GetRoomTokenResponse
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.diagnostics.CrashAndErrorReporter
import com.example.realtime.RoomMicController
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class RoomVoiceSession(
    context: Context? = null,
    val roomId: String,
    val userId: String,
    val userName: String,
    initialRole: String = "listener",
    private val scope: CoroutineScope
) {

    companion object {
        private const val TAG = "RoomVoiceSession"
        private const val TOKEN_EXPIRY_RENEW_DELAY_MS = 55 * 60 * 1000L // 55 minutes
        private const val MAX_RECONNECT_ATTEMPTS = 3
    }

    // Always use application context from FunkyTalkApplication
    private val appContext: Context = context?.applicationContext
        ?: com.example.FunkyTalkApplication.getSafeAppContext()

    private val _connectionState = MutableStateFlow<VoiceConnectionState>(VoiceConnectionState.Idle)
    val connectionState: StateFlow<VoiceConnectionState> = _connectionState.asStateFlow()

    private val _speakingUserIds = MutableStateFlow<Set<String>>(emptySet())
    val speakingUserIds: StateFlow<Set<String>> = _speakingUserIds.asStateFlow()

    private val _remoteUserIds = MutableStateFlow<Set<String>>(emptySet())
    val remoteUserIds: StateFlow<Set<String>> = _remoteUserIds.asStateFlow()

    private val _errorEvents = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 16)
    val errorEvents: SharedFlow<String> = _errorEvents.asSharedFlow()

    private var currentEngine: VoiceEngine? = null
    @Volatile
    private var currentRole: String = initialRole
    private var lastTokenErrorCode: Int? = null
    private var lastTokenErrorMsg: String? = null
    private var reconnectAttempts = 0
    private var tokenRenewJob: Job? = null
    private var engineStateCollectJob: Job? = null
    private var micCollectJob: Job? = null
    private var reconnectWatchdogJob: Job? = null
    private var isLeaving = false

    fun start() {
        if (isLeaving) return
        Log.d(TAG, "Starting RoomVoiceSession for roomId=$roomId, userId=$userId")
        reconnectAttempts = 0
        connect()
    }

    private fun connect(forceTokenRefresh: Boolean = false) {
        if (isLeaving) return
        scope.launch(Dispatchers.IO) {
            if (isLeaving) return@launch
            _connectionState.value = VoiceConnectionState.Connecting
            val requestedRole = currentRole
            val tokenResponse = fetchRoomToken(
                requestedRole = requestedRole,
                forceRefresh = forceTokenRefresh
            )
            if (isLeaving) return@launch
            if (tokenResponse == null) {
                val code = lastTokenErrorCode
                val retryable = code == null || (code !in setOf(401, 403, 404, 410))
                val msg = lastTokenErrorMsg ?: "Failed to obtain voice room token from server"
                handleConnectionFailure(msg, retryable = retryable)
                return@launch
            }

            val provider = tokenResponse.provider ?: "AGORA"
            val appId = tokenResponse.app_id ?: ""
            val token = tokenResponse.token ?: tokenResponse.rtc_token ?: ""
            val canPublish = tokenResponse.can_publish

            val isContextNull = (appContext == null)
            val hasToken = !token.isNullOrBlank()
            Log.d(TAG, "PRE-INIT CHECK: provider=$provider, isContextNull=$isContextNull, hasToken=$hasToken (tokenLength=${token.length}), canPublish=$canPublish, role=${tokenResponse.role}")

            val engine = VoiceEngineFactory.create(
                provider = provider,
                context = appContext,
                onTokenWillExpire = {
                    Log.d(TAG, "onTokenWillExpire triggered: renewing token")
                    renewToken()
                }
            )
            currentEngine = engine

            // Forward state and user flows
            engineStateCollectJob?.cancel()
            engineStateCollectJob = scope.launch {
                launch {
                    engine.connectionState.collect { state ->
                        _connectionState.value = state
                        if (state is VoiceConnectionState.Connected) {
                            reconnectAttempts = 0
                            scheduleTokenRenewal()
                            reconnectWatchdogJob?.cancel()
                        } else if (state is VoiceConnectionState.Reconnecting || state is VoiceConnectionState.Failed) {
                            startReconnectWatchdog()
                        }
                    }
                }
                launch {
                    engine.speakingUserIds.collect { speakers ->
                        _speakingUserIds.value = speakers
                    }
                }
                launch {
                    engine.remoteUserIds.collect { remotes ->
                        _remoteUserIds.value = remotes
                    }
                }
                launch {
                    engine.errorFlow.collect { err ->
                        Log.e(TAG, "Voice engine error: $err")
                        CrashAndErrorReporter.recordRoomOrGameVerbose(
                            isError = true,
                            category = "VOICE_SESSION",
                            source = "RoomVoiceSession.engine",
                            message = err,
                            detail = "roomId=$roomId, role=$currentRole"
                        )
                        _errorEvents.tryEmit(err)
                    }
                }
            }

            // Bind RoomMicController to engine
            micCollectJob?.cancel()
            micCollectJob = scope.launch {
                RoomMicController.micOn.collect { isMicOn ->
                    if (currentRole == "speaker" || currentRole == "host") {
                        engine.setMicEnabled(isMicOn)
                    } else {
                        engine.setMicEnabled(false)
                    }
                }
            }

            // Join engine
            val config = VoiceJoinConfig(
                roomId = roomId,
                userId = userId,
                userName = userName,
                provider = provider,
                appId = appId,
                token = token,
                canPublish = canPublish
            )

            try {
                engine.join(config)
            } catch (e: Exception) {
                Log.e(TAG, "engine.join error with full stack trace", e)
                CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = true,
                    category = "VOICE_SESSION",
                    source = "RoomVoiceSession.connect",
                    message = "Voice engine join threw exception",
                    detail = "roomId=$roomId, provider=$provider, canPublish=$canPublish",
                    throwable = e
                )
                handleConnectionFailure("Voice connection failed, tap to retry")
            }
        }
    }

    private suspend fun fetchRoomToken(
        requestedRole: String = currentRole,
        forceRefresh: Boolean = false
    ): GetRoomTokenResponse? {
        if (!forceRefresh) {
            VoiceRoomTokenCache.getValidToken(roomId, userId, requestedRole)?.let { cached ->
                // Make sure cached app_id is persisted for pre-warming.
                cached.app_id?.let { VoiceRoomTokenCache.persistAppId(appContext, it) }
                return cached
            }
        } else {
            VoiceRoomTokenCache.invalidateUser(roomId, userId)
        }
        return try {
            lastTokenErrorCode = null
            lastTokenErrorMsg = null
            SupabaseSessionManager.ensureActiveSession(appContext)
            var bearerToken = SupabaseSessionManager.getAuthenticatedBearerToken(appContext)
                ?: SupabaseSessionManager.getBearerToken(appContext)
            var res = SupabaseClient.api.getRoomToken(
                auth = bearerToken,
                body = GetRoomTokenRequest(room_id = roomId)
            )
            if (res.code() == 401) {
                SupabaseSessionManager.forceRefreshSession(appContext)
                bearerToken = SupabaseSessionManager.getAuthenticatedBearerToken(appContext)
                    ?: SupabaseSessionManager.getBearerToken(appContext)
                res = SupabaseClient.api.getRoomToken(
                    auth = bearerToken,
                    body = GetRoomTokenRequest(room_id = roomId)
                )
            }
            if (res.isSuccessful && res.body() != null) {
                val body = res.body()!!
                VoiceRoomTokenCache.putToken(
                    roomId = roomId,
                    userId = userId,
                    requestedRole = requestedRole,
                    response = body,
                    context = appContext
                )
                body
            } else {
                val code = res.code()
                val errBody = res.errorBody()?.string() ?: ""
                lastTokenErrorCode = code
                if (code == 404 || code == 410) {
                    VoiceRoomTokenCache.invalidateRoom(roomId)
                } else if (code == 401 || code == 403) {
                    VoiceRoomTokenCache.invalidateUser(roomId, userId)
                }
                lastTokenErrorMsg = when (code) {
                    401 -> "Session expired. Please sign in again."
                    403 -> "Voice permission restricted for this room."
                    404 -> "Voice room not found."
                    410 -> "This voice room has ended."
                    else -> "Voice server error ($code)"
                }
                val crumb = com.example.util.ErrorMapper.formatEdgeFailureBreadcrumb(
                    fnName = "get-room-token",
                    httpCode = code,
                    rawBody = errBody
                )
                Log.w(TAG, crumb)
                CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = code >= 500 || code in setOf(401, 403),
                    category = "VOICE_TOKEN",
                    source = "RoomVoiceSession.fetchRoomToken",
                    message = lastTokenErrorMsg ?: "get-room-token HTTP $code",
                    detail = "roomId=$roomId, role=$requestedRole, $crumb"
                )
                null
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            val crumb = com.example.util.ErrorMapper.formatEdgeFailureBreadcrumb(
                fnName = "get-room-token",
                throwable = e
            )
            Log.w(TAG, crumb)
            lastTokenErrorMsg = "Network error connecting voice"
            val isNetworkDrop = com.example.util.ErrorMapper.isNetworkException(e)
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = !isNetworkDrop,
                category = "VOICE_TOKEN",
                source = "RoomVoiceSession.fetchRoomToken",
                message = if (isNetworkDrop) "Network drop while fetching room voice token" else "Exception while fetching room voice token",
                detail = "roomId=$roomId, role=$requestedRole, $crumb",
                throwable = e
            )
            null
        }
    }

    fun onRoleChanged(newRole: String) {
        val oldRole = currentRole
        val oldNormalized = VoiceRoomTokenCache.normalizeRole(oldRole)
        val newNormalized = VoiceRoomTokenCache.normalizeRole(newRole)
        if (newRole == oldRole && newNormalized == oldNormalized) return
        currentRole = newRole
        Log.d(TAG, "onRoleChanged: $oldRole ($oldNormalized) -> $newRole ($newNormalized)")

        val engine = currentEngine ?: return
        if (newNormalized == "publisher" && oldNormalized == "listener") {
            // Upgrade: listener -> speaker/host: always fetch a fresh publisher token
            scope.launch(Dispatchers.IO) {
                Log.d(TAG, "Upgrading role to publisher, requesting fresh publisher token")
                val response = fetchRoomToken(requestedRole = newRole, forceRefresh = true)
                val freshToken = response?.token ?: response?.rtc_token
                if (!freshToken.isNullOrBlank()) {
                    engine.upgradeToPublisher(freshToken)
                    val micOn = RoomMicController.micOn.value
                    engine.setMicEnabled(micOn)
                } else {
                    Log.d(TAG, "Failed to get fresh publisher token during upgrade")
                    CrashAndErrorReporter.recordRoomOrGameVerbose(
                        isError = false,
                        category = "VOICE_SESSION",
                        source = "RoomVoiceSession.onRoleChanged",
                        message = "Failed to get fresh publisher token during speaker upgrade",
                        detail = "roomId=$roomId, roleTransition=$oldRole->$newRole, lastCode=$lastTokenErrorCode"
                    )
                }
            }
        } else if (newNormalized == "listener" && oldNormalized == "publisher") {
            // Downgrade: speaker/host -> listener: invalidate stale publisher token
            Log.d(TAG, "Downgrading role to listener")
            VoiceRoomTokenCache.invalidateUser(roomId, userId)
            engine.downgradeToListener()
            engine.setMicEnabled(false)
        }
    }

    fun renewToken() {
        scope.launch(Dispatchers.IO) {
            val response = fetchRoomToken(requestedRole = currentRole, forceRefresh = true)
            val freshToken = response?.token ?: response?.rtc_token
            if (!freshToken.isNullOrBlank()) {
                Log.d(TAG, "Renewing voice token on engine")
                currentEngine?.renewToken(freshToken)
                scheduleTokenRenewal()
            } else {
                Log.d(TAG, "Failed to fetch renewed token")
                CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = false,
                    category = "VOICE_TOKEN",
                    source = "RoomVoiceSession.renewToken",
                    message = "Failed to fetch renewed voice token",
                    detail = "roomId=$roomId, role=$currentRole, lastCode=$lastTokenErrorCode"
                )
            }
        }
    }

    private fun scheduleTokenRenewal() {
        tokenRenewJob?.cancel()
        tokenRenewJob = scope.launch {
            delay(TOKEN_EXPIRY_RENEW_DELAY_MS)
            Log.d(TAG, "Auto-refreshing voice token at 55 minutes")
            renewToken()
        }
    }

    private fun startReconnectWatchdog() {
        if (reconnectWatchdogJob?.isActive == true) return
        reconnectWatchdogJob = scope.launch {
            delay(20_000L) // 20 seconds timeout
            if (_connectionState.value is VoiceConnectionState.Reconnecting || _connectionState.value is VoiceConnectionState.Failed) {
                handleConnectionFailure("Reconnection timed out (> 20s)", retryable = true)
            }
        }
    }

    private fun handleConnectionFailure(reason: String, retryable: Boolean = true) {
        if (isLeaving) return
        if (retryable && reconnectAttempts < MAX_RECONNECT_ATTEMPTS) {
            reconnectAttempts++
            Log.d(TAG, "Voice connection attempt failed ($reason). Retrying attempt $reconnectAttempts of $MAX_RECONNECT_ATTEMPTS...")
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = false,
                category = "VOICE_SESSION",
                source = "RoomVoiceSession.handleConnectionFailure",
                message = "Voice connection interrupted; retrying ($reconnectAttempts/$MAX_RECONNECT_ATTEMPTS)",
                detail = "roomId=$roomId, role=$currentRole, reason=$reason"
            )
            _connectionState.value = VoiceConnectionState.Reconnecting
            scope.launch {
                delay(1500L * reconnectAttempts)
                connect()
            }
        } else {
            Log.d(TAG, "Voice connection stopped (retryable=$retryable, reason=$reason)")
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = true,
                category = "VOICE_SESSION",
                source = "RoomVoiceSession.handleConnectionFailure",
                message = reason.ifBlank { "Voice connection failed" },
                detail = "roomId=$roomId, role=$currentRole, retryable=$retryable, attempts=$reconnectAttempts"
            )
            _connectionState.value = VoiceConnectionState.Failed(reason.ifBlank { "Voice connection failed, tap to retry" })
        }
    }

    fun retry() {
        Log.d(TAG, "User requested voice retry")
        reconnectAttempts = 0
        connect(forceTokenRefresh = false)
    }

    fun leave() {
        if (isLeaving) return
        isLeaving = true
        Log.d(TAG, "Leaving RoomVoiceSession roomId=$roomId")

        tokenRenewJob?.cancel()
        engineStateCollectJob?.cancel()
        micCollectJob?.cancel()
        reconnectWatchdogJob?.cancel()

        scope.launch(Dispatchers.IO) {
            try {
                currentEngine?.leave()
            } catch (e: Exception) {
                Log.d(TAG, "Error leaving engine: ${e.message}")
                CrashAndErrorReporter.recordRoomOrGameVerbose(
                    isError = false,
                    category = "VOICE_SESSION",
                    source = "RoomVoiceSession.leave",
                    message = "Error leaving voice engine",
                    detail = "roomId=$roomId",
                    throwable = e
                )
            } finally {
                currentEngine = null
                _connectionState.value = VoiceConnectionState.Idle
                _speakingUserIds.value = emptySet()
                _remoteUserIds.value = emptySet()
            }
        }
    }
}
