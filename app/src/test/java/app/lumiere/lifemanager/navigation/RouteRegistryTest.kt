package app.lumiere.lifemanager.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteRegistryTest {
    private fun contract(
        moduleId: String = "tasks",
        routeId: String = "$moduleId:collection",
        destinationId: String = "$moduleId.collection",
        type: NavigationDestinationType = NavigationDestinationType.MODULE,
        args: NavigationArguments = NavigationArguments.EMPTY,
        version: Int = 1
    ) = UniversalNavigationContract(
        routeId = routeId,
        destinationId = destinationId,
        moduleId = moduleId,
        destinationType = type,
        navigationLevel = NavigationLevel.L1,
        arguments = args,
        accessRequirement = NavigationAccessRequirement(NavigationLevel.L1),
        returnPolicy = NavigationReturnPolicy.KEEP_ORIGIN,
        restorationPolicy = NavigationRestorationPolicy.RESTORE_EXACT,
        contractVersion = version
    )

    private fun manifest(
        moduleId: String = "tasks",
        routes: List<NavigationRouteDefinition> = listOf(
            NavigationRouteDefinition(contract())
        ),
        availability: NavigationModuleAvailability = NavigationModuleAvailability.AVAILABLE,
        version: Int = 1
    ) = NavigationModuleManifest.create(moduleId, routes, availability, version)

    @Test
    fun publishesValidManifestAsOneCatalogRevision() {
        val registry = RouteRegistry()
        val result = registry.register(manifest())
        assertEquals(ManifestRegistrationResult.Published(1, 1), result)
        assertEquals(1L, registry.catalog().revision)
        assertEquals("tasks:collection", registry.catalog().route("tasks:collection")?.contract?.routeId)
    }

    @Test
    fun restoreParentMustReferenceRouteInPublishedCatalog() {
        val registry = RouteRegistry()
        val child = contract(
            routeId = "tasks:detail",
            destinationId = "tasks.detail"
        ).copy(
            restorationPolicy = NavigationRestorationPolicy.RESTORE_PARENT,
            parentRouteId = "tasks:collection"
        )
        val result = registry.register(manifest(routes = listOf(
            NavigationRouteDefinition(contract()),
            NavigationRouteDefinition(child)
        )))
        assertTrue(result is ManifestRegistrationResult.Published)
    }

    @Test
    fun rejectsCyclicParentRoutesWithoutPublishing() {
        val registry = RouteRegistry()
        val first = contract(
            routeId = "tasks:first",
            destinationId = "tasks.first"
        ).copy(
            restorationPolicy = NavigationRestorationPolicy.RESTORE_PARENT,
            parentRouteId = "tasks:second"
        )
        val second = contract(
            routeId = "tasks:second",
            destinationId = "tasks.second"
        ).copy(
            restorationPolicy = NavigationRestorationPolicy.RESTORE_PARENT,
            parentRouteId = "tasks:first"
        )
        val result = registry.register(manifest(routes = listOf(
            NavigationRouteDefinition(first),
            NavigationRouteDefinition(second)
        )))
        assertTrue(result is ManifestRegistrationResult.Rejected)
        assertTrue((result as ManifestRegistrationResult.Rejected).reasons.any {
            it.startsWith("PARENT_ROUTE_CYCLE:")
        })
        assertEquals(0L, registry.catalog().revision)
    }

    @Test
    fun rejectsUnknownParentRouteWithoutPublishing() {
        val registry = RouteRegistry()
        val child = contract().copy(
            restorationPolicy = NavigationRestorationPolicy.RESTORE_PARENT,
            parentRouteId = "tasks:missing"
        )
        val result = registry.register(manifest(routes = listOf(NavigationRouteDefinition(child))))
        assertTrue(result is ManifestRegistrationResult.Rejected)
        assertTrue((result as ManifestRegistrationResult.Rejected).reasons.any {
            it.startsWith("PARENT_ROUTE_NOT_FOUND:")
        })
        assertEquals(0L, registry.catalog().revision)
    }

    @Test
    fun rejectsParentRouteRemovedByOwnerManifestReplacement() {
        val registry = RouteRegistry()
        val child = contract(
            routeId = "tasks:detail",
            destinationId = "tasks.detail"
        ).copy(
            restorationPolicy = NavigationRestorationPolicy.RESTORE_PARENT,
            parentRouteId = "tasks:collection"
        )
        registry.register(manifest(routes = listOf(
            NavigationRouteDefinition(contract()),
            NavigationRouteDefinition(child)
        )))
        val replacement = manifest(routes = listOf(
            NavigationRouteDefinition(child)
        ))
        val result = registry.register(replacement)
        assertTrue(result is ManifestRegistrationResult.Rejected)
        assertTrue(registry.catalog().route("tasks:collection") != null)
    }

    @Test
    fun rejectsOwnerMismatchWithoutPublishing() {
        val registry = RouteRegistry()
        registry.register(manifest())
        val before = registry.catalog()
        val invalid = manifest(
            routes = listOf(NavigationRouteDefinition(contract(moduleId = "finance", routeId = "finance:detail")))
        )
        val result = registry.register(invalid)
        assertTrue(result is ManifestRegistrationResult.Rejected)
        assertTrue((result as ManifestRegistrationResult.Rejected).reasons.any {
            it.startsWith("ROUTE_OWNER_MISMATCH")
        })
        assertSameCatalog(before, registry.catalog())
    }

    @Test
    fun rejectsDuplicateRouteAcrossOwnersWithoutReplacingCatalog() {
        val registry = RouteRegistry()
        registry.register(manifest())
        val before = registry.catalog()
        val finance = manifest(
            moduleId = "finance",
            routes = listOf(NavigationRouteDefinition(
                contract(moduleId = "finance", routeId = "tasks:collection", destinationId = "finance.collection")
            ))
        )
        assertTrue(registry.register(finance) is ManifestRegistrationResult.Rejected)
        assertSameCatalog(before, registry.catalog())
    }

    @Test
    fun rejectsDuplicateDestinationAcrossOwners() {
        val registry = RouteRegistry()
        registry.register(manifest())
        val finance = manifest(
            moduleId = "finance",
            routes = listOf(NavigationRouteDefinition(
                contract(moduleId = "finance", routeId = "finance:detail", destinationId = "tasks.collection")
            ))
        )
        val result = registry.register(finance)
        assertTrue(result is ManifestRegistrationResult.Rejected)
        assertTrue((result as ManifestRegistrationResult.Rejected).reasons.any {
            it.startsWith("DUPLICATE_DESTINATION_ID")
        })
    }

    @Test
    fun rejectsUnsupportedManifestVersionWithoutChangingCatalog() {
        val registry = RouteRegistry()
        registry.register(manifest())
        val before = registry.catalog()
        val result = registry.register(manifest(moduleId = "finance", routes = listOf(
            NavigationRouteDefinition(contract(moduleId = "finance", routeId = "finance:home"))
        ), version = 99))
        assertTrue(result is ManifestRegistrationResult.Rejected)
        assertSameCatalog(before, registry.catalog())
    }

    @Test
    fun rejectsUnsupportedContractVersionDuringRegistration() {
        val registry = RouteRegistry()
        val result = registry.register(manifest(routes = listOf(
            NavigationRouteDefinition(contract(version = 99))
        )))
        assertTrue(result is ManifestRegistrationResult.Rejected)
        assertEquals(0L, registry.catalog().revision)
    }

    @Test
    fun rejectsGlobalRouteOutsideGlobalManifest() {
        val registry = RouteRegistry()
        val globalContract = contract(
            moduleId = "tasks",
            routeId = "global:home",
            type = NavigationDestinationType.GLOBAL
        )
        val result = registry.register(manifest(routes = listOf(
            NavigationRouteDefinition(globalContract)
        )))
        assertTrue(result is ManifestRegistrationResult.Rejected)
    }

    @Test
    fun acceptsGlobalRouteOnlyInGlobalManifestNamespace() {
        val registry = RouteRegistry()
        val globalContract = contract(
            moduleId = "global",
            routeId = "global:home",
            destinationId = "global.home",
            type = NavigationDestinationType.GLOBAL
        )
        assertTrue(registry.register(manifest(
            moduleId = "global",
            routes = listOf(NavigationRouteDefinition(globalContract))
        )) is ManifestRegistrationResult.Published)
    }

    @Test
    fun replacingOwnerManifestReplacesOnlyItsRoutes() {
        val registry = RouteRegistry()
        registry.register(manifest())
        registry.register(manifest(
            moduleId = "finance",
            routes = listOf(NavigationRouteDefinition(
                contract(moduleId = "finance", routeId = "finance:home")
            ))
        ))
        val replacement = manifest(routes = listOf(
            NavigationRouteDefinition(contract(routeId = "tasks:detail", destinationId = "tasks.detail"))
        ))
        assertTrue(registry.register(replacement) is ManifestRegistrationResult.Published)
        assertEquals(null, registry.catalog().route("tasks:collection"))
        assertTrue(registry.catalog().route("tasks:detail") != null)
        assertTrue(registry.catalog().route("finance:home") != null)
    }

    @Test
    fun catalogSnapshotIsNotReplacedByLaterRegistration() {
        val registry = RouteRegistry()
        registry.register(manifest())
        val snapshot = registry.catalog()
        registry.register(manifest(routes = listOf(
            NavigationRouteDefinition(contract(routeId = "tasks:detail", destinationId = "tasks.detail"))
        )))
        assertNotSame(snapshot, registry.catalog())
        assertTrue(snapshot.route("tasks:collection") != null)
        assertEquals(null, snapshot.route("tasks:detail"))
        assertTrue(runCatching { (snapshot.routes() as MutableList).clear() }.isFailure)
    }

    @Test
    fun resolverFindsAvailableRouteAndKeepsAccessSeparate() {
        val registry = RouteRegistry()
        registry.register(manifest())
        val result = DestinationResolver(registry).resolve("tasks:collection")
        assertEquals(DestinationResolutionState.RESOLVED, result.state)
        assertEquals(NavigationLevel.L1, result.route?.contract?.navigationLevel)
    }

    @Test
    fun resolverReportsUnknownRoute() {
        val result = DestinationResolver(RouteRegistry()).resolve("tasks:missing")
        assertEquals(DestinationResolutionState.ROUTE_NOT_FOUND, result.state)
    }

    @Test
    fun resolverReportsUnavailableModule() {
        val registry = RouteRegistry()
        registry.register(manifest(availability = NavigationModuleAvailability.UNAVAILABLE))
        assertEquals(
            DestinationResolutionState.MODULE_UNAVAILABLE,
            DestinationResolver(registry).resolve("tasks:collection").state
        )
    }

    @Test
    fun resolverReportsUnavailableDestination() {
        val registry = RouteRegistry()
        registry.register(manifest(routes = listOf(
            NavigationRouteDefinition(contract(), destinationAvailable = false)
        )))
        assertEquals(
            DestinationResolutionState.DESTINATION_UNAVAILABLE,
            DestinationResolver(registry).resolve("tasks:collection").state
        )
    }

    @Test
    fun resolverRejectsMissingRequiredArgument() {
        val route = NavigationRouteDefinition(
            contract(),
            argumentDefinitions = listOf(
                NavigationArgumentDefinition("taskId", NavigationArgumentType.STRING, required = true)
            )
        )
        val registry = RouteRegistry()
        registry.register(manifest(routes = listOf(route)))
        val result = DestinationResolver(registry).resolve("tasks:collection")
        assertEquals(DestinationResolutionState.INVALID_ARGUMENTS, result.state)
        assertTrue(result.reasons.contains("MISSING_REQUIRED_ARGUMENT:taskId"))
    }

    @Test
    fun resolverAcceptsDeclaredTypedArgument() {
        val route = NavigationRouteDefinition(
            contract(),
            argumentDefinitions = listOf(
                NavigationArgumentDefinition("taskId", NavigationArgumentType.STRING, required = true)
            )
        )
        val registry = RouteRegistry()
        registry.register(manifest(routes = listOf(route)))
        val args = NavigationArguments.create(
            mapOf("taskId" to NavigationArgumentValue.Text("task-42"))
        )!!
        val result = DestinationResolver(registry).resolve("tasks:collection", args)
        assertEquals(DestinationResolutionState.RESOLVED, result.state)
        assertEquals(args, result.arguments)
    }

    @Test
    fun resolverRejectsUnknownAndMismatchedArguments() {
        val route = NavigationRouteDefinition(
            contract(),
            argumentDefinitions = listOf(
                NavigationArgumentDefinition("taskId", NavigationArgumentType.STRING)
            )
        )
        val registry = RouteRegistry()
        registry.register(manifest(routes = listOf(route)))
        val args = NavigationArguments.create(
            mapOf("taskId" to NavigationArgumentValue.Integer(42), "extra" to NavigationArgumentValue.Flag(true))
        )!!
        val result = DestinationResolver(registry).resolve("tasks:collection", args)
        assertEquals(DestinationResolutionState.INVALID_ARGUMENTS, result.state)
        assertTrue(result.reasons.contains("ARGUMENT_TYPE_MISMATCH:taskId"))
        assertTrue(result.reasons.contains("UNKNOWN_ARGUMENT:extra"))
    }

    @Test
    fun rejectsDefaultsNotDeclaredInArgumentSchema() {
        val defaults = NavigationArguments.create(
            mapOf("unknown" to NavigationArgumentValue.Text("value"))
        )!!
        val registry = RouteRegistry()
        val result = registry.register(manifest(routes = listOf(
            NavigationRouteDefinition(contract(args = defaults))
        )))
        assertTrue(result is ManifestRegistrationResult.Rejected)
    }

    private fun assertSameCatalog(expected: RouteCatalog, actual: RouteCatalog) {
        assertTrue(expected === actual)
        assertFalse(expected.revision != actual.revision)
    }
}
