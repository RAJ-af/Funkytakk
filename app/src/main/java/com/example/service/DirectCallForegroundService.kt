package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.call.DirectCallManager

/**
 * Foreground service of type `microphone` that keeps 1:1 Daily voice calls active when
 * the app is backgrounded or minimized, showing the required ongoing call notification
 * ("Funkytalk call" + Hang up action).
 */
class DirectCallForegroundService : Service() {

    companion object {
        private const val TAG = "DirectCallFGS"
        const val ACTION_START = "com.example.service.action.START_DIRECT_CALL"
        const val ACTION_STOP = "com.example.service.action.STOP_DIRECT_CALL"
        const val ACTION_HANGUP = "com.example.service.action.HANGUP_DIRECT_CALL"
        const val EXTRA_CALL_ID = "extra_call_id"
        const val EXTRA_PEER_NAME = "extra_peer_name"

        private const val CHANNEL_ID = "ongoing_calls"
        private const val NOTIFICATION_ID = 9055

        @Volatile
        var onHangUpRequested: ((reason: String) -> Unit)? = null

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        private var activeCallId: String? = null

        fun start(context: Context, callId: String, peerName: String?) {
            val appCtx = context.applicationContext
            activeCallId = callId
            val intent = Intent(appCtx, DirectCallForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_CALL_ID, callId)
                if (!peerName.isNullOrBlank()) {
                    putExtra(EXTRA_PEER_NAME, peerName)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appCtx.startForegroundService(intent)
            } else {
                appCtx.startService(intent)
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            activeCallId = null
            if (!isRunning) {
                runCatching { appCtx.stopService(Intent(appCtx, DirectCallForegroundService::class.java)) }
                return
            }
            runCatching {
                val intent = Intent(appCtx, DirectCallForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                appCtx.startService(intent)
            }.onFailure {
                runCatching { appCtx.stopService(Intent(appCtx, DirectCallForegroundService::class.java)) }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createOngoingChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                isRunning = false
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_HANGUP -> {
                Log.i(TAG, "Hang up requested from ongoing call notification")
                val callback = onHangUpRequested
                if (callback != null) {
                    callback.invoke("notification_hangup")
                } else {
                    DirectCallManager.hangUp(applicationContext, "notification_hangup")
                }
                isRunning = false
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val callId = intent?.getStringExtra(EXTRA_CALL_ID) ?: activeCallId
                activeCallId = callId
                val peerName = intent?.getStringExtra(EXTRA_PEER_NAME)?.takeIf { it.isNotBlank() }
                val notification = buildOngoingNotification(callId, peerName)
                try {
                    val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    } else {
                        0
                    }
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
                    isRunning = true
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to enter microphone foreground state: ${e.message}")
                    isRunning = false
                    stopSelf()
                }
                return START_NOT_STICKY
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Log.i(TAG, "App task removed during call — ending call cleanly to stop Daily minutes")
        DirectCallManager.hangUp(applicationContext, "task_removed")
        isRunning = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createOngoingChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Ongoing Voice Calls",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when you are in a 1:1 Funkytalk voice call"
                setShowBadge(false)
                setSound(null, null)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildOngoingNotification(callId: String?, peerName: String?): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("navigate_to", "active_call")
            if (!callId.isNullOrBlank()) putExtra("call_id", callId)
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            9056,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hangUpIntent = Intent(this, DirectCallForegroundService::class.java).apply {
            action = ACTION_HANGUP
            if (!callId.isNullOrBlank()) putExtra(EXTRA_CALL_ID, callId)
        }
        val hangUpPendingIntent = PendingIntent.getService(
            this,
            9057,
            hangUpIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val displayPersonName = if (!peerName.isNullOrBlank()) {
            "Funkytalk call · $peerName"
        } else {
            "Funkytalk call"
        }
        val person = Person.Builder()
            .setName(displayPersonName)
            .setImportant(true)
            .build()

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Funkytalk call")
            .setContentText(peerName?.let { "In voice call with $it" } ?: "Voice call in progress")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setUsesChronometer(true)
            .setContentIntent(openPendingIntent)
            .setStyle(NotificationCompat.CallStyle.forOngoingCall(person, hangUpPendingIntent))
            .build()
    }
}
