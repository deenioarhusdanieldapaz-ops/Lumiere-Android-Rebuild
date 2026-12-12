package app.lumiere.lifemanager.security

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class SecurityKeyDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSecurityKey(key: SecurityKeyEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertRotation(rotation: KeyRotationEntity)

    @Query("SELECT * FROM security_keys WHERE keyId = :keyId LIMIT 1")
    abstract suspend fun getSecurityKey(keyId: String): SecurityKeyEntity?

    @Query("SELECT COUNT(*) FROM security_keys")
    abstract suspend fun countAllSecurityKeys(): Int

    @Query("SELECT COUNT(*) FROM key_rotations")
    abstract suspend fun countAllRotations(): Int

    @Query("""
        SELECT * FROM security_keys
        WHERE wrappingKeyVersion = :version
          AND status = 'ACTIVE'
          AND (:afterKeyId IS NULL OR keyId > :afterKeyId)
        ORDER BY keyId
        LIMIT :limit
    """)
    abstract suspend fun getNextActiveKeysForVersion(
        version: Int,
        afterKeyId: String?,
        limit: Int
    ): List<SecurityKeyEntity>

    @Query("""
        SELECT COUNT(*) FROM security_keys
        WHERE wrappingKeyVersion = :version AND status = 'ACTIVE'
    """)
    abstract suspend fun countActiveKeysForVersion(version: Int): Int

    @Query("SELECT * FROM key_rotations WHERE operationId = :operationId LIMIT 1")
    abstract suspend fun getRotation(operationId: String): KeyRotationEntity?

    @Query("""
        SELECT * FROM key_rotations
        WHERE status IN ('PENDING', 'IN_PROGRESS', 'PAUSED')
        ORDER BY startedAtEpochMillis
    """)
    abstract fun observeUnfinishedRotations(): Flow<List<KeyRotationEntity>>

    @Query("""
        SELECT COUNT(*) FROM key_rotations
        WHERE status IN ('PENDING', 'IN_PROGRESS', 'PAUSED')
    """)
    abstract suspend fun countUnfinishedRotations(): Int

    @Query("""
        SELECT MAX(targetVersion) FROM key_rotations
        WHERE status = 'COMPLETED'
    """)
    abstract suspend fun getLatestCompletedTargetVersion(): Int?

    @Query("""
        UPDATE security_keys
        SET formatVersion = :formatVersion,
            wrappingKeyVersion = :wrappingKeyVersion,
            purpose = :purpose,
            nonce = :nonce,
            encryptedKey = :encryptedKey,
            status = :status,
            createdAtEpochMillis = :createdAtEpochMillis,
            updatedAtEpochMillis = :updatedAtEpochMillis
        WHERE keyId = :keyId
          AND wrappingKeyVersion = :expectedSourceVersion
          AND status = 'ACTIVE'
    """)
    abstract suspend fun replaceEnvelopeForRotation(
        keyId: String,
        expectedSourceVersion: Int,
        formatVersion: Int,
        wrappingKeyVersion: Int,
        purpose: String,
        nonce: ByteArray,
        encryptedKey: ByteArray,
        status: String,
        createdAtEpochMillis: Long,
        updatedAtEpochMillis: Long
    ): Int

    @Query("""
        UPDATE key_rotations
        SET processedEnvelopeCount = :processedEnvelopeCount,
            updatedAtEpochMillis = :updatedAtEpochMillis,
            lastProcessedKeyId = :lastProcessedKeyId,
            lastErrorCode = :lastErrorCode
        WHERE operationId = :operationId
          AND sourceVersion = :sourceVersion
          AND targetVersion = :targetVersion
          AND status = 'IN_PROGRESS'
          AND totalEnvelopeCount = :totalEnvelopeCount
          AND processedEnvelopeCount = :expectedProcessedCount
          AND lastProcessedKeyId IS :expectedLastProcessedKeyId
    """)
    abstract suspend fun advanceRotationIfUnchanged(
        operationId: String,
        sourceVersion: Int,
        targetVersion: Int,
        totalEnvelopeCount: Int,
        expectedProcessedCount: Int,
        expectedLastProcessedKeyId: String?,
        processedEnvelopeCount: Int,
        updatedAtEpochMillis: Long,
        lastProcessedKeyId: String,
        lastErrorCode: String?
    ): Int


    @Query("""
        UPDATE key_rotations
        SET status = 'IN_PROGRESS',
            updatedAtEpochMillis = :updatedAtEpochMillis,
            lastErrorCode = NULL
        WHERE operationId = :operationId
          AND sourceVersion = :sourceVersion
          AND targetVersion = :targetVersion
          AND status IN ('PENDING', 'IN_PROGRESS', 'PAUSED')
          AND status = :expectedStatus
          AND totalEnvelopeCount = :totalEnvelopeCount
          AND processedEnvelopeCount = :expectedProcessedCount
          AND lastProcessedKeyId IS :expectedLastProcessedKeyId
    """)
    abstract suspend fun resumeRotationIfUnchanged(
        operationId: String,
        sourceVersion: Int,
        targetVersion: Int,
        expectedStatus: String,
        totalEnvelopeCount: Int,
        expectedProcessedCount: Int,
        expectedLastProcessedKeyId: String?,
        updatedAtEpochMillis: Long
    ): Int

    @Query("""
        UPDATE key_rotations
        SET status = 'PAUSED',
            updatedAtEpochMillis = :updatedAtEpochMillis,
            lastErrorCode = :lastErrorCode
        WHERE operationId = :operationId
          AND sourceVersion = :sourceVersion
          AND targetVersion = :targetVersion
          AND status = 'IN_PROGRESS'
          AND totalEnvelopeCount = :totalEnvelopeCount
          AND processedEnvelopeCount = :expectedProcessedCount
          AND lastProcessedKeyId IS :expectedLastProcessedKeyId
    """)
    abstract suspend fun pauseRotationIfUnchanged(
        operationId: String,
        sourceVersion: Int,
        targetVersion: Int,
        totalEnvelopeCount: Int,
        expectedProcessedCount: Int,
        expectedLastProcessedKeyId: String?,
        updatedAtEpochMillis: Long,
        lastErrorCode: String
    ): Int

    @Query("""
        UPDATE key_rotations
        SET status = 'COMPLETED',
            updatedAtEpochMillis = :updatedAtEpochMillis,
            lastErrorCode = NULL
        WHERE operationId = :operationId
          AND sourceVersion = :sourceVersion
          AND targetVersion = :targetVersion
          AND status = 'IN_PROGRESS'
          AND totalEnvelopeCount = :totalEnvelopeCount
          AND processedEnvelopeCount = :expectedProcessedCount
          AND lastProcessedKeyId IS :expectedLastProcessedKeyId
    """)
    abstract suspend fun completeRotationIfUnchanged(
        operationId: String,
        sourceVersion: Int,
        targetVersion: Int,
        totalEnvelopeCount: Int,
        expectedProcessedCount: Int,
        expectedLastProcessedKeyId: String?,
        updatedAtEpochMillis: Long
    ): Int

    @Transaction
    open suspend fun insertSecurityKeyWhenIdle(
        key: SecurityKeyEntity,
        expectedCurrentVersion: Int
    ) {
        check(countUnfinishedRotations() == 0) {
            "Não é permitido criar envelopes durante uma rotação."
        }
        val currentVersion = getLatestCompletedTargetVersion() ?: 1
        check(
            currentVersion == expectedCurrentVersion &&
                key.wrappingKeyVersion == currentVersion
        ) {
            "A versão ativa mudou. Cria novamente com a versão atual."
        }
        insertSecurityKey(key)
    }

    @Transaction
    open suspend fun startRotationWhenIdle(
        rotation: KeyRotationEntity
    ): KeyRotationEntity {
        check(countUnfinishedRotations() == 0) {
            "Já existe uma operação de rotação por concluir."
        }

        val currentVersion = getLatestCompletedTargetVersion() ?: 1

        check(rotation.status == "PENDING") {
            "Uma nova rotação tem de começar no estado PENDING."
        }
        check(rotation.sourceVersion == currentVersion) {
            "A versão de origem já não é a versão ativa."
        }
        check(rotation.targetVersion > currentVersion) {
            "A versão de destino tem de ser superior."
        }
        check(rotation.processedEnvelopeCount == 0) {
            "Uma nova rotação não pode ter progresso anterior."
        }

        // A contagem ocorre dentro da mesma transação que bloqueia
        // novas inserções, evitando totais desatualizados.
        val preparedRotation = rotation.copy(
            totalEnvelopeCount =
                countActiveKeysForVersion(currentVersion)
        )

        insertRotation(preparedRotation)
        return preparedRotation
    }

    @Transaction
    open suspend fun persistRotationProgress(
        key: SecurityKeyEntity,
        rotation: KeyRotationEntity
    ) {
        require(rotation.status == "IN_PROGRESS")
        require(key.wrappingKeyVersion == rotation.targetVersion)
        require(rotation.lastProcessedKeyId == key.keyId)
        require(rotation.processedEnvelopeCount in 1..rotation.totalEnvelopeCount)

        val current = getRotation(rotation.operationId)
            ?: error("O registo da rotação não existe.")

        check(
            current.status == "IN_PROGRESS" &&
                current.sourceVersion == rotation.sourceVersion &&
                current.targetVersion == rotation.targetVersion &&
                current.totalEnvelopeCount == rotation.totalEnvelopeCount &&
                rotation.processedEnvelopeCount ==
                    current.processedEnvelopeCount + 1 &&
                (current.lastProcessedKeyId == null ||
                    key.keyId > current.lastProcessedKeyId)
        ) {
            "O progresso recebido está desatualizado ou é inválido."
        }

        val updatedRows = replaceEnvelopeForRotation(
            keyId = key.keyId,
            expectedSourceVersion = rotation.sourceVersion,
            formatVersion = key.formatVersion,
            wrappingKeyVersion = key.wrappingKeyVersion,
            purpose = key.purpose,
            nonce = key.nonce,
            encryptedKey = key.encryptedKey,
            status = key.status,
            createdAtEpochMillis = key.createdAtEpochMillis,
            updatedAtEpochMillis = key.updatedAtEpochMillis
        )

        check(updatedRows == 1) {
            "O envelope não foi atualizado; a rotação não avançou."
        }

        val progressRows = advanceRotationIfUnchanged(
            operationId = rotation.operationId,
            sourceVersion = rotation.sourceVersion,
            targetVersion = rotation.targetVersion,
            totalEnvelopeCount = rotation.totalEnvelopeCount,
            expectedProcessedCount = current.processedEnvelopeCount,
            expectedLastProcessedKeyId = current.lastProcessedKeyId,
            processedEnvelopeCount = rotation.processedEnvelopeCount,
            updatedAtEpochMillis = rotation.updatedAtEpochMillis,
            lastProcessedKeyId = key.keyId,
            lastErrorCode = rotation.lastErrorCode
        )

        check(progressRows == 1) {
            "O progresso mudou durante a operação; a transação será revertida."
        }
    }

    @Transaction
    open suspend fun completeRotationIfNoSourceKeys(
        rotation: KeyRotationEntity,
        updatedAtEpochMillis: Long
    ): Boolean {
        val current = getRotation(rotation.operationId) ?: return false

        if (
            current.status != "IN_PROGRESS" ||
            current.sourceVersion != rotation.sourceVersion ||
            current.targetVersion != rotation.targetVersion ||
            current.totalEnvelopeCount != rotation.totalEnvelopeCount ||
            current.processedEnvelopeCount != rotation.processedEnvelopeCount ||
            current.lastProcessedKeyId != rotation.lastProcessedKeyId ||
            current.processedEnvelopeCount != current.totalEnvelopeCount
        ) {
            return false
        }

        if (countActiveKeysForVersion(current.sourceVersion) != 0) {
            return false
        }

        return completeRotationIfUnchanged(
            operationId = current.operationId,
            sourceVersion = current.sourceVersion,
            targetVersion = current.targetVersion,
            totalEnvelopeCount = current.totalEnvelopeCount,
            expectedProcessedCount = current.processedEnvelopeCount,
            expectedLastProcessedKeyId = current.lastProcessedKeyId,
            updatedAtEpochMillis = updatedAtEpochMillis
        ) == 1
    }
}
