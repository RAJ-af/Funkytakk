package com.example.service

import android.content.Context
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
import com.example.util.BackupProvider
import com.example.util.ChatBackupPreferencesManager
import java.util.concurrent.TimeUnit

object ChatBackupScheduler {
    private const val PERIODIC_WORK_NAME = "funkytalk_periodic_chat_backup"
    private const val ONE_TIME_WORK_NAME = "funkytalk_one_time_chat_backup"

    fun updateBackupSchedule(context: Context) {
        if (ActiveUserManager.getActiveUid(context) == null) return
        val workManager = WorkManager.getInstance(context)
        val cloudEnabled = AppFlagsRepository.flags.value.cloudBackupEnabled
        val activeProvider = ChatBackupPreferencesManager.resolveActiveProvider(context, cloudEnabled)
        val freq = ChatBackupPreferencesManager.getAutoBackupFrequency(context)
        val wifiOnly = ChatBackupPreferencesManager.getWifiOnly(context)

        // Never schedule B2 auto-backup when cloud_backup_enabled is false
        if (freq == "OFF" || (activeProvider == BackupProvider.CLOUD_B2 && !cloudEnabled)) {
            workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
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

        workManager.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest
        )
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
        workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
    }

    fun cancelAllWork(context: Context) {
        WorkManager.getInstance(context).cancelAllWork()
    }
}
