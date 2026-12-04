package app.lumiere.lifemanager.actions

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "execution_attempts",
    indices = [
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["actionId"]),
        Index(value = ["approvalId"]),
        Index(value = ["status"]),
        Index(value = ["nextAttemptAtEpochMillis"])
    ]
)
data class ExecutionAttemptEntity(
    @PrimaryKey
    val executionId: String,
    val actionId: String,
    val approvalId: String,
    val idempotencyKey: String,
    val correlationId: String,
    val recoveryHandlerKey: String,
    val status: String,
    val attemptCount: Int,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val nextAttemptAtEpochMillis: Long?,
    val lastAttemptAtEpochMillis: Long?,
    val lastErrorCode: String?,
    val checkpoint: String?,
    val recoveryLeaseOwner: String? = null,
    val recoveryLeaseExpiresAtEpochMillis: Long? = null
)
