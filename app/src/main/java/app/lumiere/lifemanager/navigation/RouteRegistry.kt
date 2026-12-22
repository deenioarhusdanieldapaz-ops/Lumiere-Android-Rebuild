package app.lumiere.lifemanager.navigation

import java.util.Collections

private const val CURRENT_ROUTE_MANIFEST_VERSION = 1
private val MODULE_IDENTIFIER = Regex("[A-Za-z][A-Za-z0-9._-]{0,63}")
private val ARGUMENT_IDENTIFIER = Regex("[A-Za-z][A-Za-z0-9_]{0,63}")

enum class NavigationModuleAvailability { AVAILABLE, UNAVAILABLE }

data class NavigationArgumentDefinition(
    val key: String,
    val type: NavigationArgumentType,
    val required: Boolean = false
)

/** A module-owned route declaration. Availability is descriptive, never authorization. */
class NavigationRouteDefinition(
    val contract: UniversalNavigationContract,
    argumentDefinitions: List<NavigationArgumentDefinition> = emptyList(),
    val destinationAvailable: Boolean = true
) {
    val argumentDefinitions: List<NavigationArgumentDefinition> =
        Collections.unmodifiableList(ArrayList(argumentDefinitions))
}

/**
 * Immutable, typed declaration from one route owner. A manifest can declare only routes
 * whose contract.moduleId matches this manifest's moduleId.
 */
class NavigationModuleManifest private constructor(
    val moduleId: String,
    val manifestVersion: Int,
    val availability: NavigationModuleAvailability,
    routes: List<NavigationRouteDefinition>
) {
    val routes: List<NavigationRouteDefinition> =
        Collections.unmodifiableList(ArrayList(routes))

    companion object {
        fun create(
            moduleId: String,
            routes: List<NavigationRouteDefinition>,
            availability: NavigationModuleAvailability = NavigationModuleAvailability.AVAILABLE,
            manifestVersion: Int = CURRENT_ROUTE_MANIFEST_VERSION
        ): NavigationModuleManifest = NavigationModuleManifest(
            moduleId = moduleId,
            manifestVersion = manifestVersion,
            availability = availability,
            routes = routes
        )
    }
}

sealed interface ManifestRegistrationResult {
    data class Published(
        val catalogRevision: Long,
        val registeredRouteCount: Int
    ) : ManifestRegistrationResult

    data class Rejected(val reasons: List<String>) : ManifestRegistrationResult
}

enum class RouteResolutionState {
    FOUND,
    NOT_FOUND,
    MODULE_UNAVAILABLE,
    UNSUPPORTED_VERSION
}

/** Immutable snapshot. Consumers can inspect it but cannot mutate registry state. */
class RouteCatalog internal constructor(
    val revision: Long,
    routes: Map<String, NavigationRouteDefinition>,
    moduleAvailability: Map<String, NavigationModuleAvailability>
) {
    private val routeIndex: Map<String, NavigationRouteDefinition> =
        Collections.unmodifiableMap(LinkedHashMap(routes))
    private val moduleIndex: Map<String, NavigationModuleAvailability> =
        Collections.unmodifiableMap(LinkedHashMap(moduleAvailability))

    fun route(routeId: String): NavigationRouteDefinition? = routeIndex[routeId]

    fun moduleAvailability(moduleId: String): NavigationModuleAvailability? =
        moduleIndex[moduleId]

    fun routes(): List<NavigationRouteDefinition> =
        Collections.unmodifiableList(ArrayList(routeIndex.values))

    fun moduleIds(): Set<String> =
        Collections.unmodifiableSet(LinkedHashSet(moduleIndex.keys))

    companion object {
        internal fun empty(): RouteCatalog = RouteCatalog(0L, emptyMap(), emptyMap())
    }
}

/**
 * Central route registry. A manifest is validated in isolation and against the current
 * catalog before one immutable replacement snapshot is published. Rejection never mutates
 * the previously published catalog.
 */
class RouteRegistry {
    @Volatile
    private var publishedCatalog: RouteCatalog = RouteCatalog.empty()

    fun catalog(): RouteCatalog = publishedCatalog

    @Synchronized
    fun register(manifest: NavigationModuleManifest): ManifestRegistrationResult {
        val errors = validateManifest(manifest)
        if (errors.isNotEmpty()) return ManifestRegistrationResult.Rejected(errors)

        val previous = publishedCatalog
        val retainedRoutes = previous.routes()
            .filter { it.contract.moduleId != manifest.moduleId }
            .associateBy { it.contract.routeId }
            .toMutableMap()
        val retainedDestinationIds = retainedRoutes.values
            .map { it.contract.destinationId }
            .toMutableSet()

        manifest.routes.forEach { route ->
            val routeId = route.contract.routeId
            val destinationId = route.contract.destinationId
            if (routeId in retainedRoutes) errors += "DUPLICATE_ROUTE_ID:$routeId"
            if (destinationId in retainedDestinationIds) {
                errors += "DUPLICATE_DESTINATION_ID:$destinationId"
            }
            retainedRoutes[routeId] = route
            retainedDestinationIds += destinationId
        }

        val candidateRoutes = retainedRoutes.toMap()
        candidateRoutes.values.forEach { route ->
            val parentRouteId = route.contract.parentRouteId
            if (parentRouteId != null && parentRouteId !in candidateRoutes) {
                errors += "PARENT_ROUTE_NOT_FOUND:" + route.contract.routeId + ":" + parentRouteId
            }

            val visited = mutableSetOf<String>()
            var cursor: String? = route.contract.routeId
            while (cursor != null && visited.add(cursor)) {
                cursor = candidateRoutes[cursor]?.contract?.parentRouteId
            }
            if (cursor != null) {
                errors += "PARENT_ROUTE_CYCLE:" + route.contract.routeId
            }
        }
        if (errors.isNotEmpty()) return ManifestRegistrationResult.Rejected(errors)

        val modules = previous.moduleIds()
            .associateWith { previous.moduleAvailability(it)!! }
            .toMutableMap()
        modules[manifest.moduleId] = manifest.availability

        val next = RouteCatalog(
            revision = previous.revision + 1,
            routes = retainedRoutes,
            moduleAvailability = modules
        )
        publishedCatalog = next

        return ManifestRegistrationResult.Published(
            catalogRevision = next.revision,
            registeredRouteCount = manifest.routes.size
        )
    }

    private fun validateManifest(manifest: NavigationModuleManifest): MutableList<String> {
        val errors = mutableListOf<String>()

        if (!MODULE_IDENTIFIER.matches(manifest.moduleId)) {
            errors += "INVALID_MANIFEST_MODULE_ID"
        }
        if (manifest.manifestVersion != CURRENT_ROUTE_MANIFEST_VERSION) {
            errors += "UNSUPPORTED_MANIFEST_VERSION"
        }
        if (manifest.routes.isEmpty()) errors += "EMPTY_MANIFEST"

        val routeIds = mutableSetOf<String>()
        val destinationIds = mutableSetOf<String>()

        manifest.routes.forEach { route ->
            val contract = route.contract
            when (val validation = UniversalNavigationContractValidator.validate(contract)) {
                NavigationContractValidation.Valid -> Unit
                is NavigationContractValidation.Invalid ->
                    validation.reasons.forEach { errors += "INVALID_CONTRACT:$it" }
            }

            if (contract.moduleId != manifest.moduleId) {
                errors += "ROUTE_OWNER_MISMATCH:${contract.routeId}"
            }
            if (manifest.moduleId == "global") {
                if (contract.destinationType != NavigationDestinationType.GLOBAL ||
                    !contract.routeId.startsWith("global:")
                ) {
                    errors += "INVALID_GLOBAL_ROUTE_NAMESPACE:${contract.routeId}"
                }
            } else if (contract.destinationType == NavigationDestinationType.GLOBAL) {
                errors += "GLOBAL_ROUTE_OUTSIDE_GLOBAL_MANIFEST:${contract.routeId}"
            }

            if (!routeIds.add(contract.routeId)) {
                errors += "DUPLICATE_ROUTE_IN_MANIFEST:${contract.routeId}"
            }
            if (!destinationIds.add(contract.destinationId)) {
                errors += "DUPLICATE_DESTINATION_IN_MANIFEST:${contract.destinationId}"
            }

            val argumentKeys = mutableSetOf<String>()
            route.argumentDefinitions.forEach { definition ->
                if (!ARGUMENT_IDENTIFIER.matches(definition.key)) {
                    errors += "INVALID_ARGUMENT_DEFINITION_KEY:${definition.key}"
                }
                if (!argumentKeys.add(definition.key)) {
                    errors += "DUPLICATE_ARGUMENT_DEFINITION:${definition.key}"
                }
            }

            val declaredByKey = route.argumentDefinitions.associateBy { it.key }
            contract.arguments.asMap().forEach { (key, value) ->
                val definition = declaredByKey[key]
                if (definition == null) {
                    errors += "UNDECLARED_DEFAULT_ARGUMENT:$key"
                } else if (definition.type != value.type) {
                    errors += "DEFAULT_ARGUMENT_TYPE_MISMATCH:$key"
                }
            }
        }

        return errors
    }
}

enum class DestinationResolutionState {
    UNRESOLVED,
    RESOLVING,
    RESOLVED,
    DESTINATION_UNAVAILABLE,
    MODULE_UNAVAILABLE,
    INVALID_ARGUMENTS,
    ROUTE_NOT_FOUND,
    VERSION_UNSUPPORTED,
    RESOLUTION_FAILED
}

/** Resolution is structural discovery only; RESOLVED does not grant access. */
data class DestinationResolution(
    val state: DestinationResolutionState,
    val route: NavigationRouteDefinition? = null,
    val arguments: NavigationArguments? = null,
    val reasons: List<String> = emptyList()
)

class DestinationResolver(private val routeRegistry: RouteRegistry) {
    fun resolve(
        routeId: String,
        arguments: NavigationArguments? = null
    ): DestinationResolution {
        return try {
            val catalog = routeRegistry.catalog()
            val route = catalog.route(routeId)
                ?: return DestinationResolution(DestinationResolutionState.ROUTE_NOT_FOUND)

            if (route.contract.contractVersion != 1) {
                return DestinationResolution(
                    state = DestinationResolutionState.VERSION_UNSUPPORTED,
                    route = route
                )
            }

            if (catalog.moduleAvailability(route.contract.moduleId) !=
                NavigationModuleAvailability.AVAILABLE
            ) {
                return DestinationResolution(
                    state = DestinationResolutionState.MODULE_UNAVAILABLE,
                    route = route
                )
            }

            if (!route.destinationAvailable) {
                return DestinationResolution(
                    state = DestinationResolutionState.DESTINATION_UNAVAILABLE,
                    route = route
                )
            }

            val resolvedArguments = arguments ?: route.contract.arguments
            val argumentErrors = validateArguments(route, resolvedArguments)
            if (argumentErrors.isNotEmpty()) {
                return DestinationResolution(
                    state = DestinationResolutionState.INVALID_ARGUMENTS,
                    route = route,
                    arguments = resolvedArguments,
                    reasons = argumentErrors
                )
            }

            DestinationResolution(
                state = DestinationResolutionState.RESOLVED,
                route = route,
                arguments = resolvedArguments
            )
        } catch (_: RuntimeException) {
            DestinationResolution(DestinationResolutionState.RESOLUTION_FAILED)
        }
    }

    private fun validateArguments(
        route: NavigationRouteDefinition,
        arguments: NavigationArguments
    ): List<String> {
        val errors = mutableListOf<String>()
        val definitions = route.argumentDefinitions.associateBy { it.key }
        val values = arguments.asMap()

        values.forEach { (key, value) ->
            val definition = definitions[key]
            if (definition == null) {
                errors += "UNKNOWN_ARGUMENT:$key"
            } else if (definition.type != value.type) {
                errors += "ARGUMENT_TYPE_MISMATCH:$key"
            }
        }

        route.argumentDefinitions
            .filter { it.required && it.key !in values }
            .forEach { errors += "MISSING_REQUIRED_ARGUMENT:${it.key}" }

        return errors
    }
}
