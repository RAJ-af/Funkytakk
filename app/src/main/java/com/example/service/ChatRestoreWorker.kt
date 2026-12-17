package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.AppFlagsRepository
import com.example.cloudbackup.CloudBackupEngine
import com.example.cloudbackup.CloudBackupError
import com.example.crypto.DriveBackupEngine
import com.example.crypto.VaultSecurityManager
import com.example.diagnostics.RestoreDiagnosticLogStore
import com.example.util.BackupProvider
import com.example.util.ChatBackupPreferencesManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

data class RestoreProgressState(
    val isRestoring: Boolean = false,
    val percent: Int = 0,
    val statusText: String = "",
    val isComplete: Boolean = false,
    val error: String? = null,
    val timedOut: Boolean = false,
    val elapsedSeconds: Int = 0,
    val providerId: String = ""
)

object RestoreProgressTracker {
    const val RESTORE_TIMEOUT_MS: Long = 5L * 60L * 1000L

    private val _progress = MutableStateFlow(RestoreProgressState())
    val progress: StateFlow<RestoreProgressState> = _progress.asStateFlow()

    private val restoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeRestoreJob: Job? = null

    @Volatile
    private var tickerJob: Job? = null

    @Volatile
    private var restoreStartMs: Long = 0L

    @Volatile
    private var activeVaultPassword: String = ""

    @Volatile
    private var activeProvider: BackupProvider = BackupProvider.CLOUD_B2

    fun update(percent: Int, statusText: String) {
        val prev = _progress.value
        val elapsed = if (restoreStartMs > 0L) {
            ((System.currentTimeMillis() - restoreStartMs) / 1000L).toInt().coerceAtLeast(prev.elapsedSeconds)
        } else {
            prev.elapsedSeconds
        }
        _progress.value = prev.copy(
            isRestoring = true,
            percent = percent.coerceIn(0, 100),
            statusText = statusText,
            isComplete = false,
            error = null,
            timedOut = false,
            elapsedSeconds = elapsed
        )
    }

    fun complete() {
        tickerJob?.cancel()
        val prev = _progress.value
        val elapsed = if (restoreStartMs > 0L) {
            ((System.currentTimeMillis() - restoreStartMs) / 1000L).toInt().coerceAtLeast(prev.elapsedSeconds)
        } else {
            prev.elapsedSeconds
        }
        _progress.value = prev.copy(
            isRestoring = false,
            percent = 100,
            statusText = "Restore complete!",
            isComplete = true,
            error = null,
            timedOut = false,
            elapsedSeconds = elapsed
        )
    }

    fun fail(error: String, timedOut: Boolean = false) {
        tickerJob?.cancel()
        val prev = _progress.value
        val elapsed = if (restoreStartMs > 0L) {
            ((System.currentTimeMillis() - restoreStartMs) / 1000L).toInt().coerceAtLeast(prev.elapsedSeconds)
        } else {
            prev.elapsedSeconds
        }
        _progress.value = prev.copy(
            isRestoring = false,
            statusText = if (timedOut) "Restore timed out" else "Restore failed",
            isComplete = false,
            error = error,
            timedOut = timedOut,
            elapsedSeconds = elapsed
        )
    }

    fun reset() {
        activeRestoreJob?.cancel()
        tickerJob?.cancel()
        restoreStartMs = 0L
        _progress.value = RestoreProgressState()
    }

    fun lastProvider(): BackupProvider = activeProvider

    /**
     * Runs restore immediately in-process instead of relying on WorkManager expedited/foreground
     * scheduling (which can hang indefinitely at 2% on restricted OEM devices), guarded by a
     * strict 5-minute watchdog timeout and persistent verbose diagnostic logging.
     */
    fun startInProcessRestore(
        context: Context,
        vaultPassword: String,
        provider: BackupProvider = BackupProvider.CLOUD_B2,
        timeoutMs: Long = RESTORE_TIMEOUT_MS,
        runner: (suspend (Context, String, BackupProvider, (Int, String) -> Unit) -> Boolean)? = null
    ) {
        val appCtx = context.applicationContext
        activeRestoreJob?.cancel()
        tickerJob?.cancel()

        // Cancel any lingering WorkManager job so it never races or hangs at 2%
        runCatching { WorkManager.getInstance(appCtx).cancelUniqueWork(ChatRestoreWorker.UNIQUE_WORK_NAME) }

        activeVaultPassword = vaultPassword
        activeProvider = provider
        restoreStartMs = System.currentTimeMillis()
        RestoreDiagnosticLogStore.startSession(appCtx, provider.id)

        _progress.value = RestoreProgressState(
            isRestoring = true,
            percent = 3,
            statusText = if (provider == BackupProvider.CLOUD_B2) {
                "Starting Cloud Backup restore..."
            } else {
                "Starting Google Drive restore..."
            },
            isComplete = false,
            error = null,
            timedOut = false,
            elapsedSeconds = 0,
            providerId = provider.id
        )

        tickerJob = restoreScope.launch {
            while (isActive && _progress.value.isRestoring) {
                val secs = ((System.currentTimeMillis() - restoreStartMs) / 1000L).toInt().coerceAtLeast(0)
                val cur = _progress.value
                if (cur.isRestoring && cur.elapsedSeconds != secs) {
                    _progress.value = cur.copy(elapsedSeconds = secs)
                }
                delay(1_000L)
            }
        }

        activeRestoreJob = restoreScope.launch {
            try {
                val success = withTimeout(timeoutMs) {
                    val onProgressUpdate: (Int, String) -> Unit = { pct, text ->
                        RestoreDiagnosticLogStore.append(appCtx, "PROGRESS", "${pct}% - $text")
                        update(pct, text)
                    }
                    if (runner != null) {
                        runner(appCtx, vaultPassword, provider, onProgressUpdate)
                    } else {
                        runProviderRestore(appCtx, vaultPassword, provider, onProgressUpdate)
                    }
                }
                if (success) {
                    RestoreDiagnosticLogStore.append(appCtx, "COMPLETE", "Chat restore finished at 100%")
                    complete()
                } else {
                    val msg = "Restore stopped before completing. Tap Retry or inspect logs below."
                    RestoreDiagnosticLogStore.recordFailureAndReport(
                        context = appCtx,
                        stage = provider.id,
                        errorMessage = msg,
                        timedOut = false,
                        lastPercent = _progress.value.percent
                    )
                    fail(msg, timedOut = false)
                }
            } catch (te: TimeoutCancellationException) {
                val lastPct = _progress.value.percent
                val lastStage = _progress.value.statusText.ifBlank { "unknown stage" }
                val msg = "Chat restore timed out after 5 minutes at $lastPct% ($lastStage). Saved logs are ready below to report or retry."
                RestoreDiagnosticLogStore.recordFailureAndReport(
                    context = appCtx,
                    stage = "${provider.id}_watchdog",
                    errorMessage = msg,
                    throwable = te,
                    timedOut = true,
                    lastPercent = lastPct
                )
                fail(msg, timedOut = true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val friendly = mapRestoreErrorMessage(t)
                RestoreDiagnosticLogStore.recordFailureAndReport(
                    context = appCtx,
                    stage = provider.id,
                    errorMessage = friendly,
                    throwable = t,
                    timedOut = false,
                    lastPercent = _progress.value.percent
                )
                fail(friendly, timedOut = false)
            }
        }
    }

    internal suspend fun runProviderRestore(
        appCtx: Context,
        vaultPassword: String,
        provider: BackupProvider,
        onProgress: (Int, String) -> Unit
    ): Boolean {
        AppFlagsRepository.init(appCtx)
        if (!AppFlagsRepository.flags.value.cloudBackupEnabled ||
            !AppFlagsRepository.flags.value.zeroPinBackupEnabled
        ) {
            runCatching { AppFlagsRepository.refresh(appCtx) }
                .onFailure {
                    RestoreDiagnosticLogStore.append(appCtx, "FLAGS", "flags refresh skipped (${it.javaClass.simpleName})")
                }
        }

        val zeroPinCloudRestore = provider == BackupProvider.CLOUD_B2 &&
            AppFlagsRepository.flags.value.cloudBackupEnabled
        if (!zeroPinCloudRestore && vaultPassword.isBlank()) {
            throw IllegalStateException("Backup password is required to decrypt backup.")
        }

        VaultSecurityManager.ensureAutoUnlocked(appCtx)
            ?: throw IllegalStateException("Please sign in to unlock your local chat vault before restoring.")

        onProgress(
            4,
            if (provider == BackupProvider.CLOUD_B2) "Connecting to Cloud Backup..." else "Connecting to Google Drive..."
        )

        return when (provider) {
            BackupProvider.CLOUD_B2 -> CloudBackupEngine.performRestore(
                context = appCtx,
                vaultPassword = vaultPassword,
                onProgress = onProgress
            )
            BackupProvider.GOOGLE_DRIVE -> DriveBackupEngine.performRestore(
                context = appCtx,
                vaultPassword = vaultPassword,
                onProgress = onProgress
            )
        }
    }

    internal fun mapRestoreErrorMessage(t: Throwable): String {
        return when (t) {
            is CloudBackupError.Unauthenticated -> "Session expired. Please sign in again and retry restore."
            is CloudBackupError -> t.message.ifBlank { "Cloud backup error (${t.code})" }
            else -> t.message?.takeIf { it.isNotBlank() } ?: "${t.javaClass.simpleName}: Restore failed"
        }
    }
}

class ChatRestoreWorker(
    private val appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "ChatRestoreWorker"
        private const val RESTORE_TAG = "FT_RESTORE"
        const val UNIQUE_WORK_NAME = "funkytalk_chat_restore_work"
        const val KEY_VAULT_PASSWORD = "vault_password"
        const val KEY_SOURCE_PROVIDER = "source_provider"
        const val KEY_PROGRESS_PERCENT = "progress_percent"
        const val KEY_PROGRESS_TEXT = "progress_text"
        const val KEY_ERROR = "error_message"

        private const val NOTIFICATION_CHANNEL_ID = "chat_restore_channel"
        private const val NOTIFICATION_ID = 202611

        fun enqueueRestore(
            context: Context,
            vaultPassword: String,
            provider: BackupProvider = BackupProvider.CLOUD_B2
        ) {
            // Execute interactively in-process so WorkManager throttling/expedite quota never stalls restore at 2%
            RestoreProgressTracker.startInProcessRestore(
                context = context,
                vaultPassword = vaultPassword,
                provider = provider
            )
        }
    }

    override suspend fun doWork(): Result {
        val sourceProvider = BackupProvider.fromId(inputData.getString(KEY_SOURCE_PROVIDER))
            ?: BackupProvider.GOOGLE_DRIVE
        Log.i(RESTORE_TAG, "ChatRestoreWorker doWork start provider=${sourceProvider.id} attempt=$runAttemptCount")
        RestoreDiagnosticLogStore.startSession(appContext, sourceProvider.id)

        val vaultPassword = inputData.getString(KEY_VAULT_PASSWORD)
            ?: ChatBackupPreferencesManager.getCachedVaultPassword(appContext).orEmpty()

        return try {
            try {
                setForeground(createForegroundInfo(0))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                RestoreDiagnosticLogStore.append(appContext, "WORKER_FG", "setForeground skipped (${t.javaClass.simpleName})")
            }

            val success = withTimeout(RestoreProgressTracker.RESTORE_TIMEOUT_MS) {
                RestoreProgressTracker.runProviderRestore(appContext, vaultPassword, sourceProvider) { percent, text ->
                    RestoreProgressTracker.update(percent, text)
                    setProgressAsync(
                        workDataOf(
                            KEY_PROGRESS_PERCENT to percent,
                            KEY_PROGRESS_TEXT to text
                        )
                    )
                    try {
                        val notification = buildNotification(percent)
                        val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        notificationManager.notify(NOTIFICATION_ID, notification)
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not update notification", e)
                    }
                }
            }

            if (success) {
                RestoreDiagnosticLogStore.append(appContext, "COMPLETE", "ChatRestoreWorker completed 100%")
                RestoreProgressTracker.complete()
                Result.success()
            } else {
                val msg = "Restore cancelled or incomplete."
                RestoreDiagnosticLogStore.recordFailureAndReport(
                    context = appContext,
                    stage = sourceProvider.id,
                    errorMessage = msg,
                    timedOut = false,
                    lastPercent = RestoreProgressTracker.progress.value.percent
                )
                RestoreProgressTracker.fail(msg)
                Result.failure(workDataOf(KEY_ERROR to msg))
            }
        } catch (te: TimeoutCancellationException) {
            val pct = RestoreProgressTracker.progress.value.percent
            val msg = "Chat restore timed out after 5 minutes at $pct%. Saved logs are ready to report."
            RestoreDiagnosticLogStore.recordFailureAndReport(
                context = appContext,
                stage = "${sourceProvider.id}_worker_watchdog",
                errorMessage = msg,
                throwable = te,
                timedOut = true,
                lastPercent = pct
            )
            RestoreProgressTracker.fail(msg, timedOut = true)
            Result.failure(workDataOf(KEY_ERROR to msg))
        } catch (ce: CancellationException) {
            RestoreProgressTracker.fail("Restore was interrupted. Please tap Retry.")
            throw ce
        } catch (t: Throwable) {
            val errorMsg = RestoreProgressTracker.mapRestoreErrorMessage(t)
            RestoreDiagnosticLogStore.recordFailureAndReport(
                context = appContext,
                stage = sourceProvider.id,
                errorMessage = errorMsg,
                throwable = t,
                timedOut = false,
                lastPercent = RestoreProgressTracker.progress.value.percent
            )
            RestoreProgressTracker.fail(errorMsg)
            Result.failure(workDataOf(KEY_ERROR to errorMsg))
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        return createForegroundInfo(0)
    }

    private fun createForegroundInfo(percent: Int): ForegroundInfo {
        createNotificationChannel()
        val notification = buildNotification(percent)

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(percent: Int): Notification {
        return NotificationCompat.Builder(appContext, NOTIFICATION_CHANNEL_ID)
            .setContentTitle("Restoring chats")
            .setContentText("Restoring chats $percent%")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setProgress(100, percent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "Chat Restore",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows chat restore progress notifications"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }
}
