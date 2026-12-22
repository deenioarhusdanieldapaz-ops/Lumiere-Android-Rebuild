package app.lumiere.lifemanager.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationSchedulingPrivacyPolicyTest {
    @Test
    fun l3IsProhibitedEvenWhenAnAuthorizationProviderCouldGrantAccess() {
        assertEquals(
            NotificationBlockReasons.L3_NOTIFICATION_PROHIBITED,
            NotificationSchedulingPrivacyPolicy.blockReason(NotificationPrivacyLevel.L3)
        )
    }

    @Test
    fun l0L1AndL2RemainEligibleForTheirOwnDeliveryPolicies() {
        assertNull(NotificationSchedulingPrivacyPolicy.blockReason(NotificationPrivacyLevel.L0))
        assertNull(NotificationSchedulingPrivacyPolicy.blockReason(NotificationPrivacyLevel.L1))
        assertNull(NotificationSchedulingPrivacyPolicy.blockReason(NotificationPrivacyLevel.L2))
    }

    @Test
    fun legacyPrivateLevelUsesCanonicalClassification() {
        assertNull(NotificationSchedulingPrivacyPolicy.blockReason(NotificationPrivacyLevel.PRIVATE))
    }
}
