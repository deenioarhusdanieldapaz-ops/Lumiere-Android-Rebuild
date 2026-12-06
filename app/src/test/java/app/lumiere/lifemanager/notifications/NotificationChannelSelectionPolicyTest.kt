package app.lumiere.lifemanager.notifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationChannelSelectionPolicyTest {

    @Test
    fun noExistingChannelsAllowsStableChannelCreation() {
        assertFalse(
            NotificationChannelSelectionPolicy
                .hasPotentialLegacyChannel(emptyList())
        )
    }

    @Test
    fun existingStableChannelIsNotConsideredLegacy() {
        assertFalse(
            NotificationChannelSelectionPolicy
                .hasPotentialLegacyChannel(
                    listOf(NotificationChannelIds.STABLE)
                )
        )
    }

    @Test
    fun existingLegacyChannelPreventsAutomaticCreation() {
        assertTrue(
            NotificationChannelSelectionPolicy
                .hasPotentialLegacyChannel(
                    listOf("legacy_notification_channel")
                )
        )
    }

    @Test
    fun stableAndLegacyChannelsRequireConservativeHandling() {
        assertTrue(
            NotificationChannelSelectionPolicy
                .hasPotentialLegacyChannel(
                    listOf(
                        NotificationChannelIds.STABLE,
                        "legacy_notification_channel"
                    )
                )
        )
    }
}
