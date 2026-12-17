package com.example.diagnostics

import android.content.Context
import android.os.Build
import android.util.Log
import android.app.Application
import com.example.ActiveUserManager
import com.example.AppFlagsRepository
import com.example.BuildConfig
import com.example.SupabaseSessionManager
import com.example.ui.components.AppNetworkManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Persistent ring-buffer diagnostic logger for Chat Backup & Restore.
 *
 * Security invariants:
 * - Never persists raw passwords, backup keys, JWTs, or presigned upload/download URLs.
 * - Redacts Bearer tokens, JWTs, emails, and key/secret/url query parameters before writing.
 */
object RestoreDiagnosticLogStore {
    private const val TAG = "FT_RESTORE"
    private const val PREFS_NAME = "funky_restore_diag_logs_v1"
    private const val KEY_LOGS_JSON = "restore_logs_json"
    private const val KEY_SESSION_META = "restore_session_meta"
    private const val KEY_LAST_ERROR = "restore_last_error"
    private const val KEY_LAST_TIMED_OUT = "restore_last_timed_out"
    private const val KEY_SESSION_START_MS = "restore_session_start_ms"
    private const val MAX_LINES = 140

    private val lock = Any()
    private val lineBuffer = ArrayDeque<String>(MAX_LINES)

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _lastErrorSummary = MutableStateFlow<String?>(null)
    val lastErrorSummary: StateFlow<String?> = _lastErrorSummary.asStateFlow()

    private val _lastTimedOut = MutableStateFlow(false)
    val lastTimedOut: StateFlow<Boolean> = _lastTimedOut.asStateFlow()

    @Volatile
    private var loadedFromDisk = false

    @Volatile
    private var sessionStartMs: Long = 0L

    @Volatile
    private var sessionMeta: String = ""

    private val bearerRegex = Regex("(?i)Bearer\\s+[A-Za-z0-9._\\-~+/]+=*")
    private val jwtRegex = Regex("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}")
    private val urlSignatureRegex = Regex("(?i)https?://[^\\s]+?(X-Amz-|Authorization|token|signature|sig)[^\\s]*")
    private val emailRegex = Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}")
    private val secretParamRegex = Regex("(?i)(backup_key|master_key|vault_key|password|pin|passphrase|access_token|refresh_token|session_token|auth_token|token|apikey|secret)\\s*[=:]\\s*[^\\s,;]+")

    fun ensureLoaded(context: Context) {
        if (loadedFromDisk) return
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (loadedFromDisk) return
            loadedFromDisk = true
            runCatching {
                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                sessionMeta = prefs.getString(KEY_SESSION_META, "").orEmpty()
                sessionStartMs = prefs.getLong(KEY_SESSION_START_MS, 0L)
                _lastErrorSummary.value = prefs.getString(KEY_LAST_ERROR, null)?.takeIf { it.isNotBlank() }
                _lastTimedOut.value = prefs.getBoolean(KEY_LAST_TIMED_OUT, false)
                val raw = prefs.getString(KEY_LOGS_JSON, null)
                if (!raw.isNullOrBlank()) {
                    val arr = JSONArray(raw)
                    lineBuffer.clear()
                    for (i in 0 until arr.length()) {
                        val line = arr.optString(i, "")
                        if (line.isNotBlank()) {
                            if (lineBuffer.size >= MAX_LINES) lineBuffer.removeFirst()
                            lineBuffer.addLast(line)
                        }
                    }
                    _logs.value = lineBuffer.toList()
                }
            }
        }
    }

    fun startSession(
        context: Context,
        providerId: String,
        clearPrevious: Boolean = true
    ) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        val now = System.currentTimeMillis()
        val flags = runCatching { AppFlagsRepository.flags.value }.getOrNull()
        val online = runCatching { AppNetworkManager.isOnline.value }.getOrDefault(false)
        val uidPresent = !ActiveUserManager.getActiveUid(appCtx).isNullOrBlank() ||
            !SupabaseSessionManager.getUserId(appCtx).isNullOrBlank()
        val hasBearer = !SupabaseSessionManager.getAuthenticatedBearerToken(appCtx).isNullOrBlank()

        val meta = "provider=$providerId | zeroPin=${flags?.zeroPinBackupEnabled ?: false} | " +
            "cloudEnabled=${flags?.cloudBackupEnabled ?: false} | online=$online | " +
            "uidPresent=$uidPresent | authTokenPresent=$hasBearer | " +
            "sdk=${Build.VERSION.SDK_INT} | app=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE})"

        synchronized(lock) {
            if (clearPrevious) {
                lineBuffer.clear()
            }
            sessionStartMs = now
            sessionMeta = sanitize(meta)
            _lastErrorSummary.value = null
            _lastTimedOut.value = false
            appendLocked(appCtx, "SESSION", "Restore started ($meta)", persist = true)
            runCatching {
                appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_SESSION_META, sessionMeta)
                    .putLong(KEY_SESSION_START_MS, sessionStartMs)
                    .remove(KEY_LAST_ERROR)
                    .putBoolean(KEY_LAST_TIMED_OUT, false)
                    .apply()
            }
        }
    }

    fun append(
        context: Context?,
        stage: String,
        detail: String,
        isError: Boolean = false,
        throwable: Throwable? = null
    ) {
        val appCtx = context?.applicationContext
        if (appCtx != null) ensureLoaded(appCtx)

        val cleanStage = sanitize(stage).uppercase(Locale.US).take(22).ifBlank { "STEP" }
        val cleanDetail = sanitize(detail).take(320)
        val fullDetail = buildString {
            append(cleanDetail)
            if (throwable != null) {
                val tName = throwable.javaClass.simpleName
                val tMsg = sanitize(throwable.message.orEmpty()).take(160)
                if (isNotEmpty()) append(" | ")
                append(tName)
                if (tMsg.isNotBlank()) append(": ").append(tMsg)
            }
        }

        if (isError) {
            Log.e(TAG, "[$cleanStage] $fullDetail", throwable)
        } else {
            Log.i(TAG, "[$cleanStage] $fullDetail")
        }

        synchronized(lock) {
            appendLocked(appCtx, cleanStage, fullDetail, persist = true)
        }

        if (appCtx != null) {
            runCatching {
                CrashAndErrorReporter.recordBreadcrumb(
                    category = "RESTORE",
                    detail = "[$cleanStage] $fullDetail",
                    persistImmediately = isError
                )
            }
        }
    }

    fun recordFailureAndReport(
        context: Context,
        stage: String,
        errorMessage: String,
        throwable: Throwable? = null,
        timedOut: Boolean = false,
        lastPercent: Int = 0
    ) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        val cleanErr = sanitize(errorMessage).take(400).ifBlank { "Chat restore failed" }
        append(
            context = appCtx,
            stage = if (timedOut) "TIMEOUT_5M" else "FAIL_$stage",
            detail = "percent=$lastPercent% error=$cleanErr",
            isError = true,
            throwable = throwable
        )
        synchronized(lock) {
            _lastErrorSummary.value = cleanErr
            _lastTimedOut.value = timedOut
            runCatching {
                appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_ERROR, cleanErr)
                    .putBoolean(KEY_LAST_TIMED_OUT, timedOut)
                    .commit()
            }
        }

        val logTail = _logs.value.takeLast(25).joinToString("\n")
        runCatching {
            (appCtx as? Application)?.let { CrashAndErrorReporter.install(it) }
            CrashAndErrorReporter.recordRoomOrGameVerbose(
                isError = true,
                category = "RESTORE",
                source = "ChatRestore/$stage",
                message = if (timedOut) "[5m Watchdog Timeout at $lastPercent%] $cleanErr" else cleanErr,
                detail = buildString {
                    if (sessionMeta.isNotBlank()) appendLine(sessionMeta)
                    appendLine("Last Percent: $lastPercent%")
                    if (logTail.isNotBlank()) {
                        appendLine("Restore Logs:")
                        append(logTail)
                    }
                },
                throwable = throwable,
                showBanner = false
            )
        }
    }

    fun buildReportText(
        context: Context,
        currentError: String? = null
    ): String {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sb = StringBuilder()
        sb.appendLine("FunkyTalk Chat Restore Error Report")
        sb.appendLine("Generated: ${fmt.format(Date())}")
        sb.appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
        if (sessionMeta.isNotBlank()) {
            sb.appendLine("Session: $sessionMeta")
        }
        val err = currentError?.takeIf { it.isNotBlank() } ?: _lastErrorSummary.value
        if (!err.isNullOrBlank()) {
            sb.appendLine("Error: ${sanitize(err)}")
        }
        if (_lastTimedOut.value) {
            sb.appendLine("TimedOut5MinWatchdog: true")
        }
        sb.appendLine()
        val lines = _logs.value
        if (lines.isEmpty()) {
            sb.appendLine("No restore log lines recorded.")
        } else {
            sb.appendLine("Verbose Restore Logs (${lines.size} lines):")
            lines.forEach { sb.appendLine(it) }
        }
        return sb.toString()
    }

    fun clear(context: Context? = null) {
        synchronized(lock) {
            lineBuffer.clear()
            _logs.value = emptyList()
            _lastErrorSummary.value = null
            _lastTimedOut.value = false
            sessionStartMs = 0L
            sessionMeta = ""
            context?.applicationContext?.let { appCtx ->
                runCatching {
                    appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .clear()
                        .apply()
                }
            }
        }
    }

    private fun appendLocked(
        appCtx: Context?,
        stage: String,
        detail: String,
        persist: Boolean
    ) {
        val now = System.currentTimeMillis()
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(now))
        val elapsedStr = if (sessionStartMs > 0L) {
            val diffSec = ((now - sessionStartMs).coerceAtLeast(0L)) / 1000.0
            String.format(Locale.US, "+%.1fs", diffSec)
        } else "+0.0s"
        val line = "[$ts $elapsedStr] [$stage] $detail"
        if (lineBuffer.size >= MAX_LINES) {
            lineBuffer.removeFirst()
        }
        lineBuffer.addLast(line)
        val snapshot = lineBuffer.toList()
        _logs.value = snapshot

        if (persist && appCtx != null) {
            runCatching {
                val arr = JSONArray()
                snapshot.forEach { arr.put(it) }
                appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LOGS_JSON, arr.toString())
                    .apply()
            }
        }
    }

    internal fun sanitize(input: String): String {
        return input
            .replace(bearerRegex, "Bearer [REDACTED]")
            .replace(jwtRegex, "[JWT_REDACTED]")
            .replace(urlSignatureRegex, "[PRESIGNED_URL_REDACTED]")
            .replace(emailRegex, "[EMAIL_REDACTED]")
            .replace(secretParamRegex) { m -> "${m.groupValues[1]}=[REDACTED]" }
    }
}
