package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.cloudbackup.BackupKeyManager
import com.example.cloudbackup.CloudBackupEngine
import com.example.cloudbackup.CloudBackupManifest
import com.example.cloudbackup.CloudManifestEnvelope
import com.example.crypto.BackupCrypto
import com.example.db.EncryptedChatDatabase
import com.example.db.LocalDmMessage
import com.example.db.LocalMessageStatus
import com.example.realtime.AblyManager
import com.example.repository.BlockRepository
import io.ably.lib.types.Message
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatAblyStage1AndRestoreTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ActiveUserManager.clear()
        ChatPreferencesManager.resetForLogout()
        AppFlagsRepository.init(context)
        AppFlagsRepository.clearDebugOverrides()
        BlockRepository.resetForLogout()
        AblyManager.resetTypingStateForTest()
    }

    @After
    fun tearDown() {
        AppFlagsRepository.clearDebugOverrides()
        BlockRepository.resetForLogout()
        ChatPreferencesManager.resetForLogout()
        ActiveUserManager.clear()
        SupabaseSessionManager.clearSession(context)
        AblyManager.resetTypingStateForTest()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun appFlags_chatAblyEnabled_defaultsFalseAndParsesSafely() {
        val defaultFlags = AppFlags()
        assertFalse(defaultFlags.chatAblyEnabled)

        val enabled = AppFlagsRepository.parseFlagsJson("""{"chat_ably_enabled": true}""")
        assertNotNull(enabled)
        assertTrue(enabled!!.chatAblyEnabled)

        val disabled = AppFlagsRepository.parseFlagsJson("""{"chat_ably_enabled": false}""")
        assertNotNull(disabled)
        assertFalse(disabled!!.chatAblyEnabled)

        val missing = AppFlagsRepository.parseFlagsJson("""{"cloud_backup_enabled": true}""")
        assertNotNull(missing)
        assertFalse(missing!!.chatAblyEnabled)

        val wrongType = AppFlagsRepository.parseFlagsJson("""{"chat_ably_enabled": "true"}""")
        assertNotNull(wrongType)
        assertFalse(wrongType!!.chatAblyEnabled)
    }

    @Test
    fun roomMigration_11_to_12_enforcesUniqueClientId_and_deliveryStateTransitions() {
        runBlocking {
        val dbName = "test_mig_11_12_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.use { raw ->
            raw.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `dm_conversations` (
                    `id` TEXT NOT NULL,
                    `otherUserId` TEXT NOT NULL,
                    `otherUserName` TEXT NOT NULL,
                    `otherUserAvatar` TEXT,
                    `otherUserFlag` TEXT,
                    `lastMessageText` TEXT NOT NULL,
                    `lastMessageType` TEXT NOT NULL,
                    `lastMessageTime` INTEGER NOT NULL,
                    `unreadCount` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            raw.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_dm_conversations_otherUserId` ON `dm_conversations` (`otherUserId`)")

            raw.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `dm_messages` (
                    `id` TEXT NOT NULL,
                    `conversationId` TEXT NOT NULL,
                    `senderId` TEXT NOT NULL,
                    `recipientId` TEXT NOT NULL,
                    `text` TEXT NOT NULL,
                    `messageType` TEXT NOT NULL,
                    `timestamp` INTEGER NOT NULL,
                    `isOutgoing` INTEGER NOT NULL,
                    `replyToText` TEXT,
                    `replyToSender` TEXT,
                    `clientId` TEXT,
                    `status` TEXT NOT NULL,
                    `failReason` TEXT,
                    `retryCount` INTEGER NOT NULL,
                    `nextRetryAt` INTEGER NOT NULL,
                    `localMediaPath` TEXT,
                    `mediaMimeType` TEXT,
                    `mediaDurationSec` INTEGER,
                    `mediaCaption` TEXT,
                    `storagePath` TEXT,
                    `mediaKey` TEXT,
                    `mediaNonce` TEXT,
                    `mediaDownloadState` TEXT,
                    `mediaFailReason` TEXT,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_dm_messages_conversationId` ON `dm_messages` (`conversationId`)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_dm_messages_timestamp` ON `dm_messages` (`timestamp`)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_dm_messages_clientId` ON `dm_messages` (`clientId`)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_dm_messages_status` ON `dm_messages` (`status`)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_dm_messages_mediaDownloadState` ON `dm_messages` (`mediaDownloadState`)")

            raw.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `dm_message_reactions` (
                    `conversation_id` TEXT NOT NULL,
                    `target_message_id` TEXT NOT NULL,
                    `sender_id` TEXT NOT NULL,
                    `emoji` TEXT NOT NULL,
                    `ts` INTEGER NOT NULL,
                    PRIMARY KEY(`target_message_id`, `sender_id`)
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

            // Seed duplicate clientIds AND multiple empty-string clientIds from v11
            raw.execSQL(
                """
                INSERT INTO dm_messages (id, conversationId, senderId, recipientId, text, messageType, timestamp, isOutgoing, clientId, status, retryCount, nextRetryAt)
                VALUES ('dup_a', 'conv_1', 'u1', 'u2', 'first copy', 'text', 100, 0, 'cid_shared', 'SENT', 0, 0)
                """.trimIndent()
            )
            raw.execSQL(
                """
                INSERT INTO dm_messages (id, conversationId, senderId, recipientId, text, messageType, timestamp, isOutgoing, clientId, status, retryCount, nextRetryAt)
                VALUES ('dup_b', 'conv_1', 'u1', 'u2', 'second copy', 'text', 200, 0, 'cid_shared', 'SENT', 0, 0)
                """.trimIndent()
            )
            raw.execSQL(
                """
                INSERT INTO dm_messages (id, conversationId, senderId, recipientId, text, messageType, timestamp, isOutgoing, clientId, status, retryCount, nextRetryAt)
                VALUES ('blank_1', 'conv_1', 'u1', 'u2', 'blank cid 1', 'text', 300, 1, '', 'SENDING', 0, 0)
                """.trimIndent()
            )
            raw.execSQL(
                """
                INSERT INTO dm_messages (id, conversationId, senderId, recipientId, text, messageType, timestamp, isOutgoing, clientId, status, retryCount, nextRetryAt)
                VALUES ('blank_2', 'conv_1', 'u1', 'u2', 'blank cid 2', 'text', 400, 1, '', 'SENT', 0, 0)
                """.trimIndent()
            )
            raw.version = 11
        }

        val db = Room.databaseBuilder(context, EncryptedChatDatabase::class.java, dbName)
            .addMigrations(
                EncryptedChatDatabase.MIGRATION_11_12,
                EncryptedChatDatabase.MIGRATION_12_13
            )
            .allowMainThreadQueries()
            .build()

        try {
            val dao = db.messageDao()
            val all = dao.getMessagesList("conv_1")
            // 1 deduplicated cid_shared row + 2 nullified blank rows
            assertEquals(3, all.size)
            assertTrue(dao.existsByIdOrClientId("cid_shared"))
            assertNull(dao.getMessage("blank_1")?.clientId)
            assertNull(dao.getMessage("blank_2")?.clientId)

            // UNIQUE index prevents inserting a duplicate clientId even under a different primary key ID
            val row1 = dao.insertMessageIgnoreReturningId(
                LocalDmMessage(
                    id = "ably_id_1",
                    conversationId = "conv_1",
                    senderId = "u_peer",
                    recipientId = "u_me",
                    text = "hello once",
                    timestamp = 500L,
                    isOutgoing = false,
                    clientId = "cid_unique_1",
                    status = LocalMessageStatus.SENT
                )
            )
            assertTrue(row1 > 0L)

            val row2 = dao.insertMessageIgnoreReturningId(
                LocalDmMessage(
                    id = "mailbox_different_pk",
                    conversationId = "conv_1",
                    senderId = "u_peer",
                    recipientId = "u_me",
                    text = "hello duplicate",
                    timestamp = 501L,
                    isOutgoing = false,
                    clientId = "cid_unique_1",
                    status = LocalMessageStatus.SENT
                )
            )
            assertEquals(-1L, row2)

            // Outgoing status progression: SENDING -> SENT -> DELIVERED (and markSentIfPending does not downgrade)
            val outMsg = LocalDmMessage(
                id = "out_1",
                conversationId = "conv_1",
                senderId = "u_me",
                recipientId = "u_peer",
                text = "ping",
                timestamp = 600L,
                isOutgoing = true,
                clientId = "out_1",
                status = LocalMessageStatus.SENDING
            )
            dao.insertMessage(outMsg)
            dao.markSentIfPending("out_1")
            assertEquals(LocalMessageStatus.SENT, dao.getMessage("out_1")?.status)

            val updatedCount = dao.markDelivered("out_1")
            assertEquals(1, updatedCount)
            assertEquals(LocalMessageStatus.DELIVERED, dao.getMessage("out_1")?.status)

            dao.markSentIfPending("out_1")
            assertEquals(LocalMessageStatus.DELIVERED, dao.getMessage("out_1")?.status)
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
        }
    }

    @Test
    fun ablyManager_parsesTokenAndPayloads_enforcesFlagAndSenderAndBlocks_andDebouncesTyping() {
        runBlocking {
        // Token JSON parsing
        assertEquals("jwt.abc.123", AblyManager.parseAblyTokenFromJson("""{"token":"  jwt.abc.123  "}"""))
        assertNull(AblyManager.parseAblyTokenFromJson("""{"token":""}"""))
        assertNull(AblyManager.parseAblyTokenFromJson("not-json"))

        // Payload parsing across String / ByteArray / Map
        val msgJson = AblyManager.buildMsgPayloadJson(cid = "c1", ct = "cipher", n = "", t = "text")
        assertEquals("c1", AblyManager.parseAblyPayloadJson(msgJson)?.optString("cid"))
        assertEquals("c1", AblyManager.parseAblyPayloadJson(msgJson.toByteArray(StandardCharsets.UTF_8))?.optString("cid"))
        assertEquals(
            "c2",
            AblyManager.parseAblyPayloadJson(mapOf("cid" to "c2", "ct" to "x", "n" to "", "t" to "reaction"))?.optString("cid")
        )

        // When flag is false, AblyManager ignores incoming messages and does not emit typing
        AppFlagsRepository.setDebugChatAblyOverride(false)
        var receivedCount = 0
        var ackCount = 0
        var readCount = 0
        var lastSenderSeen: String? = null
        AblyManager.registerIncomingHandler(object : AblyManager.IncomingMessageHandler {
            override suspend fun onAblyMessageReceived(
                context: Context,
                senderId: String,
                cid: String,
                ciphertext: String,
                nonce: String,
                messageType: String,
                timestampMs: Long
            ) {
                receivedCount++
                lastSenderSeen = senderId
            }

            override suspend fun onAblyAckReceived(cid: String, senderId: String) {
                ackCount++
            }

            override suspend fun onAblyReadReceived(
                senderId: String,
                upToCid: String,
                cids: List<String>
            ) {
                readCount++
            }
        })

        // Enable flag & inject test appContext via init
        AblyManager.init(context)
        val spoofedMsg = Message("msg", """{"cid":"m1","ct":"enc_payload","n":"","t":"text","sender":"evil_spoof"}""").apply {
            clientId = "real_sender_uuid"
            timestamp = 123456L
        }
        AblyManager.handleIncomingChannelMessage(spoofedMsg)
        delay(50L)
        assertEquals(0, receivedCount)
        assertFalse(AblyManager.sendTyping(context, "peer_1", nowMs = 10_000L))

        // Flip flag true -> incoming uses authoritative message.clientId, not payload spoof
        AppFlagsRepository.setDebugChatAblyOverride(true)
        AblyManager.handleIncomingChannelMessage(spoofedMsg)
        delay(100L)
        assertEquals(1, receivedCount)
        assertEquals("real_sender_uuid", lastSenderSeen)

        // Locally blocked sender is dropped silently
        val testUid = "22222222-2222-4222-8222-222222222222"
        ActiveUserManager.setActiveUid(testUid)
        ChatPreferencesManager.init(context)
        ChatPreferencesManager.blockUser(context, "real_sender_uuid")
        BlockRepository.resetForLogout()
        BlockRepository.init(context)
        assertTrue(BlockRepository.isBlockedLocally("real_sender_uuid"))

        AblyManager.handleIncomingChannelMessage(spoofedMsg)
        delay(80L)
        assertEquals(1, receivedCount)

        // Typing debounce (2.5s window)
        assertTrue(AblyManager.shouldEmitTyping("peer_debounce", nowMs = 1_000L, debounceMs = 2_500L))
        assertFalse(AblyManager.shouldEmitTyping("peer_debounce", nowMs = 2_000L, debounceMs = 2_500L))
        assertFalse(AblyManager.shouldEmitTyping("peer_debounce", nowMs = 3_499L, debounceMs = 2_500L))
        assertTrue(AblyManager.shouldEmitTyping("peer_debounce", nowMs = 3_500L, debounceMs = 2_500L))

        // Receiver typing indicator auto-expires after TTL
        AblyManager.onIncomingTyping("typing_peer", ttlMs = 120L)
        assertTrue(AblyManager.typingPeers.value.containsKey("typing_peer"))
        delay(220L)
        assertFalse(AblyManager.typingPeers.value.containsKey("typing_peer"))

        // Ack callback triggers handler
        val ackMsg = Message("ack", """{"cid":"m1"}""").apply {
            clientId = "unblocked_peer"
        }
        AblyManager.handleIncomingChannelMessage(ackMsg)
        delay(80L)
        assertEquals(1, ackCount)

        // Read callback triggers handler
        val readMsg = Message("read", """{"upToCid":"m1","cids":["m1"]}""").apply {
            clientId = "unblocked_peer"
            timestamp = 999999L
        }
        AblyManager.handleIncomingChannelMessage(readMsg)
        delay(80L)
        assertEquals(1, readCount)

        // Cleanup prefs
        ChatPreferencesManager.unblockUser(context, "real_sender_uuid")
        }
    }

    @Test
    fun cloudRestoreFixes_keyCheckPrefix_candidateUids_and_zeroPinEnvelopeRoundTrip() {
        assertEquals("none", BackupKeyManager.keyCheckPrefix(null))
        assertEquals("none", BackupKeyManager.keyCheckPrefix("   "))
        assertEquals("abcd", BackupKeyManager.keyCheckPrefix("  abcdef==\n "))

        val testUid = "11111111-1111-4111-8111-111111111111"
        SupabaseSessionManager.setSession(context, "tok", userId = testUid)
        val uids = CloudBackupEngine.resolveCandidateUids(context)
        assertTrue(uids.contains(testUid))

        val backupKey = ByteArray(32) { (it + 9).toByte() }
        val manifest = CloudBackupManifest(
            version = 2,
            updatedAt = 1765000000000L,
            chatChunks = emptyList(),
            mediaMap = emptyMap(),
            keyScheme = CloudBackupEngine.KEY_SCHEME_BACKUP_KEY_V1
        )
        val encrypted = BackupCrypto.encryptChunk(
            manifest.toJson().toByteArray(Charsets.UTF_8),
            "manifest.enc",
            backupKey
        )
        val packed = CloudManifestEnvelope.pack(
            headerJson = null,
            encryptedManifestBytes = encrypted,
            keyScheme = CloudBackupEngine.KEY_SCHEME_BACKUP_KEY_V1,
            uid = testUid
        )
        val unpacked = CloudManifestEnvelope.unpack(packed)
        assertEquals(CloudBackupEngine.KEY_SCHEME_BACKUP_KEY_V1, unpacked.keyScheme)
        val decryptedJson = String(
            BackupCrypto.decryptChunk(unpacked.encryptedManifestBytes, "manifest.enc", backupKey),
            Charsets.UTF_8
        )
        val parsed = CloudBackupManifest.fromJson(decryptedJson)
        assertEquals(CloudBackupEngine.KEY_SCHEME_BACKUP_KEY_V1, parsed.keyScheme)
        SupabaseSessionManager.clearSession(context)
    }
}
