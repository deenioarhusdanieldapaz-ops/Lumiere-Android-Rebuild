package app.lumiere.lifemanager.notifications

import java.time.LocalDateTime
import java.time.LocalTime

enum class NotificationDeliveryAction {
    BLOCKED,
    DELIVER_NOW,
    DEFER,
    GROUP_LOW_PRIORITY
}

data class NotificationDeliveryDecision(
    val action: NotificationDeliveryAction,
    val releaseAt: LocalDateTime? = null
)

class NotificationDeliveryPolicy {

    fun evaluate(
        priority: NotificationPriority,
        preferences: EffectiveNotificationPreferences,
        now: LocalDateTime
    ): NotificationDeliveryDecision {

        if (!preferences.notificationsEnabled) {
            return NotificationDeliveryDecision(
                NotificationDeliveryAction.BLOCKED
            )
        }

        // CRITICAL só contorna as horas de silêncio.
        // Não contorna a desativação global.
        if (priority == NotificationPriority.CRITICAL) {
            return NotificationDeliveryDecision(
                NotificationDeliveryAction.DELIVER_NOW
            )
        }

        val quietEnd = activeQuietHoursEnd(
            preferences = preferences,
            now = now
        )

        return when (priority) {
            NotificationPriority.HIGH,
            NotificationPriority.NORMAL -> {
                if (quietEnd != null) {
                    NotificationDeliveryDecision(
                        NotificationDeliveryAction.DEFER,
                        quietEnd
                    )
                } else {
                    NotificationDeliveryDecision(
                        NotificationDeliveryAction.DELIVER_NOW
                    )
                }
            }

            NotificationPriority.LOW -> {
                if (preferences.groupLowPriority) {
                    NotificationDeliveryDecision(
                        NotificationDeliveryAction.GROUP_LOW_PRIORITY,
                        quietEnd
                    )
                } else if (quietEnd != null) {
                    NotificationDeliveryDecision(
                        NotificationDeliveryAction.DEFER,
                        quietEnd
                    )
                } else {
                    NotificationDeliveryDecision(
                        NotificationDeliveryAction.DELIVER_NOW
                    )
                }
            }

            NotificationPriority.CRITICAL -> {
                NotificationDeliveryDecision(
                    NotificationDeliveryAction.DELIVER_NOW
                )
            }
        }
    }

    private fun activeQuietHoursEnd(
        preferences: EffectiveNotificationPreferences,
        now: LocalDateTime
    ): LocalDateTime? {

        if (!preferences.quietHoursEnabled) return null

        val start = LocalTime.parse(preferences.quietHoursStart)
        val end = LocalTime.parse(preferences.quietHoursEnd)
        val current = now.toLocalTime()

        // Horários iguais representam intervalo vazio.
        if (start == end) return null

        val active = if (start < end) {
            !current.isBefore(start) && current.isBefore(end)
        } else {
            !current.isBefore(start) || current.isBefore(end)
        }

        if (!active) return null

        val endDate = when {
            start > end && !current.isBefore(start) ->
                now.toLocalDate().plusDays(1)

            else -> now.toLocalDate()
        }

        return LocalDateTime.of(endDate, end)
    }
}
