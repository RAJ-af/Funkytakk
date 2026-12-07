package com.example.service

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.AppFlagsRepository
import com.example.cloudbackup.CloudBackupEngine
import com.example.cloudbackup.CloudBackupError
import com.example.crypto.DriveBackupEngine
import com.example.util.BackupProvider
import com.example.util.ChatBackupPreferencesManager

class ChatBackupWorker(
    private val appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "ChatBackupWorker"
        const val KEY_IS_MANUAL = "is_manual"
        const val KEY_PROGRESS_PERCENT = "progress_percent"
        const val KEY_PROGRESS_TEXT = "progress_text"
        const val KEY_ERROR_MESSAGE = "error_message"
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Starting ChatBackupWorker task...")

        if (com.example.ActiveUserManager.getActiveUid(appContext) == null) {
            Log.d(TAG, "No active authenticated user. Skipping worker run.")
            return Result.success()
        }

        val autoFreq = ChatBackupPreferencesManager.getAutoBackupFrequency(appContext)
        val isManual = inputData.getBoolean(KEY_IS_MANUAL, false)

        if (!isManual && autoFreq == "OFF") {
            Log.d(TAG, "Auto-backup is disabled (OFF). Skipping worker run.")
            return Result.success()
        }

        AppFlagsRepository.init(appContext)
        if (!AppFlagsRepository.flags.value.cloudBackupEnabled ||
            !AppFlagsRepository.flags.value.zeroPinBackupEnabled
        ) {
            AppFlagsRepository.refresh(appContext)
        }
        val cloudEnabled = AppFlagsRepository.flags.value.cloudBackupEnabled
        val selectedProvider = ChatBackupPreferencesManager.resolveActiveProvider(appContext, cloudEnabled)

        if (selectedProvider == BackupProvider.CLOUD_B2 && !cloudEnabled) {
            ChatBackupScheduler.cancelBackup(appContext)
            return Result.success()
        }

        return try {
            val success = when (selectedProvider) {
                BackupProvider.CLOUD_B2 -> {
                    CloudBackupEngine.performBackup(
                        context = appContext,
                        onProgress = { percent, text ->
                            setProgressAsync(
                                workDataOf(
                                    KEY_PROGRESS_PERCENT to percent,
                                    KEY_PROGRESS_TEXT to text
                                )
                            )
                        },
                        isCancelled = { isStopped }
                    )
                }
                BackupProvider.GOOGLE_DRIVE -> {
                    DriveBackupEngine.performBackup(
                        context = appContext,
                        onProgress = { percent, text ->
                            setProgressAsync(
                                workDataOf(
                                    KEY_PROGRESS_PERCENT to percent,
                                    KEY_PROGRESS_TEXT to text
                                )
                            )
                        },
                        isCancelled = { isStopped }
                    )
                }
            }

            if (success) {
                Log.d(TAG, "ChatBackupWorker finished successfully.")
                Result.success()
            } else {
                Log.w(TAG, "ChatBackupWorker was cancelled or stopped.")
                Result.failure(workDataOf(KEY_ERROR_MESSAGE to "Backup cancelled."))
            }
        } catch (e: CloudBackupError.BackupDisabled) {
            ChatBackupScheduler.cancelBackup(appContext)
            Result.success()
        } catch (e: CloudBackupError.RateLimited) {
            ChatBackupPreferencesManager.setCloudBannerState(appContext, ChatBackupPreferencesManager.BANNER_BACKUP_PAUSED)
            Result.retry()
        } catch (e: CloudBackupError.NetworkError) {
            ChatBackupPreferencesManager.setCloudBannerState(appContext, ChatBackupPreferencesManager.BANNER_BACKUP_PAUSED)
            Result.retry()
        } catch (e: CloudBackupError.ServiceUnavailable) {
            ChatBackupPreferencesManager.setCloudBannerState(appContext, ChatBackupPreferencesManager.BANNER_BACKUP_PAUSED)
            Result.retry()
        } catch (e: Exception) {
            Log.e(TAG, "ChatBackupWorker failed with exception: ${e.javaClass.simpleName}")
            if (selectedProvider == BackupProvider.CLOUD_B2) {
                ChatBackupPreferencesManager.setCloudBannerState(appContext, ChatBackupPreferencesManager.BANNER_BACKUP_PAUSED)
            }
            Result.failure(workDataOf(KEY_ERROR_MESSAGE to (e.message ?: "Backup failed")))
        }
    }
}
