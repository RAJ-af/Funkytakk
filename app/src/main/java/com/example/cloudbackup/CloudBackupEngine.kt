package com.example.cloudbackup

import android.content.Context
import android.util.Log
import com.example.ActiveUserManager
import com.example.AppFlagsRepository
import com.example.SupabaseSessionManager
import com.example.crypto.BackupCrypto
import com.example.crypto.BackupHeader
import com.example.crypto.VaultSecurityManager
import com.example.db.DmMediaDownloadState
import com.example.db.EncryptedChatDatabase
import com.example.db.LocalDmConversation
import com.example.db.LocalDmMessage
import com.example.db.LocalDmMessageReaction
import com.example.db.LocalGroupConversation
import com.example.db.LocalGroupMessage
import com.example.db.LocalMessageReaction
import com.example.repository.GroupChatRepository
import com.example.util.ChatBackupPreferencesManager
import com.example.util.ChatBackupWatermark
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class CloudBackupSummary(
    val hasBackup: Boolean,
    val dateString: String = "",
    val sizeString: String = "",
    val sizeBytes: Long = 0L,
    val headerJson: String? = null,
    val uid: String? = null,
    val objectCount: Int = 0,
    val usedBytes: Long = 0L,
    val quotaBytes: Long = 500L * 1024L * 1024L,
    val keyScheme: String? = null
)

data class CloudChatChunkEntry(
    val objectKey: String,
    val chatId: String,
    val sanitizedChatId: String,
    val fileName: String,
    val dateTag: String,
    val sequence: Int,
    val sha256: String,
    val sizeBytes: Long,
    val minTs: Long,
    val maxTs: Long,
    val messageCount: Int
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("object_key", objectKey)
        put("chat_id", chatId)
        put("sanitized_chat_id", sanitizedChatId)
        put("file_name", fileName)
        put("date_tag", dateTag)
        put("seq", sequence)
        put("sha256", sha256)
        put("size", sizeBytes)
        put("min_ts", minTs)
        put("max_ts", maxTs)
        put("msg_count", messageCount)
    }

    companion object {
        fun fromJson(obj: JSONObject): CloudChatChunkEntry = CloudChatChunkEntry(
            objectKey = obj.getString("object_key"),
            chatId = obj.optString("chat_id", ""),
            sanitizedChatId = obj.optString("sanitized_chat_id", ""),
            fileName = obj.getString("file_name"),
            dateTag = obj.optString("date_tag", ""),
            sequence = obj.optInt("seq", 1),
            sha256 = obj.optString("sha256", ""),
            sizeBytes = obj.optLong("size", 0L),
            minTs = obj.optLong("min_ts", 0L),
            maxTs = obj.optLong("max_ts", 0L),
            messageCount = obj.optInt("msg_count", 0)
        )
    }
}

data class CloudMediaEntry(
    val sha256: String,
    val objectKey: String,
    val fileName: String,
    val category: String, // "image" | "audio" | "video"
    val sizeBytes: Long,
    val mimeType: String? = null,
    val fileExt: String = "dat"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("sha256", sha256)
        put("object_key", objectKey)
        put("file_name", fileName)
        put("category", category)
        put("size", sizeBytes)
        if (!mimeType.isNullOrBlank()) put("mime", mimeType)
        put("ext", fileExt)
    }

    companion object {
        fun fromJson(obj: JSONObject): CloudMediaEntry = CloudMediaEntry(
            sha256 = obj.getString("sha256"),
            objectKey = obj.getString("object_key"),
            fileName = obj.getString("file_name"),
            category = obj.optString("category", "image"),
            sizeBytes = obj.optLong("size", 0L),
            mimeType = obj.optString("mime").takeIf { it.isNotBlank() },
            fileExt = obj.optString("ext", "dat")
        )
    }
}

data class CloudBackupManifest(
    val version: Int = 2,
    val updatedAt: Long = System.currentTimeMillis(),
    val chatChunks: List<CloudChatChunkEntry> = emptyList(),
    val mediaMap: Map<String, CloudMediaEntry> = emptyMap(),
    val headerJson: String? = null,
    val keyScheme: String? = null
) {
    fun toJson(): String = JSONObject().apply {
        put("version", version)
        put("updated_at", updatedAt)
        val chunksArr = JSONArray()
        chatChunks.forEach { chunksArr.put(it.toJson()) }
        put("chat_chunks", chunksArr)
        val mediaArr = JSONArray()
        mediaMap.values.forEach { mediaArr.put(it.toJson()) }
        put("media_entries", mediaArr)
        if (!headerJson.isNullOrBlank()) {
            put("header_json", headerJson)
        }
        if (!keyScheme.isNullOrBlank()) {
            put("key_scheme", keyScheme)
        }
    }.toString()

    companion object {
        fun fromJson(raw: String): CloudBackupManifest {
            val obj = try {
                JSONObject(raw)
            } catch (e: Exception) {
                throw CloudBackupError.UnsupportedFormat()
            }
            val version = obj.optInt("version", 2)
            if (version !in 1..2) {
                throw CloudBackupError.UnsupportedFormat()
            }
            val chunksArr = obj.optJSONArray("chat_chunks") ?: JSONArray()
            val chunks = mutableListOf<CloudChatChunkEntry>()
            for (i in 0 until chunksArr.length()) {
                chunks.add(CloudChatChunkEntry.fromJson(chunksArr.getJSONObject(i)))
            }
            val mediaArr = obj.optJSONArray("media_entries") ?: JSONArray()
            val map = linkedMapOf<String, CloudMediaEntry>()
            for (i in 0 until mediaArr.length()) {
                val entry = CloudMediaEntry.fromJson(mediaArr.getJSONObject(i))
                map[entry.sha256] = entry
            }
            return CloudBackupManifest(
                version = version,
                updatedAt = obj.optLong("updated_at", System.currentTimeMillis()),
                chatChunks = chunks,
                mediaMap = map,
                headerJson = obj.optString("header_json").takeIf { it.isNotBlank() && it != "null" },
                keyScheme = obj.optString("key_scheme").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }
}

/**
 * Envelope stored inside `backups/<user_id>/manifest.enc` so no extra server category is needed:
 * preserves [BackupHeader] (PBKDF2 salt/nonce/wrapped_key/uid) for password backups, or
 * `key_scheme = "backup_key_v1"` for zero-PIN backups alongside AES-256-GCM encrypted [CloudBackupManifest].
 */
object CloudManifestEnvelope {
    private const val FORMAT_VERSION = 2

    data class UnpackedEnvelope(
        val format: Int,
        val headerJson: String?,
        val encryptedManifestBytes: ByteArray,
        val keyScheme: String? = null,
        val uid: String? = null
    )

    fun pack(
        headerJson: String?,
        encryptedManifestBytes: ByteArray,
        keyScheme: String? = null,
        uid: String? = null
    ): ByteArray {
        val encB64 = java.util.Base64.getEncoder().encodeToString(encryptedManifestBytes)
        val root = JSONObject().apply {
            put("format", FORMAT_VERSION)
            if (!headerJson.isNullOrBlank()) {
                put("header", JSONObject(headerJson))
            }
            if (!keyScheme.isNullOrBlank()) {
                put("key_scheme", keyScheme)
            }
            if (!uid.isNullOrBlank()) {
                put("uid", uid)
            }
            put("manifest_enc", encB64)
        }
        return root.toString().toByteArray(Charsets.UTF_8)
    }

    fun unpack(rawBytes: ByteArray): UnpackedEnvelope {
        if (rawBytes.isEmpty()) {
            throw CloudBackupError.UnsupportedFormat()
        }
        val text = String(rawBytes, Charsets.UTF_8)
        val obj = try {
            JSONObject(text)
        } catch (_: Exception) {
            throw CloudBackupError.UnsupportedFormat()
        }
        val format = obj.optInt("format", FORMAT_VERSION)
        if (format !in 1..FORMAT_VERSION) {
            throw CloudBackupError.UnsupportedFormat()
        }
        val headerObj = obj.optJSONObject("header")
        val keyScheme = obj.optString("key_scheme", "").trim().takeIf { it.isNotBlank() && it != "null" }
        if (headerObj == null && keyScheme == null) {
            Log.e("FT_RESTORE", "manifest envelope missing both header and key_scheme")
            throw CloudBackupError.UnsupportedFormat()
        }
        val uid = obj.optString("uid", "").trim().takeIf { it.isNotBlank() && it != "null" }
            ?: headerObj?.optString("uid", "")?.trim()?.takeIf { it.isNotBlank() && it != "null" }
        val encB64 = obj.optString("manifest_enc", "").trim().takeIf { it.isNotBlank() }
            ?: run {
                Log.e("FT_RESTORE", "manifest envelope missing manifest_enc")
                throw CloudBackupError.UnsupportedFormat()
            }
        val encBytes = try {
            java.util.Base64.getDecoder().decode(encB64)
        } catch (e: Exception) {
            Log.e("FT_RESTORE", "manifest_enc Base64 decode failed: ${e.javaClass.simpleName}: ${e.message}")
            throw CloudBackupError.UnsupportedFormat()
        }
        return UnpackedEnvelope(
            format = format,
            headerJson = headerObj?.toString(),
            encryptedManifestBytes = encBytes,
            keyScheme = keyScheme,
            uid = uid
        )
    }
}

sealed class CloudBackupProbeResult {
    data class Found(val summary: CloudBackupSummary) : CloudBackupProbeResult()
    data object NotFound : CloudBackupProbeResult()
    data class LegacyUnsupported(val message: String = "This old test backup can't be restored") : CloudBackupProbeResult()
    data class Error(val message: String) : CloudBackupProbeResult()
}

internal data class QueuedMediaUpload(
    val sha256: String,
    val file: File,
    val category: String, // "image" | "audio" | "video"
    val fileName: String,
    val mimeType: String?,
    val fileExt: String
)

private data class LocalMediaCandidate(
    val file: File,
    val category: String,
    val sha256: String,
    val fileName: String,
    val mimeType: String?,
    val fileExt: String
)

object CloudBackupEngine {
    private const val TAG = "CloudBackupEngine"
    private const val RESTORE_TAG = "FT_RESTORE"
    private const val CHUNK_MAX_MESSAGES = 1000
    private const val MAX_MEDIA_FILE_BYTES = 100L * 1024L * 1024L
    private const val MANIFEST_AAD = "manifest.enc"
    private const val B2_URI_PREFIX = "b2://"
    const val KEY_SCHEME_BACKUP_KEY_V1 = "backup_key_v1"

    private fun resolveHeaderUid(context: Context): String {
        return FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: ActiveUserManager.requireActiveUid(context)
    }

    internal fun resolveCandidateUids(context: Context): List<String> {
        val firebaseUid = runCatching {
            FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() }
        }.getOrNull()
        val supaUid = SupabaseSessionManager.getUserId(context)?.takeIf { it.isNotBlank() }
        val activeUid = ActiveUserManager.getActiveUid(context)?.takeIf { it.isNotBlank() }
        return listOfNotNull(supaUid, firebaseUid, activeUid).distinct()
    }

    fun hasMasterKeyAndHeaderReady(context: Context): Boolean {
        if (AppFlagsRepository.flags.value.zeroPinBackupEnabled) {
            return BackupKeyManager.hasLocalKeyCached(context)
        }
        if (BackupCrypto.loadMasterKeyFromKeystore(context) == null) return false
        val cachedManifest = ChatBackupPreferencesManager.getCloudManifestCacheJson(context)
        if (!cachedManifest.isNullOrBlank()) {
            val parsed = runCatching { CloudBackupManifest.fromJson(cachedManifest) }.getOrNull()
            if (!parsed?.headerJson.isNullOrBlank()) return true
        }
        return false
    }

    suspend fun initializeCloudBackupHeader(
        context: Context,
        vaultPassword: String
    ): ByteArray = withContext(Dispatchers.IO) {
        val headerUid = resolveHeaderUid(context)
        val candidateUids = resolveCandidateUids(context)
        val remoteListing = CloudBackupApi.listBackups(context)
        val remoteManifestObj = remoteListing.objects.firstOrNull {
            it.objectKey.endsWith("/manifest.enc") || it.objectKey == "manifest.enc"
        }

        val masterKey: ByteArray
        val resolvedManifest: CloudBackupManifest
        val resolvedHeaderJson: String

        if (remoteManifestObj != null) {
            val tempFile = File(context.cacheDir, "cloud_init_manifest_${UUID.randomUUID()}.enc")
            try {
                CloudBackupApi.downloadEncrypted(
                    context = context,
                    objectKey = remoteManifestObj.objectKey,
                    targetFile = tempFile,
                    expectedSizeBytes = remoteManifestObj.size.takeIf { it > 0L }
                )
                val envelope = CloudManifestEnvelope.unpack(tempFile.readBytes())
                val envHeaderJson = envelope.headerJson ?: throw CloudBackupError.UnsupportedFormat()
                masterKey = try {
                    BackupCrypto.unwrapMasterKeyForAnyUid(envHeaderJson, vaultPassword, candidateUids)
                } catch (e: IllegalArgumentException) {
                    if (e.message?.contains("another FunkyTalk account", ignoreCase = true) == true) throw e
                    throw IllegalArgumentException("Wrong password")
                } catch (_: javax.crypto.AEADBadTagException) {
                    throw IllegalArgumentException("Wrong password")
                } catch (e: Exception) {
                    if (e.message?.contains("another FunkyTalk account", ignoreCase = true) == true) throw e
                    throw IllegalArgumentException("Wrong password")
                }
                val decryptedBytes = BackupCrypto.decryptChunk(envelope.encryptedManifestBytes, MANIFEST_AAD, masterKey)
                val existingManifest = CloudBackupManifest.fromJson(String(decryptedBytes, Charsets.UTF_8))
                resolvedHeaderJson = envHeaderJson
                resolvedManifest = existingManifest.copy(headerJson = envHeaderJson)
            } finally {
                tempFile.delete()
            }
        } else {
            // Prepare key & header locally; manifest.enc is uploaded LAST only after chunks & media succeed.
            masterKey = BackupCrypto.loadMasterKeyFromKeystore(context) ?: BackupCrypto.generateMasterKey()
            val headerObj = BackupCrypto.wrapMasterKey(masterKey, vaultPassword, headerUid)
            resolvedHeaderJson = headerObj.toJson()
            resolvedManifest = CloudBackupManifest(
                version = 2,
                updatedAt = System.currentTimeMillis(),
                chatChunks = emptyList(),
                mediaMap = emptyMap(),
                headerJson = resolvedHeaderJson
            )
        }

        BackupCrypto.saveMasterKeyToKeystore(context, masterKey)
        val vaultKey = VaultSecurityManager.getVaultKeyForBackgroundBackup(context)
        if (vaultKey != null) {
            BackupCrypto.saveVaultKeyToKeystore(context, vaultKey)
        }
        ChatBackupPreferencesManager.setCloudManifestCacheJson(context, resolvedManifest.toJson())
        if (resolvedManifest.mediaMap.isNotEmpty()) {
            persistMediaMap(context, resolvedManifest.mediaMap)
        }
        masterKey
    }

    suspend fun probeCloudBackup(context: Context): CloudBackupProbeResult = withContext(Dispatchers.IO) {
        AppFlagsRepository.init(context)
        if (!AppFlagsRepository.flags.value.cloudBackupEnabled) {
            AppFlagsRepository.refresh(context)
            if (!AppFlagsRepository.flags.value.cloudBackupEnabled) {
                return@withContext CloudBackupProbeResult.NotFound
            }
        }
        val zeroPinEnabled = AppFlagsRepository.flags.value.zeroPinBackupEnabled
        try {
            Log.i(TAG, "probe step=list_backups zeroPin=$zeroPinEnabled")
            val listing = CloudBackupApi.listBackups(context)
            val status = runCatching { CloudBackupApi.status(context) }.getOrNull()
            val usedBytes = status?.usedBytes ?: listing.totalBytes
            val quotaBytes = status?.quotaBytes ?: ChatBackupPreferencesManager.getCloudQuotaBytes(context)

            ChatBackupPreferencesManager.setCloudUsedBytes(context, usedBytes)
            ChatBackupPreferencesManager.setCloudQuotaBytes(context, quotaBytes)

            val manifestObj = listing.objects.firstOrNull {
                it.objectKey.endsWith("/manifest.enc") || it.objectKey == "manifest.enc"
            } ?: return@withContext CloudBackupProbeResult.NotFound

            Log.i(RESTORE_TAG, "probe download_manifest listedBytes=${manifestObj.size}")
            val tempManifest = File(context.cacheDir, "cloud_probe_manifest_${UUID.randomUUID()}.enc")
            val (headerJson, uid, keyScheme) = try {
                CloudBackupApi.downloadEncrypted(
                    context = context,
                    objectKey = manifestObj.objectKey,
                    targetFile = tempManifest,
                    expectedSizeBytes = manifestObj.size.takeIf { it > 0L }
                )
                val rawBytes = tempManifest.readBytes()
                val env = CloudManifestEnvelope.unpack(rawBytes)
                Log.i(
                    RESTORE_TAG,
                    "probe unpack_manifest bytes=${rawBytes.size} format=${env.format} keyScheme=${env.keyScheme ?: "none"} hasHeader=${env.headerJson != null}"
                )
                if (zeroPinEnabled) {
                    if (env.keyScheme != KEY_SCHEME_BACKUP_KEY_V1) {
                        Log.w(RESTORE_TAG, "probe rejecting manifest keyScheme=${env.keyScheme ?: "none"}")
                        throw CloudBackupError.LegacyBackupUnsupported()
                    }
                    Triple(env.headerJson, env.uid, env.keyScheme)
                } else {
                    val headerRaw = env.headerJson ?: throw CloudBackupError.UnsupportedFormat()
                    val headerObj = try {
                        BackupHeader.fromJson(headerRaw)
                    } catch (_: Exception) {
                        throw CloudBackupError.UnsupportedFormat()
                    }
                    Triple(headerRaw, headerObj.uid, env.keyScheme)
                }
            } finally {
                tempManifest.delete()
            }

            val totalBytes = listing.totalBytes.takeIf { it > 0L } ?: usedBytes
            val sizeStr = if (totalBytes > 0L) {
                String.format(Locale.US, "%.2f MB", totalBytes.toDouble() / (1024 * 1024))
            } else {
                "Unknown size"
            }

            val parsedDate = parseIsoTimestampOrFallback(
                status?.lastBackupAt ?: manifestObj.lastModified,
                ChatBackupPreferencesManager.getCloudLastBackupTimestamp(context)
            )
            val dateStr = if (parsedDate > 0L) {
                SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()).format(Date(parsedDate))
            } else {
                "Available in Cloud"
            }

            CloudBackupProbeResult.Found(
                CloudBackupSummary(
                    hasBackup = true,
                    dateString = dateStr,
                    sizeString = sizeStr,
                    sizeBytes = totalBytes,
                    headerJson = headerJson,
                    uid = uid,
                    objectCount = listing.objects.size,
                    usedBytes = usedBytes,
                    quotaBytes = quotaBytes,
                    keyScheme = keyScheme
                )
            )
        } catch (e: CloudBackupError.LegacyBackupUnsupported) {
            Log.w(RESTORE_TAG, "probe failed: legacy_backup_unsupported: ${e.message}")
            CloudBackupProbeResult.LegacyUnsupported(e.message)
        } catch (e: CloudBackupError.BackupDisabled) {
            Log.w(RESTORE_TAG, "probe failed: backup_disabled")
            CloudBackupProbeResult.NotFound
        } catch (e: CloudBackupError.UnsupportedFormat) {
            Log.e(RESTORE_TAG, "probe failed: ${e.javaClass.simpleName}: ${e.message}")
            CloudBackupProbeResult.Error("Backup format not supported")
        } catch (e: CloudBackupError.DownloadFailed) {
            Log.e(RESTORE_TAG, "probe failed: DownloadFailed http=${e.httpCode} b2=${e.b2Code}: ${e.message}")
            CloudBackupProbeResult.Error("Download failed (${e.httpCode ?: "?"})")
        } catch (e: CloudBackupError.NetworkError) {
            Log.e(RESTORE_TAG, "probe failed: ${e.javaClass.simpleName}: ${e.message}")
            CloudBackupProbeResult.Error("Download failed (network)")
        } catch (e: CloudBackupError) {
            Log.e(RESTORE_TAG, "probe failed: ${e.javaClass.simpleName} http=${e.httpCode} code=${e.code}: ${e.message}")
            CloudBackupProbeResult.Error(e.httpCode?.let { "Download failed ($it)" } ?: e.message)
        } catch (e: Exception) {
            Log.e(RESTORE_TAG, "probe unexpected failure: ${e.javaClass.simpleName}: ${e.message}", e)
            CloudBackupProbeResult.Error("Download failed: ${e.javaClass.simpleName}")
        }
    }

    suspend fun checkCloudBackup(context: Context): CloudBackupSummary? {
        return when (val result = probeCloudBackup(context)) {
            is CloudBackupProbeResult.Found -> result.summary
            else -> null
        }
    }

    suspend fun refreshStatus(context: Context): CloudBackupStatus? = withContext(Dispatchers.IO) {
        if (!AppFlagsRepository.flags.value.cloudBackupEnabled) return@withContext null
        try {
            val st = CloudBackupApi.status(context)
            ChatBackupPreferencesManager.setCloudUsedBytes(context, st.usedBytes)
            ChatBackupPreferencesManager.setCloudQuotaBytes(context, st.quotaBytes)
            val lastTs = parseIsoTimestampOrFallback(st.lastBackupAt, 0L)
            if (lastTs > 0L && lastTs > ChatBackupPreferencesManager.getCloudLastBackupTimestamp(context)) {
                ChatBackupPreferencesManager.setCloudLastBackupTimestamp(context, lastTs)
            }
            st
        } catch (e: CloudBackupError.BackupDisabled) {
            null
        } catch (e: Exception) {
            Log.w(TAG, "Failed to refresh cloud backup status: ${e.javaClass.simpleName}")
            null
        }
    }

    suspend fun performBackup(
        context: Context,
        onProgress: ((percent: Int, text: String) -> Unit)? = null,
        isCancelled: () -> Boolean = { false }
    ): Boolean = withContext(Dispatchers.IO) {
        AppFlagsRepository.init(context)
        if (!AppFlagsRepository.flags.value.cloudBackupEnabled) {
            AppFlagsRepository.refresh(context)
            if (!AppFlagsRepository.flags.value.cloudBackupEnabled) {
                throw CloudBackupError.BackupDisabled()
            }
        }
        val zeroPinEnabled = AppFlagsRepository.flags.value.zeroPinBackupEnabled

        val backupUserId = if (zeroPinEnabled) BackupKeyManager.resolveUserId(context) else null
        val masterKey = if (zeroPinEnabled) {
            onProgress?.invoke(3, "Preparing backup key...")
            BackupKeyManager.ensureKey(context, backupUserId)
        } else {
            BackupCrypto.loadMasterKeyFromKeystore(context) ?: run {
                val cachedPw = ChatBackupPreferencesManager.getCachedVaultPassword(context)
                if (!cachedPw.isNullOrBlank()) {
                    initializeCloudBackupHeader(context, cachedPw)
                } else {
                    throw IllegalStateException("Backup master key is missing. Password setup required.")
                }
            }
        }

        val activeVaultKey = VaultSecurityManager.getVaultKeyForBackgroundBackup(context)
            ?: if (zeroPinEnabled && !VaultSecurityManager.isVaultConfigured(context)) {
                // Local chat vault hasn't been initialized yet -> no local encrypted chats to back up yet
                ChatBackupPreferencesManager.setCloudLastBackupTimestamp(context, System.currentTimeMillis())
                onProgress?.invoke(100, "Backup complete!")
                return@withContext true
            } else if (zeroPinEnabled) {
                throw IllegalStateException("Please open Chats once to unlock local messages for backup.")
            } else {
                throw IllegalStateException("Vault is locked. Password required.")
            }

        onProgress?.invoke(5, "Checking cloud storage...")

        // Load manifest cache or sync from remote manifest.enc if cache empty
        val listing = CloudBackupApi.listBackups(context)
        var baseManifest = loadLocalManifestCache(context)?.takeIf { cached ->
            !zeroPinEnabled || cached.keyScheme == KEY_SCHEME_BACKUP_KEY_V1
        }
        if (baseManifest == null) {
            val remoteManifest = listing.objects.firstOrNull {
                it.objectKey.endsWith("/manifest.enc") || it.objectKey == "manifest.enc"
            }
            if (remoteManifest != null) {
                val tempManifest = File(context.cacheDir, "cloud_sync_manifest_${UUID.randomUUID()}.enc")
                try {
                    CloudBackupApi.downloadEncrypted(
                        context = context,
                        objectKey = remoteManifest.objectKey,
                        targetFile = tempManifest,
                        expectedSizeBytes = remoteManifest.size.takeIf { it > 0L }
                    )
                    val envelope = CloudManifestEnvelope.unpack(tempManifest.readBytes())
                    if (!zeroPinEnabled || envelope.keyScheme == KEY_SCHEME_BACKUP_KEY_V1) {
                        val decryptedBytes = BackupCrypto.decryptChunk(envelope.encryptedManifestBytes, MANIFEST_AAD, masterKey)
                        baseManifest = CloudBackupManifest.fromJson(String(decryptedBytes, Charsets.UTF_8))
                            .copy(headerJson = envelope.headerJson, keyScheme = envelope.keyScheme)
                        ChatBackupPreferencesManager.setCloudManifestCacheJson(context, baseManifest.toJson())
                    } else {
                        Log.w(TAG, "Ignoring legacy test manifest during Zero-PIN backup")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Could not sync prior cloud manifest: ${e.javaClass.simpleName}")
                } finally {
                    tempManifest.delete()
                }
            }
        }

        val headerJson: String? = if (zeroPinEnabled) {
            null
        } else {
            baseManifest?.headerJson ?: run {
                val cachedPw = ChatBackupPreferencesManager.getCachedVaultPassword(context)
                if (!cachedPw.isNullOrBlank()) {
                    BackupCrypto.wrapMasterKey(masterKey, cachedPw, resolveHeaderUid(context)).toJson()
                } else {
                    throw IllegalStateException("Backup header missing. Please unlock with your backup password.")
                }
            }
        }

        val remoteKeys = listing.objects.map { it.objectKey }.toSet()
        val persistedMedia = loadPersistedMediaMap(context)
        val mergedMediaMap = linkedMapOf<String, CloudMediaEntry>().apply {
            putAll(baseManifest?.mediaMap.orEmpty())
            putAll(persistedMedia)
            // Only keep entries whose keys still exist on remote if listing succeeded cleanly
            if (listing.complete) {
                val validKeys = entries.filter { it.value.objectKey in remoteKeys }.associate { it.key to it.value }
                clear()
                putAll(validKeys)
            }
        }

        val existingChunks = baseManifest?.chatChunks.orEmpty().toMutableList()
        val oldWatermarks = ChatBackupPreferencesManager.getChatWatermarks(context).toMutableMap()
        val nextWatermarks = oldWatermarks.toMutableMap()

        if (isCancelled()) return@withContext false
        onProgress?.invoke(15, "Reading local chats...")

        val db = EncryptedChatDatabase.getInstance(context, activeVaultKey)
        val dmConversations = db.conversationDao().getAllConversationsList()
        val groupConversations = db.groupConversationDao().getAllJoinedGroupsList()

        val includeMedia = ChatBackupPreferencesManager.getIncludeMedia(context)
        val now = System.currentTimeMillis()
        val todayTag = utcDateTag(now)

        val pendingChatChunks = mutableListOf<Pair<CloudChatChunkEntry, File>>()
        val pendingMediaQueue = linkedMapOf<String, QueuedMediaUpload>()

        val totalChats = (dmConversations.size + groupConversations.size).coerceAtLeast(1)
        var chatIdx = 0

        try {
            // 1. Export incremental DM chat chunks first
            for (conv in dmConversations) {
                if (isCancelled()) return@withContext false
                chatIdx++
                onProgress?.invoke(15 + (chatIdx * 20 / totalChats), "Preparing chats ($chatIdx/$totalChats)...")

                val wm = oldWatermarks[conv.id] ?: ChatBackupWatermark()
                val allMsgs = db.messageDao().getMessagesList(conv.id)
                    .sortedWith(compareBy<LocalDmMessage> { it.timestamp }.thenBy { it.id })
                val allReactions = db.dmMessageReactionDao().getReactionsForConversationList(conv.id)
                    .sortedBy { it.ts }

                val newMsgs = allMsgs.filter { m ->
                    m.timestamp > wm.lastMessageTimestamp ||
                        (m.timestamp == wm.lastMessageTimestamp && m.id !in wm.lastIdsAtTimestamp)
                }
                val newReactions = allReactions.filter { it.ts > wm.lastReactionTimestamp }

                if (newMsgs.isEmpty() && newReactions.isEmpty()) continue

                val sanitizedChatId = CloudBackupApi.sanitizeChatId(conv.id)
                var nextSeq = nextSequenceForChatDate(existingChunks + pendingChatChunks.map { it.first }, sanitizedChatId, todayTag)

                val msgMediaCandidates = mutableMapOf<String, LocalMediaCandidate>()
                if (includeMedia) {
                    for (m in newMsgs) {
                        val candidate = extractDmMediaCandidate(m)
                        if (candidate != null) {
                            msgMediaCandidates[m.id] = candidate
                            if (!mergedMediaMap.containsKey(candidate.sha256) && !pendingMediaQueue.containsKey(candidate.sha256)) {
                                pendingMediaQueue[candidate.sha256] = QueuedMediaUpload(
                                    sha256 = candidate.sha256,
                                    file = candidate.file,
                                    category = candidate.category,
                                    fileName = candidate.fileName,
                                    mimeType = candidate.mimeType,
                                    fileExt = candidate.fileExt
                                )
                            }
                        }
                    }
                }

                val batches = if (newMsgs.isNotEmpty()) newMsgs.chunked(CHUNK_MAX_MESSAGES) else listOf(emptyList())
                batches.forEachIndexed { batchIdx, batch ->
                    val ndjson = StringBuilder()
                    ndjson.append(buildDmConvJson(conv).toString()).append('\n')

                    batch.forEach { msg ->
                        ndjson.append(buildDmMsgJson(msg, msgMediaCandidates[msg.id]).toString()).append('\n')
                    }

                    val batchReactions = if (batchIdx == batches.lastIndex) {
                        newReactions
                    } else {
                        val ids = batch.map { it.id }.toSet()
                        newReactions.filter { it.targetMessageId in ids }
                    }
                    batchReactions.forEach { r ->
                        ndjson.append(buildDmReactionJson(r).toString()).append('\n')
                    }

                    val chunkFileName = CloudBackupApi.sanitizeEncFileName("${todayTag}_${nextSeq}.enc")
                    nextSeq++

                    val gzipped = gzipCompress(ndjson.toString().toByteArray(Charsets.UTF_8))
                    val encryptedBytes = BackupCrypto.encryptChunk(gzipped, chunkFileName, masterKey)
                    val tempChunkFile = File(context.cacheDir, "b2_chunk_${UUID.randomUUID()}.enc")
                    tempChunkFile.writeBytes(encryptedBytes)

                    val minTs = batch.minOfOrNull { it.timestamp } ?: wm.lastMessageTimestamp
                    val maxTs = batch.maxOfOrNull { it.timestamp } ?: wm.lastMessageTimestamp
                    pendingChatChunks.add(
                        CloudChatChunkEntry(
                            objectKey = "", // Filled on upload response
                            chatId = conv.id,
                            sanitizedChatId = sanitizedChatId,
                            fileName = chunkFileName,
                            dateTag = todayTag,
                            sequence = nextSeq - 1,
                            sha256 = calculateSha256(encryptedBytes),
                            sizeBytes = tempChunkFile.length(),
                            minTs = minTs,
                            maxTs = maxTs,
                            messageCount = batch.size
                        ) to tempChunkFile
                    )
                }

                val newestTs = allMsgs.lastOrNull()?.timestamp ?: wm.lastMessageTimestamp
                val newestIds = allMsgs.filter { it.timestamp == newestTs }.map { it.id }
                val newestReactionTs = allReactions.lastOrNull()?.ts ?: wm.lastReactionTimestamp
                nextWatermarks[conv.id] = ChatBackupWatermark(newestTs, newestIds, newestReactionTs)
            }

            // 2. Export incremental Group chat chunks
            for (group in groupConversations) {
                if (isCancelled()) return@withContext false
                chatIdx++
                onProgress?.invoke(15 + (chatIdx * 20 / totalChats), "Preparing chats ($chatIdx/$totalChats)...")

                val wm = oldWatermarks[group.id] ?: ChatBackupWatermark()
                val allMsgs = db.groupMessageDao().getGroupMessagesList(group.id, now)
                    .sortedWith(compareBy<LocalGroupMessage> { it.timestamp }.thenBy { it.id })
                val allReactions = db.messageReactionDao().getReactionsForGroupList(group.id)
                    .sortedBy { it.ts }

                val newMsgs = allMsgs.filter { m ->
                    m.timestamp > wm.lastMessageTimestamp ||
                        (m.timestamp == wm.lastMessageTimestamp && m.id !in wm.lastIdsAtTimestamp)
                }
                val newReactions = allReactions.filter { it.ts > wm.lastReactionTimestamp }

                if (newMsgs.isEmpty() && newReactions.isEmpty()) continue

                val sanitizedChatId = CloudBackupApi.sanitizeChatId(group.id)
                var nextSeq = nextSequenceForChatDate(existingChunks + pendingChatChunks.map { it.first }, sanitizedChatId, todayTag)

                val msgMediaCandidates = mutableMapOf<String, LocalMediaCandidate>()
                if (includeMedia) {
                    for (m in newMsgs) {
                        val candidate = extractGroupMediaCandidate(m)
                        if (candidate != null) {
                            msgMediaCandidates[m.id] = candidate
                            if (!mergedMediaMap.containsKey(candidate.sha256) && !pendingMediaQueue.containsKey(candidate.sha256)) {
                                pendingMediaQueue[candidate.sha256] = QueuedMediaUpload(
                                    sha256 = candidate.sha256,
                                    file = candidate.file,
                                    category = candidate.category,
                                    fileName = candidate.fileName,
                                    mimeType = candidate.mimeType,
                                    fileExt = candidate.fileExt
                                )
                            }
                        }
                    }
                }

                val batches = if (newMsgs.isNotEmpty()) newMsgs.chunked(CHUNK_MAX_MESSAGES) else listOf(emptyList())
                batches.forEachIndexed { batchIdx, batch ->
                    val ndjson = StringBuilder()
                    ndjson.append(buildGroupConvJson(group).toString()).append('\n')

                    batch.forEach { msg ->
                        ndjson.append(buildGroupMsgJson(msg, msgMediaCandidates[msg.id]).toString()).append('\n')
                    }

                    val batchReactions = if (batchIdx == batches.lastIndex) {
                        newReactions
                    } else {
                        val ids = batch.map { it.id }.toSet()
                        newReactions.filter { it.targetMessageId in ids }
                    }
                    batchReactions.forEach { r ->
                        ndjson.append(buildGroupReactionJson(r).toString()).append('\n')
                    }

                    val chunkFileName = CloudBackupApi.sanitizeEncFileName("${todayTag}_${nextSeq}.enc")
                    nextSeq++

                    val gzipped = gzipCompress(ndjson.toString().toByteArray(Charsets.UTF_8))
                    val encryptedBytes = BackupCrypto.encryptChunk(gzipped, chunkFileName, masterKey)
                    val tempChunkFile = File(context.cacheDir, "b2_chunk_${UUID.randomUUID()}.enc")
                    tempChunkFile.writeBytes(encryptedBytes)

                    val minTs = batch.minOfOrNull { it.timestamp } ?: wm.lastMessageTimestamp
                    val maxTs = batch.maxOfOrNull { it.timestamp } ?: wm.lastMessageTimestamp
                    pendingChatChunks.add(
                        CloudChatChunkEntry(
                            objectKey = "",
                            chatId = group.id,
                            sanitizedChatId = sanitizedChatId,
                            fileName = chunkFileName,
                            dateTag = todayTag,
                            sequence = nextSeq - 1,
                            sha256 = calculateSha256(encryptedBytes),
                            sizeBytes = tempChunkFile.length(),
                            minTs = minTs,
                            maxTs = maxTs,
                            messageCount = batch.size
                        ) to tempChunkFile
                    )
                }

                val newestTs = allMsgs.lastOrNull()?.timestamp ?: wm.lastMessageTimestamp
                val newestIds = allMsgs.filter { it.timestamp == newestTs }.map { it.id }
                val newestReactionTs = allReactions.lastOrNull()?.ts ?: wm.lastReactionTimestamp
                nextWatermarks[group.id] = ChatBackupWatermark(newestTs, newestIds, newestReactionTs)
            }

            // 3. Upload ALL chat message chunks FIRST
            val uploadedNewChunks = mutableListOf<CloudChatChunkEntry>()
            val totalChunksToUpload = pendingChatChunks.size
            for ((idx, pair) in pendingChatChunks.withIndex()) {
                if (isCancelled()) return@withContext false
                val (chunkEntry, tempFile) = pair
                onProgress?.invoke(
                    35 + ((idx + 1) * 30 / totalChunksToUpload.coerceAtLeast(1)),
                    "Uploading messages (${idx + 1}/$totalChunksToUpload)..."
                )
                val ticket = CloudBackupApi.uploadEncrypted(
                    context = context,
                    file = tempFile,
                    category = "chat_chunk",
                    chatId = chunkEntry.sanitizedChatId,
                    fileName = chunkEntry.fileName
                )
                uploadedNewChunks.add(chunkEntry.copy(objectKey = ticket.objectKey))
                ChatBackupPreferencesManager.setCloudUsedBytes(context, ticket.usedBytes)
                ChatBackupPreferencesManager.setCloudQuotaBytes(context, ticket.quotaBytes)
            }

            // 4. Upload Media strictly in priority order: image -> audio -> video
            val sortedMediaQueue = sortMediaByPriority(pendingMediaQueue.values.toList())
            var hitStorageFullOnMedia = false
            val totalMedia = sortedMediaQueue.size

            for ((idx, mediaItem) in sortedMediaQueue.withIndex()) {
                if (isCancelled()) return@withContext false
                onProgress?.invoke(
                    65 + ((idx + 1) * 25 / totalMedia.coerceAtLeast(1)),
                    "Backing up media (${idx + 1}/$totalMedia)..."
                )

                val encMediaFile = File(context.cacheDir, "b2_media_${UUID.randomUUID()}.enc")
                try {
                    FileInputStream(mediaItem.file).use { fis ->
                        FileOutputStream(encMediaFile).use { fos ->
                            BackupCrypto.encryptMediaStream(fis, fos, masterKey, mediaItem.fileName.toByteArray(Charsets.UTF_8))
                        }
                    }

                    if (encMediaFile.length() > MAX_MEDIA_FILE_BYTES) {
                        Log.w(TAG, "Skipping media category=${mediaItem.category}: encrypted size exceeds 100 MB")
                        continue
                    }

                    val ticket = CloudBackupApi.uploadEncrypted(
                        context = context,
                        file = encMediaFile,
                        category = mediaItem.category,
                        fileName = mediaItem.fileName
                    )
                    val entry = CloudMediaEntry(
                        sha256 = mediaItem.sha256,
                        objectKey = ticket.objectKey,
                        fileName = mediaItem.fileName,
                        category = mediaItem.category,
                        sizeBytes = encMediaFile.length(),
                        mimeType = mediaItem.mimeType,
                        fileExt = mediaItem.fileExt
                    )
                    mergedMediaMap[mediaItem.sha256] = entry
                    persistMediaMap(context, mergedMediaMap)
                    ChatBackupPreferencesManager.setCloudUsedBytes(context, ticket.usedBytes)
                    ChatBackupPreferencesManager.setCloudQuotaBytes(context, ticket.quotaBytes)
                } catch (_: CloudBackupError.FileTooLarge) {
                    Log.w(TAG, "Skipping oversized media category=${mediaItem.category}")
                    continue
                } catch (_: CloudBackupError.QuotaExceeded) {
                    hitStorageFullOnMedia = true
                    break
                } catch (_: CloudBackupError.StorageFull) {
                    hitStorageFullOnMedia = true
                    break
                } finally {
                    encMediaFile.delete()
                }
            }

            if (isCancelled()) return@withContext false

            // 5. Upload manifest.enc LAST (only AFTER all chunks & media succeeded, and only if data exists or changed)
            val hasRemoteManifest = remoteKeys.any { it.endsWith("/manifest.enc") || it == "manifest.enc" }
            val hasMediaDelta = mergedMediaMap.size != (baseManifest?.mediaMap?.size ?: 0)
            val hasChanges = uploadedNewChunks.isNotEmpty() || hasMediaDelta || (!hasRemoteManifest && existingChunks.isNotEmpty())
            if (hasChanges) {
                onProgress?.invoke(92, "Finalizing cloud index...")
                val resolvedScheme = if (zeroPinEnabled) KEY_SCHEME_BACKUP_KEY_V1 else null
                val finalManifest = CloudBackupManifest(
                    version = 2,
                    updatedAt = System.currentTimeMillis(),
                    chatChunks = existingChunks + uploadedNewChunks,
                    mediaMap = mergedMediaMap,
                    headerJson = headerJson,
                    keyScheme = resolvedScheme
                )
                Log.i(TAG, "backup step=upload_manifest_last chunks=${finalManifest.chatChunks.size} media=${finalManifest.mediaMap.size} scheme=${resolvedScheme ?: "legacy"}")
                val manifestTicket = uploadManifestEnvelope(
                    context = context,
                    headerJson = headerJson,
                    manifest = finalManifest,
                    masterKey = masterKey,
                    keyScheme = resolvedScheme,
                    uid = backupUserId
                )
                ChatBackupPreferencesManager.setCloudManifestCacheJson(context, finalManifest.toJson())
                ChatBackupPreferencesManager.setCloudUsedBytes(context, manifestTicket.usedBytes)
                ChatBackupPreferencesManager.setCloudQuotaBytes(context, manifestTicket.quotaBytes)
            }

            // Commit watermarks & status ONLY after manifest succeeded
            ChatBackupPreferencesManager.saveChatWatermarks(context, nextWatermarks)
            ChatBackupPreferencesManager.setCloudLastBackupTimestamp(context, System.currentTimeMillis())
            ChatBackupPreferencesManager.setCloudBannerState(
                context,
                if (hitStorageFullOnMedia) ChatBackupPreferencesManager.BANNER_STORAGE_FULL
                else ChatBackupPreferencesManager.BANNER_NONE
            )

            onProgress?.invoke(100, "Backup complete!")
            true
        } finally {
            pendingChatChunks.forEach { it.second.delete() }
        }
    }

    suspend fun performRestore(
        context: Context,
        vaultPassword: String = "",
        onProgress: ((percent: Int, text: String) -> Unit)? = null
    ): Boolean = withContext(Dispatchers.IO) {
        AppFlagsRepository.init(context)
        if (!AppFlagsRepository.flags.value.cloudBackupEnabled ||
            !AppFlagsRepository.flags.value.zeroPinBackupEnabled
        ) {
            runCatching { AppFlagsRepository.refresh(context) }
                .onFailure { Log.w(RESTORE_TAG, "flags refresh skipped: ${it.javaClass.simpleName}: ${it.message}") }
        }
        val zeroPinEnabled = AppFlagsRepository.flags.value.zeroPinBackupEnabled
        val candidateUids = resolveCandidateUids(context)
        Log.i(
            RESTORE_TAG,
            "performRestore start zeroPin=$zeroPinEnabled hasPassword=${vaultPassword.isNotBlank()} candidateUidCount=${candidateUids.size}"
        )

        // Step 1 (Suspect 5): Obtain/verify zero-PIN backup_key BEFORE downloading/decrypting the manifest
        var preResolvedMasterKey: ByteArray? = null
        var preResolvedVaultKey: ByteArray? = null
        if (zeroPinEnabled || vaultPassword.isBlank()) {
            onProgress?.invoke(4, "Syncing backup key...")
            val userId = BackupKeyManager.resolveUserId(context)
            preResolvedMasterKey = try {
                BackupKeyManager.ensureKey(context, userId)
            } catch (t: Throwable) {
                Log.e(RESTORE_TAG, "pre-manifest ensureKey failed: ${t.javaClass.simpleName}: ${t.message}", t)
                throw t
            }
            preResolvedVaultKey = VaultSecurityManager.getVaultKeyForBackgroundBackup(context)
                ?: VaultSecurityManager.getOrCreateRestoreDbKeyIfUnconfigured(context)
                ?: run {
                    Log.e(RESTORE_TAG, "local DB vault key unavailable before manifest download")
                    throw IllegalStateException("Please open Chats to unlock your local chat vault before restoring.")
                }
            Log.i(
                RESTORE_TAG,
                "pre-manifest key ready check=${BackupKeyManager.keyCheckPrefix(BackupKeyManager.computeKeyCheck(preResolvedMasterKey))}"
            )
        }

        onProgress?.invoke(8, "Connecting to Cloud Backup...")
        val listing = try {
            CloudBackupApi.listBackups(context)
        } catch (e: CloudBackupError.NetworkError) {
            Log.e(RESTORE_TAG, "listBackups network error: ${e.message}", e)
            throw IllegalStateException("Download failed (network)", e)
        } catch (e: CloudBackupError) {
            Log.e(RESTORE_TAG, "listBackups error http=${e.httpCode} code=${e.code}: ${e.message}", e)
            throw IllegalStateException(e.httpCode?.let { "Download failed ($it)" } ?: e.message, e)
        }

        val manifestObj = listing.objects.firstOrNull {
            it.objectKey.endsWith("/manifest.enc") || it.objectKey == "manifest.enc"
        } ?: run {
            Log.e(RESTORE_TAG, "listBackups returned 0 manifest objects (total=${listing.objects.size})")
            throw IllegalStateException("No backup manifest found in Cloud Backup.")
        }

        Log.i(RESTORE_TAG, "manifest download start listedBytes=${manifestObj.size}")
        val tempManifest = File(context.cacheDir, "cloud_restore_manifest_${UUID.randomUUID()}.enc")
        val envelope = try {
            CloudBackupApi.downloadEncrypted(
                context = context,
                objectKey = manifestObj.objectKey,
                targetFile = tempManifest,
                expectedSizeBytes = manifestObj.size.takeIf { it > 0L }
            )
            val rawBytes = tempManifest.readBytes()
            val unpacked = CloudManifestEnvelope.unpack(rawBytes)
            Log.i(
                RESTORE_TAG,
                "manifest unpacked bytes=${rawBytes.size} format=${unpacked.format} keyScheme=${unpacked.keyScheme ?: "none"} payloadBytes=${unpacked.encryptedManifestBytes.size} hasHeader=${unpacked.headerJson != null}"
            )
            unpacked
        } catch (e: CloudBackupError.DownloadFailed) {
            Log.e(RESTORE_TAG, "manifest download failed http=${e.httpCode} b2Code=${e.b2Code}: ${e.message}", e)
            throw IllegalStateException("Download failed (${e.httpCode ?: "?"})", e)
        } catch (e: CloudBackupError.NetworkError) {
            Log.e(RESTORE_TAG, "manifest download network error: ${e.javaClass.simpleName}: ${e.message}", e)
            throw IllegalStateException("Download failed (network)", e)
        } catch (e: CloudBackupError.UnsupportedFormat) {
            Log.e(RESTORE_TAG, "manifest unpack unsupported format: ${e.message}", e)
            throw IllegalStateException("Backup format not supported", e)
        } finally {
            tempManifest.delete()
        }

        val useBackupKeyScheme = zeroPinEnabled ||
            (envelope.keyScheme == KEY_SCHEME_BACKUP_KEY_V1 && envelope.headerJson == null)
        val masterKey: ByteArray
        val activeVaultKey: ByteArray
        if (useBackupKeyScheme) {
            if (envelope.keyScheme != KEY_SCHEME_BACKUP_KEY_V1) {
                Log.e(RESTORE_TAG, "manifest key_scheme mismatch expected=$KEY_SCHEME_BACKUP_KEY_V1 actual=${envelope.keyScheme ?: "none"}")
                throw CloudBackupError.LegacyBackupUnsupported("This old test backup can't be restored")
            }
            if (!envelope.uid.isNullOrBlank() && candidateUids.isNotEmpty() && envelope.uid !in candidateUids) {
                Log.e(RESTORE_TAG, "manifest uid mismatch envelopeUidLen=${envelope.uid.length} candidates=${candidateUids.size}")
                throw IllegalArgumentException("This backup belongs to another FunkyTalk account")
            }
            masterKey = preResolvedMasterKey ?: run {
                val userId = BackupKeyManager.resolveUserId(context)
                BackupKeyManager.ensureKey(context, userId)
            }
            activeVaultKey = preResolvedVaultKey ?: (
                VaultSecurityManager.getVaultKeyForBackgroundBackup(context)
                    ?: VaultSecurityManager.getOrCreateRestoreDbKeyIfUnconfigured(context)
                    ?: throw IllegalStateException("Please open Chats to unlock your local chat vault before restoring.")
                )
        } else {
            val headerRaw = envelope.headerJson ?: run {
                Log.e(RESTORE_TAG, "legacy PBKDF2 branch missing headerJson")
                throw CloudBackupError.UnsupportedFormat()
            }
            Log.i(RESTORE_TAG, "legacy PBKDF2 unwrap_master_key start")
            masterKey = try {
                BackupCrypto.unwrapMasterKeyForAnyUid(headerRaw, vaultPassword, candidateUids)
            } catch (e: IllegalArgumentException) {
                Log.e(RESTORE_TAG, "unwrapMasterKey failed: ${e.javaClass.simpleName}: ${e.message}")
                if (e.message?.contains("another FunkyTalk account", ignoreCase = true) == true) throw e
                throw IllegalArgumentException("Wrong password or damaged backup")
            } catch (e: javax.crypto.AEADBadTagException) {
                Log.e(RESTORE_TAG, "unwrapMasterKey bad tag: ${e.message}")
                throw IllegalArgumentException("Wrong password or damaged backup")
            } catch (e: Exception) {
                Log.e(RESTORE_TAG, "unwrapMasterKey error: ${e.javaClass.simpleName}: ${e.message}", e)
                if (e.message?.contains("another FunkyTalk account", ignoreCase = true) == true) throw e
                throw IllegalArgumentException("Wrong password or damaged backup")
            }

            BackupCrypto.saveMasterKeyToKeystore(context, masterKey)

            activeVaultKey = VaultSecurityManager.getVaultKeyForBackgroundBackup(context)
                ?: if (!VaultSecurityManager.isVaultConfigured(context)) {
                    VaultSecurityManager.setupVaultWithPassword(context, vaultPassword).getOrThrow()
                } else {
                    VaultSecurityManager.unlockWithPassword(context, vaultPassword).getOrThrow()
                }
        }

        onProgress?.invoke(18, "Decrypting backup index...")
        Log.i(
            RESTORE_TAG,
            "decrypt_manifest start aad=$MANIFEST_AAD encBytes=${envelope.encryptedManifestBytes.size} keyCheck=${BackupKeyManager.keyCheckPrefix(runCatching { BackupKeyManager.computeKeyCheck(masterKey) }.getOrNull())}"
        )
        val decryptedManifestBytes = try {
            BackupCrypto.decryptChunk(envelope.encryptedManifestBytes, MANIFEST_AAD, masterKey)
        } catch (e: javax.crypto.AEADBadTagException) {
            Log.e(RESTORE_TAG, "decrypt_manifest failed: AEADBadTagException: ${e.message}")
            if (useBackupKeyScheme) {
                throw CloudBackupError.DecryptionFailed(e, "Could not decrypt backup. Your backup key does not match or the backup is corrupted.")
            } else {
                throw IllegalArgumentException("Wrong password or damaged backup")
            }
        } catch (e: Exception) {
            Log.e(RESTORE_TAG, "decrypt_manifest failed: ${e.javaClass.simpleName}: ${e.message}", e)
            if (useBackupKeyScheme) {
                throw CloudBackupError.DecryptionFailed(e, "Could not decrypt backup (${e.javaClass.simpleName}).")
            } else {
                throw IllegalArgumentException("Wrong password or damaged backup")
            }
        }
        Log.i(RESTORE_TAG, "decrypt_manifest ok plaintextBytes=${decryptedManifestBytes.size}")

        val manifest = try {
            CloudBackupManifest.fromJson(String(decryptedManifestBytes, Charsets.UTF_8))
                .copy(headerJson = envelope.headerJson, keyScheme = envelope.keyScheme)
        } catch (e: CloudBackupError.UnsupportedFormat) {
            Log.e(RESTORE_TAG, "manifest_parse failed: UnsupportedFormat: ${e.message}", e)
            throw IllegalStateException("Backup format not supported", e)
        } catch (e: Exception) {
            Log.e(RESTORE_TAG, "manifest_parse failed: ${e.javaClass.simpleName}: ${e.message}", e)
            throw IllegalStateException("Backup format not supported", e)
        }

        val groupedChunks = manifest.chatChunks.groupBy { it.chatId.ifBlank { it.sanitizedChatId } }
        Log.i(
            RESTORE_TAG,
            "manifest_parse ok version=${manifest.version} keyScheme=${manifest.keyScheme ?: "none"} chats=${groupedChunks.size} chunks=${manifest.chatChunks.size} media=${manifest.mediaMap.size}"
        )

        val db = try {
            EncryptedChatDatabase.getInstance(context, activeVaultKey)
        } catch (t: Throwable) {
            Log.e(RESTORE_TAG, "open_db failed: ${t.javaClass.simpleName}: ${t.message}", t)
            throw t
        }
        val activeUid = ActiveUserManager.requireActiveUid(context)
        val mediaDir = ActiveUserManager.restoredMediaDir(context, activeUid).apply { mkdirs() }
        Log.i(RESTORE_TAG, "open_db ok chunksToDownload=${manifest.chatChunks.size}")

        val totalChats = groupedChunks.size.coerceAtLeast(1)
        val restoredDmConvIds = mutableSetOf<String>()
        val restoredWatermarks = mutableMapOf<String, ChatBackupWatermark>()
        var totalRestoredDmMessages = 0
        var totalRestoredGroupMessages = 0
        var totalRestoredReactions = 0

        var processedChats = 0
        for ((chatKey, chunksForChat) in groupedChunks) {
            processedChats++
            val pct = 20 + (processedChats * 68 / totalChats)
            onProgress?.invoke(pct, "Restoring chat $processedChats of $totalChats")

            var maxMsgTs = 0L
            val idsAtMaxTs = mutableListOf<String>()
            var maxReactionTs = 0L

            for (chunkMeta in chunksForChat.sortedBy { it.minTs }) {
                val tempChunk = File(context.cacheDir, "cloud_restore_chunk_${UUID.randomUUID()}.enc")
                val ndjsonText = try {
                    Log.i(RESTORE_TAG, "chunk download start file=${chunkMeta.fileName} listedBytes=${chunkMeta.sizeBytes}")
                    CloudBackupApi.downloadEncrypted(
                        context = context,
                        objectKey = chunkMeta.objectKey,
                        targetFile = tempChunk,
                        expectedSizeBytes = chunkMeta.sizeBytes.takeIf { it > 0L }
                    )
                    val encryptedBytes = tempChunk.readBytes()
                    Log.i(RESTORE_TAG, "chunk decrypt start file=${chunkMeta.fileName} bytes=${encryptedBytes.size}")
                    val gzipped = BackupCrypto.decryptChunk(encryptedBytes, chunkMeta.fileName, masterKey)
                    String(gzipDecompress(gzipped), Charsets.UTF_8)
                } catch (e: CloudBackupError.DownloadFailed) {
                    Log.e(RESTORE_TAG, "chunk download failed file=${chunkMeta.fileName} http=${e.httpCode} b2=${e.b2Code}: ${e.message}", e)
                    throw IllegalStateException("Download failed (${e.httpCode ?: "?"})", e)
                } catch (e: CloudBackupError.NetworkError) {
                    Log.e(RESTORE_TAG, "chunk download network error file=${chunkMeta.fileName}: ${e.message}", e)
                    throw IllegalStateException("Download failed (network)", e)
                } catch (e: javax.crypto.AEADBadTagException) {
                    Log.e(RESTORE_TAG, "chunk decrypt failed file=${chunkMeta.fileName}: AEADBadTagException: ${e.message}")
                    if (useBackupKeyScheme) {
                        throw CloudBackupError.DecryptionFailed(e, "Could not decrypt backup file ${chunkMeta.fileName} (key mismatch or damaged file).")
                    } else {
                        throw IllegalArgumentException("Wrong password or damaged backup")
                    }
                } catch (e: Exception) {
                    Log.e(RESTORE_TAG, "chunk error file=${chunkMeta.fileName}: ${e.javaClass.simpleName}: ${e.message}", e)
                    if (useBackupKeyScheme) {
                        throw CloudBackupError.DecryptionFailed(e, "Could not decrypt backup file ${chunkMeta.fileName} (${e.javaClass.simpleName}).")
                    } else {
                        throw IllegalArgumentException("Wrong password or damaged backup")
                    }
                } finally {
                    tempChunk.delete()
                }

                val pendingDmMessages = mutableListOf<LocalDmMessage>()
                val pendingGroupMessages = mutableListOf<LocalGroupMessage>()
                val pendingDmReactions = mutableListOf<LocalDmMessageReaction>()
                val pendingGroupReactions = mutableListOf<LocalMessageReaction>()

                for (line in ndjsonText.lines()) {
                    if (line.isBlank()) continue
                    val json = JSONObject(line)
                    when (json.optString("type")) {
                        "dm_conv" -> {
                            val conv = LocalDmConversation(
                                id = json.getString("id"),
                                otherUserId = json.getString("other_user_id"),
                                otherUserName = json.getString("other_user_name"),
                                otherUserAvatar = json.optString("other_user_avatar").takeIf { it.isNotBlank() },
                                lastMessageText = json.optString("last_msg_text"),
                                lastMessageTime = json.optLong("last_msg_time", System.currentTimeMillis())
                            )
                            db.conversationDao().insertConversationIgnore(conv)
                            restoredDmConvIds.add(conv.id)
                        }
                        "dm_msg" -> {
                            val msg = parseRestoredDmMessage(json, manifest.mediaMap, mediaDir)
                            pendingDmMessages.add(msg)
                            restoredDmConvIds.add(msg.conversationId)
                            if (msg.timestamp > maxMsgTs) {
                                maxMsgTs = msg.timestamp
                                idsAtMaxTs.clear()
                                idsAtMaxTs.add(msg.id)
                            } else if (msg.timestamp == maxMsgTs) {
                                idsAtMaxTs.add(msg.id)
                            }
                        }
                        "dm_reaction" -> {
                            val r = LocalDmMessageReaction(
                                conversationId = json.getString("conv_id"),
                                targetMessageId = json.getString("target_id"),
                                senderId = json.getString("sender_id"),
                                emoji = json.getString("emoji"),
                                ts = json.optLong("ts", System.currentTimeMillis())
                            )
                            pendingDmReactions.add(r)
                            if (r.ts > maxReactionTs) maxReactionTs = r.ts
                        }
                        "group_conv" -> {
                            val group = LocalGroupConversation(
                                id = json.getString("id"),
                                name = json.getString("name"),
                                description = json.optString("desc"),
                                avatarUrl = json.optString("avatar_url"),
                                createdBy = json.optString("created_by"),
                                isCreator = json.optBoolean("is_creator"),
                                myRole = json.optString("my_role", "member"),
                                disappearingSeconds = json.optInt("disappearing_sec", 0)
                            )
                            db.groupConversationDao().insertGroupIgnore(group)
                        }
                        "group_msg" -> {
                            val msg = parseRestoredGroupMessage(json, manifest.mediaMap, mediaDir)
                            pendingGroupMessages.add(msg)
                            if (msg.timestamp > maxMsgTs) {
                                maxMsgTs = msg.timestamp
                                idsAtMaxTs.clear()
                                idsAtMaxTs.add(msg.id)
                            } else if (msg.timestamp == maxMsgTs) {
                                idsAtMaxTs.add(msg.id)
                            }
                        }
                        "group_reaction" -> {
                            val r = LocalMessageReaction(
                                groupId = json.getString("group_id"),
                                targetMessageId = json.getString("target_id"),
                                senderId = json.getString("sender_id"),
                                emoji = json.getString("emoji"),
                                ts = json.optLong("ts", System.currentTimeMillis())
                            )
                            pendingGroupReactions.add(r)
                            if (r.ts > maxReactionTs) maxReactionTs = r.ts
                        }
                    }
                }

                if (pendingDmMessages.isNotEmpty()) {
                    pendingDmMessages.chunked(500).forEach { batch ->
                        db.messageDao().insertMessagesIgnore(batch)
                    }
                    totalRestoredDmMessages += pendingDmMessages.size
                }
                if (pendingGroupMessages.isNotEmpty()) {
                    pendingGroupMessages.chunked(500).forEach { batch ->
                        db.groupMessageDao().insertMessagesIgnore(batch)
                    }
                    totalRestoredGroupMessages += pendingGroupMessages.size
                }
                if (pendingDmReactions.isNotEmpty()) {
                    db.dmMessageReactionDao().insertReactionsIgnore(pendingDmReactions)
                    totalRestoredReactions += pendingDmReactions.size
                }
                if (pendingGroupReactions.isNotEmpty()) {
                    db.messageReactionDao().insertReactionsIgnore(pendingGroupReactions)
                    totalRestoredReactions += pendingGroupReactions.size
                }
            }

            if (chatKey.isNotBlank() && maxMsgTs > 0L) {
                restoredWatermarks[chatKey] = ChatBackupWatermark(maxMsgTs, idsAtMaxTs.distinct(), maxReactionTs)
            }
        }

        for (convId in restoredDmConvIds) {
            val latest = db.messageDao().getLatestMessage(convId)
            if (latest != null) {
                db.conversationDao().updateLastMessage(convId, latest.text, latest.timestamp, 0)
            }
        }

        onProgress?.invoke(92, "Syncing group memberships...")
        try {
            GroupChatRepository.syncUserGroups(context)
        } catch (e: Exception) {
            Log.w(RESTORE_TAG, "syncUserGroups after restore skipped: ${e.javaClass.simpleName}: ${e.message}")
        }

        // Persist synced cloud manifest & watermarks so future incremental backups append seamlessly
        ChatBackupPreferencesManager.setCloudManifestCacheJson(context, manifest.toJson())
        if (manifest.mediaMap.isNotEmpty()) {
            persistMediaMap(context, manifest.mediaMap)
        }
        ChatBackupPreferencesManager.saveChatWatermarks(context, restoredWatermarks)
        ChatBackupPreferencesManager.setCloudLastBackupTimestamp(context, manifest.updatedAt)
        ChatBackupPreferencesManager.setHasSkippedRestore(context, true)

        Log.i(
            RESTORE_TAG,
            "performRestore complete chats=${groupedChunks.size} dmConvs=${restoredDmConvIds.size} dmMsgs=$totalRestoredDmMessages groupMsgs=$totalRestoredGroupMessages reactions=$totalRestoredReactions mediaEntries=${manifest.mediaMap.size}"
        )
        onProgress?.invoke(100, "Restore complete!")
        true
    }

    /**
     * Downloads and decrypts a single lazy-restored B2 media object on user tap.
     */
    suspend fun downloadAndDecryptB2Media(
        context: Context,
        storagePath: String,
        mediaFileName: String?,
        sha256Hint: String?,
        messageType: String,
        mimeType: String?
    ): File = withContext(Dispatchers.IO) {
        val objectKey = storagePath.removePrefix(B2_URI_PREFIX)
        val aadFileName = mediaFileName?.takeIf { it.isNotBlank() }
            ?: objectKey.substringAfterLast('/')
        val masterKey = if (AppFlagsRepository.flags.value.zeroPinBackupEnabled) {
            BackupCrypto.loadZeroPinBackupKeyFromKeystore(context)
                ?: BackupKeyManager.ensureKey(context)
        } else {
            BackupCrypto.loadMasterKeyFromKeystore(context)
                ?: throw IllegalStateException("Backup key not unlocked on this device.")
        }

        val activeUid = ActiveUserManager.requireActiveUid(context)
        val mediaDir = ActiveUserManager.restoredMediaDir(context, activeUid).apply { mkdirs() }
        val ext = resolveExtensionForCategory(mimeType, messageType)
        val stableName = (sha256Hint?.takeIf { it.isNotBlank() } ?: aadFileName.removeSuffix(".enc"))
        val targetFile = File(mediaDir, "${stableName}.$ext")
        if (targetFile.exists() && targetFile.length() > 0L) {
            return@withContext targetFile
        }

        val tempEncryptedFile = File(context.cacheDir, "b2_dl_${UUID.randomUUID()}.enc")
        try {
            CloudBackupApi.downloadEncrypted(context, objectKey, tempEncryptedFile)
            val tempOut = File(mediaDir, "${stableName}.$ext.${UUID.randomUUID()}.tmp")
            try {
                FileInputStream(tempEncryptedFile).use { fis ->
                    FileOutputStream(tempOut).use { fos ->
                        BackupCrypto.decryptMediaStream(fis, fos, masterKey, aadFileName.toByteArray(Charsets.UTF_8))
                    }
                }
                if (targetFile.exists()) targetFile.delete()
                if (!tempOut.renameTo(targetFile)) {
                    tempOut.copyTo(targetFile, overwrite = true)
                    tempOut.delete()
                }
            } catch (t: Throwable) {
                tempOut.delete()
                throw t
            }
            targetFile
        } finally {
            tempEncryptedFile.delete()
        }
    }

    suspend fun changeBackupPassword(
        context: Context,
        oldPassword: String,
        newPassword: String
    ): Boolean = withContext(Dispatchers.IO) {
        val headerUid = resolveHeaderUid(context)
        val candidateUids = resolveCandidateUids(context)
        val listing = CloudBackupApi.listBackups(context)
        val manifestObj = listing.objects.firstOrNull {
            it.objectKey.endsWith("/manifest.enc") || it.objectKey == "manifest.enc"
        } ?: throw IllegalStateException("No backup found in Cloud Backup.")

        val tempManifest = File(context.cacheDir, "cloud_pw_manifest_${UUID.randomUUID()}.enc")
        val envelope = try {
            CloudBackupApi.downloadEncrypted(
                context = context,
                objectKey = manifestObj.objectKey,
                targetFile = tempManifest,
                expectedSizeBytes = manifestObj.size.takeIf { it > 0L }
            )
            CloudManifestEnvelope.unpack(tempManifest.readBytes())
        } finally {
            tempManifest.delete()
        }

        val headerRaw = envelope.headerJson ?: throw CloudBackupError.UnsupportedFormat()
        val masterKey = BackupCrypto.unwrapMasterKeyForAnyUid(headerRaw, oldPassword, candidateUids)
        val decryptedManifestBytes = BackupCrypto.decryptChunk(envelope.encryptedManifestBytes, MANIFEST_AAD, masterKey)
        val manifest = CloudBackupManifest.fromJson(String(decryptedManifestBytes, Charsets.UTF_8))

        val newHeaderJson = BackupCrypto.wrapMasterKey(masterKey, newPassword, headerUid).toJson()
        val updatedManifest = manifest.copy(headerJson = newHeaderJson)
        uploadManifestEnvelope(context, newHeaderJson, updatedManifest, masterKey)

        BackupCrypto.saveMasterKeyToKeystore(context, masterKey)
        ChatBackupPreferencesManager.setCloudManifestCacheJson(context, updatedManifest.toJson())
        ChatBackupPreferencesManager.setCachedVaultPassword(context, newPassword)
        true
    }

    private suspend fun uploadManifestEnvelope(
        context: Context,
        headerJson: String?,
        manifest: CloudBackupManifest,
        masterKey: ByteArray,
        keyScheme: String? = null,
        uid: String? = null
    ): UploadUrlResponse {
        val manifestBytes = manifest.toJson().toByteArray(Charsets.UTF_8)
        val encryptedManifestBytes = BackupCrypto.encryptChunk(manifestBytes, MANIFEST_AAD, masterKey)
        val envelopeBytes = CloudManifestEnvelope.pack(
            headerJson = headerJson,
            encryptedManifestBytes = encryptedManifestBytes,
            keyScheme = keyScheme,
            uid = uid
        )
        val tempManifestFile = File(context.cacheDir, "b2_manifest_${UUID.randomUUID()}.enc")
        return try {
            tempManifestFile.writeBytes(envelopeBytes)
            CloudBackupApi.uploadEncrypted(
                context = context,
                file = tempManifestFile,
                category = "manifest",
                chatId = null,
                fileName = null
            )
        } finally {
            tempManifestFile.delete()
        }
    }

    internal fun nextSequenceForChatDate(
        existingChunks: List<CloudChatChunkEntry>,
        sanitizedChatId: String,
        dateTag: String
    ): Int {
        val used = existingChunks
            .filter { it.sanitizedChatId == sanitizedChatId && it.dateTag == dateTag }
            .map { it.sequence }
        return (used.maxOrNull() ?: 0) + 1
    }

    internal fun sortMediaByPriority(items: List<QueuedMediaUpload>): List<QueuedMediaUpload> {
        fun rank(cat: String): Int = when (cat) {
            "image" -> 0
            "audio" -> 1
            "video" -> 2
            else -> 3
        }
        return items.sortedBy { rank(it.category) }
    }

    internal fun categoryForMessageType(messageType: String): String? {
        return when (messageType.lowercase(Locale.US)) {
            "image", "photo" -> "image"
            "audio", "voice" -> "audio"
            "video" -> "video"
            else -> null
        }
    }

    private fun extractDmMediaCandidate(msg: LocalDmMessage): LocalMediaCandidate? {
        val category = categoryForMessageType(msg.messageType) ?: return null
        val path = msg.localMediaPath?.takeIf { it.isNotBlank() }
            ?: when {
                msg.text.startsWith("[img]") -> msg.text.removePrefix("[img]").substringBefore("|")
                msg.text.startsWith("[vid]") -> msg.text.removePrefix("[vid]").substringBefore("|")
                msg.text.startsWith("[voice]") -> msg.text.removePrefix("[voice]").substringBefore("|")
                msg.text.startsWith("[audio]") -> msg.text.removePrefix("[audio]").substringBefore("|")
                else -> ""
            }.removePrefix("file://").takeIf { it.startsWith("/") }
            ?: return null

        val file = File(path.removePrefix("file://"))
        if (!file.exists() || file.length() <= 0L || file.length() >= MAX_MEDIA_FILE_BYTES) return null
        val sha256 = calculateFileSha256(file)
        val ext = file.extension.takeIf { it.isNotBlank() } ?: resolveExtensionForCategory(msg.mediaMimeType, msg.messageType)
        val encName = CloudBackupApi.sanitizeEncFileName("${sha256.take(40)}.enc")
        return LocalMediaCandidate(
            file = file,
            category = category,
            sha256 = sha256,
            fileName = encName,
            mimeType = msg.mediaMimeType,
            fileExt = ext
        )
    }

    private fun extractGroupMediaCandidate(msg: LocalGroupMessage): LocalMediaCandidate? {
        val category = categoryForMessageType(msg.messageType) ?: return null
        val path = msg.localMediaPath?.takeIf { it.isNotBlank() } ?: return null
        val file = File(path.removePrefix("file://"))
        if (!file.exists() || file.length() <= 0L || file.length() >= MAX_MEDIA_FILE_BYTES) return null
        val sha256 = calculateFileSha256(file)
        val ext = file.extension.takeIf { it.isNotBlank() } ?: resolveExtensionForCategory(msg.mimeType, msg.messageType)
        val encName = CloudBackupApi.sanitizeEncFileName("${sha256.take(40)}.enc")
        return LocalMediaCandidate(
            file = file,
            category = category,
            sha256 = sha256,
            fileName = encName,
            mimeType = msg.mimeType,
            fileExt = ext
        )
    }

    private fun buildDmConvJson(conv: LocalDmConversation): JSONObject = JSONObject().apply {
        put("type", "dm_conv")
        put("id", conv.id)
        put("other_user_id", conv.otherUserId)
        put("other_user_name", conv.otherUserName)
        put("other_user_avatar", conv.otherUserAvatar ?: "")
        put("last_msg_text", conv.lastMessageText)
        put("last_msg_time", conv.lastMessageTime)
    }

    private fun buildDmMsgJson(msg: LocalDmMessage, media: LocalMediaCandidate?): JSONObject = JSONObject().apply {
        put("type", "dm_msg")
        put("id", msg.id)
        put("conv_id", msg.conversationId)
        put("sender_id", msg.senderId)
        put("recipient_id", msg.recipientId)
        put("text", msg.text)
        put("msg_type", msg.messageType)
        put("timestamp", msg.timestamp)
        put("is_outgoing", msg.isOutgoing)
        put("reply_text", msg.replyToText ?: "")
        put("reply_sender", msg.replyToSender ?: "")
        if (media != null) {
            put("media_sha256", media.sha256)
            put("media_file_name", media.fileName)
            put("media_cat", media.category)
            if (!media.mimeType.isNullOrBlank()) put("media_mime", media.mimeType)
            put("media_ext", media.fileExt)
        }
        msg.mediaDurationSec?.let { put("media_duration", it) }
        msg.mediaCaption?.let { put("media_caption", it) }
    }

    private fun buildDmReactionJson(r: LocalDmMessageReaction): JSONObject = JSONObject().apply {
        put("type", "dm_reaction")
        put("conv_id", r.conversationId)
        put("target_id", r.targetMessageId)
        put("sender_id", r.senderId)
        put("emoji", r.emoji)
        put("ts", r.ts)
    }

    private fun buildGroupConvJson(group: LocalGroupConversation): JSONObject = JSONObject().apply {
        put("type", "group_conv")
        put("id", group.id)
        put("name", group.name)
        put("desc", group.description)
        put("avatar_url", group.avatarUrl)
        put("created_by", group.createdBy)
        put("is_creator", group.isCreator)
        put("my_role", group.myRole)
        put("disappearing_sec", group.disappearingSeconds)
    }

    private fun buildGroupMsgJson(msg: LocalGroupMessage, media: LocalMediaCandidate?): JSONObject = JSONObject().apply {
        put("type", "group_msg")
        put("id", msg.id)
        put("group_id", msg.groupId)
        put("sender_id", msg.senderId)
        put("sender_name", msg.senderName)
        put("sender_avatar", msg.senderAvatar ?: "")
        put("text", msg.text)
        put("msg_type", msg.messageType)
        put("event_type", msg.eventType ?: "")
        put("local_media_path", msg.localMediaPath ?: "")
        put("timestamp", msg.timestamp)
        put("expires_at", msg.expiresAt ?: 0L)
        put("is_outgoing", msg.isOutgoing)
        put("reply_msg_id", msg.replyToMessageId ?: "")
        if (media != null) {
            put("media_sha256", media.sha256)
            put("media_file_name", media.fileName)
            put("media_cat", media.category)
            if (!media.mimeType.isNullOrBlank()) put("media_mime", media.mimeType)
            put("media_ext", media.fileExt)
        }
    }

    private fun buildGroupReactionJson(r: LocalMessageReaction): JSONObject = JSONObject().apply {
        put("type", "group_reaction")
        put("group_id", r.groupId)
        put("target_id", r.targetMessageId)
        put("sender_id", r.senderId)
        put("emoji", r.emoji)
        put("ts", r.ts)
    }

    private fun parseRestoredDmMessage(
        json: JSONObject,
        mediaMap: Map<String, CloudMediaEntry>,
        mediaDir: File
    ): LocalDmMessage {
        val msgType = json.optString("msg_type", "text")
        val rawText = json.getString("text")
        val sha256 = json.optString("media_sha256").takeIf { it.isNotBlank() }
        val mediaEntry = sha256?.let { mediaMap[it] }
        val duration = json.optInt("media_duration", 0).takeIf { it > 0 }
            ?: extractDurationFromRawText(rawText)
        val caption = json.optString("media_caption").takeIf { it.isNotBlank() }
            ?: extractCaptionFromRawText(rawText, msgType)
        val mime = json.optString("media_mime").takeIf { it.isNotBlank() } ?: mediaEntry?.mimeType

        val isMediaType = msgType in setOf("image", "video", "voice", "audio")
        if (!isMediaType) {
            return LocalDmMessage(
                id = json.getString("id"),
                conversationId = json.getString("conv_id"),
                senderId = json.getString("sender_id"),
                recipientId = json.getString("recipient_id"),
                text = rawText,
                messageType = msgType,
                timestamp = json.getLong("timestamp"),
                isOutgoing = json.getBoolean("is_outgoing"),
                replyToText = json.optString("reply_text").takeIf { it.isNotBlank() },
                replyToSender = json.optString("reply_sender").takeIf { it.isNotBlank() }
            )
        }

        val existingLocal = if (sha256 != null) {
            val ext = json.optString("media_ext").ifBlank { mediaEntry?.fileExt ?: resolveExtensionForCategory(mime, msgType) }
            File(mediaDir, "$sha256.$ext").takeIf { it.exists() && it.length() > 0L }
        } else null

        val safeMeta = caption?.replace("\n", " ")?.replace("|", " ")?.trim()?.takeIf { it.isNotBlank() }
        val placeholderSrc = existingLocal?.let { "file://${it.absolutePath}" } ?: "downloading..."
        val formattedText = when (msgType) {
            "image" -> if (safeMeta != null) "[img]$placeholderSrc|$safeMeta" else "[img]$placeholderSrc"
            "video" -> if (safeMeta != null) "[vid]$placeholderSrc|${duration ?: 0}|$safeMeta" else "[vid]$placeholderSrc|${duration ?: 0}"
            "audio" -> "[audio]$placeholderSrc|${duration ?: 0}|${safeMeta ?: "Audio"}"
            else -> "[voice]$placeholderSrc|${duration ?: 0}"
        }

        val state = when {
            existingLocal != null -> DmMediaDownloadState.READY
            mediaEntry != null -> DmMediaDownloadState.PENDING
            else -> DmMediaDownloadState.EXPIRED
        }

        return LocalDmMessage(
            id = json.getString("id"),
            conversationId = json.getString("conv_id"),
            senderId = json.getString("sender_id"),
            recipientId = json.getString("recipient_id"),
            text = formattedText,
            messageType = msgType,
            timestamp = json.getLong("timestamp"),
            isOutgoing = json.getBoolean("is_outgoing"),
            replyToText = json.optString("reply_text").takeIf { it.isNotBlank() },
            replyToSender = json.optString("reply_sender").takeIf { it.isNotBlank() },
            localMediaPath = existingLocal?.absolutePath,
            mediaMimeType = mime,
            mediaDurationSec = duration,
            mediaCaption = caption,
            storagePath = if (existingLocal == null && mediaEntry != null) "$B2_URI_PREFIX${mediaEntry.objectKey}" else null,
            mediaKey = mediaEntry?.fileName,
            mediaNonce = sha256,
            mediaDownloadState = state,
            mediaFailReason = if (state == DmMediaDownloadState.EXPIRED) "Media was not included in backup" else null
        )
    }

    private fun parseRestoredGroupMessage(
        json: JSONObject,
        mediaMap: Map<String, CloudMediaEntry>,
        mediaDir: File
    ): LocalGroupMessage {
        val msgType = json.optString("msg_type", "text")
        val rawText = json.getString("text")
        val sha256 = json.optString("media_sha256").takeIf { it.isNotBlank() }
        val mediaEntry = sha256?.let { mediaMap[it] }
        val mime = json.optString("media_mime").takeIf { it.isNotBlank() } ?: mediaEntry?.mimeType
        val duration = extractDurationFromRawText(rawText) ?: 0
        val caption = extractCaptionFromRawText(rawText, msgType)

        val isMediaType = msgType in setOf("image", "video", "voice", "audio")
        if (!isMediaType) {
            return LocalGroupMessage(
                id = json.getString("id"),
                groupId = json.getString("group_id"),
                senderId = json.getString("sender_id"),
                senderName = json.getString("sender_name"),
                senderAvatar = json.optString("sender_avatar").takeIf { it.isNotBlank() },
                text = rawText,
                messageType = msgType,
                eventType = json.optString("event_type").takeIf { it.isNotBlank() },
                localMediaPath = json.optString("local_media_path").takeIf { it.isNotBlank() && File(it).exists() },
                timestamp = json.getLong("timestamp"),
                expiresAt = json.optLong("expires_at").takeIf { it > 0L },
                isOutgoing = json.getBoolean("is_outgoing"),
                replyToMessageId = json.optString("reply_msg_id").takeIf { it.isNotBlank() }
            )
        }

        val existingLocal = if (sha256 != null) {
            val ext = json.optString("media_ext").ifBlank { mediaEntry?.fileExt ?: resolveExtensionForCategory(mime, msgType) }
            File(mediaDir, "$sha256.$ext").takeIf { it.exists() && it.length() > 0L }
        } else null

        val safeMeta = caption?.replace("\n", " ")?.replace("|", " ")?.trim()?.takeIf { it.isNotBlank() }
        val placeholderSrc = existingLocal?.let { "file://${it.absolutePath}" } ?: "downloading..."
        val formattedText = when (msgType) {
            "image" -> if (safeMeta != null) "[img]$placeholderSrc|$safeMeta" else "[img]$placeholderSrc"
            "video" -> if (safeMeta != null) "[vid]$placeholderSrc|$duration|$safeMeta" else "[vid]$placeholderSrc|$duration"
            "audio" -> "[audio]$placeholderSrc|$duration|${safeMeta ?: "Audio"}"
            else -> "[voice]$placeholderSrc|$duration"
        }

        return LocalGroupMessage(
            id = json.getString("id"),
            groupId = json.getString("group_id"),
            senderId = json.getString("sender_id"),
            senderName = json.getString("sender_name"),
            senderAvatar = json.optString("sender_avatar").takeIf { it.isNotBlank() },
            text = formattedText,
            messageType = msgType,
            eventType = json.optString("event_type").takeIf { it.isNotBlank() },
            storagePath = if (existingLocal == null && mediaEntry != null) "$B2_URI_PREFIX${mediaEntry.objectKey}" else null,
            localMediaPath = existingLocal?.absolutePath,
            mediaKey = mediaEntry?.fileName,
            mediaNonce = sha256,
            mimeType = mime,
            timestamp = json.getLong("timestamp"),
            expiresAt = json.optLong("expires_at").takeIf { it > 0L },
            isOutgoing = json.getBoolean("is_outgoing"),
            replyToMessageId = json.optString("reply_msg_id").takeIf { it.isNotBlank() }
        )
    }

    private fun extractDurationFromRawText(raw: String): Int? {
        return when {
            raw.startsWith("[voice]") || raw.startsWith("[vid]") || raw.startsWith("[audio]") -> {
                raw.split("|").getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0)
            }
            else -> null
        }
    }

    private fun extractCaptionFromRawText(raw: String, msgType: String): String? {
        return when {
            raw.startsWith("[img]") || raw.startsWith("[imgs]") -> raw.substringAfter("|", "").trim().takeIf { it.isNotBlank() }
            raw.startsWith("[vid]") || raw.startsWith("[audio]") -> raw.split("|").getOrNull(2)?.trim()?.takeIf { it.isNotBlank() }
            msgType == "image" && raw.isNotBlank() && !raw.startsWith("/") && !raw.startsWith("file://") && raw != "Photo" -> raw
            else -> null
        }
    }

    private fun loadLocalManifestCache(context: Context): CloudBackupManifest? {
        val raw = ChatBackupPreferencesManager.getCloudManifestCacheJson(context) ?: return null
        return runCatching { CloudBackupManifest.fromJson(raw) }.getOrNull()
    }

    private fun loadPersistedMediaMap(context: Context): Map<String, CloudMediaEntry> {
        val raw = ChatBackupPreferencesManager.getUploadedCloudMediaJson(context) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val map = linkedMapOf<String, CloudMediaEntry>()
            for (i in 0 until arr.length()) {
                val entry = CloudMediaEntry.fromJson(arr.getJSONObject(i))
                map[entry.sha256] = entry
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun persistMediaMap(context: Context, map: Map<String, CloudMediaEntry>) {
        val arr = JSONArray()
        map.values.forEach { arr.put(it.toJson()) }
        ChatBackupPreferencesManager.setUploadedCloudMediaJson(context, arr.toString())
    }

    private fun utcDateTag(timestampMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date(timestampMs))
    }

    private fun parseIsoTimestampOrFallback(iso: String?, fallback: Long): Long {
        if (iso.isNullOrBlank()) return fallback
        return try {
            java.time.Instant.parse(iso).toEpochMilli()
        } catch (_: Exception) {
            fallback
        }
    }

    private fun resolveExtensionForCategory(mimeType: String?, messageType: String): String {
        val mime = mimeType.orEmpty().lowercase(Locale.US)
        return when {
            mime.contains("png") -> "png"
            mime.contains("webp") -> "webp"
            mime.contains("gif") -> "gif"
            mime.contains("mp4") && messageType == "video" -> "mp4"
            mime.contains("webm") -> "webm"
            mime.contains("ogg") -> "ogg"
            mime.contains("mpeg") -> "mp3"
            messageType == "image" -> "jpg"
            messageType == "video" -> "mp4"
            else -> "m4a"
        }
    }

    private fun gzipCompress(bytes: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { gzos ->
            gzos.write(bytes)
        }
        return bos.toByteArray()
    }

    private fun gzipDecompress(compressedBytes: ByteArray): ByteArray {
        val bis = ByteArrayInputStream(compressedBytes)
        val gzis = GZIPInputStream(bis)
        val bos = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        var len: Int
        while (gzis.read(buffer).also { len = it } != -1) {
            bos.write(buffer, 0, len)
        }
        return bos.toByteArray()
    }

    private fun calculateSha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(bytes)
        return hash.joinToString("") { String.format("%02x", it) }
    }

    private fun calculateFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buffer = ByteArray(8192)
            var read: Int
            while (fis.read(buffer).also { read = it } != -1) {
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { String.format("%02x", it) }
    }
}
