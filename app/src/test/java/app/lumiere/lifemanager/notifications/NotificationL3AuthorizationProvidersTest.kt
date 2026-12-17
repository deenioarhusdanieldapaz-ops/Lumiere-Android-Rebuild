package app.lumiere.lifemanager.notifications

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationL3AuthorizationProvidersTest {
    private val moduleId = "l3.authorization.test"

    @After
    fun tearDown() {
        NotificationL3AuthorizationProviders.unregister(moduleId)
    }

    @Test
    fun missingProviderFailsClosed() = runBlocking {
        assertEquals(NotificationL3AuthorizationResult.UNAVAILABLE,
            NotificationL3AuthorizationProviders.authorize(testSchedule()))
    }

    @Test
    fun providerCanGrantOrDenyAuthorization() = runBlocking {
        NotificationL3AuthorizationProviders.register(moduleId) { true }
        assertEquals(NotificationL3AuthorizationResult.AUTHORIZED,
            NotificationL3AuthorizationProviders.authorize(testSchedule()))
        NotificationL3AuthorizationProviders.register(moduleId) { false }
        assertEquals(NotificationL3AuthorizationResult.DENIED,
            NotificationL3AuthorizationProviders.authorize(testSchedule()))
    }

    @Test
    fun providerFailureFailsClosed() = runBlocking {
        NotificationL3AuthorizationProviders.register(moduleId) { error("unavailable") }
        assertEquals(NotificationL3AuthorizationResult.UNAVAILABLE,
            NotificationL3AuthorizationProviders.authorize(testSchedule()))
    }

    private fun testSchedule() = NotificationScheduleEntity(
        scheduleId = "schedule-1",
        stableKey = "stable-1",
        sourceModuleId = moduleId,
        sourceRecordId = "record-1",
        notificationType = "test",
        priority = NotificationPriority.NORMAL,
        privacyLevel = NotificationPrivacyLevel.L3,
        scheduledAtEpochMillis = 1L,
        advanceNoticeMinutes = 0,
        state = NotificationScheduleState.SCHEDULED,
        createdAtEpochMillis = 1L,
        updatedAtEpochMillis = 1L
    )
}
