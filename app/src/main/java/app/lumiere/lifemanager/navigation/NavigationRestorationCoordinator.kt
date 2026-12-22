package app.lumiere.lifemanager.navigation

import java.util.UUID
import java.util.concurrent.CompletableFuture

sealed interface NavigationRestorationResult {
    data class Resolved(
        val destinationRouteId: String,
        val navigationPerformed: Boolean
    ) : NavigationRestorationResult

    data class Rejected(val reason: String) : NavigationRestorationResult
}

/**
 * Applies the declared restoration policy through the universal navigation coordinator.
 *
 * The resolver chooses a target but never grants access. Any redirect is submitted through
 * the normal coordinator, so the destination must pass the same access and preparation
 * pipeline as an ordinary navigation request.
 */
class NavigationRestorationCoordinator(
    private val routeRegistry: RouteRegistry,
    private val navigationCoordinator: UniversalNavigationCoordinator,
    private val safeRootRouteId: String
) {
    fun restore(restoredRouteId: String?): CompletableFuture<NavigationRestorationResult> {
        val resolution = NavigationRestorationResolver.resolve(
            restoredRouteId = restoredRouteId,
            catalog = routeRegistry.catalog(),
            safeRootRouteId = safeRootRouteId
        )
        if (resolution is NavigationRestorationResolution.Rejected) {
            return CompletableFuture.completedFuture(
                NavigationRestorationResult.Rejected(resolution.reason)
            )
        }

        val destination = (resolution as NavigationRestorationResolution.Resolved).destination
        val targetRouteId = destination.contract.routeId
        if (targetRouteId == restoredRouteId) {
            return CompletableFuture.completedFuture(
                NavigationRestorationResult.Resolved(
                    destinationRouteId = targetRouteId,
                    navigationPerformed = false
                )
            )
        }

        val request = UniversalNavigationRequest(
            requestId = "restore-${UUID.randomUUID()}",
            routeId = targetRouteId,
            requestedAtEpochMillis = System.currentTimeMillis(),
            purpose = "RESTORE_DESTINATION"
        )
        return try {
            navigationCoordinator.submit(request).thenApply { result ->
                if (result.outcome == NavigationRequestOutcome.SUCCESS) {
                    NavigationRestorationResult.Resolved(
                        destinationRouteId = targetRouteId,
                        navigationPerformed = true
                    )
                } else {
                    NavigationRestorationResult.Rejected(
                        "RESTORATION_NAVIGATION_${result.outcome}"
                    )
                }
            }
        } catch (_: Exception) {
            CompletableFuture.completedFuture(
                NavigationRestorationResult.Rejected("RESTORATION_NAVIGATION_FAILED")
            )
        }
    }
}
