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

        // Lê a versão real da base ativa, sem alterar os seus dados.
        val expectedActiveVersion = lifecycleManager.withOperation { session ->
            session.database.securityKeyDao()
                .getLatestCompletedTargetVersion() ?: 1
        }

        val fallbackVersion = expectedActiveVersion + 1
        check(fallbackVersion > expectedActiveVersion) {
            "Não foi possível criar uma versão de teste distinta."
        }

        // Este registo existe apenas na base de dados em memória do teste.
        dao.insertRotation(
            KeyRotationEntity(
                operationId = UUID.randomUUID().toString(),
                sourceVersion = expectedActiveVersion,
                targetVersion = fallbackVersion,
                status = "COMPLETED",
                totalEnvelopeCount = 0,
                processedEnvelopeCount = 0,
                startedAtEpochMillis = 1L,
                updatedAtEpochMillis = 1L
            )
        )

        // Prefixo separado, sem criar qualquer chave mestra.
        val isolatedKeyManagement = KeyManagement("$aliasPrefix.session")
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

        val failure = try {
            withTimeout(5_000L) {
                creation.await()
            }
            null
        } catch (error: IllegalStateException) {
            error
        }

        assertTrue(
            "O DAO utilizado não corresponde à sessão ativa. " +
                "Esperava-se a versão $expectedActiveVersion, " +
                "mas o resultado foi: ${failure?.message}",
            failure?.message?.contains("versão $expectedActiveVersion") == true
        )
    }

}
