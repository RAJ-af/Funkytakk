package com.example.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.sqlcipher.database.SQLiteDatabase
import net.sqlcipher.database.SupportFactory

@Database(
    entities = [
        LocalDmConversation::class,
        LocalDmMessage::class,
        LocalDmMessageReaction::class,
        LocalGroupConversation::class,
        LocalGroupMessage::class,
        LocalMessageReaction::class,
        LocalMessageTranslation::class,
        InboxFailureEntity::class
    ],
    version = 13,
    exportSchema = false
)
abstract class EncryptedChatDatabase : RoomDatabase() {
    abstract fun conversationDao(): DmConversationDao
    abstract fun messageDao(): DmMessageDao
    abstract fun dmMessageReactionDao(): DmMessageReactionDao
    abstract fun groupConversationDao(): GroupConversationDao
    abstract fun groupMessageDao(): GroupMessageDao
    abstract fun messageReactionDao(): MessageReactionDao
    abstract fun messageTranslationDao(): MessageTranslationDao
    abstract fun inboxFailureDao(): InboxFailureDao

    companion object {
        @Volatile
        private var INSTANCE: EncryptedChatDatabase? = null

        @Volatile
        private var currentUid: String? = null

        private val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN clientId TEXT")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN status TEXT NOT NULL DEFAULT 'SENT'")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN failReason TEXT")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN retryCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN nextRetryAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN localMediaPath TEXT")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaMimeType TEXT")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaDurationSec INTEGER")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaCaption TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_dm_messages_clientId ON dm_messages(clientId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_dm_messages_status ON dm_messages(status)")

                db.execSQL("ALTER TABLE group_messages ADD COLUMN clientId TEXT")
                db.execSQL("ALTER TABLE group_messages ADD COLUMN status TEXT NOT NULL DEFAULT 'SENT'")
                db.execSQL("ALTER TABLE group_messages ADD COLUMN failReason TEXT")
                db.execSQL("ALTER TABLE group_messages ADD COLUMN retryCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE group_messages ADD COLUMN nextRetryAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_group_messages_clientId ON group_messages(clientId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_group_messages_status ON group_messages(status)")
            }
        }

        internal val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN storagePath TEXT")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaKey TEXT")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaNonce TEXT")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaDownloadState TEXT")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaFailReason TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_dm_messages_mediaDownloadState ON dm_messages(mediaDownloadState)")
            }
        }

        internal val MIGRATION_11_12 = object : androidx.room.migration.Migration(11, 12) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("UPDATE dm_messages SET clientId = NULL WHERE clientId = ''")
                db.execSQL(
                    "DELETE FROM dm_messages WHERE clientId IS NOT NULL AND rowid NOT IN (" +
                        "SELECT MAX(rowid) FROM dm_messages WHERE clientId IS NOT NULL GROUP BY clientId)"
                )
                db.execSQL("DROP INDEX IF EXISTS index_dm_messages_clientId")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_dm_messages_clientId ON dm_messages(clientId)")
            }
        }

        internal val MIGRATION_12_13 = object : androidx.room.migration.Migration(12, 13) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaSha256 TEXT")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaObjectKey TEXT")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaWidth INTEGER")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaHeight INTEGER")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaThumbnail TEXT")
                db.execSQL("ALTER TABLE dm_messages ADD COLUMN mediaDeliveredAckPending INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context, vaultKey: ByteArray, uid: String? = null): EncryptedChatDatabase {
            val effectiveUid = uid?.trim()?.takeIf { it.isNotBlank() }
                ?: com.example.ActiveUserManager.getActiveUid(context)
                ?: throw IllegalStateException("Active user UID is required to open chat database")

            val existing = INSTANCE
            if (existing != null && currentUid == effectiveUid) {
                return existing
            }

            return synchronized(this) {
                val doubleCheck = INSTANCE
                if (doubleCheck != null && currentUid == effectiveUid) {
                    doubleCheck
                } else {
                    if (doubleCheck != null) {
                        try {
                            doubleCheck.close()
                        } catch (_: Exception) {}
                        INSTANCE = null
                        currentUid = null
                    }
                    buildDatabase(context, vaultKey, effectiveUid).also {
                        INSTANCE = it
                        currentUid = effectiveUid
                    }
                }
            }
        }

        fun closeInstance() {
            synchronized(this) {
                try {
                    INSTANCE?.close()
                } catch (_: Exception) {}
                INSTANCE = null
                currentUid = null
            }
        }

        fun buildDatabase(context: Context, vaultKey: ByteArray, uid: String? = null): EncryptedChatDatabase {
            val effectiveUid = uid?.trim()?.takeIf { it.isNotBlank() }
                ?: com.example.ActiveUserManager.requireActiveUid(context)
            SQLiteDatabase.loadLibs(context)
            val openHelperFactory = SupportFactory(vaultKey)
            return Room.databaseBuilder(
                context.applicationContext,
                EncryptedChatDatabase::class.java,
                com.example.ActiveUserManager.dbName(effectiveUid)
            )
                .openHelperFactory(openHelperFactory)
                .addMigrations(MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13)
                .fallbackToDestructiveMigration()
                .build()
        }

        fun deleteDatabase(context: Context, uid: String? = null): Boolean {
            val effectiveUid = uid?.trim()?.takeIf { it.isNotBlank() }
                ?: com.example.ActiveUserManager.getActiveUid(context)
            if (effectiveUid == null) {
                closeInstance()
                return false
            }
            return deleteDatabaseForUid(context, effectiveUid)
        }

        fun deleteDatabaseForUid(context: Context, uid: String): Boolean {
            if (uid.isBlank()) return false
            synchronized(this) {
                if (currentUid == uid) {
                    try {
                        INSTANCE?.close()
                    } catch (_: Exception) {}
                    INSTANCE = null
                    currentUid = null
                }
            }
            val dbName = com.example.ActiveUserManager.dbName(uid)
            val dbFile = context.getDatabasePath(dbName)
            val deleted = context.deleteDatabase(dbName)
            listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
                val sidecar = java.io.File("${dbFile.absolutePath}$suffix")
                if (sidecar.exists()) sidecar.delete()
            }
            return deleted
        }
    }
}
