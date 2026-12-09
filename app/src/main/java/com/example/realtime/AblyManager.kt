package com.example.realtime

import android.content.Context
import android.os.Looper
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.AppFlagsRepository
import com.example.BuildConfig
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.repository.BlockRepository
import com.example.repository.UserBlockedException
import io.ably.lib.realtime.AblyRealtime
import io.ably.lib.realtime.Channel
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
import kotlin.coroutines.resume

/**
 * Stage 1 Ably real-time layer for 1:1 E2EE DM chat (`chat_ably_enabled` gated).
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
    private const val INBOX_PREFIX = "inbox:"
    private const val EVENT_MSG = "msg"
    private const val EVENT_ACK = "ack"
    private const val EVENT_TYPING = "typing"
    internal const val TYPING_SEND_DEBOUNCE_MS = 2_500L
    internal const val TYPING_DISPLAY_TTL_MS = 4_000L
    private const val PUBLISH_TIMEOUT_MS = 8_000L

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
    private var subscribedChannel: Channel? = null

    @Volatile
    private var subscribedChannelName: String? = null

    private var flagsObserverJob: Job? = null
    private val lastTypingSentAtMs = ConcurrentHashMap<String, Long>()
    private val typingExpiryJobs = ConcurrentHashMap<String, Job>()

    private val _typingPeers = MutableStateFlow<Map<String, Long>>(emptyMap())
    val typingPeers: StateFlow<Map<String, Long>> = _typingPeers.asStateFlow()

    private val _connectionState = MutableStateFlow(ConnectionState.initialized)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val channelMessageListener = Channel.MessageListener { message ->
        handleIncomingChannelMessage(message)
    }

    private val connectionListener = ConnectionStateListener { stateChange ->
        _connectionState.value = stateChange.current
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Connection state=${stateChange.current}")
        }
        val errCode = stateChange.reason?.code ?: 0
        val errStatus = stateChange.reason?.statusCode ?: 0
        if (errStatus == 401 || errCode == 40140 || errCode == 40142 || errCode == 40143) {
            scope.launch {
                refreshAuthorization("connection_${errCode}_${errStatus}")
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
                ProcessLifecycleOwner.get().lifecycle.addObserver(this@AblyManager)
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
                    if (isAppInForeground) {
                        ensureConnected(appCtx)
                    }
                } else {
                    shutdownClient()
                }
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        isAppInForeground = true
        val ctx = appContext ?: return
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return
        scope.launch {
            ensureConnected(ctx)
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
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return
        if (!isAppInForeground) return
        scope.launch {
            ensureConnected(ctx)
        }
    }

    fun resetForLogout() {
        lastTypingSentAtMs.clear()
        clearAllTyping()
        scope.launch {
            shutdownClient()
        }
    }

    fun clearTypingForPeer(peerUserId: String) {
        if (peerUserId.isBlank()) return
        typingExpiryJobs.remove(peerUserId)?.cancel()
        _typingPeers.update { it - peerUserId }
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
        if (!isAppInForeground) {
            return false
        }
        val uid = SupabaseSessionManager.getUserId(context)?.trim()?.takeIf { it.isNotBlank() }
            ?: return false

        return clientMutex.withLock {
            if (!AppFlagsRepository.flags.value.chatAblyEnabled || !isAppInForeground) {
                return@withLock false
            }
            val currentUid = SupabaseSessionManager.getUserId(context)?.trim()?.takeIf { it.isNotBlank() }
                ?: return@withLock false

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
        activeUserId = uid
        _connectionState.value = client.connection.state
        return client
    }

    private fun subscribeInboxLocked(client: AblyRealtime, uid: String) {
        val targetChannelName = "$INBOX_PREFIX$uid"
        if (subscribedChannelName == targetChannelName && subscribedChannel != null) {
            return
        }
        unsubscribeChannelLocked()
        val channel = client.channels.get(targetChannelName)
        runCatching { channel.subscribe(channelMessageListener) }
        runCatching {
            channel.attach(object : CompletionListener {
                override fun onSuccess() {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Subscribed to $targetChannelName")
                    }
                }

                override fun onError(reason: ErrorInfo?) {
                    Log.w(TAG, "Channel attach failed code=${reason?.code ?: -1} status=${reason?.statusCode ?: -1}")
                }
            })
        }
        subscribedChannel = channel
        subscribedChannelName = targetChannelName
    }

    private fun unsubscribeChannelLocked() {
        val ch = subscribedChannel
        if (ch != null) {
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
        val client = ablyClient ?: run {
            if (isAppInForeground) ensureConnected(context)
            ablyClient
        } ?: return false

        return authorizeMutex.withLock {
            try {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Refreshing Ably authorization ($reason)")
                }
                client.auth.authorize(null, null)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Ably authorize failed ($reason): ${e.javaClass.simpleName}")
                false
            }
        }
    }

    /**
     * Publishes an encrypted DM payload (`msg`) to `inbox:<peerUserId>`.
     * Retries once after refreshing the Ably JWT on 401/403 capability/auth errors.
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
        if (peerUserId.isBlank() || cid.isBlank() || ciphertext.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Invalid message arguments"))
        }
        if (BlockRepository.isBlockedLocally(peerUserId)) {
            return@withContext Result.failure(UserBlockedException())
        }
        if (!ensureConnected(context)) {
            return@withContext Result.failure(IOException("Ably client not connected"))
        }
        val client = ablyClient ?: return@withContext Result.failure(IOException("Ably client unavailable"))
        val payload = buildMsgPayloadJson(cid = cid, ct = ciphertext, n = nonce, t = messageType)

        var firstResult = publishRawEvent(client, "$INBOX_PREFIX$peerUserId", EVENT_MSG, payload)
        if (firstResult.isFailure) {
            val err = firstResult.exceptionOrNull()
            if (isAuthOrCapabilityError(err)) {
                val refreshed = refreshAuthorizationSuspend(context, "publish_retry")
                if (refreshed) {
                    firstResult = publishRawEvent(client, "$INBOX_PREFIX$peerUserId", EVENT_MSG, payload)
                }
            }
        }
        firstResult
    }

    fun publishAckAsync(context: Context, peerUserId: String, cid: String) {
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return
        if (peerUserId.isBlank() || cid.isBlank()) return
        if (BlockRepository.isBlockedLocally(peerUserId)) return
        val appCtx = context.applicationContext
        scope.launch {
            if (!ensureConnected(appCtx)) return@launch
            val client = ablyClient ?: return@launch
            val payload = JSONObject().apply { put("cid", cid) }.toString()
            publishRawEvent(client, "$INBOX_PREFIX$peerUserId", EVENT_ACK, payload)
        }
    }

    fun sendTyping(
        context: Context,
        peerUserId: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!AppFlagsRepository.flags.value.chatAblyEnabled) return false
        if (peerUserId.isBlank()) return false
        if (BlockRepository.isBlockedLocally(peerUserId)) return false
        val uid = SupabaseSessionManager.getUserId(context)?.trim().orEmpty()
        if (uid.isBlank() || peerUserId == uid) return false
        if (!shouldEmitTyping(peerUserId, nowMs)) return false

        val appCtx = context.applicationContext
        scope.launch {
            if (!ensureConnected(appCtx)) return@launch
            val client = ablyClient ?: return@launch
            publishRawEvent(client, "$INBOX_PREFIX$peerUserId", EVENT_TYPING, "{}")
        }
        return true
    }

    internal fun shouldEmitTyping(
        peerUserId: String,
        nowMs: Long,
        debounceMs: Long = TYPING_SEND_DEBOUNCE_MS
    ): Boolean {
        val prev = lastTypingSentAtMs[peerUserId]
        if (prev != null && (nowMs - prev) < debounceMs) {
            return false
        }
        lastTypingSentAtMs[peerUserId] = nowMs
        return true
    }

    internal fun resetTypingStateForTest() {
        lastTypingSentAtMs.clear()
        clearAllTyping()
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
        // Authoritative sender comes strictly from Ably-verified message.clientId.
        val senderId = message.clientId?.trim().orEmpty()
        if (senderId.isBlank()) {
            Log.w(TAG, "Dropping Ably event without clientId")
            return
        }
        val selfId = activeUserId
        if (!selfId.isNullOrBlank() && senderId == selfId) {
            return
        }
        if (BlockRepository.isBlockedLocally(senderId)) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Dropped Ably event from blocked peer")
            }
            return
        }

        when (message.name) {
            EVENT_TYPING -> onIncomingTyping(senderId)
            EVENT_ACK -> {
                val json = parseAblyPayloadJson(message.data) ?: return
                val cid = json.optString("cid").trim()
                if (cid.isBlank()) return
                val handler = incomingHandler ?: return
                scope.launch {
                    handler.onAblyAckReceived(cid = cid, senderId = senderId)
                }
            }
            EVENT_MSG -> {
                val json = parseAblyPayloadJson(message.data) ?: return
                val cid = json.optString("cid").trim()
                val ct = json.optString("ct").trim()
                val n = json.optString("n")
                val t = json.optString("t", "text").trim().ifBlank { "text" }
                if (cid.isBlank() || ct.isBlank()) return
                clearTypingForPeer(senderId)
                val ctx = appContext ?: return
                val handler = incomingHandler ?: return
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
        if (senderId.isBlank() || BlockRepository.isBlockedLocally(senderId)) return
        val expiresAt = System.currentTimeMillis() + ttlMs
        _typingPeers.update { it + (senderId to expiresAt) }
        typingExpiryJobs.remove(senderId)?.cancel()
        typingExpiryJobs[senderId] = scope.launch {
            delay(ttlMs)
            _typingPeers.update { current ->
                val recorded = current[senderId]
                if (recorded == expiresAt) current - senderId else current
            }
            typingExpiryJobs.remove(senderId)
        }
    }

    private fun fetchAblyTokenBlocking(context: Context): String {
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
                            return token
                        }
                        lastErr = "Empty Ably token response"
                    } else if (resp.code == 401 && attempt == 0) {
                        attempt++
                        return@use
                    } else {
                        lastErr = "ably-token HTTP ${resp.code}"
                        throw AblyException.fromErrorInfo(ErrorInfo(lastErr, resp.code, 40100))
                    }
                }
            } catch (ae: AblyException) {
                throw ae
            } catch (e: Exception) {
                lastErr = "ably-token ${e.javaClass.simpleName}"
                throw AblyException.fromErrorInfo(ErrorInfo(lastErr, if (lastStatus > 0) lastStatus else 500, 50000))
            }
            attempt++
        }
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
