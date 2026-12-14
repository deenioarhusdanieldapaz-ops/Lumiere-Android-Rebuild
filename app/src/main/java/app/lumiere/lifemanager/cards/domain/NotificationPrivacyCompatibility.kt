package app.lumiere.lifemanager.cards.domain

import app.lumiere.lifemanager.notifications.NotificationPrivacyLevel

/** Explicit mapping from notification privacy, including persisted legacy names. */
fun NotificationPrivacyLevel.toUniversalCardPrivacyLevel(): CardPrivacyLevel =
    when (canonical()) {
        NotificationPrivacyLevel.L0 -> CardPrivacyLevel.L0
        NotificationPrivacyLevel.L1 -> CardPrivacyLevel.L1
        NotificationPrivacyLevel.L2 -> CardPrivacyLevel.L2
        NotificationPrivacyLevel.L3 -> CardPrivacyLevel.L3
        NotificationPrivacyLevel.PUBLIC,
        NotificationPrivacyLevel.PRIVATE -> error("Nível legado não foi normalizado.")
    }
