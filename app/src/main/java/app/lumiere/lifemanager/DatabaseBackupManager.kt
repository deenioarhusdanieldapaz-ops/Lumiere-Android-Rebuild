package app.lumiere.lifemanager

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

data class DatabaseBackupResult(
    val file: File,
    val sizeBytes: Long,
    val sha256: String
)

class DatabaseBackupManager(
    context: Context,
    private val lifecycleManager: DatabaseLifecycleManager
) {
    private val applicationContext = context.applicationContext

    // Ponto interno de injecção de falhas, utilizado exclusivamente
    // pelos testes instrumentados de recuperação.
    internal var restoreFailureInjector: (() -> Unit)? = null
    internal var restoreReopenFailureInjector: (() -> Unit)? = null
    internal var restoreRollbackCleanupFailureInjector: (() -> Unit)? = null

    private val backupDirectory: File
        get() = File(applicationContext.filesDir, "lumiere-backups")

    private val databaseFile: File
        get() = applicationContext.getDatabasePath("lumiere.db")

    suspend fun createBackup(): DatabaseBackupResult {
        return createBackup(UUID.randomUUID().toString())
    }

    /**
     * Cria ou recupera o backup associado a um identificador estável.
     * Uma repetição da mesma execução não cria um segundo backup.
     */
    suspend fun createBackup(operationId: String): DatabaseBackupResult {
        require(operationId.matches(Regex("[A-Za-z0-9_-]{1,128}"))) {
            "Identificador de backup inválido."
        }

        return lifecycleManager.withExclusiveMaintenance { session ->
            withContext(Dispatchers.IO) {
                val finalFile = File(backupDirectory, "lumiere-$operationId.db")

                if (finalFile.isFile) {
                    validateDatabaseFile(finalFile)
                    return@withContext DatabaseBackupResult(
                        file = finalFile,
                        sizeBytes = finalFile.length(),
                        sha256 = calculateSha256(finalFile)
                    )
                }

                createBackupLocked(session, operationId)
            }
        }
    }

    private suspend fun createBackupLocked(
        session: DatabaseSession,
        operationId: String
    ): DatabaseBackupResult {
        if (!backupDirectory.exists() && !backupDirectory.mkdirs()) {
            throw IOException("Não foi possível criar a pasta de backups.")
        }

        val temporaryFile = File(backupDirectory, "lumiere-$operationId.tmp")
        val finalFile = File(backupDirectory, "lumiere-$operationId.db")

        val activeDatabase = session.database
        var databaseClosed = false

        try {
            checkpoint(activeDatabase)

            databaseClosed = true
            activeDatabase.close()

            if (!databaseFile.isFile) {
                throw IOException("A base de dados original não foi encontrada.")
            }

            databaseFile.copyTo(temporaryFile, overwrite = true)
            validateDatabaseFile(temporaryFile)

            if (!temporaryFile.renameTo(finalFile)) {
                throw IOException("Não foi possível finalizar o backup.")
            }

            return DatabaseBackupResult(
                file = finalFile,
                sizeBytes = finalFile.length(),
                sha256 = calculateSha256(finalFile)
            )
        } finally {
            temporaryFile.delete()

            if (databaseClosed) {
                lifecycleManager.reopenDatabase()
            }
        }
    }

    suspend fun findBackup(operationId: String): DatabaseBackupResult? {
        require(operationId.matches(Regex("[A-Za-z0-9_-]{1,128}"))) {
            "Identificador de backup inválido."
        }

        return withContext(Dispatchers.IO) {
            val file = File(backupDirectory, "lumiere-$operationId.db")
            if (!file.isFile) return@withContext null

            validateDatabaseFile(file)

            DatabaseBackupResult(
                file = file,
                sizeBytes = file.length(),
                sha256 = calculateSha256(file)
            )
        }
    }

    suspend fun validateBackup(backupFile: File) {
        withContext(Dispatchers.IO) {
            validateDatabaseFile(backupFile)
        }
    }

    suspend fun restoreBackup(backupFile: File) {
        withContext(Dispatchers.IO) {
            validateDatabaseFile(backupFile)
        }

        lifecycleManager.withExclusiveMaintenance { session ->
            withContext(Dispatchers.IO) {
                restoreBackupLocked(session, backupFile)
            }
        }
    }

    private suspend fun restoreBackupLocked(
        session: DatabaseSession,
        backupFile: File
    ) {
        val target = databaseFile
        val parent = target.parentFile
            ?: throw IOException("Diretório da base de dados inválido.")

        if (!parent.exists() && !parent.mkdirs()) {
            throw IOException("Não foi possível preparar o diretório da base.")
        }

        val unique = System.nanoTime()
        val stagingFile = File(parent, "lumiere-restore-$unique.tmp")
        val rollbackFile = File(parent, "lumiere-rollback-$unique.db")

        backupFile.copyTo(stagingFile, overwrite = true)

        try {
            validateDatabaseFile(stagingFile)

            val activeDatabase = session.database
            var databaseClosed = false
            var originalMoved = false
            var replacementInstalled = false

            try {
                checkpoint(activeDatabase)

                databaseClosed = true
                activeDatabase.close()

                removeDatabaseSidecars(target)

                if (!target.isFile) {
                    throw IOException("A base de dados original não existe.")
                }

                if (!target.renameTo(rollbackFile)) {
                    throw IOException("Não foi possível preservar a base original.")
                }
                originalMoved = true

                restoreFailureInjector?.invoke()

                if (!stagingFile.renameTo(target)) {
                    throw IOException("Não foi possível instalar o backup.")
                }
                replacementInstalled = true

                restoreReopenFailureInjector?.invoke()
                lifecycleManager.reopenDatabase()
                databaseClosed = false

                restoreRollbackCleanupFailureInjector?.invoke()
                if (!rollbackFile.delete() && rollbackFile.exists()) {
                    throw IOException(
                        "Restauro concluído, mas não foi possível apagar a cópia de recuperação: " +
                            rollbackFile.absolutePath
                    )
                }
            } catch (failure: Throwable) {
                if (databaseClosed) {
                    try {
                        if (replacementInstalled && target.exists() && !target.delete()) {
                            throw IOException(
                                "Não foi possível remover a base restaurada com erro."
                            )
                        }

                        removeDatabaseSidecars(target)

                        if (originalMoved && !rollbackFile.renameTo(target)) {
                            throw IOException(
                                "Não foi possível repor a base original. " +
                                    "A cópia de recuperação permanece em: " +
                                    rollbackFile.absolutePath
                            )
                        }

                        lifecycleManager.reopenDatabase()
                    } catch (rollbackFailure: Throwable) {
                        failure.addSuppressed(rollbackFailure)
                    }
                }

                throw failure
            }
        } finally {
            stagingFile.delete()
        }
    }

    private fun checkpoint(database: AppDatabase) {
        val sqliteDatabase = database.openHelper.writableDatabase

        sqliteDatabase.query(
            "PRAGMA wal_checkpoint(TRUNCATE)"
        ).use { cursor ->
            if (!cursor.moveToFirst()) {
                throw IOException("Não foi possível concluir o checkpoint da base.")
            }

            if (cursor.getInt(0) != 0) {
                throw IOException(
                    "O checkpoint não foi concluído: existem operações SQLite pendentes."
                )
            }
        }
    }

    private fun validateDatabaseFile(file: File) {
        if (!file.isFile || file.length() <= 0L) {
            throw IOException("O ficheiro de backup não existe ou está vazio.")
        }

        val database = try {
            SQLiteDatabase.openDatabase(
                file.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
        } catch (failure: Throwable) {
            throw IOException("Não foi possível abrir o ficheiro SQLite.", failure)
        }

        database.use {
            val integrityResults = it.rawQuery(
                "PRAGMA integrity_check",
                null
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(cursor.getString(0))
                    }
                }
            }

            if (integrityResults.isEmpty() ||
                integrityResults.any { result -> !result.equals("ok", ignoreCase = true) }
            ) {
                throw IOException(
                    "A verificação de integridade SQLite falhou: " +
                        integrityResults.joinToString("; ").ifEmpty { "sem resultado" }
                )
            }

            val version = it.rawQuery(
                "PRAGMA user_version",
                null
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else -1
            }

            if (version !in SUPPORTED_DATABASE_VERSIONS) {
                throw IOException(
                    "Versão incompatível. Suportadas: ${SUPPORTED_DATABASE_VERSIONS.sorted()}; encontrada: $version."
                )
            }
        }
    }

    private fun removeDatabaseSidecars(file: File) {
        val parent = file.parentFile
            ?: throw IOException("Diretório da base de dados inválido.")

        val walFile = File(parent, file.name + "-wal")
        val shmFile = File(parent, file.name + "-shm")

        if (walFile.exists() && !walFile.delete()) {
            throw IOException("Não foi possível remover o ficheiro WAL.")
        }

        if (shmFile.exists() && !shmFile.delete()) {
            throw IOException("Não foi possível remover o ficheiro SHM.")
        }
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

    companion object {
        private val SUPPORTED_DATABASE_VERSIONS = setOf(9, 10)
    }
}
