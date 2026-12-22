package app.lumiere.lifemanager.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class RouteRegistryLookupTest {
    private fun contract() = UniversalNavigationContract(
        routeId = "tasks:collection",
        destinationId = "tasks.collection",
        moduleId = "tasks",
        destinationType = NavigationDestinationType.MODULE,
        navigationLevel = NavigationLevel.L1,
        accessRequirement = NavigationAccessRequirement(NavigationLevel.L1),
        returnPolicy = NavigationReturnPolicy.KEEP_ORIGIN,
        restorationPolicy = NavigationRestorationPolicy.RESTORE_PARENT
    )

    @Test
    fun reportsFoundForAvailableRegisteredRoute() {
        val registry = RouteRegistry()
        registry.register(
            NavigationModuleManifest.create(
                "tasks",
                listOf(NavigationRouteDefinition(contract()))
            )
        )
        assertEquals(RouteResolutionState.FOUND, registry.resolveRoute("tasks:collection").state)
    }

    @Test
    fun reportsNotFoundForUnknownRoute() {
        assertEquals(
            RouteResolutionState.NOT_FOUND,
            RouteRegistry().resolveRoute("tasks:missing").state
        )
    }

    @Test
    fun reportsModuleUnavailableWithoutGrantingAccess() {
        val registry = RouteRegistry()
        registry.register(
            NavigationModuleManifest.create(
                "tasks",
                listOf(NavigationRouteDefinition(contract())),
                availability = NavigationModuleAvailability.UNAVAILABLE
            )
        )
        val result = registry.resolveRoute("tasks:collection")
        assertEquals(RouteResolutionState.MODULE_UNAVAILABLE, result.state)
        assertEquals(NavigationLevel.L1, result.route?.contract?.navigationLevel)
    }
}
