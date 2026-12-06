package app.lumiere.lifemanager.notifications

enum class NotificationPriority {
    CRITICAL,
    HIGH,
    NORMAL,
    LOW
}

enum class NotificationScheduleState {
    SCHEDULED,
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
