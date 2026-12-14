package app.lumiere.lifemanager.security

import app.lumiere.lifemanager.cards.domain.CardPrivacyLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensitiveContentAccessPolicyTest {
    @Test
    fun l0AndL1DoNotRequireAuthenticationOrSecureWindow() {
        listOf(CardPrivacyLevel.L0, CardPrivacyLevel.L1).forEach { level ->
            assertFalse(SensitiveContentAccessPolicy.requiresAuthentication(level))
            assertFalse(SensitiveContentAccessPolicy.requiresSecureWindow(level))
            assertTrue(SensitiveContentAccessPolicy.mayDisplay(level, false))
        }
    }

    @Test
    fun l2AndL3RequireFreshAuthenticationAndSecureWindow() {
        listOf(CardPrivacyLevel.L2, CardPrivacyLevel.L3).forEach { level ->
            assertTrue(SensitiveContentAccessPolicy.requiresAuthentication(level))
            assertTrue(SensitiveContentAccessPolicy.requiresSecureWindow(level))
            assertFalse(SensitiveContentAccessPolicy.mayDisplay(level, false))
            assertTrue(SensitiveContentAccessPolicy.mayDisplay(level, true))
        }
    }

    @Test
    fun mostRestrictiveClassificationAlwaysWins() {
        assertEquals(
            CardPrivacyLevel.L3,
            SensitiveContentAccessPolicy.mostRestrictive(
                listOf(CardPrivacyLevel.L0, CardPrivacyLevel.L1, CardPrivacyLevel.L3)
            )
        )
        assertEquals(
            CardPrivacyLevel.L0,
            SensitiveContentAccessPolicy.mostRestrictive(emptyList())
        )
    }
}
