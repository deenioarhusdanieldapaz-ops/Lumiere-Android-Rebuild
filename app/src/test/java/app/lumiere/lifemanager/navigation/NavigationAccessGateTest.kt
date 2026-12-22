package app.lumiere.lifemanager.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationAccessGateTest {
    private fun contract(level: NavigationLevel) = UniversalNavigationContract(
        routeId = "tasks:detail",
        destinationId = "tasks.detail",
        moduleId = "tasks",
        destinationType = NavigationDestinationType.DETAIL,
        navigationLevel = level,
        accessRequirement = NavigationAccessRequirement(level),
        returnPolicy = NavigationReturnPolicy.KEEP_ORIGIN,
        restorationPolicy = NavigationRestorationPolicy.RESTORE_PARENT
    )

    private fun gate(context: NavigationAccessContext?) =
        NavigationAccessGate(NavigationAccessContextProvider { context })

    private fun context(
        contextual: Boolean = true,
        expired: Boolean = false,
        authenticated: Boolean = false,
        strong: Boolean = false,
        valid: Boolean = true
    ) = NavigationAccessContext(
        contextValid = valid,
        contextualAccessGranted = contextual,
        accessExpired = expired,
        authenticatedForThisOpening = authenticated,
        strongAuthenticationForThisOpening = strong
    )

    @Test
    fun l0AllowsPublicNavigationWithValidContext() {
        assertEquals(
            NavigationAccessDecision.ALLOW,
            gate(context()).evaluate(contract(NavigationLevel.L0))
        )
    }

    @Test
    fun l1RequiresValidContextualAccess() {
        assertEquals(
            NavigationAccessDecision.DENY,
            gate(context(contextual = false)).evaluate(contract(NavigationLevel.L1))
        )
    }

    @Test
    fun invalidContextFailsClosed() {
        assertEquals(
            NavigationAccessDecision.CONTEXT_INVALID,
            gate(context(valid = false)).evaluate(contract(NavigationLevel.L0))
        )
    }

    @Test
    fun missingContextFailsClosed() {
        assertEquals(
            NavigationAccessDecision.CONTEXT_INVALID,
            gate(null).evaluate(contract(NavigationLevel.L1))
        )
    }

    @Test
    fun expiredAccessIsRejected() {
        assertEquals(
            NavigationAccessDecision.ACCESS_EXPIRED,
            gate(context(expired = true)).evaluate(contract(NavigationLevel.L2))
        )
    }

    @Test
    fun l2RequiresAuthenticationForThisOpening() {
        assertEquals(
            NavigationAccessDecision.AUTHENTICATION_REQUIRED,
            gate(context()).evaluate(contract(NavigationLevel.L2))
        )
        assertEquals(
            NavigationAccessDecision.ALLOW,
            gate(context(authenticated = true)).evaluate(contract(NavigationLevel.L2))
        )
    }

    @Test
    fun l3RequiresStrongAuthenticationForThisOpening() {
        assertEquals(
            NavigationAccessDecision.AUTHENTICATION_REQUIRED,
            gate(context()).evaluate(contract(NavigationLevel.L3))
        )
        assertEquals(
            NavigationAccessDecision.STEP_UP_REQUIRED,
            gate(context(authenticated = true)).evaluate(contract(NavigationLevel.L3))
        )
        assertEquals(
            NavigationAccessDecision.ALLOW,
            gate(context(authenticated = true, strong = true))
                .evaluate(contract(NavigationLevel.L3))
        )
    }

    @Test
    fun providerFailureFailsClosedAsPolicyUnavailable() {
        val unavailable = NavigationAccessGate(
            NavigationAccessContextProvider { throw IllegalStateException("unavailable") }
        )
        assertEquals(
            NavigationAccessDecision.POLICY_UNAVAILABLE,
            unavailable.evaluate(contract(NavigationLevel.L0))
        )
    }

    @Test
    fun decoratorPreservesDelegateChecksAfterGateAllows() {
        var delegateCalled = false
        val delegate = object : NavigationCoordinatorPipeline {
            override fun checkAccess(
                request: UniversalNavigationRequest,
                destination: NavigationRouteDefinition
            ): NavigationAccessDecision {
                delegateCalled = true
                return NavigationAccessDecision.DENY
            }

            override fun prepareDestination(
                request: UniversalNavigationRequest,
                destination: NavigationRouteDefinition
            ) = NavigationPreparationResult.READY

            override fun navigate(
                request: UniversalNavigationRequest,
                destination: NavigationRouteDefinition
            ) = NavigationExecutionResult.NAVIGATED
        }
        val gated = AccessGatedNavigationCoordinatorPipeline(delegate, gate(context()))
        val destination = NavigationRouteDefinition(contract(NavigationLevel.L1))
        val request = UniversalNavigationRequest(
            requestId = "request-1",
            routeId = "tasks:detail",
            requestedAtEpochMillis = 1L,
            purpose = "open"
        )

        assertEquals(NavigationAccessDecision.DENY, gated.checkAccess(request, destination))
        assertTrue(delegateCalled)
    }

    @Test
    fun decoratorDoesNotCallDelegateWhenGateRejects() {
        var delegateCalled = false
        val delegate = object : NavigationCoordinatorPipeline {
            override fun checkAccess(
                request: UniversalNavigationRequest,
                destination: NavigationRouteDefinition
            ): NavigationAccessDecision {
                delegateCalled = true
                return NavigationAccessDecision.ALLOW
            }

            override fun prepareDestination(
                request: UniversalNavigationRequest,
                destination: NavigationRouteDefinition
            ) = NavigationPreparationResult.READY

            override fun navigate(
                request: UniversalNavigationRequest,
                destination: NavigationRouteDefinition
            ) = NavigationExecutionResult.NAVIGATED
        }
        val gated = AccessGatedNavigationCoordinatorPipeline(
            delegate,
            gate(context(contextual = false))
        )
        val destination = NavigationRouteDefinition(contract(NavigationLevel.L1))
        val request = UniversalNavigationRequest(
            requestId = "request-2",
            routeId = "tasks:detail",
            requestedAtEpochMillis = 1L,
            purpose = "open"
        )

        assertEquals(
            NavigationAccessDecision.DENY,
            gated.checkAccess(request, destination)
        )
        assertFalse(delegateCalled)
    }
}
