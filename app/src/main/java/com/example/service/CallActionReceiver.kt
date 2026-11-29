package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.call.CallAudioController
import com.example.call.DirectCallManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Handles background notification actions (Decline incoming call / Hang up ongoing call)
 * without forcing the MainActivity UI to open when the callee declines from lockscreen/shade.
 */
class CallActionReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "CallActionReceiver"
        const val ACTION_DECLINE_CALL = "com.example.action.DECLINE_CALL"
        const val ACTION_HANGUP_CALL = "com.example.action.HANGUP_CALL"
        const val EXTRA_CALL_ID = "call_id"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val callId = intent.getStringExtra(EXTRA_CALL_ID)?.takeIf { it.isNotBlank() }
        val appCtx = context.applicationContext

        when (action) {
            ACTION_DECLINE_CALL -> {
                Log.i(TAG, "Decline call action received from notification")
                CallAudioController.stopIncomingRinging()
                PushNotificationManager.cancelIncomingCallNotification(appCtx, callId)
                val pendingResult = goAsync()
                val job = DirectCallManager.declineIncomingCall(appCtx, callId)
                CoroutineScope(Dispatchers.IO + com.example.util.networkOnlyExceptionHandler(TAG)).launch {
                    try {
                        withTimeoutOrNull(7_000L) { job.join() }
                    } catch (_: Exception) {
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            ACTION_HANGUP_CALL -> {
                Log.i(TAG, "Hang up call action received")
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO + com.example.util.networkOnlyExceptionHandler(TAG)).launch {
                    try {
                        DirectCallManager.hangUp(appCtx, "notification_hangup")
                    } catch (_: Exception) {
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
