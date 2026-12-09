package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.crypto.E2EEMediaManager
import com.example.db.DmMediaDownloadState
import com.example.db.EncryptedChatDatabase
import com.example.db.LocalDmMessage
import com.example.db.LocalMessageStatus
import com.example.media.CdnDownloadOutcome
import com.example.media.DeliveredAckResult
import com.example.media.PresignResult
import com.example.media.R2ChatMediaService
import com.example.media.R2UploadOutcome
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.AEADBadTagException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatR2MediaStage3Test {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ActiveUserManager.clear()
        AppFlagsRepository.init(context)
        AppFlagsRepository.clearDebugOverrides()
        SupabaseSessionManager.clearSession(context)
    }

    @After
    fun tearDown() {
        AppFlagsRepository.clearDebugOverrides()
        ActiveUserManager.clear()
        SupabaseSessionManager.clearSession(context)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun appFlags_chatR2MediaEnabled_defaultsFalseAndParsesSafely() {
        val defaultFlags = AppFlags()
        assertFalse(defaultFlags.chatR2MediaEnabled)

        val enabled = AppFlagsRepository.parseFlagsJson("""{"chat_r2_media_enabled": true}""")
        assertNotNull(enabled)
        assertTrue(enabled!!.chatR2MediaEnabled)

        val disabled = AppFlagsRepository.parseFlagsJson("""{"chat_r2_media_enabled": false}""")
        assertNotNull(disabled)
        assertFalse(disabled!!.chatR2MediaEnabled)

        val missing = AppFlagsRepository.parseFlagsJson("""{"chat_ably_enabled": true}""")
        assertNotNull(missing)
        assertFalse(missing!!.chatR2MediaEnabled)

        val wrongType = AppFlagsRepository.parseFlagsJson("""{"chat_r2_media_enabled": "yes"}""")
        assertNotNull(wrongType)
        assertFalse(wrongType!!.chatR2MediaEnabled)

        AppFlagsRepository.setDebugChatR2MediaOverride(true)
        assertTrue(AppFlagsRepository.flags.value.chatR2MediaEnabled)
        AppFlagsRepository.setDebugChatR2MediaOverride(false)
        assertFalse(AppFlagsRepository.flags.value.chatR2MediaEnabled)
    }

    @Test
    fun encrypt_sha256_tamperDetection_and_descriptorContract() {
        val rawPlaintext = ByteArray(4096) { ((it * 31) and 0xFF).toByte() }
        val encrypted = E2EEMediaManager.encryptMediaPayload(rawPlaintext)

        assertEquals(32, encrypted.keyBytes.size)
        assertEquals(12, encrypted.nonceBytes.size)
        // AES-GCM appends 16-byte authentication tag
        assertEquals(rawPlaintext.size + 16, encrypted.ciphertextBytes.size)

        val sha256Hex = R2ChatMediaService.sha256Hex(encrypted.ciphertextBytes)
        assertEquals(64, sha256Hex.length)
        assertTrue(R2ChatMediaService.verifyCiphertextSha256(encrypted.ciphertextBytes, sha256Hex))

        // Flip 1 byte -> SHA-256 verification fails cleanly without crash, and AES-GCM rejects it too
        val tampered = encrypted.ciphertextBytes.copyOf()
        tampered[tampered.size / 2] = (tampered[tampered.size / 2].toInt() xor 0x01).toByte()
        assertFalse(R2ChatMediaService.verifyCiphertextSha256(tampered, sha256Hex))

        var threwAead = false
        try {
            E2EEMediaManager.decryptMediaPayload(tampered, encrypted.keyBytes, encrypted.nonceBytes)
        } catch (_: AEADBadTagException) {
            threwAead = true
        }
        assertTrue(threwAead)

        val decrypted = E2EEMediaManager.decryptMediaPayload(
            encrypted.ciphertextBytes,
            encrypted.keyBytes,
            encrypted.nonceBytes
        )
        assertArrayEquals(rawPlaintext, decrypted)

        val keyB64 = Base64.encodeToString(encrypted.keyBytes, Base64.NO_WRAP)
        val ivB64 = Base64.encodeToString(encrypted.nonceBytes, Base64.NO_WRAP)
        val thumbB64 = Base64.encodeToString(ByteArray(512) { 1 }, Base64.NO_WRAP)
        val descriptorStr = R2ChatMediaService.buildR2MediaDescriptorJson(
            cdnUrl = "https://media.funkytalk.example/obj_123",
            objectKey = "dm/u1/obj_123",
            keyBase64 = keyB64,
            ivBase64 = ivB64,
            ciphertextSize = encrypted.ciphertextBytes.size,
            sha256Hex = sha256Hex,
            mimeType = "video/mp4",
            messageType = "video",
            width = 1280,
            height = 720,
            durationSeconds = 9,
            thumbnailBase64 = thumbB64,
            caption = "sunset clip"
        )
        val json = JSONObject(descriptorStr)
        assertEquals("media", json.getString("kind"))
        assertEquals("https://media.funkytalk.example/obj_123", json.getString("url"))
        assertEquals("dm/u1/obj_123", json.getString("object_key"))
        assertEquals(keyB64, json.getString("key"))
        assertEquals(ivB64, json.getString("iv"))
        assertEquals(encrypted.ciphertextBytes.size, json.getInt("size"))
        assertEquals(sha256Hex, json.getString("sha256"))
        assertEquals("video/mp4", json.getString("mime"))
        assertEquals(1280, json.getInt("width"))
        assertEquals(720, json.getInt("height"))
        assertEquals(9, json.getInt("duration"))
        assertEquals(thumbB64, json.getString("thumbnail"))
        assertEquals("sunset clip", json.getString("caption"))
    }

    @Test
    fun parsePresignResponse_handlesSuccess503Fallback429RateLimitAnd403NotAllowed() {
        val ok = R2ChatMediaService.parsePresignResponse(
            200,
            """{"ok":true,"object_key":"k1","put_url":"https://r2.example/put","put_headers":{"Content-Length":"1024"},"cdn_url":"https://media.example/k1","expires_in":600}"""
        )
        assertTrue(ok is PresignResult.Success)
        ok as PresignResult.Success
        assertEquals("k1", ok.objectKey)
        assertEquals("https://r2.example/put", ok.putUrl)
        assertEquals("1024", ok.putHeaders["Content-Length"])
        assertEquals("https://media.example/k1", ok.cdnUrl)

        assertTrue(
            R2ChatMediaService.parsePresignResponse(503, """{"error":"r2_not_configured"}""")
                is PresignResult.FallbackLegacy
        )
        val rateLimited = R2ChatMediaService.parsePresignResponse(429, """{"error":"rate_limited"}""")
        assertTrue(rateLimited is PresignResult.RateLimited)
        assertEquals(R2ChatMediaService.MSG_RATE_LIMITED, (rateLimited as PresignResult.RateLimited).userMessage)

        val quotaExceeded = R2ChatMediaService.parsePresignResponse(429, """{"error":"quota_exceeded"}""")
        assertTrue(quotaExceeded is PresignResult.RateLimited)

        val notAllowed = R2ChatMediaService.parsePresignResponse(403, """{"error":"not_allowed"}""")
        assertTrue(notAllowed is PresignResult.NotAllowed)
        assertEquals(R2ChatMediaService.MSG_NOT_ALLOWED, (notAllowed as PresignResult.NotAllowed).userMessage)
    }

    @Test
    fun roomMigration_12_to_13_preservesRowsAndTracksDeliveredAckPending() {
        runBlocking {
            val dbName = "test_mig_12_13_${System.nanoTime()}.db"
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            sqlite.use { raw ->
                raw.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `dm_conversations` (
                        `id` TEXT NOT NULL, `otherUserId` TEXT NOT NULL, `otherUserName` TEXT NOT NULL,
                        `otherUserAvatar` TEXT, `otherUserFlag` TEXT, `lastMessageText` TEXT NOT NULL,
                        `lastMessageType` TEXT NOT NULL, `lastMessageTime` INTEGER NOT NULL,
                        `unreadCount` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                raw.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_dm_conversations_otherUserId` ON `dm_conversations` (`otherUserId`)")
                raw.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `dm_messages` (
                        `id` TEXT NOT NULL, `conversationId` TEXT NOT NULL, `senderId` TEXT NOT NULL,
                        `recipientId` TEXT NOT NULL, `text` TEXT NOT NULL, `messageType` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL, `isOutgoing` INTEGER NOT NULL, `replyToText` TEXT,
                        `replyToSender` TEXT, `clientId` TEXT, `status` TEXT NOT NULL, `failReason` TEXT,
                        `retryCount` INTEGER NOT NULL, `nextRetryAt` INTEGER NOT NULL, `localMediaPath` TEXT,
                        `mediaMimeType` TEXT, `mediaDurationSec` INTEGER, `mediaCaption` TEXT,
                        `storagePath` TEXT, `mediaKey` TEXT, `mediaNonce` TEXT, `mediaDownloadState` TEXT,
                        `mediaFailReason` TEXT, PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_dm_messages_conversationId` ON `dm_messages` (`conversationId`)")
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_dm_messages_timestamp` ON `dm_messages` (`timestamp`)")
                raw.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_dm_messages_clientId` ON `dm_messages` (`clientId`)")
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_dm_messages_status` ON `dm_messages` (`status`)")
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_dm_messages_mediaDownloadState` ON `dm_messages` (`mediaDownloadState`)")
                raw.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `dm_message_reactions` (
                        `conversation_id` TEXT NOT NULL, `target_message_id` TEXT NOT NULL, `sender_id` TEXT NOT NULL,
                        `emoji` TEXT NOT NULL, `ts` INTEGER NOT NULL, PRIMARY KEY(`target_message_id`, `sender_id`)
                    )
                    """.trimIndent()
                )
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_dm_message_reactions_conversation_id` ON `dm_message_reactions` (`conversation_id`)")
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_dm_message_reactions_target_message_id` ON `dm_message_reactions` (`target_message_id`)")
                raw.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `group_conversations` (
                        `id` TEXT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `avatarUrl` TEXT NOT NULL,
                        `createdBy` TEXT NOT NULL, `isCreator` INTEGER NOT NULL, `myRole` TEXT NOT NULL, `myStatus` TEXT NOT NULL,
                        `memberCount` INTEGER NOT NULL, `pendingRequestsCount` INTEGER NOT NULL, `mutedUntil` INTEGER,
                        `notifyLevel` TEXT NOT NULL, `mediaAutoDownload` INTEGER NOT NULL, `whoCanSend` TEXT NOT NULL,
                        `whoCanEditInfo` TEXT NOT NULL, `whoCanAddMembers` TEXT NOT NULL, `approveNewMembers` INTEGER NOT NULL,
                        `showJoinNotifications` INTEGER NOT NULL, `disappearingSeconds` INTEGER NOT NULL, `memberListVisibility` TEXT NOT NULL,
                        `lastMessageText` TEXT NOT NULL, `lastMessageType` TEXT NOT NULL, `lastMessageSenderName` TEXT NOT NULL,
                        `lastMessageTime` INTEGER NOT NULL, `unreadCount` INTEGER NOT NULL, `hasUnreadMention` INTEGER NOT NULL,
                        `invitedByName` TEXT, `isArchived` INTEGER NOT NULL, `tombstoneReason` TEXT, `tombstoneDeletedByName` TEXT,
                        `lastSyncedEventAt` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                raw.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `group_messages` (
                        `id` TEXT NOT NULL, `groupId` TEXT NOT NULL, `senderId` TEXT NOT NULL, `senderName` TEXT NOT NULL,
                        `senderAvatar` TEXT, `text` TEXT NOT NULL, `messageType` TEXT NOT NULL, `eventType` TEXT, `storagePath` TEXT,
                        `localMediaPath` TEXT, `mediaKey` TEXT, `mediaNonce` TEXT, `mimeType` TEXT, `timestamp` INTEGER NOT NULL,
                        `expiresAt` INTEGER, `isOutgoing` INTEGER NOT NULL, `mentionsJson` TEXT NOT NULL, `isMentioned` INTEGER NOT NULL,
                        `replyToMessageId` TEXT, `replyToSenderId` TEXT, `replyToSenderName` TEXT, `replyToPreview` TEXT,
                        `clientId` TEXT, `status` TEXT NOT NULL, `failReason` TEXT, `retryCount` INTEGER NOT NULL, `nextRetryAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_group_messages_groupId` ON `group_messages` (`groupId`)")
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_group_messages_timestamp` ON `group_messages` (`timestamp`)")
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_group_messages_expiresAt` ON `group_messages` (`expiresAt`)")
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_group_messages_clientId` ON `group_messages` (`clientId`)")
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_group_messages_status` ON `group_messages` (`status`)")
                raw.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `message_reactions` (
                        `group_id` TEXT NOT NULL, `target_message_id` TEXT NOT NULL, `sender_id` TEXT NOT NULL,
                        `emoji` TEXT NOT NULL, `ts` INTEGER NOT NULL, PRIMARY KEY(`target_message_id`, `sender_id`)
                    )
                    """.trimIndent()
                )
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_message_reactions_target_message_id` ON `message_reactions` (`target_message_id`)")
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_message_reactions_group_id` ON `message_reactions` (`group_id`)")
                raw.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `message_translations` (
                        `message_id` TEXT NOT NULL, `translated_text` TEXT NOT NULL, `target_language` TEXT NOT NULL,
                        `provider` TEXT NOT NULL, `created_at` INTEGER NOT NULL, PRIMARY KEY(`message_id`)
                    )
                    """.trimIndent()
                )
                raw.execSQL("CREATE INDEX IF NOT EXISTS `index_message_translations_message_id` ON `message_translations` (`message_id`)")
                raw.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `inbox_failures` (
                        `messageId` TEXT NOT NULL, `type` TEXT NOT NULL, `reason` TEXT NOT NULL, `timestamp` INTEGER NOT NULL,
                        PRIMARY KEY(`messageId`)
                    )
                    """.trimIndent()
                )
                raw.execSQL(
                    """
                    INSERT INTO dm_messages (id, conversationId, senderId, recipientId, text, messageType, timestamp, isOutgoing, clientId, status, retryCount, nextRetryAt)
                    VALUES ('legacy_1', 'conv_1', 'u1', 'u2', '[img]file:///old.jpg', 'image', 100, 0, 'legacy_1', 'SENT', 0, 0)
                    """.trimIndent()
                )
                raw.version = 12
            }

            val db = Room.databaseBuilder(context, EncryptedChatDatabase::class.java, dbName)
                .addMigrations(EncryptedChatDatabase.MIGRATION_12_13)
                .allowMainThreadQueries()
                .build()

            try {
                val dao = db.messageDao()
                val legacy = dao.getMessage("legacy_1")
                assertNotNull(legacy)
                assertFalse(legacy!!.mediaDeliveredAckPending)

                dao.insertMessage(
                    LocalDmMessage(
                        id = "r2_msg_1",
                        conversationId = "conv_1",
                        senderId = "u_peer",
                        recipientId = "u_me",
                        text = "[img]downloading...",
                        messageType = "image",
                        timestamp = 200L,
                        isOutgoing = false,
                        clientId = "r2_msg_1",
                        status = LocalMessageStatus.SENT,
                        storagePath = "https://media.example/obj_1",
                        mediaKey = "k",
                        mediaNonce = "iv",
                        mediaDownloadState = DmMediaDownloadState.PENDING,
                        mediaSha256 = "a".repeat(64),
                        mediaObjectKey = "obj_1",
                        mediaWidth = 800,
                        mediaHeight = 600,
                        mediaThumbnail = "thumb_b64",
                        mediaDeliveredAckPending = false
                    )
                )

                // Pending delivered ack should NOT include undownloaded messages
                assertTrue(dao.getPendingDeliveredAckMedia().isEmpty())

                // Once saved locally, markMediaDownloadReady marks mediaDeliveredAckPending = true
                dao.markMediaDownloadReady(
                    id = "r2_msg_1",
                    text = "[img]file:///saved.jpg",
                    localMediaPath = "/saved.jpg",
                    mediaMimeType = "image/jpeg",
                    deliveredAckPending = true
                )
                val pendingAcks = dao.getPendingDeliveredAckMedia()
                assertEquals(1, pendingAcks.size)
                assertEquals("obj_1", pendingAcks.first().mediaObjectKey)

                dao.markMediaDeliveredAcked("r2_msg_1")
                assertTrue(dao.getPendingDeliveredAckMedia().isEmpty())
            } finally {
                db.close()
                context.deleteDatabase(dbName)
            }
        }
    }

    @Test
    fun httpEndToEnd_presignKnownLengthPut_cdnDownload_403ExpiryRetry_and_deliveredAck() {
        runBlocking {
            val testUid = "33333333-3333-4333-8333-333333333333"
            val jwtHeader = Base64.encodeToString(
                """{"alg":"HS256","typ":"JWT"}""".toByteArray(Charsets.UTF_8),
                Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
            )
            val expSec = (System.currentTimeMillis() / 1000L) + 3600L
            val jwtPayload = Base64.encodeToString(
                """{"sub":"$testUid","exp":$expSec}""".toByteArray(Charsets.UTF_8),
                Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
            )
            SupabaseSessionManager.setSession(context, "$jwtHeader.$jwtPayload.sig", userId = testUid)

            val presignCalls = AtomicInteger(0)
            val putCalls = AtomicInteger(0)
            val deliveredCalls = AtomicInteger(0)
            var putContentLengthHeader: String? = null
            var putTransferEncoding: String? = null
            var storedCiphertext: ByteArray? = null
            var simulateFirstPutExpired = false

            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            val basePort = server.address.port
            val endpointUrl = "http://127.0.0.1:$basePort/chat-media"
            val r2PutUrl1 = "http://127.0.0.1:$basePort/r2-put/1"
            val r2PutUrl2 = "http://127.0.0.1:$basePort/r2-put/2"
            val cdnUrl = "http://127.0.0.1:$basePort/cdn/obj_test"

            server.createContext("/chat-media") { ex ->
                val reqBody = ex.requestBody.readBytes().toString(Charsets.UTF_8)
                val reqJson = JSONObject(reqBody)
                val action = reqJson.optString("action")
                val respJson = when (action) {
                    "presign" -> {
                        val callNum = presignCalls.incrementAndGet()
                        val putUrl = if (callNum == 1) r2PutUrl1 else r2PutUrl2
                        val size = reqJson.getInt("size")
                        """{"ok":true,"object_key":"dm/$testUid/obj_test","put_url":"$putUrl","put_headers":{"Content-Length":"$size"},"cdn_url":"$cdnUrl","expires_in":600}"""
                    }
                    "delivered" -> {
                        deliveredCalls.incrementAndGet()
                        assertEquals("dm/$testUid/obj_test", reqJson.getString("object_key"))
                        """{"ok":true,"status":"marked"}"""
                    }
                    else -> """{"error":"bad_action"}"""
                }
                val bytes = respJson.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }

            server.createContext("/r2-put/") { ex ->
                val count = putCalls.incrementAndGet()
                putContentLengthHeader = ex.requestHeaders.getFirst("Content-Length")
                putTransferEncoding = ex.requestHeaders.getFirst("Transfer-Encoding")
                val bodyBytes = ex.requestBody.readBytes()
                if (simulateFirstPutExpired && count == 1) {
                    val err = "<Error><Code>AccessDenied</Code><Message>Request has expired</Message></Error>".toByteArray()
                    ex.sendResponseHeaders(403, err.size.toLong())
                    ex.responseBody.use { it.write(err) }
                } else {
                    storedCiphertext = bodyBytes
                    ex.sendResponseHeaders(200, -1)
                    ex.responseBody.close()
                }
            }

            server.createContext("/cdn/") { ex ->
                val data = storedCiphertext ?: ByteArray(0)
                ex.sendResponseHeaders(200, data.size.toLong())
                ex.responseBody.use { it.write(data) }
            }

            server.start()
            try {
                val rawMedia = "fake-compressed-photo-payload".repeat(20).toByteArray(Charsets.UTF_8)
                val enc = E2EEMediaManager.encryptMediaPayload(rawMedia)
                val expectedSha = R2ChatMediaService.sha256Hex(enc.ciphertextBytes)

                // 1. Normal upload: verifies exact Content-Length == ciphertext size & no Transfer-Encoding: chunked
                val uploadRes = R2ChatMediaService.presignAndUpload(
                    context = context,
                    recipientId = "peer_uuid_1",
                    encryptedBytes = enc.ciphertextBytes,
                    chatMediaEndpointUrl = endpointUrl
                )
                assertTrue(uploadRes is R2UploadOutcome.Uploaded)
                uploadRes as R2UploadOutcome.Uploaded
                assertEquals("dm/$testUid/obj_test", uploadRes.objectKey)
                assertEquals(cdnUrl, uploadRes.cdnUrl)
                assertEquals(enc.ciphertextBytes.size.toString(), putContentLengthHeader)
                assertEquals(null, putTransferEncoding)
                assertArrayEquals(enc.ciphertextBytes, storedCiphertext)

                // 2. CDN download -> verify SHA-256 -> decrypt -> call delivered
                val dl = R2ChatMediaService.downloadCiphertextFromCdn(uploadRes.cdnUrl)
                assertTrue(dl is CdnDownloadOutcome.Success)
                val dlBytes = (dl as CdnDownloadOutcome.Success).bytes
                assertTrue(R2ChatMediaService.verifyCiphertextSha256(dlBytes, expectedSha))
                val dec = E2EEMediaManager.decryptMediaPayload(dlBytes, enc.keyBytes, enc.nonceBytes)
                assertArrayEquals(rawMedia, dec)

                val ack = R2ChatMediaService.markMediaDelivered(
                    context = context,
                    objectKey = uploadRes.objectKey,
                    chatMediaEndpointUrl = endpointUrl
                )
                assertEquals(DeliveredAckResult.ACKED, ack)
                assertEquals(1, deliveredCalls.get())

                // 3. Expired presigned link (403 "Request has expired") re-presigns and succeeds
                presignCalls.set(0)
                putCalls.set(0)
                simulateFirstPutExpired = true
                val retryRes = R2ChatMediaService.presignAndUpload(
                    context = context,
                    recipientId = "peer_uuid_1",
                    encryptedBytes = enc.ciphertextBytes,
                    chatMediaEndpointUrl = endpointUrl
                )
                assertTrue(retryRes is R2UploadOutcome.Uploaded)
                assertEquals(2, presignCalls.get())
                assertEquals(2, putCalls.get())
            } finally {
                server.stop(0)
            }
        }
    }
}
