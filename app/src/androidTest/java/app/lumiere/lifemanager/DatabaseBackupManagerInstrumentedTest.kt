package app.lumiere.lifemanager

import android.database.sqlite.SQLiteException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseBackupManagerInstrumentedTest {

    private lateinit var backupManager: DatabaseBackupManager
    private lateinit var cacheDirectory: File

    @Before
    fun setUp() {
        val context =
            InstrumentationRegistry.getInstrumentation().targetContext

        val application = context.applicationContext as LumiereApplication

        backupManager = application.databaseBackupManager
        cacheDirectory = context.cacheDir
    }

    @Test
    fun createBackupProducesValidDatabaseAndChecksum() = runBlocking {
        val result = backupManager.createBackup()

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

        backupManager.validateBackup(result.file)
    }

    @Test
    fun invalidFileIsRejectedAsBackup() = runBlocking {
        val invalidFile = File(
            cacheDirectory,
            "invalid-backup-${System.nanoTime()}.db"
        )

        try {
            invalidFile.writeText("Isto não é uma base de dados SQLite.")

            var rejected = false

            try {
                backupManager.validateBackup(invalidFile)
            } catch (_: IOException) {
                rejected = true
            } catch (_: SQLiteException) {
                rejected = true
            }

            assertTrue(
                "O gestor aceitou incorretamente um ficheiro inválido.",
                rejected
            )
        } finally {
            invalidFile.delete()
        }
    }
}
