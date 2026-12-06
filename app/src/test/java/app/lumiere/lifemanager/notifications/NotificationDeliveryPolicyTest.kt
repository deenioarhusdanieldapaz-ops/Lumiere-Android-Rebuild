package app.lumiere.lifemanager.notifications

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationDeliveryPolicyTest {

    private val policy = NotificationDeliveryPolicy()

    private fun preferences(
        notificationsEnabled: Boolean = true,
        quietHoursEnabled: Boolean = false,
        quietHoursStart: String = "22:00",
        quietHoursEnd: String = "07:00",
        groupLowPriority: Boolean = true
    ) = EffectiveNotificationPreferences(
        notificationsEnabled = notificationsEnabled,
        advanceNoticeMinutes = 15,
        quietHoursEnabled = quietHoursEnabled,
        quietHoursStart = quietHoursStart,
        quietHoursEnd = quietHoursEnd,
        groupLowPriority = groupLowPriority,
        soundEnabled = true,
        vibrationEnabled = true,
        showPrivateContentOnLockScreen = false
    )

    @Test
    fun disabledNotificationsBlockCritical() {
        val result = policy.evaluate(
            NotificationPriority.CRITICAL,
            preferences(notificationsEnabled = false),
            LocalDateTime.of(2026, 12, 6, 23, 0)
        )

        assertEquals(
            NotificationDeliveryAction.BLOCKED,
            result.action
        )
    }

    @Test
    fun criticalBypassesQuietHours() {
        val result = policy.evaluate(
            NotificationPriority.CRITICAL,
            preferences(quietHoursEnabled = true),
            LocalDateTime.of(2026, 12, 6, 23, 0)
        )

        assertEquals(
            NotificationDeliveryAction.DELIVER_NOW,
            result.action
        )
    }

    @Test
    fun highPriorityIsDeferredAcrossMidnight() {
        val result = policy.evaluate(
            NotificationPriority.HIGH,
            preferences(quietHoursEnabled = true),
            LocalDateTime.of(2026, 12, 6, 23, 30)
        )

        assertEquals(
            NotificationDeliveryAction.DEFER,
            result.action
        )

        assertEquals(
            LocalDateTime.of(2026, 12, 7, 7, 0),
            result.releaseAt
        )
    }

    @Test
    fun normalPriorityIsDeliveredOutsideQuietHours() {
        val result = policy.evaluate(
            NotificationPriority.NORMAL,
            preferences(quietHoursEnabled = true),
            LocalDateTime.of(2026, 12, 6, 12, 0)
        )

        assertEquals(
            NotificationDeliveryAction.DELIVER_NOW,
            result.action
        )
    }

    @Test
    fun lowPriorityIsGroupedWhenGroupingIsEnabled() {
        val result = policy.evaluate(
            NotificationPriority.LOW,
            preferences(groupLowPriority = true),
            LocalDateTime.of(2026, 12, 6, 12, 0)
        )

        assertEquals(
            NotificationDeliveryAction.GROUP_LOW_PRIORITY,
            result.action
        )
    }

    @Test
    fun lowPriorityIsDeferredWhenGroupingIsDisabledDuringQuietHours() {
        val result = policy.evaluate(
            NotificationPriority.LOW,
            preferences(
                quietHoursEnabled = true,
                groupLowPriority = false
            ),
            LocalDateTime.of(2026, 12, 6, 23, 30)
        )

        assertEquals(
            NotificationDeliveryAction.DEFER,
            result.action
        )
    }

    @Test
    fun equalQuietHoursRepresentAnEmptyInterval() {
        val result = policy.evaluate(
            NotificationPriority.NORMAL,
            preferences(
                quietHoursEnabled = true,
                quietHoursStart = "22:00",
                quietHoursEnd = "22:00"
            ),
            LocalDateTime.of(2026, 12, 6, 23, 0)
        )

        assertEquals(
            NotificationDeliveryAction.DELIVER_NOW,
            result.action
        )
    }
}
