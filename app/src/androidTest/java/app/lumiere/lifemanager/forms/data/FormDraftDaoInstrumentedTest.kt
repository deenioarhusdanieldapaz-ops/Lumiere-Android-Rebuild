package app.lumiere.lifemanager.forms.data

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lumiere.lifemanager.AppDatabase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
        val entity = draft("draft-1").copy(expiresAtEpochMillis = 200L)
        assertTrue(insert(entity) > 0L)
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
        assertTrue(insert(original) > 0L)
        val conflicting = original.copy(
            ciphertext = ByteArray(16) { 9 },
            updatedAtEpochMillis = 150L
        )
        assertTrue(insert(conflicting) <= 0L)
        assertEquals(
            original.ciphertext.toList(),
            dao.findByIdentity("draft-insert", "module-a", "form-a")?.ciphertext?.toList()
        )
    }

    @Test
    fun compareAndSetAllowsOnlyOneWriterAndCannotResurrectDiscardedDraft(): Unit = runBlocking {
        val original = draft("draft-cas")
        assertTrue(insert(original) > 0L)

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

        val startWriters = CompletableDeferred<Unit>()
        val writers = listOf(firstUpdate, competingUpdate).map { replacement ->
            async(Dispatchers.IO) {
                startWriters.await()
                dao.updateFromSnapshot(replacement, original, now = 110L)
            }
        }
        startWriters.complete(Unit)
        val writerResults = writers.awaitAll()
        assertEquals(1, writerResults.count { it == 1 })
        assertEquals(1, writerResults.count { it == 0 })
        val storedAfterWriters =
            dao.findByIdentity("draft-cas", "module-a", "form-a")
        assertTrue(
            storedAfterWriters?.ciphertext?.contentEquals(firstUpdate.ciphertext) == true ||
                storedAfterWriters?.ciphertext?.contentEquals(competingUpdate.ciphertext) == true
        )

        val discardStart = CompletableDeferred<Unit>()
        val staleUpdate = async(Dispatchers.IO) {
            discardStart.await()
            dao.updateFromSnapshot(competingUpdate, storedAfterWriters!!, now = 130L)
        }
        val concurrentDiscard = async(Dispatchers.IO) {
            discardStart.await()
            dao.deleteExplicitly("draft-cas", "module-a", "form-a")
        }
        discardStart.complete(Unit)
        val staleResult = staleUpdate.await()
        assertTrue(staleResult == 0 || staleResult == 1)
        assertEquals(1, concurrentDiscard.await())
        assertTrue(dao.findByIdentity("draft-cas", "module-a", "form-a") == null)

        val transactionRead = CompletableDeferred<Unit>()
        val allowTransactionalInsert = CompletableDeferred<Unit>()
        val transactionalCreate = async(Dispatchers.IO) {
            database.withTransaction {
                assertTrue(dao.findByIdForWrite("draft-transaction-race") == null)
                transactionRead.complete(Unit)
                allowTransactionalInsert.await()
                dao.insertActiveIfAbsent(
                    draftId = "draft-transaction-race",
                    moduleId = "module-a",
                    formId = "form-a",
                    schemaVersion = 1,
                    mode = "QUICK",
                    privacyLevel = "L1",
                    keyId = "key-transaction-race",
                    payloadFormatVersion = 1,
                    nonce = ByteArray(12),
                    ciphertext = ByteArray(24),
                    createdAtEpochMillis = 100L,
                    updatedAtEpochMillis = 100L,
                    expiresAtEpochMillis = 500L,
                    status = "ACTIVE"
                )
            }
        }
        transactionRead.await()
        val discardDuringCreate = async(Dispatchers.IO) {
            dao.deleteExplicitly("draft-transaction-race", "module-a", "form-a")
        }
        allowTransactionalInsert.complete(Unit)
        assertTrue(transactionalCreate.await() > 0L)
        assertEquals(1, discardDuringCreate.await())
        assertTrue(
            dao.findByIdentity(
                "draft-transaction-race",
                "module-a",
                "form-a"
            ) == null
        )
    }

    private suspend fun insert(entity: FormDraftEntity): Long =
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
        assertTrue(insert(draft("draft-forged-submitted").copy(status = "SUBMITTED")) <= 0L)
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
