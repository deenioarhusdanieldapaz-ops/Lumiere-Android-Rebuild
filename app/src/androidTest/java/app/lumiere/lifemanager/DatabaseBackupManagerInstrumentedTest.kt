package app.lumiere.lifemanager

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseBackupManagerInstrumentedTest {

    private lateinit var backupManager: DatabaseBackupManager
    private lateinit var lifecycleManager: DatabaseLifecycleManager
    private lateinit var cacheDirectory: File

    @Before
    fun setUp() {
        val context =
            InstrumentationRegistry.getInstrumentation().targetContext

        val application = context.applicationContext as LumiereApplication

        backupManager = application.databaseBackupManager
        lifecycleManager = application.databaseLifecycleManager
        cacheDirectory = context.cacheDir
    }

    @Test
    fun createBackupProducesValidDatabaseAndChecksum() = runBlocking {
        val result = backupManager.createBackup()

        try {
            assertTrue("O ficheiro de backup não foi criado.", result.file.isFile)
            assertTrue("O backup está vazio.", result.sizeBytes > 0L)

            assertEquals(
                "O tamanho indicado não corresponde ao ficheiro.",
                result.file.length(),
                result.sizeBytes
            )

            assertTrue(
                "O SHA-256 não tem o formato esperado.",
                result.sha256.matches(Regex("[0-9a-f]{64}"))
            )

            assertEquals(
                "O SHA-256 calculado não corresponde ao ficheiro.",
                calculateSha256(result.file),
                result.sha256
            )

            backupManager.validateBackup(result.file)
        } finally {
            result.file.delete()
        }
    }

    @Test
    fun invalidFileIsRejectedAsBackup() = runBlocking {
        val invalidFile = temporaryFile("invalid-backup")

        try {
            invalidFile.writeText("Isto não é uma base de dados SQLite.")

            assertBackupRejected(invalidFile)
        } finally {
            invalidFile.delete()
        }
    }

    @Test
    fun missingBackupFileIsRejected() = runBlocking {
        val missingFile = temporaryFile("missing-backup")

        assertTrue(
            "O ficheiro de teste deveria estar ausente.",
            !missingFile.exists()
        )

        assertBackupRejected(missingFile)
    }

    @Test
    fun emptyBackupFileIsRejected() = runBlocking {
        val emptyFile = temporaryFile("empty-backup")

        try {
            emptyFile.writeBytes(byteArrayOf())

            assertBackupRejected(emptyFile)
        } finally {
            emptyFile.delete()
        }
    }

    @Test
    fun incompatibleDatabaseVersionIsRejected() = runBlocking {
        val wrongVersionFile = temporaryFile("wrong-version")

        try {
            SQLiteDatabase.openOrCreateDatabase(
                wrongVersionFile.absolutePath,
                null
            ).use { database ->
                database.execSQL("PRAGMA user_version = 6")
            }

            assertBackupRejected(wrongVersionFile)
        } finally {
            wrongVersionFile.delete()
        }
    }

    @Test
    fun invalidRestoreIsRejectedAndActiveDatabaseRemainsAvailable(): Unit =
        runBlocking {
            val invalidFile = temporaryFile("invalid-restore")

            try {
                val originalDatabase = lifecycleManager.withOperation {
                    it.database
                }

                invalidFile.writeText("Ficheiro inválido para restauro.")

                var rejected = false

                try {
                    backupManager.restoreBackup(invalidFile)
                } catch (_: IOException) {
                    rejected = true
                } catch (_: SQLiteException) {
                    rejected = true
                }

                assertTrue(
                    "O restauro aceitou incorretamente um ficheiro inválido.",
                    rejected
                )

                lifecycleManager.withOperation { session ->
                    assertSame(
                        "A instância ativa da base de dados foi alterada.",
                        originalDatabase,
                        session.database
                    )

                    session.database.openHelper.writableDatabase
                }
            } finally {
                invalidFile.delete()
            }
        }

    @Test
    fun successfulRestoreRecoversPreviouslyBackedUpData() = runBlocking {
        val actionId = "backup-restore-positive-${java.util.UUID.randomUUID()}"
        val operationId = "restore-positive-${java.util.UUID.randomUUID()}"
        var backupFile: File? = null

        try {
            lifecycleManager.withOperation { session ->
                session.database.actionStateDao().insert(
                    app.lumiere.lifemanager.actions.ActionStateEntity(
                        actionId = actionId,
                        state = "TEST_BEFORE_BACKUP",
                        actionVersion = 1L,
                        dataRevision = 1L,
                        updatedAtEpochMillis = 1L,
                        reasonCode = null
                    )
                )
            }

            val backup = backupManager.createBackup(operationId)
            backupFile = backup.file

            val changed = lifecycleManager.withOperation { session ->
                session.database.actionStateDao().compareAndSet(
                    actionId = actionId,
                    expectedState = "TEST_BEFORE_BACKUP",
                    expectedActionVersion = 1L,
                    newState = "TEST_AFTER_BACKUP",
                    newActionVersion = 2L,
                    newDataRevision = 2L,
                    updatedAt = 2L,
                    reasonCode = null
                )
            }

            assertEquals("O registo de teste não foi alterado.", 1, changed)

            backupManager.restoreBackup(backup.file)

            val restoredState = lifecycleManager.withOperation { session ->
                session.database.actionStateDao().get(actionId)?.state
            }

            assertEquals(
                "O restauro não recuperou o estado existente no backup.",
                "TEST_BEFORE_BACKUP",
                restoredState
            )
        } finally {
            lifecycleManager.withOperation { session ->
                session.database.openHelper.writableDatabase.execSQL(
                    "DELETE FROM action_states WHERE actionId = ?",
                    arrayOf(actionId)
                )
            }
            backupFile?.delete()
        }
    }

    @Test
    fun interruptedRestoreRollsBackAndKeepsOriginalDatabaseAvailable(): Unit =
        runBlocking {
            val actionId = "backup-restore-interrupted-${java.util.UUID.randomUUID()}"
            val operationId = "restore-interrupted-${java.util.UUID.randomUUID()}"
            var backupFile: File? = null

            try {
                lifecycleManager.withOperation { session ->
                    session.database.actionStateDao().insert(
                        app.lumiere.lifemanager.actions.ActionStateEntity(
                            actionId = actionId,
                            state = "TEST_ORIGINAL_ACTIVE",
                            actionVersion = 1L,
                            dataRevision = 1L,
                            updatedAtEpochMillis = 1L,
                            reasonCode = null
                        )
                    )
                }

                val backup = backupManager.createBackup(operationId)
                backupFile = backup.file

                lifecycleManager.withOperation { session ->
                    session.database.actionStateDao().compareAndSet(
                        actionId = actionId,
                        expectedState = "TEST_ORIGINAL_ACTIVE",
                        expectedActionVersion = 1L,
                        newState = "TEST_CHANGED_AFTER_BACKUP",
                        newActionVersion = 2L,
                        newDataRevision = 2L,
                        updatedAt = 2L,
                        reasonCode = null
                    )
                }

                backupManager.restoreFailureInjector = {
                    throw IOException("Falha de interrupção simulada pelo teste.")
                }

                var interrupted = false

                try {
                    backupManager.restoreBackup(backup.file)
                } catch (_: IOException) {
                    interrupted = true
                } finally {
                    backupManager.restoreFailureInjector = null
                }

                assertTrue(
                    "A falha de interrupção não foi injectada.",
                    interrupted
                )

                val activeState = lifecycleManager.withOperation { session ->
                    session.database.actionStateDao().get(actionId)?.state
                }

                assertEquals(
                    "O rollback não preservou os dados da base original.",
                    "TEST_CHANGED_AFTER_BACKUP",
                    activeState
                )

                lifecycleManager.withOperation { session ->
                    session.database.openHelper.writableDatabase
                }
            } finally {
                backupManager.restoreFailureInjector = null

                lifecycleManager.withOperation { session ->
                    session.database.openHelper.writableDatabase.execSQL(
                        "DELETE FROM action_states WHERE actionId = ?",
                        arrayOf(actionId)
                    )
                }

                backupFile?.delete()
            }
        }

    @Test
    fun reopenFailureRollsBackAndKeepsOriginalDatabaseAvailable(): Unit =
        runBlocking {
            val actionId = "backup-reopen-failure-${java.util.UUID.randomUUID()}"
            val operationId = "restore-reopen-failure-${java.util.UUID.randomUUID()}"
            var backupFile: File? = null

            try {
                lifecycleManager.withOperation { session ->
                    session.database.actionStateDao().insert(
                        app.lumiere.lifemanager.actions.ActionStateEntity(
                            actionId = actionId,
                            state = "ORIGINAL_BEFORE_BACKUP",
                            actionVersion = 1L,
                            dataRevision = 1L,
                            updatedAtEpochMillis = 1L,
                            reasonCode = null
                        )
                    )
                }

                val backup = backupManager.createBackup(operationId)
                backupFile = backup.file

                lifecycleManager.withOperation { session ->
                    session.database.actionStateDao().compareAndSet(
                        actionId = actionId,
                        expectedState = "ORIGINAL_BEFORE_BACKUP",
                        expectedActionVersion = 1L,
                        newState = "ORIGINAL_AFTER_BACKUP",
                        newActionVersion = 2L,
                        newDataRevision = 2L,
                        updatedAt = 2L,
                        reasonCode = null
                    )
                }

                backupManager.restoreReopenFailureInjector = {
                    throw IOException("Falha de reabertura simulada pelo teste.")
                }

                var failed = false
                try {
                    backupManager.restoreBackup(backup.file)
                } catch (_: IOException) {
                    failed = true
                } finally {
                    backupManager.restoreReopenFailureInjector = null
                }

                assertTrue("A falha de reabertura não foi injectada.", failed)

                val state = lifecycleManager.withOperation { session ->
                    session.database.actionStateDao().get(actionId)?.state
                }

                assertEquals(
                    "O rollback não preservou os dados originais.",
                    "ORIGINAL_AFTER_BACKUP",
                    state
                )

                lifecycleManager.withOperation { session ->
                    session.database.openHelper.writableDatabase
                }
            } finally {
                backupManager.restoreReopenFailureInjector = null
                lifecycleManager.withOperation { session ->
                    session.database.openHelper.writableDatabase.execSQL(
                        "DELETE FROM action_states WHERE actionId = ?",
                        arrayOf(actionId)
                    )
                }
                backupFile?.delete()
            }
        }

    @Test
    fun rollbackCleanupFailureKeepsRestoredDatabaseAvailable(): Unit =
        runBlocking {
            val actionId = "backup-cleanup-failure-${java.util.UUID.randomUUID()}"
            val operationId = "restore-cleanup-failure-${java.util.UUID.randomUUID()}"
            var backupFile: File? = null
            var retainedRollbackFile: File? = null

            try {
                lifecycleManager.withOperation { session ->
                    session.database.actionStateDao().insert(
                        app.lumiere.lifemanager.actions.ActionStateEntity(
                            actionId = actionId,
                            state = "STATE_INCLUDED_IN_BACKUP",
                            actionVersion = 1L,
                            dataRevision = 1L,
                            updatedAtEpochMillis = 1L,
                            reasonCode = null
                        )
                    )
                }

                val backup = backupManager.createBackup(operationId)
                backupFile = backup.file

                lifecycleManager.withOperation { session ->
                    session.database.actionStateDao().compareAndSet(
                        actionId = actionId,
                        expectedState = "STATE_INCLUDED_IN_BACKUP",
                        expectedActionVersion = 1L,
                        newState = "STATE_AFTER_BACKUP",
                        newActionVersion = 2L,
                        newDataRevision = 2L,
                        updatedAt = 2L,
                        reasonCode = null
                    )
                }

                val databaseDirectory =
                    InstrumentationRegistry.getInstrumentation()
                        .targetContext.getDatabasePath("lumiere.db").parentFile
                        ?: throw IOException("Diretório da base de dados indisponível.")

                val previousRollbackFiles =
                    databaseDirectory.listFiles()
                        ?.filter {
                            it.name.startsWith("lumiere-rollback-") &&
                                it.name.endsWith(".db")
                        }
                        ?.map { it.absolutePath }
                        ?.toSet()
                        ?: emptySet()

                backupManager.restoreRollbackCleanupFailureInjector = {
                    throw IOException("Falha de limpeza simulada pelo teste.")
                }

                var failed = false
                try {
                    backupManager.restoreBackup(backup.file)
                } catch (_: IOException) {
                    failed = true
                } finally {
                    backupManager.restoreRollbackCleanupFailureInjector = null
                }

                assertTrue("A falha de limpeza não foi injectada.", failed)

                retainedRollbackFile =
                    databaseDirectory.listFiles()
                        ?.firstOrNull {
                            it.name.startsWith("lumiere-rollback-") &&
                                it.name.endsWith(".db") &&
                                it.absolutePath !in previousRollbackFiles
                        }

                assertTrue(
                    "A cópia de rollback não foi preservada após a falha de limpeza.",
                    retainedRollbackFile?.isFile == true
                )

                val state = lifecycleManager.withOperation { session ->
                    session.database.actionStateDao().get(actionId)?.state
                }

                assertEquals(
                    "A falha de limpeza não preservou os dados restaurados.",
                    "STATE_INCLUDED_IN_BACKUP",
                    state
                )

                lifecycleManager.withOperation { session ->
                    session.database.openHelper.writableDatabase
                }
            } finally {
                backupManager.restoreRollbackCleanupFailureInjector = null
                lifecycleManager.withOperation { session ->
                    session.database.openHelper.writableDatabase.execSQL(
                        "DELETE FROM action_states WHERE actionId = ?",
                        arrayOf(actionId)
                    )
                }
                retainedRollbackFile?.delete()
                backupFile?.delete()
            }
        }


    @Test
    fun versionNineBackupRestoresThroughMigrationToVersionTen() = runBlocking {
        val actionId = "backup-v9-migration-${java.util.UUID.randomUUID()}"
        val legacyFile = temporaryFile("legacy-v9-backup")
        val baseline = backupManager.createBackup(
            "baseline-v9-migration-${java.util.UUID.randomUUID()}"
        )

        try {
            LegacyDatabaseSchemaV9.create(legacyFile, actionId)
            backupManager.validateBackup(legacyFile)
            backupManager.restoreBackup(legacyFile)

            val restored = lifecycleManager.withOperation { session ->
                val version = session.database.openHelper.writableDatabase.version
                val state = session.database.actionStateDao().get(actionId)?.state
                val hasDraftTable = session.database.openHelper.writableDatabase.query(
                    "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'form_drafts'"
                ).use { it.moveToFirst() }
                Triple(version, state, hasDraftTable)
            }

            assertEquals(10, restored.first)
            assertEquals("LEGACY_STATE", restored.second)
            assertTrue("A tabela form_drafts não foi criada pela migração.", restored.third)
        } finally {
            // Restabelece a base partilhada pelos restantes testes instrumentados.
            backupManager.restoreBackup(baseline.file)
            baseline.file.delete()
            legacyFile.delete()
        }
    }

    private suspend fun assertBackupRejected(file: File) {
        var rejected = false

        try {
            backupManager.validateBackup(file)
        } catch (_: IOException) {
            rejected = true
        } catch (_: SQLiteException) {
            rejected = true
        }

        assertTrue(
            "O gestor aceitou incorretamente o ficheiro: ${file.name}",
            rejected
        )
    }

    private fun temporaryFile(prefix: String): File {
        return File(
            cacheDirectory,
            "$prefix-${System.nanoTime()}.db"
        )
    }

    private fun calculateSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")

        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(8192)

            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }

        return digest.digest().joinToString("") {
            "%02x".format(it)
        }
    }
}
