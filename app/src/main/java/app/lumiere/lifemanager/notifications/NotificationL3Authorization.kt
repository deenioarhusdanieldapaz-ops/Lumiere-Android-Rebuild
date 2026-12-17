package app.lumiere.lifemanager.notifications

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException

/** Owner-module authorization is evaluated at delivery time; source validity is not authorization. */
fun interface NotificationL3AuthorizationProvider {
    suspend fun isAuthorized(schedule: NotificationScheduleEntity): Boolean
}

enum class NotificationL3AuthorizationResult { AUTHORIZED, DENIED, UNAVAILABLE }

/** Missing providers and provider failures fail closed. */
object NotificationL3AuthorizationProviders {
    private val providers = ConcurrentHashMap<String, NotificationL3AuthorizationProvider>()

    fun register(moduleId: String, provider: NotificationL3AuthorizationProvider) {
        require(moduleId.isNotBlank())
        providers[moduleId] = provider
    }

    fun unregister(moduleId: String) {
        providers.remove(moduleId)
    }

    suspend fun authorize(schedule: NotificationScheduleEntity): NotificationL3AuthorizationResult {
        val provider = providers[schedule.sourceModuleId]
            ?: return NotificationL3AuthorizationResult.UNAVAILABLE
        return try {
            if (provider.isAuthorized(schedule)) NotificationL3AuthorizationResult.AUTHORIZED
            else NotificationL3AuthorizationResult.DENIED
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            NotificationL3AuthorizationResult.UNAVAILABLE
        }
    }
}
