package app.lumiere.lifemanager.navigation

import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationRestorationCoordinatorTest {
    private class RecordingPipeline : NavigationCoordinatorPipeline {
        val navigatedRoutes = mutableListOf<String>()
        var accessDecision = NavigationAccessDecision.ALLOW

        override fun checkAccess(
            request: UniversalNavigationRequest,
            destination: NavigationRouteDefinition
        ) = CompletableFuture.completedFuture(accessDecision)

        override fun prepareDestination(
            request: UniversalNavigationRequest,
            destination: NavigationRouteDefinition
        ) = NavigationPreparationResult.READY

        override fun navigate(
            request: UniversalNavigationRequest,
            destination: NavigationRouteDefinition
        ): NavigationExecutionResult {
            navigatedRoutes += destination.contract.routeId
            return NavigationExecutionResult.NAVIGATED
        }
    }

    private fun contract(
        routeId: String,
        policy: NavigationRestorationPolicy,
        parentRouteId: String? = null
    ) = UniversalNavigationContract(
        routeId = routeId,
        destinationId = routeId.replace(':', '.'),
        moduleId = "global",
        destinationType = NavigationDestinationType.GLOBAL,
        navigationLevel = NavigationLevel.L0,
        accessRequirement = NavigationAccessRequirement(NavigationLevel.L0),
        returnPolicy = NavigationReturnPolicy.NO_RETURN,
        restorationPolicy = policy,
        parentRouteId = parentRouteId
    )

    private fun runtime(
        restoredPolicy: NavigationRestorationPolicy
    ): Pair<NavigationRestorationCoordinator, RecordingPipeline> {
        val registry = RouteRegistry()
        val routes = listOf(
            NavigationRouteDefinition(
                contract("global:home", NavigationRestorationPolicy.RESTORE_SAFE_ROOT)
            ),
            NavigationRouteDefinition(
                contract(
                    "global:preview",
                    restoredPolicy,
                    parentRouteId = if (
                        restoredPolicy == NavigationRestorationPolicy.RESTORE_PARENT
                    ) {
                        "global:home"
                    } else {
                        null
                    }
                )
            )
        )
        assertTrue(
            registry.register(NavigationModuleManifest.create("global", routes))
                is ManifestRegistrationResult.Published
        )
        val pipeline = RecordingPipeline()
        val navigation = UniversalNavigationCoordinator(
            DestinationResolver(registry),
            pipeline,
            Executor { it.run() }
        )
        return NavigationRestorationCoordinator(registry, navigation, "global:home") to pipeline
    }

    @Test
    fun parentPolicyRedirectsThroughUniversalNavigationCoordinator() {
        val (restoration, pipeline) = runtime(NavigationRestorationPolicy.RESTORE_PARENT)
        val result = restoration.restore("global:preview").get()
        assertEquals(
            NavigationRestorationResult.Resolved("global:home", true),
            result
        )
        assertEquals(listOf("global:home"), pipeline.navigatedRoutes)
    }

    @Test
    fun exactPolicyKeepsRestoredDestinationWithoutNavigation() {
        val (restoration, pipeline) = runtime(NavigationRestorationPolicy.RESTORE_EXACT)
        val result = restoration.restore("global:preview").get()
        assertEquals(
            NavigationRestorationResult.Resolved("global:preview", false),
            result
        )
        assertTrue(pipeline.navigatedRoutes.isEmpty())
    }

    @Test
    fun deniedTargetDoesNotApproveRestoration() {
        val (restoration, pipeline) = runtime(NavigationRestorationPolicy.RESTORE_PARENT)
        pipeline.accessDecision = NavigationAccessDecision.DENY
        val result = restoration.restore("global:preview").get()
        assertEquals(
            NavigationRestorationResult.Rejected("RESTORATION_NAVIGATION_ACCESS_DENIED"),
            result
        )
        assertTrue(pipeline.navigatedRoutes.isEmpty())
    }
}
