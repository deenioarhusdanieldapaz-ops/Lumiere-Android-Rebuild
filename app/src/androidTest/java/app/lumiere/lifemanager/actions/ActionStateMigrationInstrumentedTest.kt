package app.lumiere.lifemanager.actions

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lumiere.lifemanager.AppDatabase
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ActionStateMigrationInstrumentedTest {

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val databaseName = "action-state-migration-test.db"

    @After
    fun cleanUp() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun migrationFromVersionOnePreservesSecurityDataAndCreatesActionStates() {
        context.deleteDatabase(databaseName)

        val databaseFile: File = context.getDatabasePath(databaseName)
        databaseFile.parentFile?.mkdirs()

        val legacy = SQLiteDatabase.openOrCreateDatabase(databaseFile, null)
        try {
            legacy.execSQL(
                """CREATE TABLE IF NOT EXISTS `security_keys` (
                    `keyId` TEXT NOT NULL,
                    `formatVersion` INTEGER NOT NULL,
                    `wrappingKeyVersion` INTEGER NOT NULL,
                    `purpose` TEXT NOT NULL,
                    `nonce` BLOB NOT NULL,
                    `encryptedKey` BLOB NOT NULL,
                    `status` TEXT NOT NULL,
                    `createdAtEpochMillis` INTEGER NOT NULL,
                    `updatedAtEpochMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`keyId`)
                )"""
            )
            legacy.execSQL(
                """CREATE INDEX IF NOT EXISTS `index_security_keys_wrappingKeyVersion`
                   ON `security_keys` (`wrappingKeyVersion`)"""
            )
            legacy.execSQL(
                """CREATE INDEX IF NOT EXISTS `index_security_keys_purpose_status`
                   ON `security_keys` (`purpose`, `status`)"""
            )
            legacy.execSQL(
                """CREATE TABLE IF NOT EXISTS `key_rotations` (
                    `operationId` TEXT NOT NULL,
                    `sourceVersion` INTEGER NOT NULL,
                    `targetVersion` INTEGER NOT NULL,
                    `status` TEXT NOT NULL,
                    `totalEnvelopeCount` INTEGER NOT NULL,
                    `processedEnvelopeCount` INTEGER NOT NULL,
                    `startedAtEpochMillis` INTEGER NOT NULL,
                    `updatedAtEpochMillis` INTEGER NOT NULL,
                    `lastProcessedKeyId` TEXT,
                    `lastErrorCode` TEXT,
                    PRIMARY KEY(`operationId`)
                )"""
            )
            legacy.execSQL(
                """CREATE INDEX IF NOT EXISTS `index_key_rotations_status`
                   ON `key_rotations` (`status`)"""
            )
            legacy.execSQL(
                """CREATE INDEX IF NOT EXISTS `index_key_rotations_sourceVersion_targetVersion`
                   ON `key_rotations` (`sourceVersion`, `targetVersion`)"""
            )

            legacy.execSQL(
                """INSERT INTO security_keys
                   (keyId, formatVersion, wrappingKeyVersion, purpose, nonce,
                    encryptedKey, status, createdAtEpochMillis, updatedAtEpochMillis)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                arrayOf<Any>(
                    "legacy-key", 1, 1, "TEST", byteArrayOf(1, 2, 3),
                    byteArrayOf(4, 5, 6), "ACTIVE", 100L, 100L
                )
            )
            legacy.execSQL(
                """INSERT INTO key_rotations
                   (operationId, sourceVersion, targetVersion, status,
                    totalEnvelopeCount, processedEnvelopeCount,
                    startedAtEpochMillis, updatedAtEpochMillis,
                    lastProcessedKeyId, lastErrorCode)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                arrayOf<Any?>(
                    "legacy-rotation", 1, 2, "PAUSED", 3, 1, 200L, 250L,
                    "legacy-key", null
                )
            )
            legacy.version = 1
        } finally {
            legacy.close()
        }

        val roomDatabase = Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            databaseName
        )
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7)
            .build()

        try {
            val migrated = roomDatabase.openHelper.writableDatabase

            migrated.query(
                "SELECT purpose, status FROM security_keys WHERE keyId = ?",
                arrayOf("legacy-key")
            ).use { cursor ->
                assertTrue("O envelope antigo desapareceu.", cursor.moveToFirst())
                assertEquals("TEST", cursor.getString(0))
                assertEquals("ACTIVE", cursor.getString(1))
            }

            migrated.query(
                "SELECT status, processedEnvelopeCount FROM key_rotations WHERE operationId = ?",
                arrayOf("legacy-rotation")
            ).use { cursor ->
                assertTrue("O registo de rotação desapareceu.", cursor.moveToFirst())
                assertEquals("PAUSED", cursor.getString(0))
                assertEquals(1, cursor.getInt(1))
            }

            migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?",
                arrayOf("action_states")
            ).use { cursor ->
                assertTrue("A tabela action_states não foi criada.", cursor.moveToFirst())
            }

            migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?",
                arrayOf("action_approvals")
            ).use { cursor ->
                assertTrue("A tabela action_approvals não foi criada.", cursor.moveToFirst())
            }

            migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?",
                arrayOf("execution_records")
            ).use { cursor ->
                assertTrue("A tabela execution_records não foi criada.", cursor.moveToFirst())
            }

            migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?",
                arrayOf("action_audit_events")
            ).use { cursor ->
                assertTrue("A tabela action_audit_events não foi criada.", cursor.moveToFirst())
            }

            migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND name = ?",
                arrayOf("index_action_audit_events_actionId_occurredAtEpochMillis")
            ).use { cursor ->
                assertTrue("O índice cronológico da auditoria não foi criado.", cursor.moveToFirst())
            }

            migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND name = ?",
                arrayOf("index_action_audit_events_correlationId")
            ).use { cursor ->
                assertTrue("O índice de correlação da auditoria não foi criado.", cursor.moveToFirst())
            }

            migrated.query(
                "PRAGMA table_info(execution_attempts)"
            ).use { cursor ->
                val columns = mutableSetOf<String>()
                while (cursor.moveToNext()) {
                    columns.add(cursor.getString(1))
                }
                assertTrue(
                    "A coluna recoveryLeaseOwner não foi criada.",
                    "recoveryLeaseOwner" in columns
                )
                assertTrue(
                    "A coluna recoveryLeaseExpiresAtEpochMillis não foi criada.",
                    "recoveryLeaseExpiresAtEpochMillis" in columns
                )
            }

            migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND name = ?",
                arrayOf("index_execution_records_idempotencyKey")
            ).use { cursor ->
                assertTrue("O índice único de idempotência não foi criado.", cursor.moveToFirst())
            }
        } finally {
            roomDatabase.close()
        }
    }
}
