package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        HttpEntryEntity::class,
        ReplayTabEntity::class,
        FindingEntity::class,
        ScopeRuleEntity::class,
        SavedFilterEntity::class,
        MatchReplaceRuleEntity::class,
        WorkflowRuleEntity::class,
        WebSocketSessionEntity::class,
        WebSocketMessageEntity::class,
        LocalAccountEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class KairoDatabase : RoomDatabase() {
    abstract fun kairoDao(): KairoDao

    companion object {
        @Volatile
        private var instance: KairoDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `match_replace_rules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `target` TEXT NOT NULL,
                        `matchPattern` TEXT NOT NULL,
                        `replacement` TEXT NOT NULL,
                        `isRegex` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `priority` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `workflow_rules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `conditionType` TEXT NOT NULL,
                        `conditionValue` TEXT NOT NULL,
                        `actionType` TEXT NOT NULL,
                        `actionValue` TEXT NOT NULL,
                        `findingSeverity` TEXT NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `runCount` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ws_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `url` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `headersText` TEXT NOT NULL,
                        `messageCount` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `lastActivityAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ws_messages` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` INTEGER NOT NULL,
                        `direction` TEXT NOT NULL,
                        `payload` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_accounts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `email` TEXT NOT NULL,
                        `passwordHash` TEXT NOT NULL,
                        `passwordSalt` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_local_accounts_email` ON `local_accounts` (`email`)"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_accounts_v4` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `emailHash` TEXT NOT NULL,
                        `encryptedName` TEXT NOT NULL,
                        `encryptedEmail` TEXT NOT NULL,
                        `legacyName` TEXT NOT NULL,
                        `legacyEmail` TEXT NOT NULL,
                        `passwordHash` TEXT NOT NULL,
                        `passwordSalt` TEXT NOT NULL,
                        `kdfIterations` INTEGER NOT NULL,
                        `cryptoVersion` INTEGER NOT NULL,
                        `integrityMac` TEXT NOT NULL,
                        `protectedAt` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `local_accounts_v4` (
                        `id`, `emailHash`, `encryptedName`, `encryptedEmail`,
                        `legacyName`, `legacyEmail`, `passwordHash`, `passwordSalt`,
                        `kdfIterations`, `cryptoVersion`, `integrityMac`, `protectedAt`, `createdAt`
                    )
                    SELECT
                        `id`,
                        'legacy_' || `id`,
                        '',
                        '',
                        `name`,
                        `email`,
                        `passwordHash`,
                        `passwordSalt`,
                        120000,
                        0,
                        '',
                        0,
                        `createdAt`
                    FROM `local_accounts`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `local_accounts`")
                db.execSQL("ALTER TABLE `local_accounts_v4` RENAME TO `local_accounts`")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_local_accounts_emailHash` ON `local_accounts` (`emailHash`)"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `local_accounts` ADD COLUMN `encryptedBridgeToken` TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        fun getInstance(context: Context): KairoDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    KairoDatabase::class.java,
                    "kairo_workbench.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
