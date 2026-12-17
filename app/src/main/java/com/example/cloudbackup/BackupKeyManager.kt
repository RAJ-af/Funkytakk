package com.example.cloudbackup

import android.content.Context
import android.util.Log
import com.example.ActiveUserManager
import com.example.BuildConfig
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.crypto.BackupCrypto
import com.example.diagnostics.RestoreDiagnosticLogStore
import com.example.util.ChatBackupPreferencesManager
import com.google.android.gms.auth.blockstore.Blockstore
import com.google.android.gms.auth.blockstore.DeleteBytesRequest
import com.google.android.gms.auth.blockstore.RetrieveBytesRequest
import com.google.android.gms.auth.blockstore.StoreBytesData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Coordinates the 32-byte Zero-PIN Cloud Backup Key across:
 * 1) Local Android Keystore-wrapped SharedPreferences (per userId)
 * 2) Android Block Store (`shouldBackupToCloud = true`, keyed per `SHA-256(userId)`)
 * 3) Server escrow via `POST /functions/v1/backup-key`
 *
 * Security invariants:
 * - NEVER logs `backup_key` or key bytes in Logcat, Crashlytics, or exceptions.
 * - Always compares local/Block Store `key_check` against server `status.key_check`; server key wins.
 * - Only sends `replace = true` when user explicitly starts a fresh backup.
 */
object BackupKeyManager {
    private const val TAG = "BackupKeyManager"
    private const val RESTORE_TAG = "FT_RESTORE"
    private const val BLOCK_STORE_TIMEOUT_MS = 4_000L
    private const val KEY_LENGTH_BYTES = 32
    private const val KEY_CHECK_INFO = "funkytalk-backup-check"
    private const val KEY_NAME_PREFIX = "ft_backup_key_"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val operationMutex = Mutex()
    private val secureRandom = SecureRandom()

    data class KeyStatusResponse(
        val exists: Boolean,
        val keyVersion: Int = 1,
        val keyCheck: String? = null,
        val createdAt: String? = null
    )

    data class KeyFetchResponse(
        val backupKey: ByteArray,
        val keyVersion: Int = 1,
        val keyCheck: String
    ) {
        override fun toString(): String = "KeyFetchResponse(keyVersion=$keyVersion)"
    }

    sealed class PutResult {
        data object Success : PutResult()
        data object KeyExistsDifferent : PutResult()
    }

    internal interface KeyStoreAdapter {
        fun loadKey(context: Context, userId: String): ByteArray?
        fun saveKey(context: Context, userId: String, keyBytes: ByteArray)
        fun clearKey(context: Context, userId: String)
    }

    internal interface BlockStoreAdapter {
        suspend fun readKey(context: Context, keyName: String): ByteArray?
        suspend fun writeKey(context: Context, keyName: String, keyBytes: ByteArray)
        suspend fun deleteKey(context: Context, keyName: String)
    }

    internal interface EscrowServerAdapter {
        suspend fun status(context: Context, bearerToken: String): KeyStatusResponse
        suspend fun get(context: Context, bearerToken: String): KeyFetchResponse
        suspend fun put(context: Context, bearerToken: String, backupKeyB64: String, replace: Boolean): PutResult
        suspend fun refreshBearerToken(context: Context): String?
        suspend fun currentBearerToken(context: Context): String?
    }

    private val defaultKeyStoreAdapter = object : KeyStoreAdapter {
        override fun loadKey(context: Context, userId: String): ByteArray? {
            return BackupCrypto.loadZeroPinBackupKeyFromKeystore(context.applicationContext, userId)
        }

        override fun saveKey(context: Context, userId: String, keyBytes: ByteArray) {
            BackupCrypto.saveZeroPinBackupKeyToKeystore(context.applicationContext, keyBytes, userId)
        }

        override fun clearKey(context: Context, userId: String) {
            BackupCrypto.clearZeroPinBackupKeyFromKeystore(context.applicationContext, userId)
        }
    }

    private val defaultBlockStoreAdapter = object : BlockStoreAdapter {
        override suspend fun readKey(context: Context, keyName: String): ByteArray? {
            return try {
                val client = Blockstore.getClient(context.applicationContext)
                val req = RetrieveBytesRequest.Builder()
                    .setKeys(listOf(keyName))
                    .build()
                val response = withTimeoutOrNull(BLOCK_STORE_TIMEOUT_MS) {
                    client.retrieveBytes(req).await()
                }
                if (response == null) {
                    RestoreDiagnosticLogStore.append(
                        context,
                        "KEY_SYNC",
                        "Block Store read timed out after ${BLOCK_STORE_TIMEOUT_MS}ms; falling back to server escrow"
                    )
                    return null
                }
                val bytes = response.blockstoreDataMap[keyName]?.bytes
                RestoreDiagnosticLogStore.append(
                    context,
                    "KEY_SYNC",
                    "block_store read keyFound=${bytes != null} byteLen=${bytes?.size ?: 0}"
                )
                if (bytes != null && bytes.size == KEY_LENGTH_BYTES) bytes else null
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                RestoreDiagnosticLogStore.append(
                    context,
                    "KEY_SYNC",
                    "block_store read skipped (${t.javaClass.simpleName}: ${t.message})"
                )
                null
            }
        }

        override suspend fun writeKey(context: Context, keyName: String, keyBytes: ByteArray) {
            if (keyBytes.size != KEY_LENGTH_BYTES) return
            try {
                val client = Blockstore.getClient(context.applicationContext)
                val data = StoreBytesData.Builder()
                    .setKey(keyName)
                    .setBytes(keyBytes)
                    .setShouldBackupToCloud(true)
                    .build()
                val stored = withTimeoutOrNull(BLOCK_STORE_TIMEOUT_MS) {
                    client.storeBytes(data).await()
                    true
                }
                if (stored == null) {
                    RestoreDiagnosticLogStore.append(
                        context,
                        "KEY_SYNC",
                        "Block Store write timed out after ${BLOCK_STORE_TIMEOUT_MS}ms; local keystore copy preserved"
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Block Store write skipped: ${t.javaClass.simpleName}")
            }
        }

        override suspend fun deleteKey(context: Context, keyName: String) {
            try {
                val client = Blockstore.getClient(context.applicationContext)
                val req = DeleteBytesRequest.Builder()
                    .setKeys(listOf(keyName))
                    .build()
                withTimeoutOrNull(BLOCK_STORE_TIMEOUT_MS) {
                    client.deleteBytes(req).await()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Block Store delete skipped: ${t.javaClass.simpleName}")
            }
        }
    }

    // Dedicated OkHttpClient without HttpLoggingInterceptor so backup_key never appears in logs.
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val defaultServerAdapter = object : EscrowServerAdapter {
        private fun endpointUrl(): String = "${SupabaseClient.baseUrl}functions/v1/backup-key"

        override suspend fun currentBearerToken(context: Context): String? {
            val appCtx = context.applicationContext
            try {
                SupabaseSessionManager.ensureActiveSession(appCtx)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {}
            SupabaseSessionManager.getAuthenticatedBearerToken(appCtx)?.let { return it }
            return refreshBearerToken(appCtx)
        }

        override suspend fun refreshBearerToken(context: Context): String? {
            val appCtx = context.applicationContext
            try {
                SupabaseSessionManager.forceRefreshSession(appCtx)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {}
            return SupabaseSessionManager.getAuthenticatedBearerToken(appCtx)
        }

        override suspend fun status(context: Context, bearerToken: String): KeyStatusResponse {
            val payload = JSONObject().put("action", "status").toString()
            val (code, body) = executePost(bearerToken, payload, "status")
            Log.i(RESTORE_TAG, "backup-key status http=$code")
            if (code == 401) throw CloudBackupError.Unauthenticated(401)
            if (code !in 200..299) throw mapHttpError("status", code, body)
            return parseStatusJson(body)
        }

        override suspend fun get(context: Context, bearerToken: String): KeyFetchResponse {
            val payload = JSONObject().put("action", "get").toString()
            val (code, body) = executePost(bearerToken, payload, "get")
            Log.i(RESTORE_TAG, "backup-key get http=$code")
            if (code == 401) throw CloudBackupError.Unauthenticated(401)
            if (code !in 200..299) throw mapHttpError("get", code, body)
            return parseGetJson(body)
        }

        override suspend fun put(
            context: Context,
            bearerToken: String,
            backupKeyB64: String,
            replace: Boolean
        ): PutResult {
            val payload = JSONObject().apply {
                put("action", "put")
                put("backup_key", backupKeyB64)
                if (replace) put("replace", true)
            }.toString()
            val (code, body) = executePost(bearerToken, payload, "put")
            if (code == 401) throw CloudBackupError.Unauthenticated(401)
            if (code == 409) {
                val errCode = extractErrorCode(body)
                if (errCode == "key_exists_different" || errCode.isEmpty()) {
                    return PutResult.KeyExistsDifferent
                }
            }
            if (code !in 200..299) throw mapHttpError("put", code, body)
            return PutResult.Success
        }

        private fun executePost(bearerToken: String, jsonBody: String, actionLabel: String): Pair<Int, String> {
            val req = Request.Builder()
                .url(endpointUrl())
                .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                .header("Authorization", bearerToken)
                .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            return try {
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    resp.code to raw
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: IOException) {
                Log.w(TAG, "backup-key network error action=$actionLabel err=${e.javaClass.simpleName}")
                throw CloudBackupError.NetworkError(e)
            }
        }
    }

    internal fun blockStoreKeyName(userId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(userId.trim().toByteArray(Charsets.UTF_8))
        val hex16 = digest.joinToString("") { "%02x".format(it) }.take(16)
        return "$KEY_NAME_PREFIX$hex16"
    }

    internal fun keyCheckPrefix(keyCheck: String?): String {
        return keyCheck?.trim()?.take(4)?.takeIf { it.isNotEmpty() } ?: "none"
    }

    internal fun computeKeyCheck(backupKey: ByteArray): String {
        require(backupKey.size == KEY_LENGTH_BYTES) { "Invalid backup key length" }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(backupKey, "HmacSHA256"))
        val fullMac = mac.doFinal(KEY_CHECK_INFO.toByteArray(Charsets.UTF_8))
        val first16 = fullMac.copyOf(16)
        return Base64.getEncoder().encodeToString(first16)
    }

    internal fun resolveUserId(context: Context, explicitUserId: String? = null): String {
        return explicitUserId?.trim()?.takeIf { it.isNotBlank() }
            ?: SupabaseSessionManager.getUserId(context)?.trim()?.takeIf { it.isNotBlank() }
            ?: ActiveUserManager.requireActiveUid(context)
    }

    fun hasLocalKeyCached(context: Context, userId: String? = null): Boolean {
        val uid = runCatching { resolveUserId(context, userId) }.getOrNull() ?: return false
        return defaultKeyStoreAdapter.loadKey(context, uid) != null
    }

    /**
     * Resolves and verifies the active 32-byte backup key for [userId]:
     * (a) local Keystore-wrapped copy, (b) else Block Store, (c) else server escrow (`status` -> `get` or `put`).
     * Always verifies local/Block Store `key_check` against server `status.key_check`; server key wins.
     */
    suspend fun ensureKey(
        context: Context,
        userId: String? = null
    ): ByteArray = ensureKeyInternal(
        context = context,
        userId = userId,
        keyStore = defaultKeyStoreAdapter,
        blockStore = defaultBlockStoreAdapter,
        server = defaultServerAdapter
    )

    internal suspend fun ensureKeyInternal(
        context: Context,
        userId: String? = null,
        keyStore: KeyStoreAdapter,
        blockStore: BlockStoreAdapter,
        server: EscrowServerAdapter
    ): ByteArray = withContext(Dispatchers.IO) {
        val uid = resolveUserId(context, userId)
        val bsKeyName = blockStoreKeyName(uid)
        RestoreDiagnosticLogStore.append(context, "KEY_SYNC", "ensureKey start uidPresent=${uid.isNotBlank()}")

        operationMutex.withLock {
            // (a) local Keystore-wrapped copy, (b) else Block Store
            val fromKeystore = keyStore.loadKey(context, uid)?.takeIf { it.size == KEY_LENGTH_BYTES }
            val fromBlockStore = if (fromKeystore == null) {
                blockStore.readKey(context, bsKeyName)?.takeIf { it.size == KEY_LENGTH_BYTES }
            } else null
            val candidateKey = fromKeystore ?: fromBlockStore
            val candidateSource = when {
                fromKeystore != null -> "local"
                fromBlockStore != null -> "block_store"
                else -> "none"
            }

            // (c) Verify key_check against server status (or fetch/create on server)
            val status = withAuthRetryOnce(context, server) { token ->
                server.status(context, token)
            }

            val localCheck = candidateKey?.let { computeKeyCheck(it) }
            val serverCheck = status.keyCheck?.trim()?.takeIf { it.isNotEmpty() }
            RestoreDiagnosticLogStore.append(
                context,
                "KEY_SYNC",
                "ensureKey status exists=${status.exists} keySource=$candidateSource localCheck=${keyCheckPrefix(localCheck)} serverCheck=${keyCheckPrefix(serverCheck)}"
            )

            if (status.exists) {
                if (candidateKey != null && !serverCheck.isNullOrBlank() && localCheck == serverCheck) {
                    if (fromKeystore == null) {
                        keyStore.saveKey(context, uid, candidateKey)
                    } else {
                        // Keep Block Store hydrated in case it was cleared or never synced to cloud backup
                        blockStore.writeKey(context, bsKeyName, candidateKey)
                    }
                    RestoreDiagnosticLogStore.append(context, "KEY_SYNC", "ensureKey resolved source=$candidateSource keyCheck=${keyCheckPrefix(localCheck)}")
                    return@withLock candidateKey
                }

                // Either missing locally or key_check mismatched -> server key wins
                if (candidateKey != null) {
                    RestoreDiagnosticLogStore.append(
                        context,
                        "KEY_SYNC",
                        "ensureKey mismatch source=$candidateSource localCheck=${keyCheckPrefix(localCheck)} serverCheck=${keyCheckPrefix(serverCheck)}; fetching server key"
                    )
                }
                val fetched = fetchVerifiedKeyFromServer(context, server)
                persistEverywhere(context, uid, bsKeyName, fetched, keyStore, blockStore)
                RestoreDiagnosticLogStore.append(context, "KEY_SYNC", "ensureKey resolved source=server keyCheck=${keyCheckPrefix(computeKeyCheck(fetched))}")
                return@withLock fetched
            }

            // Server has no key yet -> reuse existing candidate or generate new 32-byte key
            val newKey = candidateKey ?: ByteArray(KEY_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
            val newKeyB64 = Base64.getEncoder().encodeToString(newKey)

            val putResult = withAuthRetryOnce(context, server) { token ->
                server.put(context, token, newKeyB64, replace = false)
            }

            when (putResult) {
                PutResult.Success -> {
                    persistEverywhere(context, uid, bsKeyName, newKey, keyStore, blockStore)
                    RestoreDiagnosticLogStore.append(context, "KEY_SYNC", "ensureKey registered new server key keyCheck=${keyCheckPrefix(computeKeyCheck(newKey))}")
                    newKey
                }
                PutResult.KeyExistsDifferent -> {
                    // Another device created a key first; server key wins
                    RestoreDiagnosticLogStore.append(context, "KEY_SYNC", "ensureKey put hit 409 key_exists_different; adopting server key")
                    val fetched = fetchVerifiedKeyFromServer(context, server)
                    persistEverywhere(context, uid, bsKeyName, fetched, keyStore, blockStore)
                    RestoreDiagnosticLogStore.append(context, "KEY_SYNC", "ensureKey resolved source=server_409 keyCheck=${keyCheckPrefix(computeKeyCheck(fetched))}")
                    fetched
                }
            }
        }
    }

    /**
     * Explicitly replaces the server + Block Store + local key (`replace: true`) ONLY when the user
     * taps "Start a fresh backup" (e.g., when migrating off an unrecoverable old test backup).
     */
    suspend fun startFreshBackupKey(
        context: Context,
        userId: String? = null
    ): ByteArray = startFreshBackupKeyInternal(
        context = context,
        userId = userId,
        keyStore = defaultKeyStoreAdapter,
        blockStore = defaultBlockStoreAdapter,
        server = defaultServerAdapter
    )

    internal suspend fun startFreshBackupKeyInternal(
        context: Context,
        userId: String? = null,
        keyStore: KeyStoreAdapter,
        blockStore: BlockStoreAdapter,
        server: EscrowServerAdapter,
        onClearCloudCache: () -> Unit = {
            val appCtx = context.applicationContext
            ChatBackupPreferencesManager.clearCloudBackupCache(appCtx)
            ChatBackupPreferencesManager.setCloudLastBackupTimestamp(appCtx, 0L)
        }
    ): ByteArray = withContext(Dispatchers.IO) {
        val uid = resolveUserId(context, userId)
        val bsKeyName = blockStoreKeyName(uid)

        operationMutex.withLock {
            val freshKey = ByteArray(KEY_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
            val freshKeyB64 = Base64.getEncoder().encodeToString(freshKey)
            withAuthRetryOnce(context, server) { token ->
                server.put(context, token, freshKeyB64, replace = true)
            }
            persistEverywhere(context, uid, bsKeyName, freshKey, keyStore, blockStore)
            onClearCloudCache()
            Log.i(TAG, "startFreshBackupKey replaced backup key on user action")
            freshKey
        }
    }

    /**
     * Deletes local Keystore + Block Store entries ONLY during Account Deletion (never on logout).
     */
    suspend fun deleteForAccountDeletion(
        context: Context,
        userId: String
    ) = deleteForAccountDeletionInternal(
        context = context,
        userId = userId,
        keyStore = defaultKeyStoreAdapter,
        blockStore = defaultBlockStoreAdapter
    )

    internal suspend fun deleteForAccountDeletionInternal(
        context: Context,
        userId: String,
        keyStore: KeyStoreAdapter,
        blockStore: BlockStoreAdapter
    ) = withContext(Dispatchers.IO) {
        val cleanUid = userId.trim()
        if (cleanUid.isEmpty()) return@withContext
        keyStore.clearKey(context, cleanUid)
        blockStore.deleteKey(context, blockStoreKeyName(cleanUid))
    }

    private suspend fun persistEverywhere(
        context: Context,
        userId: String,
        blockStoreKeyName: String,
        keyBytes: ByteArray,
        keyStore: KeyStoreAdapter,
        blockStore: BlockStoreAdapter
    ) {
        keyStore.saveKey(context, userId, keyBytes)
        blockStore.writeKey(context, blockStoreKeyName, keyBytes)
    }

    private suspend fun fetchVerifiedKeyFromServer(
        context: Context,
        server: EscrowServerAdapter
    ): ByteArray {
        val fetched = withAuthRetryOnce(context, server) { token ->
            server.get(context, token)
        }
        val keyBytes = fetched.backupKey
        if (keyBytes.size != KEY_LENGTH_BYTES) {
            throw CloudBackupError.ServiceUnavailable("invalid_key_length", 500, "Backup is temporarily unavailable")
        }
        val computedCheck = computeKeyCheck(keyBytes)
        val serverCheck = fetched.keyCheck.trim()
        Log.i(
            RESTORE_TAG,
            "server key fetched computedCheck=${keyCheckPrefix(computedCheck)} serverCheck=${keyCheckPrefix(serverCheck)}"
        )
        if (serverCheck.isNotBlank() && computedCheck != serverCheck) {
            Log.e(
                RESTORE_TAG,
                "server key_check mismatch computed=${keyCheckPrefix(computedCheck)} server=${keyCheckPrefix(serverCheck)}"
            )
            throw CloudBackupError.DecryptionFailed(message = "Server backup key check verification failed.")
        }
        return keyBytes
    }

    private suspend fun <T> withAuthRetryOnce(
        context: Context,
        server: EscrowServerAdapter,
        block: suspend (bearerToken: String) -> T
    ): T {
        val initialToken = server.currentBearerToken(context)
            ?: throw CloudBackupError.Unauthenticated(401)
        return try {
            block(initialToken)
        } catch (unauth: CloudBackupError.Unauthenticated) {
            val refreshedToken = server.refreshBearerToken(context)
                ?: throw unauth
            block(refreshedToken)
        }
    }

    internal fun parseStatusJson(rawBody: String): KeyStatusResponse {
        val obj = JSONObject(rawBody)
        val rawCheck = obj.optString("key_check", "").trim()
        val rawCreated = obj.optString("created_at", "").trim()
        return KeyStatusResponse(
            exists = obj.optBoolean("exists", false),
            keyVersion = obj.optInt("key_version", 1),
            keyCheck = rawCheck.takeIf { it.isNotBlank() && it != "null" },
            createdAt = rawCreated.takeIf { it.isNotBlank() && it != "null" }
        )
    }

    internal fun parseGetJson(rawBody: String): KeyFetchResponse {
        val obj = JSONObject(rawBody)
        val b64 = obj.optString("backup_key", "").trim()
        if (b64.isEmpty()) {
            Log.e(RESTORE_TAG, "server backup-key get returned empty key")
            throw CloudBackupError.ServiceUnavailable("empty_key", 500, "Backup is temporarily unavailable")
        }
        val decoded = try {
            Base64.getDecoder().decode(b64)
        } catch (e: Exception) {
            Log.e(RESTORE_TAG, "server backup-key Base64 decode failed: ${e.javaClass.simpleName}: ${e.message}")
            throw CloudBackupError.ServiceUnavailable("invalid_key_encoding", 500, "Backup is temporarily unavailable")
        }
        if (decoded.size != KEY_LENGTH_BYTES) {
            throw CloudBackupError.ServiceUnavailable("invalid_key_length", 500, "Backup is temporarily unavailable")
        }
        return KeyFetchResponse(
            backupKey = decoded,
            keyVersion = obj.optInt("key_version", 1),
            keyCheck = obj.optString("key_check", "").trim()
        )
    }

    private fun extractErrorCode(rawBody: String): String {
        return runCatching {
            val trimmed = rawBody.trim()
            if (trimmed.startsWith("{")) {
                JSONObject(trimmed).optString("error", "").trim()
            } else ""
        }.getOrDefault("")
    }

    internal fun mapHttpError(action: String, httpCode: Int, rawBody: String): CloudBackupError {
        val errCode = extractErrorCode(rawBody)
        Log.w(TAG, "backup-key failed action=$action http=$httpCode code=${errCode.ifEmpty { "none" }}")
        return when {
            httpCode == 401 || errCode == "unauthorized" -> CloudBackupError.Unauthenticated(401)
            httpCode == 429 || errCode == "rate_limited" -> CloudBackupError.RateLimited(
                429,
                "Too many backup requests. Please wait and try again later."
            )
            httpCode == 404 || errCode == "not_found" -> CloudBackupError.InvalidRequest(
                "not_found",
                404,
                "No backup key found for this account."
            )
            httpCode == 503 || httpCode == 500 || httpCode == 502 || httpCode == 504 ||
                errCode == "kek_missing" || errCode == "unwrap_failed" -> CloudBackupError.ServiceUnavailable(
                code = errCode.ifEmpty { CloudBackupError.CODE_BACKUP_SERVICE_ERROR },
                httpCode = httpCode,
                message = "Backup is temporarily unavailable"
            )
            else -> CloudBackupError.Unknown(
                httpCode = httpCode,
                code = errCode.ifEmpty { CloudBackupError.CODE_UNKNOWN },
                message = "Backup key request failed (HTTP $httpCode)"
            )
        }
    }
}
