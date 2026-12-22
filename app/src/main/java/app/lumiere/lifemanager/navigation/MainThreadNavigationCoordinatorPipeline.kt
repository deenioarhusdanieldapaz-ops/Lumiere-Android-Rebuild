package app.lumiere.lifemanager.navigation

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CompletableFuture

/**
 * Runtime adapter for the two currently implemented public global destinations.
 * NavController mutations are dispatched to the Android main thread; coordinator work
 * and asynchronous access checks remain off the UI thread.
 */
class MainThreadNavigationCoordinatorPipeline(
    private val navigationStateManager: NavigationStateManager,
    private val mainHandler: Handler
) : NavigationCoordinatorPipeline {

    override fun checkAccess(
        request: UniversalNavigationRequest,
        destination: NavigationRouteDefinition
    ): CompletableFuture<NavigationAccessDecision> =
        CompletableFuture.completedFuture(
            if (destination.contract.navigationLevel == NavigationLevel.L0) {
                NavigationAccessDecision.ALLOW
            } else {
                NavigationAccessDecision.DENY
            }
        )

    override fun prepareDestination(
        request: UniversalNavigationRequest,
        destination: NavigationRouteDefinition
    ): NavigationPreparationResult {
        if (destination.contract.navigationLevel != NavigationLevel.L0) {
            return NavigationPreparationResult.DESTINATION_UNAVAILABLE
        }
        return if (destination.contract.routeId == "global:home" ||
            destination.contract.routeId == "global:forms-preview"
        ) {
            NavigationPreparationResult.READY
        } else {
            NavigationPreparationResult.DESTINATION_UNAVAILABLE
        }
    }

    override fun navigate(
        request: UniversalNavigationRequest,
        destination: NavigationRouteDefinition
    ): NavigationExecutionResult {
        val result = CompletableFuture<NavigationExecutionResult>()
        val operation: () -> Unit = {
            val stateResult = when (destination.contract.routeId) {
                "global:forms-preview" -> navigationStateManager.execute(
                    operation = NavigationOperation.PUSH,
                    route = destination.contract.routeId
                )
                "global:home" -> navigationStateManager.execute(
                    operation = NavigationOperation.POP_TO,
                    targetRoute = destination.contract.routeId
                )
                else -> NavigationStateResult.Rejected("RUNTIME_DESTINATION_NOT_SUPPORTED")
            }
            result.complete(
                if (stateResult is NavigationStateResult.Applied) {
                    NavigationExecutionResult.NAVIGATED
                } else {
                    NavigationExecutionResult.FAILED
                }
            )
            Unit
        }

        if (Looper.myLooper() == mainHandler.looper) {
            operation()
        } else if (!mainHandler.post(operation)) {
            return NavigationExecutionResult.FAILED
        }

        return try {
            result.get()
        } catch (_: Exception) {
            NavigationExecutionResult.FAILED
        }
    }
}
