package app.lumiere.lifemanager.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NotificationEntityValidationTest {

    private fun schedule(
        privacy: NotificationPrivacyLevel =
            NotificationPrivacyLevel.PUBLIC,
        title: String? = "Título público",
        message: String? = "Mensagem pública",
        advance: Int = 15
    ) = NotificationScheduleEntity(
        scheduleId = "schedule-1",
        stableKey = "module-a:record-1",
        sourceModuleId = "module-a",
        sourceRecordId = "record-1",
        notificationType = "REMINDER",
        priority = NotificationPriority.NORMAL,
        privacyLevel = privacy,
        scheduledAtEpochMillis = 1000L,
        advanceNoticeMinutes = advance,
        state = NotificationScheduleState.SCHEDULED,
        publicTitle = title,
        publicMessage = message,
        createdAtEpochMillis = 100L,
        updatedAtEpochMillis = 100L
    )

    @Test
    fun l3ScheduleRejectsAnyPublicTitle() {
        try {
            schedule(
                privacy = NotificationPrivacyLevel.L3,
                title = "Conteúdo privado",
                message = null
            )
            throw AssertionError("L3 não pode guardar título público.")
        } catch (expected: IllegalArgumentException) {
            assertFalse(expected.message.isNullOrBlank())
        }
    }

    @Test
    fun l3ScheduleRejectsAnyPublicMessage() {
        try {
            schedule(
                privacy = NotificationPrivacyLevel.L3,
                title = null,
                message = "Conteúdo privado"
            )
            throw AssertionError("L3 não pode guardar mensagem pública.")
        } catch (expected: IllegalArgumentException) {
            assertFalse(expected.message.isNullOrBlank())
        }
    }

    @Test
    fun l3ScheduleAcceptsNullPublicContent() {
        val result = schedule(
            privacy = NotificationPrivacyLevel.L3,
            title = null,
            message = null
        )

        assertEquals(NotificationPrivacyLevel.L3, result.privacyLevel)
        assertEquals(null, result.publicTitle)
        assertEquals(null, result.publicMessage)
    }

    @Test
    fun scheduleRejectsNegativeAdvanceNotice() {
        try {
            schedule(advance = -1)
            throw AssertionError("Antecedência negativa não é permitida.")
        } catch (expected: IllegalArgumentException) {
            assertFalse(expected.message.isNullOrBlank())
        }
    }

    @Test
    fun globalPreferencesKeepLockScreenPrivateContentDisabled() {
        val global = NotificationPreferencesEntity(
            preferenceId = NotificationPreferencesEntity.GLOBAL_ID,
            showPrivateContentOnLockScreen = false
        )

        assertFalse(global.showPrivateContentOnLockScreen)
    }

    @Test
    fun modulePreferencesCannotEnablePrivateLockScreenContent() {
        try {
            NotificationPreferencesEntity(
                preferenceId = "module-a",
                moduleId = "module-a",
                showPrivateContentOnLockScreen = true
            )
            throw AssertionError(
                "Um módulo não pode ativar conteúdo privado no lockscreen."
            )
        } catch (expected: IllegalArgumentException) {
            assertFalse(expected.message.isNullOrBlank())
        }
    }
}
