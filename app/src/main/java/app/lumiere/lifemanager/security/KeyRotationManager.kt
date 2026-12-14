package app.lumiere.lifemanager.security

import app.lumiere.lifemanager.DatabaseLifecycleManager

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordena a criação de envelopes e a rotação retomável.
 * Nunca elimina automaticamente a chave mestra antiga.
 */
class KeyRotationManager(
    private val dao: SecurityKeyDao,
    private val keyManagement: KeyManagement,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val lifecycleManager: DatabaseLifecycleManager? = null
) {
    companion object {
        private val operationMutex = Mutex()
    }

    suspend fun createDataKey(purpose: String): GeneratedDataKey =
        operationMutex.withLock {
            withActiveDao { activeDao ->
            require(purpose.isNotBlank() && purpose.length <= 64) {
                "Finalidade da chave inválida."
            }

            val version = activeDao.getLatestCompletedTargetVersion() ?: 1
            val masterKey = requireOrProvisionInitialMasterKey(version, activeDao)
            val generated = KeyEnvelope.create(masterKey, version, purpose)
            val now = clock()
            val envelope = generated.envelope

            activeDao.insertSecurityKeyWhenIdle(
                key = SecurityKeyEntity(
                    keyId = envelope.keyId,
                    formatVersion = envelope.formatVersion,
                    wrappingKeyVersion = envelope.wrappingKeyVersion,
                    purpose = purpose,
                    nonce = envelope.nonce,
                    encryptedKey = envelope.encryptedKey,
                    status = "ACTIVE",
                    createdAtEpochMillis = now,
                    updatedAtEpochMillis = now
                ),
                expectedCurrentVersion = version
            )
            generated
            }
        }

    suspend fun getDataKey(keyId: String, purpose: String): GeneratedDataKey =
        operationMutex.withLock {
            withActiveDao { activeDao ->
                require(keyId.isNotBlank() && keyId.length <= 128)
                require(purpose.isNotBlank() && purpose.length <= 64)
                val stored = activeDao.getSecurityKey(keyId)
                    ?: throw IllegalArgumentException("O envelope da chave não existe.")
                check(stored.purpose == purpose && stored.status == "ACTIVE") {
                    "O envelope não está disponível para esta finalidade."
                }
                val masterKey = requireMasterKey(stored.wrappingKeyVersion)
                val envelope = WrappedKeyEnvelope(
                    formatVersion = stored.formatVersion,
                    keyId = stored.keyId,
                    wrappingKeyVersion = stored.wrappingKeyVersion,
                    purpose = stored.purpose,
                    nonce = stored.nonce,
                    encryptedKey = stored.encryptedKey
                )
                GeneratedDataKey(
                    keyId = stored.keyId,
                    key = KeyEnvelope.unwrap(envelope, masterKey),
                    envelope = envelope
                )
            }
        }

    suspend fun startRotation(
        targetVersion: Int,
        operationId: String = UUID.randomUUID().toString()
    ): KeyRotationEntity = operationMutex.withLock {
        withActiveDao { activeDao ->
            require(operationId.isNotBlank() && operationId.length <= 128) {
                "Identificador da rotação inválido."
            }

            val existing = activeDao.getRotation(operationId)
            if (existing != null) {
                require(
                    existing.targetVersion == targetVersion &&
                        existing.status in setOf("PENDING", "IN_PROGRESS", "PAUSED", "COMPLETED")
                ) {
                    "O identificador já pertence a outra operação ou a uma rotação não retomável."
                }
                return@withActiveDao existing
            }

            val sourceVersion = activeDao.getLatestCompletedTargetVersion() ?: 1

            require(targetVersion > sourceVersion) {
                "A versão de destino tem de ser superior à versão ativa."
            }
            requireMasterKey(sourceVersion)

            // Evita provisionar uma chave mestra de destino quando já existe
            // uma rotação pendente. A transação abaixo continua a ser a
            // autoridade final contra corridas entre operações.
            check(activeDao.countUnfinishedRotations() == 0) {
                "Já existe uma operação de rotação por concluir."
            }

            if (keyManagement.getExistingMasterKey(targetVersion) == null) {
                keyManagement.createMasterKey(targetVersion)
            }

            val now = clock()
            val rotation = KeyRotationEntity(
                operationId = operationId,
                sourceVersion = sourceVersion,
                targetVersion = targetVersion,
                status = "PENDING",
                totalEnvelopeCount = 0,
                processedEnvelopeCount = 0,
                startedAtEpochMillis = now,
                updatedAtEpochMillis = now
            )

            activeDao.startRotationWhenIdle(rotation)
        }
          }

    suspend fun resumeRotation(
        operationId: String,
        batchSize: Int = 25
    ): KeyRotationEntity = operationMutex.withLock {
        withActiveDao { activeDao ->
        require(batchSize in 1..500) {
            "Tamanho de lote inválido."
        }

        var rotation = activeDao.getRotation(operationId)
            ?: throw IllegalArgumentException("Operação não encontrada.")

        require(rotation.status in setOf("PENDING", "IN_PROGRESS", "PAUSED")) {
            "A operação não está disponível para retoma."
        }

        val oldMasterKey = requireMasterKey(rotation.sourceVersion)
        val newMasterKey = requireMasterKey(rotation.targetVersion)

        val resumedAt = clock()
        val resumed = activeDao.resumeRotationIfUnchanged(
            operationId = rotation.operationId,
            sourceVersion = rotation.sourceVersion,
            targetVersion = rotation.targetVersion,
            expectedStatus = rotation.status,
            totalEnvelopeCount = rotation.totalEnvelopeCount,
            expectedProcessedCount = rotation.processedEnvelopeCount,
            expectedLastProcessedKeyId = rotation.lastProcessedKeyId,
            updatedAtEpochMillis = resumedAt
        )
        check(resumed == 1) {
            "O estado da rotação mudou antes da retoma."
        }
        rotation = rotation.copy(
            status = "IN_PROGRESS",
            updatedAtEpochMillis = resumedAt,
            lastErrorCode = null
        )

        try {
            while (true) {
                val batch = activeDao.getNextActiveKeysForVersion(
                    version = rotation.sourceVersion,
                    afterKeyId = rotation.lastProcessedKeyId,
                    limit = batchSize
                )

                if (batch.isEmpty()) break

                for (stored in batch) {
                    val sourceEnvelope = WrappedKeyEnvelope(
                        formatVersion = stored.formatVersion,
                        keyId = stored.keyId,
                        wrappingKeyVersion = stored.wrappingKeyVersion,
                        purpose = stored.purpose,
                        nonce = stored.nonce,
                        encryptedKey = stored.encryptedKey
                    )

                    val rewrapped = KeyEnvelope.rewrap(
                        envelope = sourceEnvelope,
                        oldMasterKey = oldMasterKey,
                        newMasterKey = newMasterKey,
                        newMasterKeyVersion = rotation.targetVersion
                    )

                    val now = clock()
                    val updatedKey = stored.copy(
                        formatVersion = rewrapped.formatVersion,
                        wrappingKeyVersion = rewrapped.wrappingKeyVersion,
                        nonce = rewrapped.nonce,
                        encryptedKey = rewrapped.encryptedKey,
                        updatedAtEpochMillis = now
                    )

                    val nextRotation = rotation.copy(
                        processedEnvelopeCount =
                            rotation.processedEnvelopeCount + 1,
                        updatedAtEpochMillis = now,
                        lastProcessedKeyId = stored.keyId,
                        lastErrorCode = null
                    )

                    activeDao.persistRotationProgress(updatedKey, nextRotation)
                    rotation = nextRotation
                }
            }

            check(activeDao.countActiveKeysForVersion(rotation.sourceVersion) == 0) {
                "Ainda existem envelopes ativos na versão antiga."
            }
            check(activeDao.completeRotationIfNoSourceKeys(
                rotation = rotation,
                updatedAtEpochMillis = clock()
            )) {
                "A rotação não pôde ser concluída com segurança."
            }

            return@withActiveDao activeDao.getRotation(operationId)
                ?: error("O registo da rotação desapareceu.")
        } catch (cancelled: CancellationException) {
            // A transação Room em curso é revertida se a coroutine for
            // cancelada. Atualiza o estado fora do contexto cancelado para
            // que a próxima execução encontre uma rotação retomável.
            withContext(NonCancellable) {
                val latest = activeDao.getRotation(operationId)
                if (latest?.status == "IN_PROGRESS") {
                    activeDao.pauseRotationIfUnchanged(
                        operationId = latest.operationId,
                        sourceVersion = latest.sourceVersion,
                        targetVersion = latest.targetVersion,
                        totalEnvelopeCount = latest.totalEnvelopeCount,
                        expectedProcessedCount = latest.processedEnvelopeCount,
                        expectedLastProcessedKeyId = latest.lastProcessedKeyId,
                        updatedAtEpochMillis = clock(),
                        lastErrorCode = "CANCELLED"
                    )
                }
            }
            throw cancelled
        } catch (error: Exception) {
            val latest = activeDao.getRotation(operationId)
            if (latest?.status == "IN_PROGRESS") {
                activeDao.pauseRotationIfUnchanged(
                    operationId = latest.operationId,
                    sourceVersion = latest.sourceVersion,
                    targetVersion = latest.targetVersion,
                    totalEnvelopeCount = latest.totalEnvelopeCount,
                    expectedProcessedCount = latest.processedEnvelopeCount,
                    expectedLastProcessedKeyId = latest.lastProcessedKeyId,
                    updatedAtEpochMillis = clock(),
                    lastErrorCode = error.javaClass.simpleName.take(64)
                )
            }
            throw error
        }
    }
      }


    suspend fun findRotation(operationId: String): KeyRotationEntity? =
        operationMutex.withLock {
            withActiveDao { activeDao ->
                activeDao.getRotation(operationId)
            }
        }

    private suspend fun <T> withActiveDao(
        block: suspend (SecurityKeyDao) -> T
    ): T {
        val manager = lifecycleManager
            ?: return block(dao)

        return manager.withOperation { session ->
            block(session.database.securityKeyDao())
        }
    }

    private suspend fun requireOrProvisionInitialMasterKey(
        version: Int,
        activeDao: SecurityKeyDao
    ) = keyManagement.getExistingMasterKey(version) ?: run {
        check(
            version == 1 &&
                activeDao.countAllSecurityKeys() == 0 &&
                activeDao.countAllRotations() == 0
        ) {
            "A chave mestra está ausente e existem envelopes ou rotações anteriores. Operação bloqueada."
        }
        keyManagement.createMasterKey(version)
    }

    private fun requireMasterKey(version: Int) =
        keyManagement.getExistingMasterKey(version)
            ?: throw IllegalStateException(
                "A chave mestra da versão $version não existe. Não será criada automaticamente."
            )
}
