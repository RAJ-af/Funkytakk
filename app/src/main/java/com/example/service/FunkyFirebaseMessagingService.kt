package com.example.service

import android.util.Log
import com.example.SupabaseClient
import com.example.repository.EncryptedChatRepository
import com.example.repository.GroupChatRepository
import com.example.ui.components.AppNetworkManager
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FunkyFirebaseMessagingService : FirebaseMessagingService() {
    private val TAG = "FunkyFCMService"
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            Log.w(TAG, "FCM background coroutine error: ${throwable.message}")
        }
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    private fun ensureRuntimeInitialized() {
        try {
            val appCtx = applicationContext
            PushNotificationManager.ensureFirebaseInitialized(appCtx)
            PushNotificationManager.initialize(appCtx)
            PushNotificationManager.createNotificationChannels(appCtx)
            AppNetworkManager.startMonitoring(appCtx)
        } catch (t: Throwable) {
            Log.w(TAG, "Error ensuring FCM runtime init: ${t.message}")
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureRuntimeInitialized()
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "onNewToken received")
        ensureRuntimeInitialized()
        serviceScope.launch {
            try {
                SupabaseClient.evictConnections()
                PushNotificationManager.registerToken(applicationContext, token)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Error registering rotated FCM token: ${t.message}")
            }
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        ensureRuntimeInitialized()
        val data = remoteMessage.data
        val msgType = data["type"]?.trim()?.lowercase()
        val msgKind = data["kind"]?.trim()?.lowercase()
        Log.d(TAG, "onMessageReceived from=${remoteMessage.from}, kind=$msgKind, type=$msgType")

        if (msgType == "call" || msgKind == "call") {
            val ringSeconds = data["ring_seconds"]?.toIntOrNull()?.coerceIn(15, 60) ?: 45
            val sentTimeMs = remoteMessage.sentTime.takeIf { it > 0L }
                ?: data["timestamp_ms"]?.toLongOrNull()
                ?: 0L
            if (PushNotificationManager.isCallPushExpired(sentTimeMs = sentTimeMs, ringSeconds = ringSeconds)) {
                Log.i(TAG, "Ignoring expired incoming call FCM push (> ${ringSeconds}s old)")
                return
            }

            val callId = data["call_id"]?.trim()
            val callerId = data["caller_id"]?.trim()
            val callerName = data["caller_name"]?.trim()
            if (PushNotificationManager.isAppInForeground) {
                com.example.call.DirectCallManager.onIncomingPushIntent(
                    context = applicationContext,
                    callId = callId,
                    callerId = callerId,
                    callerName = callerName,
                    ringSeconds = ringSeconds,
                    autoAnswer = false
                )
            } else {
                PushNotificationManager.showIncomingCallNotification(
                    context = applicationContext,
                    data = data
                )
            }
            return
        }

        val title = remoteMessage.notification?.title ?: data["title"]
        val body = remoteMessage.notification?.body ?: data["body"]

        PushNotificationManager.showPushNotification(
            context = applicationContext,
            title = title,
            body = body,
            data = data
        )

        // Trigger inbox drain in background after clearing stale connections
        serviceScope.launch {
            try {
                SupabaseClient.evictConnections()
                EncryptedChatRepository.drainPendingDmMessages(applicationContext)
                GroupChatRepository.drainPendingGroupMessages(applicationContext)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Error draining inbox from push: ${e.message}")
            }
        }
    }
}
