package com.example.security

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.MediaDrm
import android.os.Build
import android.os.Process
import android.os.UserManager
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.BuildConfig
import com.example.DeviceMetaPayload
import com.example.DeviceSignalsPayload
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Collects hashed device integrity signals and non-PII device metadata for ban enforcement.
 *
 * Security rules:
 * - Never sends or logs raw Widevine ID, raw ANDROID_ID, or raw device_key UUID.
 * - Every emitted signal is a lowercase 64-char SHA-256 hex string.
 * - Any unreadable signal is omitted (null) cleanly without failing login/startup.
 */
object DeviceSignalsCollector {
    private val WIDEVINE_UUID = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L) // edef8ba9-79d6-4ace-a3c8-27dcd51d21ed
    private const val PREFS_NAME = "funkytalk_ban_device_key_prefs"
    private const val KEY_ENCRYPTED_DEVICE_KEY = "enc_device_key_v1"
    private const val KEY_FALLBACK_DEVICE_KEY = "fallback_device_key_v1"
    private const val KEYSTORE_ALIAS = "funkytalk_ban_device_key_aes_v1"
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val NONCE_BYTES = 12
    private const val GCM_TAG_BITS = 128

    @Volatile
    private var cachedRawDeviceKey: String? = null

    fun collectSignals(context: Context): DeviceSignalsPayload {
        val appCtx = context.applicationContext ?: context
        val widevineHash = readWidevineIdHash()
        val androidIdHash = readAndroidIdHash(appCtx)
        val deviceKeyHash = readDeviceKeyHash(appCtx)

        return DeviceSignalsPayload(
            widevine_id = widevineHash,
            android_id = androidIdHash,
            device_key = deviceKeyHash
        )
    }

    fun collectMeta(context: Context): DeviceMetaPayload {
        val appCtx = context.applicationContext ?: context
        val isEmulator = evaluateIsEmulator(
            fingerprint = Build.FINGERPRINT,
            model = Build.MODEL,
            manufacturer = Build.MANUFACTURER,
            hardware = Build.HARDWARE,
            product = Build.PRODUCT,
            brand = Build.BRAND,
            device = Build.DEVICE
        )
        val isCloned = evaluateIsClonedForContext(appCtx)
        val sigMismatch = evaluateSignatureMismatch(appCtx)

        return DeviceMetaPayload(
            brand = Build.BRAND?.trim()?.takeIf { it.isNotEmpty() }?.take(60),
            model = Build.MODEL?.trim()?.takeIf { it.isNotEmpty() }?.take(80),
            os_version = Build.VERSION.RELEASE?.trim()?.takeIf { it.isNotEmpty() }?.take(32)
                ?: Build.VERSION.SDK_INT.toString(),
            app_version = BuildConfig.VERSION_NAME.takeIf { it.isNotBlank() }?.take(40),
            is_emulator = isEmulator,
            is_cloned = isCloned,
            sig_mismatch = sigMismatch
        )
    }

    internal fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            val hi = v ushr 4
            val lo = v and 0x0F
            sb.append(if (hi < 10) ('0' + hi) else ('a' + (hi - 10)))
            sb.append(if (lo < 10) ('0' + lo) else ('a' + (lo - 10)))
        }
        return sb.toString()
    }

    internal fun sha256Hex(raw: String): String = sha256Hex(raw.toByteArray(Charsets.UTF_8))

    private fun readWidevineIdHash(): String? {
        var drm: MediaDrm? = null
        return try {
            drm = MediaDrm(WIDEVINE_UUID)
            val rawBytes = drm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID)
            if (rawBytes.isEmpty()) null else sha256Hex(rawBytes)
        } catch (_: Throwable) {
            null
        } finally {
            try {
                if (drm != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        drm.close()
                    } else {
                        @Suppress("DEPRECATION")
                        drm.release()
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    private fun readAndroidIdHash(appCtx: Context): String? {
        return try {
            val raw = Settings.Secure.getString(appCtx.contentResolver, Settings.Secure.ANDROID_ID)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return null
            sha256Hex(raw)
        } catch (_: Throwable) {
            null
        }
    }

    private fun readDeviceKeyHash(appCtx: Context): String? {
        return try {
            val rawKey = getOrCreateDeviceKey(appCtx)
            if (rawKey.isBlank()) null else sha256Hex(rawKey)
        } catch (_: Throwable) {
            null
        }
    }

    internal fun getOrCreateDeviceKey(context: Context): String {
        cachedRawDeviceKey?.takeIf { it.isNotBlank() }?.let { return it }
        synchronized(this) {
            cachedRawDeviceKey?.takeIf { it.isNotBlank() }?.let { return it }
            val appCtx = context.applicationContext ?: context
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

            val decrypted = readEncryptedKey(prefs)
            if (!decrypted.isNullOrBlank()) {
                cachedRawDeviceKey = decrypted
                return decrypted
            }

            val fallback = prefs.getString(KEY_FALLBACK_DEVICE_KEY, null)?.trim()
            if (!fallback.isNullOrBlank()) {
                if (writeEncryptedKey(prefs, fallback)) {
                    prefs.edit().remove(KEY_FALLBACK_DEVICE_KEY).commit()
                }
                cachedRawDeviceKey = fallback
                return fallback
            }

            val freshKey = UUID.randomUUID().toString()
            if (!writeEncryptedKey(prefs, freshKey)) {
                prefs.edit().putString(KEY_FALLBACK_DEVICE_KEY, freshKey).commit()
            }
            cachedRawDeviceKey = freshKey
            return freshKey
        }
    }

    private fun readEncryptedKey(prefs: SharedPreferences): String? {
        val encoded = prefs.getString(KEY_ENCRYPTED_DEVICE_KEY, null) ?: return null
        return try {
            val payload = Base64.decode(encoded, Base64.NO_WRAP)
            if (payload.size <= NONCE_BYTES) return null
            val buffer = ByteBuffer.wrap(payload)
            val iv = ByteArray(NONCE_BYTES)
            buffer.get(iv)
            val ciphertext = ByteArray(buffer.remaining())
            buffer.get(ciphertext)

            val secretKey = getKeystoreKey(createIfMissing = false) ?: return null
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8).trim()
        } catch (_: Exception) {
            null
        }
    }

    private fun writeEncryptedKey(prefs: SharedPreferences, rawKey: String): Boolean {
        return try {
            val secretKey = getKeystoreKey(createIfMissing = true) ?: return false
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(rawKey.toByteArray(Charsets.UTF_8))

            val payload = ByteBuffer.allocate(iv.size + encrypted.size)
                .put(iv)
                .put(encrypted)
                .array()
            val encoded = Base64.encodeToString(payload, Base64.NO_WRAP)
            prefs.edit().putString(KEY_ENCRYPTED_DEVICE_KEY, encoded).commit()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun getKeystoreKey(createIfMissing: Boolean): SecretKey? {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(KEYSTORE_ALIAS)) {
            val entry = keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry
            if (entry != null) return entry.secretKey
        }
        if (!createIfMissing) return null

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    internal fun evaluateIsEmulator(
        fingerprint: String?,
        model: String?,
        manufacturer: String?,
        hardware: String?,
        product: String?,
        brand: String?,
        device: String?
    ): Boolean {
        val fp = fingerprint.orEmpty().lowercase()
        val mdl = model.orEmpty().lowercase()
        val mfg = manufacturer.orEmpty().lowercase()
        val hw = hardware.orEmpty().lowercase()
        val prod = product.orEmpty().lowercase()
        val br = brand.orEmpty().lowercase()
        val dev = device.orEmpty().lowercase()

        if (fp.startsWith("generic") ||
            fp.startsWith("unknown") ||
            fp.contains("emulator") ||
            fp.contains("sdk_gphone") ||
            fp.contains("test-keys")
        ) {
            return true
        }
        if (mdl.contains("google_sdk") ||
            mdl.contains("emulator") ||
            mdl.contains("android sdk built for") ||
            mdl.contains("sdk_gphone")
        ) {
            return true
        }
        if (mfg.contains("genymotion") ||
            mfg.contains("bluestacks") ||
            mfg.contains("nox")
        ) {
            return true
        }
        if (hw.contains("goldfish") ||
            hw.contains("ranchu") ||
            hw.contains("vbox86") ||
            hw.contains("nox")
        ) {
            return true
        }
        if (prod.contains("sdk_gphone") ||
            prod.contains("sdk_google") ||
            prod.contains("google_sdk") ||
            prod.contains("sdk_x86") ||
            prod.contains("vbox86p") ||
            prod.contains("emulator") ||
            prod.contains("simulator")
        ) {
            return true
        }
        if (br.startsWith("generic") && dev.startsWith("generic")) {
            return true
        }
        return false
    }

    private fun evaluateIsClonedForContext(appCtx: Context): Boolean {
        val isSystemUser = try {
            val um = appCtx.getSystemService(Context.USER_SERVICE) as? UserManager
            um?.isSystemUser
        } catch (_: Throwable) {
            null
        }
        val dataDir = try {
            appCtx.dataDir?.absolutePath ?: appCtx.applicationInfo?.dataDir
        } catch (_: Throwable) {
            null
        }
        return evaluateIsCloned(
            androidUid = Process.myUid(),
            isSystemUser = isSystemUser,
            actualPackageName = appCtx.packageName,
            expectedPackageName = BuildConfig.APPLICATION_ID,
            dataDirPath = dataDir
        )
    }

    internal fun evaluateIsCloned(
        androidUid: Int,
        isSystemUser: Boolean?,
        actualPackageName: String,
        expectedPackageName: String,
        dataDirPath: String?
    ): Boolean {
        val userId = androidUid / 100000
        if (userId != 0) return true
        if (isSystemUser == false) return true
        if (actualPackageName.isNotBlank() &&
            expectedPackageName.isNotBlank() &&
            actualPackageName != expectedPackageName
        ) {
            return true
        }
        val cleanPath = dataDirPath?.trim().orEmpty()
        if (cleanPath.isNotEmpty() && !cleanPath.contains("robolectric") && !cleanPath.startsWith("/tmp/")) {
            val expectedUser0 = "/data/user/0/$expectedPackageName"
            val expectedLegacy = "/data/data/$expectedPackageName"
            if (cleanPath != expectedUser0 && cleanPath != expectedLegacy) {
                return true
            }
        }
        return false
    }

    private fun evaluateSignatureMismatch(appCtx: Context): Boolean {
        if (BuildConfig.DEBUG) return false
        val expectedHex = normalizeCertSha256(BuildConfig.EXPECTED_RELEASE_SIGNING_SHA256)
        if (expectedHex.isEmpty()) return false
        val actualHashes = readSigningCertSha256HexList(appCtx)
        return hasSignatureMismatch(expectedHex, actualHashes)
    }

    private fun readSigningCertSha256HexList(appCtx: Context): List<String> {
        return try {
            val pm = appCtx.packageManager
            val pkgInfo = pm.getPackageInfo(appCtx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = pkgInfo.signingInfo ?: return emptyList()
            val signatures = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            } ?: return emptyList()
            signatures.map { sig -> sha256Hex(sig.toByteArray()) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    internal fun normalizeCertSha256(raw: String?): String {
        return raw.orEmpty()
            .trim()
            .replace(":", "")
            .replace(" ", "")
            .lowercase()
    }

    internal fun hasSignatureMismatch(expectedNormalizedHex: String, actualHexList: List<String>): Boolean {
        if (expectedNormalizedHex.isBlank()) return false
        if (actualHexList.isEmpty()) return true
        return actualHexList.none { it.equals(expectedNormalizedHex, ignoreCase = true) }
    }
}
