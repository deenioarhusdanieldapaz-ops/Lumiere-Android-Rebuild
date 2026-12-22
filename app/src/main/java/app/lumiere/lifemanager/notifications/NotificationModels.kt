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

/**
 * L0-L3 are the canonical privacy levels. PUBLIC and PRIVATE remain readable
 * because those names may already exist in Room rows on installed devices.
 */
enum class NotificationPrivacyLevel {
    L0, L1, L2, L3,
    @Deprecated("Use L0")
    PUBLIC,
    @Deprecated("Use L2")
    PRIVATE;

    fun canonical(): NotificationPrivacyLevel = when (this) {
        PUBLIC -> L0
        PRIVATE -> L2
        else -> this
    }
}

enum class NotificationLockScreenVisibility {
    PUBLIC,
    PRIVATE,
    SECRET
}

data class NotificationContentPresentation(
    val title: String,
    val message: String,
    val lockScreenVisibility: NotificationLockScreenVisibility,
    val publicTitle: String?,
    val publicMessage: String?
)

/**
 * A single fail-closed policy for notification content.
 * The lock-screen preference can expose L1 only; it never weakens L2 or L3.
 */
object NotificationPrivacyPolicy {
    const val GENERIC_TITLE = "Lumière"
    const val GENERIC_MESSAGE = "Tens uma notificação."

    fun resolve(
        level: NotificationPrivacyLevel,
        title: String?,
        message: String?,
        showPrivateContentOnLockScreen: Boolean
    ): NotificationContentPresentation {
        val safeTitle = title?.takeIf(String::isNotBlank) ?: GENERIC_TITLE
        val safeMessage = message?.takeIf(String::isNotBlank) ?: GENERIC_MESSAGE

        return when (level.canonical()) {
            NotificationPrivacyLevel.L0 -> NotificationContentPresentation(
                title = safeTitle,
                message = safeMessage,
                lockScreenVisibility = NotificationLockScreenVisibility.PUBLIC,
                publicTitle = null,
                publicMessage = null
            )

            NotificationPrivacyLevel.L1 -> if (showPrivateContentOnLockScreen) {
                NotificationContentPresentation(
                    title = safeTitle,
                    message = safeMessage,
                    lockScreenVisibility = NotificationLockScreenVisibility.PUBLIC,
                    publicTitle = null,
                    publicMessage = null
                )
            } else {
                NotificationContentPresentation(
                    title = safeTitle,
                    message = safeMessage,
                    lockScreenVisibility = NotificationLockScreenVisibility.PRIVATE,
                    publicTitle = GENERIC_TITLE,
                    publicMessage = GENERIC_MESSAGE
                )
            }

            NotificationPrivacyLevel.L2 -> NotificationContentPresentation(
                title = GENERIC_TITLE,
                message = GENERIC_MESSAGE,
                lockScreenVisibility = NotificationLockScreenVisibility.PRIVATE,
                publicTitle = GENERIC_TITLE,
                publicMessage = GENERIC_MESSAGE
            )

            NotificationPrivacyLevel.L3 -> NotificationContentPresentation(
                title = GENERIC_TITLE,
                message = GENERIC_MESSAGE,
                lockScreenVisibility = NotificationLockScreenVisibility.SECRET,
                publicTitle = null,
                publicMessage = null
            )

            NotificationPrivacyLevel.PUBLIC,
            NotificationPrivacyLevel.PRIVATE -> error("Nível legado não foi normalizado.")
        }
    }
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
    const val SOURCE_VALIDATOR_UNAVAILABLE = "SOURCE_VALIDATOR_UNAVAILABLE"
    const val NOTIFICATION_PERMISSION_DENIED = "NOTIFICATION_PERMISSION_DENIED"
    const val NOTIFICATIONS_DISABLED = "NOTIFICATIONS_DISABLED"
    const val CHANNEL_BLOCKED = "CHANNEL_BLOCKED"
    const val CHANNEL_UNAVAILABLE = "CHANNEL_UNAVAILABLE"
    const val CHANNEL_ASSOCIATION_UNKNOWN = "CHANNEL_ASSOCIATION_UNKNOWN"
    const val POLICY_DISABLED = "POLICY_DISABLED"
    const val L3_AUTHORIZATION_DENIED = "L3_AUTHORIZATION_DENIED"
    const val L3_AUTHORIZATION_UNAVAILABLE = "L3_AUTHORIZATION_UNAVAILABLE"
    const val L3_NOTIFICATION_PROHIBITED = "L3_NOTIFICATION_PROHIBITED"
}

/** L3 content is never delivered through Android notifications, regardless of authorization. */
object NotificationSchedulingPrivacyPolicy {
    fun blockReason(level: NotificationPrivacyLevel): String? =
        if (level.canonical() == NotificationPrivacyLevel.L3) {
            NotificationBlockReasons.L3_NOTIFICATION_PROHIBITED
        } else {
            null
        }
}
