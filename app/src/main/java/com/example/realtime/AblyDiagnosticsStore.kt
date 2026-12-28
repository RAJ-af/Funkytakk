package com.example.realtime

import com.example.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/**
 * Single diagnostic event entry captured in debug builds only.
 * Never holds tokens, ciphertext, or message text.
 */
data class AblyDiagnosticEvent(
    val timestampMs: Long,
    val direction: String, // "publish" | "receive"
    val type: String,      // "typing" | "delivered" | "seen" | "msg" | other
    val ok: Boolean,
    val detail: String     // e.g. "OK", "OK (retry)", "40160", "HTTP 403", "timeout"
)

/**
 * Immutable snapshot rendered by the debug-only Ably Diagnostics dialog.
 * Never holds tokens, ciphertext, or message text.
 */
data class AblyDiagnosticsSnapshot(
    val connectionState: String = "initialized",
    val lastErrorCode: Int? = null,
    val lastErrorMessage: String? = null,
    val inboxChannelName: String = "",
    val inboxAttachState: String = "initialized",
    val lastTokenTimeMs: Long? = null,
    val lastTokenStatus: String? = null,
    val peersCount: Int? = null,
    val events: List<AblyDiagnosticEvent> = emptyList()
)

/**
 * Debug-only in-memory ring buffer (max 20 events) for Ably diagnostics.
 * Every mutating entry point is a strict no-op in release builds.
 */
object AblyDiagnosticsStore {
    const val MAX_EVENTS = 20
    private const val MAX_ERROR_MSG_LEN = 140
    private val JWT_LIKE_REGEX = Regex("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]*")
    private val LONG_SECRET_REGEX = Regex("[A-Za-z0-9_\\-+/=]{48,}")

    private val _snapshot = MutableStateFlow(AblyDiagnosticsSnapshot())
    val snapshot: StateFlow<AblyDiagnosticsSnapshot> = _snapshot.asStateFlow()

    fun recordConnectionState(state: String, errorCode: Int?, errorMessage: String?) {
        if (!BuildConfig.DEBUG) return
        val hasError = (errorCode != null && errorCode != 0) || !errorMessage.isNullOrBlank()
        val safeMsg = if (hasError) sanitizeErrorMessage(errorMessage) else null
        val safeCode = if (errorCode != null && errorCode != 0) errorCode else null
        _snapshot.update { prev ->
            prev.copy(
                connectionState = state,
                lastErrorCode = if (hasError) safeCode else prev.lastErrorCode,
                lastErrorMessage = if (hasError) safeMsg else prev.lastErrorMessage
            )
        }
    }

    fun recordChannelState(
        channelName: String,
        attachState: String,
        errorCode: Int? = null,
        errorMessage: String? = null
    ) {
        if (!BuildConfig.DEBUG) return
        val hasError = (errorCode != null && errorCode != 0) || !errorMessage.isNullOrBlank()
        val safeMsg = if (hasError) sanitizeErrorMessage(errorMessage) else null
        val safeCode = if (errorCode != null && errorCode != 0) errorCode else null
        _snapshot.update { prev ->
            prev.copy(
                inboxChannelName = channelName.ifBlank { prev.inboxChannelName },
                inboxAttachState = attachState,
                lastErrorCode = if (hasError) safeCode else prev.lastErrorCode,
                lastErrorMessage = if (hasError) safeMsg else prev.lastErrorMessage
            )
        }
    }

    fun recordTokenFetch(
        timestampMs: Long = System.currentTimeMillis(),
        status: String,
        peersCount: Int? = null
    ) {
        if (!BuildConfig.DEBUG) return
        _snapshot.update { prev ->
            prev.copy(
                lastTokenTimeMs = timestampMs,
                lastTokenStatus = sanitizeErrorMessage(status) ?: status.take(32),
                peersCount = peersCount ?: prev.peersCount
            )
        }
    }

    fun recordEvent(
        direction: String,
        rawEventName: String?,
        ok: Boolean,
        detail: String,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        if (!BuildConfig.DEBUG) return
        val event = AblyDiagnosticEvent(
            timestampMs = timestampMs,
            direction = direction,
            type = mapEventType(rawEventName),
            ok = ok,
            detail = sanitizeErrorMessage(detail) ?: if (ok) "OK" else "error"
        )
        _snapshot.update { prev ->
            prev.copy(events = appendEventBounded(prev.events, event, MAX_EVENTS))
        }
    }

    fun clearEvents() {
        if (!BuildConfig.DEBUG) return
        _snapshot.update { it.copy(events = emptyList(), lastErrorCode = null, lastErrorMessage = null) }
    }

    fun reset() {
        if (!BuildConfig.DEBUG) return
        _snapshot.value = AblyDiagnosticsSnapshot()
    }

    internal fun mapEventType(rawEventName: String?): String {
        val clean = rawEventName?.trim()?.lowercase().orEmpty()
        return when (clean) {
            AblyProtocolHelper.EVENT_TYPING -> "typing"
            AblyProtocolHelper.EVENT_ACK -> "delivered"
            AblyProtocolHelper.EVENT_READ -> "seen"
            AblyProtocolHelper.EVENT_MSG -> "msg"
            "" -> "unknown"
            else -> clean.take(16)
        }
    }

    internal fun appendEventBounded(
        current: List<AblyDiagnosticEvent>,
        event: AblyDiagnosticEvent,
        maxSize: Int = MAX_EVENTS
    ): List<AblyDiagnosticEvent> {
        if (maxSize <= 0) return emptyList()
        val next = ArrayList<AblyDiagnosticEvent>(minOf(current.size + 1, maxSize))
        next.add(event)
        val keep = minOf(current.size, maxSize - 1)
        for (i in 0 until keep) {
            next.add(current[i])
        }
        return next
    }

    internal fun sanitizeErrorMessage(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        val redacted = trimmed
            .replace(JWT_LIKE_REGEX, "[redacted]")
            .replace(LONG_SECRET_REGEX, "[redacted]")
        return if (redacted.length > MAX_ERROR_MSG_LEN) {
            redacted.take(MAX_ERROR_MSG_LEN) + "..."
        } else {
            redacted
        }
    }

    /**
     * Extracts ONLY an integer peer count from an `ably-token` HTTP response.
     * Never stores, logs, or exposes the JWT string or any peer UIDs/channel names.
     */
    internal fun extractPeersCountFromTokenResponse(
        rawJson: String,
        tokenJwt: String?,
        ownUid: String?
    ): Int? {
        val trimmed = rawJson.trim()
        if (trimmed.startsWith("{")) {
            runCatching {
                val obj = JSONObject(trimmed)
                for (key in arrayOf("peers_count", "peer_count", "peersCount")) {
                    if (obj.has(key) && !obj.isNull(key)) {
                        val n = obj.optInt(key, -1)
                        if (n >= 0) return n
                    }
                }
                val peersArr = obj.optJSONArray("peers")
                if (peersArr != null) return peersArr.length()
            }
        }
        return countPublishInboxPeersInJwt(tokenJwt, ownUid)
    }

    private fun countPublishInboxPeersInJwt(tokenJwt: String?, ownUid: String?): Int? {
        val jwt = tokenJwt?.trim().orEmpty()
        val parts = jwt.split('.')
        if (parts.size < 2) return null
        val payloadBytes = decodeBase64Url(parts[1]) ?: return null
        return runCatching {
            val payload = JSONObject(String(payloadBytes, Charsets.UTF_8))
            val capRaw = payload.opt("x-ably-capability") ?: return@runCatching null
            val capObj = when (capRaw) {
                is JSONObject -> capRaw
                is String -> if (capRaw.trim().startsWith("{")) JSONObject(capRaw.trim()) else return@runCatching null
                else -> return@runCatching null
            }
            val ownChannel = AblyProtocolHelper.formatInboxChannel(ownUid.orEmpty())
            var count = 0
            val keys = capObj.keys()
            while (keys.hasNext()) {
                val ch = keys.next().trim()
                if (!ch.startsWith(AblyProtocolHelper.INBOX_PREFIX)) continue
                if (ownChannel.isNotBlank() && ch.equals(ownChannel, ignoreCase = true)) continue
                val ops = capObj.optJSONArray(ch) ?: continue
                if (jsonArrayContainsIgnoreCase(ops, "publish")) {
                    count++
                }
            }
            count
        }.getOrNull()
    }

    private fun jsonArrayContainsIgnoreCase(arr: JSONArray, target: String): Boolean {
        for (i in 0 until arr.length()) {
            val v = arr.optString(i).trim()
            if (v.equals(target, ignoreCase = true) || v == "*") return true
        }
        return false
    }

    private fun decodeBase64Url(input: String): ByteArray? {
        val clean = input.trim().replace('-', '+').replace('_', '/')
        if (clean.isEmpty()) return null
        val rem = clean.length % 4
        if (rem == 1) return null
        val padded = when (rem) {
            2 -> "$clean=="
            3 -> "$clean="
            else -> clean
        }
        val out = ArrayList<Byte>((padded.length * 3) / 4)
        var i = 0
        while (i < padded.length) {
            val c0 = b64Val(padded[i]) ?: return null
            val c1 = b64Val(padded[i + 1]) ?: return null
            val ch2 = padded[i + 2]
            val ch3 = padded[i + 3]
            val c2 = if (ch2 == '=') -1 else b64Val(ch2) ?: return null
            val c3 = if (ch3 == '=') -1 else b64Val(ch3) ?: return null

            val triple = (c0 shl 18) or (c1 shl 12) or ((if (c2 < 0) 0 else c2) shl 6) or (if (c3 < 0) 0 else c3)
            out.add(((triple shr 16) and 0xFF).toByte())
            if (c2 >= 0) out.add(((triple shr 8) and 0xFF).toByte())
            if (c3 >= 0) out.add((triple and 0xFF).toByte())
            i += 4
        }
        return out.toByteArray()
    }

    private fun b64Val(c: Char): Int? = when (c) {
        in 'A'..'Z' -> c - 'A'
        in 'a'..'z' -> c - 'a' + 26
        in '0'..'9' -> c - '0' + 52
        '+' -> 62
        '/' -> 63
        else -> null
    }
}
