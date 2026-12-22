package app.lumiere.lifemanager.notifications

import android.content.Context
import app.lumiere.lifemanager.DatabaseLifecycleManager

class NotificationScheduleCoordinator(
    context: Context,
    private val databaseLifecycleManager: DatabaseLifecycleManager
) {
    private val applicationContext = context.applicationContext

    suspend fun saveOrUpdate(
        schedule: NotificationScheduleEntity
    ): NotificationScheduleEntity {

        require(
            schedule.state == NotificationScheduleState.SCHEDULED
        ) {
            "Um novo agendamento tem de estar no estado SCHEDULED."
        }
        require(
            NotificationSchedulingPrivacyPolicy.blockReason(schedule.privacyLevel) == null
        ) {
            NotificationBlockReasons.L3_NOTIFICATION_PROHIBITED
        }

        val channelId = if (schedule.channelId != null) {
            schedule.channelId
        } else {
            val preferences = databaseLifecycleManager.withOperation {
                session ->
                NotificationPreferencesResolver(
                    session.database.notificationPreferencesDao()
                ).resolve(schedule.sourceModuleId)
            }

            NotificationChannelProvisioner.ensure(
                applicationContext,
                preferences
            )
        }

        val persisted = databaseLifecycleManager.withOperation {
            session ->
            session.database
                .notificationScheduleDao()
                .saveOrUpdateByStableKey(
                schedule.copy(
                    channelId = schedule.channelId ?: channelId
                )
            )
        }

        scheduleAlarm(persisted)

        return persisted
    }

    suspend fun cancelSource(
        moduleId: String,
        recordId: String
    ): Int {

        require(moduleId.isNotBlank())
        require(recordId.isNotBlank())

        val cancelled = databaseLifecycleManager.withOperation {
            session ->

            val dao = session.database.notificationScheduleDao()

            val active = dao.getActiveSchedulesForSource(
                moduleId,
                recordId
            )

            val cancelledIds = mutableListOf<String>()

            for (schedule in active) {
                val changed = dao.updateStateIfUnchanged(
                    scheduleId = schedule.scheduleId,
                    expectedState = schedule.state,
                    newState = NotificationScheduleState.CANCELLED,
                    updatedAtEpochMillis = System.currentTimeMillis()
                )

                if (changed == 1) {
                    cancelledIds.add(schedule.scheduleId)
                }
            }

            cancelledIds
        }

        cancelled.forEach { scheduleId ->
            NotificationAlarmScheduler.cancel(
                applicationContext,
                scheduleId
            )
        }

        return cancelled.size
    }

    fun scheduleAlarm(
        schedule: NotificationScheduleEntity
    ) {
        val advanceMillis = Math.multiplyExact(
            schedule.advanceNoticeMinutes.toLong(),
            60_000L
        )

        val triggerAt = Math.subtractExact(
            schedule.scheduledAtEpochMillis,
            advanceMillis
        ).coerceAtLeast(0L)

        NotificationAlarmScheduler.scheduleAt(
            applicationContext,
            schedule.scheduleId,
            triggerAt
        )
    }

    suspend fun reconcilePending(): Int {
        val pending = databaseLifecycleManager.withOperation { session ->
            session.database
                .notificationScheduleDao()
                .getPendingNotificationsForRecovery()
        }

        var scheduledCount = 0

        for (item in pending) {
            val privacyBlockReason =
                NotificationSchedulingPrivacyPolicy.blockReason(item.privacyLevel)
            if (privacyBlockReason != null) {
                databaseLifecycleManager.withOperation { session ->
                    session.database.notificationScheduleDao().markBlockedIfUnchanged(
                        scheduleId = item.scheduleId,
                        expectedState = item.state,
                        blockReason = privacyBlockReason,
                        updatedAtEpochMillis = System.currentTimeMillis()
                    )
                }
                continue
            }

            val canSchedule = when (item.state) {
                NotificationScheduleState.SCHEDULED -> true

                NotificationScheduleState.BLOCKED,
                NotificationScheduleState.DELIVERING -> {
                    databaseLifecycleManager.withOperation { session ->
                        session.database
                            .notificationScheduleDao()
                            .recoverForReconciliation(
                                scheduleId = item.scheduleId,
                                expectedState = item.state,
                                updatedAtEpochMillis = System.currentTimeMillis()
                            ) == 1
                    }
                }

                else -> false
            }

            if (canSchedule) {
                scheduleAlarm(
                    item.copy(
                        state = NotificationScheduleState.SCHEDULED,
                        blockReason = null
                    )
                )
                scheduledCount++
            }
        }

        return scheduledCount
    }
}
