package app.lumiere.lifemanager.navigation

import androidx.navigation.NavController
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class NavigationOperation { PUSH, REPLACE, POP_TO, RESET_TO_ROOT }
enum class NavigationStatus { IDLE, NAVIGATING, READY, FAILED }

/**
 * backStack is only a projection of NavController.visibleEntries and the current destination.
 * It is not complete navigation history. NavController owns the sole real back stack.
 */
data class NavigationStateSnapshot(
    val currentDestination: String? = null,
    val backStack: List<String> = emptyList(),
    val navigationStatus: NavigationStatus = NavigationStatus.IDLE,
    val revision: Long = 0L
)

sealed interface NavigationStateResult {
    data class Applied(val revision: Long) : NavigationStateResult
    data class Rejected(val reason: String) : NavigationStateResult
    data class Failed(val reason: String) : NavigationStateResult
}

interface NavigationControllerPort {
    val visibleRoutes: Flow<List<String>>
    val currentDestinationRoute: String?
    fun push(route: String)
    fun replace(route: String): Boolean
    fun popTo(route: String, inclusive: Boolean): Boolean
    fun resetToRoot(rootRoute: String): Boolean
}

/** Production adapter around the single AndroidX NavController. */
class NavControllerNavigationPort(
    private val navController: NavController
) : NavigationControllerPort {
    override val visibleRoutes: Flow<List<String>> =
        navController.visibleEntries.map { entries ->
            entries.mapNotNull { it.destination.route }.distinct()
        }

    override val currentDestinationRoute: String?
        get() = navController.currentDestination?.route

    override fun push(route: String) {
        navController.navigate(route)
    }

    override fun replace(route: String): Boolean {
        val current = currentDestinationRoute ?: return false
        return runCatching {
            navController.navigate(route) {
                popUpTo(current) { inclusive = true }
                launchSingleTop = true
            }
        }.isSuccess
    }

    override fun popTo(route: String, inclusive: Boolean): Boolean =
        navController.popBackStack(route, inclusive)

    override fun resetToRoot(rootRoute: String): Boolean =
        runCatching {
            navController.navigate(rootRoute) {
                popUpTo(rootRoute) { inclusive = false }
                launchSingleTop = true
            }
        }.isSuccess
}

/** Publishes minimal state and delegates every stack operation to NavController. */
class NavigationStateManager(
    private val controller: NavigationControllerPort,
    private val rootRoute: String
) : AutoCloseable {
    private val mutableState = MutableStateFlow(NavigationStateSnapshot())
    val state: StateFlow<NavigationStateSnapshot> = mutableState.asStateFlow()
    private var observationJob: Job? = null

    fun start(scope: CoroutineScope) {
        observationJob?.cancel()
        observationJob = scope.launch {
            controller.visibleRoutes.collect { visible ->
                val current = controller.currentDestinationRoute
                val projection = visible.distinct().let { routes ->
                    if (current != null && current !in routes) routes + current else routes
                }
                val previous = mutableState.value
                mutableState.value = previous.copy(
                    currentDestination = current,
                    backStack = Collections.unmodifiableList(ArrayList(projection)),
                    navigationStatus = NavigationStatus.READY,
                    revision = previous.revision + 1
                )
            }
        }
    }

    fun execute(
        operation: NavigationOperation,
        route: String? = null,
        targetRoute: String? = null,
        inclusive: Boolean = false
    ): NavigationStateResult {
        mutableState.value = mutableState.value.copy(
            navigationStatus = NavigationStatus.NAVIGATING,
            revision = mutableState.value.revision + 1
        )
        return try {
            val applied = when (operation) {
                NavigationOperation.PUSH -> {
                    val destination = route ?: return reject("PUSH_REQUIRES_ROUTE")
                    controller.push(destination)
                    true
                }
                NavigationOperation.REPLACE -> {
                    val destination = route ?: return reject("REPLACE_REQUIRES_ROUTE")
                    controller.replace(destination)
                }
                NavigationOperation.POP_TO -> {
                    val destination = targetRoute ?: return reject("POP_TO_REQUIRES_TARGET")
                    controller.popTo(destination, inclusive)
                }
                NavigationOperation.RESET_TO_ROOT -> controller.resetToRoot(rootRoute)
            }

            if (applied) {
                mutableState.value = mutableState.value.copy(
                    navigationStatus = NavigationStatus.READY,
                    revision = mutableState.value.revision + 1
                )
                NavigationStateResult.Applied(mutableState.value.revision)
            } else {
                fail("NAV_CONTROLLER_REJECTED_OPERATION")
            }
        } catch (_: IllegalArgumentException) {
            fail("INVALID_NAVIGATION_DESTINATION")
        } catch (_: IllegalStateException) {
            fail("NAV_CONTROLLER_NOT_READY")
        } catch (_: RuntimeException) {
            fail("NAVIGATION_OPERATION_FAILED")
        }
    }

    private fun reject(reason: String): NavigationStateResult {
        mutableState.value = mutableState.value.copy(
            navigationStatus = NavigationStatus.FAILED,
            revision = mutableState.value.revision + 1
        )
        return NavigationStateResult.Rejected(reason)
    }

    private fun fail(reason: String): NavigationStateResult {
        mutableState.value = mutableState.value.copy(
            navigationStatus = NavigationStatus.FAILED,
            revision = mutableState.value.revision + 1
        )
        return NavigationStateResult.Failed(reason)
    }

    override fun close() {
        observationJob?.cancel()
        observationJob = null
    }
}
