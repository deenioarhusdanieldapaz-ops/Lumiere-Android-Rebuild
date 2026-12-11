package app.lumiere.lifemanager.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

object NotificationAlarmScheduler {

    const val ACTION_DELIVER =
        "app.lumiere.lifemanager.notifications.DELIVER"

    const val EXTRA_SCHEDULE_ID = "schedule_id"

    fun scheduleAt(
        context: Context,
        scheduleId: String,
        triggerAtEpochMillis: Long
    ) {
        require(scheduleId.isNotBlank())

        val alarmManager = context.getSystemService(
            Context.ALARM_SERVICE
        ) as AlarmManager

        val pendingIntent = pendingIntent(context, scheduleId)

        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAtEpochMillis.coerceAtLeast(
                System.currentTimeMillis()
            ),
            pendingIntent
        )
    }

    fun cancel(
        context: Context,
        scheduleId: String
    ) {
        val alarmManager = context.getSystemService(
            Context.ALARM_SERVICE
        ) as AlarmManager

        alarmManager.cancel(
            pendingIntent(context, scheduleId)
        )
    }

    private fun pendingIntent(
        context: Context,
        scheduleId: String
    ): PendingIntent {
        val intent = Intent(
            context,
            NotificationAlarmReceiver::class.java
        ).apply {
            action = ACTION_DELIVER
            data = Uri.parse(
                "lumiere://notification/$scheduleId"
            )
            putExtra(EXTRA_SCHEDULE_ID, scheduleId)
        }

        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )
    }
}
