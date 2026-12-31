package com.example.voice

import android.content.Context
import android.util.Log
import com.example.GetRoomTokenResponse
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory cache for voice room RTC tokens with a TTL strictly under 1 hour,
 * plus persistence for the last known Agora app_id so the engine can be
 * pre-warmed before the user taps a room.
 *
 * Security notes:
 * - Never logs raw token values.
 * - Keyed by (roomId, userId, normalizedRole) so role changes always fetch a fresh token.
 */
object VoiceRoomTokenCache {
    private const val TAG = "VoiceRoomTokenCache"
    private const val PREFS_NAME = "agora_voice_prefs"
    private const val KEY_LAST_APP_ID = "last_agora_app_id"

    // 50 minutes — safely under Agora's 60-minute token expiration window.
    const val TOKEN_CACHE_TTL_MS = 50L * 60L * 1000L

    private data class CachedToken(
        val response: GetRoomTokenResponse,
        val normalizedRole: String,
        val cachedAtMs: Long
    )

    private val cache = ConcurrentHashMap<String, CachedToken>()

    @Volatile
    private var cachedAppId: String? = null

    fun normalizeRole(role: String?): String {
        return when (role?.trim()?.lowercase()) {
            "host", "speaker", "publisher", "broadcaster" -> "publisher"
            else -> "listener"
        }
    }

    private fun key(roomId: String, userId: String, role: String?): String {
        return "${roomId.trim()}|${userId.trim()}|${normalizeRole(role)}"
    }

    /**
     * Returns a cached token if it exists for the exact (roomId, userId, role)
     * and is younger than [TOKEN_CACHE_TTL_MS].
     */
    fun getValidToken(roomId: String, userId: String, role: String?): GetRoomTokenResponse? {
        if (roomId.isBlank() || userId.isBlank()) return null
        val normRole = normalizeRole(role)
        val cacheKey = key(roomId, userId, normRole)
        val entry = cache[cacheKey] ?: return null
        val ageMs = System.currentTimeMillis() - entry.cachedAtMs
        val rawToken = entry.response.token ?: entry.response.rtc_token
        if (ageMs < 0L || ageMs >= TOKEN_CACHE_TTL_MS || rawToken.isNullOrBlank()) {
            cache.remove(cacheKey)
            Log.d(TAG, "Cached token expired/invalidated for room=$roomId role=$normRole ageMs=$ageMs")
            return null
        }
        Log.d(TAG, "Cache HIT for room=$roomId role=$normRole ageSec=${ageMs / 1000L}")
        return entry.response
    }

    /**
     * Stores a token response under the resolved publish capability role
     * (never caches a listener token under publisher or vice versa).
     */
    fun putToken(
        roomId: String,
        userId: String,
        requestedRole: String?,
        response: GetRoomTokenResponse,
        context: Context? = null
    ) {
        if (roomId.isBlank() || userId.isBlank()) return
        val rawToken = response.token ?: response.rtc_token
        if (rawToken.isNullOrBlank()) return

        val resolvedRole = if (response.can_publish) "publisher" else "listener"
        val cacheKey = key(roomId, userId, resolvedRole)
        cache[cacheKey] = CachedToken(
            response = response,
            normalizedRole = resolvedRole,
            cachedAtMs = System.currentTimeMillis()
        )
        // If server returned a role opposite to what was previously cached, evict the stale role.
        val otherRole = if (resolvedRole == "publisher") "listener" else "publisher"
        cache.remove(key(roomId, userId, otherRole))

        Log.d(TAG, "Cached token for room=$roomId reqRole=${normalizeRole(requestedRole)} resolvedRole=$resolvedRole")

        val appId = response.app_id?.trim().orEmpty()
        if (appId.isNotEmpty()) {
            persistAppId(context, appId)
        }
    }

    fun invalidateUser(roomId: String, userId: String) {
        if (roomId.isBlank() || userId.isBlank()) return
        cache.remove(key(roomId, userId, "publisher"))
        cache.remove(key(roomId, userId, "listener"))
    }

    fun invalidateRoom(roomId: String?) {
        if (roomId.isNullOrBlank()) return
        val prefix = "${roomId.trim()}|"
        cache.keys.removeIf { it.startsWith(prefix) }
    }

    fun clearAll() {
        cache.clear()
    }

    fun persistAppId(context: Context?, appId: String) {
        val clean = appId.trim()
        if (clean.isEmpty()) return
        cachedAppId = clean
        if (context != null) {
            try {
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_APP_ID, clean)
                    .apply()
            } catch (_: Exception) {}
        }
    }

    fun getCachedAppId(context: Context?): String? {
        cachedAppId?.takeIf { it.isNotBlank() }?.let { return it }
        if (context != null) {
            try {
                val saved = context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(KEY_LAST_APP_ID, null)
                    ?.trim()
                if (!saved.isNullOrEmpty()) {
                    cachedAppId = saved
                    return saved
                }
            } catch (_: Exception) {}
        }
        return null
    }
}
