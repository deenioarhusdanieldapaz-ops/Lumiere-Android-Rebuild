package app.lumiere.lifemanager.navigation

import app.lumiere.lifemanager.cards.domain.CardPrivacyLevel
import app.lumiere.lifemanager.security.SensitiveContentAccessPolicy

/**
 * Ephemeral facts supplied by the existing application access mechanisms for one opening.
 * This value must not be persisted or reused as an authenticated session.
 */
data class NavigationAccessContext(
    val contextValid: Boolean,
    val contextualAccessGranted: Boolean = true,
    val accessExpired: Boolean = false,
    val authenticatedForThisOpening: Boolean = false,
    val strongAuthenticationForThisOpening: Boolean = false
)

/**
 * Adapter boundary to existing identity, visual-access and module-context mechanisms.
 * Implementations must provide fresh, opening-scoped facts and must not cache authorization.
 */
fun interface NavigationAccessContextProvider {
    fun currentContext(contract: UniversalNavigationContract): NavigationAccessContext?
}

/**
 * Central fail-closed policy gate. It evaluates access facts; it does not authenticate,
 * create sessions, issue tokens, expose domain data or perform navigation side effects.
 */
class NavigationAccessGate(
    private val contextProvider: NavigationAccessContextProvider
) {
    fun evaluate(contract: UniversalNavigationContract): NavigationAccessDecision {
        val context = try {
            contextProvider.currentContext(contract)
        } catch (_: Exception) {
            return NavigationAccessDecision.POLICY_UNAVAILABLE
        } ?: return NavigationAccessDecision.CONTEXT_INVALID

        if (!context.contextValid) return NavigationAccessDecision.CONTEXT_INVALID
        if (context.accessExpired) return NavigationAccessDecision.ACCESS_EXPIRED
        if (!context.contextualAccessGranted) return NavigationAccessDecision.DENY

        if (contract.accessRequirement.level != contract.navigationLevel) {
            return NavigationAccessDecision.POLICY_UNAVAILABLE
        }

        val privacyLevel = when (contract.navigationLevel) {
            NavigationLevel.L0 -> CardPrivacyLevel.L0
            NavigationLevel.L1 -> CardPrivacyLevel.L1
            NavigationLevel.L2 -> CardPrivacyLevel.L2
            NavigationLevel.L3 -> CardPrivacyLevel.L3
        }

        if (SensitiveContentAccessPolicy.requiresAuthentication(privacyLevel) &&
            !SensitiveContentAccessPolicy.mayDisplay(
                privacyLevel,
                authenticatedForThisOpening = context.authenticatedForThisOpening ||
                    context.strongAuthenticationForThisOpening
            )
        ) {
            return NavigationAccessDecision.AUTHENTICATION_REQUIRED
        }

        if (contract.accessRequirement.authenticationRequired &&
            !context.authenticatedForThisOpening &&
            !context.strongAuthenticationForThisOpening
        ) {
            return NavigationAccessDecision.AUTHENTICATION_REQUIRED
        }

        if (contract.accessRequirement.strongAuthenticationRequired &&
            !context.strongAuthenticationForThisOpening
        ) {
            return if (context.authenticatedForThisOpening) {
                NavigationAccessDecision.STEP_UP_REQUIRED
            } else {
                NavigationAccessDecision.AUTHENTICATION_REQUIRED
            }
        }

        return NavigationAccessDecision.ALLOW
    }
}

/**
 * Decorates the coordinator pipeline without replacing its existing authorization checks.
 * The new gate must allow first; then the delegate's established policy is still evaluated.
 */
class AccessGatedNavigationCoordinatorPipeline(
    private val delegate: NavigationCoordinatorPipeline,
    private val accessGate: NavigationAccessGate
) : NavigationCoordinatorPipeline {
    override fun checkAccess(
        request: UniversalNavigationRequest,
        destination: NavigationRouteDefinition
    ): NavigationAccessDecision {
        val gateDecision = accessGate.evaluate(destination.contract)
        if (gateDecision != NavigationAccessDecision.ALLOW) return gateDecision
        return delegate.checkAccess(request, destination)
    }

    override fun prepareDestination(
        request: UniversalNavigationRequest,
        destination: NavigationRouteDefinition
    ): NavigationPreparationResult =
        delegate.prepareDestination(request, destination)

    override fun navigate(
        request: UniversalNavigationRequest,
        destination: NavigationRouteDefinition
    ): NavigationExecutionResult =
        delegate.navigate(request, destination)
}
