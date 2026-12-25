package com.example.security

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.DeviceMetaPayload
import com.example.DeviceSignalsPayload
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.diagnostics.CrashAndErrorReporter
import com.example.repository.DeviceSessionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class DeviceBanState(
    val error: String,      // "account_banned" or "device_banned"
    val scope: String,      // "account" or "device"
    val reason: String? = null,
    val expiresAt: String? = null
) {
    val isDeviceBan: Boolean
        get() = scope.equals("device", ignoreCase = true) ||
            error.equals("device_banned", ignoreCase = true)

    val isPermanent: Boolean
        get() = expiresAt.isNullOrBlank()
}

data class RegisterSignalsOutcome(
    val allowed: Boolean,
    val blocked: Boolean,
    val wouldBlock: Boolean,
    val banState: DeviceBanState? = null
)

data class AdminBanResult(
    val accountBanEnforced: Boolean,
    val noDeviceSignalsRecorded: Boolean,
    val expiresAt: String?,
    val permanent: Boolean
)

data class AdminBanRecord(
    val userId: String,
    val username: String?,
    val profileName: String?,
    val avatarUrl: String?,
    val reason: String?,
    val bannedAt: String?,
    val expiresAt: String?,
    val deviceBanned: Boolean
)

object DeviceBanManager {
    private const val TAG = "DeviceBanManager"
    const val SUPPORT_EMAIL = CrashAndErrorReporter.SUPPORT_EMAIL

    private const val PREFS_NAME = "funkytalk_device_ban_prefs"
    private const val KEY_LAST_SIGNAL_SENT_PREFIX = "last_signal_sent_at_"
    private const val DAILY_INTERVAL_MS = 24L * 60L * 60L * 1000L

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val appStartChecked = AtomicBoolean(false)

    private val _banState = MutableStateFlow<DeviceBanState?>(null)
    val banState: StateFlow<DeviceBanState?> = _banState.asStateFlow()

    fun clearBanState() {
        _banState.value = null
    }

    fun activateBanAndSignOut(context: Context, state: DeviceBanState) {
        _banState.value = state
        val appCtx = context.applicationContext ?: context
        try {
            DeviceSessionRepository.triggerLocalSignOutForRevocation(
                context = appCtx,
                showNotice = false
            )
        } catch (_: Throwable) {}
    }

    /**
     * Parses HTTP 403 account_banned / device_banned responses from Edge Functions or RPCs.
     * Inspects both `error` and `code` JSON fields.
     */
    fun parseBanPayload(httpCode: Int, rawBody: String?): DeviceBanState? {
        if (httpCode != 403 || rawBody.isNullOrBlank()) return null
        return try {
            val json = JSONObject(rawBody)
            val err = json.optString("error", "").trim()
            val code = json.optString("code", "").trim()
            val isAccountBan = err == "account_banned" || code == "account_banned"
            val isDeviceBan = err == "device_banned" || code == "device_banned"
            if (!isAccountBan && !isDeviceBan) return null

            val resolvedError = if (isDeviceBan) "device_banned" else "account_banned"
            val scope = json.optNonBlank("scope") ?: if (isDeviceBan) "device" else "account"
            val reason = json.optNonBlank("reason")
            val expiresAt = json.optNonBlank("expires_at")
            DeviceBanState(
                error = resolvedError,
                scope = scope,
                reason = reason,
                expiresAt = expiresAt
            )
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseRegisterSignalsResponse(rawBody: String?): RegisterSignalsOutcome {
        if (rawBody.isNullOrBlank()) {
            return RegisterSignalsOutcome(allowed = true, blocked = false, wouldBlock = false, banState = null)
        }
        return try {
            val obj = extractFirstJsonObject(rawBody)
                ?: return RegisterSignalsOutcome(allowed = true, blocked = false, wouldBlock = false, banState = null)

            val allowed = obj.optBoolean("allowed", true)
            val blocked = obj.optBoolean("blocked", false)
            val wouldBlock = obj.optBoolean("would_block", false)
            if (allowed) {
                return RegisterSignalsOutcome(
                    allowed = true,
                    blocked = blocked,
                    wouldBlock = wouldBlock,
                    banState = null
                )
            }

            val scope = obj.optNonBlank("scope") ?: "account"
            val err = obj.optNonBlank("error")
                ?: if (scope.equals("device", ignoreCase = true)) "device_banned" else "account_banned"
            val reason = obj.optNonBlank("reason")
            val expiresAt = obj.optNonBlank("expires_at")

            RegisterSignalsOutcome(
                allowed = false,
                blocked = blocked,
                wouldBlock = wouldBlock,
                banState = DeviceBanState(
                    error = err,
                    scope = scope,
                    reason = reason,
                    expiresAt = expiresAt
                )
            )
        } catch (_: Exception) {
            RegisterSignalsOutcome(allowed = true, blocked = false, wouldBlock = false, banState = null)
        }
    }

    internal fun parseMyBanStatusResponse(rawBody: String?): DeviceBanState? {
        if (rawBody.isNullOrBlank()) return null
        return try {
            val obj = extractFirstJsonObject(rawBody) ?: return null
            val accountBanned = obj.optBoolean("account_banned", false)
            if (!accountBanned) return null
            val scope = obj.optNonBlank("scope") ?: "account"
            val reason = obj.optNonBlank("reason")
            val expiresAt = obj.optNonBlank("expires_at")
            DeviceBanState(
                error = if (scope.equals("device", ignoreCase = true)) "device_banned" else "account_banned",
                scope = scope,
                reason = reason,
                expiresAt = expiresAt
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Runs once on app start when an authenticated session is stored:
     * 1) Calls get_my_ban_status()
     * 2) Calls register_device_signals() respecting the daily throttle
     */
    suspend fun checkAppStartBanAndSignals(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        if (_banState.value != null) return@withContext
        if (!SupabaseSessionManager.hasStoredAccount(appCtx)) return@withContext
        if (!appStartChecked.compareAndSet(false, true)) return@withContext

        try {
            val uid = SupabaseSessionManager.ensureActiveSession(appCtx)
            if (_banState.value != null || uid.isNullOrBlank()) return@withContext

            val auth = SupabaseSessionManager.getAuthenticatedBearerToken(appCtx) ?: return@withContext
            try {
                val statusRes = SupabaseClient.api.getMyBanStatusRpc(auth = auth, body = emptyMap())
                if (statusRes.isSuccessful) {
                    val banned = parseMyBanStatusResponse(statusRes.body()?.string())
                    if (banned != null) {
                        activateBanAndSignOut(appCtx, banned)
                        return@withContext
                    }
                } else if (statusRes.code() == 403) {
                    val errStr = try { statusRes.errorBody()?.string() } catch (_: Exception) { null }
                    parseBanPayload(403, errStr)?.let { banned ->
                        activateBanAndSignOut(appCtx, banned)
                        return@withContext
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "get_my_ban_status note: ${e.javaClass.simpleName}")
                }
            }

            if (_banState.value == null) {
                registerDeviceSignals(appCtx, force = false)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "checkAppStartBanAndSignals error: ${e.javaClass.simpleName}")
            }
        }
    }

    /**
     * Calls register_device_signals(p_signals, p_meta).
     * When [force] is true (e.g. after every interactive login), bypasses the 24h throttle.
     * Optional [bearerAuthOverride] and [userIdOverride] prevent re-entering refreshMutex when
     * invoked directly after minting a fresh session token.
     */
    suspend fun registerDeviceSignals(
        context: Context,
        force: Boolean = false,
        bearerAuthOverride: String? = null,
        userIdOverride: String? = null
    ): RegisterSignalsOutcome = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        if (_banState.value != null) {
            return@withContext RegisterSignalsOutcome(
                allowed = false,
                blocked = true,
                wouldBlock = true,
                banState = _banState.value
            )
        }

        try {
            val uid = userIdOverride?.takeIf { it.isNotBlank() }
                ?: SupabaseSessionManager.ensureActiveSession(appCtx)
                ?: return@withContext RegisterSignalsOutcome(allowed = true, blocked = false, wouldBlock = false)
            val auth = bearerAuthOverride?.takeIf { it.isNotBlank() }
                ?: SupabaseSessionManager.getAuthenticatedBearerToken(appCtx)
                ?: return@withContext RegisterSignalsOutcome(allowed = true, blocked = false, wouldBlock = false)

            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!force) {
                val lastSent = prefs.getLong(KEY_LAST_SIGNAL_SENT_PREFIX + uid, 0L)
                if (lastSent > 0L && (System.currentTimeMillis() - lastSent) < DAILY_INTERVAL_MS) {
                    return@withContext RegisterSignalsOutcome(allowed = true, blocked = false, wouldBlock = false)
                }
            }

            val signals = DeviceSignalsCollector.collectSignals(appCtx)
            val meta = DeviceSignalsCollector.collectMeta(appCtx)
            val requestBody = buildRegisterSignalsRequestBody(signals, meta)

            val response = SupabaseClient.api.registerDeviceSignalsRpc(
                auth = auth,
                body = requestBody
            )

            if (response.isSuccessful) {
                val outcome = parseRegisterSignalsResponse(response.body()?.string())
                if (!outcome.allowed && outcome.banState != null) {
                    activateBanAndSignOut(appCtx, outcome.banState)
                } else {
                    prefs.edit().putLong(KEY_LAST_SIGNAL_SENT_PREFIX + uid, System.currentTimeMillis()).apply()
                }
                return@withContext outcome
            } else {
                val errBody = try { response.errorBody()?.string() } catch (_: Exception) { null }
                val ban = parseBanPayload(response.code(), errBody)
                if (ban != null) {
                    activateBanAndSignOut(appCtx, ban)
                    return@withContext RegisterSignalsOutcome(
                        allowed = false,
                        blocked = true,
                        wouldBlock = true,
                        banState = ban
                    )
                }
                if (BuildConfig.DEBUG) {
                    Log.w(TAG, "register_device_signals HTTP ${response.code()}")
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "register_device_signals exception: ${e.javaClass.simpleName}")
            }
        }
        RegisterSignalsOutcome(allowed = true, blocked = false, wouldBlock = false)
    }

    internal fun buildRegisterSignalsRequestBody(
        signals: DeviceSignalsPayload,
        meta: DeviceMetaPayload
    ): RequestBody {
        val signalsJson = JSONObject().apply {
            signals.widevine_id?.let { put("widevine_id", it) }
            signals.android_id?.let { put("android_id", it) }
            signals.device_key?.let { put("device_key", it) }
        }
        val metaJson = JSONObject().apply {
            meta.brand?.let { put("brand", it) }
            meta.model?.let { put("model", it) }
            meta.os_version?.let { put("os_version", it) }
            meta.app_version?.let { put("app_version", it) }
            meta.is_emulator?.let { put("is_emulator", it) }
            meta.is_cloned?.let { put("is_cloned", it) }
            meta.sig_mismatch?.let { put("sig_mismatch", it) }
        }
        val payload = JSONObject().apply {
            put("p_signals", signalsJson)
            put("p_meta", metaJson)
        }
        return payload.toString().toRequestBody(JSON_MEDIA_TYPE)
    }

    suspend fun adminBanUser(
        context: Context,
        targetUserId: String,
        durationHours: Int?,
        reason: String?,
        banAccount: Boolean,
        banDevice: Boolean
    ): Result<AdminBanResult> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val auth = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(IllegalStateException("Not authenticated"))

            val jsonBody = JSONObject().apply {
                put("p_target_user_id", targetUserId)
                if (durationHours == null) {
                    put("p_duration_hours", JSONObject.NULL)
                } else {
                    put("p_duration_hours", durationHours)
                }
                val cleanReason = reason?.trim()?.takeIf { it.isNotEmpty() }
                if (cleanReason == null) {
                    put("p_reason", JSONObject.NULL)
                } else {
                    put("p_reason", cleanReason)
                }
                put("p_ban_account", banAccount)
                put("p_ban_device", banDevice)
            }

            val response = SupabaseClient.api.adminBanUserRpc(
                auth = auth,
                body = jsonBody.toString().toRequestBody(JSON_MEDIA_TYPE)
            )
            if (response.isSuccessful) {
                val parsed = parseAdminBanResult(response.body()?.string(), durationHours == null)
                Result.success(parsed)
            } else {
                val errBody = try { response.errorBody()?.string() } catch (_: Exception) { null }
                Result.failure(IllegalStateException(formatAdminBanError(errBody, response.code())))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(IllegalStateException(com.example.util.ErrorMapper.map(e)))
        }
    }

    suspend fun adminListBans(context: Context): Result<List<AdminBanRecord>> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val auth = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(IllegalStateException("Not authenticated"))

            val response = SupabaseClient.api.adminListBansRpc(auth = auth, body = emptyMap())
            if (response.isSuccessful) {
                Result.success(parseAdminBanList(response.body()?.string()))
            } else {
                val errBody = try { response.errorBody()?.string() } catch (_: Exception) { null }
                Result.failure(IllegalStateException(formatAdminBanError(errBody, response.code())))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(IllegalStateException(com.example.util.ErrorMapper.map(e)))
        }
    }

    suspend fun adminUnbanUser(context: Context, targetUserId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
            val auth = SupabaseSessionManager.getAuthenticatedBearerToken(context)
                ?: return@withContext Result.failure(IllegalStateException("Not authenticated"))

            val response = SupabaseClient.api.adminUnbanUserRpc(
                auth = auth,
                body = mapOf("p_target_user_id" to targetUserId)
            )
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                val errBody = try { response.errorBody()?.string() } catch (_: Exception) { null }
                Result.failure(IllegalStateException(formatAdminBanError(errBody, response.code())))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(IllegalStateException(com.example.util.ErrorMapper.map(e)))
        }
    }

    internal fun parseAdminBanResult(rawBody: String?, requestedPermanent: Boolean): AdminBanResult {
        val obj = extractFirstJsonObject(rawBody) ?: JSONObject()
        val enforced = if (obj.has("account_ban_enforced")) {
            obj.optBoolean("account_ban_enforced", false)
        } else {
            false
        }
        val noSignals = obj.optBoolean("no_device_signals_recorded", false)
        val expiresAt = obj.optNonBlank("expires_at")
        val permanent = obj.optBoolean("permanent", requestedPermanent && expiresAt == null)
        return AdminBanResult(
            accountBanEnforced = enforced,
            noDeviceSignalsRecorded = noSignals,
            expiresAt = expiresAt,
            permanent = permanent
        )
    }

    internal fun parseAdminBanList(rawBody: String?): List<AdminBanRecord> {
        val trimmed = rawBody?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "null" || trimmed == "[]") return emptyList()
        val arr = try {
            when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(trimmed)
                    obj.optJSONArray("bans") ?: obj.optJSONArray("items") ?: JSONArray().apply { put(obj) }
                }
                else -> return emptyList()
            }
        } catch (_: Exception) {
            return emptyList()
        }

        val out = ArrayList<AdminBanRecord>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val uid = item.optNonBlank("user_id")
                ?: item.optNonBlank("target_user_id")
                ?: item.optNonBlank("auth_user_id")
                ?: item.optNonBlank("id")
                ?: continue
            val username = item.optNonBlank("username")
            val profileName = item.optNonBlank("profile_name")
                ?: item.optNonBlank("display_name")
                ?: item.optNonBlank("name")
            val avatarUrl = item.optNonBlank("avatar_url") ?: item.optNonBlank("avatar")
            val reason = item.optNonBlank("reason")
            val bannedAt = item.optNonBlank("created_at")
                ?: item.optNonBlank("banned_at")
                ?: item.optNonBlank("since")
                ?: item.optNonBlank("started_at")
            val expiresAt = item.optNonBlank("expires_at")
            val deviceBanned = item.optBoolean("device_banned", false) ||
                item.optBoolean("has_device_ban", false) ||
                item.optBoolean("ban_device", false) ||
                item.optInt("device_signals_count", 0) > 0 ||
                item.optInt("banned_device_count", 0) > 0

            out.add(
                AdminBanRecord(
                    userId = uid,
                    username = username,
                    profileName = profileName,
                    avatarUrl = avatarUrl,
                    reason = reason,
                    bannedAt = bannedAt,
                    expiresAt = expiresAt,
                    deviceBanned = deviceBanned
                )
            )
        }
        return out
    }

    internal fun formatAdminBanOutcome(result: AdminBanResult): String {
        return when {
            !result.accountBanEnforced ->
                "Ban saved, but ban enforcement is not switched on yet."
            result.noDeviceSignalsRecorded ->
                "No device recorded for this user yet, only the account was banned."
            !result.expiresAt.isNullOrBlank() ->
                "Banned until ${formatBanTimestamp(result.expiresAt)}"
            else ->
                "Permanently banned"
        }
    }

    internal fun formatAdminBanError(rawErrorBody: String?, httpCode: Int = 0): String {
        val raw = rawErrorBody.orEmpty()
        var message = ""
        try {
            val json = JSONObject(raw)
            message = listOfNotNull(
                json.optNonBlank("message"),
                json.optNonBlank("error"),
                json.optNonBlank("code"),
                json.optNonBlank("details")
            ).joinToString(" ")
        } catch (_: Exception) {
            message = raw
        }
        val combined = "$message $raw".lowercase()
        return when {
            combined.contains("admin_required") ->
                "Admin permission is required for this action."
            combined.contains("cannot_ban_self") ->
                "You cannot ban your own account."
            combined.contains("cannot_ban_admin") ->
                "Admin and superadmin accounts cannot be banned."
            combined.contains("nothing_to_ban") ->
                "Enable at least one ban target (account or device)."
            combined.contains("target_user_not_found") ->
                "Target user was not found."
            combined.contains("duration_must_be_1_to_87600_hours_or_null_for_permanent") ->
                "Duration must be 1 to 87,600 hours, or Permanent."
            httpCode == 401 ->
                "Session expired. Please sign in again."
            httpCode == 403 ->
                "You do not have permission to manage bans."
            else ->
                "Could not update ban status (${if (httpCode > 0) "HTTP $httpCode" else "error"})."
        }
    }

    fun formatBanTimestamp(iso: String?): String {
        val instant = parseTimestamp(iso) ?: return iso?.trim().orEmpty()
        return try {
            val zdt = instant.atZone(ZoneId.systemDefault())
            DateTimeFormatter
                .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(Locale.getDefault())
                .format(zdt)
        } catch (_: Exception) {
            iso?.trim().orEmpty()
        }
    }

    private fun parseTimestamp(raw: String?): Instant? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) } ?: return null
        try {
            return Instant.parse(trimmed)
        } catch (_: Exception) {}
        try {
            return OffsetDateTime.parse(trimmed).toInstant()
        } catch (_: Exception) {}

        var normalized = trimmed.replaceFirst(' ', 'T')
        val shortTzRegex = Regex("([+-]\\d{2})$")
        val compactTzRegex = Regex("([+-]\\d{2})(\\d{2})$")
        normalized = when {
            shortTzRegex.containsMatchIn(normalized) -> normalized.replace(shortTzRegex, "$1:00")
            compactTzRegex.containsMatchIn(normalized) -> normalized.replace(compactTzRegex, "$1:$2")
            else -> normalized
        }
        return try {
            OffsetDateTime.parse(normalized).toInstant()
        } catch (_: Exception) {
            null
        }
    }

    private fun extractFirstJsonObject(rawBody: String?): JSONObject? {
        val trimmed = rawBody?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "null" || trimmed == "[]") return null
        return try {
            when {
                trimmed.startsWith("{") -> JSONObject(trimmed)
                trimmed.startsWith("[") -> {
                    val arr = JSONArray(trimmed)
                    if (arr.length() > 0) arr.optJSONObject(0) else null
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun JSONObject.optNonBlank(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key, "").trim()
        return value.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }
}
