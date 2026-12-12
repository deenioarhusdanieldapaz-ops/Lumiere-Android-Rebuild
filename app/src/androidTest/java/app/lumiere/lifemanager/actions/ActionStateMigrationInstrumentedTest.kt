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
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10)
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

            // Confirma todas as tabelas esperadas na versão 7.
            val expectedTables = setOf(
                "security_keys",
                "key_rotations",
                "action_states",
                "action_approvals",
                "execution_records",
                "execution_attempts",
                "action_audit_events"
            )
            val actualTables = mutableSetOf<String>()
            migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'table'"
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    actualTables.add(cursor.getString(0))
                }
            }
            assertTrue(
                "Existem tabelas esperadas em falta: ${expectedTables - actualTables}",
                actualTables.containsAll(expectedTables)
            )

            // Confirma as colunas críticas de todas as entidades.
            val expectedColumns = mapOf(
                "security_keys" to setOf(
                    "keyId", "formatVersion", "wrappingKeyVersion", "purpose",
                    "nonce", "encryptedKey", "status",
                    "createdAtEpochMillis", "updatedAtEpochMillis"
                ),
                "key_rotations" to setOf(
                    "operationId", "sourceVersion", "targetVersion", "status",
                    "totalEnvelopeCount", "processedEnvelopeCount",
                    "startedAtEpochMillis", "updatedAtEpochMillis",
                    "lastProcessedKeyId", "lastErrorCode"
                ),
                "action_states" to setOf(
                    "actionId", "state", "actionVersion", "dataRevision",
                    "updatedAtEpochMillis", "reasonCode"
                ),
                "action_approvals" to setOf(
                    "approvalId", "actionId", "actionVersion", "dataRevision",
                    "purpose", "approvedAtEpochMillis",
                    "expiresAtEpochMillis", "status"
                ),
                "execution_records" to setOf(
                    "executionId", "actionId", "approvalId", "idempotencyKey",
                    "correlationId", "resultPayload", "completedAtEpochMillis"
                ),
                "execution_attempts" to setOf(
                    "executionId", "actionId", "approvalId", "idempotencyKey",
                    "correlationId", "recoveryHandlerKey", "status",
                    "attemptCount", "createdAtEpochMillis",
                    "updatedAtEpochMillis", "nextAttemptAtEpochMillis",
                    "lastAttemptAtEpochMillis", "lastErrorCode", "checkpoint",
                    "recoveryLeaseOwner", "recoveryLeaseExpiresAtEpochMillis"
                ),
                "action_audit_events" to setOf(
                    "eventId", "actionId", "eventType", "occurredAtEpochMillis",
                    "executionId", "approvalId", "correlationId",
                    "fromState", "toState", "reasonCode", "details"
                )
            )

            for ((table, expected) in expectedColumns) {
                val actual = mutableSetOf<String>()
                migrated.query("PRAGMA table_info(`$table`)").use { cursor ->
                    while (cursor.moveToNext()) {
                        actual.add(cursor.getString(1))
                    }
                }
                assertTrue(
                    "Colunas em falta na tabela $table: ${expected - actual}",
                    actual.containsAll(expected)
                )
            }

            // Confirma os índices definidos pelas entidades Room.
            val expectedIndexes = setOf(
                "index_security_keys_wrappingKeyVersion",
                "index_security_keys_purpose_status",
                "index_key_rotations_status",
                "index_key_rotations_sourceVersion_targetVersion",
                "index_action_states_state",
                "index_action_states_updatedAtEpochMillis",
                "index_action_approvals_actionId",
                "index_action_approvals_status",
                "index_action_approvals_actionId_actionVersion_dataRevision",
                "index_execution_records_actionId",
                "index_execution_records_idempotencyKey",
                "index_execution_records_correlationId",
                "index_execution_attempts_idempotencyKey",
                "index_execution_attempts_actionId",
                "index_execution_attempts_approvalId",
                "index_execution_attempts_status",
                "index_execution_attempts_nextAttemptAtEpochMillis",
                "index_action_audit_events_actionId_occurredAtEpochMillis",
                "index_action_audit_events_correlationId",
                "index_action_audit_events_executionId",
                "index_action_audit_events_approvalId"
            )
            val actualIndexes = mutableSetOf<String>()
            migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'index'"
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    actualIndexes.add(cursor.getString(0))
                }
            }
            assertTrue(
                "Índices em falta: ${expectedIndexes - actualIndexes}",
                actualIndexes.containsAll(expectedIndexes)
            )

            // Os índices de idempotência têm de ser únicos.
            for (table in listOf("execution_records", "execution_attempts")) {
                var uniqueIndexFound = false
                migrated.query("PRAGMA index_list(`$table`)").use { cursor ->
                    while (cursor.moveToNext()) {
                        if (
                            cursor.getString(cursor.getColumnIndexOrThrow("name")) ==
                                "index_${table}_idempotencyKey" &&
                            cursor.getInt(cursor.getColumnIndexOrThrow("unique")) == 1
                        ) {
                            uniqueIndexFound = true
                        }
                    }
                }
                assertTrue(
                    "O índice de idempotência de $table não é único.",
                    uniqueIndexFound
                )
            }

            // Verifica a integridade física da base SQLite.
            migrated.query("PRAGMA integrity_check").use { cursor ->
                assertTrue("PRAGMA integrity_check não devolveu resultado.", cursor.moveToFirst())
                assertEquals("A base SQLite apresenta problemas.", "ok", cursor.getString(0))
            }
        } finally {
            roomDatabase.close()
        }
    }

    @Test
    fun migrationFromVersionFivePreservesExecutionData() {
        val testDatabaseName = "action-state-migration-v5-test.db"
        context.deleteDatabase(testDatabaseName)

        val databaseFile = context.getDatabasePath(testDatabaseName)
        databaseFile.parentFile?.mkdirs()

        val legacy = SQLiteDatabase.openOrCreateDatabase(databaseFile, null)
        try {
            legacy.execSQL("""CREATE TABLE security_keys (
                keyId TEXT NOT NULL, formatVersion INTEGER NOT NULL,
                wrappingKeyVersion INTEGER NOT NULL, purpose TEXT NOT NULL,
                nonce BLOB NOT NULL, encryptedKey BLOB NOT NULL,
                status TEXT NOT NULL, createdAtEpochMillis INTEGER NOT NULL,
                updatedAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(keyId))""")
            legacy.execSQL("CREATE INDEX index_security_keys_wrappingKeyVersion ON security_keys(wrappingKeyVersion)")
            legacy.execSQL("CREATE INDEX index_security_keys_purpose_status ON security_keys(purpose, status)")

            legacy.execSQL("""CREATE TABLE key_rotations (
                operationId TEXT NOT NULL, sourceVersion INTEGER NOT NULL,
                targetVersion INTEGER NOT NULL, status TEXT NOT NULL,
                totalEnvelopeCount INTEGER NOT NULL, processedEnvelopeCount INTEGER NOT NULL,
                startedAtEpochMillis INTEGER NOT NULL, updatedAtEpochMillis INTEGER NOT NULL,
                lastProcessedKeyId TEXT, lastErrorCode TEXT, PRIMARY KEY(operationId))""")
            legacy.execSQL("CREATE INDEX index_key_rotations_status ON key_rotations(status)")
            legacy.execSQL("CREATE INDEX index_key_rotations_sourceVersion_targetVersion ON key_rotations(sourceVersion, targetVersion)")

            legacy.execSQL("""CREATE TABLE action_states (
                actionId TEXT NOT NULL, state TEXT NOT NULL,
                actionVersion INTEGER NOT NULL, dataRevision INTEGER NOT NULL,
                updatedAtEpochMillis INTEGER NOT NULL, reasonCode TEXT,
                PRIMARY KEY(actionId))""")
            legacy.execSQL("CREATE INDEX index_action_states_state ON action_states(state)")
            legacy.execSQL("CREATE INDEX index_action_states_updatedAtEpochMillis ON action_states(updatedAtEpochMillis)")

            legacy.execSQL("""CREATE TABLE action_approvals (
                approvalId TEXT NOT NULL, actionId TEXT NOT NULL,
                actionVersion INTEGER NOT NULL, dataRevision INTEGER NOT NULL,
                purpose TEXT NOT NULL, approvedAtEpochMillis INTEGER,
                expiresAtEpochMillis INTEGER NOT NULL, status TEXT NOT NULL,
                PRIMARY KEY(approvalId))""")
            legacy.execSQL("CREATE INDEX index_action_approvals_actionId ON action_approvals(actionId)")
            legacy.execSQL("CREATE INDEX index_action_approvals_status ON action_approvals(status)")
            legacy.execSQL("CREATE INDEX index_action_approvals_actionId_actionVersion_dataRevision ON action_approvals(actionId, actionVersion, dataRevision)")

            legacy.execSQL("""CREATE TABLE execution_records (
                executionId TEXT NOT NULL, actionId TEXT NOT NULL,
                approvalId TEXT NOT NULL, idempotencyKey TEXT NOT NULL,
                correlationId TEXT NOT NULL, resultPayload TEXT NOT NULL,
                completedAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(executionId))""")
            legacy.execSQL("CREATE INDEX index_execution_records_actionId ON execution_records(actionId)")
            legacy.execSQL("CREATE UNIQUE INDEX index_execution_records_idempotencyKey ON execution_records(idempotencyKey)")
            legacy.execSQL("CREATE INDEX index_execution_records_correlationId ON execution_records(correlationId)")

            legacy.execSQL("""CREATE TABLE execution_attempts (
                executionId TEXT NOT NULL, actionId TEXT NOT NULL,
                approvalId TEXT NOT NULL, idempotencyKey TEXT NOT NULL,
                correlationId TEXT NOT NULL, recoveryHandlerKey TEXT NOT NULL,
                status TEXT NOT NULL, attemptCount INTEGER NOT NULL,
                createdAtEpochMillis INTEGER NOT NULL, updatedAtEpochMillis INTEGER NOT NULL,
                nextAttemptAtEpochMillis INTEGER, lastAttemptAtEpochMillis INTEGER,
                lastErrorCode TEXT, checkpoint TEXT, PRIMARY KEY(executionId))""")
            legacy.execSQL("CREATE UNIQUE INDEX index_execution_attempts_idempotencyKey ON execution_attempts(idempotencyKey)")
            legacy.execSQL("CREATE INDEX index_execution_attempts_actionId ON execution_attempts(actionId)")
            legacy.execSQL("CREATE INDEX index_execution_attempts_approvalId ON execution_attempts(approvalId)")
            legacy.execSQL("CREATE INDEX index_execution_attempts_status ON execution_attempts(status)")
            legacy.execSQL("CREATE INDEX index_execution_attempts_nextAttemptAtEpochMillis ON execution_attempts(nextAttemptAtEpochMillis)")

            legacy.execSQL(
                "INSERT INTO action_states VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>("action-v5", "PENDING", 3L, 7L, 500L, "WAITING")
            )
            legacy.execSQL(
                "INSERT INTO action_approvals VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>("approval-v5", "action-v5", 3L, 7L, "EXECUTE", 450L, 900L, "APPROVED")
            )
            legacy.execSQL(
                "INSERT INTO execution_records VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>("record-v5", "action-v5", "approval-v5", "idem-record-v5", "corr-v5", "SUCCESS", 600L)
            )
            legacy.execSQL(
                "INSERT INTO execution_attempts VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>(
                    "attempt-v5", "action-v5", "approval-v5", "idem-attempt-v5",
                    "corr-v5", "default-handler", "RETRY_PENDING", 2,
                    400L, 500L, 700L, 450L, "TEMPORARY_FAILURE", "checkpoint-v5"
                )
            )
            legacy.version = 5
        } finally {
            legacy.close()
        }

        val roomDatabase = Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            testDatabaseName
        )
            .addMigrations(
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10
            )
            .build()

        try {
            val migrated = roomDatabase.openHelper.writableDatabase

            migrated.query(
                "SELECT state, actionVersion, dataRevision FROM action_states WHERE actionId = ?",
                arrayOf("action-v5")
            ).use { cursor ->
                assertTrue("O estado da ação foi perdido.", cursor.moveToFirst())
                assertEquals("PENDING", cursor.getString(0))
                assertEquals(3L, cursor.getLong(1))
                assertEquals(7L, cursor.getLong(2))
            }

            migrated.query(
                "SELECT purpose, status FROM action_approvals WHERE approvalId = ?",
                arrayOf("approval-v5")
            ).use { cursor ->
                assertTrue("A aprovação foi perdida.", cursor.moveToFirst())
                assertEquals("EXECUTE", cursor.getString(0))
                assertEquals("APPROVED", cursor.getString(1))
            }

            migrated.query(
                "SELECT resultPayload FROM execution_records WHERE executionId = ?",
                arrayOf("record-v5")
            ).use { cursor ->
                assertTrue("O registo de execução foi perdido.", cursor.moveToFirst())
                assertEquals("SUCCESS", cursor.getString(0))
            }

            migrated.query(
                """SELECT status, attemptCount, checkpoint,
                   recoveryLeaseOwner, recoveryLeaseExpiresAtEpochMillis
                   FROM execution_attempts WHERE executionId = ?""",
                arrayOf("attempt-v5")
            ).use { cursor ->
                assertTrue("A tentativa de execução foi perdida.", cursor.moveToFirst())
                assertEquals("RETRY_PENDING", cursor.getString(0))
                assertEquals(2, cursor.getInt(1))
                assertEquals("checkpoint-v5", cursor.getString(2))
                assertTrue("O novo campo recoveryLeaseOwner devia começar vazio.", cursor.isNull(3))
                assertTrue("O novo campo recoveryLeaseExpiresAtEpochMillis devia começar vazio.", cursor.isNull(4))
            }

            migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'action_audit_events'"
            ).use { cursor ->
                assertTrue("A tabela de auditoria não foi criada na versão 7.", cursor.moveToFirst())
            }

            migrated.query("PRAGMA integrity_check").use { cursor ->
                assertTrue("A verificação de integridade não devolveu resultado.", cursor.moveToFirst())
                assertEquals("A base apresenta problemas após a migração.", "ok", cursor.getString(0))
            }
        } finally {
            roomDatabase.close()
            context.deleteDatabase(testDatabaseName)
        }
    }

}
