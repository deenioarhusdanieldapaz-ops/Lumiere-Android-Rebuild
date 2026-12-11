package app.lumiere.lifemanager.security

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lumiere.lifemanager.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SecurityKeyDaoInstrumentedTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: SecurityKeyDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
        dao = database.securityKeyDao()
    }

    @After
    fun tearDown() {
        if (::database.isInitialized) {
            database.close()
        }
    }

    @Test
    fun insertedEnvelopeCanBeReadWithoutChangingBytes(): Unit = runBlocking {
        val original = key("key-a", version = 1)
        dao.insertSecurityKey(original)

        val recovered = dao.getSecurityKey("key-a")

        assertEquals(original.keyId, recovered?.keyId)
        assertEquals(original.wrappingKeyVersion, recovered?.wrappingKeyVersion)
        assertArrayEquals(original.nonce, recovered?.nonce)
        assertArrayEquals(original.encryptedKey, recovered?.encryptedKey)
    }

    @Test
    fun cursorPaginationDoesNotSkipRemainingSourceKeys(): Unit = runBlocking {
        dao.insertSecurityKey(key("key-a", version = 1))
        dao.insertSecurityKey(key("key-b", version = 1))
        dao.insertSecurityKey(key("key-c", version = 1))
        dao.insertSecurityKey(key("key-d", version = 2))
        dao.insertSecurityKey(key("key-e", version = 1, status = "RETIRED"))

        val firstPage = dao.getNextActiveKeysForVersion(
            version = 1,
            afterKeyId = null,
            limit = 2
        )
        val secondPage = dao.getNextActiveKeysForVersion(
            version = 1,
            afterKeyId = firstPage.last().keyId,
            limit = 2
        )

        assertEquals(listOf("key-a", "key-b"), firstPage.map { it.keyId })
        assertEquals(listOf("key-c"), secondPage.map { it.keyId })
        assertEquals(3, dao.countActiveKeysForVersion(1))
    }

    @Test
    fun envelopeAndRotationProgressArePersistedTogether(): Unit = runBlocking {
        val original = key("key-a", version = 1)
        dao.insertSecurityKey(original)

        val rotation = KeyRotationEntity(
            operationId = "rotation-1",
            sourceVersion = 1,
            targetVersion = 2,
            status = "IN_PROGRESS",
            totalEnvelopeCount = 1,
            processedEnvelopeCount = 1,
            startedAtEpochMillis = 100L,
            updatedAtEpochMillis = 200L,
            lastProcessedKeyId = "key-a"
        )

        dao.insertRotation(
            rotation.copy(
                processedEnvelopeCount = 0,
                lastProcessedKeyId = null
            )
        )

        val rewrapped = original.copy(
            wrappingKeyVersion = 2,
            nonce = byteArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1, 0, 1, 2),
            encryptedKey = byteArrayOf(4, 3, 2, 1, 9, 8, 7, 6)
        )

        dao.persistRotationProgress(rewrapped, rotation)

        assertEquals(2, dao.getSecurityKey("key-a")?.wrappingKeyVersion)
        assertEquals(
            "key-a",
            dao.getRotation("rotation-1")?.lastProcessedKeyId
        )
        assertEquals(0, dao.countActiveKeysForVersion(1))
        assertEquals(1, dao.countActiveKeysForVersion(2))
    }

    @Test
    fun staleEnvelopeCannotAdvanceRotationProgress(): Unit = runBlocking {
        dao.insertSecurityKey(key("key-a", version = 3))

        val attemptedUpdate = key("key-a", version = 2)
        val rotation = KeyRotationEntity(
            operationId = "rotation-stale",
            sourceVersion = 1,
            targetVersion = 2,
            status = "IN_PROGRESS",
            totalEnvelopeCount = 1,
            processedEnvelopeCount = 1,
            startedAtEpochMillis = 100L,
            updatedAtEpochMillis = 200L,
            lastProcessedKeyId = "key-a"
        )

        dao.insertRotation(
            rotation.copy(
                processedEnvelopeCount = 0,
                lastProcessedKeyId = null
            )
        )

        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                dao.persistRotationProgress(attemptedUpdate, rotation)
            }
        }

        assertEquals(3, dao.getSecurityKey("key-a")?.wrappingKeyVersion)
        assertEquals(
            0,
            dao.getRotation("rotation-stale")?.processedEnvelopeCount
        )
        assertEquals(
            "IN_PROGRESS",
            dao.getRotation("rotation-stale")?.status
        )
    }

    @Test
    fun unfinishedRotationsAreObservableForRecovery(): Unit = runBlocking {
        dao.insertRotation(
            rotation("rotation-pending", "PENDING")
        )
        dao.insertRotation(
            rotation("rotation-running", "IN_PROGRESS")
        )
        dao.insertRotation(
            rotation("rotation-complete", "COMPLETED")
        )

        val unfinished = dao.observeUnfinishedRotations().first()

        assertEquals(
            setOf("rotation-pending", "rotation-running"),
            unfinished.map { it.operationId }.toSet()
        )
    }

    @Test
    fun staleRotationSnapshotsCannotChangeTransitionStates(): Unit = runBlocking {
        dao.insertRotation(rotation("rotation-resume-stale", "PENDING"))
        dao.insertRotation(rotation("rotation-pause-stale", "IN_PROGRESS"))
        dao.insertRotation(rotation("rotation-complete-stale", "IN_PROGRESS"))

        val resumeRows = dao.resumeRotationIfUnchanged(
            operationId = "rotation-resume-stale",
            sourceVersion = 1,
            targetVersion = 2,
            expectedStatus = "PENDING",
            totalEnvelopeCount = 0,
            expectedProcessedCount = 1,
            expectedLastProcessedKeyId = null,
            updatedAtEpochMillis = 200L
        )

        val pauseRows = dao.pauseRotationIfUnchanged(
            operationId = "rotation-pause-stale",
            sourceVersion = 1,
            targetVersion = 2,
            totalEnvelopeCount = 0,
            expectedProcessedCount = 1,
            expectedLastProcessedKeyId = null,
            updatedAtEpochMillis = 200L,
            lastErrorCode = "TEST_ERROR"
        )

        val completeRows = dao.completeRotationIfUnchanged(
            operationId = "rotation-complete-stale",
            sourceVersion = 1,
            targetVersion = 2,
            totalEnvelopeCount = 0,
            expectedProcessedCount = 1,
            expectedLastProcessedKeyId = null,
            updatedAtEpochMillis = 200L
        )

        assertEquals(0, resumeRows)
        assertEquals(0, pauseRows)
        assertEquals(0, completeRows)

        assertEquals(
            "PENDING",
            dao.getRotation("rotation-resume-stale")?.status
        )
        assertEquals(
            "IN_PROGRESS",
            dao.getRotation("rotation-pause-stale")?.status
        )
        assertEquals(
            "IN_PROGRESS",
            dao.getRotation("rotation-complete-stale")?.status
        )

        assertEquals(
            0,
            dao.getRotation("rotation-resume-stale")?.processedEnvelopeCount
        )
        assertEquals(
            0,
            dao.getRotation("rotation-pause-stale")?.processedEnvelopeCount
        )
        assertEquals(
            0,
            dao.getRotation("rotation-complete-stale")?.processedEnvelopeCount
        )
    }

    private fun key(
        id: String,
        version: Int,
        status: String = "ACTIVE"
    ) = SecurityKeyEntity(
        keyId = id,
        formatVersion = 1,
        wrappingKeyVersion = version,
        purpose = "TEST",
        nonce = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12),
        encryptedKey = byteArrayOf(10, 20, 30, 40, 50, 60, 70, 80),
        status = status,
        createdAtEpochMillis = 100L,
        updatedAtEpochMillis = 100L
    )

    private fun rotation(
        id: String,
        status: String
    ) = KeyRotationEntity(
        operationId = id,
        sourceVersion = 1,
        targetVersion = 2,
        status = status,
        totalEnvelopeCount = 0,
        processedEnvelopeCount = 0,
        startedAtEpochMillis = 100L,
        updatedAtEpochMillis = 100L
    )
}
