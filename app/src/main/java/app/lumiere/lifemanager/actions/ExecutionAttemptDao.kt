package app.lumiere.lifemanager.actions

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
abstract class ExecutionAttemptDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(attempt: ExecutionAttemptEntity)

    @Query(
        "SELECT * FROM execution_attempts WHERE executionId = :executionId LIMIT 1"
    )
    abstract suspend fun getByExecutionId(
        executionId: String
    ): ExecutionAttemptEntity?

    @Query(
        "SELECT * FROM execution_attempts WHERE idempotencyKey = :key LIMIT 1"
    )
    abstract suspend fun getByIdempotencyKey(
        key: String
    ): ExecutionAttemptEntity?

    @Query(
        "SELECT * FROM execution_attempts WHERE status IN (:statuses) " +
        "ORDER BY createdAtEpochMillis ASC"
    )
    abstract suspend fun getByStatuses(
        statuses: List<String>
    ): List<ExecutionAttemptEntity>

    // Reserva uma tentativa nova ou cujo lease anterior expirou.
    @Query(
        "UPDATE execution_attempts SET " +
        "status = 'RUNNING', " +
        "attemptCount = attemptCount + 1, " +
        "updatedAtEpochMillis = :now, " +
        "nextAttemptAtEpochMillis = NULL, " +
        "lastAttemptAtEpochMillis = :now, " +
        "lastErrorCode = NULL, " +
        "recoveryLeaseOwner = :owner, " +
        "recoveryLeaseExpiresAtEpochMillis = :leaseExpiresAt " +
        "WHERE executionId = :executionId " +
        "AND status = :expectedStatus " +
        "AND (status != 'RUNNING' OR " +
        "recoveryLeaseExpiresAtEpochMillis IS NULL OR " +
        "recoveryLeaseExpiresAtEpochMillis <= :now)"
    )
    abstract suspend fun claimForRecovery(
        executionId: String,
        expectedStatus: String,
        now: Long,
        owner: String,
        leaseExpiresAt: Long
    ): Int

    // Só o proprietário atual, dentro do prazo, pode finalizar a recuperação.
    @Query(
        "UPDATE execution_attempts SET " +
        "status = :newStatus, " +
        "attemptCount = :attemptCount, " +
        "updatedAtEpochMillis = :updatedAt, " +
        "nextAttemptAtEpochMillis = :nextAttemptAt, " +
        "lastAttemptAtEpochMillis = :lastAttemptAt, " +
        "lastErrorCode = :lastErrorCode, " +
        "checkpoint = :checkpoint, " +
        "recoveryLeaseOwner = NULL, " +
        "recoveryLeaseExpiresAtEpochMillis = NULL " +
        "WHERE executionId = :executionId " +
        "AND status = 'RUNNING' " +
        "AND recoveryLeaseOwner = :owner " +
        "AND recoveryLeaseExpiresAtEpochMillis > :now"
    )
    abstract suspend fun updateClaimed(
        executionId: String,
        owner: String,
        now: Long,
        newStatus: String,
        attemptCount: Int,
        updatedAt: Long,
        nextAttemptAt: Long?,
        lastAttemptAt: Long?,
        lastErrorCode: String?,
        checkpoint: String?
    ): Int

    // Utilizado pela execução normal, fora do fluxo de recuperação.
    @Query(
        "UPDATE execution_attempts SET " +
        "status = :newStatus, " +
        "attemptCount = :attemptCount, " +
        "updatedAtEpochMillis = :updatedAt, " +
        "nextAttemptAtEpochMillis = :nextAttemptAt, " +
        "lastAttemptAtEpochMillis = :lastAttemptAt, " +
        "lastErrorCode = :lastErrorCode, " +
        "checkpoint = :checkpoint, " +
        "recoveryLeaseOwner = NULL, " +
        "recoveryLeaseExpiresAtEpochMillis = NULL " +
        "WHERE executionId = :executionId AND status = :expectedStatus"
    )
    abstract suspend fun compareAndSet(
        executionId: String,
        expectedStatus: String,
        newStatus: String,
        attemptCount: Int,
        updatedAt: Long,
        nextAttemptAt: Long?,
        lastAttemptAt: Long?,
        lastErrorCode: String?,
        checkpoint: String?
    ): Int
}
