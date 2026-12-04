package app.lumiere.lifemanager.actions

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ActionAuditEventDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(event: ActionAuditEventEntity)

    @Query(
        "SELECT * FROM action_audit_events " +
        "WHERE actionId = :actionId " +
        "ORDER BY occurredAtEpochMillis ASC, eventId ASC"
    )
    suspend fun getByActionId(
        actionId: String
    ): List<ActionAuditEventEntity>

    @Query(
        "SELECT * FROM action_audit_events " +
        "WHERE correlationId = :correlationId " +
        "ORDER BY occurredAtEpochMillis ASC, eventId ASC"
    )
    suspend fun getByCorrelationId(
        correlationId: String
    ): List<ActionAuditEventEntity>

    @Query("SELECT COUNT(*) FROM action_audit_events")
    suspend fun count(): Int
}
