package app.lumiere.lifemanager

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FormDraftMigrationInstrumentedTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "form-draft-migration-v9-test.db"

    @After
    fun cleanUp() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun migrationNineToTenAddsOnlyDraftStorageAndPreservesExistingData() {
        context.deleteDatabase(databaseName)
        val file: File = context.getDatabasePath(databaseName)
        LegacyDatabaseSchemaV9.create(file, "preserved-action")

        val database = Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            databaseName
        ).addMigrations(AppDatabase.MIGRATION_9_10).build()

        try {
            val sqlite = database.openHelper.writableDatabase
            assertEquals(10, sqlite.version)
            sqlite.query(
                "SELECT state, actionVersion, dataRevision FROM action_states WHERE actionId = ?",
                arrayOf("preserved-action")
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("LEGACY_STATE", cursor.getString(0))
                assertEquals(4L, cursor.getLong(1))
                assertEquals(8L, cursor.getLong(2))
            }
            sqlite.query(
                "PRAGMA table_info(form_drafts)"
            ).use { cursor ->
                val columns = mutableSetOf<String>()
                while (cursor.moveToNext()) columns += cursor.getString(1)
                assertEquals(
                    setOf(
                        "draftId", "moduleId", "formId", "schemaVersion", "mode",
                        "privacyLevel", "keyId", "payloadFormatVersion", "nonce",
                        "ciphertext", "createdAtEpochMillis", "updatedAtEpochMillis",
                        "expiresAtEpochMillis", "status"
                    ),
                    columns
                )
            }
            for (index in listOf(
                "index_form_drafts_moduleId_status_updatedAtEpochMillis",
                "index_form_drafts_expiresAtEpochMillis_status"
            )) {
                sqlite.query(
                    "SELECT name FROM sqlite_master WHERE type = 'index' AND name = ?",
                    arrayOf(index)
                ).use { cursor -> assertTrue("Índice ausente: $index", cursor.moveToFirst()) }
            }
            sqlite.query("PRAGMA integrity_check").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("ok", cursor.getString(0))
            }
        } finally {
            database.close()
        }
    }
}
