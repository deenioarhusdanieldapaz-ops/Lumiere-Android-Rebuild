package app.lumiere.lifemanager.cards.domain

import app.lumiere.lifemanager.notifications.NotificationPrivacyLevel

/** Explicit, non-lossy mapping from the legacy notification classification. */
fun NotificationPrivacyLevel.toUniversalCardPrivacyLevel(): CardPrivacyLevel =
    when (this) {
        NotificationPrivacyLevel.PUBLIC -> CardPrivacyLevel.L0
        NotificationPrivacyLevel.PRIVATE -> CardPrivacyLevel.L2
        NotificationPrivacyLevel.L3 -> CardPrivacyLevel.L3
    }
