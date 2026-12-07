package com.example.cloudbackup

import androidx.compose.ui.graphics.Color
import com.example.AppFlagsRepository
import com.example.crypto.BackupCrypto
import com.example.ui.screens.profile.calculatePasswordStrength
import com.example.ui.screens.profile.mapCloudBackupInitError
import com.example.util.BackupProvider
import com.example.util.ChatBackupPreferencesManager
import com.example.util.ChatBackupWatermark
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class CloudBackupUnitTest {

    @Test
    fun appFlags_cloudBackupEnabled_parsesAndFailsClosed() {
        val enabled = AppFlagsRepository.parseFlagsJson("""{"cloud_backup_enabled": true}""")
        assertNotNull(enabled)
        assertTrue(enabled!!.cloudBackupEnabled)

        val disabled = AppFlagsRepository.parseFlagsJson("""{"cloud_backup_enabled": false}""")
        assertNotNull(disabled)
        assertFalse(disabled!!.cloudBackupEnabled)

        val missing = AppFlagsRepository.parseFlagsJson("""{"coin_store_enabled": true}""")
        assertNotNull(missing)
        assertFalse(missing!!.cloudBackupEnabled)

        val wrongType = AppFlagsRepository.parseFlagsJson("""{"cloud_backup_enabled": "yes"}""")
        assertNotNull(wrongType)
        assertFalse(wrongType!!.cloudBackupEnabled)

        assertNull(AppFlagsRepository.parseFlagsJson("not-json"))
        assertNull(AppFlagsRepository.parseFlagsJson(""))
    }

    @Test
    fun api_parseErrorResponse_mapsAllContractCodes() {
        assertTrue(
            CloudBackupApi.parseErrorResponse(403, """{"error":"backup_disabled"}""")
                is CloudBackupError.BackupDisabled
        )
        assertTrue(
            CloudBackupApi.parseErrorResponse(413, """{"error":"quota_exceeded"}""")
                is CloudBackupError.QuotaExceeded
        )
        assertTrue(
            CloudBackupApi.parseErrorResponse(413, """{"error":"file_too_large"}""")
                is CloudBackupError.FileTooLarge
        )
        assertTrue(
            CloudBackupApi.parseErrorResponse(507, """{"error":"storage_full"}""")
                is CloudBackupError.StorageFull
        )
        assertTrue(
            CloudBackupApi.parseErrorResponse(429, """{"error":"rate_limited"}""")
                is CloudBackupError.RateLimited
        )
        assertTrue(
            CloudBackupApi.parseErrorResponse(401, """{"error":"unauthenticated"}""")
                is CloudBackupError.Unauthenticated
        )
        val invalid = CloudBackupApi.parseErrorResponse(400, """{"error":"invalid_category"}""")
        assertTrue(invalid is CloudBackupError.InvalidRequest)
        assertEquals("invalid_category", invalid.code)

        val notConfigured = CloudBackupApi.parseErrorResponse(503, """{"error":"b2_not_configured"}""")
        assertTrue(notConfigured is CloudBackupError.ServiceUnavailable)
        assertEquals("b2_not_configured", notConfigured.code)

        val serviceErr = CloudBackupApi.parseErrorResponse(502, """{"error":"backup_service_error"}""")
        assertTrue(serviceErr is CloudBackupError.ServiceUnavailable)
        assertEquals("backup_service_error", serviceErr.code)

        // Fallback HTTP status checks
        assertTrue(CloudBackupApi.parseErrorResponse(507, "") is CloudBackupError.StorageFull)
        assertTrue(CloudBackupApi.parseErrorResponse(429, "") is CloudBackupError.RateLimited)
        assertTrue(CloudBackupApi.parseErrorResponse(401, "") is CloudBackupError.Unauthenticated)
    }

    @Test
    fun api_sanitizers_enforceContractConstraints() {
        val longRaw = "dm:user/123+abc@example.com_" + "x".repeat(80)
        val cleanChat = CloudBackupApi.sanitizeChatId(longRaw)
        assertTrue(cleanChat.length <= 64)
        assertTrue(cleanChat.matches(Regex("[a-zA-Z0-9_-]{1,64}")))

        assertEquals("", CloudBackupApi.sanitizeChatId("   "))

        val cleanFile = CloudBackupApi.sanitizeEncFileName("../bad/file name?.jpg")
        assertTrue(cleanFile.endsWith(".enc"))
        assertFalse(cleanFile.contains("/"))
        assertTrue(cleanFile.length <= 100)
    }

    @Test
    fun api_jsonParsers_parseUploadDownloadListAndStatus() {
        val uploadJson = """
            {
              "upload_url": "https://f000.backblazeb2.com/file/signed",
              "object_key": "backups/user-1/chats/chat_a/2026-12-03_1.enc",
              "expires_in": 300,
              "headers": {"Content-Length": "4096"},
              "used_bytes": 12345,
              "quota_bytes": 524288000
            }
        """.trimIndent()
        val upload = CloudBackupApi.parseUploadUrlJson(uploadJson)
        assertEquals("backups/user-1/chats/chat_a/2026-12-03_1.enc", upload.objectKey)
        assertEquals(300, upload.expiresIn)
        assertEquals("4096", upload.headers["Content-Length"])
        assertEquals(12345L, upload.usedBytes)
        assertEquals(524288000L, upload.quotaBytes)

        val dlJson = """{"download_url":"https://f000.backblazeb2.com/file/dl","expires_in":300}"""
        val dl = CloudBackupApi.parseDownloadUrlJson(dlJson)
        assertEquals(300, dl.expiresIn)
        assertTrue(dl.downloadUrl.startsWith("https://"))

        val listJson = """
            {
              "objects": [
                {"object_key": "backups/user-1/manifest.enc", "size": 512, "last_modified": "2026-12-03T10:00:00Z"},
                {"object_key": "backups/user-1/media/image/abc.enc", "size": 2048, "last_modified": "2026-12-03T10:01:00Z"}
              ],
              "total_bytes": 2560,
              "complete": true
            }
        """.trimIndent()
        val listing = CloudBackupApi.parseListBackupsJson(listJson)
        assertEquals(2, listing.objects.size)
        assertEquals(2560L, listing.totalBytes)
        assertTrue(listing.complete)

        val statusJson = """
            {
              "enabled": true,
              "used_bytes": 2048000,
              "quota_bytes": 524288000,
              "object_count": 7,
              "last_backup_at": null
            }
        """.trimIndent()
        val status = CloudBackupApi.parseStatusJson(statusJson)
        assertTrue(status.enabled)
        assertEquals(2048000L, status.usedBytes)
        assertEquals(524288000L, status.quotaBytes)
        assertEquals(7, status.objectCount)
        assertNull(status.lastBackupAt)
    }

    @Test
    fun cloudManifestEnvelope_roundTripAndWrongPasswordRejected() = runBlocking {
        val uid = "uid_cloud_test_01"
        val password = "StrongCloudPassword!2026"
        val masterKey = BackupCrypto.generateMasterKey()
        val headerJson = BackupCrypto.wrapMasterKey(masterKey, password, uid).toJson()

        val manifest = CloudBackupManifest(
            version = 2,
            updatedAt = 1764756000000L,
            chatChunks = listOf(
                CloudChatChunkEntry(
                    objectKey = "backups/$uid/chats/dm_1/2026-12-03_1.enc",
                    chatId = "dm_1",
                    sanitizedChatId = "dm_1",
                    fileName = "2026-12-03_1.enc",
                    dateTag = "2026-12-03",
                    sequence = 1,
                    sha256 = "abc123",
                    sizeBytes = 512L,
                    minTs = 100L,
                    maxTs = 200L,
                    messageCount = 5
                )
            ),
            mediaMap = mapOf(
                "deadbeef" to CloudMediaEntry(
                    sha256 = "deadbeef",
                    objectKey = "backups/$uid/media/image/deadbeef.enc",
                    fileName = "deadbeef.enc",
                    category = "image",
                    sizeBytes = 4096L,
                    mimeType = "image/jpeg",
                    fileExt = "jpg"
                )
            ),
            headerJson = headerJson
        )

        val encryptedManifest = BackupCrypto.encryptChunk(
            manifest.toJson().toByteArray(Charsets.UTF_8),
            "manifest.enc",
            masterKey
        )
        val packed = CloudManifestEnvelope.pack(headerJson, encryptedManifest)
        val unpacked = CloudManifestEnvelope.unpack(packed)

        val headerJsonUnpacked = requireNotNull(unpacked.headerJson)
        val unwrappedKey = BackupCrypto.unwrapMasterKey(headerJsonUnpacked, password, uid)
        assertArrayEquals(masterKey, unwrappedKey)

        val decryptedManifest = CloudBackupManifest.fromJson(
            String(BackupCrypto.decryptChunk(unpacked.encryptedManifestBytes, "manifest.enc", unwrappedKey), Charsets.UTF_8)
        )
        assertEquals(1, decryptedManifest.chatChunks.size)
        assertEquals("dm_1", decryptedManifest.chatChunks[0].chatId)
        assertEquals(1, decryptedManifest.mediaMap.size)
        assertEquals("image", decryptedManifest.mediaMap["deadbeef"]?.category)

        try {
            BackupCrypto.unwrapMasterKey(headerJsonUnpacked, "WrongPassword!", uid)
            fail("Wrong password must fail unwrap")
        } catch (_: Exception) {
            // Expected
        }
    }

    @Test
    fun engine_chunkSequenceAndMediaPriorityOrdering() {
        val existing = listOf(
            CloudChatChunkEntry("k1", "c1", "c1", "2026-12-03_1.enc", "2026-12-03", 1, "s1", 10, 1, 2, 1),
            CloudChatChunkEntry("k2", "c1", "c1", "2026-12-03_2.enc", "2026-12-03", 2, "s2", 10, 3, 4, 1),
            CloudChatChunkEntry("k3", "c1", "c1", "2026-12-02_5.enc", "2026-12-02", 5, "s3", 10, 0, 1, 1)
        )
        assertEquals(3, CloudBackupEngine.nextSequenceForChatDate(existing, "c1", "2026-12-03"))
        assertEquals(1, CloudBackupEngine.nextSequenceForChatDate(existing, "c2", "2026-12-03"))

        val dummyFile = File("dummy")
        val unsorted = listOf(
            QueuedMediaUpload("v1", dummyFile, "video", "v1.enc", "video/mp4", "mp4"),
            QueuedMediaUpload("a1", dummyFile, "audio", "a1.enc", "audio/m4a", "m4a"),
            QueuedMediaUpload("i1", dummyFile, "image", "i1.enc", "image/jpeg", "jpg")
        )
        val sorted = CloudBackupEngine.sortMediaByPriority(unsorted)
        assertEquals(listOf("image", "audio", "video"), sorted.map { it.category })

        assertEquals("image", CloudBackupEngine.categoryForMessageType("image"))
        assertEquals("audio", CloudBackupEngine.categoryForMessageType("voice"))
        assertEquals("audio", CloudBackupEngine.categoryForMessageType("audio"))
        assertEquals("video", CloudBackupEngine.categoryForMessageType("video"))
        assertNull(CloudBackupEngine.categoryForMessageType("text"))
    }

    @Test
    fun preferences_providerSelectionAndWatermarksRoundTrip() {
        // Flag disabled -> always GOOGLE_DRIVE regardless of explicit pref
        assertEquals(
            BackupProvider.GOOGLE_DRIVE,
            ChatBackupPreferencesManager.resolveActiveProviderForState(
                cloudBackupEnabled = false,
                explicitRaw = "cloud_b2",
                hasExistingDriveAuto = false
            )
        )

        // Flag enabled, fresh user -> CLOUD_B2 (primary)
        assertEquals(
            BackupProvider.CLOUD_B2,
            ChatBackupPreferencesManager.resolveActiveProviderForState(
                cloudBackupEnabled = true,
                explicitRaw = null,
                hasExistingDriveAuto = false
            )
        )

        // Flag enabled, existing Drive auto user with no explicit choice -> GOOGLE_DRIVE preserved
        assertEquals(
            BackupProvider.GOOGLE_DRIVE,
            ChatBackupPreferencesManager.resolveActiveProviderForState(
                cloudBackupEnabled = true,
                explicitRaw = null,
                hasExistingDriveAuto = true
            )
        )

        // Explicit choice wins when flag is enabled
        assertEquals(
            BackupProvider.CLOUD_B2,
            ChatBackupPreferencesManager.resolveActiveProviderForState(
                cloudBackupEnabled = true,
                explicitRaw = "cloud_b2",
                hasExistingDriveAuto = true
            )
        )
        assertEquals(
            BackupProvider.GOOGLE_DRIVE,
            ChatBackupPreferencesManager.resolveActiveProviderForState(
                cloudBackupEnabled = true,
                explicitRaw = "google_drive",
                hasExistingDriveAuto = false
            )
        )

        val watermarks = mapOf(
            "dm_42" to ChatBackupWatermark(1700000000000L, listOf("m1", "m2"), 1700000005000L),
            "grp_9" to ChatBackupWatermark(1700000100000L, listOf("gm8"), 0L)
        )
        val json = ChatBackupPreferencesManager.serializeWatermarksJson(watermarks)
        val restored = ChatBackupPreferencesManager.parseWatermarksJson(json)
        assertEquals(2, restored.size)
        assertEquals(listOf("m1", "m2"), restored["dm_42"]?.lastIdsAtTimestamp)
        assertEquals(1700000005000L, restored["dm_42"]?.lastReactionTimestamp)
        assertEquals(1700000100000L, restored["grp_9"]?.lastMessageTimestamp)

        assertEquals(BackupProvider.CLOUD_B2, BackupProvider.fromId("CLOUD_B2"))
        assertEquals(BackupProvider.GOOGLE_DRIVE, BackupProvider.fromId("google_drive"))
        assertNull(BackupProvider.fromId("unknown"))
    }

    @Test
    fun backupPasswordStrength_enforcesFourCharMinimum() {
        val tooShort = calculatePasswordStrength("abc")
        assertEquals("Too short (min 4 chars)", tooShort.first)
        assertEquals(Color(0xFFDC2626), tooShort.second)

        val fourUpper = calculatePasswordStrength("RRRR")
        assertEquals("Weak", fourUpper.first)

        val fourMixed = calculatePasswordStrength("R3!a")
        assertEquals("Fair", fourMixed.first)

        val strong = calculatePasswordStrength("StrongPass!2026")
        assertEquals("Strong", strong.first)
    }

    @Test
    fun mapCloudBackupInitError_distinguishesAuthServerPasswordAndNetwork() {
        assertEquals(
            "Session expired. Please sign in again.",
            mapCloudBackupInitError(CloudBackupError.Unauthenticated())
        )
        assertEquals(
            "Cloud Backup storage is not configured on the server yet.",
            mapCloudBackupInitError(CloudBackupError.ServiceUnavailable(CloudBackupError.CODE_B2_NOT_CONFIGURED, 503))
        )
        assertEquals(
            "Cloud Backup server is temporarily unavailable. Please try again.",
            mapCloudBackupInitError(CloudBackupError.ServiceUnavailable(CloudBackupError.CODE_BACKUP_SERVICE_ERROR, 502))
        )
        assertEquals(
            "Cloud Backup is currently unavailable.",
            mapCloudBackupInitError(CloudBackupError.BackupDisabled())
        )
        assertEquals(
            "Too many requests. Please wait a moment and try again.",
            mapCloudBackupInitError(CloudBackupError.RateLimited())
        )
        assertEquals(
            "Your cloud storage is full.",
            mapCloudBackupInitError(CloudBackupError.QuotaExceeded())
        )
        assertEquals(
            "Invalid backup request (invalid_category). Please try again.",
            mapCloudBackupInitError(CloudBackupError.InvalidRequest("invalid_category", 400))
        )
        assertEquals(
            "This backup belongs to another FunkyTalk account.",
            mapCloudBackupInitError(IllegalArgumentException("This backup belongs to another FunkyTalk account"))
        )
        assertEquals(
            "Wrong password",
            mapCloudBackupInitError(javax.crypto.AEADBadTagException("bad tag"))
        )
        assertEquals(
            "Network error while contacting Cloud Backup. Please check your connection and try again.",
            mapCloudBackupInitError(CloudBackupError.NetworkError(java.net.SocketTimeoutException("timeout")))
        )
        assertEquals(
            "Could not initialize Cloud Backup (HTTP 500). Please try again.",
            mapCloudBackupInitError(CloudBackupError.Unknown(500))
        )
        assertEquals(
            "Could not initialize backup. Please try again.",
            mapCloudBackupInitError(RuntimeException("unexpected secret_token_123"))
        )
        assertEquals(
            "Download failed (403)",
            mapCloudBackupInitError(CloudBackupError.DownloadFailed(403, "ExpiredToken", "Download failed (403)"))
        )
        assertEquals(
            "Backup format not supported",
            mapCloudBackupInitError(CloudBackupError.UnsupportedFormat())
        )
    }

    @Test
    fun freshInstall_passwordOnly_roundTripDecryptsManifestAndChunkAcrossUidVariants() = runBlocking {
        val firebaseUid = "fb_uid_legacy_123"
        val supabaseUuid = "supa_uuid_999"
        val password = "MyBackupPassword#2026"

        // 1. Old phone creates masterKey, encrypts a gzipped NDJSON chunk, and wraps manifest.enc LAST
        val originalMasterKey = BackupCrypto.generateMasterKey()
        val headerJson = BackupCrypto.wrapMasterKey(originalMasterKey, password, firebaseUid).toJson()
        val chunkFileName = "2026-12-04_1.enc"
        val ndjsonSample = """
            {"type":"dm_conv","id":"dm_1","other_id":"u2","other_name":"Aria","last_msg":"Hello from cloud","last_ts":1764800000000}
            {"type":"dm_msg","id":"m_1","conv_id":"dm_1","sender_id":"u2","recipient_id":"$firebaseUid","text":"Hello from cloud","msg_type":"text","ts":1764800000000,"outgoing":false}
        """.trimIndent()

        val chunkGzip = java.io.ByteArrayOutputStream().apply {
            java.util.zip.GZIPOutputStream(this).use { gz ->
                gz.write(ndjsonSample.toByteArray(Charsets.UTF_8))
            }
        }.toByteArray()
        val encryptedChunkBytes = BackupCrypto.encryptChunk(chunkGzip, chunkFileName, originalMasterKey)

        val manifest = CloudBackupManifest(
            version = 2,
            updatedAt = 1764800001000L,
            chatChunks = listOf(
                CloudChatChunkEntry(
                    objectKey = "backups/$firebaseUid/chats/dm_1/$chunkFileName",
                    chatId = "dm_1",
                    sanitizedChatId = "dm_1",
                    fileName = chunkFileName,
                    dateTag = "2026-12-04",
                    sequence = 1,
                    sha256 = "sha_dummy",
                    sizeBytes = encryptedChunkBytes.size.toLong(),
                    minTs = 1764800000000L,
                    maxTs = 1764800000000L,
                    messageCount = 1
                )
            ),
            mediaMap = emptyMap(),
            headerJson = headerJson
        )
        val encryptedManifestBytes = BackupCrypto.encryptChunk(
            manifest.toJson().toByteArray(Charsets.UTF_8),
            "manifest.enc",
            originalMasterKey
        )
        val wireManifestBytes = CloudManifestEnvelope.pack(headerJson, encryptedManifestBytes)

        // 2. Fresh phone (zero local keys/vault state, Supabase UUID active alongside Firebase UID) restores from bytes + password alone
        val unpacked = CloudManifestEnvelope.unpack(wireManifestBytes)
        val restoredHeaderJson = requireNotNull(unpacked.headerJson)
        val restoredMasterKey = BackupCrypto.unwrapMasterKeyForAnyUid(
            restoredHeaderJson,
            password,
            listOf(supabaseUuid, firebaseUid)
        )
        assertArrayEquals(originalMasterKey, restoredMasterKey)

        val restoredManifestJson = String(
            BackupCrypto.decryptChunk(unpacked.encryptedManifestBytes, "manifest.enc", restoredMasterKey),
            Charsets.UTF_8
        )
        val restoredManifest = CloudBackupManifest.fromJson(restoredManifestJson)
        assertEquals(1, restoredManifest.chatChunks.size)

        val chunkEntry = restoredManifest.chatChunks.first()
        val decryptedChunkGz = BackupCrypto.decryptChunk(encryptedChunkBytes, chunkEntry.fileName, restoredMasterKey)
        val restoredNdjson = java.util.zip.GZIPInputStream(decryptedChunkGz.inputStream())
            .bufferedReader(Charsets.UTF_8)
            .readText()
        assertTrue(restoredNdjson.contains("Hello from cloud"))
        assertTrue(restoredNdjson.contains("\"id\":\"m_1\""))

        // 3. Different account UID must still fail cleanly
        try {
            BackupCrypto.unwrapMasterKeyForAnyUid(restoredHeaderJson, password, listOf("other_user_uid"))
            fail("Different user UID must be rejected")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("another FunkyTalk account", ignoreCase = true) == true)
        }
    }

    @Test
    fun b2XmlParser_and_envelopeVersionValidation_workCleanly() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Error><Code>ExpiredToken</Code><Message>The provided token has expired.</Message></Error>
        """.trimIndent()
        assertEquals("ExpiredToken", CloudBackupApi.parseB2XmlErrorCode(xml))
        assertNull(CloudBackupApi.parseB2XmlErrorCode("plain text error"))

        try {
            CloudManifestEnvelope.unpack("""{"format":99,"header":{},"manifest_enc":"YQ=="}""".toByteArray())
            fail("Unsupported envelope format must throw UnsupportedFormat")
        } catch (_: CloudBackupError.UnsupportedFormat) {
            // Expected
        }
    }
}
