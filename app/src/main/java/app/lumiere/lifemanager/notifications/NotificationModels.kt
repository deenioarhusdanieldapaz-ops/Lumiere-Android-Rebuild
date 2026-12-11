package app.lumiere.lifemanager.notifications

enum class NotificationPriority {
    CRITICAL,
    HIGH,
    NORMAL,
    LOW
}

enum class NotificationScheduleState {
    SCHEDULED, DELIVERING,
    DELIVERED,
    BLOCKED,
    CANCELLED,
    FAILED
}

enum class NotificationPrivacyLevel {
    PUBLIC,
    PRIVATE,
    L3
}

data class EffectiveNotificationPreferences(
    val notificationsEnabled: Boolean,
    val advanceNoticeMinutes: Int,
    val quietHoursEnabled: Boolean,
    val quietHoursStart: String,
    val quietHoursEnd: String,
    val groupLowPriority: Boolean,
    val soundEnabled: Boolean,
    val vibrationEnabled: Boolean,
    val showPrivateContentOnLockScreen: Boolean
) {
    init {
        require(advanceNoticeMinutes >= 0) {
            "A antecedência não pode ser negativa."
        }
    }
}

/**
 * Identificadores estáveis dos canais Android.
 * Canais antigos não devem ser substituídos automaticamente.
 */
object NotificationChannelIds {
    const val STABLE = "lumiere_notifications"
}

/**
 * Códigos persistentes para explicar o estado BLOCKED.
 */
object NotificationBlockReasons {
    const val SOURCE_VALIDATOR_UNAVAILABLE =
        "SOURCE_VALIDATOR_UNAVAILABLE"

    const val NOTIFICATION_PERMISSION_DENIED =
        "NOTIFICATION_PERMISSION_DENIED"

    const val NOTIFICATIONS_DISABLED =
        "NOTIFICATIONS_DISABLED"

    const val CHANNEL_BLOCKED =
        "CHANNEL_BLOCKED"

    const val CHANNEL_UNAVAILABLE =
        "CHANNEL_UNAVAILABLE"

    const val CHANNEL_ASSOCIATION_UNKNOWN =
        "CHANNEL_ASSOCIATION_UNKNOWN"

    const val POLICY_DISABLED =
        "POLICY_DISABLED"
}
