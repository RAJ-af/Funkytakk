package com.example.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import co.daily.CallClient
import co.daily.CallClientListener
import co.daily.model.CallState
import co.daily.model.Participant
import co.daily.model.ParticipantId
import co.daily.model.ParticipantLeftReason
import co.daily.model.RequestListener
import co.daily.settings.CameraInputSettingsUpdate
import co.daily.settings.ClientSettingsUpdate
import co.daily.settings.Disable
import co.daily.settings.Enable
import co.daily.settings.InputSettingsUpdate
import co.daily.settings.MicrophoneInputSettingsUpdate
import co.daily.settings.subscription.AudioSubscriptionSettingsUpdate
import co.daily.settings.subscription.MediaSubscriptionSettingsUpdate
import co.daily.settings.subscription.Subscribed
import co.daily.settings.subscription.Unsubscribed
import co.daily.settings.subscription.VideoSubscriptionSettingsUpdate
import com.example.AppFlagsRepository
import com.example.CallIdRpcRequest
import com.example.CallTokenRequest
import com.example.ReportCallRequest
import com.example.StartCallRequest
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.realtime.DailyCallHelper
import com.example.realtime.RealtimeTableEvent
import com.example.realtime.VoiceRoomRealtimeManager
import com.example.repository.BlockRepository
import com.example.service.DirectCallForegroundService
import com.example.service.PushNotificationManager
import com.example.util.ErrorMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

enum class DirectCallPhase {
    IDLE,
    OUTGOING_RINGING,
    INCOMING_RINGING,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ENDED
}

data class DirectCallUiState(
    val phase: DirectCallPhase = DirectCallPhase.IDLE,
    val callId: String? = null,
    val isCaller: Boolean = true,
    val peerUserId: String = "",
    val peerName: String = "",
    val peerAvatarUrl: String? = null,
    val peerCountryCode: String? = null,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isBluetoothConnected: Boolean = false,
    val isMinimized: Boolean = false,
    val isRemoteSpeaking: Boolean = false,
    val connectedAtEpochMs: Long = 0L,
    val elapsedSeconds: Int = 0,
    val statusText: String = "",
    val ringSeconds: Int = 45,
    val pendingPermissionAnswerCallId: String? = null
) {
    val isCallActive: Boolean
        get() = phase != DirectCallPhase.IDLE
}

sealed class DirectCallNotice {
    data class ToastMessage(val message: String) : DirectCallNotice()
    data class ReauthRequired(val message: String) : DirectCallNotice()
}

internal data class StartCallPayload(
    val callId: String,
    val ringSeconds: Int
)

internal data class CallTokenPayload(
    val provider: String,
    val callId: String,
    val isCaller: Boolean,
    val otherUserId: String,
    val dailyRoomName: String,
    val roomUrl: String,
    val domain: String,
    val token: String,
    val heartbeatSeconds: Int
)

internal data class ActiveCallPayload(
    val callId: String,
    val status: String, // "ringing" | "accepted"
    val isCaller: Boolean,
    val createdAt: String?,
    val answeredAt: String?,
    val otherUserId: String,
    val otherName: String,
    val otherAvatarUrl: String?,
    val otherCountryCode: String?
)

internal data class CallErrorOutcome(
    val userMessage: String? = null,
    val hideFeature: Boolean = false,
    val closeQuietly: Boolean = false,
    val requiresReauth: Boolean = false
)

/**
 * Coordinates 1:1 Direct Chat voice calls over Daily.co (audio-only), Supabase RPCs/Edge Functions,
 * Supabase Realtime `dm_calls`, FCM full-screen notifications, and [DirectCallForegroundService].
 */
object DirectCallManager {
    private const val TAG = "DirectCallManager"
    private const val DEFAULT_RING_SECONDS = 45
    private const val DEFAULT_HEARTBEAT_SECONDS = 20
    private const val DISCONNECT_WATCHDOG_MS = 20_000L
    private const val REMOTE_SPEAK_HOLD_MS = 750L

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + com.example.util.networkOnlyExceptionHandler(TAG)
    )
    private val callMutex = Mutex()

    private val _state = MutableStateFlow(DirectCallUiState())
    val state: StateFlow<DirectCallUiState> = _state.asStateFlow()

    private val _notices = MutableSharedFlow<DirectCallNotice>(extraBufferCapacity = 16)
    val notices: SharedFlow<DirectCallNotice> = _notices.asSharedFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var dailyClient: CallClient? = null

    @Volatile
    private var realtimeCollectorStarted = false

    @Volatile
    private var isExpectedConnectedOrJoining = false

    @Volatile
    private var lastRemoteSpeakTimestampMs: Long = 0L

    private var ringTimeoutJob: Job? = null
    private var callTimerJob: Job? = null
    private var heartbeatJob: Job? = null
    private var disconnectWatchdogJob: Job? = null
    private var endedDismissJob: Job? = null
    private var remoteSpeakDecayJob: Job? = null

    fun ensureInitialized(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (!realtimeCollectorStarted) {
            realtimeCollectorStarted = true
            startRealtimeObserver(ctx)
            scope.launch {
                CallAudioController.audioState.collect { audio ->
                    _state.update {
                        it.copy(
                            isSpeakerOn = audio.isSpeakerOn,
                            isBluetoothConnected = audio.isBluetoothConnected
                        )
                    }
                }
            }
        }
    }

    private fun startRealtimeObserver(context: Context) {
        scope.launch {
            VoiceRoomRealtimeManager.events.collect { event ->
                when (event) {
                    is RealtimeTableEvent.DmCallChanged -> {
                        handleRealtimeDmCallEvent(context, event)
                    }
                    is RealtimeTableEvent.Reconnected -> {
                        val active = _state.value
                        if (active.callId != null && active.phase != DirectCallPhase.IDLE && active.phase != DirectCallPhase.ENDED) {
                            syncActiveCallOnStart(context)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun handleRealtimeDmCallEvent(context: Context, event: RealtimeTableEvent.DmCallChanged) {
        val callId = event.callId ?: return
        val status = event.status?.lowercase()?.trim().orEmpty()
        val myUid = SupabaseSessionManager.getUserId(context) ?: return
        val current = _state.value

        if (current.callId == callId) {
            when (status) {
                "accepted" -> {
                    if (current.isCaller && current.phase == DirectCallPhase.OUTGOING_RINGING) {
                        scope.launch {
                            callMutex.withLock {
                                val latest = _state.value
                                if (latest.callId == callId && latest.phase == DirectCallPhase.OUTGOING_RINGING) {
                                    joinAsCallerLocked(context, callId)
                                }
                            }
                        }
                    }
                }
                "declined" -> {
                    if (current.phase != DirectCallPhase.ENDED && current.phase != DirectCallPhase.IDLE) {
                        scope.launch {
                            callMutex.withLock {
                                finishCallLocked(
                                    context = context,
                                    callId = callId,
                                    statusMessage = "Declined",
                                    toastMessage = if (current.isCaller) "Declined" else null,
                                    callBackendEndCall = false
                                )
                            }
                        }
                    }
                }
                "missed" -> {
                    if (current.phase != DirectCallPhase.ENDED && current.phase != DirectCallPhase.IDLE) {
                        scope.launch {
                            callMutex.withLock {
                                finishCallLocked(
                                    context = context,
                                    callId = callId,
                                    statusMessage = "No answer",
                                    toastMessage = if (current.isCaller) "No answer" else null,
                                    callBackendEndCall = false
                                )
                            }
                        }
                    }
                }
                "cancelled", "ended", "failed" -> {
                    if (current.phase != DirectCallPhase.ENDED && current.phase != DirectCallPhase.IDLE) {
                        val display = when (status) {
                            "failed" -> "Couldn't connect"
                            else -> "Call ended"
                        }
                        scope.launch {
                            callMutex.withLock {
                                finishCallLocked(
                                    context = context,
                                    callId = callId,
                                    statusMessage = display,
                                    toastMessage = null,
                                    callBackendEndCall = false
                                )
                            }
                        }
                    }
                }
            }
            return
        }

        // Incoming call detected directly over Realtime while app is open
        if (event.calleeId == myUid && status == "ringing" && current.phase == DirectCallPhase.IDLE) {
            if (!AppFlagsRepository.flags.value.callsEnabled) return
            scope.launch {
                val active = fetchActiveCallFromServer(context)
                if (active != null && active.callId == callId && active.status == "ringing" && !active.isCaller) {
                    presentIncomingCall(
                        context = context,
                        callId = active.callId,
                        callerId = active.otherUserId,
                        callerName = active.otherName,
                        callerAvatar = active.otherAvatarUrl,
                        callerCountry = active.otherCountryCode,
                        ringSeconds = DEFAULT_RING_SECONDS
                    )
                }
            }
        }
    }

    fun startOutgoingCall(
        context: Context,
        peerUserId: String,
        peerName: String,
        peerAvatarUrl: String?,
        peerCountryCode: String?
    ) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        if (peerUserId.isBlank()) return
        if (!AppFlagsRepository.flags.value.callsEnabled) {
            AppFlagsRepository.refreshAsync(ctx)
            return
        }

        scope.launch {
            callMutex.withLock {
                val current = _state.value
                if (current.phase != DirectCallPhase.IDLE && current.phase != DirectCallPhase.ENDED) {
                    _notices.tryEmit(DirectCallNotice.ToastMessage("You're already in a call"))
                    return@withLock
                }

                endedDismissJob?.cancel()
                endedDismissJob = null

                _state.value = DirectCallUiState(
                    phase = DirectCallPhase.OUTGOING_RINGING,
                    callId = null,
                    isCaller = true,
                    peerUserId = peerUserId,
                    peerName = peerName.ifBlank { "User" },
                    peerAvatarUrl = peerAvatarUrl,
                    peerCountryCode = peerCountryCode,
                    isMuted = false,
                    isSpeakerOn = false,
                    isMinimized = false,
                    statusText = "Calling..."
                )

                val result = requestStartCall(ctx, peerUserId)
                when (result) {
                    is StartCallOutcome.Success -> {
                        val payload = result.payload
                        val latest = _state.value
                        if (latest.phase != DirectCallPhase.OUTGOING_RINGING) {
                            // User cancelled before start-call returned; ensure server closes this call_id
                            callEndCallRpc(ctx, payload.callId)
                            return@withLock
                        }
                        _state.update {
                            it.copy(
                                callId = payload.callId,
                                ringSeconds = payload.ringSeconds,
                                statusText = "Ringing..."
                            )
                        }
                        startRingTimeout(ctx, payload.callId, payload.ringSeconds, isCaller = true)
                    }
                    is StartCallOutcome.AlreadyAccepted -> {
                        val latest = _state.value
                        if (latest.phase != DirectCallPhase.OUTGOING_RINGING) {
                            callEndCallRpc(ctx, result.active.callId)
                            return@withLock
                        }
                        resumeAcceptedCallLocked(ctx, result.active)
                    }
                    is StartCallOutcome.Failure -> {
                        handleErrorOutcome(ctx, result.error)
                        resetToIdleStateLocked()
                    }
                }
            }
        }
    }

    fun onIncomingPushIntent(
        context: Context,
        callId: String?,
        callerId: String?,
        callerName: String?,
        ringSeconds: Int,
        autoAnswer: Boolean
    ) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        if (callId.isNullOrBlank()) return

        if (autoAnswer && !hasRecordAudioPermission(ctx)) {
            // Save pending auto-answer so MainActivity requests RECORD_AUDIO and then answers
            _state.update { it.copy(pendingPermissionAnswerCallId = callId) }
        }

        scope.launch {
            val active = fetchActiveCallFromServer(ctx)
            if (active == null) {
                PushNotificationManager.cancelIncomingCallNotification(ctx, callId)
                CallAudioController.stopIncomingRinging()
                if (_state.value.callId == callId) {
                    callMutex.withLock {
                        resetToIdleStateLocked()
                    }
                }
                return@launch
            }

            if (active.status == "ringing" && !active.isCaller) {
                presentIncomingCall(
                    context = ctx,
                    callId = active.callId,
                    callerId = active.otherUserId.ifBlank { callerId.orEmpty() },
                    callerName = active.otherName.ifBlank { callerName ?: "Incoming call" },
                    callerAvatar = active.otherAvatarUrl,
                    callerCountry = active.otherCountryCode,
                    ringSeconds = ringSeconds.coerceIn(15, 60)
                )
                if (autoAnswer && hasRecordAudioPermission(ctx)) {
                    acceptIncomingCall(ctx)
                }
            } else if (active.status == "accepted") {
                PushNotificationManager.cancelIncomingCallNotification(ctx, active.callId)
                callMutex.withLock {
                    resumeAcceptedCallLocked(ctx, active)
                }
            }
        }
    }

    fun onRecordAudioPermissionResult(context: Context, granted: Boolean) {
        val ctx = context.applicationContext
        val pendingCallId = _state.value.pendingPermissionAnswerCallId ?: return
        _state.update { it.copy(pendingPermissionAnswerCallId = null) }
        if (granted) {
            if (_state.value.callId == pendingCallId && _state.value.phase == DirectCallPhase.INCOMING_RINGING) {
                acceptIncomingCall(ctx)
            }
        } else {
            _notices.tryEmit(DirectCallNotice.ToastMessage("Microphone permission is needed for voice calls"))
        }
    }

    suspend fun applyBootstrapActiveCallJson(context: Context, rawJson: String?): Boolean {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        if (!AppFlagsRepository.flags.value.callsEnabled) return true
        if (trimmed == "null" || trimmed == "{}" || trimmed == "[]") {
            reconcileActiveCallPayload(ctx, null)
            return true
        }
        val active = parseActiveCallPayload(trimmed)
        reconcileActiveCallPayload(ctx, active)
        return true
    }

    fun syncActiveCallOnStart(context: Context) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        if (!SupabaseSessionManager.hasValidAuthenticatedSession(ctx)) return
        if (!AppFlagsRepository.flags.value.callsEnabled) return

        scope.launch {
            val active = fetchActiveCallFromServer(ctx)
            reconcileActiveCallPayload(ctx, active)
        }
    }

    private suspend fun reconcileActiveCallPayload(ctx: Context, active: ActiveCallPayload?) {
        val current = _state.value
        if (active == null) {
            // If we thought we were in a call/ringing, server says no active call exists
            if (current.callId != null &&
                current.phase != DirectCallPhase.IDLE &&
                current.phase != DirectCallPhase.ENDED
            ) {
                callMutex.withLock {
                    finishCallLocked(
                        context = ctx,
                        callId = current.callId,
                        statusMessage = "Call ended",
                        toastMessage = null,
                        callBackendEndCall = false
                    )
                }
            }
            return
        }

        if (active.status == "ringing" && !active.isCaller && current.phase == DirectCallPhase.IDLE) {
            presentIncomingCall(
                context = ctx,
                callId = active.callId,
                callerId = active.otherUserId,
                callerName = active.otherName,
                callerAvatar = active.otherAvatarUrl,
                callerCountry = active.otherCountryCode,
                ringSeconds = DEFAULT_RING_SECONDS
            )
        } else if (active.status == "accepted" &&
            (current.phase == DirectCallPhase.IDLE ||
                (current.callId == active.callId && current.isCaller && current.phase == DirectCallPhase.OUTGOING_RINGING))
        ) {
            callMutex.withLock {
                resumeAcceptedCallLocked(ctx, active)
            }
        }
    }

    private suspend fun presentIncomingCall(
        context: Context,
        callId: String,
        callerId: String,
        callerName: String,
        callerAvatar: String?,
        callerCountry: String?,
        ringSeconds: Int
    ) {
        callMutex.withLock {
            val existing = _state.value
            if (existing.callId == callId && existing.phase == DirectCallPhase.INCOMING_RINGING) return@withLock
            if (existing.phase != DirectCallPhase.IDLE && existing.phase != DirectCallPhase.ENDED) {
                // Already in another active call; ignore
                return@withLock
            }
            endedDismissJob?.cancel()
            endedDismissJob = null

            val snippet = if (callerId.isNotBlank()) VoiceRoomRealtimeManager.getUserSnippet(callerId) else null
            _state.value = DirectCallUiState(
                phase = DirectCallPhase.INCOMING_RINGING,
                callId = callId,
                isCaller = false,
                peerUserId = callerId,
                peerName = callerName.ifBlank { snippet?.name ?: "Caller" },
                peerAvatarUrl = callerAvatar?.ifBlank { null } ?: snippet?.avatar,
                peerCountryCode = callerCountry?.ifBlank { null } ?: snippet?.countryCode,
                isMuted = false,
                isSpeakerOn = false,
                isMinimized = false,
                statusText = "Incoming voice call",
                ringSeconds = ringSeconds
            )
            CallAudioController.startIncomingRinging(context)
            startRingTimeout(context, callId, ringSeconds, isCaller = false)
        }
    }

    fun acceptIncomingCall(context: Context) {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        val activeCallId = _state.value.callId ?: return
        if (!hasRecordAudioPermission(ctx)) {
            _state.update { it.copy(pendingPermissionAnswerCallId = activeCallId) }
            return
        }

        scope.launch {
            callMutex.withLock {
                val current = _state.value
                val targetId = current.callId ?: return@withLock
                if (current.phase != DirectCallPhase.INCOMING_RINGING) return@withLock

                ringTimeoutJob?.cancel()
                ringTimeoutJob = null
                CallAudioController.stopIncomingRinging()
                PushNotificationManager.cancelIncomingCallNotification(ctx, targetId)

                _state.update {
                    it.copy(
                        phase = DirectCallPhase.CONNECTING,
                        statusText = "Connecting...",
                        isMinimized = false
                    )
                }

                when (val tokenOutcome = fetchCallToken(ctx, targetId, action = "answer")) {
                    is CallTokenOutcome.Success -> {
                        connectDailyCallLocked(ctx, tokenOutcome.payload)
                    }
                    is CallTokenOutcome.Failure -> {
                        handleErrorOutcome(ctx, tokenOutcome.error)
                        finishCallLocked(
                            context = ctx,
                            callId = targetId,
                            statusMessage = tokenOutcome.error.userMessage ?: "Call ended",
                            toastMessage = null,
                            callBackendEndCall = !tokenOutcome.error.closeQuietly
                        )
                    }
                }
            }
        }
    }

    fun declineIncomingCall(context: Context, explicitCallId: String? = null): Job {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        return scope.launch {
            callMutex.withLock {
                val targetId = explicitCallId ?: _state.value.callId
                CallAudioController.stopIncomingRinging()
                PushNotificationManager.cancelIncomingCallNotification(ctx, targetId)
                if (_state.value.callId == targetId || explicitCallId == null) {
                    finishCallLocked(
                        context = ctx,
                        callId = targetId,
                        statusMessage = "Declined",
                        toastMessage = null,
                        callBackendEndCall = true
                    )
                } else if (!targetId.isNullOrBlank()) {
                    callEndCallRpc(ctx, targetId)
                }
            }
        }
    }

    fun hangUp(context: Context, reason: String = "hang_up") {
        val ctx = context.applicationContext
        ensureInitialized(ctx)
        scope.launch {
            callMutex.withLock {
                val activeId = _state.value.callId
                val currentPhase = _state.value.phase
                if (currentPhase == DirectCallPhase.IDLE || currentPhase == DirectCallPhase.ENDED) {
                    DirectCallForegroundService.stop(ctx)
                    CallAudioController.release()
                    return@withLock
                }
                Log.i(TAG, "Hanging up call (reason=$reason)")
                val statusMsg = if (currentPhase == DirectCallPhase.OUTGOING_RINGING) "Cancelled" else "Call ended"
                finishCallLocked(
                    context = ctx,
                    callId = activeId,
                    statusMessage = statusMsg,
                    toastMessage = null,
                    callBackendEndCall = true
                )
            }
        }
    }

    fun toggleMute() {
        val client = dailyClient ?: run {
            _state.update { it.copy(isMuted = !it.isMuted) }
            return
        }
        val nextMuted = !_state.value.isMuted
        _state.update { it.copy(isMuted = nextMuted) }
        scope.launch(Dispatchers.Main) {
            runCatching {
                client.setInputsEnabled(microphone = !nextMuted)
            }.onFailure {
                Log.w(TAG, "setInputsEnabled failed: ${it.message}")
            }
        }
    }

    fun toggleSpeaker() {
        CallAudioController.toggleSpeaker()
    }

    fun minimizeCall() {
        val current = _state.value
        if (current.phase == DirectCallPhase.CONNECTED ||
            current.phase == DirectCallPhase.CONNECTING ||
            current.phase == DirectCallPhase.RECONNECTING ||
            current.phase == DirectCallPhase.OUTGOING_RINGING
        ) {
            _state.update { it.copy(isMinimized = true) }
        }
    }

    fun expandCallUi() {
        if (_state.value.phase != DirectCallPhase.IDLE) {
            _state.update { it.copy(isMinimized = false) }
        }
    }

    suspend fun reportActiveCall(
        context: Context,
        category: String,
        reason: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val callId = _state.value.callId ?: return@withContext Result.failure(IllegalStateException("No active call"))
        return@withContext try {
            SupabaseSessionManager.ensureActiveSession(context)
            var bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(IllegalStateException("Please sign in again"))
            var resp = SupabaseClient.api.reportCallRpc(
                auth = bearer,
                body = ReportCallRequest(
                    p_call_id = callId,
                    p_category = category,
                    p_reason = reason?.takeIf { it.isNotBlank() }
                )
            )
            if (resp.code() == 401) {
                SupabaseSessionManager.forceRefreshSession(context)
                bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                    ?: return@withContext Result.failure(IllegalStateException("Please sign in again"))
                resp = SupabaseClient.api.reportCallRpc(
                    auth = bearer,
                    body = ReportCallRequest(
                        p_call_id = callId,
                        p_category = category,
                        p_reason = reason?.takeIf { it.isNotBlank() }
                    )
                )
            }
            if (resp.isSuccessful) {
                Result.success(Unit)
            } else {
                val errRaw = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
                com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                    "RPC",
                    ErrorMapper.formatEdgeFailureBreadcrumb("report_call", resp.code(), errRaw)
                )
                Result.failure(IllegalStateException("Could not submit report"))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                "RPC",
                ErrorMapper.formatEdgeFailureBreadcrumb("report_call", throwable = e)
            )
            Result.failure(e)
        }
    }

    fun blockPeerAndHangUp(context: Context) {
        val ctx = context.applicationContext
        val peerId = _state.value.peerUserId
        if (peerId.isBlank()) return
        scope.launch {
            val res = BlockRepository.blockUser(ctx, peerId)
            if (res.isSuccess) {
                _notices.tryEmit(DirectCallNotice.ToastMessage("User blocked"))
            } else {
                _notices.tryEmit(DirectCallNotice.ToastMessage("Could not block user"))
            }
            hangUp(ctx, reason = "blocked_peer")
        }
    }

    private suspend fun joinAsCallerLocked(context: Context, callId: String) {
        ringTimeoutJob?.cancel()
        ringTimeoutJob = null
        _state.update {
            it.copy(
                phase = DirectCallPhase.CONNECTING,
                statusText = "Connecting..."
            )
        }
        when (val tokenOutcome = fetchCallToken(context, callId, action = "join")) {
            is CallTokenOutcome.Success -> {
                connectDailyCallLocked(context, tokenOutcome.payload)
            }
            is CallTokenOutcome.Failure -> {
                handleErrorOutcome(context, tokenOutcome.error)
                finishCallLocked(
                    context = context,
                    callId = callId,
                    statusMessage = tokenOutcome.error.userMessage ?: "Call ended",
                    toastMessage = null,
                    callBackendEndCall = !tokenOutcome.error.closeQuietly
                )
            }
        }
    }

    private suspend fun resumeAcceptedCallLocked(context: Context, active: ActiveCallPayload) {
        if (!hasRecordAudioPermission(context)) return
        ringTimeoutJob?.cancel()
        ringTimeoutJob = null
        endedDismissJob?.cancel()
        endedDismissJob = null
        CallAudioController.stopIncomingRinging()

        _state.value = DirectCallUiState(
            phase = DirectCallPhase.CONNECTING,
            callId = active.callId,
            isCaller = active.isCaller,
            peerUserId = active.otherUserId,
            peerName = active.otherName,
            peerAvatarUrl = active.otherAvatarUrl,
            peerCountryCode = active.otherCountryCode,
            isMuted = false,
            isSpeakerOn = false,
            isMinimized = false,
            statusText = "Connecting..."
        )

        when (val tokenOutcome = fetchCallToken(context, active.callId, action = "join")) {
            is CallTokenOutcome.Success -> {
                connectDailyCallLocked(context, tokenOutcome.payload)
            }
            is CallTokenOutcome.Failure -> {
                handleErrorOutcome(context, tokenOutcome.error)
                finishCallLocked(
                    context = context,
                    callId = active.callId,
                    statusMessage = tokenOutcome.error.userMessage ?: "Call ended",
                    toastMessage = null,
                    callBackendEndCall = !tokenOutcome.error.closeQuietly
                )
            }
        }
    }

    private suspend fun connectDailyCallLocked(context: Context, payload: CallTokenPayload) {
        val previousClient = dailyClient
        if (previousClient != null) {
            dailyClient = null
            isExpectedConnectedOrJoining = false
            DailyCallHelper.leaveAndRelease(previousClient, dailyListener, stopScreenShare = false)
        }

        // Start foreground service before joining mic audio so background continuity is active immediately
        DirectCallForegroundService.onHangUpRequested = { reason ->
            hangUp(context, reason)
        }
        DirectCallForegroundService.start(context, payload.callId, _state.value.peerName)

        CallAudioController.startCallAudio(
            context = context,
            startOnSpeaker = _state.value.isSpeakerOn,
            onPermanentFocusLoss = null
        )

        // Audio-only subscriptions: microphone ON, camera/screen UNSUBSCRIBED
        val subProfile = MediaSubscriptionSettingsUpdate(
            microphone = AudioSubscriptionSettingsUpdate(subscriptionState = Subscribed()),
            camera = VideoSubscriptionSettingsUpdate(subscriptionState = Unsubscribed()),
            screenAudio = AudioSubscriptionSettingsUpdate(subscriptionState = Unsubscribed()),
            screenVideo = VideoSubscriptionSettingsUpdate(subscriptionState = Unsubscribed())
        )

        val client = DailyCallHelper.createClient(
            context = context,
            listener = dailyListener,
            baseSubscriptionProfile = subProfile
        )
        dailyClient = client
        isExpectedConnectedOrJoining = true

        val initialMuted = _state.value.isMuted
        // Audio-only voice call: omit publishingSettings and any video sendSettings completely.
        val clientSettings = ClientSettingsUpdate(
            inputSettings = InputSettingsUpdate(
                camera = CameraInputSettingsUpdate(isEnabled = Disable()),
                microphone = MicrophoneInputSettingsUpdate(
                    isEnabled = if (initialMuted) Disable() else Enable()
                )
            )
        )

        val joined = DailyCallHelper.joinRoom(
            client = client,
            roomUrl = payload.roomUrl,
            token = payload.token,
            clientSettings = clientSettings
        )

        if (!joined || _state.value.callId != payload.callId) {
            isExpectedConnectedOrJoining = false
            dailyClient = null
            DailyCallHelper.leaveAndRelease(client, dailyListener, stopScreenShare = false)
            _notices.tryEmit(DirectCallNotice.ToastMessage("Couldn't connect. Try again"))
            finishCallLocked(
                context = context,
                callId = payload.callId,
                statusMessage = "Couldn't connect",
                toastMessage = null,
                callBackendEndCall = true
            )
            return
        }

        withContext(Dispatchers.Main) {
            runCatching {
                client.startRemoteParticipantsAudioLevelObserver(250L, RequestListener { })
            }
        }

        val nowMs = System.currentTimeMillis()
        _state.update {
            it.copy(
                phase = DirectCallPhase.CONNECTED,
                statusText = "Connected",
                connectedAtEpochMs = if (it.connectedAtEpochMs > 0L) it.connectedAtEpochMs else nowMs
            )
        }
        startCallTimer()
        startHeartbeatLoop(context, payload.callId, payload.heartbeatSeconds)
    }

    private val dailyListener = object : CallClientListener {
        override fun onCallStateUpdated(state: CallState) {
            val ctx = appContext ?: return
            if (!isExpectedConnectedOrJoining) return
            when (state) {
                CallState.joined -> {
                    disconnectWatchdogJob?.cancel()
                    disconnectWatchdogJob = null
                    _state.update {
                        if (it.phase == DirectCallPhase.CONNECTING || it.phase == DirectCallPhase.RECONNECTING) {
                            it.copy(phase = DirectCallPhase.CONNECTED, statusText = "Connected")
                        } else it
                    }
                }
                CallState.joining -> {
                    if (_state.value.phase == DirectCallPhase.CONNECTED) {
                        _state.update { it.copy(phase = DirectCallPhase.RECONNECTING, statusText = "Reconnecting...") }
                        startDisconnectWatchdog(ctx)
                    }
                }
                CallState.left -> {
                    val current = _state.value
                    if (current.callId != null &&
                        (current.phase == DirectCallPhase.CONNECTED || current.phase == DirectCallPhase.RECONNECTING)
                    ) {
                        _state.update { it.copy(phase = DirectCallPhase.RECONNECTING, statusText = "Reconnecting...") }
                        startDisconnectWatchdog(ctx)
                        attemptDailyReconnect(ctx, current.callId)
                    }
                }
                else -> Unit
            }
        }

        override fun onActiveSpeakerChanged(activeSpeaker: Participant?) {
            val remoteSpeaking = activeSpeaker != null && !activeSpeaker.info.isLocal
            if (remoteSpeaking) {
                markRemoteSpeakingPulse()
            }
        }

        override fun onRemoteParticipantsAudioLevel(participantsAudioLevel: Map<ParticipantId, Float>) {
            val hasSpeech = participantsAudioLevel.values.any { it > 0.04f }
            if (hasSpeech) {
                markRemoteSpeakingPulse()
            }
        }

        override fun onParticipantLeft(participant: Participant, reason: ParticipantLeftReason) {
            if (!participant.info.isLocal) {
                _state.update { it.copy(isRemoteSpeaking = false) }
            }
        }

        override fun onError(message: String) {
            Log.w(TAG, "Daily CallClient onError: $message")
        }
    }

    private fun markRemoteSpeakingPulse() {
        lastRemoteSpeakTimestampMs = System.currentTimeMillis()
        if (!_state.value.isRemoteSpeaking) {
            _state.update { it.copy(isRemoteSpeaking = true) }
        }
        if (remoteSpeakDecayJob?.isActive == true) return
        remoteSpeakDecayJob = scope.launch {
            while (isActive) {
                delay(320L)
                val elapsedSinceSpeech = System.currentTimeMillis() - lastRemoteSpeakTimestampMs
                if (elapsedSinceSpeech >= REMOTE_SPEAK_HOLD_MS || _state.value.phase != DirectCallPhase.CONNECTED) {
                    _state.update { it.copy(isRemoteSpeaking = false) }
                    break
                }
            }
        }
    }

    private fun attemptDailyReconnect(context: Context, callId: String) {
        scope.launch {
            delay(1_800L)
            callMutex.withLock {
                val current = _state.value
                if (current.callId != callId || current.phase != DirectCallPhase.RECONNECTING) return@withLock
                val active = fetchActiveCallFromServer(context)
                if (active == null || active.callId != callId || active.status != "accepted") {
                    finishCallLocked(
                        context = context,
                        callId = callId,
                        statusMessage = "Call ended",
                        toastMessage = null,
                        callBackendEndCall = false
                    )
                    return@withLock
                }
                when (val tokenOutcome = fetchCallToken(context, callId, action = "join")) {
                    is CallTokenOutcome.Success -> connectDailyCallLocked(context, tokenOutcome.payload)
                    is CallTokenOutcome.Failure -> Unit // Watchdog closes after 20s if reconnect keeps failing
                }
            }
        }
    }

    private fun startDisconnectWatchdog(context: Context) {
        if (disconnectWatchdogJob?.isActive == true) return
        disconnectWatchdogJob = scope.launch {
            delay(DISCONNECT_WATCHDOG_MS)
            callMutex.withLock {
                val current = _state.value
                if (current.callId != null && current.phase == DirectCallPhase.RECONNECTING) {
                    Log.w(TAG, "Daily disconnected > 20s; ending call to stop minutes")
                    finishCallLocked(
                        context = context,
                        callId = current.callId,
                        statusMessage = "Call ended",
                        toastMessage = "Connection lost",
                        callBackendEndCall = true
                    )
                }
            }
        }
    }

    private fun startRingTimeout(context: Context, callId: String, ringSeconds: Int, isCaller: Boolean) {
        ringTimeoutJob?.cancel()
        val timeoutMs = ringSeconds.coerceIn(15, 90) * 1000L
        ringTimeoutJob = scope.launch {
            delay(timeoutMs)
            callMutex.withLock {
                val current = _state.value
                val expectedPhase = if (isCaller) DirectCallPhase.OUTGOING_RINGING else DirectCallPhase.INCOMING_RINGING
                if (current.callId == callId && current.phase == expectedPhase) {
                    Log.i(TAG, "Ring timeout reached after ${ringSeconds}s; ending call cleanly")
                    finishCallLocked(
                        context = context,
                        callId = callId,
                        statusMessage = "No answer",
                        toastMessage = if (isCaller) "No answer" else null,
                        callBackendEndCall = true
                    )
                }
            }
        }
    }

    private fun startCallTimer() {
        callTimerJob?.cancel()
        callTimerJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                val current = _state.value
                if (current.phase == DirectCallPhase.CONNECTED || current.phase == DirectCallPhase.RECONNECTING) {
                    val startMs = current.connectedAtEpochMs
                    val secs = if (startMs > 0L) ((System.currentTimeMillis() - startMs) / 1000L).toInt().coerceAtLeast(0) else current.elapsedSeconds + 1
                    _state.update { it.copy(elapsedSeconds = secs) }
                } else if (current.phase == DirectCallPhase.IDLE || current.phase == DirectCallPhase.ENDED) {
                    break
                }
            }
        }
    }

    private fun startHeartbeatLoop(context: Context, callId: String, heartbeatSeconds: Int) {
        heartbeatJob?.cancel()
        val intervalMs = heartbeatSeconds.coerceIn(10, 60) * 1000L
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(intervalMs)
                val current = _state.value
                if (current.callId != callId ||
                    current.phase == DirectCallPhase.IDLE ||
                    current.phase == DirectCallPhase.ENDED
                ) {
                    break
                }
                val serverStatus = sendCallHeartbeat(context, callId)
                if (serverStatus != null && serverStatus != "accepted") {
                    Log.i(TAG, "call_heartbeat returned status='$serverStatus'; ending call")
                    callMutex.withLock {
                        finishCallLocked(
                            context = context,
                            callId = callId,
                            statusMessage = if (serverStatus == "declined") "Declined" else "Call ended",
                            toastMessage = null,
                            callBackendEndCall = false
                        )
                    }
                    break
                }
            }
        }
    }

    private suspend fun finishCallLocked(
        context: Context,
        callId: String?,
        statusMessage: String,
        toastMessage: String?,
        callBackendEndCall: Boolean
    ) {
        isExpectedConnectedOrJoining = false
        ringTimeoutJob?.cancel()
        ringTimeoutJob = null
        callTimerJob?.cancel()
        callTimerJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        disconnectWatchdogJob?.cancel()
        disconnectWatchdogJob = null
        remoteSpeakDecayJob?.cancel()
        remoteSpeakDecayJob = null

        DirectCallForegroundService.onHangUpRequested = null
        PushNotificationManager.cancelIncomingCallNotification(context, callId)
        CallAudioController.release()

        val clientToRelease = dailyClient
        dailyClient = null
        if (clientToRelease != null) {
            DailyCallHelper.leaveAndRelease(clientToRelease, dailyListener, stopScreenShare = false)
        }
        DirectCallForegroundService.stop(context)

        if (callBackendEndCall && !callId.isNullOrBlank()) {
            withContext(NonCancellable + Dispatchers.IO) {
                callEndCallRpc(context, callId)
            }
        }

        if (!toastMessage.isNullOrBlank()) {
            _notices.tryEmit(DirectCallNotice.ToastMessage(toastMessage))
        }

        val currentPhase = _state.value.phase
        if (currentPhase == DirectCallPhase.IDLE) return

        if (statusMessage.isBlank() || _state.value.isMinimized) {
            resetToIdleStateLocked()
        } else {
            _state.update {
                it.copy(
                    phase = DirectCallPhase.ENDED,
                    statusText = statusMessage,
                    isRemoteSpeaking = false,
                    isMinimized = false
                )
            }
            endedDismissJob?.cancel()
            endedDismissJob = scope.launch {
                delay(1_150L)
                callMutex.withLock {
                    if (_state.value.phase == DirectCallPhase.ENDED) {
                        resetToIdleStateLocked()
                    }
                }
            }
        }
    }

    private fun resetToIdleStateLocked() {
        isExpectedConnectedOrJoining = false
        _state.value = DirectCallUiState()
    }

    private fun handleErrorOutcome(context: Context, error: CallErrorOutcome) {
        if (error.hideFeature) {
            AppFlagsRepository.refreshAsync(context)
        }
        if (error.requiresReauth) {
            _notices.tryEmit(DirectCallNotice.ReauthRequired("Session expired. Please sign in again."))
        } else if (!error.closeQuietly && !error.userMessage.isNullOrBlank()) {
            _notices.tryEmit(DirectCallNotice.ToastMessage(error.userMessage))
        }
    }

    private fun hasRecordAudioPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    // ---------------------------------------------------------
    // Networking + Pure-JVM JSON Parsers
    // ---------------------------------------------------------

    internal sealed class StartCallOutcome {
        data class Success(val payload: StartCallPayload) : StartCallOutcome()
        data class AlreadyAccepted(val active: ActiveCallPayload) : StartCallOutcome()
        data class Failure(val error: CallErrorOutcome) : StartCallOutcome()
    }

    private sealed class CallTokenOutcome {
        data class Success(val payload: CallTokenPayload) : CallTokenOutcome()
        data class Failure(val error: CallErrorOutcome) : CallTokenOutcome()
    }

    internal fun resolveStartCallTimeoutFallback(
        calleeId: String,
        active: ActiveCallPayload?
    ): StartCallOutcome {
        if (active == null) {
            return StartCallOutcome.Failure(mapCallErrorCode("daily_token_failed"))
        }
        val matchesCallee = active.otherUserId.isBlank() || active.otherUserId == calleeId
        if (!matchesCallee) {
            return StartCallOutcome.Failure(mapCallErrorCode("already_in_call"))
        }
        return when (active.status.lowercase()) {
            "ringing" -> StartCallOutcome.Success(
                StartCallPayload(callId = active.callId, ringSeconds = DEFAULT_RING_SECONDS)
            )
            "accepted" -> StartCallOutcome.AlreadyAccepted(active)
            else -> StartCallOutcome.Failure(mapCallErrorCode("daily_token_failed"))
        }
    }

    private suspend fun requestStartCall(context: Context, calleeId: String): StartCallOutcome {
        return try {
            SupabaseSessionManager.ensureActiveSession(context)
            var bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: run {
                    com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                        "RPC",
                        "start-call failed (unauthenticated)"
                    )
                    return StartCallOutcome.Failure(mapCallErrorCode("unauthenticated"))
                }

            var resp = SupabaseClient.edgeApi.startCall(auth = bearer, body = StartCallRequest(callee_id = calleeId))
            if (resp.code() == 401) {
                SupabaseSessionManager.forceRefreshSession(context)
                bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                    ?: run {
                        com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                            "RPC",
                            "start-call failed (HTTP 401, error=unauthenticated)"
                        )
                        return StartCallOutcome.Failure(mapCallErrorCode("unauthenticated"))
                    }
                resp = SupabaseClient.edgeApi.startCall(auth = bearer, body = StartCallRequest(callee_id = calleeId))
            }

            if (resp.isSuccessful) {
                val raw = resp.body()?.string().orEmpty()
                val parsed = parseStartCallSuccess(raw)
                if (parsed != null) {
                    StartCallOutcome.Success(parsed)
                } else {
                    val code = ErrorMapper.extractJsonErrorCode(raw)
                    com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                        "RPC",
                        ErrorMapper.formatEdgeFailureBreadcrumb("start-call", resp.code(), raw)
                    )
                    StartCallOutcome.Failure(mapCallErrorCode(code ?: "daily_token_failed"))
                }
            } else {
                val errRaw = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
                com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                    "RPC",
                    ErrorMapper.formatEdgeFailureBreadcrumb("start-call", resp.code(), errRaw)
                )
                val code = ErrorMapper.extractJsonErrorCode(errRaw)
                    ?: if (resp.code() == 401) "unauthenticated" else "daily_token_failed"
                StartCallOutcome.Failure(mapCallErrorCode(code))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("start-call", throwable = e)
            Log.w(TAG, crumb)
            com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb("RPC", crumb)
            if (ErrorMapper.isTimeoutException(e)) {
                com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                    "RPC",
                    "start-call timed out; checking get_active_call"
                )
                val active = fetchActiveCallFromServer(context)
                val fallback = resolveStartCallTimeoutFallback(calleeId, active)
                if (fallback !is StartCallOutcome.Failure && active != null) {
                    com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                        "RPC",
                        "start-call recovered via get_active_call (status=${active.status})"
                    )
                } else {
                    com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                        "RPC",
                        "start-call timeout fallback found no matching active call"
                    )
                }
                return fallback
            }
            StartCallOutcome.Failure(mapCallErrorCode("daily_token_failed"))
        }
    }

    private suspend fun fetchCallToken(
        context: Context,
        callId: String,
        action: String,
        allowTimeoutRetry: Boolean = true
    ): CallTokenOutcome {
        return try {
            SupabaseSessionManager.ensureActiveSession(context)
            var bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: run {
                    com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                        "RPC",
                        "call-token failed (unauthenticated)"
                    )
                    return CallTokenOutcome.Failure(mapCallErrorCode("unauthenticated"))
                }

            var resp = SupabaseClient.edgeApi.callToken(auth = bearer, body = CallTokenRequest(call_id = callId, action = action))
            if (resp.code() == 401) {
                SupabaseSessionManager.forceRefreshSession(context)
                bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                    ?: run {
                        com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                            "RPC",
                            "call-token failed (HTTP 401, error=unauthenticated)"
                        )
                        return CallTokenOutcome.Failure(mapCallErrorCode("unauthenticated"))
                    }
                resp = SupabaseClient.edgeApi.callToken(auth = bearer, body = CallTokenRequest(call_id = callId, action = action))
            }

            if (resp.isSuccessful) {
                val raw = resp.body()?.string().orEmpty()
                val parsed = parseCallTokenPayload(raw)
                if (parsed != null) {
                    CallTokenOutcome.Success(parsed)
                } else {
                    val code = ErrorMapper.extractJsonErrorCode(raw)
                    com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                        "RPC",
                        ErrorMapper.formatEdgeFailureBreadcrumb("call-token", resp.code(), raw)
                    )
                    CallTokenOutcome.Failure(mapCallErrorCode(code ?: "daily_token_failed"))
                }
            } else {
                val errRaw = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
                com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                    "RPC",
                    ErrorMapper.formatEdgeFailureBreadcrumb("call-token", resp.code(), errRaw)
                )
                val code = ErrorMapper.extractJsonErrorCode(errRaw)
                    ?: if (resp.code() == 401) "unauthenticated" else "daily_token_failed"
                CallTokenOutcome.Failure(mapCallErrorCode(code))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("call-token", throwable = e)
            Log.w(TAG, crumb)
            com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb("RPC", crumb)
            if (allowTimeoutRetry && ErrorMapper.isTimeoutException(e)) {
                val active = fetchActiveCallFromServer(context)
                if (active != null && active.callId == callId && (active.status == "ringing" || active.status == "accepted")) {
                    com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                        "RPC",
                        "call-token timed out; retrying once after get_active_call (status=${active.status})"
                    )
                    return fetchCallToken(context, callId, action, allowTimeoutRetry = false)
                }
            }
            CallTokenOutcome.Failure(mapCallErrorCode("daily_token_failed"))
        }
    }

    private suspend fun fetchActiveCallFromServer(context: Context): ActiveCallPayload? {
        return try {
            SupabaseSessionManager.ensureActiveSession(context)
            var bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: return null
            var resp = SupabaseClient.api.getActiveCallRpc(auth = bearer)
            if (resp.code() == 401) {
                SupabaseSessionManager.forceRefreshSession(context)
                bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: return null
                resp = SupabaseClient.api.getActiveCallRpc(auth = bearer)
            }
            if (!resp.isSuccessful) {
                val errRaw = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
                com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                    "RPC",
                    ErrorMapper.formatEdgeFailureBreadcrumb("get_active_call", resp.code(), errRaw)
                )
                return null
            }
            val raw = resp.body()?.string().orEmpty()
            parseActiveCallPayload(raw)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("get_active_call", throwable = e)
            Log.w(TAG, crumb)
            com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb("RPC", crumb)
            null
        }
    }

    private suspend fun sendCallHeartbeat(context: Context, callId: String): String? {
        return try {
            val bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: return null
            var resp = SupabaseClient.api.callHeartbeatRpc(auth = bearer, body = CallIdRpcRequest(p_call_id = callId))
            if (resp.code() == 401) {
                SupabaseSessionManager.forceRefreshSession(context)
                val refreshed = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: return null
                resp = SupabaseClient.api.callHeartbeatRpc(auth = refreshed, body = CallIdRpcRequest(p_call_id = callId))
            }
            if (resp.isSuccessful) {
                parseRpcStatus(resp.body()?.string().orEmpty())
            } else {
                val errRaw = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
                com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                    "RPC",
                    ErrorMapper.formatEdgeFailureBreadcrumb("call_heartbeat", resp.code(), errRaw)
                )
                if (resp.code() in setOf(404, 410)) "ended" else null
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("call_heartbeat", throwable = e)
            Log.w(TAG, crumb)
            com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb("RPC", crumb)
            null
        }
    }

    private suspend fun callEndCallRpc(context: Context, callId: String) {
        try {
            val bearer = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: return
            var resp = SupabaseClient.api.endCallRpc(auth = bearer, body = CallIdRpcRequest(p_call_id = callId))
            if (resp.code() == 401) {
                SupabaseSessionManager.forceRefreshSession(context)
                val refreshed = SupabaseSessionManager.getAuthenticatedBearerToken(context) ?: return
                resp = SupabaseClient.api.endCallRpc(auth = refreshed, body = CallIdRpcRequest(p_call_id = callId))
            }
            if (!resp.isSuccessful) {
                val errRaw = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
                com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                    "RPC",
                    ErrorMapper.formatEdgeFailureBreadcrumb("end_call", resp.code(), errRaw)
                )
            } else {
                Log.d(TAG, "end_call completed with HTTP ${resp.code()}")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val crumb = ErrorMapper.formatEdgeFailureBreadcrumb("end_call", throwable = e)
            Log.w(TAG, crumb)
            com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb("RPC", crumb)
        }
    }

    internal fun parseStartCallSuccess(raw: String): StartCallPayload? {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || !trimmed.startsWith("{")) return null
        return try {
            val obj = JSONObject(trimmed)
            val callId = obj.optString("call_id").trim()
            if (callId.isBlank()) return null
            val ringSec = obj.optInt("ring_seconds", DEFAULT_RING_SECONDS).coerceIn(15, 90)
            StartCallPayload(callId = callId, ringSeconds = ringSec)
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseCallTokenPayload(raw: String): CallTokenPayload? {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || !trimmed.startsWith("{")) return null
        return try {
            val obj = JSONObject(trimmed)
            val callId = obj.optString("call_id").trim()
            val roomUrl = obj.optString("room_url").trim()
            val token = obj.optString("token").trim()
            if (callId.isBlank() || roomUrl.isBlank() || token.isBlank()) return null
            CallTokenPayload(
                provider = obj.optString("provider", "DAILY"),
                callId = callId,
                isCaller = obj.optBoolean("is_caller", false),
                otherUserId = obj.optString("other_user_id", ""),
                dailyRoomName = obj.optString("daily_room_name", ""),
                roomUrl = roomUrl,
                domain = obj.optString("domain", ""),
                token = token,
                heartbeatSeconds = obj.optInt("heartbeat_seconds", DEFAULT_HEARTBEAT_SECONDS).coerceIn(10, 60)
            )
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseActiveCallPayload(raw: String): ActiveCallPayload? {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || trimmed == "null" || !trimmed.startsWith("{")) return null
        return try {
            val obj = JSONObject(trimmed)
            val callId = obj.optString("call_id").trim()
            val status = obj.optString("status").trim().lowercase()
            if (callId.isBlank() || status.isBlank()) return null
            ActiveCallPayload(
                callId = callId,
                status = status,
                isCaller = obj.optBoolean("is_caller", false),
                createdAt = obj.optString("created_at").takeIf { it.isNotBlank() && it != "null" },
                answeredAt = obj.optString("answered_at").takeIf { it.isNotBlank() && it != "null" },
                otherUserId = obj.optString("other_user_id", ""),
                otherName = obj.optString("other_name", "").ifBlank { "User" },
                otherAvatarUrl = obj.optString("other_avatar_url").takeIf { it.isNotBlank() && it != "null" },
                otherCountryCode = obj.optString("other_country_code").takeIf { it.isNotBlank() && it != "null" }
            )
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseRpcStatus(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || trimmed == "null") return null
        return try {
            when {
                trimmed.startsWith("{") -> JSONObject(trimmed).optString("status").trim().lowercase().ifBlank { null }
                else -> trimmed.trim('"').lowercase().ifBlank { null }
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun extractErrorCode(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || !trimmed.startsWith("{")) return null
        return try {
            JSONObject(trimmed).optString("error").trim().ifBlank { null }
        } catch (_: Exception) {
            null
        }
    }

    internal fun mapCallErrorCode(code: String?): CallErrorOutcome {
        return when (code?.trim()?.lowercase()) {
            "calls_disabled" -> CallErrorOutcome(
                userMessage = null,
                hideFeature = true,
                closeQuietly = true
            )
            "no_conversation" -> CallErrorOutcome(
                userMessage = "You can only call people you chat with"
            )
            "user_unavailable" -> CallErrorOutcome(
                userMessage = "This person can't be called right now"
            )
            "user_restricted" -> CallErrorOutcome(
                userMessage = "Calls are not available for your account"
            )
            "already_in_call" -> CallErrorOutcome(
                userMessage = "You're already in a call"
            )
            "callee_busy" -> CallErrorOutcome(
                userMessage = "They're on another call"
            )
            "rate_limited" -> CallErrorOutcome(
                userMessage = "Too many calls, try again in a few minutes"
            )
            "daily_quota_reached" -> CallErrorOutcome(
                userMessage = "Calls are resting for now, try later"
            )
            "call_ended" -> CallErrorOutcome(
                userMessage = null,
                closeQuietly = true
            )
            "call_not_found" -> CallErrorOutcome(
                userMessage = "Call is no longer available"
            )
            "unauthenticated" -> CallErrorOutcome(
                userMessage = "Session expired. Please sign in again.",
                requiresReauth = true
            )
            "daily_not_configured", "daily_room_setup_failed", "daily_token_failed" -> CallErrorOutcome(
                userMessage = "Couldn't connect. Try again"
            )
            else -> CallErrorOutcome(
                userMessage = "Couldn't connect. Try again"
            )
        }
    }
}
