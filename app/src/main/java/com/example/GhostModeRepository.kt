package com.example

import android.content.Context
import android.util.Log
import com.example.util.networkOnlyExceptionHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

data class GhostModeState(
    val featureEnabled: Boolean = false,
    val requiresVip: Boolean = false,
    val canUse: Boolean = false,
    val enabled: Boolean = false,
    val active: Boolean = false,
    val since: String? = null
)

sealed class GhostModeSetResult {
    data class Success(val state: GhostModeState) : GhostModeSetResult()
    data object VipRequired : GhostModeSetResult()
    data object GhostDisabled : GhostModeSetResult()
    data object Unauthenticated : GhostModeSetResult()
    data class Error(val message: String) : GhostModeSetResult()
}

/**
 * Manages Ghost Mode state from Supabase RPCs (`get_my_ghost_mode`, `set_ghost_mode`).
 *
 * Rules:
 * - Never calls `go_offline()`: server-side masking keeps host/voice-room online logic truthful.
 * - When `active == true`, suppresses outbound Ably presence, typing indicators, and read receipts.
 * - Caches last valid state per user ID so cold start & offline transitions fail safe without user bleed.
 */
object GhostModeRepository {
    private const val TAG = "GhostModeRepository"
    private const val PREFS_NAME = "ghost_mode_cache"
    private const val KEY_UID = "cached_uid"
    private const val KEY_RAW_JSON = "cached_raw_json"
    private const val RPC_TIMEOUT_MS = 5000L

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + networkOnlyExceptionHandler(TAG)
    )
    private val mutex = Mutex()

    @Volatile
    private var initializedForUid: String? = null

    private val _state = MutableStateFlow(GhostModeState())
    val state: StateFlow<GhostModeState> = _state.asStateFlow()

    private val _fadeTriggerSeq = MutableStateFlow(0)
    val fadeTriggerSeq: StateFlow<Int> = _fadeTriggerSeq.asStateFlow()

    fun init(context: Context) {
        val appCtx = context.applicationContext
        val currentUid = SupabaseSessionManager.getUserId(appCtx)?.trim().orEmpty()
        if (currentUid.isBlank()) {
            initializedForUid = null
            _state.value = GhostModeState()
            return
        }
        if (initializedForUid == currentUid) return
        synchronized(this) {
            if (initializedForUid == currentUid) return
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cachedUid = prefs.getString(KEY_UID, "").orEmpty()
            val cachedJson = prefs.getString(KEY_RAW_JSON, "").orEmpty()
            val parsed = if (cachedUid.equals(currentUid, ignoreCase = true) && cachedJson.isNotBlank()) {
                parseGhostModeJson(cachedJson)
            } else {
                null
            }
            _state.value = parsed ?: GhostModeState()
            initializedForUid = currentUid
        }
    }

    fun refreshAsync(context: Context) {
        val appCtx = context.applicationContext
        init(appCtx)
        if (SupabaseSessionManager.getUserId(appCtx).isNullOrBlank()) return
        scope.launch {
            refresh(appCtx)
        }
    }

    suspend fun refresh(context: Context): GhostModeState = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        init(appCtx)
        val currentUid = SupabaseSessionManager.getUserId(appCtx)?.trim().orEmpty()
        if (currentUid.isBlank()) {
            _state.value = GhostModeState()
            return@withContext _state.value
        }
        mutex.withLock {
            val fetched = withTimeoutOrNull(RPC_TIMEOUT_MS) {
                try {
                    SupabaseSessionManager.ensureActiveSession(appCtx)
                    val bearer = SupabaseSessionManager.getAuthenticatedBearerToken(appCtx)
                        ?: return@withTimeoutOrNull null
                    val response = SupabaseClient.api.getMyGhostModeRpc(
                        apiKey = BuildConfig.SUPABASE_ANON_KEY,
                        auth = bearer
                    )
                    if (!response.isSuccessful) {
                        if (BuildConfig.DEBUG) {
                            Log.w(TAG, "get_my_ghost_mode returned HTTP ${response.code()}")
                        }
                        return@withTimeoutOrNull null
                    }
                    val raw = response.body()?.string()?.trim().orEmpty()
                    val parsed = parseGhostModeJson(raw) ?: return@withTimeoutOrNull null
                    cacheAndPublish(appCtx, currentUid, raw, parsed)
                    parsed
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    if (BuildConfig.DEBUG) {
                        Log.w(TAG, "refresh failed: ${e.javaClass.simpleName}: ${e.message}")
                    }
                    null
                }
            }
            fetched ?: _state.value
        }
    }

    suspend fun setEnabled(context: Context, enabled: Boolean): GhostModeSetResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        init(appCtx)
        val currentUid = SupabaseSessionManager.getUserId(appCtx)?.trim().orEmpty()
        if (currentUid.isBlank()) {
            return@withContext GhostModeSetResult.Unauthenticated
        }
        mutex.withLock {
            val wasActive = _state.value.active
            val result = withTimeoutOrNull(RPC_TIMEOUT_MS) {
                try {
                    SupabaseSessionManager.ensureActiveSession(appCtx)
                    val bearer = SupabaseSessionManager.getAuthenticatedBearerToken(appCtx)
                        ?: return@withTimeoutOrNull GhostModeSetResult.Unauthenticated
                    val response = SupabaseClient.api.setGhostModeRpc(
                        apiKey = BuildConfig.SUPABASE_ANON_KEY,
                        auth = bearer,
                        body = mapOf("p_enabled" to enabled)
                    )
                    if (response.isSuccessful) {
                        val raw = response.body()?.string()?.trim().orEmpty()
                        val parsed = parseGhostModeJson(raw)
                        if (parsed != null) {
                            cacheAndPublish(appCtx, currentUid, raw, parsed)
                            if (parsed.active && !wasActive) {
                                _fadeTriggerSeq.value = _fadeTriggerSeq.value + 1
                            }
                            GhostModeSetResult.Success(parsed)
                        } else {
                            GhostModeSetResult.Error("Invalid Ghost mode response")
                        }
                    } else {
                        val errBody = runCatching { response.errorBody()?.string() }.getOrNull()
                        val mapped = parseSetGhostModeError(response.code(), errBody)
                        if (mapped == GhostModeSetResult.VipRequired) {
                            val current = _state.value
                            if (current.active || current.canUse) {
                                _state.value = current.copy(
                                    requiresVip = true,
                                    canUse = false,
                                    active = false
                                )
                            }
                        } else if (mapped == GhostModeSetResult.GhostDisabled) {
                            _state.value = _state.value.copy(
                                featureEnabled = false,
                                active = false
                            )
                        }
                        mapped
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    if (BuildConfig.DEBUG) {
                        Log.w(TAG, "set_ghost_mode failed: ${e.javaClass.simpleName}: ${e.message}")
                    }
                    GhostModeSetResult.Error(e.message ?: "Unable to update Ghost mode")
                }
            }
            result ?: GhostModeSetResult.Error("Ghost mode request timed out")
        }
    }

    fun resetForLogout(context: Context? = null) {
        initializedForUid = null
        _state.value = GhostModeState()
        _fadeTriggerSeq.value = 0
        if (context != null) {
            runCatching {
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .apply()
            }
        }
    }

    fun isGhostActive(): Boolean = _state.value.active

    fun shouldSuppressAblyPresence(active: Boolean = _state.value.active): Boolean = active

    fun shouldSuppressTypingIndicator(active: Boolean = _state.value.active): Boolean = active

    fun shouldSuppressReadReceipts(active: Boolean = _state.value.active): Boolean = active

    fun applyBootstrapJson(context: Context, uid: String, rawJson: String): Boolean {
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return false
        val parsed = parseGhostModeJson(rawJson) ?: return false
        cacheAndPublish(context.applicationContext, cleanUid, rawJson, parsed)
        return true
    }

    internal fun setStateForTest(newState: GhostModeState) {
        _state.value = newState
    }

    private fun cacheAndPublish(
        appCtx: Context,
        uid: String,
        rawJson: String,
        parsed: GhostModeState
    ) {
        initializedForUid = uid
        _state.value = parsed
        runCatching {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_UID, uid)
                .putString(KEY_RAW_JSON, rawJson)
                .apply()
        }
    }

    internal fun parseGhostModeJson(raw: String?): GhostModeState? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank() || !trimmed.startsWith("{")) return null
        return try {
            val obj = JSONObject(trimmed)
            val sinceRaw = if (obj.isNull("since")) null else obj.optString("since", "").trim().ifBlank { null }
            GhostModeState(
                featureEnabled = obj.optBoolean("feature_enabled", false),
                requiresVip = obj.optBoolean("requires_vip", false),
                canUse = obj.optBoolean("can_use", false),
                enabled = obj.optBoolean("enabled", false),
                active = obj.optBoolean("active", false),
                since = sinceRaw
            )
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseSetGhostModeError(statusCode: Int, errorBody: String?): GhostModeSetResult {
        val raw = errorBody?.trim().orEmpty()
        val msg = runCatching {
            if (raw.startsWith("{")) {
                val obj = JSONObject(raw)
                listOf(
                    obj.optString("message", ""),
                    obj.optString("details", ""),
                    obj.optString("hint", "")
                ).joinToString(" ").trim()
            } else {
                raw
            }
        }.getOrDefault(raw).lowercase()

        return when {
            msg.contains("vip_required") -> GhostModeSetResult.VipRequired
            msg.contains("ghost_disabled") -> GhostModeSetResult.GhostDisabled
            msg.contains("unauthenticated") || statusCode == 401 -> GhostModeSetResult.Unauthenticated
            else -> GhostModeSetResult.Error(raw.ifBlank { "HTTP $statusCode" })
        }
    }
}
