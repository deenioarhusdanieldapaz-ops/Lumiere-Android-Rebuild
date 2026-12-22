package app.lumiere.lifemanager.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import app.lumiere.lifemanager.LumiereApplication
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NotificationAlarmReceiver : BroadcastReceiver() {

    companion object {
        private const val LOW_PRIORITY_GROUP =
            "app.lumiere.lifemanager.LOW_PRIORITY"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != NotificationAlarmScheduler.ACTION_DELIVER) return

        val scheduleId = intent.getStringExtra(
            NotificationAlarmScheduler.EXTRA_SCHEDULE_ID
        ) ?: return

        val pendingResult = goAsync()
        val applicationContext = context.applicationContext

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                process(applicationContext, scheduleId)
            } catch (_: Exception) {
                // Não registar conteúdo da notificação nem dados L3.
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun process(context: Context, scheduleId: String) {
        val app = context.applicationContext as? LumiereApplication ?: return
        val manager = app.databaseLifecycleManager

        val loaded = manager.withOperation { session ->
            val database = session.database
            val schedule = database.notificationScheduleDao()
                .getSchedule(scheduleId) ?: return@withOperation null

            if (schedule.state != NotificationScheduleState.SCHEDULED) {
                return@withOperation null
            }

            val preferences = NotificationPreferencesResolver(
                database.notificationPreferencesDao()
            ).resolve(schedule.sourceModuleId)

            val decision = NotificationDeliveryPolicy().evaluate(
                schedule.priority,
                preferences,
                LocalDateTime.now()
            )
            Triple(schedule, preferences, decision)
        } ?: return

        val schedule = loaded.first
        val preferences = loaded.second
        val decision = loaded.third
        val l3BlockReason = NotificationSchedulingPrivacyPolicy.blockReason(
            schedule.privacyLevel
        )
        if (l3BlockReason != null) {
            markBlocked(
                app, scheduleId, NotificationScheduleState.SCHEDULED, l3BlockReason
            )
            return
        }
        val groupedLow = decision.action ==
            NotificationDeliveryAction.GROUP_LOW_PRIORITY

        when (decision.action) {
            NotificationDeliveryAction.BLOCKED -> {
                markBlocked(
                    app, scheduleId, NotificationScheduleState.SCHEDULED,
                    NotificationBlockReasons.POLICY_DISABLED
                )
                return
            }
            NotificationDeliveryAction.DEFER -> {
                val releaseAt = decision.releaseAt ?: return
                val triggerAt = releaseAt.atZone(ZoneId.systemDefault())
                    .toInstant().toEpochMilli()
                NotificationAlarmScheduler.scheduleAt(context, scheduleId, triggerAt)
                return
            }
            NotificationDeliveryAction.GROUP_LOW_PRIORITY,
            NotificationDeliveryAction.DELIVER_NOW -> Unit
        }

        if (!hasNotificationPermission(context)) {
            markBlocked(
                app, scheduleId, NotificationScheduleState.SCHEDULED,
                NotificationBlockReasons.NOTIFICATION_PERMISSION_DENIED
            )
            return
        }

        when (NotificationSourceValidators.validate(schedule)) {
            null -> {
                markBlocked(
                    app, scheduleId, NotificationScheduleState.SCHEDULED,
                    NotificationBlockReasons.SOURCE_VALIDATOR_UNAVAILABLE
                )
                return
            }
            false -> {
                updateState(app, scheduleId, NotificationScheduleState.CANCELLED)
                return
            }
            true -> Unit
        }

        if (!authorizeL3OrBlock(app, schedule, NotificationScheduleState.SCHEDULED)) return

        val claimed = manager.withOperation { session ->
            session.database.notificationScheduleDao().claimForDelivery(
                scheduleId = scheduleId,
                nowEpochMillis = System.currentTimeMillis()
            )
        }
        if (claimed != 1) return

        try {
            if (!hasNotificationPermission(context)) {
                markBlocked(
                    app, scheduleId, NotificationScheduleState.DELIVERING,
                    NotificationBlockReasons.NOTIFICATION_PERMISSION_DENIED
                )
                return
            }

            when (NotificationSourceValidators.validate(schedule)) {
                null -> {
                    markBlocked(
                        app, scheduleId, NotificationScheduleState.DELIVERING,
                        NotificationBlockReasons.SOURCE_VALIDATOR_UNAVAILABLE
                    )
                    return
                }
                false -> {
                    updateState(
                        app, scheduleId, NotificationScheduleState.CANCELLED,
                        NotificationScheduleState.DELIVERING
                    )
                    return
                }
                true -> Unit
            }

            if (!authorizeL3OrBlock(app, schedule, NotificationScheduleState.DELIVERING)) return

            val channelBlockReason = getChannelBlockReason(context, schedule.channelId)
            if (channelBlockReason != null) {
                markBlocked(
                    app, scheduleId, NotificationScheduleState.DELIVERING,
                    channelBlockReason
                )
                return
            }

            val channelId = schedule.channelId
            if (channelId == null) {
                updateState(
                    app, scheduleId, NotificationScheduleState.BLOCKED,
                    NotificationScheduleState.DELIVERING
                )
                return
            }

            val notification = buildNotification(
                context, schedule, preferences, groupedLow, channelId
            )
            val notificationManager = context.getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager

            notificationManager.notify("lumiere:$scheduleId", 0, notification)

            if (groupedLow) {
                val summary = Notification.Builder(context, channelId)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("Lumière")
                    .setContentText("Tens notificações de baixa prioridade.")
                    .setGroup(LOW_PRIORITY_GROUP)
                    .setGroupSummary(true)
                    .setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
                    .setVisibility(Notification.VISIBILITY_PRIVATE)
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .build()

                notificationManager.notify("lumiere:low:summary", 0, summary)
            }

            updateState(
                app, scheduleId, NotificationScheduleState.DELIVERED,
                NotificationScheduleState.DELIVERING
            )
        } catch (error: Exception) {
            updateState(
                app, scheduleId, NotificationScheduleState.FAILED,
                NotificationScheduleState.DELIVERING
            )
            throw error
        }
    }

    private suspend fun authorizeL3OrBlock(
        app: LumiereApplication,
        schedule: NotificationScheduleEntity,
        expectedState: NotificationScheduleState
    ): Boolean {
        if (schedule.privacyLevel.canonical() != NotificationPrivacyLevel.L3) return true
        val reason = when (NotificationL3AuthorizationProviders.authorize(schedule)) {
            NotificationL3AuthorizationResult.AUTHORIZED -> return true
            NotificationL3AuthorizationResult.DENIED ->
                NotificationBlockReasons.L3_AUTHORIZATION_DENIED
            NotificationL3AuthorizationResult.UNAVAILABLE ->
                NotificationBlockReasons.L3_AUTHORIZATION_UNAVAILABLE
        }
        markBlocked(app, schedule.scheduleId, expectedState, reason)
        return false
    }

    private fun buildNotification(
        context: Context,
        schedule: NotificationScheduleEntity,
        preferences: EffectiveNotificationPreferences,
        groupedLow: Boolean,
        channelId: String
    ): Notification {
        val presentation = NotificationPrivacyPolicy.resolve(
            level = schedule.privacyLevel,
            title = schedule.publicTitle,
            message = schedule.publicMessage,
            showPrivateContentOnLockScreen =
                preferences.showPrivateContentOnLockScreen
        )

        val builder = Notification.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(presentation.title)
            .setContentText(presentation.message)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)

        if (groupedLow) {
            builder
                .setGroup(LOW_PRIORITY_GROUP)
                .setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
        }

        val visibility = when (presentation.lockScreenVisibility) {
            NotificationLockScreenVisibility.PUBLIC -> Notification.VISIBILITY_PUBLIC
            NotificationLockScreenVisibility.PRIVATE -> Notification.VISIBILITY_PRIVATE
            NotificationLockScreenVisibility.SECRET -> Notification.VISIBILITY_SECRET
        }
        builder.setVisibility(visibility)

        if (presentation.publicTitle != null &&
            presentation.publicMessage != null
        ) {
            val publicVersion = Notification.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(presentation.publicTitle)
                .setContentText(presentation.publicMessage)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .build()
            builder.setPublicVersion(publicVersion)
        }

        return builder.build()
    }

    private suspend fun updateState(
        app: LumiereApplication,
        scheduleId: String,
        newState: NotificationScheduleState,
        expectedState: NotificationScheduleState =
            NotificationScheduleState.SCHEDULED
    ) {
        app.databaseLifecycleManager.withOperation { session ->
            session.database.notificationScheduleDao().updateStateIfUnchanged(
                scheduleId = scheduleId,
                expectedState = expectedState,
                newState = newState,
                updatedAtEpochMillis = System.currentTimeMillis()
            )
        }
    }

    private fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private suspend fun markBlocked(
        app: LumiereApplication,
        scheduleId: String,
        expectedState: NotificationScheduleState,
        reason: String
    ) {
        app.databaseLifecycleManager.withOperation { session ->
            session.database.notificationScheduleDao().markBlockedIfUnchanged(
                scheduleId = scheduleId,
                expectedState = expectedState,
                blockReason = reason,
                updatedAtEpochMillis = System.currentTimeMillis()
            )
        }
    }

    private fun getChannelBlockReason(context: Context, channelId: String?): String? {
        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        if (!manager.areNotificationsEnabled()) {
            return NotificationBlockReasons.NOTIFICATIONS_DISABLED
        }
        if (channelId == null) {
            return NotificationBlockReasons.CHANNEL_ASSOCIATION_UNKNOWN
        }

        val channel = manager.getNotificationChannel(channelId)
            ?: return NotificationBlockReasons.CHANNEL_UNAVAILABLE
        if (channel.importance == NotificationManager.IMPORTANCE_NONE) {
            return NotificationBlockReasons.CHANNEL_BLOCKED
        }
        return null
    }
}
