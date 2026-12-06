package app.lumiere.lifemanager.notifications

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
abstract class NotificationScheduleDao {

    @Query(
        "SELECT * FROM notification_schedules " +
        "WHERE scheduleId = :scheduleId LIMIT 1"
    )
    abstract suspend fun getSchedule(
        scheduleId: String
    ): NotificationScheduleEntity?

    @Query(
        "SELECT * FROM notification_schedules " +
        "WHERE stableKey = :stableKey LIMIT 1"
    )
    abstract suspend fun getScheduleByStableKey(
        stableKey: String
    ): NotificationScheduleEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSchedule(
        schedule: NotificationScheduleEntity
    )

    @Transaction
    open suspend fun saveOrUpdateByStableKey(
        schedule: NotificationScheduleEntity
    ): NotificationScheduleEntity {
        val existing = getScheduleByStableKey(schedule.stableKey)

        if (existing == null) {
            insertSchedule(schedule)
            return schedule
        }

        val updated = schedule.copy(
            scheduleId = existing.scheduleId,
            createdAtEpochMillis = existing.createdAtEpochMillis,
            channelId = existing.channelId,
            blockReason = if (
                schedule.state == NotificationScheduleState.BLOCKED
            ) {
                schedule.blockReason ?: existing.blockReason
            } else {
                null
            }
        )

        check(updateSchedule(updated) == 1) {
            "Não foi possível atualizar o agendamento persistido."
        }

        return updated
    }

    @Update
    abstract suspend fun updateSchedule(
        schedule: NotificationScheduleEntity
    ): Int

    @Query("""
        SELECT * FROM notification_schedules
        WHERE state IN ('SCHEDULED', 'BLOCKED', 'DELIVERING')
        ORDER BY scheduledAtEpochMillis
    """)
    abstract suspend fun getPendingNotificationsForRecovery():
        List<NotificationScheduleEntity>

    @Query(
        "UPDATE notification_schedules " +
        "SET state = 'DELIVERING', updatedAtEpochMillis = :nowEpochMillis " +
        "WHERE scheduleId = :scheduleId AND state = 'SCHEDULED'"
    )
    abstract suspend fun claimForDelivery(
        scheduleId: String,
        nowEpochMillis: Long
    ): Int


    @Query(
        "SELECT * FROM notification_schedules " +
        "WHERE sourceModuleId = :moduleId " +
        "AND sourceRecordId = :recordId " +
        "AND state IN ('SCHEDULED', 'BLOCKED')"
    )
    abstract suspend fun getActiveSchedulesForSource(
        moduleId: String,
        recordId: String
    ): List<NotificationScheduleEntity>

    @Query(
        "UPDATE notification_schedules " +
        "SET state = 'SCHEDULED', blockReason = NULL, " +
        "updatedAtEpochMillis = :updatedAtEpochMillis " +
        "WHERE scheduleId = :scheduleId AND state = :expectedState"
    )
    abstract suspend fun recoverForReconciliation(
        scheduleId: String,
        expectedState: NotificationScheduleState,
        updatedAtEpochMillis: Long
    ): Int

    @Query(
        "UPDATE notification_schedules " +
        "SET state = 'BLOCKED', blockReason = :blockReason, " +
        "updatedAtEpochMillis = :updatedAtEpochMillis " +
        "WHERE scheduleId = :scheduleId AND state = :expectedState"
    )
    abstract suspend fun markBlockedIfUnchanged(
        scheduleId: String,
        expectedState: NotificationScheduleState,
        blockReason: String,
        updatedAtEpochMillis: Long
    ): Int

    @Query(
        "UPDATE notification_schedules " +
        "SET state = :newState, updatedAtEpochMillis = :updatedAtEpochMillis " +
        "WHERE scheduleId = :scheduleId AND state = :expectedState"
    )
    abstract suspend fun updateStateIfUnchanged(
        scheduleId: String,
        expectedState: NotificationScheduleState,
        newState: NotificationScheduleState,
        updatedAtEpochMillis: Long
    ): Int

}
