package com.example.cloudbackup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.AppFlagsRepository
import com.example.crypto.BackupCrypto
import com.example.ui.screens.profile.mapCloudBackupInitError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ZeroPinBackupUnitTest {

    private class FakeKeyStore : BackupKeyManager.KeyStoreAdapter {
        val store = mutableMapOf<String, ByteArray>()
        override fun loadKey(context: Context, userId: String): ByteArray? = store[userId]?.copyOf()
        override fun saveKey(context: Context, userId: String, keyBytes: ByteArray) {
            store[userId] = keyBytes.copyOf()
        }
        override fun clearKey(context: Context, userId: String) {
            store.remove(userId)
        }
    }

    private class FakeBlockStore : BackupKeyManager.BlockStoreAdapter {
        val store = mutableMapOf<String, ByteArray>()
        override suspend fun readKey(context: Context, keyName: String): ByteArray? = store[keyName]?.copyOf()
        override suspend fun writeKey(context: Context, keyName: String, keyBytes: ByteArray) {
            store[keyName] = keyBytes.copyOf()
        }
        override suspend fun deleteKey(context: Context, keyName: String) {
            store.remove(keyName)
        }
    }

    private class FakeEscrowServer : BackupKeyManager.EscrowServerAdapter {
        var serverKey: ByteArray? = null
        var validToken: String = "Bearer token_initial"
        var refreshedToken: String = "Bearer token_refreshed"
        var refreshCount = 0
        var statusCalls = 0
        var getCalls = 0
        var lastPutReplace: Boolean? = null
        var simulateConflictOnNonReplace = false

        override suspend fun currentBearerToken(context: Context): String = validToken

        override suspend fun refreshBearerToken(context: Context): String {
            refreshCount++
            validToken = refreshedToken
            return refreshedToken
        }

        override suspend fun status(context: Context, bearerToken: String): BackupKeyManager.KeyStatusResponse {
            statusCalls++
            if (bearerToken == "Bearer expired") throw CloudBackupError.Unauthenticated(401)
            val key = serverKey
            return if (key == null) {
                BackupKeyManager.KeyStatusResponse(exists = false)
            } else {
                BackupKeyManager.KeyStatusResponse(
                    exists = true,
                    keyVersion = 1,
                    keyCheck = BackupKeyManager.computeKeyCheck(key)
                )
            }
        }

        override suspend fun get(context: Context, bearerToken: String): BackupKeyManager.KeyFetchResponse {
            getCalls++
            if (bearerToken == "Bearer expired") throw CloudBackupError.Unauthenticated(401)
            val key = serverKey ?: throw CloudBackupError.InvalidRequest("not_found", 404)
            return BackupKeyManager.KeyFetchResponse(
                backupKey = key.copyOf(),
                keyVersion = 1,
                keyCheck = BackupKeyManager.computeKeyCheck(key)
            )
        }

        override suspend fun put(
            context: Context,
            bearerToken: String,
            backupKeyB64: String,
            replace: Boolean
        ): BackupKeyManager.PutResult {
            lastPutReplace = replace
            if (bearerToken == "Bearer expired") throw CloudBackupError.Unauthenticated(401)
            val decoded = Base64.getDecoder().decode(backupKeyB64)
            if (!replace && (simulateConflictOnNonReplace || (serverKey != null && !serverKey.contentEquals(decoded)))) {
                return BackupKeyManager.PutResult.KeyExistsDifferent
            }
            serverKey = decoded
            return BackupKeyManager.PutResult.Success
        }
    }

    private val stubContext: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun appFlags_zeroPinBackupEnabled_parsesAndFailsClosed() {
        val enabled = AppFlagsRepository.parseFlagsJson("""{"cloud_backup_enabled": true, "zero_pin_backup_enabled": true}""")
        assertNotNull(enabled)
        assertTrue(enabled!!.cloudBackupEnabled)
        assertTrue(enabled.zeroPinBackupEnabled)

        val disabled = AppFlagsRepository.parseFlagsJson("""{"cloud_backup_enabled": true, "zero_pin_backup_enabled": false}""")
        assertNotNull(disabled)
        assertFalse(disabled!!.zeroPinBackupEnabled)

        val missing = AppFlagsRepository.parseFlagsJson("""{"cloud_backup_enabled": true}""")
        assertNotNull(missing)
        assertFalse(missing!!.zeroPinBackupEnabled)

        val badType = AppFlagsRepository.parseFlagsJson("""{"zero_pin_backup_enabled": "yes"}""")
        assertNotNull(badType)
        assertFalse(badType!!.zeroPinBackupEnabled)
    }

    @Test
    fun computeKeyCheck_and_blockStoreKeyName_matchContract() {
        val key = ByteArray(32) { it.toByte() }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        val expected = Base64.getEncoder().encodeToString(
            mac.doFinal("funkytalk-backup-check".toByteArray(Charsets.UTF_8)).copyOf(16)
        )
        assertEquals(expected, BackupKeyManager.computeKeyCheck(key))

        val nameA = BackupKeyManager.blockStoreKeyName("11111111-1111-1111-1111-111111111111")
        val nameB = BackupKeyManager.blockStoreKeyName("22222222-2222-2222-2222-222222222222")
        assertTrue(nameA.startsWith("ft_backup_key_"))
        assertEquals("ft_backup_key_".length + 16, nameA.length)
        assertNotEquals(nameA, nameB)
        assertEquals(nameA, BackupKeyManager.blockStoreKeyName("11111111-1111-1111-1111-111111111111"))
    }

    @Test
    fun phoneA_to_phoneB_zeroPinProvisioningAndRestore_matchesIdenticalKey() = runBlocking {
        val userId = "supa-uuid-account-a"
        val bsName = BackupKeyManager.blockStoreKeyName(userId)
        val server = FakeEscrowServer()

        // Phone A first-ever run
        val phoneAKeyStore = FakeKeyStore()
        val phoneABlockStore = FakeBlockStore()
        val keyOnPhoneA = BackupKeyManager.ensureKeyInternal(
            context = stubContext,
            userId = userId,
            keyStore = phoneAKeyStore,
            blockStore = phoneABlockStore,
            server = server
        )
        assertEquals(32, keyOnPhoneA.size)
        assertEquals(false, server.lastPutReplace)
        assertArrayEquals(keyOnPhoneA, phoneAKeyStore.loadKey(stubContext, userId))
        assertArrayEquals(keyOnPhoneA, phoneABlockStore.readKey(stubContext, bsName))

        // Phone B new install (empty Keystore & empty Block Store) -> fetches from server
        val phoneBKeyStore = FakeKeyStore()
        val phoneBBlockStore = FakeBlockStore()
        val keyOnPhoneB = BackupKeyManager.ensureKeyInternal(
            context = stubContext,
            userId = userId,
            keyStore = phoneBKeyStore,
            blockStore = phoneBBlockStore,
            server = server
        )
        assertArrayEquals(keyOnPhoneA, keyOnPhoneB)
        assertEquals(1, server.getCalls)
        assertArrayEquals(keyOnPhoneA, phoneBKeyStore.loadKey(stubContext, userId))
        assertArrayEquals(keyOnPhoneA, phoneBBlockStore.readKey(stubContext, bsName))

        // Phone B second call -> matches status.key_check locally, no extra `get` call
        val keyOnPhoneBAgain = BackupKeyManager.ensureKeyInternal(
            context = stubContext,
            userId = userId,
            keyStore = phoneBKeyStore,
            blockStore = phoneBBlockStore,
            server = server
        )
        assertArrayEquals(keyOnPhoneA, keyOnPhoneBAgain)
        assertEquals(1, server.getCalls)
    }

    @Test
    fun serverKeyWins_onKeyCheckMismatch_and_409Conflict() = runBlocking {
        val userId = "supa-uuid-mismatch"
        val bsName = BackupKeyManager.blockStoreKeyName(userId)
        val canonicalServerKey = ByteArray(32) { (it + 42).toByte() }
        val staleLocalKey = ByteArray(32) { (it + 1).toByte() }

        val ks = FakeKeyStore().apply { saveKey(stubContext, userId, staleLocalKey) }
        val bs = FakeBlockStore().apply { store[bsName] = staleLocalKey.copyOf() }
        val server = FakeEscrowServer().apply { serverKey = canonicalServerKey }

        // Local mismatch -> server wins
        val resolved = BackupKeyManager.ensureKeyInternal(stubContext, userId, ks, bs, server)
        assertArrayEquals(canonicalServerKey, resolved)
        assertArrayEquals(canonicalServerKey, ks.loadKey(stubContext, userId))
        assertArrayEquals(canonicalServerKey, bs.readKey(stubContext, bsName))

        // 409 key_exists_different race during initial put -> server wins
        val ksRace = FakeKeyStore()
        val bsRace = FakeBlockStore()
        val raceServer = object : BackupKeyManager.EscrowServerAdapter {
            override suspend fun currentBearerToken(context: Context) = "Bearer ok"
            override suspend fun refreshBearerToken(context: Context) = "Bearer ok"
            override suspend fun status(context: Context, bearerToken: String) =
                BackupKeyManager.KeyStatusResponse(exists = false)
            override suspend fun get(context: Context, bearerToken: String) =
                BackupKeyManager.KeyFetchResponse(
                    backupKey = canonicalServerKey.copyOf(),
                    keyVersion = 1,
                    keyCheck = BackupKeyManager.computeKeyCheck(canonicalServerKey)
                )
            override suspend fun put(context: Context, bearerToken: String, backupKeyB64: String, replace: Boolean) =
                BackupKeyManager.PutResult.KeyExistsDifferent
        }
        val raceResolved = BackupKeyManager.ensureKeyInternal(stubContext, userId, ksRace, bsRace, raceServer)
        assertArrayEquals(canonicalServerKey, raceResolved)
        assertArrayEquals(canonicalServerKey, ksRace.loadKey(stubContext, userId))
        assertArrayEquals(canonicalServerKey, bsRace.readKey(stubContext, bsName))
    }

    @Test
    fun startFreshBackupKey_usesReplaceTrue_andClearsCache() = runBlocking {
        val userId = "supa-uuid-fresh"
        val oldKey = ByteArray(32) { 7 }
        val ks = FakeKeyStore().apply { saveKey(stubContext, userId, oldKey) }
        val bs = FakeBlockStore()
        val server = FakeEscrowServer().apply { serverKey = oldKey }
        var cacheCleared = false

        val fresh = BackupKeyManager.startFreshBackupKeyInternal(
            context = stubContext,
            userId = userId,
            keyStore = ks,
            blockStore = bs,
            server = server,
            onClearCloudCache = { cacheCleared = true }
        )

        assertTrue(cacheCleared)
        assertEquals(true, server.lastPutReplace)
        assertFalse(fresh.contentEquals(oldKey))
        assertArrayEquals(fresh, server.serverKey)
        assertArrayEquals(fresh, ks.loadKey(stubContext, userId))
        assertArrayEquals(fresh, bs.readKey(stubContext, BackupKeyManager.blockStoreKeyName(userId)))
    }

    @Test
    fun auth401RetriesOnce_and_httpErrorsMapCleanly() = runBlocking {
        val userId = "supa-uuid-http"
        val ks = FakeKeyStore()
        val bs = FakeBlockStore()
        val server = FakeEscrowServer().apply {
            validToken = "Bearer expired"
            refreshedToken = "Bearer valid_after_refresh"
        }

        val key = BackupKeyManager.ensureKeyInternal(stubContext, userId, ks, bs, server)
        assertEquals(32, key.size)
        assertEquals(1, server.refreshCount)

        val err429 = BackupKeyManager.mapHttpError("status", 429, """{"error":"rate_limited"}""")
        assertTrue(err429 is CloudBackupError.RateLimited)

        val err503 = BackupKeyManager.mapHttpError("get", 503, """{"error":"kek_missing"}""")
        assertTrue(err503 is CloudBackupError.ServiceUnavailable)
        assertEquals("Backup is temporarily unavailable", err503.message)
        assertEquals("Backup is temporarily unavailable", mapCloudBackupInitError(err503))

        val err500 = BackupKeyManager.mapHttpError("put", 500, """{"error":"unwrap_failed"}""")
        assertTrue(err500 is CloudBackupError.ServiceUnavailable)
        assertEquals("Backup is temporarily unavailable", err500.message)
    }

    @Test
    fun accountIsolation_and_deletionCleanup_neverAffectsSecondAccount() = runBlocking {
        val uidA = "user-account-a"
        val uidB = "user-account-b"
        val keyA = ByteArray(32) { 11 }
        val keyB = ByteArray(32) { 22 }
        val ks = FakeKeyStore().apply {
            saveKey(stubContext, uidA, keyA)
            saveKey(stubContext, uidB, keyB)
        }
        val bs = FakeBlockStore().apply {
            writeKey(stubContext, BackupKeyManager.blockStoreKeyName(uidA), keyA)
            writeKey(stubContext, BackupKeyManager.blockStoreKeyName(uidB), keyB)
        }

        // Delete account A only
        BackupKeyManager.deleteForAccountDeletionInternal(stubContext, uidA, ks, bs)

        assertNull(ks.loadKey(stubContext, uidA))
        assertNull(bs.readKey(stubContext, BackupKeyManager.blockStoreKeyName(uidA)))
        assertArrayEquals(keyB, ks.loadKey(stubContext, uidB))
        assertArrayEquals(keyB, bs.readKey(stubContext, BackupKeyManager.blockStoreKeyName(uidB)))
    }

    @Test
    fun zeroPinManifest_encryptDecryptRoundTrip_randomNonce_and_legacyRejection() {
        val uid = "supa-uuid-manifest"
        val backupKey = ByteArray(32) { (it * 3 + 5).toByte() }
        val wrongKey = ByteArray(32) { (it * 3 + 6).toByte() }

        val manifest = CloudBackupManifest(
            version = 2,
            updatedAt = 1765000000000L,
            chatChunks = listOf(
                CloudChatChunkEntry(
                    objectKey = "backups/$uid/chats/dm_1/2026-12-07_1.enc",
                    chatId = "dm_1",
                    sanitizedChatId = "dm_1",
                    fileName = "2026-12-07_1.enc",
                    dateTag = "2026-12-07",
                    sequence = 1,
                    sha256 = "deadbeef",
                    sizeBytes = 256L,
                    minTs = 100L,
                    maxTs = 200L,
                    messageCount = 2
                )
            ),
            mediaMap = emptyMap(),
            headerJson = null,
            keyScheme = CloudBackupEngine.KEY_SCHEME_BACKUP_KEY_V1
        )

        val plaintext = manifest.toJson().toByteArray(Charsets.UTF_8)
        val enc1 = BackupCrypto.encryptChunk(plaintext, "manifest.enc", backupKey)
        val enc2 = BackupCrypto.encryptChunk(plaintext, "manifest.enc", backupKey)
        // Fresh random 12-byte nonce ensures ciphertexts differ for identical plaintext
        assertFalse(enc1.contentEquals(enc2))

        val wireBytes = CloudManifestEnvelope.pack(
            headerJson = null,
            encryptedManifestBytes = enc1,
            keyScheme = CloudBackupEngine.KEY_SCHEME_BACKUP_KEY_V1,
            uid = uid
        )
        val unpacked = CloudManifestEnvelope.unpack(wireBytes)
        assertNull(unpacked.headerJson)
        assertEquals(CloudBackupEngine.KEY_SCHEME_BACKUP_KEY_V1, unpacked.keyScheme)
        assertEquals(uid, unpacked.uid)

        val decrypted = BackupCrypto.decryptChunk(unpacked.encryptedManifestBytes, "manifest.enc", backupKey)
        val restored = CloudBackupManifest.fromJson(String(decrypted, Charsets.UTF_8))
        assertEquals(CloudBackupEngine.KEY_SCHEME_BACKUP_KEY_V1, restored.keyScheme)
        assertEquals(1, restored.chatChunks.size)

        // Wrong key must raise AEADBadTagException
        try {
            BackupCrypto.decryptChunk(unpacked.encryptedManifestBytes, "manifest.enc", wrongKey)
            fail("Wrong backup_key must throw AEADBadTagException")
        } catch (_: AEADBadTagException) {
            // Expected
        }

        // Old PBKDF2 manifest without key_scheme must be detectable as legacy
        val oldEnvelopeBytes = CloudManifestEnvelope.pack(
            headerJson = """{"salt":"abc","nonce":"def","wrapped_key":"ghi","uid":"$uid"}""",
            encryptedManifestBytes = enc1
        )
        val oldUnpacked = CloudManifestEnvelope.unpack(oldEnvelopeBytes)
        assertNull(oldUnpacked.keyScheme)
        assertEquals(
            "This old test backup can't be restored",
            mapCloudBackupInitError(CloudBackupError.LegacyBackupUnsupported())
        )
    }
}
