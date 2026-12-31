package com.example.voice.cf

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.AudioDeviceModule
import org.webrtc.audio.JavaAudioDeviceModule
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class CfSfuPhase {
    IDLE,
    CONNECTING,
    CONNECTED,
    LEAVING,
    ERROR
}

data class CfSfuDebugEvent(
    val id: Long,
    val timestamp: String,
    val message: String,
    val isError: Boolean
)

data class CfSfuDebugState(
    val phase: CfSfuPhase = CfSfuPhase.IDLE,
    val roomId: String = "",
    val sessionIdPreview: String = "",
    val iceState: String = "NEW",
    val pcState: String = "NEW",
    val isPublishing: Boolean = false,
    val isMicMuted: Boolean = false,
    val activeMids: List<String> = emptyList(),
    val remotePublisherCount: Int = 0,
    val subscribedPublisherCount: Int = 0,
    val lastStep: String = "Idle",
    val lastError: String? = null,
    val events: List<CfSfuDebugEvent> = emptyList()
)

/**
 * Isolated debug-only Cloudflare SFU WebRTC voice session.
 * All negotiation steps (connect, publish, subscribe/renegotiate, leave) are serialized via [negotiationMutex].
 * Completely separate from AgoraVoiceEngine, RoomVoiceSession, login, and chat.
 */
object CfSfuDebugSession {
    private const val STUN_URL = "stun:stun.cloudflare.com:3478"
    private const val MAX_EVENTS = 20

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val negotiationMutex = Mutex()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _state = MutableStateFlow(CfSfuDebugState())
    val state: StateFlow<CfSfuDebugState> = _state.asStateFlow()

    @Volatile
    private var eventSeq = 0L

    @Volatile
    private var factoryInitialized = false

    @Volatile
    private var peerConnectionFactory: PeerConnectionFactory? = null

    @Volatile
    private var audioDeviceModule: AudioDeviceModule? = null

    @Volatile
    private var peerConnection: PeerConnection? = null

    @Volatile
    private var localAudioSource: AudioSource? = null

    @Volatile
    private var localAudioTrack: AudioTrack? = null

    @Volatile
    private var publishTransceiver: RtpTransceiver? = null

    @Volatile
    private var realtimeWatcher: CfSfuRealtimeWatcher? = null

    @Volatile
    private var currentRoomId: String? = null

    @Volatile
    private var currentSessionId: String? = null

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var previousAudioMode: Int? = null

    private val trackedMids = LinkedHashSet<String>()
    private val latestRemotePublishers = LinkedHashSet<String>()
    private val subscribedPublishers = LinkedHashSet<String>()

    fun connect(context: Context, rawRoomId: String) {
        val appContext = context.applicationContext
        val roomId = rawRoomId.trim()
        CfSfuDebugConfig.ensureLoaded(appContext)
        if (!CfSfuDebugConfig.isEnabled.value) {
            recordEvent("Blocked: enable Cloudflare SFU debug switch first", isError = true)
            return
        }
        if (roomId.isBlank()) {
            recordEvent("Blocked: room_id is empty", isError = true)
            return
        }
        CfSfuDebugConfig.setLastRoomId(appContext, roomId)
        appContextRef = appContext

        scope.launch {
            negotiationMutex.withLock {
                try {
                    if (peerConnection != null) {
                        recordEvent("Closing previous SFU session before reconnect", isError = false)
                        leaveInternal(appContext)
                    }

                    _state.update {
                        it.copy(
                            phase = CfSfuPhase.CONNECTING,
                            roomId = roomId,
                            sessionIdPreview = "",
                            lastStep = "Creating PeerConnection",
                            lastError = null,
                            isPublishing = false,
                            isMicMuted = false,
                            activeMids = emptyList(),
                            remotePublisherCount = 0,
                            subscribedPublisherCount = 0
                        )
                    }

                    // 1. PeerConnection with STUN stun:stun.cloudflare.com:3478
                    val factory = ensureFactory(appContext)
                    val pc = createPeerConnection(factory)
                        ?: throw IllegalStateException("PeerConnectionFactory returned null PeerConnection")
                    peerConnection = pc
                    currentRoomId = roomId
                    trackedMids.clear()
                    latestRemotePublishers.clear()
                    subscribedPublishers.clear()
                    recordEvent("PeerConnection created (STUN cloudflare:3478)", isError = false)

                    // 2. new_session -> session_id
                    updateStep("POST new_session")
                    when (val res = CfSfuApiClient.newSession(appContext, roomId)) {
                        is CfSfuApiResult.Failure -> {
                            throw IllegalStateException("new_session failed (${res.code}): ${res.message}", res.cause)
                        }
                        is CfSfuApiResult.Success -> {
                            val sessionId = res.data
                            currentSessionId = sessionId
                            _state.update {
                                it.copy(
                                    phase = CfSfuPhase.CONNECTED,
                                    sessionIdPreview = maskSessionId(sessionId),
                                    lastStep = "Session ready",
                                    lastError = null
                                )
                            }
                            recordEvent("new_session OK (${maskSessionId(sessionId)})", isError = false)
                        }
                    }

                    // 4. Start realtime watcher for room_sfu_sessions
                    startRealtimeWatcherLocked(appContext, roomId)
                } catch (e: Exception) {
                    val msg = e.message ?: e.javaClass.simpleName
                    recordEvent("Connect failed: $msg", isError = true)
                    _state.update {
                        it.copy(
                            phase = CfSfuPhase.ERROR,
                            lastStep = "Connect failed",
                            lastError = msg
                        )
                    }
                    safeDisposePeerConnection()
                }
            }
        }
    }

    /**
     * Step 3: Speak — add sendonly audio transceiver, createOffer, setLocalDescription,
     * POST publish { sessionDescription, mid }, set returned sessionDescription as remote.
     */
    fun publishMic(context: Context) {
        val appContext = context.applicationContext
        val hasMicPermission = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMicPermission) {
            recordEvent("publish blocked: RECORD_AUDIO not granted", isError = true)
            _state.update { it.copy(lastError = "Microphone permission required") }
            return
        }

        scope.launch {
            negotiationMutex.withLock {
                try {
                    val pc = peerConnection
                        ?: throw IllegalStateException("Not connected (PeerConnection missing)")
                    val roomId = currentRoomId
                        ?: throw IllegalStateException("Not connected (room_id missing)")
                    val sessionId = currentSessionId
                        ?: throw IllegalStateException("Not connected (session_id missing)")
                    val factory = peerConnectionFactory
                        ?: throw IllegalStateException("PeerConnectionFactory unavailable")

                    if (publishTransceiver != null && localAudioTrack != null) {
                        localAudioTrack?.setEnabled(true)
                        _state.update { it.copy(isPublishing = true, isMicMuted = false, lastStep = "Mic unmuted") }
                        recordEvent("Mic already published — unmuted", isError = false)
                        return@withLock
                    }

                    enterCommunicationAudioMode(appContext)
                    updateStep("Adding sendonly audio transceiver")

                    val constraints = MediaConstraints().apply {
                        mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                        mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                        mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                    }
                    val audioSource = factory.createAudioSource(constraints)
                    val trackId = "cf-mic-${UUID.randomUUID().toString().take(8)}"
                    val audioTrack = factory.createAudioTrack(trackId, audioSource).apply {
                        setEnabled(true)
                    }
                    localAudioSource = audioSource
                    localAudioTrack = audioTrack

                    val transceiverInit = RtpTransceiver.RtpTransceiverInit(
                        RtpTransceiver.RtpTransceiverDirection.SEND_ONLY
                    )
                    val transceiver = pc.addTransceiver(audioTrack, transceiverInit)
                        ?: throw IllegalStateException("addTransceiver returned null")
                    publishTransceiver = transceiver

                    updateStep("createOffer")
                    val offer = pc.awaitCreateOffer(MediaConstraints())

                    updateStep("setLocalDescription (offer)")
                    pc.awaitSetLocalDescription(offer)

                    val mid = transceiver.mid?.takeIf { it.isNotBlank() }
                        ?: extractFirstAudioMid(offer.description)
                        ?: throw IllegalStateException("Unable to determine transceiver mid after setLocalDescription")

                    updateStep("POST publish (mid=$mid)")
                    val publishRes = CfSfuApiClient.publish(
                        context = appContext,
                        roomId = roomId,
                        sessionId = sessionId,
                        description = CfSfuSessionDescription(
                            type = offer.type.canonicalForm(),
                            sdp = offer.description
                        ),
                        mid = mid
                    )
                    when (publishRes) {
                        is CfSfuApiResult.Failure -> {
                            throw IllegalStateException("publish failed (${publishRes.code}): ${publishRes.message}", publishRes.cause)
                        }
                        is CfSfuApiResult.Success -> {
                            val remote = publishRes.data
                            updateStep("setRemoteDescription (${remote.type})")
                            val remoteType = SessionDescription.Type.fromCanonicalForm(remote.type.lowercase(Locale.US))
                                ?: SessionDescription.Type.ANSWER
                            pc.awaitSetRemoteDescription(SessionDescription(remoteType, remote.sdp))
                            trackedMids.add(mid)
                            _state.update {
                                it.copy(
                                    isPublishing = true,
                                    isMicMuted = false,
                                    activeMids = trackedMids.toList(),
                                    lastStep = "Publishing audio (mid=$mid)",
                                    lastError = null
                                )
                            }
                            recordEvent("publish OK (mid=$mid)", isError = false)
                        }
                    }
                } catch (e: Exception) {
                    val msg = e.message ?: e.javaClass.simpleName
                    recordEvent("Publish failed: $msg", isError = true)
                    _state.update {
                        it.copy(
                            lastStep = "Publish failed",
                            lastError = msg
                        )
                    }
                }
            }
        }
    }

    fun toggleMicMute() {
        val track = localAudioTrack ?: run {
            recordEvent("No local audio track to mute/unmute", isError = false)
            return
        }
        val nextMuted = !_state.value.isMicMuted
        try {
            track.setEnabled(!nextMuted)
            _state.update {
                it.copy(
                    isMicMuted = nextMuted,
                    lastStep = if (nextMuted) "Mic muted" else "Mic unmuted"
                )
            }
            recordEvent(if (nextMuted) "Local mic muted" else "Local mic unmuted", isError = false)
        } catch (e: Exception) {
            recordEvent("Mute toggle error: ${e.message ?: e.javaClass.simpleName}", isError = true)
        }
    }

    /**
     * Manually triggers a fresh REST snapshot + serialized subscribe negotiation.
     */
    fun syncSubscriptions(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            negotiationMutex.withLock {
                val roomId = currentRoomId ?: run {
                    recordEvent("Sync skipped: not connected", isError = false)
                    return@withLock
                }
                when (val snapshot = CfSfuApiClient.fetchActivePublishers(appContext, roomId)) {
                    is CfSfuApiResult.Failure -> {
                        recordEvent("Sync REST failed (${snapshot.code}): ${snapshot.message}", isError = true)
                        _state.update { it.copy(lastError = snapshot.message) }
                    }
                    is CfSfuApiResult.Success -> {
                        val selfId = currentSessionId
                        val remoteIds = snapshot.data
                            .filter { !it.trackName.isNullOrBlank() && it.sessionId != selfId }
                            .map { it.sessionId }
                            .toSet()
                        latestRemotePublishers.clear()
                        latestRemotePublishers.addAll(remoteIds)
                        _state.update { it.copy(remotePublisherCount = remoteIds.size) }
                        subscribeInternal(appContext, remoteIds, force = true)
                    }
                }
            }
        }
    }

    /**
     * Step 5: POST leave { mids } on exit and release all WebRTC resources cleanly.
     */
    fun leave(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            negotiationMutex.withLock {
                leaveInternal(appContext)
            }
        }
    }

    private fun startRealtimeWatcherLocked(appContext: Context, roomId: String) {
        realtimeWatcher?.stop()
        val watcher = CfSfuRealtimeWatcher(
            context = appContext,
            roomId = roomId,
            selfSessionIdProvider = { currentSessionId },
            onPublishersChanged = { publisherIds ->
                scope.launch {
                    negotiationMutex.withLock {
                        latestRemotePublishers.clear()
                        latestRemotePublishers.addAll(publisherIds)
                        _state.update { it.copy(remotePublisherCount = publisherIds.size) }
                        subscribeInternal(appContext, publisherIds, force = false)
                    }
                }
            },
            onStatusEvent = { msg, isError ->
                recordEvent(msg, isError)
            }
        )
        realtimeWatcher = watcher
        watcher.start()
    }

    /**
     * Step 4: Listen — POST subscribe { publisher_session_ids }.
     * If reply has requiresImmediateRenegotiation, set its offer as remote,
     * createAnswer, setLocalDescription, and POST renegotiate { sessionDescription }.
     * Caller MUST hold [negotiationMutex].
     */
    private suspend fun subscribeInternal(
        appContext: Context,
        desiredPublisherIds: Set<String>,
        force: Boolean
    ) {
        val pc = peerConnection ?: return
        val roomId = currentRoomId ?: return
        val sessionId = currentSessionId ?: return

        val filtered = desiredPublisherIds.filter { it.isNotBlank() && it != sessionId }.toSet()
        if (filtered.isEmpty()) {
            subscribedPublishers.clear()
            _state.update { it.copy(subscribedPublisherCount = 0) }
            if (force) {
                recordEvent("No remote publishers with track_name to subscribe", isError = false)
            }
            return
        }

        if (!force && filtered == subscribedPublishers) {
            return
        }

        try {
            updateStep("POST subscribe (${filtered.size} publisher(s))")
            when (val subRes = CfSfuApiClient.subscribe(appContext, roomId, sessionId, filtered.toList())) {
                is CfSfuApiResult.Failure -> {
                    throw IllegalStateException("subscribe failed (${subRes.code}): ${subRes.message}", subRes.cause)
                }
                is CfSfuApiResult.Success -> {
                    val result = subRes.data
                    if (result.mids.isNotEmpty()) {
                        trackedMids.addAll(result.mids)
                    }

                    if (result.requiresImmediateRenegotiation) {
                        val offerDesc = result.sessionDescription
                            ?: throw IllegalStateException("requiresImmediateRenegotiation=true but offer SDP missing")

                        updateStep("setRemoteDescription (reneg offer)")
                        val offerType = SessionDescription.Type.fromCanonicalForm(offerDesc.type.lowercase(Locale.US))
                            ?: SessionDescription.Type.OFFER
                        pc.awaitSetRemoteDescription(SessionDescription(offerType, offerDesc.sdp))

                        updateStep("createAnswer")
                        val answer = pc.awaitCreateAnswer(MediaConstraints())

                        updateStep("setLocalDescription (answer)")
                        pc.awaitSetLocalDescription(answer)

                        updateStep("POST renegotiate")
                        when (
                            val renegRes = CfSfuApiClient.renegotiate(
                                context = appContext,
                                roomId = roomId,
                                sessionId = sessionId,
                                description = CfSfuSessionDescription(
                                    type = answer.type.canonicalForm(),
                                    sdp = answer.description
                                )
                            )
                        ) {
                            is CfSfuApiResult.Failure -> {
                                throw IllegalStateException(
                                    "renegotiate failed (${renegRes.code}): ${renegRes.message}",
                                    renegRes.cause
                                )
                            }
                            is CfSfuApiResult.Success -> {
                                recordEvent("renegotiate OK", isError = false)
                            }
                        }
                    }

                    subscribedPublishers.clear()
                    subscribedPublishers.addAll(filtered)
                    _state.update {
                        it.copy(
                            activeMids = trackedMids.toList(),
                            subscribedPublisherCount = subscribedPublishers.size,
                            lastStep = "Subscribed (${subscribedPublishers.size})",
                            lastError = null
                        )
                    }
                    recordEvent(
                        "subscribe OK (${subscribedPublishers.size} pub, reneg=${result.requiresImmediateRenegotiation})",
                        isError = false
                    )
                }
            }
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            recordEvent("Subscribe failed: $msg", isError = true)
            _state.update {
                it.copy(
                    lastStep = "Subscribe failed",
                    lastError = msg
                )
            }
        }
    }

    private suspend fun leaveInternal(appContext: Context) {
        _state.update { it.copy(phase = CfSfuPhase.LEAVING, lastStep = "Leaving SFU session") }

        try {
            realtimeWatcher?.stop()
        } catch (_: Exception) {
        }
        realtimeWatcher = null

        val roomId = currentRoomId
        val sessionId = currentSessionId
        val midsSnapshot = trackedMids.toList()

        if (!roomId.isNullOrBlank() && !sessionId.isNullOrBlank()) {
            val leaveRes = withTimeoutOrNull(8_000L) {
                CfSfuApiClient.leave(appContext, roomId, sessionId, midsSnapshot)
            }
            when (leaveRes) {
                is CfSfuApiResult.Success -> recordEvent("leave OK (mids=${midsSnapshot.size})", isError = false)
                is CfSfuApiResult.Failure -> recordEvent("leave HTTP ${leaveRes.code}: ${leaveRes.message}", isError = true)
                null -> recordEvent("leave timed out (local cleanup completed)", isError = true)
            }
        }

        safeDisposePeerConnection()
        restoreAudioMode(appContext)

        currentRoomId = null
        currentSessionId = null
        trackedMids.clear()
        latestRemotePublishers.clear()
        subscribedPublishers.clear()

        _state.update {
            it.copy(
                phase = CfSfuPhase.IDLE,
                sessionIdPreview = "",
                iceState = "CLOSED",
                pcState = "CLOSED",
                isPublishing = false,
                isMicMuted = false,
                activeMids = emptyList(),
                remotePublisherCount = 0,
                subscribedPublisherCount = 0,
                lastStep = "Left SFU session"
            )
        }
    }

    private fun ensureFactory(appContext: Context): PeerConnectionFactory {
        peerConnectionFactory?.let { return it }
        if (!factoryInitialized) {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(appContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
            )
            factoryInitialized = true
        }
        val adm = JavaAudioDeviceModule.builder(appContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()
        audioDeviceModule = adm

        val factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .createPeerConnectionFactory()
        peerConnectionFactory = factory
        return factory
    }

    private fun createPeerConnection(factory: PeerConnectionFactory): PeerConnection? {
        val iceServers = listOf(
            PeerConnection.IceServer.builder(STUN_URL).createIceServer()
        )
        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
        }
        return factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {
                // Keep event log concise
            }

            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                val label = newState?.name ?: "UNKNOWN"
                _state.update { it.copy(iceState = label) }
                recordEvent("ICE -> $label", isError = newState == PeerConnection.IceConnectionState.FAILED)
            }

            override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                val label = newState?.name ?: "UNKNOWN"
                _state.update { it.copy(pcState = label) }
                recordEvent("PC -> $label", isError = newState == PeerConnection.PeerConnectionState.FAILED)
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidate(candidate: IceCandidate?) {}
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(dataChannel: DataChannel?) {}
            override fun onRenegotiationNeeded() {}

            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val kind = receiver?.track()?.kind() ?: "track"
                recordEvent("Remote track added ($kind)", isError = false)
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val mid = transceiver?.mid.orEmpty()
                if (mid.isNotBlank()) {
                    trackedMids.add(mid)
                    _state.update { it.copy(activeMids = trackedMids.toList()) }
                }
                val kind = transceiver?.receiver?.track()?.kind() ?: "media"
                recordEvent("Remote onTrack ($kind mid=$mid)", isError = false)
            }
        })
    }

    private fun safeDisposePeerConnection() {
        publishTransceiver = null
        try {
            localAudioTrack?.dispose()
        } catch (_: Exception) {
        }
        localAudioTrack = null
        try {
            localAudioSource?.dispose()
        } catch (_: Exception) {
        }
        localAudioSource = null
        try {
            peerConnection?.close()
        } catch (_: Exception) {
        }
        try {
            peerConnection?.dispose()
        } catch (_: Exception) {
        }
        peerConnection = null
    }

    private fun enterCommunicationAudioMode(context: Context) {
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (previousAudioMode == null) {
                previousAudioMode = audioManager.mode
            }
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = true
        } catch (_: Exception) {
        }
    }

    private fun restoreAudioMode(context: Context) {
        try {
            val prev = previousAudioMode ?: return
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            audioManager.mode = prev
            previousAudioMode = null
        } catch (_: Exception) {
        }
    }

    private fun updateStep(step: String) {
        _state.update { it.copy(lastStep = step) }
    }

    private fun recordEvent(message: String, isError: Boolean) {
        val ts = synchronized(timeFormat) { timeFormat.format(Date()) }
        val entry = CfSfuDebugEvent(
            id = ++eventSeq,
            timestamp = ts,
            message = message.take(180),
            isError = isError
        )
        _state.update { current ->
            val updated = (listOf(entry) + current.events).take(MAX_EVENTS)
            current.copy(events = updated)
        }
    }

    private fun maskSessionId(sessionId: String): String {
        return if (sessionId.length <= 10) sessionId else "${sessionId.take(6)}…${sessionId.takeLast(4)}"
    }

    private fun extractFirstAudioMid(sdp: String): String? {
        var inAudioSection = false
        for (rawLine in sdp.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith("m=")) {
                inAudioSection = line.startsWith("m=audio")
            } else if (inAudioSection && line.startsWith("a=mid:")) {
                val mid = line.removePrefix("a=mid:").trim()
                if (mid.isNotBlank()) return mid
            }
        }
        return null
    }

    private suspend fun PeerConnection.awaitCreateOffer(
        constraints: MediaConstraints
    ): SessionDescription = suspendCancellableCoroutine { cont ->
        createOffer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc != null && cont.isActive) {
                    cont.resume(desc)
                } else if (cont.isActive) {
                    cont.resumeWithException(IllegalStateException("createOffer returned null SDP"))
                }
            }

            override fun onSetSuccess() {}

            override fun onCreateFailure(error: String?) {
                if (cont.isActive) {
                    cont.resumeWithException(IllegalStateException("createOffer failed: ${error ?: "unknown"}"))
                }
            }

            override fun onSetFailure(error: String?) {}
        }, constraints)
    }

    private suspend fun PeerConnection.awaitCreateAnswer(
        constraints: MediaConstraints
    ): SessionDescription = suspendCancellableCoroutine { cont ->
        createAnswer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc != null && cont.isActive) {
                    cont.resume(desc)
                } else if (cont.isActive) {
                    cont.resumeWithException(IllegalStateException("createAnswer returned null SDP"))
                }
            }

            override fun onSetSuccess() {}

            override fun onCreateFailure(error: String?) {
                if (cont.isActive) {
                    cont.resumeWithException(IllegalStateException("createAnswer failed: ${error ?: "unknown"}"))
                }
            }

            override fun onSetFailure(error: String?) {}
        }, constraints)
    }

    private suspend fun PeerConnection.awaitSetLocalDescription(
        sdp: SessionDescription
    ): Unit = suspendCancellableCoroutine { cont ->
        setLocalDescription(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {}

            override fun onSetSuccess() {
                if (cont.isActive) cont.resume(Unit)
            }

            override fun onCreateFailure(error: String?) {}

            override fun onSetFailure(error: String?) {
                if (cont.isActive) {
                    cont.resumeWithException(IllegalStateException("setLocalDescription failed: ${error ?: "unknown"}"))
                }
            }
        }, sdp)
    }

    private suspend fun PeerConnection.awaitSetRemoteDescription(
        sdp: SessionDescription
    ): Unit = suspendCancellableCoroutine { cont ->
        setRemoteDescription(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {}

            override fun onSetSuccess() {
                if (cont.isActive) cont.resume(Unit)
            }

            override fun onCreateFailure(error: String?) {}

            override fun onSetFailure(error: String?) {
                if (cont.isActive) {
                    cont.resumeWithException(IllegalStateException("setRemoteDescription failed: ${error ?: "unknown"}"))
                }
            }
        }, sdp)
    }
}
