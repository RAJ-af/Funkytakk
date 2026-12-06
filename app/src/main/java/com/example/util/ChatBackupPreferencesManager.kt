package com.example.util

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.example.ActiveUserManager
import com.example.LegacySecurityMigration
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class BackupProvider(val id: String) {
    CLOUD_B2("cloud_b2"),
    GOOGLE_DRIVE("google_drive");

    companion object {
        fun fromId(id: String?): BackupProvider? {
            return entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }
        }
    }
}

data class ChatBackupWatermark(
    val lastMessageTimestamp: Long = 0L,
    val lastIdsAtTimestamp: List<String> = emptyList(),
    val lastReactionTimestamp: Long = 0L
)

object ChatBackupPreferencesManager {
    private const val TAG = "ChatBackupPrefs"

    private const val KEY_DRIVE_ACCOUNT_NAME = "drive_account_name"
    private const val KEY_DRIVE_ACCESS_TOKEN = "drive_access_token"
    private const val KEY_LAST_BACKUP_TIMESTAMP = "last_backup_timestamp"
    private const val KEY_LAST_BACKUP_SIZE = "last_backup_size"
    private const val KEY_AUTO_BACKUP_FREQ = "auto_backup_freq" // "OFF", "DAILY", "WEEKLY"
    private const val KEY_INCLUDE_MEDIA = "include_media"
    private const val KEY_WIFI_ONLY = "wifi_only"
    private const val KEY_WRAPPED_VAULT_PASSWORD = "wrapped_vault_password"
    private const val KEY_HAS_SKIPPED_RESTORE = "has_skipped_restore"

    // Dual-provider & FunkyTalk Cloud Backup (Backblaze B2) state
    private const val KEY_SELECTED_PROVIDER = "selected_backup_provider"
    private const val KEY_CLOUD_LAST_BACKUP_TIMESTAMP = "cloud_last_backup_timestamp"
    private const val KEY_CLOUD_USED_BYTES = "cloud_used_bytes"
    private const val KEY_CLOUD_QUOTA_BYTES = "cloud_quota_bytes"
    private const val KEY_CLOUD_BANNER_STATE = "cloud_banner_state" // "", "storage_full", "backup_paused"
    private const val KEY_CLOUD_PASSWORD_WARNING_SHOWN = "cloud_password_warning_shown"
    private const val KEY_CLOUD_WATERMARKS_JSON = "cloud_chat_watermarks_json"
    private const val KEY_CLOUD_MANIFEST_JSON = "cloud_manifest_json"
    private const val KEY_CLOUD_UPLOADED_MEDIA_JSON = "cloud_uploaded_media_json"

    const val BANNER_NONE = ""
    const val BANNER_STORAGE_FULL = "storage_full"
    const val BANNER_BACKUP_PAUSED = "backup_paused"

    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH = 128
    private const val IV_SIZE_BYTES = 12

    private fun resolveUid(context: Context, explicitUid: String? = null): String? {
        return explicitUid?.takeIf { it.isNotBlank() } ?: ActiveUserManager.getActiveUid(context)
    }

    private fun getPrefs(context: Context, uid: String? = null): SharedPreferences? {
        val resolvedUid = resolveUid(context, uid) ?: return null
        return context.applicationContext.getSharedPreferences(
            ActiveUserManager.backupPrefsName(resolvedUid),
            Context.MODE_PRIVATE
        )
    }

    private fun getOrCreateWrapperKey(uid: String): SecretKey {
        val alias = ActiveUserManager.backupWrapperKeyAlias(uid)
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(alias)) {
            val entry = keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry
            if (entry != null) return entry.secretKey
        }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false) // Allows worker to read in background

        keyGenerator.init(builder.build())
        return keyGenerator.generateKey()
    }

    fun getSelectedProviderRaw(context: Context): String? {
        return getPrefs(context)?.getString(KEY_SELECTED_PROVIDER, null)
    }

    fun setSelectedProvider(context: Context, provider: BackupProvider) {
        getPrefs(context)?.edit()?.putString(KEY_SELECTED_PROVIDER, provider.id)?.apply()
    }

    fun resolveActiveProvider(context: Context, cloudBackupEnabled: Boolean): BackupProvider {
        val explicitRaw = getSelectedProviderRaw(context)
        val hasExistingDriveAuto = !getDriveAccountName(context).isNullOrBlank() &&
            getAutoBackupFrequency(context) != "OFF" &&
            getLastBackupTimestamp(context) > 0L
        return resolveActiveProviderForState(cloudBackupEnabled, explicitRaw, hasExistingDriveAuto)
    }

    internal fun resolveActiveProviderForState(
        cloudBackupEnabled: Boolean,
        explicitRaw: String?,
        hasExistingDriveAuto: Boolean
    ): BackupProvider {
        if (!cloudBackupEnabled) return BackupProvider.GOOGLE_DRIVE
        val explicit = BackupProvider.fromId(explicitRaw)
        if (explicit != null) return explicit

        // Preserve existing configured Google Drive auto-backup users unless they switch,
        // otherwise Cloud Backup (B2) is the primary default.
        return if (hasExistingDriveAuto) BackupProvider.GOOGLE_DRIVE else BackupProvider.CLOUD_B2
    }

    fun getCloudLastBackupTimestamp(context: Context): Long {
        return getPrefs(context)?.getLong(KEY_CLOUD_LAST_BACKUP_TIMESTAMP, 0L) ?: 0L
    }

    fun setCloudLastBackupTimestamp(context: Context, timestamp: Long) {
        getPrefs(context)?.edit()?.putLong(KEY_CLOUD_LAST_BACKUP_TIMESTAMP, timestamp)?.apply()
    }

    fun getCloudUsedBytes(context: Context): Long {
        return getPrefs(context)?.getLong(KEY_CLOUD_USED_BYTES, 0L) ?: 0L
    }

    fun setCloudUsedBytes(context: Context, bytes: Long) {
        getPrefs(context)?.edit()?.putLong(KEY_CLOUD_USED_BYTES, bytes.coerceAtLeast(0L))?.apply()
    }

    fun getCloudQuotaBytes(context: Context): Long {
        return getPrefs(context)?.getLong(KEY_CLOUD_QUOTA_BYTES, 500L * 1024L * 1024L)
            ?: (500L * 1024L * 1024L)
    }

    fun setCloudQuotaBytes(context: Context, bytes: Long) {
        if (bytes > 0L) {
            getPrefs(context)?.edit()?.putLong(KEY_CLOUD_QUOTA_BYTES, bytes)?.apply()
        }
    }

    fun getCloudBannerState(context: Context): String {
        return getPrefs(context)?.getString(KEY_CLOUD_BANNER_STATE, BANNER_NONE) ?: BANNER_NONE
    }

    fun setCloudBannerState(context: Context, state: String) {
        getPrefs(context)?.edit()?.putString(KEY_CLOUD_BANNER_STATE, state)?.apply()
    }

    fun hasShownCloudPasswordWarning(context: Context): Boolean {
        return getPrefs(context)?.getBoolean(KEY_CLOUD_PASSWORD_WARNING_SHOWN, false) ?: false
    }

    fun setShownCloudPasswordWarning(context: Context, shown: Boolean) {
        getPrefs(context)?.edit()?.putBoolean(KEY_CLOUD_PASSWORD_WARNING_SHOWN, shown)?.apply()
    }

    fun getChatWatermarks(context: Context): Map<String, ChatBackupWatermark> {
        val raw = getPrefs(context)?.getString(KEY_CLOUD_WATERMARKS_JSON, null) ?: return emptyMap()
        return parseWatermarksJson(raw)
    }

    fun saveChatWatermarks(context: Context, watermarks: Map<String, ChatBackupWatermark>) {
        getPrefs(context)?.edit()?.putString(KEY_CLOUD_WATERMARKS_JSON, serializeWatermarksJson(watermarks))?.apply()
    }

    internal fun parseWatermarksJson(raw: String): Map<String, ChatBackupWatermark> {
        if (raw.isBlank() || !raw.startsWith("{")) return emptyMap()
        return try {
            val root = org.json.JSONObject(raw)
            val result = mutableMapOf<String, ChatBackupWatermark>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val chatId = keys.next()
                val item = root.optJSONObject(chatId) ?: continue
                val idsArr = item.optJSONArray("ids")
                val ids = mutableListOf<String>()
                if (idsArr != null) {
                    for (i in 0 until idsArr.length()) {
                        idsArr.optString(i).takeIf { it.isNotBlank() }?.let { ids.add(it) }
                    }
                }
                result[chatId] = ChatBackupWatermark(
                    lastMessageTimestamp = item.optLong("ts", 0L),
                    lastIdsAtTimestamp = ids,
                    lastReactionTimestamp = item.optLong("r_ts", 0L)
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    internal fun serializeWatermarksJson(watermarks: Map<String, ChatBackupWatermark>): String {
        val root = org.json.JSONObject()
        for ((chatId, wm) in watermarks) {
            val obj = org.json.JSONObject().apply {
                put("ts", wm.lastMessageTimestamp)
                put("r_ts", wm.lastReactionTimestamp)
                put("ids", org.json.JSONArray(wm.lastIdsAtTimestamp))
            }
            root.put(chatId, obj)
        }
        return root.toString()
    }

    fun getCloudManifestCacheJson(context: Context): String? {
        return getPrefs(context)?.getString(KEY_CLOUD_MANIFEST_JSON, null)
    }

    fun setCloudManifestCacheJson(context: Context, json: String?) {
        val editor = getPrefs(context)?.edit() ?: return
        if (json.isNullOrBlank()) editor.remove(KEY_CLOUD_MANIFEST_JSON) else editor.putString(KEY_CLOUD_MANIFEST_JSON, json)
        editor.apply()
    }

    fun getUploadedCloudMediaJson(context: Context): String? {
        return getPrefs(context)?.getString(KEY_CLOUD_UPLOADED_MEDIA_JSON, null)
    }

    fun setUploadedCloudMediaJson(context: Context, json: String?) {
        val editor = getPrefs(context)?.edit() ?: return
        if (json.isNullOrBlank()) editor.remove(KEY_CLOUD_UPLOADED_MEDIA_JSON) else editor.putString(KEY_CLOUD_UPLOADED_MEDIA_JSON, json)
        editor.apply()
    }

    fun clearCloudBackupCache(context: Context) {
        getPrefs(context)?.edit()
            ?.remove(KEY_CLOUD_WATERMARKS_JSON)
            ?.remove(KEY_CLOUD_MANIFEST_JSON)
            ?.remove(KEY_CLOUD_UPLOADED_MEDIA_JSON)
            ?.remove(KEY_CLOUD_BANNER_STATE)
            ?.apply()
    }

    fun getDriveAccountName(context: Context): String? {
        return getPrefs(context)?.getString(KEY_DRIVE_ACCOUNT_NAME, null)
    }

    fun setDriveAccountName(context: Context, name: String?) {
        getPrefs(context)?.edit()?.putString(KEY_DRIVE_ACCOUNT_NAME, name)?.apply()
    }

    fun getDriveAccessToken(context: Context): String? {
        return getPrefs(context)?.getString(KEY_DRIVE_ACCESS_TOKEN, null)
    }

    fun setDriveAccessToken(context: Context, token: String?) {
        getPrefs(context)?.edit()?.putString(KEY_DRIVE_ACCESS_TOKEN, token)?.apply()
    }

    fun getLastBackupTimestamp(context: Context): Long {
        return getPrefs(context)?.getLong(KEY_LAST_BACKUP_TIMESTAMP, 0L) ?: 0L
    }

    fun setLastBackupTimestamp(context: Context, timestamp: Long) {
        getPrefs(context)?.edit()?.putLong(KEY_LAST_BACKUP_TIMESTAMP, timestamp)?.apply()
    }

    fun getLastBackupSizeBytes(context: Context): Long {
        return getPrefs(context)?.getLong(KEY_LAST_BACKUP_SIZE, 0L) ?: 0L
    }

    fun setLastBackupSizeBytes(context: Context, size: Long) {
        getPrefs(context)?.edit()?.putLong(KEY_LAST_BACKUP_SIZE, size)?.apply()
    }

    fun hasExplicitAutoBackupFrequency(context: Context): Boolean {
        return getPrefs(context)?.contains(KEY_AUTO_BACKUP_FREQ) == true
    }

    fun getAutoBackupFrequency(context: Context): String {
        return getPrefs(context)?.getString(KEY_AUTO_BACKUP_FREQ, "OFF") ?: "OFF"
    }

    fun setAutoBackupFrequency(context: Context, freq: String) {
        getPrefs(context)?.edit()?.putString(KEY_AUTO_BACKUP_FREQ, freq)?.apply()
    }

    /**
     * Enables DAILY auto-backup only when the user has never explicitly chosen a frequency
     * (preserves explicit "OFF" choices).
     */
    fun ensureDefaultDailyAutoBackupIfUnset(context: Context) {
        if (!hasExplicitAutoBackupFrequency(context)) {
            setAutoBackupFrequency(context, "DAILY")
        }
    }

    fun getIncludeMedia(context: Context): Boolean {
        return getPrefs(context)?.getBoolean(KEY_INCLUDE_MEDIA, false) ?: false
    }

    fun setIncludeMedia(context: Context, include: Boolean) {
        getPrefs(context)?.edit()?.putBoolean(KEY_INCLUDE_MEDIA, include)?.apply()
    }

    fun getWifiOnly(context: Context): Boolean {
        return getPrefs(context)?.getBoolean(KEY_WIFI_ONLY, true) ?: true
    }

    fun setWifiOnly(context: Context, wifiOnly: Boolean) {
        getPrefs(context)?.edit()?.putBoolean(KEY_WIFI_ONLY, wifiOnly)?.apply()
    }

    /**
     * Stores the vault password encrypted with Android Keystore AES-256-GCM wrapper key scoped to active UID.
     */
    fun setCachedVaultPassword(context: Context, password: String?) {
        val uid = resolveUid(context) ?: return
        val prefs = getPrefs(context, uid) ?: return
        if (password.isNullOrBlank()) {
            prefs.edit().remove(KEY_WRAPPED_VAULT_PASSWORD).apply()
            return
        }

        try {
            val secretKey = getOrCreateWrapperKey(uid)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encryptedBytes = cipher.doFinal(password.toByteArray(Charsets.UTF_8))

            val buffer = ByteBuffer.allocate(IV_SIZE_BYTES + encryptedBytes.size)
            buffer.put(iv)
            buffer.put(encryptedBytes)

            val base64Payload = Base64.encodeToString(buffer.array(), Base64.NO_WRAP)
            prefs.edit().putString(KEY_WRAPPED_VAULT_PASSWORD, base64Payload).apply()
        } catch (e: Exception) {
            Log.e(TAG, "Error wrapping vault password for storage", e)
        }
    }

    /**
     * Unwraps the vault password using Android Keystore AES-256-GCM wrapper key scoped to active UID.
     */
    fun getCachedVaultPassword(context: Context): String? {
        val uid = resolveUid(context) ?: return null
        val base64Payload = getPrefs(context, uid)?.getString(KEY_WRAPPED_VAULT_PASSWORD, null) ?: return null
        return try {
            val payloadBytes = Base64.decode(base64Payload, Base64.NO_WRAP)
            if (payloadBytes.size <= IV_SIZE_BYTES) return null

            val buffer = ByteBuffer.wrap(payloadBytes)
            val iv = ByteArray(IV_SIZE_BYTES)
            buffer.get(iv)

            val ciphertext = ByteArray(buffer.remaining())
            buffer.get(ciphertext)

            val secretKey = getOrCreateWrapperKey(uid)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH, iv))

            val decryptedBytes = cipher.doFinal(ciphertext)
            String(decryptedBytes, Charsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "Error unwrapping vault password from storage", e)
            null
        }
    }

    fun hasSkippedRestore(context: Context): Boolean {
        return getPrefs(context)?.getBoolean(KEY_HAS_SKIPPED_RESTORE, false) ?: false
    }

    fun setHasSkippedRestore(context: Context, skipped: Boolean) {
        getPrefs(context)?.edit()?.putBoolean(KEY_HAS_SKIPPED_RESTORE, skipped)?.apply()
    }

    fun clearAll(context: Context, uid: String? = null) {
        val resolvedUid = resolveUid(context, uid) ?: return
        wipeForUid(context, resolvedUid)
    }

    fun wipeForUid(context: Context, uid: String) {
        if (uid.isBlank()) return
        LegacySecurityMigration.deleteSharedPrefsCompat(
            context.applicationContext,
            ActiveUserManager.backupPrefsName(uid)
        )
        try {
            val alias = ActiveUserManager.backupWrapperKeyAlias(uid)
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(alias)) {
                ks.deleteEntry(alias)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error deleting backup wrapper KeyStore entry for $uid", e)
        }
    }
}
