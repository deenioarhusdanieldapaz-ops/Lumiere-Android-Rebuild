package app.lumiere.lifemanager.navigation

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalNavigationCoordinatorTest {
    private fun contract(
        routeId: String = "tasks:collection",
        destinationId: String = "tasks.collection",
        type: NavigationDestinationType = NavigationDestinationType.MODULE
    ) = UniversalNavigationContract(
        routeId = routeId,
        destinationId = destinationId,
        moduleId = "tasks",
        destinationType = type,
        navigationLevel = NavigationLevel.L1,
        accessRequirement = NavigationAccessRequirement(NavigationLevel.L1),
        returnPolicy = NavigationReturnPolicy.KEEP_ORIGIN,
        restorationPolicy = NavigationRestorationPolicy.RESTORE_PARENT
    )

    private fun registry(route: NavigationRouteDefinition = NavigationRouteDefinition(contract())) =
        RouteRegistry().also {
            it.register(NavigationModuleManifest.create("tasks", listOf(route)))
        }

    private fun request(
        id: String,
        routeId: String = "tasks:collection",
        origin: String? = "tasks.home",
        purpose: String = "OPEN"
    ) = UniversalNavigationRequest(
        requestId = id,
        routeId = routeId,
        originDestinationId = origin,
        requestedAtEpochMillis = 100L,
        purpose = purpose
    )

    private open class FakePipeline : NavigationCoordinatorPipeline {
        val accessCalls = AtomicInteger()
        val prepareCalls = AtomicInteger()
        val navigationCalls = AtomicInteger()
        var accessDecision = NavigationAccessDecision.ALLOW
        var preparation = NavigationPreparationResult.READY
        var execution = NavigationExecutionResult.NAVIGATED
        var accessEntered: CountDownLatch? = null
        var releaseAccess: CountDownLatch? = null
        var navigatedDestinationType: NavigationDestinationType? = null

        override fun checkAccess(
            request: UniversalNavigationRequest,
            destination: NavigationRouteDefinition
        ): CompletableFuture<NavigationAccessDecision> {
            accessCalls.incrementAndGet()
            accessEntered?.countDown()
            releaseAccess?.await(3, TimeUnit.SECONDS)
            return CompletableFuture.completedFuture(accessDecision)
        }

        override fun prepareDestination(
            request: UniversalNavigationRequest,
            destination: NavigationRouteDefinition
        ): NavigationPreparationResult {
            prepareCalls.incrementAndGet()
            return preparation
        }

        override fun navigate(
            request: UniversalNavigationRequest,
            destination: NavigationRouteDefinition
        ): NavigationExecutionResult {
            navigationCalls.incrementAndGet()
            navigatedDestinationType = destination.contract.destinationType
            return execution
        }
    }

    @Test
    fun completesValidRequestAndRecordsLifecycle() {
        val pipeline = FakePipeline()
        val coordinator = UniversalNavigationCoordinator(
            DestinationResolver(registry()), pipeline, Executor { it.run() }
        )
        val result = coordinator.submit(request("request-1")).get(1, TimeUnit.SECONDS)
        assertEquals(NavigationRequestOutcome.SUCCESS, result.outcome)
        assertEquals(NavigationRequestState.COMPLETED, coordinator.stateOf("request-1"))
        assertTrue(coordinator.stateHistory("request-1").contains(NavigationRequestState.CHECKING_ACCESS))
        assertEquals(1, pipeline.navigationCalls.get())
    }

    @Test
    fun rejectsInvalidRequestBeforeResolving() {
        val pipeline = FakePipeline()
        val coordinator = UniversalNavigationCoordinator(
            DestinationResolver(registry()), pipeline, Executor { it.run() }
        )
        val invalid = request("bad id")
        val result = coordinator.submit(invalid).get(1, TimeUnit.SECONDS)
        assertEquals(NavigationRequestOutcome.INVALID_REQUEST, result.outcome)
        assertEquals(0, pipeline.accessCalls.get())
        assertEquals(NavigationRequestState.REJECTED, coordinator.stateOf("bad id"))
    }

    @Test
    fun mapsMissingRouteToRouteNotFound() {
        val pipeline = FakePipeline()
        val coordinator = UniversalNavigationCoordinator(
            DestinationResolver(registry()), pipeline, Executor { it.run() }
        )
        val result = coordinator.submit(request("missing", routeId = "tasks:missing"))
            .get(1, TimeUnit.SECONDS)
        assertEquals(NavigationRequestOutcome.ROUTE_NOT_FOUND, result.outcome)
        assertEquals(0, pipeline.accessCalls.get())
    }

    @Test
    fun deniesWhenAccessPolicyDoesNotAllow() {
        val pipeline = FakePipeline().apply {
            accessDecision = NavigationAccessDecision.POLICY_UNAVAILABLE
        }
        val coordinator = UniversalNavigationCoordinator(
            DestinationResolver(registry()), pipeline, Executor { it.run() }
        )
        val result = coordinator.submit(request("denied")).get(1, TimeUnit.SECONDS)
        assertEquals(NavigationRequestOutcome.ACCESS_DENIED, result.outcome)
        assertEquals(0, pipeline.prepareCalls.get())
        assertEquals(NavigationRequestState.REJECTED, coordinator.stateOf("denied"))
    }

    @Test
    fun consolidatesEquivalentInFlightRequests() {
        val pipeline = FakePipeline().apply {
            accessEntered = CountDownLatch(1)
            releaseAccess = CountDownLatch(1)
        }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val coordinator = UniversalNavigationCoordinator(
                DestinationResolver(registry()), pipeline, executor
            )
            val first = coordinator.submit(request("same-1"))
            assertTrue(pipeline.accessEntered!!.await(2, TimeUnit.SECONDS))
            val second = coordinator.submit(request("same-2"))
            assertSame(first, second)
            pipeline.releaseAccess!!.countDown()
            assertEquals(NavigationRequestOutcome.SUCCESS, first.get(2, TimeUnit.SECONDS).outcome)
            assertEquals(NavigationRequestState.COMPLETED, coordinator.stateOf("same-2"))
            assertEquals(1, pipeline.navigationCalls.get())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun doesNotDropDifferentConcurrentRequests() {
        val pipeline = FakePipeline()
        val executor = Executors.newFixedThreadPool(2)
        try {
            val coordinator = UniversalNavigationCoordinator(
                DestinationResolver(registry()), pipeline, executor
            )
            val first = coordinator.submit(request("different-1", purpose = "OPEN"))
            val second = coordinator.submit(request("different-2", purpose = "RETURN"))
            assertEquals(NavigationRequestOutcome.SUCCESS, first.get(2, TimeUnit.SECONDS).outcome)
            assertEquals(NavigationRequestOutcome.SUCCESS, second.get(2, TimeUnit.SECONDS).outcome)
            assertEquals(2, pipeline.navigationCalls.get())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun cancellationBeforeNavigationStopsPreparation() {
        val pipeline = FakePipeline().apply {
            accessEntered = CountDownLatch(1)
            releaseAccess = CountDownLatch(1)
        }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val coordinator = UniversalNavigationCoordinator(
                DestinationResolver(registry()), pipeline, executor
            )
            val future = coordinator.submit(request("cancel-me"))
            assertTrue(pipeline.accessEntered!!.await(2, TimeUnit.SECONDS))
            assertTrue(coordinator.cancel("cancel-me"))
            pipeline.releaseAccess!!.countDown()
            assertEquals(NavigationRequestOutcome.CANCELLED, future.get(2, TimeUnit.SECONDS).outcome)
            assertEquals(0, pipeline.prepareCalls.get())
            assertEquals(NavigationRequestState.CANCELLED, coordinator.stateOf("cancel-me"))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun mapsNavigationConflictExplicitly() {
        val pipeline = FakePipeline().apply {
            execution = NavigationExecutionResult.CONFLICT
        }
        val coordinator = UniversalNavigationCoordinator(
            DestinationResolver(registry()), pipeline, Executor { it.run() }
        )
        val result = coordinator.submit(request("conflict")).get(1, TimeUnit.SECONDS)
        assertEquals(NavigationRequestOutcome.NAVIGATION_CONFLICT, result.outcome)
        assertEquals(NavigationRequestState.FAILED, coordinator.stateOf("conflict"))
    }

    @Test
    fun approvalDestinationOnlyPassesThroughNavigationPipeline() {
        val approvalRoute = NavigationRouteDefinition(
            contract(
                routeId = "tasks:approval",
                destinationId = "tasks.approval",
                type = NavigationDestinationType.APPROVAL
            )
        )
        val pipeline = FakePipeline()
        val coordinator = UniversalNavigationCoordinator(
            DestinationResolver(registry(approvalRoute)), pipeline, Executor { it.run() }
        )
        val result = coordinator.submit(request("approval", routeId = "tasks:approval"))
            .get(1, TimeUnit.SECONDS)
        assertEquals(NavigationRequestOutcome.SUCCESS, result.outcome)
        assertEquals(NavigationDestinationType.APPROVAL, pipeline.navigatedDestinationType)
        assertEquals(1, pipeline.navigationCalls.get())
    }

    @Test
    fun cancellationAfterNavigationBeginsIsRejected() {
        val pipeline = FakePipeline()
        val enteredNavigation = CountDownLatch(1)
        val releaseNavigation = CountDownLatch(1)
        val blockingPipeline = object : FakePipeline() {
            override fun navigate(
                request: UniversalNavigationRequest,
                destination: NavigationRouteDefinition
            ): NavigationExecutionResult {
                enteredNavigation.countDown()
                releaseNavigation.await(3, TimeUnit.SECONDS)
                return NavigationExecutionResult.NAVIGATED
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val coordinator = UniversalNavigationCoordinator(
                DestinationResolver(registry()), blockingPipeline, executor
            )
            val future = coordinator.submit(request("too-late"))
            assertTrue(enteredNavigation.await(2, TimeUnit.SECONDS))
            assertFalse(coordinator.cancel("too-late"))
            releaseNavigation.countDown()
            assertEquals(NavigationRequestOutcome.SUCCESS, future.get(2, TimeUnit.SECONDS).outcome)
        } finally {
            releaseNavigation.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun waitsForAsynchronousAuthorizationBeforePreparingDestination() {
        val authorization = CompletableFuture<NavigationAccessDecision>()
        val pipeline = object : FakePipeline() {
            override fun checkAccess(
                request: UniversalNavigationRequest,
                destination: NavigationRouteDefinition
            ): CompletableFuture<NavigationAccessDecision> {
                accessCalls.incrementAndGet()
                return authorization
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val coordinator = UniversalNavigationCoordinator(
                DestinationResolver(registry()), pipeline, executor
            )
            val result = coordinator.submit(request("async-auth"))
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
            while (pipeline.accessCalls.get() == 0 && System.nanoTime() < deadline) {
                Thread.yield()
            }
            assertEquals(1, pipeline.accessCalls.get())
            assertFalse(result.isDone)
            assertEquals(0, pipeline.prepareCalls.get())

            authorization.complete(NavigationAccessDecision.ALLOW)
            assertEquals(
                NavigationRequestOutcome.SUCCESS,
                result.get(2, TimeUnit.SECONDS).outcome
            )
            assertEquals(1, pipeline.prepareCalls.get())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun failedAuthorizationFutureIsRejectedClosed() {
        val pipeline = object : FakePipeline() {
            override fun checkAccess(
                request: UniversalNavigationRequest,
                destination: NavigationRouteDefinition
            ): CompletableFuture<NavigationAccessDecision> =
                CompletableFuture<NavigationAccessDecision>().also {
                    it.completeExceptionally(IllegalStateException("authorization unavailable"))
                }
        }
        val coordinator = UniversalNavigationCoordinator(
            DestinationResolver(registry()), pipeline, Executor { it.run() }
        )
        val result = coordinator.submit(request("failed-async-auth")).get(1, TimeUnit.SECONDS)
        assertEquals(NavigationRequestOutcome.ACCESS_DENIED, result.outcome)
        assertEquals(0, pipeline.prepareCalls.get())
        assertEquals(0, pipeline.navigationCalls.get())
    }

}
