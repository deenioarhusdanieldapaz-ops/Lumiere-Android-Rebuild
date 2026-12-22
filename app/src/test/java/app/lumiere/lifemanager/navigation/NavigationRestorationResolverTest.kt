package app.lumiere.lifemanager.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationRestorationResolverTest {
    private fun contract(
        routeId: String,
        policy: NavigationRestorationPolicy,
        parentRouteId: String? = null,
        level: NavigationLevel = NavigationLevel.L0
    ) = UniversalNavigationContract(
        routeId = routeId,
        destinationId = routeId.replace(':', '.'),
        moduleId = "global",
        destinationType = NavigationDestinationType.GLOBAL,
        navigationLevel = level,
        accessRequirement = NavigationAccessRequirement(
            level = level,
            authenticationRequired = level == NavigationLevel.L2 || level == NavigationLevel.L3,
            strongAuthenticationRequired = level == NavigationLevel.L3
        ),
        returnPolicy = NavigationReturnPolicy.NO_RETURN,
        restorationPolicy = policy,
        parentRouteId = parentRouteId
    )

    private fun catalog(
        restoredPolicy: NavigationRestorationPolicy,
        restoredParent: String? = null,
        rootAvailable: Boolean = true
    ): RouteCatalog {
        val registry = RouteRegistry()
        val routes = mutableListOf(
            NavigationRouteDefinition(
                contract("global:home", NavigationRestorationPolicy.RESTORE_SAFE_ROOT),
                destinationAvailable = rootAvailable
            ),
            NavigationRouteDefinition(
                contract("global:restored", restoredPolicy, restoredParent)
            )
        )
        if (restoredParent != null && restoredParent != "global:home") {
            routes += NavigationRouteDefinition(
                contract(restoredParent, NavigationRestorationPolicy.RESTORE_EXACT)
            )
        }
        val result = registry.register(NavigationModuleManifest.create("global", routes))
        assertTrue(result is ManifestRegistrationResult.Published)
        return registry.catalog()
    }

    @Test
    fun exactPolicyKeepsRestoredDestination() {
        val result = NavigationRestorationResolver.resolve(
            "global:restored",
            catalog(NavigationRestorationPolicy.RESTORE_EXACT),
            "global:home"
        )
        assertEquals(
            "global:restored",
            (result as NavigationRestorationResolution.Resolved).destination.contract.routeId
        )
    }

    @Test
    fun parentPolicySelectsDeclaredParent() {
        val result = NavigationRestorationResolver.resolve(
            "global:restored",
            catalog(NavigationRestorationPolicy.RESTORE_PARENT, "global:parent"),
            "global:home"
        )
        assertEquals(
            "global:parent",
            (result as NavigationRestorationResolution.Resolved).destination.contract.routeId
        )
    }

    @Test
    fun safeRootAndNonePoliciesSelectConfiguredRoot() {
        listOf(
            NavigationRestorationPolicy.RESTORE_SAFE_ROOT,
            NavigationRestorationPolicy.RESTORE_NONE
        ).forEach { policy ->
            val result = NavigationRestorationResolver.resolve(
                "global:restored",
                catalog(policy),
                "global:home"
            )
            assertEquals(
                "global:home",
                (result as NavigationRestorationResolution.Resolved).destination.contract.routeId
            )
        }
    }

    @Test
    fun unknownRestoredRouteFallsBackToPublicRoot() {
        val result = NavigationRestorationResolver.resolve(
            "global:removed-route",
            catalog(NavigationRestorationPolicy.RESTORE_EXACT),
            "global:home"
        )
        assertEquals(
            "global:home",
            (result as NavigationRestorationResolution.Resolved).destination.contract.routeId
        )
    }

    @Test
    fun protectedSafeRootIsRejected() {
        val registry = RouteRegistry()
        val routes = listOf(
            NavigationRouteDefinition(
                contract("global:home", NavigationRestorationPolicy.RESTORE_SAFE_ROOT, level = NavigationLevel.L2)
            ),
            NavigationRouteDefinition(
                contract("global:restored", NavigationRestorationPolicy.RESTORE_EXACT)
            )
        )
        assertTrue(
            registry.register(NavigationModuleManifest.create("global", routes))
                is ManifestRegistrationResult.Published
        )
        val result = NavigationRestorationResolver.resolve(
            "global:restored",
            registry.catalog(),
            "global:home"
        )
        assertEquals(
            NavigationRestorationResolution.Rejected("SAFE_ROOT_MUST_BE_PUBLIC"),
            result
        )
    }

    @Test
    fun unavailableSafeRootIsRejected() {
        val result = NavigationRestorationResolver.resolve(
            "global:restored",
            catalog(NavigationRestorationPolicy.RESTORE_EXACT, rootAvailable = false),
            "global:home"
        )
        assertEquals(
            NavigationRestorationResolution.Rejected("SAFE_ROOT_UNAVAILABLE"),
            result
        )
    }
}
