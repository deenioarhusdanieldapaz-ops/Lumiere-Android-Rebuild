package app.lumiere.lifemanager.navigation

sealed interface NavigationRestorationResolution {
    data class Resolved(val destination: NavigationRouteDefinition) : NavigationRestorationResolution
    data class Rejected(val reason: String) : NavigationRestorationResolution
}

/**
 * Selects a restoration target from the declared contract policy.
 *
 * This resolver does not grant access and never changes NavController state. The selected
 * destination must still pass the normal opening-scoped access gate before its content is shown.
 */
object NavigationRestorationResolver {
    fun resolve(
        restoredRouteId: String?,
        catalog: RouteCatalog,
        safeRootRouteId: String
    ): NavigationRestorationResolution {
        val safeRoot = catalog.route(safeRootRouteId)
            ?: return NavigationRestorationResolution.Rejected("SAFE_ROOT_NOT_REGISTERED")
        if (safeRoot.contract.navigationLevel != NavigationLevel.L0) {
            return NavigationRestorationResolution.Rejected("SAFE_ROOT_MUST_BE_PUBLIC")
        }
        if (catalog.moduleAvailability(safeRoot.contract.moduleId) !=
            NavigationModuleAvailability.AVAILABLE || !safeRoot.destinationAvailable
        ) {
            return NavigationRestorationResolution.Rejected("SAFE_ROOT_UNAVAILABLE")
        }

        val restored = restoredRouteId?.let(catalog::route) ?: return resolved(safeRoot)
        if (catalog.moduleAvailability(restored.contract.moduleId) !=
            NavigationModuleAvailability.AVAILABLE || !restored.destinationAvailable
        ) {
            return resolved(safeRoot)
        }
        if (UniversalNavigationContractValidator.validate(restored.contract) !=
            NavigationContractValidation.Valid
        ) {
            return NavigationRestorationResolution.Rejected("RESTORED_CONTRACT_INVALID")
        }

        val targetRouteId = when (restored.contract.restorationPolicy) {
            NavigationRestorationPolicy.RESTORE_EXACT -> restored.contract.routeId
            NavigationRestorationPolicy.RESTORE_PARENT ->
                restored.contract.parentRouteId
                    ?: return NavigationRestorationResolution.Rejected("RESTORE_PARENT_UNDEFINED")
            NavigationRestorationPolicy.RESTORE_SAFE_ROOT,
            NavigationRestorationPolicy.RESTORE_NONE -> safeRootRouteId
        }
        val target = catalog.route(targetRouteId)
            ?: return NavigationRestorationResolution.Rejected("RESTORATION_TARGET_NOT_REGISTERED")
        if (catalog.moduleAvailability(target.contract.moduleId) !=
            NavigationModuleAvailability.AVAILABLE || !target.destinationAvailable
        ) {
            return NavigationRestorationResolution.Rejected("RESTORATION_TARGET_UNAVAILABLE")
        }
        if (UniversalNavigationContractValidator.validate(target.contract) !=
            NavigationContractValidation.Valid
        ) {
            return NavigationRestorationResolution.Rejected("RESTORATION_TARGET_CONTRACT_INVALID")
        }
        return resolved(target)
    }

    private fun resolved(
        destination: NavigationRouteDefinition
    ): NavigationRestorationResolution = NavigationRestorationResolution.Resolved(destination)
}
