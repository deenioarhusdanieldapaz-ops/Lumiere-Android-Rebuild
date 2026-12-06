package app.lumiere.lifemanager.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.provider.Settings

internal object NotificationChannelSelectionPolicy {

    fun hasPotentialLegacyChannel(
        channelIds: Collection<String>
    ): Boolean {
        return channelIds.any {
            it != NotificationChannelIds.STABLE
        }
    }
}

internal object NotificationChannelProvisioner {

    fun ensure(
        context: Context,
        preferences: EffectiveNotificationPreferences
    ): String? {
        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        val existingChannels = manager.notificationChannels

        if (
            NotificationChannelSelectionPolicy
                .hasPotentialLegacyChannel(
                    existingChannels.map { it.id }
                )
        ) {
            return null
        }

        val existing = manager.getNotificationChannel(
            NotificationChannelIds.STABLE
        )

        if (existing != null) {
            return NotificationChannelIds.STABLE
        }

        val channel = NotificationChannel(
            NotificationChannelIds.STABLE,
            "Lumière",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notificações do Lumière"
            enableVibration(preferences.vibrationEnabled)

            if (preferences.soundEnabled) {
                setSound(
                    Settings.System.DEFAULT_NOTIFICATION_URI,
                    AudioAttributes.Builder()
                        .setUsage(
                            AudioAttributes.USAGE_NOTIFICATION
                        )
                        .setContentType(
                            AudioAttributes.CONTENT_TYPE_SONIFICATION
                        )
                        .build()
                )
            } else {
                setSound(null, null)
            }
        }

        manager.createNotificationChannel(channel)

        return manager.getNotificationChannel(
            NotificationChannelIds.STABLE
        )?.id
    }
}
