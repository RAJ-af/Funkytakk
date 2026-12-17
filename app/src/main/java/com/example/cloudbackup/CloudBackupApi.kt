package com.example.cloudbackup

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.SupabaseClient
import com.example.SupabaseSessionManager
import com.example.diagnostics.RestoreDiagnosticLogStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

data class UploadUrlResponse(
    val uploadUrl: String,
    val objectKey: String,
    val expiresIn: Int,
    val headers: Map<String, String>,
    val usedBytes: Long,
    val quotaBytes: Long
)

data class DownloadUrlResponse(
    val downloadUrl: String,
    val expiresIn: Int
)

data class B2BackupObject(
    val objectKey: String,
    val size: Long,
    val lastModified: String
)

data class ListBackupsResponse(
    val objects: List<B2BackupObject>,
    val totalBytes: Long,
    val complete: Boolean
)

data class CloudBackupStatus(
    val enabled: Boolean,
    val usedBytes: Long,
    val quotaBytes: Long,
    val objectCount: Int,
    val lastBackupAt: String?
)

/**
 * Transport layer for Backblaze B2 encrypted backups via the `b2-backup` Supabase Edge Function
 * and direct presigned PUT/GET transfers.
 *
 * Security invariants:
 * - NEVER logs `upload_url` or `download_url` (they contain B2 SigV4 signatures).
 * - NEVER adds `Authorization` header to direct B2 requests.
 * - Uses fixed `contentLength()` File RequestBody for B2 PUT (no chunked transfer encoding).
 */
object CloudBackupApi {
    private const val TAG = "CloudBackupApi"
    private const val RESTORE_TAG = "FT_RESTORE"
    private const val MAX_TRANSFER_ATTEMPTS = 3
    private val TRANSFER_RETRY_BACKOFF_MS = longArrayOf(1000L, 2500L)

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val OCTET_MEDIA_TYPE = "application/octet-stream".toMediaType()

    private val CHAT_ID_INVALID_CHARS = Regex("[^a-zA-Z0-9_-]")
    private val FILE_NAME_INVALID_CHARS = Regex("[^a-zA-Z0-9._-]")

    // Edge Function + RPC calls: 10s connect, 25s read/write, shares Supabase auth retry & GET retry.
    // Intentionally omits HttpLoggingInterceptor so presigned URLs never appear in logs.
    private val edgeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor(SupabaseClient.getIdempotentRetryInterceptor)
            .addInterceptor(SupabaseClient.authRetryInterceptor)
            .build()
    }

    // Direct Backblaze B2 upload/download client: 10s connect, 60s read/write socket timeouts.
    // Zero Supabase interceptors, zero Authorization header injection, zero logging.
    private val b2TransferClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun edgeBaseUrl(): String {
        return "${SupabaseClient.baseUrl}functions/v1/b2-backup"
    }

    private fun rpcStatusUrl(): String {
        return "${SupabaseClient.baseUrl}rest/v1/rpc/get_cloud_backup_status"
    }

    private suspend fun requireBearerToken(context: Context): String {
        try {
            SupabaseSessionManager.ensureActiveSession(context)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "ensureActiveSession failed: ${t.javaClass.simpleName}")
        }

        SupabaseSessionManager.getAuthenticatedBearerToken(context)?.let { return it }

        try {
            SupabaseSessionManager.forceRefreshSession(context)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "forceRefreshSession failed: ${t.javaClass.simpleName}")
        }

        return SupabaseSessionManager.getAuthenticatedBearerToken(context)
            ?: run {
                Log.e(RESTORE_TAG, "auth token missing after refresh")
                throw CloudBackupError.Unauthenticated()
            }
    }

    suspend fun requestUploadUrl(
        context: Context,
        category: String,
        chatId: String? = null,
        fileName: String? = null,
        sizeBytes: Long
    ): UploadUrlResponse = withContext(Dispatchers.IO) {
        val token = requireBearerToken(context)
        val payload = JSONObject().apply {
            put("category", category)
            if (category == "chat_chunk") {
                val safeChatId = sanitizeChatId(chatId.orEmpty())
                if (safeChatId.isEmpty()) {
                    throw CloudBackupError.InvalidRequest("invalid_chat_id", 400, "Missing chat_id for chat_chunk")
                }
                put("chat_id", safeChatId)
            }
            if (category != "manifest") {
                val safeFile = sanitizeEncFileName(fileName.orEmpty())
                put("file_name", safeFile)
            }
            put("size_bytes", sizeBytes)
        }.toString()

        val req = Request.Builder()
            .url("${edgeBaseUrl()}/upload-url")
            .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
            .header("Authorization", token)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        executeEdgeRequest(context, req, category) { rawBody ->
            parseUploadUrlJson(rawBody)
        }
    }

    suspend fun requestDownloadUrl(
        context: Context,
        objectKey: String
    ): DownloadUrlResponse = withContext(Dispatchers.IO) {
        val token = requireBearerToken(context)
        val payload = JSONObject().apply {
            put("object_key", objectKey)
        }.toString()

        val req = Request.Builder()
            .url("${edgeBaseUrl()}/download-url")
            .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
            .header("Authorization", token)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        executeEdgeRequest(context, req, "download_url") { rawBody ->
            parseDownloadUrlJson(rawBody)
        }
    }

    suspend fun listBackups(context: Context): ListBackupsResponse = withContext(Dispatchers.IO) {
        val token = requireBearerToken(context)
        val req = Request.Builder()
            .url("${edgeBaseUrl()}/list-backups")
            .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
            .header("Authorization", token)
            .get()
            .build()

        executeEdgeRequest(context, req, "list_backups") { rawBody ->
            parseListBackupsJson(rawBody).also { parsed ->
                RestoreDiagnosticLogStore.append(
                    context,
                    "CLOUD_API",
                    "list-backups ok objects=${parsed.objects.size} totalBytes=${parsed.totalBytes} complete=${parsed.complete}"
                )
            }
        }
    }

    suspend fun status(context: Context): CloudBackupStatus = withContext(Dispatchers.IO) {
        val token = requireBearerToken(context)
        val req = Request.Builder()
            .url(rpcStatusUrl())
            .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
            .header("Authorization", token)
            .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            .build()

        executeEdgeRequest(context, req, "status") { rawBody ->
            parseStatusJson(rawBody)
        }
    }

    /**
     * Requests a presigned B2 upload URL and uploads [file] with fixed Content-Length.
     * Retries a failed PUT up to 3 times with backoff, requesting a fresh upload_url each attempt.
     */
    suspend fun uploadEncrypted(
        context: Context,
        file: File,
        category: String,
        chatId: String? = null,
        fileName: String? = null
    ): UploadUrlResponse = withContext(Dispatchers.IO) {
        if (!file.exists()) {
            throw CloudBackupError.InvalidRequest("invalid_file", 400, "Encrypted upload file does not exist")
        }
        val fileSize = file.length()
        if (fileSize <= 0L) {
            throw CloudBackupError.InvalidRequest("invalid_size", 400, "Encrypted upload file is empty")
        }

        var lastError: CloudBackupError? = null

        for (attempt in 0 until MAX_TRANSFER_ATTEMPTS) {
            if (attempt > 0) {
                delay(TRANSFER_RETRY_BACKOFF_MS[(attempt - 1).coerceAtMost(TRANSFER_RETRY_BACKOFF_MS.lastIndex)])
            }

            // Always ask the edge function for a fresh 5-minute upload_url on each attempt.
            // Do not swallow quota/disabled/rate-limit/auth errors from upload-url itself.
            val ticket = requestUploadUrl(
                context = context,
                category = category,
                chatId = chatId,
                fileName = fileName,
                sizeBytes = fileSize
            )

            try {
                val fileBody = FixedLengthFileRequestBody(file, fileSize)
                val putBuilder = Request.Builder()
                    .url(ticket.uploadUrl)
                    .put(fileBody)

                // Apply signed headers cleanly without adding an Authorization header.
                for ((headerName, headerValue) in ticket.headers) {
                    if (headerName.equals("Authorization", ignoreCase = true)) continue
                    // Use Request.Builder.header() which replaces rather than duplicates Content-Length.
                    if (headerName.equals("Content-Length", ignoreCase = true)) {
                        putBuilder.header("Content-Length", fileSize.toString())
                    } else {
                        putBuilder.header(headerName, headerValue)
                    }
                }
                if (!ticket.headers.keys.any { it.equals("Content-Length", ignoreCase = true) }) {
                    putBuilder.header("Content-Length", fileSize.toString())
                }

                b2TransferClient.newCall(putBuilder.build()).execute().use { resp ->
                    if (resp.isSuccessful) {
                        Log.i(TAG, "B2 PUT ok category=$category http=${resp.code} bytes=$fileSize")
                        return@withContext ticket
                    }
                    val httpCode = resp.code
                    val errSnippet = runCatching { resp.body?.string()?.take(2048) }.getOrNull()
                    val b2XmlCode = parseB2XmlErrorCode(errSnippet)
                    Log.w(
                        TAG,
                        "B2 PUT failed category=$category http=$httpCode b2Code=${b2XmlCode ?: "none"} attempt=${attempt + 1}"
                    )
                    lastError = mapB2TransferHttpError(httpCode, b2XmlCode, isUpload = true)
                    if (httpCode == 400 || httpCode == 404) {
                        throw lastError!!
                    }
                }
            } catch (e: IOException) {
                Log.w(TAG, "B2 PUT IO error category=$category error=${e.javaClass.simpleName} attempt=${attempt + 1}")
                lastError = CloudBackupError.NetworkError(e)
            }
        }

        throw (lastError ?: CloudBackupError.Unknown(null, message = "Upload failed after retries"))
    }

    /**
     * Requests a presigned B2 download URL and streams encrypted bytes to a temporary file
     * before atomically moving it to [targetFile].
     *
     * Verifies HTTP status, logs B2 XML `<Code>` on error (never URLs), and checks downloaded
     * byte count against [expectedSizeBytes] when provided.
     */
    suspend fun downloadEncrypted(
        context: Context,
        objectKey: String,
        targetFile: File,
        expectedSizeBytes: Long? = null
    ): File = withContext(Dispatchers.IO) {
        val parent = targetFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }

        val safeLabel = objectKey.substringAfterLast('/')
        var lastError: CloudBackupError? = null

        for (attempt in 0 until MAX_TRANSFER_ATTEMPTS) {
            if (attempt > 0) {
                delay(TRANSFER_RETRY_BACKOFF_MS[(attempt - 1).coerceAtMost(TRANSFER_RETRY_BACKOFF_MS.lastIndex)])
            }

            val ticket = requestDownloadUrl(context, objectKey)
            val tempFile = File(parent ?: context.cacheDir, "${targetFile.name}.${UUID.randomUUID()}.tmp")

            try {
                Log.i(RESTORE_TAG, "b2 download start object=$safeLabel expectedBytes=${expectedSizeBytes ?: -1L} attempt=${attempt + 1}")
                val getReq = Request.Builder()
                    .url(ticket.downloadUrl)
                    .get()
                    .build()

                b2TransferClient.newCall(getReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val httpCode = resp.code
                        val errSnippet = runCatching { resp.body?.string()?.take(2048) }.getOrNull()
                        val b2XmlCode = parseB2XmlErrorCode(errSnippet)
                        Log.w(
                            RESTORE_TAG,
                            "b2 download failed object=$safeLabel http=$httpCode b2Code=${b2XmlCode ?: "none"} attempt=${attempt + 1}"
                        )
                        lastError = mapB2TransferHttpError(httpCode, b2XmlCode, isUpload = false)
                        tempFile.delete()
                        if (httpCode == 404) {
                            throw lastError!!
                        }
                        continue
                    }

                    val body = resp.body
                    if (body == null) {
                        Log.w(RESTORE_TAG, "b2 download empty body object=$safeLabel http=${resp.code} attempt=${attempt + 1}")
                        lastError = CloudBackupError.DownloadFailed(resp.code, "empty_body", "Download failed (${resp.code})")
                        tempFile.delete()
                        continue
                    }

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var read: Int
                            while (input.read(buffer).also { read = it } != -1) {
                                output.write(buffer, 0, read)
                            }
                            output.fd.sync()
                        }
                    }

                    val actualBytes = tempFile.length()
                    Log.i(
                        RESTORE_TAG,
                        "b2 download ok object=$safeLabel http=${resp.code} bytes=$actualBytes expectedBytes=${expectedSizeBytes ?: -1L}"
                    )

                    if (actualBytes <= 0L || (expectedSizeBytes != null && expectedSizeBytes > 0L && actualBytes != expectedSizeBytes)) {
                        Log.w(
                            TAG,
                            "B2 GET size mismatch object=$safeLabel downloaded=$actualBytes expected=${expectedSizeBytes ?: -1L} attempt=${attempt + 1}"
                        )
                        tempFile.delete()
                        lastError = CloudBackupError.DownloadFailed(
                            httpCode = resp.code,
                            b2Code = "size_mismatch",
                            message = "Download failed (${resp.code})"
                        )
                        continue
                    }

                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }
                    return@withContext targetFile
                }
            } catch (ce: CancellationException) {
                tempFile.delete()
                throw ce
            } catch (e: CloudBackupError) {
                tempFile.delete()
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "B2 GET IO error object=$safeLabel err=${e.javaClass.simpleName} msg=${e.message} attempt=${attempt + 1}")
                tempFile.delete()
                lastError = CloudBackupError.NetworkError(e, message = "Download failed (network)")
            } catch (t: Throwable) {
                tempFile.delete()
                throw t
            }
        }

        throw (lastError ?: CloudBackupError.Unknown(null, message = "Download failed"))
    }

    private fun <T> executeEdgeRequest(
        context: Context? = null,
        request: Request,
        operationLabel: String,
        parser: (String) -> T
    ): T {
        val startedMs = System.currentTimeMillis()
        try {
            edgeClient.newCall(request).execute().use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                val elapsedMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L)
                if (!resp.isSuccessful) {
                    val mapped = parseErrorResponse(resp.code, rawBody)
                    RestoreDiagnosticLogStore.append(
                        context,
                        "EDGE_HTTP",
                        "op=$operationLabel http=${resp.code} code=${mapped.code} elapsedMs=$elapsedMs",
                        isError = true
                    )
                    throw mapped
                }
                if (operationLabel == "download_url" || operationLabel == "list_backups") {
                    RestoreDiagnosticLogStore.append(
                        context,
                        "EDGE_HTTP",
                        "op=$operationLabel http=${resp.code} elapsedMs=$elapsedMs"
                    )
                }
                return parser(rawBody)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: CloudBackupError) {
            throw e
        } catch (e: IOException) {
            val elapsedMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L)
            RestoreDiagnosticLogStore.append(
                context,
                "EDGE_NET",
                "op=$operationLabel network failure elapsedMs=$elapsedMs",
                isError = true,
                throwable = e
            )
            throw CloudBackupError.NetworkError(e)
        } catch (e: Exception) {
            RestoreDiagnosticLogStore.append(
                context,
                "EDGE_PARSE",
                "op=$operationLabel parse failure",
                isError = true,
                throwable = e
            )
            throw CloudBackupError.Unknown(null, message = e.message ?: "Unexpected edge error")
        }
    }

    internal fun parseErrorResponse(httpCode: Int, rawBody: String): CloudBackupError {
        val parsedCode = runCatching {
            val trimmed = rawBody.trim()
            if (trimmed.startsWith("{")) {
                JSONObject(trimmed).optString("error", "").trim()
            } else ""
        }.getOrDefault("")

        return when {
            parsedCode == CloudBackupError.CODE_BACKUP_DISABLED || (httpCode == 403 && parsedCode.isEmpty()) ->
                CloudBackupError.BackupDisabled(httpCode)
            parsedCode == CloudBackupError.CODE_QUOTA_EXCEEDED ->
                CloudBackupError.QuotaExceeded(httpCode)
            parsedCode == CloudBackupError.CODE_FILE_TOO_LARGE ->
                CloudBackupError.FileTooLarge(httpCode)
            parsedCode == CloudBackupError.CODE_STORAGE_FULL || httpCode == 507 ->
                CloudBackupError.StorageFull(httpCode)
            parsedCode == CloudBackupError.CODE_RATE_LIMITED || httpCode == 429 ->
                CloudBackupError.RateLimited(httpCode)
            parsedCode == CloudBackupError.CODE_UNAUTHENTICATED || httpCode == 401 ->
                CloudBackupError.Unauthenticated(httpCode)
            parsedCode == CloudBackupError.CODE_B2_NOT_CONFIGURED || httpCode == 503 ->
                CloudBackupError.ServiceUnavailable(parsedCode.ifEmpty { CloudBackupError.CODE_B2_NOT_CONFIGURED }, httpCode)
            parsedCode == CloudBackupError.CODE_BACKUP_SERVICE_ERROR || httpCode == 502 ->
                CloudBackupError.ServiceUnavailable(parsedCode.ifEmpty { CloudBackupError.CODE_BACKUP_SERVICE_ERROR }, httpCode)
            parsedCode.startsWith("invalid_") || httpCode == 400 ->
                CloudBackupError.InvalidRequest(parsedCode.ifEmpty { "invalid_request" }, httpCode)
            httpCode == 413 ->
                CloudBackupError.QuotaExceeded(httpCode)
            else ->
                CloudBackupError.Unknown(
                    httpCode = httpCode,
                    code = parsedCode.ifEmpty { CloudBackupError.CODE_UNKNOWN },
                    message = "Backup service returned HTTP $httpCode"
                )
        }
    }

    internal fun parseB2XmlErrorCode(rawBody: String?): String? {
        if (rawBody.isNullOrBlank()) return null
        val match = Regex("<Code>\\s*([^<\\s]+)\\s*</Code>", RegexOption.IGNORE_CASE).find(rawBody)
        return match?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun mapB2TransferHttpError(
        httpCode: Int,
        b2XmlCode: String? = null,
        isUpload: Boolean = false
    ): CloudBackupError {
        if (!isUpload) {
            return CloudBackupError.DownloadFailed(
                httpCode = httpCode,
                b2Code = b2XmlCode,
                message = "Download failed ($httpCode)"
            )
        }
        return when (httpCode) {
            429 -> CloudBackupError.RateLimited(httpCode)
            507 -> CloudBackupError.StorageFull(httpCode)
            502, 503, 504 -> CloudBackupError.ServiceUnavailable(CloudBackupError.CODE_BACKUP_SERVICE_ERROR, httpCode)
            403 -> CloudBackupError.ServiceUnavailable(b2XmlCode ?: "b2_signature_or_forbidden", httpCode)
            else -> CloudBackupError.Unknown(
                httpCode = httpCode,
                code = b2XmlCode ?: CloudBackupError.CODE_UNKNOWN,
                message = "Storage transfer failed with HTTP $httpCode"
            )
        }
    }

    internal fun parseUploadUrlJson(rawBody: String): UploadUrlResponse {
        val obj = JSONObject(rawBody)
        val headersObj = obj.optJSONObject("headers")
        val headers = mutableMapOf<String, String>()
        if (headersObj != null) {
            val keys = headersObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                headers[k] = headersObj.optString(k, "")
            }
        }
        return UploadUrlResponse(
            uploadUrl = obj.getString("upload_url"),
            objectKey = obj.getString("object_key"),
            expiresIn = obj.optInt("expires_in", 300),
            headers = headers,
            usedBytes = obj.optLong("used_bytes", 0L),
            quotaBytes = obj.optLong("quota_bytes", 0L)
        )
    }

    internal fun parseDownloadUrlJson(rawBody: String): DownloadUrlResponse {
        val obj = JSONObject(rawBody)
        return DownloadUrlResponse(
            downloadUrl = obj.getString("download_url"),
            expiresIn = obj.optInt("expires_in", 300)
        )
    }

    internal fun parseListBackupsJson(rawBody: String): ListBackupsResponse {
        val obj = JSONObject(rawBody)
        val arr = obj.optJSONArray("objects")
        val list = mutableListOf<B2BackupObject>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                list.add(
                    B2BackupObject(
                        objectKey = item.optString("object_key", ""),
                        size = item.optLong("size", 0L),
                        lastModified = item.optString("last_modified", "")
                    )
                )
            }
        }
        return ListBackupsResponse(
            objects = list,
            totalBytes = obj.optLong("total_bytes", 0L),
            complete = obj.optBoolean("complete", true)
        )
    }

    internal fun parseStatusJson(rawBody: String): CloudBackupStatus {
        val obj = JSONObject(rawBody)
        return CloudBackupStatus(
            enabled = obj.optBoolean("enabled", false),
            usedBytes = obj.optLong("used_bytes", 0L),
            quotaBytes = obj.optLong("quota_bytes", 500L * 1024L * 1024L),
            objectCount = obj.optInt("object_count", 0),
            lastBackupAt = obj.optString("last_backup_at", "").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    internal fun sanitizeChatId(rawChatId: String): String {
        val cleaned = rawChatId.trim().replace(CHAT_ID_INVALID_CHARS, "_")
        if (cleaned.isEmpty()) return ""
        return if (cleaned.length <= 64) cleaned else cleaned.take(64)
    }

    internal fun sanitizeEncFileName(rawName: String): String {
        val base = rawName.trim()
            .replace(FILE_NAME_INVALID_CHARS, "_")
            .removeSuffix(".enc")
        val cleanBase = if (base.isBlank()) UUID.randomUUID().toString() else base
        val maxBaseLen = 100 - 4 // leave space for ".enc"
        return "${cleanBase.take(maxBaseLen)}.enc"
    }

    private class FixedLengthFileRequestBody(
        private val file: File,
        private val exactLength: Long
    ) : RequestBody() {
        override fun contentType() = OCTET_MEDIA_TYPE
        override fun contentLength(): Long = exactLength
        override fun writeTo(sink: BufferedSink) {
            file.source().use { source ->
                sink.writeAll(source)
            }
        }
    }
}
