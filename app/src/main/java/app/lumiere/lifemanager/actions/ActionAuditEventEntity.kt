package app.lumiere.lifemanager.actions

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "action_audit_events",
    indices = [
        Index(value = ["actionId", "occurredAtEpochMillis"]),
        Index(value = ["correlationId"]),
        Index(value = ["executionId"]),
        Index(value = ["approvalId"])
    ]
)
data class ActionAuditEventEntity(
    @PrimaryKey
    val eventId: String,
    val actionId: String,
    val eventType: String,
    val occurredAtEpochMillis: Long,
    val executionId: String? = null,
    val approvalId: String? = null,
    val correlationId: String? = null,
    val fromState: String? = null,
    val toState: String? = null,
    val reasonCode: String? = null,
    val details: String? = null
)
