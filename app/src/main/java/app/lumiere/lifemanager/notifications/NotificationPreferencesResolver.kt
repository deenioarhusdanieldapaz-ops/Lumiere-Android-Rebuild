package app.lumiere.lifemanager.notifications

import java.time.LocalTime

class NotificationPreferencesResolver(
    private val preferencesDao: NotificationPreferencesDao
) {

    suspend fun resolve(
        moduleId: String? = null
    ): EffectiveNotificationPreferences {

        require(moduleId == null || moduleId.isNotBlank()) {
            "O identificador do módulo não pode estar vazio."
        }

        val global = preferencesDao.getGlobalPreferences()
            ?: throw IllegalStateException(
                "As preferências globais obrigatórias não existem."
            )

        val module = moduleId?.let {
            preferencesDao.getModulePreferences(it)
        }

        fun booleanValue(
            moduleValue: Boolean?,
            globalValue: Boolean?,
            defaultValue: Boolean
        ): Boolean = moduleValue ?: globalValue ?: defaultValue

        fun integerValue(
            moduleValue: Int?,
            globalValue: Int?,
            defaultValue: Int
        ): Int {
            val value = moduleValue ?: globalValue ?: defaultValue
            require(value >= 0) {
                "A antecedência não pode ser negativa."
            }
            return value
        }

        fun timeValue(
            moduleValue: String?,
            globalValue: String?,
            defaultValue: String
        ): String {
            val value = moduleValue ?: globalValue ?: defaultValue
            LocalTime.parse(value)
            return value
        }

        return EffectiveNotificationPreferences(
            notificationsEnabled = booleanValue(
                module?.notificationsEnabled,
                global.notificationsEnabled,
                true
            ),
            advanceNoticeMinutes = integerValue(
                module?.advanceNoticeMinutes,
                global.advanceNoticeMinutes,
                15
            ),
            quietHoursEnabled = booleanValue(
                module?.quietHoursEnabled,
                global.quietHoursEnabled,
                false
            ),
            quietHoursStart = timeValue(
                module?.quietHoursStart,
                global.quietHoursStart,
                "22:00"
            ),
            quietHoursEnd = timeValue(
                module?.quietHoursEnd,
                global.quietHoursEnd,
                "07:00"
            ),
            groupLowPriority = booleanValue(
                module?.groupLowPriority,
                global.groupLowPriority,
                true
            ),
            soundEnabled = booleanValue(
                module?.soundEnabled,
                global.soundEnabled,
                true
            ),
            vibrationEnabled = booleanValue(
                module?.vibrationEnabled,
                global.vibrationEnabled,
                true
            ),
            showPrivateContentOnLockScreen =
                global.showPrivateContentOnLockScreen
        )
    }
}
