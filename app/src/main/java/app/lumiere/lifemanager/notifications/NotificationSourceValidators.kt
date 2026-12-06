package app.lumiere.lifemanager.notifications

import java.util.concurrent.ConcurrentHashMap

fun interface NotificationSourceValidator {
    suspend fun isStillValid(
        schedule: NotificationScheduleEntity
    ): Boolean
}

object NotificationSourceValidators {

    private val validators =
        ConcurrentHashMap<String, NotificationSourceValidator>()

    fun register(
        moduleId: String,
        validator: NotificationSourceValidator
    ) {
        require(moduleId.isNotBlank())
        validators[moduleId] = validator
    }

    fun unregister(moduleId: String) {
        validators.remove(moduleId)
    }

    suspend fun validate(
        schedule: NotificationScheduleEntity
    ): Boolean? {
        val validator = validators[schedule.sourceModuleId]
            ?: return null

        return validator.isStillValid(schedule)
    }
}
