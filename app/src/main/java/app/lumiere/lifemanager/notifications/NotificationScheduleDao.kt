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
            createdAtEpochMillis = existing.createdAtEpochMillis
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
        WHERE scheduleId = :scheduleId
        LIMIT 1
    """)
    abstract suspend fun getSchedule(
        scheduleId: String
    ): NotificationScheduleEntity?

    @Query("""
        SELECT * FROM notification_schedules
        WHERE stableKey = :stableKey
        LIMIT 1
    """)
    abstract suspend fun getScheduleByStableKey(
        stableKey: String
    ): NotificationScheduleEntity?

    @Query("""
        SELECT * FROM notification_schedules
        WHERE sourceModuleId = :moduleId
          AND sourceRecordId = :recordId
        ORDER BY scheduledAtEpochMillis
    """)
    abstract suspend fun getSchedulesForSource(
        moduleId: String,
        recordId: String
    ): List<NotificationScheduleEntity>

    @Query("""
        SELECT * FROM notification_schedules
        WHERE state = 'SCHEDULED'
        ORDER BY scheduledAtEpochMillis
    """)
    abstract suspend fun getScheduledNotifications():
        List<NotificationScheduleEntity>

    @Query("""
        SELECT * FROM notification_schedules
        WHERE state IN ('SCHEDULED', 'BLOCKED')
        ORDER BY scheduledAtEpochMillis
    """)
    abstract fun observePendingNotifications():
        Flow<List<NotificationScheduleEntity>>

    @Query("""
        UPDATE notification_schedules
        SET state = :newState,
            updatedAtEpochMillis = :updatedAtEpochMillis
        WHERE scheduleId = :scheduleId
          AND state = :expectedState
    """)
    abstract suspend fun updateStateIfUnchanged(
        scheduleId: String,
        expectedState: NotificationScheduleState,
        newState: NotificationScheduleState,
        updatedAtEpochMillis: Long
    ): Int

    @Query("""
        SELECT * FROM notification_schedules
        WHERE state = 'SCHEDULED'
          AND scheduledAtEpochMillis <= :nowEpochMillis
        ORDER BY scheduledAtEpochMillis
    """)
    abstract suspend fun getDueNotifications(
        nowEpochMillis: Long
    ): List<NotificationScheduleEntity>

    @Query("""
        SELECT * FROM notification_schedules
        WHERE sourceModuleId = :moduleId
          AND sourceRecordId = :recordId
          AND state IN ('SCHEDULED', 'BLOCKED')
    """)
    abstract suspend fun getActiveSchedulesForSource(
        moduleId: String,
        recordId: String
    ): List<NotificationScheduleEntity>
}
