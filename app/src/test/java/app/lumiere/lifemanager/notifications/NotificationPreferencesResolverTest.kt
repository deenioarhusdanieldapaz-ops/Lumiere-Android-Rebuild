package app.lumiere.lifemanager.notifications

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPreferencesResolverTest {

    private class FakePreferencesDao(
        private val global: NotificationPreferencesEntity?,
        private val module: NotificationPreferencesEntity? = null
    ) : NotificationPreferencesDao() {

        override suspend fun getGlobalPreferences() = global

        override suspend fun getPreferences(
            preferenceId: String
        ): NotificationPreferencesEntity? =
            if (preferenceId == "global") global else module

        override suspend fun getModulePreferences(
            moduleId: String
        ): NotificationPreferencesEntity? = module

        override fun observeAllPreferences():
            Flow<List<NotificationPreferencesEntity>> =
            flowOf(listOfNotNull(global, module))

        override fun observeGlobalPreferences():
            Flow<NotificationPreferencesEntity?> = flowOf(global)

        override suspend fun insertPreferences(
            preferences: NotificationPreferencesEntity
        ) = Unit

        override suspend fun updatePreferences(
            preferences: NotificationPreferencesEntity
        ): Int = 1

        override suspend fun deletePreferences(
            preferences: NotificationPreferencesEntity
        ): Int = 1

        override suspend fun deleteModulePreferences(
            preferenceId: String
        ): Int = 1
    }

    private fun globalPreferences() =
        NotificationPreferencesEntity(
            preferenceId = NotificationPreferencesEntity.GLOBAL_ID,
            notificationsEnabled = true,
            advanceNoticeMinutes = 15,
            quietHoursEnabled = true,
            quietHoursStart = "22:00",
            quietHoursEnd = "07:00",
            groupLowPriority = true,
            soundEnabled = true,
            vibrationEnabled = true,
            showPrivateContentOnLockScreen = false
        )

    @Test
    fun absentModulePreferencesInheritAllGlobalValues() = runBlocking {
        val resolver = NotificationPreferencesResolver(
            FakePreferencesDao(globalPreferences())
        )

        val result = resolver.resolve("module-a")

        assertTrue(result.notificationsEnabled)
        assertEquals(15, result.advanceNoticeMinutes)
        assertTrue(result.quietHoursEnabled)
        assertEquals("22:00", result.quietHoursStart)
        assertEquals("07:00", result.quietHoursEnd)
        assertTrue(result.groupLowPriority)
        assertTrue(result.soundEnabled)
        assertTrue(result.vibrationEnabled)
        assertFalse(result.showPrivateContentOnLockScreen)
    }

    @Test
    fun nullFieldsInModuleInheritGlobalValues() = runBlocking {
        val module = NotificationPreferencesEntity(
            preferenceId = "module-a",
            moduleId = "module-a",
            soundEnabled = false
        )

        val resolver = NotificationPreferencesResolver(
            FakePreferencesDao(globalPreferences(), module)
        )

        val result = resolver.resolve("module-a")

        assertTrue(result.notificationsEnabled)
        assertEquals(15, result.advanceNoticeMinutes)
        assertTrue(result.quietHoursEnabled)
        assertFalse(result.soundEnabled)
        assertTrue(result.vibrationEnabled)
    }

    @Test
    fun explicitFalseAndZeroDoNotInheritGlobalValues() = runBlocking {
        val module = NotificationPreferencesEntity(
            preferenceId = "module-a",
            moduleId = "module-a",
            notificationsEnabled = false,
            advanceNoticeMinutes = 0,
            quietHoursEnabled = false,
            groupLowPriority = false,
            soundEnabled = false,
            vibrationEnabled = false
        )

        val resolver = NotificationPreferencesResolver(
            FakePreferencesDao(globalPreferences(), module)
        )

        val result = resolver.resolve("module-a")

        assertFalse(result.notificationsEnabled)
        assertEquals(0, result.advanceNoticeMinutes)
        assertFalse(result.quietHoursEnabled)
        assertFalse(result.groupLowPriority)
        assertFalse(result.soundEnabled)
        assertFalse(result.vibrationEnabled)
    }

    @Test
    fun missingGlobalPreferencesFailsExplicitly() = runBlocking {
        val resolver = NotificationPreferencesResolver(
            FakePreferencesDao(null)
        )

        try {
            resolver.resolve()
            throw AssertionError("Era esperada uma falha sem preferências globais.")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message!!.contains("globais"))
        }
    }

    @Test
    fun moduleCannotEnablePrivateLockScreenContent() = runBlocking {
        val module = NotificationPreferencesEntity(
            preferenceId = "module-a",
            moduleId = "module-a"
        )

        val resolver = NotificationPreferencesResolver(
            FakePreferencesDao(globalPreferences(), module)
        )

        val result = resolver.resolve("module-a")

        assertFalse(result.showPrivateContentOnLockScreen)
    }
}
