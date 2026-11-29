package com.example.realtime

import android.content.Context
import android.util.Log
import co.daily.CallClient
import co.daily.CallClientListener
import co.daily.model.MeetingToken
import co.daily.model.RequestListener
import co.daily.model.RequestListenerWithData
import co.daily.settings.ClientSettingsUpdate
import co.daily.settings.PublishingSettingsUpdate
import co.daily.settings.subscription.MediaSubscriptionSettingsUpdate
import co.daily.settings.subscription.SubscriptionProfile
import com.example.util.ErrorMapper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Shared Daily.co lifecycle helper used by both Voice Room Screen Share (video-only)
 * and 1:1 DM Voice Calls (audio-only).
 *
 * Neither feature touches Agora room audio; each caller manages its own independent
 * [CallClient] instance with explicit subscription and publishing settings.
 */
object DailyCallHelper {
    private const val TAG = "DailyCallHelper"

    suspend fun createClient(
        context: Context,
        listener: CallClientListener,
        baseSubscriptionProfile: MediaSubscriptionSettingsUpdate
    ): CallClient {
        val appCtx = context.applicationContext
        val client = withContext(Dispatchers.Main) {
            CallClient(appCtx).apply {
                addListener(listener)
            }
        }
        val subDone = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main) {
            client.updateSubscriptionProfiles(
                mapOf(SubscriptionProfile("base") to baseSubscriptionProfile),
                RequestListener { res ->
                    subDone.complete(!res.isError)
                }
            )
        }
        withTimeoutOrNull(5_000L) { subDone.await() }
        return client
    }

    suspend fun joinRoom(
        client: CallClient,
        roomUrl: String,
        token: String,
        clientSettings: ClientSettingsUpdate = ClientSettingsUpdate(),
        timeoutMs: Long = 15_000L
    ): Boolean {
        val joinDone = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main) {
            try {
                client.join(
                    roomUrl,
                    MeetingToken(token),
                    clientSettings,
                    RequestListenerWithData { result ->
                        if (result.isError) {
                            val safeReason = ErrorMapper.sanitizeBreadcrumbText(result.error?.toString(), 220)
                            Log.w(TAG, "Daily join failed: $safeReason")
                            com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                                "DAILY",
                                "join failed ($safeReason)"
                            )
                            joinDone.complete(false)
                        } else {
                            joinDone.complete(true)
                        }
                    }
                )
            } catch (e: Exception) {
                val safeReason = ErrorMapper.sanitizeBreadcrumbText(
                    "${e.javaClass.simpleName}: ${e.message.orEmpty()}",
                    220
                )
                Log.w(TAG, "Daily join threw $safeReason")
                com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                    "DAILY",
                    "join failed ($safeReason)"
                )
                joinDone.complete(false)
            }
        }
        val joined = withTimeoutOrNull(timeoutMs) { joinDone.await() }
        if (joined == null) {
            com.example.diagnostics.CrashAndErrorReporter.recordBreadcrumb(
                "DAILY",
                "join failed (timeout)"
            )
            return false
        }
        return joined
    }

    suspend fun updatePublishing(
        client: CallClient,
        publishingSettings: PublishingSettingsUpdate,
        timeoutMs: Long = 6_000L
    ): Result<Unit> {
        val done = CompletableDeferred<Result<Unit>>()
        withContext(Dispatchers.Main) {
            try {
                client.updatePublishing(
                    publishingSettings,
                    RequestListener { result ->
                        if (result.isError) {
                            val safeReason = ErrorMapper.sanitizeBreadcrumbText(result.error?.toString(), 220)
                            done.complete(Result.failure(IllegalStateException(safeReason)))
                        } else {
                            done.complete(Result.success(Unit))
                        }
                    }
                )
            } catch (e: Exception) {
                val safeReason = ErrorMapper.sanitizeBreadcrumbText(
                    "${e.javaClass.simpleName}: ${e.message.orEmpty()}",
                    220
                )
                done.complete(Result.failure(IllegalStateException(safeReason, e)))
            }
        }
        return withTimeoutOrNull(timeoutMs) { done.await() }
            ?: Result.failure(IllegalStateException("timeout"))
    }

    suspend fun leaveAndRelease(
        client: CallClient?,
        listener: CallClientListener,
        stopScreenShare: Boolean = false
    ) {
        if (client == null) return
        withContext(NonCancellable + Dispatchers.Main) {
            if (stopScreenShare) {
                runCatching {
                    val stopDone = CompletableDeferred<Unit>()
                    client.stopScreenShare(RequestListener { stopDone.complete(Unit) })
                    withTimeoutOrNull(1_500L) { stopDone.await() }
                }
            }
            runCatching {
                val leaveDone = CompletableDeferred<Unit>()
                client.leave(RequestListener { leaveDone.complete(Unit) })
                withTimeoutOrNull(2_000L) { leaveDone.await() }
            }
            runCatching {
                client.removeListener(listener)
                client.release()
            }
        }
    }
}
