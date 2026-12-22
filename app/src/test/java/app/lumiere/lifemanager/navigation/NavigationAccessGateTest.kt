package app.lumiere.lifemanager.navigation

import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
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
        NavigationAccessGate(NavigationAccessContextProvider { CompletableFuture.completedFuture(context) })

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
            gate(context()).evaluate(contract(NavigationLevel.L0)).get(1, TimeUnit.SECONDS)
        )
    }

    @Test
    fun l1RequiresValidContextualAccess() {
        assertEquals(
            NavigationAccessDecision.DENY,
            gate(context(contextual = false)).evaluate(contract(NavigationLevel.L1)).get(1, TimeUnit.SECONDS)
        )
    }

    @Test
    fun invalidContextFailsClosed() {
        assertEquals(
            NavigationAccessDecision.CONTEXT_INVALID,
            gate(context(valid = false)).evaluate(contract(NavigationLevel.L0)).get(1, TimeUnit.SECONDS)
        )
    }

    @Test
    fun missingContextFailsClosed() {
        assertEquals(
            NavigationAccessDecision.CONTEXT_INVALID,
            gate(null).evaluate(contract(NavigationLevel.L1)).get(1, TimeUnit.SECONDS)
        )
    }

    @Test
    fun expiredAccessIsRejected() {
        assertEquals(
            NavigationAccessDecision.ACCESS_EXPIRED,
            gate(context(expired = true)).evaluate(contract(NavigationLevel.L2)).get(1, TimeUnit.SECONDS)
        )
    }

    @Test
    fun l2RequiresAuthenticationForThisOpening() {
        assertEquals(
            NavigationAccessDecision.AUTHENTICATION_REQUIRED,
            gate(context()).evaluate(contract(NavigationLevel.L2)).get(1, TimeUnit.SECONDS)
        )
        assertEquals(
            NavigationAccessDecision.ALLOW,
            gate(context(authenticated = true)).evaluate(contract(NavigationLevel.L2)).get(1, TimeUnit.SECONDS)
        )
    }

    @Test
    fun l3RequiresStrongAuthenticationForThisOpening() {
        assertEquals(
            NavigationAccessDecision.AUTHENTICATION_REQUIRED,
            gate(context()).evaluate(contract(NavigationLevel.L3)).get(1, TimeUnit.SECONDS)
        )
        assertEquals(
            NavigationAccessDecision.STEP_UP_REQUIRED,
            gate(context(authenticated = true)).evaluate(contract(NavigationLevel.L3)).get(1, TimeUnit.SECONDS)
        )
        assertEquals(
            NavigationAccessDecision.ALLOW,
            gate(context(authenticated = true, strong = true))
                .evaluate(contract(NavigationLevel.L3)).get(1, TimeUnit.SECONDS)
        )
    }

    @Test
    fun publicOnlyRuntimeProviderAllowsL0AndDeniesL1L2L3() {
        val publicOnly = NavigationAccessGate(PublicRoutesOnlyNavigationAccessContextProvider())
        assertEquals(
            NavigationAccessDecision.ALLOW,
            publicOnly.evaluate(contract(NavigationLevel.L0)).get(1, TimeUnit.SECONDS)
        )
        listOf(NavigationLevel.L1, NavigationLevel.L2, NavigationLevel.L3).forEach { level ->
            assertEquals(
                "Expected $level to remain blocked without contextual authorization",
                NavigationAccessDecision.DENY,
                publicOnly.evaluate(contract(level)).get(1, TimeUnit.SECONDS)
            )
        }
    }

    @Test
    fun providerFailureFailsClosedAsPolicyUnavailable() {
        val unavailable = NavigationAccessGate(
            NavigationAccessContextProvider { throw IllegalStateException("unavailable") }
        )
        assertEquals(
            NavigationAccessDecision.POLICY_UNAVAILABLE,
            unavailable.evaluate(contract(NavigationLevel.L0)).get(1, TimeUnit.SECONDS)
        )
    }

    @Test
    fun decoratorPreservesDelegateChecksAfterGateAllows() {
        var delegateCalled = false
        val delegate = object : NavigationCoordinatorPipeline {
            override fun checkAccess(
                request: UniversalNavigationRequest,
                destination: NavigationRouteDefinition
            ): CompletableFuture<NavigationAccessDecision> {
                delegateCalled = true
                return CompletableFuture.completedFuture(NavigationAccessDecision.DENY)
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

        assertEquals(NavigationAccessDecision.DENY, gated.checkAccess(request, destination).get(1, TimeUnit.SECONDS))
        assertTrue(delegateCalled)
    }

    @Test
    fun decoratorDoesNotCallDelegateWhenGateRejects() {
        var delegateCalled = false
        val delegate = object : NavigationCoordinatorPipeline {
            override fun checkAccess(
                request: UniversalNavigationRequest,
                destination: NavigationRouteDefinition
            ): CompletableFuture<NavigationAccessDecision> {
                delegateCalled = true
                return CompletableFuture.completedFuture(NavigationAccessDecision.ALLOW)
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
            gated.checkAccess(request, destination).get(1, TimeUnit.SECONDS)
        )
        assertFalse(delegateCalled)
    }

    @Test
    fun waitsForAsynchronousOpeningContextBeforeDeciding() {
        val pending = CompletableFuture<NavigationAccessContext?>()
        val asynchronousGate = NavigationAccessGate(
            NavigationAccessContextProvider { pending }
        )
        val decision = asynchronousGate.evaluate(contract(NavigationLevel.L3))

        assertFalse(decision.isDone)
        pending.complete(context(authenticated = true, strong = true))
        assertEquals(
            NavigationAccessDecision.ALLOW,
            decision.get(1, TimeUnit.SECONDS)
        )
    }

    @Test
    fun exceptionalContextFutureFailsClosed() {
        val failed = CompletableFuture<NavigationAccessContext?>().also {
            it.completeExceptionally(IllegalStateException("context unavailable"))
        }
        val asynchronousGate = NavigationAccessGate(
            NavigationAccessContextProvider { failed }
        )
        assertEquals(
            NavigationAccessDecision.POLICY_UNAVAILABLE,
            asynchronousGate.evaluate(contract(NavigationLevel.L0)).get(1, TimeUnit.SECONDS)
        )
    }

}
