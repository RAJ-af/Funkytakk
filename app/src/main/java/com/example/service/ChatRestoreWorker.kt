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
import com.example.R
import com.example.cloudbackup.CloudBackupEngine
import com.example.crypto.DriveBackupEngine
import com.example.util.BackupProvider
import com.example.util.ChatBackupPreferencesManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class RestoreProgressState(
    val isRestoring: Boolean = false,
    val percent: Int = 0,
    val statusText: String = "",
    val isComplete: Boolean = false,
    val error: String? = null
)

object RestoreProgressTracker {
    private val _progress = MutableStateFlow(RestoreProgressState())
    val progress: StateFlow<RestoreProgressState> = _progress.asStateFlow()

    fun update(percent: Int, statusText: String) {
        _progress.value = RestoreProgressState(
            isRestoring = true,
            percent = percent,
            statusText = statusText,
            isComplete = false,
            error = null
        )
    }

    fun complete() {
        _progress.value = RestoreProgressState(
            isRestoring = false,
            percent = 100,
            statusText = "Restore complete!",
            isComplete = true,
            error = null
        )
    }

    fun fail(error: String) {
        _progress.value = RestoreProgressState(
            isRestoring = false,
            percent = 0,
            statusText = "Restore failed",
            isComplete = false,
            error = error
        )
    }

    fun reset() {
        _progress.value = RestoreProgressState()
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
            Log.i(RESTORE_TAG, "enqueueRestore provider=${provider.id} hasPassword=${vaultPassword.isNotBlank()}")
            val workData = workDataOf(
                KEY_VAULT_PASSWORD to vaultPassword,
                KEY_SOURCE_PROVIDER to provider.id
            )
            val request = OneTimeWorkRequestBuilder<ChatRestoreWorker>()
                .setInputData(workData)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    override suspend fun doWork(): Result {
        val sourceProvider = BackupProvider.fromId(inputData.getString(KEY_SOURCE_PROVIDER))
            ?: BackupProvider.GOOGLE_DRIVE
        Log.i(RESTORE_TAG, "ChatRestoreWorker doWork start provider=${sourceProvider.id} attempt=$runAttemptCount")

        AppFlagsRepository.init(appContext)
        if (!AppFlagsRepository.flags.value.cloudBackupEnabled ||
            !AppFlagsRepository.flags.value.zeroPinBackupEnabled
        ) {
            runCatching { AppFlagsRepository.refresh(appContext) }
                .onFailure { Log.w(RESTORE_TAG, "worker flags refresh skipped: ${it.javaClass.simpleName}: ${it.message}") }
        }
        val zeroPinCloudRestore = sourceProvider == BackupProvider.CLOUD_B2 &&
            AppFlagsRepository.flags.value.cloudBackupEnabled

        val vaultPassword = inputData.getString(KEY_VAULT_PASSWORD)
            ?: ChatBackupPreferencesManager.getCachedVaultPassword(appContext)

        if (!zeroPinCloudRestore && vaultPassword.isNullOrBlank()) {
            Log.e(RESTORE_TAG, "worker abort: missing vault password for restore")
            RestoreProgressTracker.fail("Backup password is required to decrypt backup.")
            return Result.failure(workDataOf(KEY_ERROR to "Missing backup password"))
        }

        return try {
            com.example.crypto.VaultSecurityManager.ensureAutoUnlocked(appContext)
            try {
                setForeground(createForegroundInfo(0))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(RESTORE_TAG, "setForeground skipped (continuing restore): ${t.javaClass.simpleName}: ${t.message}")
            }

            RestoreProgressTracker.update(
                2,
                if (sourceProvider == BackupProvider.CLOUD_B2) "Connecting to Cloud Backup..." else "Connecting to Google Drive..."
            )

            val onProgressUpdate: (Int, String) -> Unit = { percent, text ->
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

            val success = when (sourceProvider) {
                BackupProvider.CLOUD_B2 -> CloudBackupEngine.performRestore(
                    context = appContext,
                    vaultPassword = vaultPassword.orEmpty(),
                    onProgress = onProgressUpdate
                )
                BackupProvider.GOOGLE_DRIVE -> DriveBackupEngine.performRestore(
                    context = appContext,
                    vaultPassword = vaultPassword.orEmpty(),
                    onProgress = onProgressUpdate
                )
            }

            if (success) {
                Log.i(RESTORE_TAG, "ChatRestoreWorker doWork success")
                RestoreProgressTracker.complete()
                Result.success()
            } else {
                Log.w(RESTORE_TAG, "ChatRestoreWorker doWork returned false")
                RestoreProgressTracker.fail("Restore cancelled or incomplete.")
                Result.failure(workDataOf(KEY_ERROR to "Restore incomplete"))
            }
        } catch (ce: CancellationException) {
            Log.w(RESTORE_TAG, "ChatRestoreWorker cancelled: ${ce.message}")
            RestoreProgressTracker.fail("Restore was interrupted. Please tap Retry.")
            throw ce
        } catch (t: Throwable) {
            val errorMsg = t.message?.takeIf { it.isNotBlank() } ?: "${t.javaClass.simpleName}: Restore failed"
            Log.e(RESTORE_TAG, "ChatRestoreWorker failed: ${t.javaClass.simpleName}: $errorMsg", t)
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
