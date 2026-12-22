package app.lumiere.lifemanager.navigation

import app.lumiere.lifemanager.cards.domain.CardPrivacyLevel
import app.lumiere.lifemanager.security.SensitiveContentAccessPolicy
import java.util.concurrent.CompletableFuture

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
    /** May suspend while existing app mechanisms obtain fresh context or user confirmation. */
    fun currentContext(contract: UniversalNavigationContract): CompletableFuture<NavigationAccessContext?>
}

/**
 * Central fail-closed policy gate. It evaluates access facts; it does not authenticate,
 * create sessions, issue tokens, expose domain data or perform navigation side effects.
 */
class NavigationAccessGate(
    private val contextProvider: NavigationAccessContextProvider
) {
    fun evaluate(contract: UniversalNavigationContract): CompletableFuture<NavigationAccessDecision> {
        val contextFuture = try {
            contextProvider.currentContext(contract)
        } catch (_: Exception) {
            return CompletableFuture.completedFuture(NavigationAccessDecision.POLICY_UNAVAILABLE)
        }

        return contextFuture.handle { context, failure ->
            if (failure != null) {
                NavigationAccessDecision.POLICY_UNAVAILABLE
            } else {
                evaluateContext(contract, context)
            }
        }
    }

    private fun evaluateContext(
        contract: UniversalNavigationContract,
        context: NavigationAccessContext?
    ): NavigationAccessDecision {
        if (context == null) return NavigationAccessDecision.CONTEXT_INVALID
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
 * Temporary runtime policy: only explicitly public L0 destinations may open.
 * L1-L3 are denied until a real, opening-scoped contextual access source is integrated.
 * This provider does not authenticate and never treats the biometric demo as authorization.
 */
class PublicRoutesOnlyNavigationAccessContextProvider : NavigationAccessContextProvider {
    override fun currentContext(
        contract: UniversalNavigationContract
    ): CompletableFuture<NavigationAccessContext?> =
        CompletableFuture.completedFuture(
            if (contract.navigationLevel == NavigationLevel.L0) {
                NavigationAccessContext(
                    contextValid = true,
                    contextualAccessGranted = true
                )
            } else {
                NavigationAccessContext(
                    contextValid = true,
                    contextualAccessGranted = false
                )
            }
        )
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
    ): CompletableFuture<NavigationAccessDecision> =
        accessGate.evaluate(destination.contract).thenCompose { gateDecision ->
            if (gateDecision != NavigationAccessDecision.ALLOW) {
                CompletableFuture.completedFuture(gateDecision)
            } else {
                try {
                    delegate.checkAccess(request, destination)
                } catch (error: Exception) {
                    CompletableFuture<NavigationAccessDecision>().also {
                        it.completeExceptionally(error)
                    }
                }
            }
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
