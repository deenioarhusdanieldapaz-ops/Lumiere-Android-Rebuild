package app.lumiere.lifemanager.actions

import app.lumiere.lifemanager.AppDatabase
import java.util.UUID

object ActionAuditRecorder {

    suspend fun record(
        database: AppDatabase,
        actionId: String,
        eventType: String,
        occurredAtEpochMillis: Long,
        executionId: String? = null,
        approvalId: String? = null,
        correlationId: String? = null,
        fromState: String? = null,
        toState: String? = null,
        reasonCode: String? = null,
        details: String? = null
    ) {
        require(actionId.isNotBlank())
        require(eventType.isNotBlank())
        require(occurredAtEpochMillis >= 0L)

        database.actionAuditEventDao().insert(
            ActionAuditEventEntity(
                eventId = UUID.randomUUID().toString(),
                actionId = actionId,
                eventType = eventType,
                occurredAtEpochMillis = occurredAtEpochMillis,
                executionId = executionId,
                approvalId = approvalId,
                correlationId = correlationId,
                fromState = fromState,
                toState = toState,
                reasonCode = reasonCode,
                details = details
            )
        )
    }
}
