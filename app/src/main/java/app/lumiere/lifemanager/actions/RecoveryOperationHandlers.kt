package app.lumiere.lifemanager.actions

import app.lumiere.lifemanager.DatabaseBackupManager
import app.lumiere.lifemanager.security.KeyRotationManager
import kotlinx.coroutines.CancellationException

/**
 * Handler de recuperação da criação de backup.
 */
class BackupRecoveryHandler(
    private val backupManager: DatabaseBackupManager
) : RecoveryHandler {

    override val key: String = "database_backup"

    override suspend fun inspect(
        attempt: ExecutionAttemptEntity
    ): RecoveryInspection {
        return try {
            val backup = backupManager.findBackup(attempt.executionId)

            if (backup == null) {
                RecoveryInspection(
                    result = EffectInspection.NOT_APPLIED,
                    checkpoint = "backup:${attempt.executionId}",
                    errorCode = "BACKUP_NOT_FOUND"
                )
            } else {
                RecoveryInspection(
                    result = EffectInspection.APPLIED,
                    checkpoint = "backup:${backup.file.name}",
                    resultPayload = backup.file.name
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            RecoveryInspection(
                result = EffectInspection.UNKNOWN,
                checkpoint = "backup:${attempt.executionId}",
                errorCode = error.javaClass.simpleName.take(64)
            )
        }
    }

    override suspend fun retry(
        attempt: ExecutionAttemptEntity
    ): RecoveryInspection {
        return try {
            val backup = backupManager.createBackup(attempt.executionId)

            RecoveryInspection(
                result = EffectInspection.APPLIED,
                checkpoint = "backup:${backup.file.name}",
                resultPayload = backup.file.name
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            RecoveryInspection(
                result = EffectInspection.UNKNOWN,
                checkpoint = "backup:${attempt.executionId}",
                errorCode = error.javaClass.simpleName.take(64)
            )
        }
    }

    override suspend fun reconcile(
        attempt: ExecutionAttemptEntity,
        inspection: RecoveryInspection
    ): RecoveryInspection = inspect(attempt)

    override suspend fun compensate(
        attempt: ExecutionAttemptEntity,
        inspection: RecoveryInspection
    ): RecoveryInspection =
        RecoveryInspection(
            result = EffectInspection.UNKNOWN,
            checkpoint = inspection.checkpoint,
            errorCode = "BACKUP_COMPENSATION_REQUIRES_MANUAL_REVIEW"
        )
}

/**
 * Handler de recuperação de rotações já registadas.
 * Nunca inicia uma rotação nova durante a inspeção.
 */
class KeyRotationRecoveryHandler(
    private val keyRotationManager: KeyRotationManager
) : RecoveryHandler {

    override val key: String = "key_rotation"

    override suspend fun inspect(
        attempt: ExecutionAttemptEntity
    ): RecoveryInspection {
        return try {
            val rotation = keyRotationManager.findRotation(attempt.executionId)
                ?: return RecoveryInspection(
                    result = EffectInspection.UNKNOWN,
                    checkpoint = "rotation:${attempt.executionId}",
                    errorCode = "ROTATION_RECORD_NOT_FOUND"
                )

            when (rotation.status) {
                "COMPLETED" -> RecoveryInspection(
                    result = EffectInspection.APPLIED,
                    checkpoint = "rotation:${rotation.operationId}",
                    resultPayload = rotation.operationId
                )

                "PENDING", "IN_PROGRESS", "PAUSED" ->
                    RecoveryInspection(
                        result = EffectInspection.PARTIALLY_APPLIED,
                        checkpoint = "rotation:${rotation.operationId}"
                    )

                else -> RecoveryInspection(
                    result = EffectInspection.UNKNOWN,
                    checkpoint = "rotation:${rotation.operationId}",
                    errorCode = "ROTATION_STATE_${rotation.status}"
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            RecoveryInspection(
                result = EffectInspection.UNKNOWN,
                checkpoint = "rotation:${attempt.executionId}",
                errorCode = error.javaClass.simpleName.take(64)
            )
        }
    }

    override suspend fun retry(
        attempt: ExecutionAttemptEntity
    ): RecoveryInspection {
        return try {
            val existing = keyRotationManager.findRotation(attempt.executionId)
                ?: return RecoveryInspection(
                    result = EffectInspection.UNKNOWN,
                    checkpoint = "rotation:${attempt.executionId}",
                    errorCode = "ROTATION_RECORD_NOT_FOUND_CANNOT_START_NEW_ROTATION"
                )

            if (existing.status == "COMPLETED") {
                return RecoveryInspection(
                    result = EffectInspection.APPLIED,
                    checkpoint = "rotation:${existing.operationId}",
                    resultPayload = existing.operationId
                )
            }

            if (existing.status !in setOf("PENDING", "IN_PROGRESS", "PAUSED")) {
                return RecoveryInspection(
                    result = EffectInspection.UNKNOWN,
                    checkpoint = "rotation:${existing.operationId}",
                    errorCode = "ROTATION_NOT_RESUMABLE_${existing.status}"
                )
            }

            val resumed = keyRotationManager.resumeRotation(existing.operationId)

            if (resumed.status == "COMPLETED") {
                RecoveryInspection(
                    result = EffectInspection.APPLIED,
                    checkpoint = "rotation:${resumed.operationId}",
                    resultPayload = resumed.operationId
                )
            } else {
                RecoveryInspection(
                    result = EffectInspection.PARTIALLY_APPLIED,
                    checkpoint = "rotation:${resumed.operationId}",
                    errorCode = "ROTATION_NOT_COMPLETED"
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            RecoveryInspection(
                result = EffectInspection.UNKNOWN,
                checkpoint = "rotation:${attempt.executionId}",
                errorCode = error.javaClass.simpleName.take(64)
            )
        }
    }

    override suspend fun reconcile(
        attempt: ExecutionAttemptEntity,
        inspection: RecoveryInspection
    ): RecoveryInspection = retry(attempt)

    override suspend fun compensate(
        attempt: ExecutionAttemptEntity,
        inspection: RecoveryInspection
    ): RecoveryInspection =
        RecoveryInspection(
            result = EffectInspection.UNKNOWN,
            checkpoint = inspection.checkpoint,
            errorCode = "KEY_ROTATION_COMPENSATION_REQUIRES_MANUAL_REVIEW"
        )
}
