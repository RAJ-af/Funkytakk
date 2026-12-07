package com.example.service

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.ActiveUserManager
import com.example.AppFlagsRepository
import com.example.crypto.BackupCrypto
import com.example.crypto.VaultSecurityManager
import com.example.util.BackupProvider
import com.example.util.ChatBackupPreferencesManager
import java.util.concurrent.TimeUnit

object ChatBackupScheduler {
    private const val TAG = "ChatBackupScheduler"
    private const val PERIODIC_WORK_NAME = "funkytalk_periodic_chat_backup"
    private const val ONE_TIME_WORK_NAME = "funkytalk_one_time_chat_backup"
    private const val DEBOUNCED_AUTO_WORK_NAME = "funkytalk_debounced_auto_chat_backup"

    fun updateBackupSchedule(context: Context) {
        val appCtx = context.applicationContext
        if (ActiveUserManager.getActiveUid(appCtx) == null) return
        AppFlagsRepository.init(appCtx)
        val workManager = WorkManager.getInstance(appCtx)
        val cloudEnabled = AppFlagsRepository.flags.value.cloudBackupEnabled
        val activeProvider = ChatBackupPreferencesManager.resolveActiveProvider(appCtx, cloudEnabled)
        val freq = ChatBackupPreferencesManager.getAutoBackupFrequency(appCtx)
        val wifiOnly = ChatBackupPreferencesManager.getWifiOnly(appCtx)

        // Never schedule B2 auto-backup when cloud_backup_enabled is false
        if (freq == "OFF" || (activeProvider == BackupProvider.CLOUD_B2 && !cloudEnabled)) {
            workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
            workManager.cancelUniqueWork(DEBOUNCED_AUTO_WORK_NAME)
            return
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val repeatIntervalDays = if (freq == "WEEKLY") 7L else 1L
        val flexIntervalHours = 4L

        val periodicRequest = PeriodicWorkRequestBuilder<ChatBackupWorker>(
            repeatIntervalDays, TimeUnit.DAYS,
            flexIntervalHours, TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .setInputData(workDataOf(ChatBackupWorker.KEY_IS_MANUAL to false))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10L, TimeUnit.MINUTES)
            .build()

        Log.d(TAG, "Scheduled periodic auto-backup provider=${activeProvider.id} freq=$freq wifiOnly=$wifiOnly")
        workManager.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest
        )
    }

    fun scheduleDebouncedAutoBackup(context: Context) {
        val appCtx = context.applicationContext
        if (ActiveUserManager.getActiveUid(appCtx) == null) return
        AppFlagsRepository.init(appCtx)
        val cloudEnabled = AppFlagsRepository.flags.value.cloudBackupEnabled
        val activeProvider = ChatBackupPreferencesManager.resolveActiveProvider(appCtx, cloudEnabled)
        val freq = ChatBackupPreferencesManager.getAutoBackupFrequency(appCtx)
        if (freq == "OFF" || (activeProvider == BackupProvider.CLOUD_B2 && !cloudEnabled)) {
            return
        }
        val wifiOnly = ChatBackupPreferencesManager.getWifiOnly(appCtx)

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val debouncedRequest = OneTimeWorkRequestBuilder<ChatBackupWorker>()
            .setInitialDelay(30L, TimeUnit.SECONDS)
            .setConstraints(constraints)
            .setInputData(workDataOf(ChatBackupWorker.KEY_IS_MANUAL to false))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10L, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(appCtx).enqueueUniqueWork(
            DEBOUNCED_AUTO_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            debouncedRequest
        )
    }

    fun onLocalChatDataChanged(context: Context) {
        val appCtx = context.applicationContext
        if (ActiveUserManager.getActiveUid(appCtx) == null) return
        val freq = ChatBackupPreferencesManager.getAutoBackupFrequency(appCtx)
        if (freq == "OFF") return

        AppFlagsRepository.init(appCtx)
        val cloudEnabled = AppFlagsRepository.flags.value.cloudBackupEnabled
        val activeProvider = ChatBackupPreferencesManager.resolveActiveProvider(appCtx, cloudEnabled)

        val canRunAuto = when (activeProvider) {
            BackupProvider.CLOUD_B2 -> {
                if (!cloudEnabled) false
                else if (AppFlagsRepository.flags.value.zeroPinBackupEnabled) {
                    VaultSecurityManager.getVaultKeyForBackgroundBackup(appCtx) != null
                } else {
                    val hasVaultKey = VaultSecurityManager.getVaultKeyForBackgroundBackup(appCtx) != null
                    val hasMasterOrPw = BackupCrypto.loadMasterKeyFromKeystore(appCtx) != null ||
                        !ChatBackupPreferencesManager.getCachedVaultPassword(appCtx).isNullOrBlank()
                    hasVaultKey && hasMasterOrPw
                }
            }
            BackupProvider.GOOGLE_DRIVE -> {
                !ChatBackupPreferencesManager.getDriveAccountName(appCtx).isNullOrBlank() &&
                    VaultSecurityManager.getVaultKeyForBackgroundBackup(appCtx) != null &&
                    BackupCrypto.loadMasterKeyFromKeystore(appCtx) != null
            }
        }
        if (canRunAuto) {
            scheduleDebouncedAutoBackup(appCtx)
        }
    }

    fun triggerOneTimeBackup(context: Context) {
        if (ActiveUserManager.getActiveUid(context) == null) return
        val wifiOnly = ChatBackupPreferencesManager.getWifiOnly(context)

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val oneTimeRequest = OneTimeWorkRequestBuilder<ChatBackupWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(ChatBackupWorker.KEY_IS_MANUAL to true))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10L, TimeUnit.MINUTES)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            ONE_TIME_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            oneTimeRequest
        )
    }

    fun cancelBackup(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(ONE_TIME_WORK_NAME)
        workManager.cancelUniqueWork(DEBOUNCED_AUTO_WORK_NAME)
        workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
    }

    fun cancelAllWork(context: Context) {
        WorkManager.getInstance(context).cancelAllWork()
    }
}
