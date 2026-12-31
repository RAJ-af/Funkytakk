package com.example.voice.cf

import android.content.Context
import com.example.BuildConfig
import com.example.SupabaseSessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Isolated Supabase Realtime WebSocket watcher for `public.room_sfu_sessions`.
 * Completely separate from VoiceRoomRealtimeManager so Agora/chat remain untouched.
 */
class CfSfuRealtimeWatcher(
    private val context: Context,
    private val roomId: String,
    private val selfSessionIdProvider: () -> String?,
    private val onPublishersChanged: (Set<String>) -> Unit,
    private val onStatusEvent: (String, Boolean) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refCounter = AtomicLong(1L)
    private val closed = AtomicBoolean(false)
    private val activePublishers = ConcurrentHashMap<String, String>() // sessionId -> trackName

    private val wsClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var heartbeatJob: Job? = null

    @Volatile
    private var authToken: String? = null

    fun start() {
        if (closed.get()) return
        scope.launch {
            try {
                // Seed with initial REST snapshot before opening socket
                when (val initial = CfSfuApiClient.fetchActivePublishers(context, roomId)) {
                    is CfSfuApiResult.Success -> {
                        val selfId = selfSessionIdProvider()
                        activePublishers.clear()
                        initial.data.forEach { row ->
                            if (!row.trackName.isNullOrBlank() && row.sessionId != selfId) {
                                activePublishers[row.sessionId] = row.trackName
                            }
                        }
                        onStatusEvent(
                            "REST snapshot: ${activePublishers.size} remote publisher(s)",
                            false
                        )
                        emitSnapshot()
                    }
                    is CfSfuApiResult.Failure -> {
                        onStatusEvent(
                            "REST snapshot failed (${initial.code}): ${initial.message}",
                            true
                        )
                    }
                }

                authToken = try {
                    SupabaseSessionManager.ensureActiveSession(context)
                    SupabaseSessionManager.getAccessToken(context)
                } catch (_: Exception) {
                    null
                }

                if (closed.get()) return@launch
                openWebSocket()
            } catch (e: Exception) {
                onStatusEvent("Realtime start failed: ${e.message ?: e.javaClass.simpleName}", true)
            }
        }
    }

    fun stop() {
        if (!closed.compareAndSet(false, true)) return
        heartbeatJob?.cancel()
        heartbeatJob = null
        val ws = webSocket
        webSocket = null
        if (ws != null) {
            try {
                val leaveMsg = JSONObject().apply {
                    put("topic", topic())
                    put("event", "phx_leave")
                    put("payload", JSONObject())
                    put("ref", refCounter.getAndIncrement().toString())
                }
                ws.send(leaveMsg.toString())
            } catch (_: Exception) {
            }
            try {
                ws.close(1000, "cf_sfu_leave")
            } catch (_: Exception) {
            }
        }
        activePublishers.clear()
        scope.cancel()
    }

    private fun topic(): String = "realtime:public:room_sfu_sessions:room_id=eq.$roomId"

    private fun openWebSocket() {
        val host = BuildConfig.SUPABASE_URL
            .replace("https://", "")
            .replace("http://", "")
            .trimEnd('/')
        val tokenParam = authToken?.takeIf { it.isNotBlank() }?.let { "&token=$it" }.orEmpty()
        val wsUrl = "wss://$host/realtime/v1/websocket?apikey=${BuildConfig.SUPABASE_ANON_KEY}$tokenParam&vsn=1.0.0"

        val request = Request.Builder().url(wsUrl).build()
        webSocket = wsClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                if (closed.get()) {
                    ws.close(1000, "closed")
                    return
                }
                onStatusEvent("Realtime connected for room_sfu_sessions", false)
                sendJoin(ws)
                startHeartbeat(ws)
            }

            override fun onMessage(ws: WebSocket, text: String) {
                if (closed.get()) return
                handleMessage(text)
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                if (closed.get()) return
                heartbeatJob?.cancel()
                onStatusEvent(
                    "Realtime error (${response?.code ?: -1}): ${t.message ?: t.javaClass.simpleName}",
                    true
                )
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                heartbeatJob?.cancel()
                if (!closed.get()) {
                    onStatusEvent("Realtime closed ($code)", false)
                }
            }
        })
    }

    private fun sendJoin(ws: WebSocket) {
        try {
            val token = authToken
            val joinMsg = JSONObject().apply {
                put("topic", topic())
                put("event", "phx_join")
                put("payload", JSONObject().apply {
                    if (!token.isNullOrBlank()) {
                        put("access_token", token)
                    }
                    put("config", JSONObject().apply {
                        put("postgres_changes", JSONArray().apply {
                            put(JSONObject().apply {
                                put("event", "*")
                                put("schema", "public")
                                put("table", "room_sfu_sessions")
                                put("filter", "room_id=eq.$roomId")
                            })
                        })
                    })
                })
                put("ref", refCounter.getAndIncrement().toString())
            }
            ws.send(joinMsg.toString())
        } catch (e: Exception) {
            onStatusEvent("Realtime join send failed: ${e.message ?: e.javaClass.simpleName}", true)
        }
    }

    private fun startHeartbeat(ws: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && !closed.get()) {
                delay(25_000L)
                try {
                    val hb = JSONObject().apply {
                        put("topic", "phoenix")
                        put("event", "heartbeat")
                        put("payload", JSONObject())
                        put("ref", refCounter.getAndIncrement().toString())
                    }
                    ws.send(hb.toString())
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    private fun handleMessage(text: String) {
        try {
            val json = JSONObject(text)
            val event = json.optString("event")
            val payload = json.optJSONObject("payload") ?: return

            if (event == "phx_reply") {
                val status = payload.optString("status")
                val msgTopic = json.optString("topic")
                if (msgTopic == topic()) {
                    if (status == "ok") {
                        onStatusEvent("Realtime subscribed: room_sfu_sessions", false)
                    } else if (status == "error") {
                        onStatusEvent("Realtime subscribe rejected", true)
                    }
                }
                return
            }

            if (event != "postgres_changes") return
            val data = payload.optJSONObject("data") ?: payload
            val changeType = data.optString("type").uppercase()
            val selfId = selfSessionIdProvider()
            var changed = false

            when (changeType) {
                "INSERT", "UPDATE" -> {
                    val record = data.optJSONObject("record") ?: return
                    val row = CfSfuApiClient.parsePublisherRow(record) ?: return
                    if (row.sessionId == selfId) return
                    if (!row.trackName.isNullOrBlank()) {
                        val prev = activePublishers.put(row.sessionId, row.trackName)
                        if (prev != row.trackName) changed = true
                    } else {
                        if (activePublishers.remove(row.sessionId) != null) changed = true
                    }
                }
                "DELETE" -> {
                    val oldRecord = data.optJSONObject("old_record") ?: return
                    val sid = oldRecord.optString("session_id")
                        .ifBlank { oldRecord.optString("sessionId") }
                        .trim()
                    if (sid.isNotBlank() && activePublishers.remove(sid) != null) {
                        changed = true
                    }
                }
            }

            if (changed) {
                onStatusEvent(
                    "Realtime $changeType -> ${activePublishers.size} remote publisher(s)",
                    false
                )
                emitSnapshot()
            }
        } catch (e: Exception) {
            onStatusEvent("Realtime parse error: ${e.message ?: e.javaClass.simpleName}", true)
        }
    }

    private fun emitSnapshot() {
        val selfId = selfSessionIdProvider()
        val snapshot = activePublishers.keys
            .filter { it.isNotBlank() && it != selfId }
            .toSet()
        onPublishersChanged(snapshot)
    }
}
