package app.lumiere.lifemanager.notifications

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationPrivacyPolicyTest {
    @Test
    fun l0MayShowPublicContent() {
        val result = NotificationPrivacyPolicy.resolve(
            NotificationPrivacyLevel.L0, "Título", "Mensagem", false
        )
        assertEquals("Título", result.title)
        assertEquals("Mensagem", result.message)
        assertEquals(NotificationLockScreenVisibility.PUBLIC, result.lockScreenVisibility)
        assertEquals(null, result.publicTitle)
    }

    @Test
    fun l1HidesLockScreenContentByDefault() {
        val result = NotificationPrivacyPolicy.resolve(
            NotificationPrivacyLevel.L1, "Pessoal", "Detalhe pessoal", false
        )
        assertEquals("Pessoal", result.title)
        assertEquals(NotificationLockScreenVisibility.PRIVATE, result.lockScreenVisibility)
        assertEquals(NotificationPrivacyPolicy.GENERIC_TITLE, result.publicTitle)
        assertEquals(NotificationPrivacyPolicy.GENERIC_MESSAGE, result.publicMessage)
    }

    @Test
    fun globalPreferenceCanExposeL1Only() {
        val result = NotificationPrivacyPolicy.resolve(
            NotificationPrivacyLevel.L1, "Pessoal", "Detalhe pessoal", true
        )
        assertEquals("Pessoal", result.title)
        assertEquals(NotificationLockScreenVisibility.PUBLIC, result.lockScreenVisibility)
        assertEquals(null, result.publicTitle)
    }

    @Test
    fun l2NeverExposesContentEvenWhenLockScreenPreferenceIsEnabled() {
        val result = NotificationPrivacyPolicy.resolve(
            NotificationPrivacyLevel.L2, "Confidencial", "Segredo", true
        )
        assertEquals(NotificationPrivacyPolicy.GENERIC_TITLE, result.title)
        assertEquals(NotificationPrivacyPolicy.GENERIC_MESSAGE, result.message)
        assertEquals(NotificationLockScreenVisibility.PRIVATE, result.lockScreenVisibility)
        assertEquals(NotificationPrivacyPolicy.GENERIC_TITLE, result.publicTitle)
    }

    @Test
    fun l3AlwaysUsesGenericSecretNotification() {
        val result = NotificationPrivacyPolicy.resolve(
            NotificationPrivacyLevel.L3, null, null, true
        )
        assertEquals(NotificationPrivacyPolicy.GENERIC_TITLE, result.title)
        assertEquals(NotificationPrivacyPolicy.GENERIC_MESSAGE, result.message)
        assertEquals(NotificationLockScreenVisibility.SECRET, result.lockScreenVisibility)
        assertEquals(null, result.publicTitle)
    }

    @Test
    fun l3NeverExposesSuppliedContentRegardlessOfLockScreenPreference() {
        listOf(false, true).forEach { showPrivateContent ->
            val result = NotificationPrivacyPolicy.resolve(
                NotificationPrivacyLevel.L3,
                "Título confidencial",
                "Mensagem confidencial",
                showPrivateContent
            )

            assertEquals(NotificationPrivacyPolicy.GENERIC_TITLE, result.title)
            assertEquals(NotificationPrivacyPolicy.GENERIC_MESSAGE, result.message)
            assertEquals(NotificationLockScreenVisibility.SECRET, result.lockScreenVisibility)
            assertEquals(null, result.publicTitle)
            assertEquals(null, result.publicMessage)
        }
    }

    @Test
    fun legacyPrivacyNamesRemainCompatible() {
        assertEquals(
            NotificationPrivacyLevel.L0,
            NotificationPrivacyLevel.PUBLIC.canonical()
        )
        assertEquals(
            NotificationPrivacyLevel.L2,
            NotificationPrivacyLevel.PRIVATE.canonical()
        )
    }
}
