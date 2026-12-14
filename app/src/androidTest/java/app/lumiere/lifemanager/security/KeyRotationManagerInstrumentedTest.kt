package app.lumiere.lifemanager.security

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lumiere.lifemanager.AppDatabase
import app.lumiere.lifemanager.LumiereApplication
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeyRotationManagerInstrumentedTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: SecurityKeyDao
    private lateinit var keyManagement: KeyManagement
    private lateinit var manager: KeyRotationManager
    private lateinit var aliasPrefix: String

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        database = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).allowMainThreadQueries().build()

        dao = database.securityKeyDao()

        aliasPrefix = "lumiere.test.rotation.${UUID.randomUUID()}"
        keyManagement = KeyManagement(aliasPrefix)
        manager = KeyRotationManager(dao, keyManagement)

        keyManagement.createMasterKey(1)
    }

    @After
    fun tearDown() {
        if (::database.isInitialized) {
            database.close()
        }

        // Limpeza exclusiva das chaves criadas por este teste.
        // Não representa uma operação disponível na aplicação.
        if (::aliasPrefix.isInitialized) {
            val keyStore = KeyStore.getInstance("AndroidKeyStore")
            keyStore.load(null)

            val aliases = keyStore.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                if (alias.startsWith("$aliasPrefix.")) {
                    keyStore.deleteEntry(alias)
                }
            }
        }
    }

    @Test
    fun rotationCountsEnvelopesInsideStartTransaction(): Unit = runBlocking {
        manager.createDataKey("TEST_A")
        manager.createDataKey("TEST_B")

        val rotation = manager.startRotation(2)

        assertEquals(2, rotation.totalEnvelopeCount)
        assertEquals(0, rotation.processedEnvelopeCount)
        assertEquals("PENDING", rotation.status)
    }

    @Test
    fun newDataKeyCreationIsBlockedDuringPendingRotation(): Unit = runBlocking {
        manager.createDataKey("TEST_BEFORE_ROTATION")
        manager.startRotation(2)

        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                manager.createDataKey("TEST_DURING_ROTATION")
            }
        }

        assertEquals(1, dao.countActiveKeysForVersion(1))
        assertEquals(0, dao.countActiveKeysForVersion(2))
    }

    @Test
    fun rotationPreservesOriginalDataKey(): Unit = runBlocking {
        val generated = manager.createDataKey("TEST_PRESERVATION")
        val originalKeyBytes = generated.key.encoded.copyOf()

        val rotation = manager.startRotation(2)
        val completed = manager.resumeRotation(
            operationId = rotation.operationId,
            batchSize = 1
        )

        assertEquals("COMPLETED", completed.status)
        assertEquals(1, completed.totalEnvelopeCount)
        assertEquals(1, completed.processedEnvelopeCount)

        val stored = dao.getSecurityKey(generated.envelope.keyId)
            ?: error("O envelope não foi encontrado depois da rotação.")

        assertEquals(2, stored.wrappingKeyVersion)

        val rotatedEnvelope = WrappedKeyEnvelope(
            formatVersion = stored.formatVersion,
            keyId = stored.keyId,
            wrappingKeyVersion = stored.wrappingKeyVersion,
            purpose = stored.purpose,
            nonce = stored.nonce,
            encryptedKey = stored.encryptedKey
        )

        val newMasterKey = keyManagement.getExistingMasterKey(2)
            ?: error("A chave mestra de destino não existe.")

        val recoveredKey = KeyEnvelope.unwrap(
            rotatedEnvelope,
            newMasterKey
        )

        assertArrayEquals(originalKeyBytes, recoveredKey.encoded)
    }

    @Test
    fun pausedRotationCanResumeAndPreserveOriginalDataKey(): Unit = runBlocking {
        val generated = manager.createDataKey("TEST_PAUSED_RECOVERY")
        val originalKeyBytes = generated.key.encoded.copyOf()
        val rotation = manager.startRotation(2)

        val resumedRows = dao.resumeRotationIfUnchanged(
            operationId = rotation.operationId,
            sourceVersion = rotation.sourceVersion,
            targetVersion = rotation.targetVersion,
            expectedStatus = "PENDING",
            totalEnvelopeCount = rotation.totalEnvelopeCount,
            expectedProcessedCount = 0,
            expectedLastProcessedKeyId = null,
            updatedAtEpochMillis = 200L
        )
        assertEquals(1, resumedRows)

        val pausedRows = dao.pauseRotationIfUnchanged(
            operationId = rotation.operationId,
            sourceVersion = rotation.sourceVersion,
            targetVersion = rotation.targetVersion,
            totalEnvelopeCount = rotation.totalEnvelopeCount,
            expectedProcessedCount = 0,
            expectedLastProcessedKeyId = null,
            updatedAtEpochMillis = 300L,
            lastErrorCode = "SIMULATED_INTERRUPTION"
        )
        assertEquals(1, pausedRows)
        assertEquals(
            "PAUSED",
            dao.getRotation(rotation.operationId)?.status
        )

        val completed = manager.resumeRotation(rotation.operationId)

        assertEquals("COMPLETED", completed.status)
        assertEquals(1, completed.totalEnvelopeCount)
        assertEquals(1, completed.processedEnvelopeCount)

        val stored = dao.getSecurityKey(generated.envelope.keyId)
            ?: error("O envelope não foi encontrado depois da recuperação.")

        assertEquals(2, stored.wrappingKeyVersion)

        val rotatedEnvelope = WrappedKeyEnvelope(
            formatVersion = stored.formatVersion,
            keyId = stored.keyId,
            wrappingKeyVersion = stored.wrappingKeyVersion,
            purpose = stored.purpose,
            nonce = stored.nonce,
            encryptedKey = stored.encryptedKey
        )

        val newMasterKey = keyManagement.getExistingMasterKey(2)
            ?: error("A chave mestra de destino não existe.")

        val recoveredKey = KeyEnvelope.unwrap(
            rotatedEnvelope,
            newMasterKey
        )

        assertArrayEquals(originalKeyBytes, recoveredKey.encoded)
    }


    @Test
    fun rejectedConcurrentRotationDoesNotProvisionUnusedMasterKey(): Unit = runBlocking {
        manager.startRotation(2)

        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                manager.startRotation(3)
            }
        }

        assertFalse(
            "A chave mestra de destino não deve ser criada quando a rotação é recusada.",
            keyManagement.hasMasterKey(3)
        )
        assertEquals(1, dao.countUnfinishedRotations())
    }

    @Test
    fun emptyRotationCompletesWithoutProcessingEnvelopes(): Unit = runBlocking {
        val rotation = manager.startRotation(2)

        assertEquals(0, rotation.totalEnvelopeCount)

        val completed = manager.resumeRotation(rotation.operationId)

        assertEquals("COMPLETED", completed.status)
        assertEquals(0, completed.totalEnvelopeCount)
        assertEquals(0, completed.processedEnvelopeCount)
        assertEquals(0, dao.countActiveKeysForVersion(1))
    }

    @Test
    fun createDataKeyWaitsForMaintenanceAndUsesActiveSessionDao(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val application = context.applicationContext as LumiereApplication
        val lifecycleManager = application.databaseLifecycleManager

        val expectedActiveVersion = lifecycleManager.withOperation { session ->
            session.database.securityKeyDao()
                .getLatestCompletedTargetVersion() ?: 1
        }

        // Chave criada exclusivamente para este teste.
        // Não altera a política de criação de chaves em produção.
        val isolatedKeyManagement =
            KeyManagement("$aliasPrefix.session")

        isolatedKeyManagement.createMasterKey(expectedActiveVersion)

        val sessionManager = KeyRotationManager(
            dao = dao,
            keyManagement = isolatedKeyManagement,
            lifecycleManager = lifecycleManager
        )

        val maintenanceEntered = CompletableDeferred<Unit>()
        val releaseMaintenance = CompletableDeferred<Unit>()

        val maintenance = async(start = CoroutineStart.UNDISPATCHED) {
            lifecycleManager.withExclusiveMaintenance {
                maintenanceEntered.complete(Unit)
                releaseMaintenance.await()
            }
        }

        withTimeout(5_000L) {
            maintenanceEntered.await()
        }

        val creation = async(start = CoroutineStart.UNDISPATCHED) {
            sessionManager.createDataKey("TEST_ACTIVE_SESSION")
        }

        try {
            assertFalse(
                "A criação deveria aguardar a manutenção exclusiva.",
                creation.isCompleted
            )
        } finally {
            releaseMaintenance.complete(Unit)
        }

        maintenance.await()

        val generated = withTimeout(5_000L) {
            creation.await()
        }

        assertEquals(
            expectedActiveVersion,
            generated.envelope.wrappingKeyVersion
        )

        val activeStored = lifecycleManager.withOperation { session ->
            session.database.securityKeyDao()
                .getSecurityKey(generated.envelope.keyId)
        }

        assertTrue(
            "A chave deveria estar guardada na base de dados da sessão ativa.",
            activeStored != null
        )

        assertEquals(
            expectedActiveVersion,
            activeStored?.wrappingKeyVersion
        )

        assertEquals(
            "A chave não deveria ter sido inserida na base em memória do teste.",
            null,
            dao.getSecurityKey(generated.envelope.keyId)
        )
    }


    @Test
    fun dataKeyCanBeRecoveredByIdentifierAndPurposeAfterRotation(): Unit = runBlocking {
        val generated = manager.createDataKey("FORM_DRAFTS_TEST")
        val originalBytes = generated.key.encoded.copyOf()
        val rotation = manager.startRotation(2)
        manager.resumeRotation(rotation.operationId)

        val recovered = manager.getDataKey(generated.keyId, "FORM_DRAFTS_TEST")
        assertArrayEquals(originalBytes, recovered.key.encoded)
        assertEquals(generated.keyId, recovered.keyId)

        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                manager.getDataKey(generated.keyId, "OTHER_PURPOSE")
            }
        }
    }

    @Test
    fun actualCoroutineCancellationPausesRotationAndAllowsResume(): Unit = runBlocking {
        val generated = manager.createDataKey("TEST_REAL_CANCELLATION")
        val originalBytes = generated.key.encoded.copyOf()
        val rotation = manager.startRotation(2)
        var clockCalls = 0
        var rotatingJob: Job? = null
        val cancellingManager = KeyRotationManager(
            dao = dao,
            keyManagement = keyManagement,
            clock = {
                clockCalls += 1
                if (clockCalls == 2) rotatingJob?.cancel()
                System.currentTimeMillis()
            }
        )
        val operation = async {
            rotatingJob = currentCoroutineContext()[Job]
            cancellingManager.resumeRotation(rotation.operationId, batchSize = 1)
        }
        try {
            operation.await()
            throw AssertionError("A operação deveria ter sido cancelada.")
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            // Cancelamento real do Job da coroutine.
        }
        val paused = dao.getRotation(rotation.operationId)
        assertEquals("PAUSED", paused?.status)
        assertEquals("CANCELLED", paused?.lastErrorCode)
        val completed = manager.resumeRotation(rotation.operationId, batchSize = 1)
        assertEquals("COMPLETED", completed.status)
        val recovered = manager.getDataKey(generated.keyId, "TEST_REAL_CANCELLATION")
        assertArrayEquals(originalBytes, recovered.key.encoded)
    }

    @Test
    fun missingInitialMasterKeyIsProvisionedOnlyForEmptyKeyHistory(): Unit = runBlocking {
        val isolatedAlias = "$aliasPrefix.first-use"
        val isolatedManagement = KeyManagement(isolatedAlias)
        val isolatedManager = KeyRotationManager(dao, isolatedManagement)

        val first = isolatedManager.createDataKey("FORM_DRAFTS_TEST")
        assertTrue(isolatedManagement.hasMasterKey(1))
        assertEquals("FORM_DRAFTS_TEST", dao.getSecurityKey(first.keyId)?.purpose)

        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.deleteEntry("$isolatedAlias.v1")

        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                isolatedManager.createDataKey("FORM_DRAFTS_TEST")
            }
        }
    }

}
