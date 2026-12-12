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
    fun draftCanBeSavedExpiredSubmittedAndExplicitlyDiscarded(): Unit = runBlocking {
        val entity = FormDraftEntity(
            draftId = "draft-1",
            moduleId = "module-a",
            formId = "form-a",
            schemaVersion = 1,
            mode = "QUICK",
            privacyLevel = "L1",
            keyId = "key-1",
            payloadFormatVersion = 1,
            nonce = ByteArray(12) { it.toByte() },
            ciphertext = ByteArray(32) { (it + 1).toByte() },
            createdAtEpochMillis = 100L,
            updatedAtEpochMillis = 100L,
            expiresAtEpochMillis = 200L,
            status = "ACTIVE"
        )
        dao.save(entity)
        assertEquals(entity.draftId, dao.findByIdentity("draft-1", "module-a", "form-a")?.draftId)
        assertTrue(dao.findByIdentity("draft-1", "module-b", "form-a") == null)
        assertTrue(dao.findByIdentity("draft-1", "module-a", "form-b") == null)
        assertEquals(1, dao.expireDue(201L))
        assertEquals("EXPIRED", dao.findByIdentity("draft-1", "module-a", "form-a")?.status)
        assertEquals(0, dao.markSubmitted("draft-1", "module-b", "form-a", 202L))
        assertEquals(0, dao.deleteExplicitly("draft-1", "module-b", "form-a"))
        assertEquals(1, dao.deleteExplicitly("draft-1", "module-a", "form-a"))
        assertTrue(dao.findByIdentity("draft-1", "module-a", "form-a") == null)
    }

    @Test
    fun activeDraftCanOnlyBecomeSubmittedThroughExplicitStateTransition(): Unit = runBlocking {
        dao.save(
            FormDraftEntity(
                draftId = "draft-2",
                moduleId = "module-a",
                formId = "form-a",
                schemaVersion = 1,
                mode = "FULL",
                privacyLevel = "L2",
                keyId = "key-2",
                payloadFormatVersion = 1,
                nonce = ByteArray(12),
                ciphertext = ByteArray(16),
                createdAtEpochMillis = 100L,
                updatedAtEpochMillis = 100L,
                expiresAtEpochMillis = 500L,
                status = "ACTIVE"
            )
        )
        assertEquals(0, dao.markSubmitted("draft-2", "module-b", "form-a", 300L))
        assertEquals("ACTIVE", dao.findByIdentity("draft-2", "module-a", "form-a")?.status)
        assertEquals(1, dao.markSubmitted("draft-2", "module-a", "form-a", 301L))
        assertEquals("SUBMITTED", dao.findByIdentity("draft-2", "module-a", "form-a")?.status)
        assertEquals(0, dao.markSubmitted("draft-2", "module-a", "form-a", 302L))
    }
}
