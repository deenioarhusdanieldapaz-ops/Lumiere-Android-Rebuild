package app.lumiere.lifemanager.actions

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "execution_records",
    indices = [
        Index(value = ["actionId"]),
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["correlationId"])
    ]
)
data class ExecutionRecordEntity(
    @PrimaryKey
    val executionId: String,
    val actionId: String,
    val approvalId: String,
    val idempotencyKey: String,
    val correlationId: String,
    val resultPayload: String,
    val completedAtEpochMillis: Long
)
