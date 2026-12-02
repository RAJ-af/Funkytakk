package com.example

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

object SupabaseClient {

    private const val TAG = "SupabaseClient"
    internal val GET_RETRY_BACKOFF_MS = longArrayOf(500L, 1500L)
    private const val AUTH_REFRESH_INTERCEPTOR_TIMEOUT_MS = 18_000L

    /**
     * Retries only idempotent GET requests up to 2 times (500ms, 1500ms backoff) on transient
     * network/timeout IOExceptions. Never retries POST/PATCH/PUT/DELETE or verify-firebase-token.
     */
    internal val getIdempotentRetryInterceptor = Interceptor { chain ->
        val request = chain.request()
        val path = request.url.encodedPath
        val isRetryableGet = request.method.equals("GET", ignoreCase = true) &&
            !path.contains("verify-firebase-token")

        if (!isRetryableGet) {
            return@Interceptor chain.proceed(request)
        }

        var lastException: IOException? = null
        val maxAttempts = 1 + GET_RETRY_BACKOFF_MS.size
        for (attempt in 0 until maxAttempts) {
            if (chain.call().isCanceled()) {
                throw IOException("Canceled")
            }
            if (attempt > 0) {
                val backoffMs = GET_RETRY_BACKOFF_MS[attempt - 1]
                try {
                    Thread.sleep(backoffMs)
                } catch (ie: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("Interrupted during retry backoff", ie)
                }
            }
            try {
                return@Interceptor chain.proceed(request)
            } catch (ioe: IOException) {
                lastException = ioe
                if (chain.call().isCanceled() || attempt >= maxAttempts - 1) {
                    throw ioe
                }
                runCatching {
                    android.util.Log.w(
                        TAG,
                        "GET ${request.url.encodedPath} failed (${ioe.javaClass.simpleName}), retrying (${attempt + 1}/${GET_RETRY_BACKOFF_MS.size})"
                    )
                }
            }
        }
        throw lastException ?: IOException("GET request failed after retries")
    }

    /**
     * Retries authenticated requests once on HTTP 401 after performing a bounded single-flight
     * session refresh via [SupabaseSessionManager]. Skips auth-minting endpoints and
     * anonymous-key calls to prevent recursion or deadlocks.
     */
    internal val authRetryInterceptor = Interceptor { chain ->
        val originalRequest = chain.request()
        val response = chain.proceed(originalRequest)

        if (response.code != 401) {
            return@Interceptor response
        }

        val path = originalRequest.url.encodedPath
        if (path.contains("verify-firebase-token")) {
            return@Interceptor response
        }
        if (originalRequest.header("X-Auth-Retried") == "1") {
            return@Interceptor response
        }

        val authHeader = originalRequest.header("Authorization")
        val anonBearer = "Bearer ${BuildConfig.SUPABASE_ANON_KEY}"
        if (authHeader.isNullOrBlank() || authHeader == anonBearer) {
            return@Interceptor response
        }

        val ctx = try {
            FunkyTalkApplication.getSafeAppContext()
        } catch (_: Exception) {
            null
        } ?: return@Interceptor response

        val refreshedUid = try {
            runBlocking {
                withTimeoutOrNull(AUTH_REFRESH_INTERCEPTOR_TIMEOUT_MS) {
                    SupabaseSessionManager.forceRefreshSession(ctx)
                }
            }
        } catch (_: Exception) {
            null
        }

        val updatedToken = SupabaseSessionManager.getAccessToken(ctx)
        if (refreshedUid.isNullOrBlank() || updatedToken.isNullOrBlank() || updatedToken == BuildConfig.SUPABASE_ANON_KEY) {
            return@Interceptor response
        }

        val freshBearer = "Bearer $updatedToken"
        try {
            response.close()
        } catch (_: Exception) {}
        val retriedRequest = originalRequest.newBuilder()
            .header("Authorization", freshBearer)
            .header("X-Auth-Retried", "1")
            .build()
        chain.proceed(retriedRequest)
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor(getIdempotentRetryInterceptor)
        .addInterceptor(authRetryInterceptor)
        .apply {
            if (BuildConfig.DEBUG) {
                val loggingInterceptor = HttpLoggingInterceptor { message ->
                    android.util.Log.d("OkHttp", message)
                }.apply {
                    redactHeader("Authorization")
                    redactHeader("apikey")
                    redactHeader("Cookie")
                    redactHeader("Set-Cookie")
                    level = HttpLoggingInterceptor.Level.HEADERS
                }
                addInterceptor(loggingInterceptor)
            }
        }
        .build()

    // Dedicated Edge Function OkHttpClient sharing the main connection pool/interceptors
    // with generous cold-start + Daily API round-trip timeouts.
    private val edgeClient: OkHttpClient = client.newBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(28, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .build()

    /**
     * Evicts idle/stale HTTP/2 sockets from the OkHttp connection pool (e.g. after Doze,
     * app backgrounding, or network transitions) so the next request opens a fresh connection.
     */
    fun evictConnections() {
        try {
            client.connectionPool.evictAll()
        } catch (_: Exception) {}
    }

    // Add https:// prefix if missing and trailing slash
    internal val baseUrl = BuildConfig.SUPABASE_URL.let {
        var url = it
        if (!url.startsWith("http")) {
            url = "https://$url"
        }
        if (!url.endsWith("/")) {
            url = "$url/"
        }
        url
    }

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    val retrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
    }

    val edgeRetrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(edgeClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
    }

    val api: SupabaseApi by lazy {
        retrofit.create(SupabaseApi::class.java)
    }

    val edgeApi: SupabaseApi by lazy {
        edgeRetrofit.create(SupabaseApi::class.java)
    }
}
