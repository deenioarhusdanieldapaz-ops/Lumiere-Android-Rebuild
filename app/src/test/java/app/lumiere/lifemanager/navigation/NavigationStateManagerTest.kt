package app.lumiere.lifemanager.navigation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationStateManagerTest {
    private class FakeController : NavigationControllerPort {
        private val mutableVisible = MutableStateFlow(listOf("global:home"))
        override val visibleRoutes: Flow<List<String>> = mutableVisible.asStateFlow()
        override var currentDestinationRoute: String? = "global:home"
            private set
        val calls = mutableListOf<String>()

        override fun push(route: String) {
            calls += "PUSH:$route"
            currentDestinationRoute = route
            mutableVisible.value = mutableVisible.value + route
        }

        override fun replace(route: String): Boolean {
            calls += "REPLACE:$route"
            currentDestinationRoute = route
            mutableVisible.value = listOf(route)
            return true
        }

        override fun popTo(route: String, inclusive: Boolean): Boolean {
            calls += "POP_TO:$route:$inclusive"
            if (route !in mutableVisible.value) return false
            currentDestinationRoute = route
            mutableVisible.value = mutableVisible.value
                .takeWhile { it != route } + if (inclusive) emptyList() else listOf(route)
            return true
        }

        override fun resetToRoot(rootRoute: String): Boolean {
            calls += "RESET:$rootRoute"
            currentDestinationRoute = rootRoute
            mutableVisible.value = listOf(rootRoute)
            return true
        }
    }

    @Test
    fun observesOnlyTheVisibleRouteProjection() {
        val controller = FakeController()
        val manager = NavigationStateManager(controller, "global:home")
        manager.start(CoroutineScope(Dispatchers.Unconfined))
        assertEquals("global:home", manager.state.value.currentDestination)
        assertEquals(listOf("global:home"), manager.state.value.backStack)
        manager.execute(NavigationOperation.PUSH, route = "global:forms-preview")
        assertEquals("global:forms-preview", manager.state.value.currentDestination)
        assertEquals(listOf("global:home", "global:forms-preview"), manager.state.value.backStack)
        manager.close()
    }

    @Test
    fun delegatesPushReplacePopAndResetToController() {
        val controller = FakeController()
        val manager = NavigationStateManager(controller, "global:home")
        assertTrue(manager.execute(NavigationOperation.PUSH, route = "global:one") is NavigationStateResult.Applied)
        assertTrue(manager.execute(NavigationOperation.REPLACE, route = "global:two") is NavigationStateResult.Applied)
        assertTrue(manager.execute(NavigationOperation.POP_TO, targetRoute = "global:two") is NavigationStateResult.Applied)
        assertTrue(manager.execute(NavigationOperation.RESET_TO_ROOT) is NavigationStateResult.Applied)
        assertEquals(
            listOf("PUSH:global:one", "REPLACE:global:two", "POP_TO:global:two:false", "RESET:global:home"),
            controller.calls
        )
    }

    @Test
    fun rejectsMissingOperationArgumentsWithoutCallingController() {
        val controller = FakeController()
        val manager = NavigationStateManager(controller, "global:home")
        assertEquals(
            NavigationStateResult.Rejected("POP_TO_REQUIRES_TARGET"),
            manager.execute(NavigationOperation.POP_TO)
        )
        assertTrue(controller.calls.isEmpty())
    }

    @Test
    fun reportsControllerRejectionWithoutInventingAStackChange() {
        val controller = FakeController()
        val manager = NavigationStateManager(controller, "global:home")
        val scope = CoroutineScope(Dispatchers.Unconfined)
        manager.start(scope)
        assertEquals(
            NavigationStateResult.Failed("NAV_CONTROLLER_REJECTED_OPERATION"),
            manager.execute(NavigationOperation.POP_TO, targetRoute = "global:missing")
        )
        assertEquals(listOf("global:home"), manager.state.value.backStack)
        manager.close()
    }
}
