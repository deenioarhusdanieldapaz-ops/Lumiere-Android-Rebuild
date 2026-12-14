package app.lumiere.lifemanager.forms.data

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lumiere.lifemanager.LumiereApplication
import app.lumiere.lifemanager.forms.domain.FormMode
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.forms.domain.FormValue
import java.security.GeneralSecurityException
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FormDraftRepositoryInstrumentedTest {

    private val application: LumiereApplication
        get() = ApplicationProvider.getApplicationContext<Context>()
            .applicationContext as LumiereApplication

    @Test
    fun encryptedDraftRoundTripsUpdatesAndEnforcesIdentity(): Unit = runBlocking {
        val repository = application.formDraftRepository
        val draftId = "repository-integration-roundtrip-${UUID.randomUUID()}"
        val now = System.currentTimeMillis()
        val original = payload("conteudo privado original")

        try {
            val saved = repository.saveDraft(
                draftId = draftId,
                moduleId = "module-test",
                formId = "form-test",
                schemaVersion = 1,
                mode = FormMode.QUICK,
                privacyLevel = FormPrivacyLevel.L1,
                payload = original,
                expiresAtEpochMillis = now + 10 * 60_000L
            )

            assertEquals("ACTIVE", saved.status)
            assertTrue(saved.ciphertext.size > 16)
            assertFalse(
                saved.ciphertext.toString(Charsets.ISO_8859_1)
                    .contains("conteudo privado original")
            )

            val loaded = repository.loadDraft(
                draftId = draftId,
                moduleId = "module-test",
                formId = "form-test",
                expectedSchemaVersion = 1
            )
            assertTrue(loaded is FormDraftLoadResult.Available)
            assertEquals(
                original.values,
                (loaded as FormDraftLoadResult.Available).payload.values
            )

            val updatedPayload = payload("conteudo privado atualizado")
            repository.saveDraft(
                draftId = draftId,
                moduleId = "module-test",
                formId = "form-test",
                schemaVersion = 1,
                mode = FormMode.QUICK,
                privacyLevel = FormPrivacyLevel.L1,
                payload = updatedPayload,
                expiresAtEpochMillis = now + 20 * 60_000L
            )
            val updated = repository.loadDraft(
                draftId = draftId,
                moduleId = "module-test",
                formId = "form-test",
                expectedSchemaVersion = 1
            )
            assertTrue(updated is FormDraftLoadResult.Available)
            assertEquals(
                updatedPayload.values,
                (updated as FormDraftLoadResult.Available).payload.values
            )

            assertEquals(
                FormDraftLoadResult.NotFound,
                repository.loadDraft(draftId, "other-module", "form-test")
            )
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking {
                    repository.saveDraft(
                        draftId = draftId,
                        moduleId = "other-module",
                        formId = "form-test",
                        schemaVersion = 1,
                        mode = FormMode.QUICK,
                        privacyLevel = FormPrivacyLevel.L1,
                        payload = payload("tentativa de substituicao"),
                        expiresAtEpochMillis = System.currentTimeMillis() + 10 * 60_000L
                    )
                }
            }

            assertTrue(repository.discardExplicitly(draftId, "module-test", "form-test"))
            assertEquals(
                FormDraftLoadResult.NotFound,
                repository.loadDraft(draftId, "module-test", "form-test")
            )
        } finally {
            repository.discardExplicitly(draftId, "module-test", "form-test")
        }
    }

    @Test
    fun encryptedDraftAndEnvelopeSurviveDatabaseBackupRestore(): Unit = runBlocking {
        val app = application
        val repository = app.formDraftRepository
        val draftId = "repository-backup-restore-${UUID.randomUUID()}"
        val backup = app.databaseBackupManager.createBackup(
            "draft-backup-restore-${UUID.randomUUID()}"
        )
        val expectedPayload = payload("rascunho recuperado depois do restauro")

        try {
            repository.saveDraft(
                draftId = draftId,
                moduleId = "module-backup",
                formId = "form-backup",
                schemaVersion = 1,
                mode = FormMode.QUICK,
                privacyLevel = FormPrivacyLevel.L1,
                payload = expectedPayload,
                expiresAtEpochMillis = System.currentTimeMillis() + 10 * 60_000L
            )

            // O backup é criado depois de gravar o rascunho, para incluir
            // tanto o ciphertext como o envelope DEK em security_keys.
            val refreshedBackup = app.databaseBackupManager.createBackup(
                "draft-backup-restore-content-${UUID.randomUUID()}"
            )

            try {
                assertTrue(
                    "O rascunho deveria existir antes de testar o restauro.",
                    repository.discardExplicitly(draftId, "module-backup", "form-backup")
                )

                app.databaseBackupManager.restoreBackup(refreshedBackup.file)

                val restored = repository.loadDraft(
                    draftId = draftId,
                    moduleId = "module-backup",
                    formId = "form-backup",
                    expectedSchemaVersion = 1
                )

                assertTrue(
                    "O rascunho cifrado não foi recuperado com o seu envelope.",
                    restored is FormDraftLoadResult.Available
                )
                assertEquals(
                    expectedPayload.values,
                    (restored as FormDraftLoadResult.Available).payload.values
                )
            } finally {
                refreshedBackup.file.delete()
            }
        } finally {
            repository.discardExplicitly(draftId, "module-backup", "form-backup")
            backup.file.delete()
        }
    }

    @Test
    fun authenticatedMetadataTamperingFailsClosed(): Unit = runBlocking {
        val app = application
        val repository = app.formDraftRepository
        val draftId = "repository-integration-tamper-${UUID.randomUUID()}"
        val now = System.currentTimeMillis()

        try {
            repository.saveDraft(
                draftId = draftId,
                moduleId = "module-test",
                formId = "form-test",
                schemaVersion = 1,
                mode = FormMode.QUICK,
                privacyLevel = FormPrivacyLevel.L1,
                payload = payload("nao revelar"),
                expiresAtEpochMillis = now + 10 * 60_000L
            )

            app.databaseLifecycleManager.withOperation { session ->
                session.database.openHelper.writableDatabase.execSQL(
                    "UPDATE form_drafts SET privacyLevel = ? WHERE draftId = ?",
                    arrayOf("L2", draftId)
                )
            }

            assertThrows(GeneralSecurityException::class.java) {
                runBlocking {
                    repository.loadDraft(
                        draftId = draftId,
                        moduleId = "module-test",
                        formId = "form-test"
                    )
                }
            }
        } finally {
            repository.discardExplicitly(draftId, "module-test", "form-test")
        }
    }

    @Test
    fun expiredDraftIsMarkedAndNeverRestored(): Unit = runBlocking {
        val app = application
        val repository = app.formDraftRepository
        val draftId = "repository-integration-expiry-${UUID.randomUUID()}"
        val now = System.currentTimeMillis()

        try {
            repository.saveDraft(
                draftId = draftId,
                moduleId = "module-test",
                formId = "form-test",
                schemaVersion = 1,
                mode = FormMode.QUICK,
                privacyLevel = FormPrivacyLevel.L1,
                payload = payload("rascunho expiravel"),
                expiresAtEpochMillis = now + 10 * 60_000L
            )

            app.databaseLifecycleManager.withOperation { session ->
                session.database.openHelper.writableDatabase.execSQL(
                    "UPDATE form_drafts SET expiresAtEpochMillis = ? WHERE draftId = ?",
                    arrayOf<Any?>(now - 1L, draftId)
                )
            }

            assertEquals(
                FormDraftLoadResult.Expired,
                repository.loadDraft(draftId, "module-test", "form-test")
            )
            val stored = app.databaseLifecycleManager.withOperation { session ->
                session.database.formDraftDao().findByIdentity(
                    draftId,
                    "module-test",
                    "form-test"
                )
            }
            assertNotNull(stored)
            assertEquals("EXPIRED", stored?.status)
        } finally {
            repository.discardExplicitly(draftId, "module-test", "form-test")
        }
    }

    @Test
    fun failedDraftInsertRollsBackNewDataKeyEnvelope(): Unit = runBlocking {
        val app = application
        val repository = app.formDraftRepository
        val draftId = "repository-integration-rollback-${UUID.randomUUID()}"
        val beforeCount = app.databaseLifecycleManager.withOperation { session ->
            session.database.securityKeyDao().countAllSecurityKeys()
        }

        try {
            app.databaseLifecycleManager.withOperation { session ->
                session.database.openHelper.writableDatabase.execSQL(
                    """CREATE TRIGGER fail_form_draft_insert
                       BEFORE INSERT ON form_drafts
                       BEGIN SELECT RAISE(ABORT, 'TEST_PERSISTENCE_FAILURE'); END"""
                )
            }

            assertThrows(SQLiteException::class.java) {
                runBlocking {
                    repository.saveDraft(
                        draftId = draftId,
                        moduleId = "module-test",
                        formId = "form-test",
                        schemaVersion = 1,
                        mode = FormMode.QUICK,
                        privacyLevel = FormPrivacyLevel.L1,
                        payload = payload("rollback"),
                        expiresAtEpochMillis = System.currentTimeMillis() + 10 * 60_000L
                    )
                }
            }

            val afterCount = app.databaseLifecycleManager.withOperation { session ->
                assertEquals(
                    null,
                    session.database.formDraftDao().findByIdentity(
                        draftId,
                        "module-test",
                        "form-test"
                    )
                )
                session.database.securityKeyDao().countAllSecurityKeys()
            }
            assertEquals(
                "O envelope DEK também deve ser revertido com a falha do rascunho.",
                beforeCount,
                afterCount
            )
        } finally {
            app.databaseLifecycleManager.withOperation { session ->
                session.database.openHelper.writableDatabase.execSQL(
                    "DROP TRIGGER IF EXISTS fail_form_draft_insert"
                )
            }
            repository.discardExplicitly(draftId, "module-test", "form-test")
        }
    }

    private fun payload(text: String) = FormDraftPayload(
        currentSectionIndex = 0,
        sessionStatus = "EDITING",
        values = mapOf("note" to FormValue.Text(text))
    )
}
