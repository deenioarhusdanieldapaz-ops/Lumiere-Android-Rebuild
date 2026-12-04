package app.lumiere.lifemanager.security

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordena a criação de envelopes e a rotação retomável.
 * Nunca elimina automaticamente a chave mestra antiga.
 */
class KeyRotationManager(
    private val dao: SecurityKeyDao,
    private val keyManagement: KeyManagement,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        private val operationMutex = Mutex()
    }

    suspend fun createDataKey(purpose: String): GeneratedDataKey =
        operationMutex.withLock {
            require(purpose.isNotBlank() && purpose.length <= 64) {
                "Finalidade da chave inválida."
            }

            val version = dao.getLatestCompletedTargetVersion() ?: 1
            val masterKey = requireMasterKey(version)
            val generated = KeyEnvelope.create(masterKey, version)
            val now = clock()
            val envelope = generated.envelope

            dao.insertSecurityKeyWhenIdle(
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

    suspend fun startRotation(targetVersion: Int): KeyRotationEntity =
        operationMutex.withLock {
            val sourceVersion = dao.getLatestCompletedTargetVersion() ?: 1

            require(targetVersion > sourceVersion) {
                "A versão de destino tem de ser superior à versão ativa."
            }
            requireMasterKey(sourceVersion)

            if (keyManagement.getExistingMasterKey(targetVersion) == null) {
                keyManagement.createMasterKey(targetVersion)
            }

            val now = clock()
            val rotation = KeyRotationEntity(
                operationId = UUID.randomUUID().toString(),
                sourceVersion = sourceVersion,
                targetVersion = targetVersion,
                status = "PENDING",
                totalEnvelopeCount = 0,
                processedEnvelopeCount = 0,
                startedAtEpochMillis = now,
                updatedAtEpochMillis = now
            )

            dao.startRotationWhenIdle(rotation)
        }

    suspend fun resumeRotation(
        operationId: String,
        batchSize: Int = 25
    ): KeyRotationEntity = operationMutex.withLock {
        require(batchSize in 1..500) {
            "Tamanho de lote inválido."
        }

        var rotation = dao.getRotation(operationId)
            ?: throw IllegalArgumentException("Operação não encontrada.")

        require(rotation.status in setOf("PENDING", "IN_PROGRESS", "PAUSED")) {
            "A operação não está disponível para retoma."
        }

        val oldMasterKey = requireMasterKey(rotation.sourceVersion)
        val newMasterKey = requireMasterKey(rotation.targetVersion)

        val resumedAt = clock()
        val resumed = dao.resumeRotationIfUnchanged(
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
                val batch = dao.getNextActiveKeysForVersion(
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

                    dao.persistRotationProgress(updatedKey, nextRotation)
                    rotation = nextRotation
                }
            }

            check(dao.countActiveKeysForVersion(rotation.sourceVersion) == 0) {
                "Ainda existem envelopes ativos na versão antiga."
            }
            check(dao.completeRotationIfNoSourceKeys(
                rotation = rotation,
                updatedAtEpochMillis = clock()
            )) {
                "A rotação não pôde ser concluída com segurança."
            }

            return@withLock dao.getRotation(operationId)
                ?: error("O registo da rotação desapareceu.")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val latest = dao.getRotation(operationId)
            if (latest?.status == "IN_PROGRESS") {
                dao.pauseRotationIfUnchanged(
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

    private fun requireMasterKey(version: Int) =
        keyManagement.getExistingMasterKey(version)
            ?: throw IllegalStateException(
                "A chave mestra da versão $version não existe. Não será criada automaticamente."
            )
}
