package com.example.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.example.diagnostics.CrashAndErrorReporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import retrofit2.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

sealed class SafeApiResult<out T> {
    data class Success<T>(val data: T, val httpCode: Int = 200) : SafeApiResult<T>()

    sealed class Error : SafeApiResult<Nothing>() {
        abstract val friendlyMessage: String

        data class Offline(
            val reason: String,
            val cause: Throwable? = null,
            override val friendlyMessage: String = ErrorMapper.MSG_NO_INTERNET
        ) : Error()

        data class Http(
            val httpCode: Int,
            val errorCode: String?,
            val rawBody: String?,
            override val friendlyMessage: String
        ) : Error()

        data class Other(
            val reason: String,
            val cause: Throwable? = null,
            override val friendlyMessage: String = ErrorMapper.MSG_GENERIC
        ) : Error()
    }
}

object SafeApiCall {
    private const val TAG = "SafeApiCall"

    suspend fun <T> execute(
        rpcName: String,
        call: suspend () -> Response<T>
    ): SafeApiResult<T> {
        return try {
            val response = call()
            if (response.isSuccessful) {
                val body = response.body()
                if (body != null) {
                    SafeApiResult.Success(body, response.code())
                } else {
                    CrashAndErrorReporter.recordBreadcrumb("RPC", "$rpcName failed (HTTP ${response.code()}, empty_body)")
                    SafeApiResult.Error.Http(
                        httpCode = response.code(),
                        errorCode = "empty_body",
                        rawBody = null,
                        friendlyMessage = ErrorMapper.MSG_GENERIC
                    )
                }
            } else {
                val rawErr = runCatching { response.errorBody()?.string() }.getOrNull()
                val errCode = ErrorMapper.extractJsonErrorCode(rawErr)
                CrashAndErrorReporter.recordBreadcrumb(
                    "RPC",
                    "$rpcName failed (HTTP ${response.code()}, error=${errCode ?: "none"})"
                )
                SafeApiResult.Error.Http(
                    httpCode = response.code(),
                    errorCode = errCode,
                    rawBody = rawErr,
                    friendlyMessage = ErrorMapper.mapHttp(response.code(), rawErr)
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (io: IOException) {
            val reason = io.javaClass.simpleName
            CrashAndErrorReporter.recordBreadcrumb("RPC", "$rpcName failed (offline/$reason)")
            SafeApiResult.Error.Offline(reason = reason, cause = io)
        } catch (t: Throwable) {
            if (ErrorMapper.isNetworkException(t)) {
                val reason = t.javaClass.simpleName
                CrashAndErrorReporter.recordBreadcrumb("RPC", "$rpcName failed (offline/$reason)")
                SafeApiResult.Error.Offline(reason = reason, cause = t)
            } else {
                throw t
            }
        }
    }

    suspend fun <T> runNetworkSafe(
        source: String,
        block: suspend () -> T
    ): Result<T> {
        return try {
            Result.success(block())
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (ErrorMapper.isNetworkException(t)) {
                CrashAndErrorReporter.recordBreadcrumb("RPC", "$source failed (${t.javaClass.simpleName})")
                Result.failure(t)
            } else {
                throw t
            }
        }
    }

    fun networkOnlyExceptionHandler(source: String): CoroutineExceptionHandler {
        return CoroutineExceptionHandler { _, throwable ->
            if (throwable is CancellationException) return@CoroutineExceptionHandler
            if (ErrorMapper.isNetworkException(throwable)) {
                val reason = throwable.javaClass.simpleName
                Log.w(TAG, "Absorbed network exception in $source ($reason)")
                CrashAndErrorReporter.recordBreadcrumb("NET", "$source offline/$reason")
            } else {
                Log.e(TAG, "Uncaught non-network exception in $source: ${throwable.javaClass.simpleName}", throwable)
                val currentThread = Thread.currentThread()
                val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
                if (defaultHandler != null) {
                    defaultHandler.uncaughtException(currentThread, throwable)
                } else {
                    throw throwable
                }
            }
        }
    }
}

fun networkOnlyExceptionHandler(source: String): CoroutineExceptionHandler =
    SafeApiCall.networkOnlyExceptionHandler(source)

object ToastDeduper {
    private val lastShownByMessage = ConcurrentHashMap<String, Long>()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun shouldEmit(
        key: String,
        cooldownMs: Long = 2_500L,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val clean = key.trim()
        if (clean.isEmpty()) return false
        var accepted = false
        lastShownByMessage.compute(clean) { _, previous ->
            if (previous == null || (nowMs - previous) >= cooldownMs) {
                accepted = true
                nowMs
            } else {
                previous
            }
        }
        return accepted
    }

    fun showOnce(
        context: Context,
        message: String,
        duration: Int = Toast.LENGTH_SHORT,
        cooldownMs: Long = 2_500L
    ) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        if (!shouldEmit(clean, cooldownMs)) return
        val appCtx = context.applicationContext
        val showAction = Runnable {
            runCatching {
                Toast.makeText(appCtx, clean, duration).show()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            showAction.run()
        } else {
            mainHandler.post(showAction)
        }
    }
}
