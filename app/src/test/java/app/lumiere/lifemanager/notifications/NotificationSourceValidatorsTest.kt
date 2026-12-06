package app.lumiere.lifemanager.notifications

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class NotificationSourceValidatorsTest {

    private val moduleId = "test-module"

    private val schedule = NotificationScheduleEntity(
        scheduleId = "schedule-test-1",
        stableKey = "test-module:record-1",
        sourceModuleId = moduleId,
        sourceRecordId = "record-1",
        notificationType = "TEST",
        priority = NotificationPriority.NORMAL,
        privacyLevel = NotificationPrivacyLevel.PUBLIC,
        scheduledAtEpochMillis = 1_000L,
        advanceNoticeMinutes = 15,
        state = NotificationScheduleState.SCHEDULED,
        publicTitle = "Teste",
        publicMessage = "Mensagem de teste",
        createdAtEpochMillis = 1L,
        updatedAtEpochMillis = 1L
    )

    @Before
    fun setUp() {
        NotificationSourceValidators.unregister(moduleId)
    }

    @After
    fun tearDown() {
        NotificationSourceValidators.unregister(moduleId)
    }

    @Test
    fun missingValidatorReturnsNull() = runBlocking {
        assertEquals(
            null,
            NotificationSourceValidators.validate(schedule)
        )
    }

    @Test
    fun registeredValidatorCanConfirmValidSource() = runBlocking {
        NotificationSourceValidators.register(moduleId) {
            true
        }

        assertEquals(
            true,
            NotificationSourceValidators.validate(schedule)
        )
    }

    @Test
    fun registeredValidatorCanRejectInvalidSource() = runBlocking {
        NotificationSourceValidators.register(moduleId) {
            false
        }

        assertEquals(
            false,
            NotificationSourceValidators.validate(schedule)
        )
    }

    @Test
    fun unregisterRestoresMissingValidatorResult() = runBlocking {
        NotificationSourceValidators.register(moduleId) {
            true
        }

        NotificationSourceValidators.unregister(moduleId)

        assertEquals(
            null,
            NotificationSourceValidators.validate(schedule)
        )
    }
}
