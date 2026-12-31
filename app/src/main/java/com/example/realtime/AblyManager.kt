package com.example.realtime

import android.content.Context
import android.os.Looper
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.AppFlagsRepository
import com.example.BuildConfig
import com.example.ChatPreferencesManager
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.repository.BlockRepository
import com.example.repository.UserBlockedException
import io.ably.lib.realtime.AblyRealtime
import io.ably.lib.realtime.Channel
import io.ably.lib.realtime.ChannelState
import io.ably.lib.realtime.ChannelStateListener
import io.ably.lib.realtime.CompletionListener
import io.ably.lib.realtime.ConnectionState
import io.ably.lib.realtime.ConnectionStateListener
import io.ably.lib.rest.Auth
import io.ably.lib.types.AblyException
import io.ably.lib.types.ClientOptions
import io.ably.lib.types.ErrorInfo
import io.ably.lib.types.Message
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Stage 1+ Ably real-time layer for 1:1 E2EE DM chat (`chat_ably_enabled` gated).
 *
 * Security & privacy invariants:
 * - Never sets `clientId` in [ClientOptions] (comes strictly from the server-signed Ably JWT).
 * - Uses `message.clientId` as the authoritative sender on incoming events.
 * - Drops incoming events from locally blocked peers and refuses publishing to them.
 * - Never logs Ably JWT tokens, Supabase Bearer tokens, keys, ciphertext, or plaintext message bodies.
 * - Strictly no-op (zero Ably SDK client creation/connection) when `AppFlagsRepository.flags.value.chatAblyEnabled` is `false`.
 */
object AblyManager : DefaultLifecycleObserver {
    private const val TAG = "AblyManager"
    private const val FT_TAG = "FT_ABLY"
    internal const val TYPING_SEND_DEBOUNCE_MS = 2_500L
    internal const val TYPING_DISPLAY_TTL_MS = 4_000L
    private const val PUBLISH_TIMEOUT_MS = 8_000L
    private const val AUTH_REFRESH_COOLDOWN_MS = 8_000L

    interface IncomingMessageHandler {
        suspend fun onAblyMessageReceived(
            context: Context,
            senderId: String,
            cid: String,
            ciphertext: String,
            nonce: String,
            messageType: String,
            timestampMs: Long
        )

        suspend fun onAblyAckReceived(
            cid: String,
            senderId: String
        )

        suspend fun onAblyReadReceived(
            senderId: String,
            upToCid: String,
            cids: List<String>
        )
    }

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + com.example.util.networkOnlyExceptionHandler(TAG)
    )
    private val clientMutex = Mutex()
    private val authorizeMutex = Mutex()

    // Dedicated OkHttpClient with NO HttpLoggingInterceptor so tokens never appear in logcat.
    private val tokenHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var isAppInForeground = false

    @Volatile
    private var incomingHandler: IncomingMessageHandler? = null

    @Volatile
    private var ablyClient: AblyRealtime? = null

    @Volatile
    private var activeUserId: String? = null

    @Volatile
    private var loggedOwnUidOnce: String? = null

    @Volatile
    private var subscribedChannel: Channel? = null

    @Volatile
    private var subscribedChannelName: String? = null

    @Volatile
    private var pendingAuthReason: String? = null

    @Volatile
    private var lastAuthRefreshAtMs: Long = 0L

    private val hasFetchedInitialToken = AtomicBoolean(false)

    private var flagsObserverJob: Job? = null
    private val lastTypingSentAtMs = ConcurrentHashMap<String, Long>()
    private val typingExpiryJobs = ConcurrentHashMap<String, Job>()
    private val pendingReadsByPeer = ConcurrentHashMap<String, AblyProtocolHelper.ParsedReadPayload>()

    private val _typingPeers = MutableStateFlow<Map<String, Long>>(emptyMap())
    val typingPeers: StateFlow<Map<String, Long>> = _typingPeers.asStateFlow()

    private val _connectionState = MutableStateFlow(ConnectionState.initialized)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val channelMessageListener = Channel.MessageListener { message ->
        handleIncomingChannelMessage(message)
    }

    private val channelStateListener = ChannelStateListener { stateChange ->
        val chName = subscribedChannelName ?: "inbox:unknown"
        val code = stateChange.reason?.code ?: 0
        val msg = stateChange.reason?.message.orEmpty()
        Log.i(FT_TAG, "channelState channel=$chName prev=${stateChange.previous} curr=${stateChange.current} reasonCode=$code reasonMsg=$msg")
        if (BuildConfig.DEBUG) {
            AblyDiagnosticsStore.recordChannelState(
                channelName = chName,
                attachState = stateChange.current.name,
                errorCode = stateChange.reason?.code,
                errorMessage = stateChange.reason?.message
            )
        }
        if (stateChange.current == ChannelState.failed && (code == 40160 || code == 40140 || code == 40142)) {
            refreshAuthorization("retry")
        }
    }

    private val connectionListener = ConnectionStateListener { stateChange ->
        _connectionState.value = stateChange.current
        val errCode = stateChange.reason?.code ?: 0
        val errStatus = stateChange.reason?.statusCode ?: 0
        val errMsg = stateChange.reason?.message.orEmpty()
        if (BuildConfig.DEBUG) {
            AblyDiagnosticsStore.recordConnectionState(
                state = stateChange.current.name,
                errorCode = stateChange.reason?.code,
                errorMessage = stateChange.reason?.message
            )
        }
        Log.i(
            FT_TAG,
            "connState prev=${stateChange.previous} curr=${stateChange.current} reasonCode=$errCode status=$errStatus reasonMsg=$errMsg"
        )
        if (errCode == 40102) {
            Log.e(FT_TAG, "Ably 40102 clientId conflict detected — verify ClientOptions.clientId is NOT set")
        }
        if (stateChange.current == ConnectionState.connected) {
            val ctx = appContext
            if (ctx != null) {
                scope.launch {
                    ensureConnected(ctx)
                    flushPendingReads(ctx)
                }
            }
        } else if ((errStatus == 401 || errCode == 40140 || errCode == 40142 || errCode == 40143) && errCode != 40102) {
            val now = System.currentTimeMillis()
            if (now - lastAuthRefreshAtMs >= AUTH_REFRESH_COOLDOWN_MS) {
                refreshAuthorization("retry")
            }
        }
    }

    fun registerIncomingHandler(handler: IncomingMessageHandler) {
        incomingHandler = handler
    }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            initialized = true
        }

        val attachLifecycle = Runnable {
            runCatching {
                val lifecycle = ProcessLifecycleOwner.get().lifecycle
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    isAppInForeground = true
                }
                lifecycle.addObserver(this@AblyManager)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            attachLifecycle.run()
        } else {
            scope.launch(Dispatchers.Main.immediate) {
                attachLifecycle.run()
            }
        }

        flagsObserverJob?.cancel()
        flagsObserverJob = scope.launch {
            AppFlagsRepository.flags.collect { flags ->
                if (flags.chatAblyEnabled) {
                    if (isForegroundActive()) {
                        ensureConnected(appCtx)
                    }
                } else {
                    shutdownClient()
                }
            }
        }
    }

    private fun isForegroundActive(): Boolean {
        if (isAppInForeground) return true
        val started = runCatching {
            ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }.getOrDefault(false)
        if (started) {
            isAppInForeground = true
        }
        return isAppInForeground
    }

    private fun logOwnUidOnceIfNeeded(uid: String) {
        val normalized = AblyProtocolHelper.normalizeUid(uid)
        if (normalized.isBlank()) return
        if (loggedOwnUidOnce != normalized) {
            loggedOwnUidOnce = normalized
            Log.i(FT_TAG, "myUid=$normalized inbox=${AblyProtocolHelper.formatInboxChannel(normalized)}")
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        isAppInForeground = true
        val ctx = appContext ?: return
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return
        scope.launch {
            ensureConnected(ctx)
            flushPendingReads(ctx)
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        isAppInForeground = false
        clearAllTyping()
        scope.launch {
            disconnectOnBackground()
        }
    }

    fun onSessionReady(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        SupabaseSessionManager.getUserId(ctx)?.let(::logOwnUidOnceIfNeeded)
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return
        if (!isForegroundActive()) return
        scope.launch {
            ensureConnected(ctx)
            flushPendingReads(ctx)
        }
    }

    fun resetForLogout() {
        lastTypingSentAtMs.clear()
        pendingReadsByPeer.clear()
        loggedOwnUidOnce = null
        hasFetchedInitialToken.set(false)
        pendingAuthReason = null
        clearAllTyping()
        if (BuildConfig.DEBUG) {
            AblyDiagnosticsStore.reset()
        }
        scope.launch {
            shutdownClient()
        }
    }

    fun clearTypingForPeer(peerUserId: String) {
        val key = AblyProtocolHelper.normalizeUid(peerUserId)
        if (key.isBlank()) return
        typingExpiryJobs.remove(key)?.cancel()
        _typingPeers.update { it - key }
    }

    private fun clearAllTyping() {
        typingExpiryJobs.values.forEach { it.cancel() }
        typingExpiryJobs.clear()
        _typingPeers.value = emptyMap()
    }

    internal suspend fun ensureConnected(context: Context): Boolean {
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) {
            shutdownClient()
            return false
        }
        if (!isForegroundActive()) {
            return false
        }
        val uid = AblyProtocolHelper.normalizeUid(SupabaseSessionManager.getUserId(context))
            .takeIf { it.isNotBlank() } ?: return false
        logOwnUidOnceIfNeeded(uid)

        return clientMutex.withLock {
            if (!AppFlagsRepository.flags.value.chatAblyEnabled || !isForegroundActive()) {
                return@withLock false
            }
            val currentUid = AblyProtocolHelper.normalizeUid(SupabaseSessionManager.getUserId(context))
                .takeIf { it.isNotBlank() } ?: return@withLock false

            if (ablyClient != null && activeUserId != currentUid) {
                destroyClientLocked()
            }

            val client = ablyClient ?: createClientLocked(context, currentUid)
            activeUserId = currentUid
            when (client.connection.state) {
                ConnectionState.initialized,
                ConnectionState.disconnected,
                ConnectionState.closed,
                ConnectionState.suspended,
                ConnectionState.failed -> {
                    if (!hasFetchedInitialToken.get()) {
                        pendingAuthReason = "first_connect"
                    }
                    runCatching { client.connect() }
                }
                else -> Unit
            }
            subscribeInboxLocked(client, currentUid)
            true
        }
    }

    private suspend fun disconnectOnBackground() {
        clientMutex.withLock {
            val client = ablyClient ?: return@withLock
            runCatching { client.connection.close() }
            _connectionState.value = client.connection.state
        }
    }

    internal suspend fun shutdownClient() {
        clientMutex.withLock {
            destroyClientLocked()
        }
    }

    private fun createClientLocked(context: Context, uid: String): AblyRealtime {
        val normalizedUid = AblyProtocolHelper.normalizeUid(uid)
        val options = ClientOptions().apply {
            autoConnect = false
            // Do NOT set clientId here: the server-minted Ably JWT defines clientId.
            authCallback = Auth.TokenCallback { _ ->
                fetchAblyTokenBlocking(context)
            }
        }
        val client = AblyRealtime(options)
        client.connection.on(connectionListener)
        ablyClient = client
        activeUserId = normalizedUid
        _connectionState.value = client.connection.state
        return client
    }

    private fun subscribeInboxLocked(client: AblyRealtime, uid: String) {
        val targetChannelName = AblyProtocolHelper.formatInboxChannel(uid)
        if (targetChannelName.isBlank()) return
        val existingChannel = subscribedChannel
        if (subscribedChannelName == targetChannelName && existingChannel != null) {
            val state = existingChannel.state
            if (state == ChannelState.attached || state == ChannelState.attaching) {
                return
            }
            Log.i(FT_TAG, "reattaching channel=$targetChannelName from state=$state")
            attachChannelInternal(existingChannel, targetChannelName)
            return
        }
        unsubscribeChannelLocked()
        val channel = client.channels.get(targetChannelName)
        runCatching {
            channel.on(channelStateListener)
            AblyProtocolHelper.ALL_EVENT_NAMES.forEach { eventName ->
                channel.subscribe(eventName, channelMessageListener)
            }
        }.onFailure { err ->
            Log.e(
                "FT_TRACE",
                "subscribe_failed channel=$targetChannelName err=${err.javaClass.simpleName}: ${err.message.orEmpty()}"
            )
        }
        if (BuildConfig.DEBUG) {
            AblyDiagnosticsStore.recordChannelState(
                channelName = targetChannelName,
                attachState = channel.state.name
            )
        }
        attachChannelInternal(channel, targetChannelName)
        subscribedChannel = channel
        subscribedChannelName = targetChannelName
    }

    private fun attachChannelInternal(channel: Channel, channelName: String) {
        runCatching {
            channel.attach(object : CompletionListener {
                override fun onSuccess() {
                    if (BuildConfig.DEBUG) {
                        AblyDiagnosticsStore.recordChannelState(channelName, ChannelState.attached.name)
                    }
                    Log.i(FT_TAG, "subscribed+attached channel=$channelName events=${AblyProtocolHelper.ALL_EVENT_NAMES.joinToString(",")}")
                }

                override fun onError(reason: ErrorInfo?) {
                    if (BuildConfig.DEBUG) {
                        AblyDiagnosticsStore.recordChannelState(
                            channelName = channelName,
                            attachState = ChannelState.failed.name,
                            errorCode = reason?.code,
                            errorMessage = reason?.message
                        )
                    }
                    Log.w(
                        FT_TAG,
                        "channel attach failed channel=$channelName code=${reason?.code ?: -1} status=${reason?.statusCode ?: -1} msg=${reason?.message.orEmpty()}"
                    )
                }
            })
        }
    }

    private suspend fun ensureChannelReadyForSubscribe(context: Context): Channel? {
        if (!ensureConnected(context)) return null
        val ch = subscribedChannel ?: return null
        if (ch.state == ChannelState.attached) return ch
        val channelName = subscribedChannelName ?: return ch
        return kotlinx.coroutines.withTimeoutOrNull(4_000L) {
            suspendCancellableCoroutine { cont ->
                try {
                    ch.attach(object : CompletionListener {
                        override fun onSuccess() {
                            if (cont.isActive) cont.resume(ch)
                        }

                        override fun onError(reason: ErrorInfo?) {
                            Log.w(FT_TAG, "ensureChannelReady attach failed channel=$channelName code=${reason?.code ?: -1}")
                            if (cont.isActive) cont.resume(ch)
                        }
                    })
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(ch)
                }
            }
        } ?: ch
    }

    private fun unsubscribeChannelLocked() {
        val ch = subscribedChannel
        if (ch != null) {
            runCatching { ch.off(channelStateListener) }
            runCatching { ch.unsubscribe(channelMessageListener) }
            runCatching { ch.detach() }
        }
        subscribedChannel = null
        subscribedChannelName = null
    }

    private fun destroyClientLocked() {
        unsubscribeChannelLocked()
        val client = ablyClient
        if (client != null) {
            runCatching { client.connection.off(connectionListener) }
            runCatching { client.close() }
        }
        ablyClient = null
        activeUserId = null
        _connectionState.value = ConnectionState.closed
    }

    fun refreshAuthorization(reason: String) {
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return
        val ctx = appContext ?: return
        scope.launch {
            refreshAuthorizationSuspend(ctx, reason)
        }
    }

    internal suspend fun refreshAuthorizationSuspend(context: Context, reason: String): Boolean {
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return false
        val normalizedReason = normalizeAuthReason(reason)
        val client = ablyClient ?: run {
            if (isForegroundActive()) ensureConnected(context)
            ablyClient
        } ?: return false

        val now = System.currentTimeMillis()
        if (normalizedReason != "retry" && normalizedReason != "block" && (now - lastAuthRefreshAtMs) < AUTH_REFRESH_COOLDOWN_MS) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Skipping duplicate Ably authorize ($normalizedReason) within cooldown")
            }
            return true
        }

        return authorizeMutex.withLock {
            val nowInside = System.currentTimeMillis()
            if (normalizedReason != "retry" && normalizedReason != "block" && (nowInside - lastAuthRefreshAtMs) < AUTH_REFRESH_COOLDOWN_MS) {
                return@withLock true
            }
            try {
                pendingAuthReason = normalizedReason
                lastAuthRefreshAtMs = nowInside
                Log.i(FT_TAG, "auth.authorize() reason=$normalizedReason")
                client.auth.authorize(null, null)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(FT_TAG, "auth.authorize() failed reason=$normalizedReason err=${e.javaClass.simpleName}")
                false
            }
        }
    }

    private fun normalizeAuthReason(reason: String): String {
        val lower = reason.trim().lowercase()
        return when {
            lower == "first_connect" -> "first_connect"
            lower == "expiry" -> "expiry"
            lower == "new_conversation" -> "new_conversation"
            lower.contains("block") -> "block"
            else -> "retry"
        }
    }

    /**
     * Publishes an encrypted DM payload (`msg`) to `inbox:<peerUserId>`.
     * Retries once after calling `auth.authorize()` on 40160 / 401 / 403 errors.
     */
    suspend fun publishMessage(
        context: Context,
        peerUserId: String,
        cid: String,
        ciphertext: String,
        nonce: String = "",
        messageType: String = "text"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) {
            return@withContext Result.failure(IllegalStateException("Ably disabled"))
        }
        val peerUid = AblyProtocolHelper.normalizeUid(peerUserId)
        if (peerUid.isBlank() || cid.isBlank() || ciphertext.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Invalid message arguments"))
        }
        if (BlockRepository.isBlockedLocally(peerUid)) {
            return@withContext Result.failure(UserBlockedException())
        }
        if (ensureChannelReadyForSubscribe(context) == null) {
            return@withContext Result.failure(IOException("Ably client not connected"))
        }
        val client = ablyClient ?: return@withContext Result.failure(IOException("Ably client unavailable"))
        val payload = buildMsgPayloadJson(cid = cid, ct = ciphertext, n = nonce, t = messageType)
        val channelName = AblyProtocolHelper.formatInboxChannel(peerUid)
        publishWithAuthRetry(context, client, channelName, AblyProtocolHelper.EVENT_MSG, payload)
    }

    fun publishAckAsync(context: Context, peerUserId: String, cid: String) {
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return
        val peerUid = AblyProtocolHelper.normalizeUid(peerUserId)
        if (peerUid.isBlank() || cid.isBlank()) return
        if (BlockRepository.isBlockedLocally(peerUid)) return
        val appCtx = context.applicationContext
        scope.launch {
            if (!ensureConnected(appCtx)) return@launch
            val client = ablyClient ?: return@launch
            val payload = JSONObject().apply { put("cid", cid) }.toString()
            val channelName = AblyProtocolHelper.formatInboxChannel(peerUid)
            publishWithAuthRetry(appCtx, client, channelName, AblyProtocolHelper.EVENT_ACK, payload)
        }
    }

    fun shouldAllowPresencePublish(): Boolean =
        !com.example.GhostModeRepository.shouldSuppressAblyPresence()

    fun publishReadAsync(
        context: Context,
        peerUserId: String,
        upToCid: String,
        cids: List<String> = emptyList()
    ) {
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return
        if (!ChatPreferencesManager.isReadReceiptsEnabled()) return
        if (com.example.GhostModeRepository.shouldSuppressReadReceipts()) return
        val peerUid = AblyProtocolHelper.normalizeUid(peerUserId)
        if (peerUid.isBlank() || (upToCid.isBlank() && cids.isEmpty())) return
        if (BlockRepository.isBlockedLocally(peerUid)) return

        // Queue immediately so if offline/publish fails it will flush on reconnect.
        queuePendingRead(peerUid, upToCid, cids)

        val appCtx = context.applicationContext
        scope.launch {
            flushPendingReadForPeer(appCtx, peerUid)
        }
    }

    internal fun queuePendingRead(
        peerUserId: String,
        upToCid: String,
        cids: List<String>
    ) {
        val peerUid = AblyProtocolHelper.normalizeUid(peerUserId)
        if (peerUid.isBlank()) return
        pendingReadsByPeer.compute(peerUid) { _, existing ->
            AblyProtocolHelper.mergePendingRead(existing, upToCid, cids)
        }
    }

    internal fun pendingReadsSnapshot(): Map<String, AblyProtocolHelper.ParsedReadPayload> =
        pendingReadsByPeer.toMap()

    internal fun clearPendingReadsForTest() {
        pendingReadsByPeer.clear()
    }

    private suspend fun flushPendingReads(context: Context) {
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return
        if (!ChatPreferencesManager.isReadReceiptsEnabled()) {
            pendingReadsByPeer.clear()
            return
        }
        if (com.example.GhostModeRepository.shouldSuppressReadReceipts()) return
        val peers = pendingReadsByPeer.keys().toList()
        for (peerUid in peers) {
            flushPendingReadForPeer(context, peerUid)
        }
    }

    private suspend fun flushPendingReadForPeer(context: Context, peerUid: String) {
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return
        if (!ChatPreferencesManager.isReadReceiptsEnabled()) {
            pendingReadsByPeer.remove(peerUid)
            return
        }
        if (com.example.GhostModeRepository.shouldSuppressReadReceipts()) return
        if (BlockRepository.isBlockedLocally(peerUid)) {
            pendingReadsByPeer.remove(peerUid)
            return
        }
        val snapshot = pendingReadsByPeer[peerUid] ?: return
        if (!ensureConnected(context)) return
        val client = ablyClient ?: return
        if (client.connection.state != ConnectionState.connected) return

        val payload = AblyProtocolHelper.buildReadPayloadJson(snapshot.upToCid, snapshot.cids)
        val channelName = AblyProtocolHelper.formatInboxChannel(peerUid)
        val result = publishWithAuthRetry(context, client, channelName, AblyProtocolHelper.EVENT_READ, payload)
        if (result.isSuccess) {
            pendingReadsByPeer.computeIfPresent(peerUid) { _, current ->
                // Keep any newer queued cids added while the publish was in flight
                val remainingCids = current.cids.filterNot { it in snapshot.cids }
                if (remainingCids.isEmpty() && current.upToCid == snapshot.upToCid) {
                    null
                } else {
                    AblyProtocolHelper.ParsedReadPayload(current.upToCid, remainingCids)
                }
            }
        }
    }

    fun sendTyping(
        context: Context,
        peerUserId: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return false
        if (com.example.GhostModeRepository.shouldSuppressTypingIndicator()) return false
        val peerUid = AblyProtocolHelper.normalizeUid(peerUserId)
        if (peerUid.isBlank()) return false
        if (BlockRepository.isBlockedLocally(peerUid)) return false
        val uid = AblyProtocolHelper.normalizeUid(SupabaseSessionManager.getUserId(context))
        if (uid.isBlank() || peerUid == uid) return false
        if (!shouldEmitTyping(peerUid, nowMs)) return false

        val appCtx = context.applicationContext
        scope.launch {
            if (!ensureConnected(appCtx)) return@launch
            val client = ablyClient ?: return@launch
            val channelName = AblyProtocolHelper.formatInboxChannel(peerUid)
            publishWithAuthRetry(appCtx, client, channelName, AblyProtocolHelper.EVENT_TYPING, "{}")
        }
        return true
    }

    internal fun shouldEmitTyping(
        peerUserId: String,
        nowMs: Long,
        debounceMs: Long = TYPING_SEND_DEBOUNCE_MS
    ): Boolean {
        val key = AblyProtocolHelper.normalizeUid(peerUserId)
        if (key.isBlank()) return false
        val prev = lastTypingSentAtMs[key]
        if (prev != null && (nowMs - prev) < debounceMs) {
            return false
        }
        lastTypingSentAtMs[key] = nowMs
        return true
    }

    internal fun resetTypingStateForTest() {
        lastTypingSentAtMs.clear()
        pendingReadsByPeer.clear()
        clearAllTyping()
    }

    private suspend fun publishWithAuthRetry(
        context: Context,
        client: AblyRealtime,
        channelName: String,
        eventName: String,
        payloadJson: String
    ): Result<Unit> {
        var result = publishRawEvent(client, channelName, eventName, payloadJson)
        if (result.isFailure) {
            val err = result.exceptionOrNull()
            val info = (err as? AblyPublishException)?.errorInfo
            Log.w(
                FT_TAG,
                "publish event=$eventName channel=$channelName success=false code=${info?.code ?: -1} status=${info?.statusCode ?: -1} msg=${info?.message ?: err?.javaClass?.simpleName.orEmpty()}"
            )
            if (isAuthOrCapabilityError(err)) {
                Log.w(FT_TAG, "publish event=$eventName channel=$channelName got auth/capability error (${info?.code ?: info?.statusCode}) -> calling auth.authorize() and retrying once")
                val refreshed = refreshAuthorizationSuspend(context, "retry")
                if (refreshed) {
                    result = publishRawEvent(client, channelName, eventName, payloadJson)
                    if (result.isSuccess) {
                        Log.i(FT_TAG, "publish event=$eventName channel=$channelName success=true (after authorize retry)")
                        if (BuildConfig.DEBUG) {
                            AblyDiagnosticsStore.recordEvent("publish", eventName, ok = true, detail = "OK (retry)")
                        }
                    } else {
                        val retryErr = result.exceptionOrNull()
                        val retryInfo = (retryErr as? AblyPublishException)?.errorInfo
                        Log.w(
                            FT_TAG,
                            "publish retry failed event=$eventName channel=$channelName code=${retryInfo?.code ?: -1} status=${retryInfo?.statusCode ?: -1}"
                        )
                        if (BuildConfig.DEBUG) {
                            val codeTxt = formatDiagError(retryInfo, retryErr)
                            AblyDiagnosticsStore.recordEvent("publish", eventName, ok = false, detail = codeTxt)
                        }
                    }
                } else if (BuildConfig.DEBUG) {
                    AblyDiagnosticsStore.recordEvent("publish", eventName, ok = false, detail = formatDiagError(info, err))
                }
            } else if (BuildConfig.DEBUG) {
                AblyDiagnosticsStore.recordEvent("publish", eventName, ok = false, detail = formatDiagError(info, err))
            }
        } else {
            Log.i(FT_TAG, "publish event=$eventName channel=$channelName success=true")
            if (BuildConfig.DEBUG) {
                AblyDiagnosticsStore.recordEvent("publish", eventName, ok = true, detail = "OK")
            }
        }
        return result
    }

    private fun formatDiagError(info: ErrorInfo?, err: Throwable?): String {
        val code = info?.code ?: 0
        val status = info?.statusCode ?: 0
        return when {
            code > 0 -> "code $code"
            status > 0 -> "HTTP $status"
            err != null -> err.javaClass.simpleName
            else -> "error"
        }
    }

    private suspend fun publishRawEvent(
        client: AblyRealtime,
        channelName: String,
        eventName: String,
        payloadJson: String
    ): Result<Unit> {
        val channel = client.channels.get(channelName)
        return kotlinx.coroutines.withTimeoutOrNull(PUBLISH_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                try {
                    channel.publish(eventName, payloadJson, object : CompletionListener {
                        override fun onSuccess() {
                            if (cont.isActive) cont.resume(Result.success(Unit))
                        }

                        override fun onError(reason: ErrorInfo?) {
                            if (cont.isActive) {
                                cont.resume(Result.failure(AblyPublishException(reason)))
                            }
                        }
                    })
                } catch (e: Exception) {
                    if (cont.isActive) cont.resume(Result.failure(e))
                }
            }
        } ?: Result.failure(IOException("Ably publish timed out"))
    }

    private class AblyPublishException(val errorInfo: ErrorInfo?) :
        IOException("Ably error code=${errorInfo?.code ?: -1} status=${errorInfo?.statusCode ?: -1}")

    private fun isAuthOrCapabilityError(err: Throwable?): Boolean {
        val info = (err as? AblyPublishException)?.errorInfo ?: return false
        return info.statusCode == 401 ||
            info.statusCode == 403 ||
            info.code == 40140 ||
            info.code == 40142 ||
            info.code == 40160
    }

    internal fun handleIncomingChannelMessage(message: Message) {
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return
        val rawClientId = message.clientId?.trim().orEmpty()
        val chName = subscribedChannelName ?: "inbox:unknown"
        Log.i(FT_TAG, "recv channel=$chName event=${message.name} clientId=${rawClientId.ifBlank { "null" }}")

        // Authoritative sender comes strictly from Ably-verified message.clientId.
        val senderId = AblyProtocolHelper.normalizeUid(rawClientId)
        if (senderId.isBlank()) {
            Log.w(FT_TAG, "Dropping Ably event=${message.name} without clientId")
            if (message.name == AblyProtocolHelper.EVENT_ACK || message.name == AblyProtocolHelper.EVENT_TYPING) {
                Log.i("FT_TRACE", "${if (message.name == AblyProtocolHelper.EVENT_ACK) "delivered" else "typing"}[1/4] ably_recv DROP reason=no_client_id channel=$chName")
            }
            if (BuildConfig.DEBUG) {
                AblyDiagnosticsStore.recordEvent("receive", message.name, ok = false, detail = "no_client_id")
            }
            return
        }
        val selfId = activeUserId
        if (!selfId.isNullOrBlank() && senderId == selfId) {
            if (message.name == AblyProtocolHelper.EVENT_ACK || message.name == AblyProtocolHelper.EVENT_TYPING) {
                Log.i("FT_TRACE", "${if (message.name == AblyProtocolHelper.EVENT_ACK) "delivered" else "typing"}[1/4] ably_recv DROP reason=self_echo channel=$chName")
            }
            return
        }
        if (BlockRepository.isBlockedLocally(senderId)) {
            Log.i(FT_TAG, "Dropped Ably event=${message.name} from blocked peer")
            if (message.name == AblyProtocolHelper.EVENT_ACK || message.name == AblyProtocolHelper.EVENT_TYPING) {
                Log.i("FT_TRACE", "${if (message.name == AblyProtocolHelper.EVENT_ACK) "delivered" else "typing"}[1/4] ably_recv DROP reason=blocked_peer channel=$chName")
            }
            if (BuildConfig.DEBUG) {
                AblyDiagnosticsStore.recordEvent("receive", message.name, ok = false, detail = "blocked_peer")
            }
            return
        }

        when (message.name) {
            AblyProtocolHelper.EVENT_TYPING -> {
                Log.i("FT_TRACE", "typing[1/4] ably_recv OK channel=$chName peer=${senderId.take(8)}")
                if (BuildConfig.DEBUG) {
                    AblyDiagnosticsStore.recordEvent("receive", message.name, ok = true, detail = "OK")
                }
                onIncomingTyping(senderId)
            }
            AblyProtocolHelper.EVENT_ACK -> {
                val json = parseAblyPayloadJson(message.data) ?: run {
                    Log.i("FT_TRACE", "delivered[1/4] ably_recv DROP reason=bad_payload dataType=${message.data?.javaClass?.simpleName ?: "null"}")
                    if (BuildConfig.DEBUG) {
                        AblyDiagnosticsStore.recordEvent("receive", message.name, ok = false, detail = "bad_payload")
                    }
                    return
                }
                val cid = json.optString("cid").trim()
                if (cid.isBlank()) {
                    Log.i("FT_TRACE", "delivered[1/4] ably_recv DROP reason=missing_cid")
                    if (BuildConfig.DEBUG) {
                        AblyDiagnosticsStore.recordEvent("receive", message.name, ok = false, detail = "missing_cid")
                    }
                    return
                }
                val handler = incomingHandler ?: run {
                    Log.i("FT_TRACE", "delivered[1/4] ably_recv DROP reason=no_handler cid=${cid.take(8)}")
                    if (BuildConfig.DEBUG) {
                        AblyDiagnosticsStore.recordEvent("receive", message.name, ok = false, detail = "no_handler")
                    }
                    return
                }
                Log.i("FT_TRACE", "delivered[1/4] ably_recv OK cid=${cid.take(8)} peer=${senderId.take(8)}")
                if (BuildConfig.DEBUG) {
                    AblyDiagnosticsStore.recordEvent("receive", message.name, ok = true, detail = "OK")
                }
                scope.launch {
                    handler.onAblyAckReceived(cid = cid, senderId = senderId)
                }
            }
            AblyProtocolHelper.EVENT_READ -> {
                val json = parseAblyPayloadJson(message.data) ?: run {
                    if (BuildConfig.DEBUG) {
                        AblyDiagnosticsStore.recordEvent("receive", message.name, ok = false, detail = "bad_payload")
                    }
                    return
                }
                val parsed = AblyProtocolHelper.parseReadPayload(json) ?: run {
                    if (BuildConfig.DEBUG) {
                        AblyDiagnosticsStore.recordEvent("receive", message.name, ok = false, detail = "bad_payload")
                    }
                    return
                }
                val handler = incomingHandler ?: run {
                    if (BuildConfig.DEBUG) {
                        AblyDiagnosticsStore.recordEvent("receive", message.name, ok = false, detail = "no_handler")
                    }
                    return
                }
                if (BuildConfig.DEBUG) {
                    AblyDiagnosticsStore.recordEvent("receive", message.name, ok = true, detail = "OK")
                }
                scope.launch {
                    handler.onAblyReadReceived(
                        senderId = senderId,
                        upToCid = parsed.upToCid,
                        cids = parsed.cids
                    )
                }
            }
            AblyProtocolHelper.EVENT_MSG -> {
                val json = parseAblyPayloadJson(message.data) ?: run {
                    if (BuildConfig.DEBUG) {
                        AblyDiagnosticsStore.recordEvent("receive", message.name, ok = false, detail = "bad_payload")
                    }
                    return
                }
                val cid = json.optString("cid").trim()
                val ct = json.optString("ct").trim()
                val n = json.optString("n")
                val t = json.optString("t", "text").trim().ifBlank { "text" }
                if (cid.isBlank() || ct.isBlank()) {
                    if (BuildConfig.DEBUG) {
                        AblyDiagnosticsStore.recordEvent("receive", message.name, ok = false, detail = "bad_payload")
                    }
                    return
                }
                clearTypingForPeer(senderId)
                val ctx = appContext ?: return
                val handler = incomingHandler ?: run {
                    if (BuildConfig.DEBUG) {
                        AblyDiagnosticsStore.recordEvent("receive", message.name, ok = false, detail = "no_handler")
                    }
                    return
                }
                if (BuildConfig.DEBUG) {
                    AblyDiagnosticsStore.recordEvent("receive", message.name, ok = true, detail = "OK")
                }
                val ts = if (message.timestamp > 0L) message.timestamp else System.currentTimeMillis()
                scope.launch {
                    handler.onAblyMessageReceived(
                        context = ctx,
                        senderId = senderId,
                        cid = cid,
                        ciphertext = ct,
                        nonce = n,
                        messageType = t,
                        timestampMs = ts
                    )
                }
            }
        }
    }

    internal fun onIncomingTyping(senderId: String, ttlMs: Long = TYPING_DISPLAY_TTL_MS) {
        val peerKey = AblyProtocolHelper.normalizeUid(senderId)
        val blocked = peerKey.isNotBlank() && BlockRepository.isBlockedLocally(peerKey)
        if (peerKey.isBlank() || blocked) {
            Log.i("FT_TRACE", "typing[2/4] state_update DROP blank=${peerKey.isBlank()} blocked=$blocked")
            return
        }
        val expiresAt = System.currentTimeMillis() + ttlMs
        _typingPeers.update { it + (peerKey to expiresAt) }
        Log.i("FT_TRACE", "typing[2/4] state_update OK peer=${peerKey.take(8)} activePeers=${_typingPeers.value.size} ttlMs=$ttlMs")
        typingExpiryJobs.remove(peerKey)?.cancel()
        typingExpiryJobs[peerKey] = scope.launch {
            delay(ttlMs)
            _typingPeers.update { current ->
                val recorded = current[peerKey]
                if (recorded == expiresAt) current - peerKey else current
            }
            typingExpiryJobs.remove(peerKey)
        }
    }

    private fun fetchAblyTokenBlocking(context: Context): String {
        val reason = pendingAuthReason ?: if (hasFetchedInitialToken.get()) "expiry" else "first_connect"
        pendingAuthReason = null
        val url = "${SupabaseClient.baseUrl}functions/v1/ably-token"
        var attempt = 0
        var lastStatus = -1
        var lastErr = "Token request failed"
        while (attempt < 2) {
            val bearer = kotlinx.coroutines.runBlocking {
                if (attempt > 0) {
                    SupabaseSessionManager.forceRefreshSession(context)
                } else {
                    SupabaseSessionManager.ensureActiveSession(context)
                }
                SupabaseSessionManager.getAuthenticatedBearerToken(context)
            }
            if (bearer.isNullOrBlank()) {
                Log.w(FT_TAG, "authCallback reason=$reason tokenReceived=false httpStatus=401 (no_session)")
                if (BuildConfig.DEBUG) {
                    AblyDiagnosticsStore.recordTokenFetch(status = "no_session (HTTP 401)")
                }
                throw AblyException.fromErrorInfo(ErrorInfo("Not authenticated", 401, 40100))
            }

            val req = Request.Builder()
                .url(url)
                .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Authorization", bearer)
                .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                .build()

            try {
                tokenHttpClient.newCall(req).execute().use { resp ->
                    lastStatus = resp.code
                    val bodyStr = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        val token = parseAblyTokenFromJson(bodyStr)
                        if (!token.isNullOrBlank()) {
                            hasFetchedInitialToken.set(true)
                            if (BuildConfig.DEBUG) {
                                val peersCount = AblyDiagnosticsStore.extractPeersCountFromTokenResponse(
                                    rawJson = bodyStr,
                                    tokenJwt = token,
                                    ownUid = activeUserId
                                )
                                AblyDiagnosticsStore.recordTokenFetch(
                                    status = "HTTP ${resp.code}",
                                    peersCount = peersCount
                                )
                            }
                            Log.i(FT_TAG, "authCallback reason=$reason tokenReceived=true httpStatus=${resp.code}")
                            return token
                        }
                        lastErr = "Empty Ably token response"
                        if (BuildConfig.DEBUG) {
                            AblyDiagnosticsStore.recordTokenFetch(status = "empty_token (HTTP ${resp.code})")
                        }
                    } else if (resp.code == 401 && attempt == 0) {
                        attempt++
                        return@use
                    } else {
                        lastErr = "ably-token HTTP ${resp.code}"
                        if (BuildConfig.DEBUG) {
                            AblyDiagnosticsStore.recordTokenFetch(status = "HTTP ${resp.code}")
                        }
                        Log.w(FT_TAG, "authCallback reason=$reason tokenReceived=false httpStatus=${resp.code}")
                        throw AblyException.fromErrorInfo(ErrorInfo(lastErr, resp.code, 40100))
                    }
                }
            } catch (ae: AblyException) {
                throw ae
            } catch (e: Exception) {
                lastErr = "ably-token ${e.javaClass.simpleName}"
                if (BuildConfig.DEBUG) {
                    AblyDiagnosticsStore.recordTokenFetch(status = e.javaClass.simpleName)
                }
                Log.w(FT_TAG, "authCallback reason=$reason tokenReceived=false httpStatus=$lastStatus err=${e.javaClass.simpleName}")
                throw AblyException.fromErrorInfo(ErrorInfo(lastErr, if (lastStatus > 0) lastStatus else 500, 50000))
            }
            attempt++
        }
        Log.w(FT_TAG, "authCallback reason=$reason tokenReceived=false httpStatus=$lastStatus")
        throw AblyException.fromErrorInfo(ErrorInfo(lastErr, if (lastStatus > 0) lastStatus else 401, 40100))
    }

    internal fun buildMsgPayloadJson(cid: String, ct: String, n: String, t: String): String {
        return JSONObject().apply {
            put("cid", cid)
            put("ct", ct)
            put("n", n)
            put("t", t)
        }.toString()
    }

    internal fun parseAblyTokenFromJson(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            JSONObject(trimmed).optString("token").trim().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    internal fun parseAblyPayloadJson(data: Any?): JSONObject? {
        return when (data) {
            null -> null
            is JSONObject -> data
            is String -> {
                val trimmed = data.trim()
                if (trimmed.startsWith("{")) runCatching { JSONObject(trimmed) }.getOrNull() else null
            }
            is ByteArray -> {
                val str = String(data, StandardCharsets.UTF_8).trim()
                if (str.startsWith("{")) runCatching { JSONObject(str) }.getOrNull() else null
            }
            is Map<*, *> -> runCatching { JSONObject(data) }.getOrNull()
            else -> {
                val str = data.toString().trim()
                if (str.startsWith("{")) runCatching { JSONObject(str) }.getOrNull() else null
            }
        }
    }
}
