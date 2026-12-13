package app.lumiere.lifemanager.forms.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lumiere.lifemanager.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FormDraftDaoInstrumentedTest {
    private lateinit var database: AppDatabase
    private lateinit var dao: FormDraftDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.formDraftDao()
    }

    @After
    fun tearDown() {
        if (::database.isInitialized) database.close()
    }

    @Test
    fun draftCanBeInsertedExpiredAndExplicitlyDiscarded(): Unit = runBlocking {
        val entity = draft("draft-1")
        assertEquals(1, insert(entity))
        assertEquals(entity.draftId, dao.findByIdentity("draft-1", "module-a", "form-a")?.draftId)
        assertTrue(dao.findByIdentity("draft-1", "module-b", "form-a") == null)
        assertTrue(dao.findByIdentity("draft-1", "module-a", "form-b") == null)
        assertEquals(1, dao.expireDue(201L))
        assertEquals("EXPIRED", dao.findByIdentity("draft-1", "module-a", "form-a")?.status)
        assertEquals(0, dao.deleteExplicitly("draft-1", "module-b", "form-a"))
        assertEquals(1, dao.deleteExplicitly("draft-1", "module-a", "form-a"))
        assertTrue(dao.findByIdentity("draft-1", "module-a", "form-a") == null)
    }

    @Test
    fun insertConflictNeverReplacesExistingDraft(): Unit = runBlocking {
        val original = draft("draft-insert")
        assertEquals(1, insert(original))
        val conflicting = original.copy(
            ciphertext = ByteArray(16) { 9 },
            updatedAtEpochMillis = 150L
        )
        assertEquals(0, insert(conflicting))
        assertEquals(
            original.ciphertext.toList(),
            dao.findByIdentity("draft-insert", "module-a", "form-a")?.ciphertext?.toList()
        )
    }

    @Test
    fun compareAndSetAllowsOnlyOneWriterAndCannotResurrectDiscardedDraft(): Unit = runBlocking {
        val original = draft("draft-cas")
        assertTrue(dao.insertIfAbsent(original) > 0L)

        val firstUpdate = original.copy(
            nonce = ByteArray(12) { 1 },
            ciphertext = ByteArray(24) { 2 },
            updatedAtEpochMillis = 120L
        )
        val competingUpdate = original.copy(
            nonce = ByteArray(12) { 3 },
            ciphertext = ByteArray(24) { 4 },
            updatedAtEpochMillis = 120L
        )

        assertEquals(1, dao.updateFromSnapshot(firstUpdate, original, now = 110L))
        assertEquals(0, dao.updateFromSnapshot(competingUpdate, original, now = 110L))
        assertEquals(
            firstUpdate.ciphertext.toList(),
            dao.findByIdentity("draft-cas", "module-a", "form-a")?.ciphertext?.toList()
        )

        assertEquals(1, dao.deleteExplicitly("draft-cas", "module-a", "form-a"))
        assertEquals(0, dao.updateFromSnapshot(
            competingUpdate,
            firstUpdate,
            now = 130L
        ))
        assertTrue(dao.findByIdentity("draft-cas", "module-a", "form-a") == null)
    }

    private suspend fun insert(entity: FormDraftEntity): Int =
        dao.insertActiveIfAbsent(
            draftId = entity.draftId,
            moduleId = entity.moduleId,
            formId = entity.formId,
            schemaVersion = entity.schemaVersion,
            mode = entity.mode,
            privacyLevel = entity.privacyLevel,
            keyId = entity.keyId,
            payloadFormatVersion = entity.payloadFormatVersion,
            nonce = entity.nonce,
            ciphertext = entity.ciphertext,
            createdAtEpochMillis = entity.createdAtEpochMillis,
            updatedAtEpochMillis = entity.updatedAtEpochMillis,
            expiresAtEpochMillis = entity.expiresAtEpochMillis,
            status = entity.status
        )

    @Test
    fun daoCannotInsertSubmittedDraft(): Unit = runBlocking {
        assertEquals(0, insert(draft("draft-forged-submitted").copy(status = "SUBMITTED")))
        assertTrue(
            dao.findByIdentity(
                "draft-forged-submitted",
                "module-a",
                "form-a"
            ) == null
        )
    }

    private suspend fun FormDraftDao.updateFromSnapshot(
        replacement: FormDraftEntity,
        expected: FormDraftEntity,
        now: Long
    ): Int = updateIfUnchanged(
        draftId = replacement.draftId,
        moduleId = replacement.moduleId,
        formId = replacement.formId,
        schemaVersion = replacement.schemaVersion,
        mode = replacement.mode,
        privacyLevel = replacement.privacyLevel,
        keyId = replacement.keyId,
        payloadFormatVersion = replacement.payloadFormatVersion,
        nonce = replacement.nonce,
        ciphertext = replacement.ciphertext,
        updatedAtEpochMillis = replacement.updatedAtEpochMillis,
        expiresAtEpochMillis = replacement.expiresAtEpochMillis,
        nowEpochMillis = now,
        expectedCreatedAtEpochMillis = expected.createdAtEpochMillis,
        expectedUpdatedAtEpochMillis = expected.updatedAtEpochMillis,
        expectedKeyId = expected.keyId,
        expectedNonce = expected.nonce,
        expectedCiphertext = expected.ciphertext
    )

    private fun draft(draftId: String) = FormDraftEntity(
        draftId = draftId,
        moduleId = "module-a",
        formId = "form-a",
        schemaVersion = 1,
        mode = "QUICK",
        privacyLevel = "L1",
        keyId = "key-$draftId",
        payloadFormatVersion = 1,
        nonce = ByteArray(12) { it.toByte() },
        ciphertext = ByteArray(32) { (it + 1).toByte() },
        createdAtEpochMillis = 100L,
        updatedAtEpochMillis = 100L,
        expiresAtEpochMillis = 500L,
        status = "ACTIVE"
    )
}
