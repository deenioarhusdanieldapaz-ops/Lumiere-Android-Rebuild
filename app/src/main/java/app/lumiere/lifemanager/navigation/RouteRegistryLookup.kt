package app.lumiere.lifemanager.navigation

/** Route discovery state from the registry; this is not an access decision. */
data class RouteLookupResult(
    val state: RouteResolutionState,
    val route: NavigationRouteDefinition? = null
)

/**
 * Reads one immutable catalog snapshot and reports route ownership, module availability,
 * and contract-version compatibility without granting access to the destination.
 */
fun RouteRegistry.resolveRoute(routeId: String): RouteLookupResult {
    val snapshot = catalog()
    val route = snapshot.route(routeId)
        ?: return RouteLookupResult(RouteResolutionState.NOT_FOUND)

    if (route.contract.contractVersion != 1) {
        return RouteLookupResult(RouteResolutionState.UNSUPPORTED_VERSION, route)
    }

    if (snapshot.moduleAvailability(route.contract.moduleId) !=
        NavigationModuleAvailability.AVAILABLE
    ) {
        return RouteLookupResult(RouteResolutionState.MODULE_UNAVAILABLE, route)
    }

    return RouteLookupResult(RouteResolutionState.FOUND, route)
}
