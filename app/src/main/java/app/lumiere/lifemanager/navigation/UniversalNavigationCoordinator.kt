package app.lumiere.lifemanager.navigation

import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.ForkJoinPool
import java.util.concurrent.atomic.AtomicBoolean

private val REQUEST_IDENTIFIER = Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")

data class UniversalNavigationRequest(
    val requestId: String,
    val routeId: String,
    val arguments: NavigationArguments = NavigationArguments.EMPTY,
    val originDestinationId: String? = null,
    val requestedAtEpochMillis: Long,
    val purpose: String
)

enum class NavigationRequestState {
    IDLE,
    REQUEST_RECEIVED,
    VALIDATING_REQUEST,
    RESOLVING_ROUTE,
    CHECKING_ACCESS,
    PREPARING_DESTINATION,
    NAVIGATING,
    COMPLETED,
    REJECTED,
    FAILED,
    CANCELLED
}

enum class NavigationRequestOutcome {
    SUCCESS,
    INVALID_REQUEST,
    ROUTE_NOT_FOUND,
    MODULE_UNAVAILABLE,
    ACCESS_DENIED,
    AUTHENTICATION_REQUIRED,
    VERSION_UNSUPPORTED,
    DESTINATION_UNAVAILABLE,
    NAVIGATION_CONFLICT,
    CANCELLED,
    INTERNAL_FAILURE
}

enum class NavigationAccessDecision {
    ALLOW,
    DENY,
    AUTHENTICATION_REQUIRED,
    STEP_UP_REQUIRED,
    ACCESS_EXPIRED,
    POLICY_UNAVAILABLE,
    CONTEXT_INVALID
}

enum class NavigationPreparationResult {
    READY,
    DESTINATION_UNAVAILABLE,
    FAILED
}

enum class NavigationExecutionResult {
    NAVIGATED,
    CONFLICT,
    FAILED
}

/**
 * Adapter boundary for the access, destination and NavController stages.
 * Implementations must not perform domain actions such as approving or submitting data.
 */
interface NavigationCoordinatorPipeline {
    fun checkAccess(
        request: UniversalNavigationRequest,
        destination: NavigationRouteDefinition
    ): CompletableFuture<NavigationAccessDecision>

    fun prepareDestination(
        request: UniversalNavigationRequest,
        destination: NavigationRouteDefinition
    ): NavigationPreparationResult

    fun navigate(
        request: UniversalNavigationRequest,
        destination: NavigationRouteDefinition
    ): NavigationExecutionResult
}

data class NavigationCoordinatorResult(
    val requestId: String,
    val outcome: NavigationRequestOutcome,
    val destinationId: String? = null,
    val reasons: List<String> = emptyList()
)

class NavigationCancellation internal constructor() {
    private val cancelled = AtomicBoolean(false)

    fun isCancelled(): Boolean = cancelled.get()

    internal fun cancel(): Boolean = cancelled.compareAndSet(false, true)
}

/**
 * Coordinates one navigation attempt at a time per semantic request.
 *
 * Equal in-flight requests share one future and one navigation attempt. A cancellation
 * requested through any alias cancels that shared attempt. Distinct requests are queued
 * independently on the supplied executor and are never silently discarded.
 */
class UniversalNavigationCoordinator(
    private val destinationResolver: DestinationResolver,
    private val pipeline: NavigationCoordinatorPipeline,
    private val executor: Executor = ForkJoinPool.commonPool()
) {
    private data class RequestKey(
        val routeId: String,
        val arguments: NavigationArguments,
        val originDestinationId: String?,
        val purpose: String
    )

    private class ActiveRequest(
        val request: UniversalNavigationRequest,
        val key: RequestKey,
        val future: CompletableFuture<NavigationCoordinatorResult>
    ) {
        val cancellation = NavigationCancellation()
        val aliases = LinkedHashSet<String>().apply { add(request.requestId) }
        var state: NavigationRequestState = NavigationRequestState.REQUEST_RECEIVED
    }

    private val lock = Any()
    private val activeByRequestId = mutableMapOf<String, ActiveRequest>()
    private val activeByKey = mutableMapOf<RequestKey, ActiveRequest>()
    private val stateByRequestId = ConcurrentHashMap<String, NavigationRequestState>()
    private val historyByRequestId = ConcurrentHashMap<String, List<NavigationRequestState>>()

    fun submit(request: UniversalNavigationRequest): CompletableFuture<NavigationCoordinatorResult> {
        val invalidReasons = validateRequest(request)
        if (invalidReasons.isNotEmpty()) {
            stateByRequestId[request.requestId] = NavigationRequestState.REJECTED
            historyByRequestId[request.requestId] = listOf(
                NavigationRequestState.REQUEST_RECEIVED,
                NavigationRequestState.VALIDATING_REQUEST,
                NavigationRequestState.REJECTED
            )
            return CompletableFuture.completedFuture(
                NavigationCoordinatorResult(
                    requestId = request.requestId,
                    outcome = NavigationRequestOutcome.INVALID_REQUEST,
                    reasons = invalidReasons
                )
            )
        }

        val key = RequestKey(
            routeId = request.routeId,
            arguments = request.arguments,
            originDestinationId = request.originDestinationId,
            purpose = request.purpose
        )

        synchronized(lock) {
            val sameId = activeByRequestId[request.requestId]
            if (sameId != null) {
                return if (sameId.key == key) sameId.future
                else CompletableFuture.completedFuture(
                    NavigationCoordinatorResult(
                        requestId = request.requestId,
                        outcome = NavigationRequestOutcome.INVALID_REQUEST,
                        reasons = listOf("REQUEST_ID_ALREADY_IN_USE")
                    )
                )
            }

            val equivalent = activeByKey[key]
            if (equivalent != null) {
                equivalent.aliases += request.requestId
                activeByRequestId[request.requestId] = equivalent
                stateByRequestId[request.requestId] = equivalent.state
                historyByRequestId[request.requestId] = historyByRequestId[
                    equivalent.request.requestId
                ] ?: listOf(equivalent.state)
                return equivalent.future
            }

            val active = ActiveRequest(
                request = request,
                key = key,
                future = CompletableFuture()
            )
            activeByRequestId[request.requestId] = active
            activeByKey[key] = active
            stateByRequestId[request.requestId] = active.state
            historyByRequestId[request.requestId] = listOf(active.state)

            try {
                executor.execute { process(active) }
            } catch (_: Exception) {
                finish(
                    active,
                    NavigationRequestState.FAILED,
                    NavigationCoordinatorResult(
                        requestId = request.requestId,
                        outcome = NavigationRequestOutcome.INTERNAL_FAILURE,
                        reasons = listOf("EXECUTOR_REJECTED_REQUEST")
                    )
                )
            }
            return active.future
        }
    }

    fun cancel(requestId: String): Boolean {
        synchronized(lock) {
            val active = activeByRequestId[requestId] ?: return false
            if (active.state == NavigationRequestState.NAVIGATING ||
                isTerminal(active.state)
            ) return false
            return active.cancellation.cancel()
        }
    }

    fun stateOf(requestId: String): NavigationRequestState =
        stateByRequestId[requestId] ?: NavigationRequestState.IDLE

    fun stateHistory(requestId: String): List<NavigationRequestState> =
        Collections.unmodifiableList(
            ArrayList(historyByRequestId[requestId] ?: listOf(NavigationRequestState.IDLE))
        )

    private fun process(active: ActiveRequest) {
        try {
            transition(active, NavigationRequestState.VALIDATING_REQUEST)
            if (stopIfCancelled(active)) return

            transition(active, NavigationRequestState.RESOLVING_ROUTE)
            val resolution = destinationResolver.resolve(
                active.request.routeId,
                active.request.arguments
            )
            if (stopIfCancelled(active)) return

            when (resolution.state) {
                DestinationResolutionState.ROUTE_NOT_FOUND ->
                    return finish(active, NavigationRequestState.REJECTED, result(active, NavigationRequestOutcome.ROUTE_NOT_FOUND))
                DestinationResolutionState.MODULE_UNAVAILABLE ->
                    return finish(active, NavigationRequestState.REJECTED, result(active, NavigationRequestOutcome.MODULE_UNAVAILABLE))
                DestinationResolutionState.VERSION_UNSUPPORTED ->
                    return finish(active, NavigationRequestState.REJECTED, result(active, NavigationRequestOutcome.VERSION_UNSUPPORTED))
                DestinationResolutionState.DESTINATION_UNAVAILABLE ->
                    return finish(active, NavigationRequestState.REJECTED, result(active, NavigationRequestOutcome.DESTINATION_UNAVAILABLE))
                DestinationResolutionState.INVALID_ARGUMENTS ->
                    return finish(active, NavigationRequestState.REJECTED, result(active, NavigationRequestOutcome.INVALID_REQUEST, resolution.reasons))
                DestinationResolutionState.RESOLVED -> Unit
                else ->
                    return finish(active, NavigationRequestState.FAILED, result(active, NavigationRequestOutcome.INTERNAL_FAILURE, listOf("DESTINATION_RESOLUTION_FAILED")))
            }

            val destination = resolution.route
                ?: return finish(active, NavigationRequestState.FAILED, result(active, NavigationRequestOutcome.INTERNAL_FAILURE, listOf("RESOLVED_ROUTE_MISSING")))
            transition(active, NavigationRequestState.CHECKING_ACCESS)
            if (stopIfCancelled(active)) return

            val accessDecision = try {
                pipeline.checkAccess(active.request, destination).get()
            } catch (_: Exception) {
                NavigationAccessDecision.POLICY_UNAVAILABLE
            }
            if (stopIfCancelled(active)) return

            when (accessDecision) {
                NavigationAccessDecision.ALLOW -> Unit
                NavigationAccessDecision.DENY ->
                    return finish(active, NavigationRequestState.REJECTED, result(active, NavigationRequestOutcome.ACCESS_DENIED))
                NavigationAccessDecision.AUTHENTICATION_REQUIRED,
                NavigationAccessDecision.STEP_UP_REQUIRED,
                NavigationAccessDecision.ACCESS_EXPIRED ->
                    return finish(active, NavigationRequestState.REJECTED, result(active, NavigationRequestOutcome.AUTHENTICATION_REQUIRED))
                NavigationAccessDecision.POLICY_UNAVAILABLE,
                NavigationAccessDecision.CONTEXT_INVALID ->
                    return finish(active, NavigationRequestState.REJECTED, result(active, NavigationRequestOutcome.ACCESS_DENIED, listOf("ACCESS_POLICY_NOT_SATISFIED")))
            }

            transition(active, NavigationRequestState.PREPARING_DESTINATION)
            if (stopIfCancelled(active)) return
            when (pipeline.prepareDestination(active.request, destination)) {
                NavigationPreparationResult.READY -> Unit
                NavigationPreparationResult.DESTINATION_UNAVAILABLE ->
                    return finish(active, NavigationRequestState.REJECTED, result(active, NavigationRequestOutcome.DESTINATION_UNAVAILABLE))
                NavigationPreparationResult.FAILED ->
                    return finish(active, NavigationRequestState.FAILED, result(active, NavigationRequestOutcome.INTERNAL_FAILURE, listOf("DESTINATION_PREPARATION_FAILED")))
            }

            if (!beginNavigation(active)) return
            when (pipeline.navigate(active.request, destination)) {
                NavigationExecutionResult.NAVIGATED ->
                    finish(active, NavigationRequestState.COMPLETED, result(active, NavigationRequestOutcome.SUCCESS, destinationId = destination.contract.destinationId))
                NavigationExecutionResult.CONFLICT ->
                    finish(active, NavigationRequestState.FAILED, result(active, NavigationRequestOutcome.NAVIGATION_CONFLICT, destinationId = destination.contract.destinationId))
                NavigationExecutionResult.FAILED ->
                    finish(active, NavigationRequestState.FAILED, result(active, NavigationRequestOutcome.INTERNAL_FAILURE, listOf("NAVIGATION_EXECUTION_FAILED"), destination.contract.destinationId))
            }
        } catch (_: Exception) {
            finish(
                active,
                NavigationRequestState.FAILED,
                result(active, NavigationRequestOutcome.INTERNAL_FAILURE, listOf("UNEXPECTED_COORDINATOR_FAILURE"))
            )
        }
    }

    private fun stopIfCancelled(active: ActiveRequest): Boolean {
        if (!active.cancellation.isCancelled()) return false
        finish(
            active,
            NavigationRequestState.CANCELLED,
            result(active, NavigationRequestOutcome.CANCELLED)
        )
        return true
    }

    /** Atomically closes the cancellation window before the navigation side effect begins. */
    private fun beginNavigation(active: ActiveRequest): Boolean {
        synchronized(lock) {
            if (isTerminal(active.state)) return false
            if (active.cancellation.isCancelled()) {
                finish(
                    active,
                    NavigationRequestState.CANCELLED,
                    result(active, NavigationRequestOutcome.CANCELLED)
                )
                return false
            }
            active.state = NavigationRequestState.NAVIGATING
            active.aliases.forEach { alias ->
                stateByRequestId[alias] = NavigationRequestState.NAVIGATING
                val old = historyByRequestId[alias] ?: emptyList()
                historyByRequestId[alias] = old + NavigationRequestState.NAVIGATING
            }
            return true
        }
    }

    private fun transition(active: ActiveRequest, next: NavigationRequestState) {
        synchronized(lock) {
            if (isTerminal(active.state)) return
            active.state = next
            active.aliases.forEach { alias ->
                stateByRequestId[alias] = next
                val old = historyByRequestId[alias] ?: emptyList()
                historyByRequestId[alias] = old + next
            }
        }
    }

    private fun finish(
        active: ActiveRequest,
        terminalState: NavigationRequestState,
        result: NavigationCoordinatorResult
    ) {
        synchronized(lock) {
            if (isTerminal(active.state)) return
            active.state = terminalState
            active.aliases.forEach { alias ->
                stateByRequestId[alias] = terminalState
                val old = historyByRequestId[alias] ?: emptyList()
                historyByRequestId[alias] = old + terminalState
                activeByRequestId.remove(alias)
            }
            activeByKey.remove(active.key)
            active.future.complete(result)
        }
    }

    private fun result(
        active: ActiveRequest,
        outcome: NavigationRequestOutcome,
        reasons: List<String> = emptyList(),
        destinationId: String? = null
    ) = NavigationCoordinatorResult(
        requestId = active.request.requestId,
        outcome = outcome,
        destinationId = destinationId,
        reasons = reasons
    )

    private fun validateRequest(request: UniversalNavigationRequest): List<String> {
        val errors = mutableListOf<String>()
        if (!REQUEST_IDENTIFIER.matches(request.requestId)) errors += "INVALID_REQUEST_ID"
        if (request.routeId.isBlank() || request.routeId.length > 128) errors += "INVALID_ROUTE_ID"
        if (request.requestedAtEpochMillis < 0L) errors += "INVALID_REQUEST_TIMESTAMP"
        if (request.purpose.isBlank() || request.purpose.length > 64 ||
            request.purpose.any { it.isISOControl() }
        ) errors += "INVALID_REQUEST_PURPOSE"
        if (request.originDestinationId != null &&
            (request.originDestinationId.isBlank() ||
                request.originDestinationId.length > 128 ||
                request.originDestinationId.any { it.isISOControl() })
        ) errors += "INVALID_ORIGIN_DESTINATION_ID"
        return errors
    }

    private fun isTerminal(state: NavigationRequestState): Boolean =
        state == NavigationRequestState.COMPLETED ||
            state == NavigationRequestState.REJECTED ||
            state == NavigationRequestState.FAILED ||
            state == NavigationRequestState.CANCELLED
}
