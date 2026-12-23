package app.lumiere.lifemanager.navigation

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccessControlledDestinationInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun contentRemainsHiddenUntilAccessIsAllowed() {
        val owner = ResumedTestLifecycleOwner()
        val provider = QueuedAccessContextProvider()

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                AccessControlledDestination(
                    contract = publicContract(),
                    accessGate = NavigationAccessGate(provider),
                    restorationReady = true
                ) {
                    Text(PROTECTED_CONTENT)
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(PROTECTED_CONTENT).assertCountEquals(0)
        composeRule.runOnIdle { assertEquals(1, provider.requests.size) }

        provider.requests.single().complete(allowedContext())
        composeRule.waitForIdle()

        composeRule.onNodeWithText(PROTECTED_CONTENT).assertIsDisplayed()
    }

    @Test
    fun deniedAccessKeepsContentHidden() {
        val owner = ResumedTestLifecycleOwner()
        val provider = QueuedAccessContextProvider()

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                AccessControlledDestination(
                    contract = publicContract(),
                    accessGate = NavigationAccessGate(provider),
                    restorationReady = true
                ) {
                    Text(PROTECTED_CONTENT)
                }
            }
        }

        composeRule.waitForIdle()
        provider.requests.single().complete(
            NavigationAccessContext(
                contextValid = true,
                contextualAccessGranted = false
            )
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithText(PROTECTED_CONTENT).assertDoesNotExist()
        composeRule.onNodeWithText("Acesso não autorizado. Conteúdo oculto.")
            .assertIsDisplayed()
    }

    @Test
    fun returningToResumedLifecycleRequestsFreshAccess() {
        val owner = ResumedTestLifecycleOwner()
        val provider = QueuedAccessContextProvider()

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                AccessControlledDestination(
                    contract = publicContract(),
                    accessGate = NavigationAccessGate(provider),
                    restorationReady = true
                ) {
                    Text(PROTECTED_CONTENT)
                }
            }
        }

        composeRule.waitForIdle()
        provider.requests[0].complete(allowedContext())
        composeRule.waitForIdle()
        composeRule.onNodeWithText(PROTECTED_CONTENT).assertIsDisplayed()

        composeRule.runOnIdle { owner.pauseAndResume() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(PROTECTED_CONTENT).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(2, provider.requests.size) }

        provider.requests[1].complete(allowedContext())
        composeRule.waitForIdle()
        composeRule.onNodeWithText(PROTECTED_CONTENT).assertIsDisplayed()
    }

    @Test
    fun lateAccessResultCannotUnlockDestinationAfterReactivation() {
        val owner = ResumedTestLifecycleOwner()
        val provider = QueuedAccessContextProvider()

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                AccessControlledDestination(
                    contract = publicContract(),
                    accessGate = NavigationAccessGate(provider),
                    restorationReady = true
                ) {
                    Text(PROTECTED_CONTENT)
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle { owner.pauseAndResume() }
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(2, provider.requests.size) }

        provider.requests[0].complete(allowedContext())
        composeRule.waitForIdle()
        composeRule.onNodeWithText(PROTECTED_CONTENT).assertDoesNotExist()

        provider.requests[1].complete(
            NavigationAccessContext(
                contextValid = true,
                contextualAccessGranted = false
            )
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText(PROTECTED_CONTENT).assertDoesNotExist()
    }

    @Test
    fun contentWaitsUntilRestorationIsReady() {
        val owner = ResumedTestLifecycleOwner()
        val provider = QueuedAccessContextProvider()
        var restorationReady by mutableStateOf(false)

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                AccessControlledDestination(
                    contract = publicContract(),
                    accessGate = NavigationAccessGate(provider),
                    restorationReady = restorationReady
                ) {
                    Text(PROTECTED_CONTENT)
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText(PROTECTED_CONTENT).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(0, provider.requests.size) }

        composeRule.runOnIdle { restorationReady = true }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(PROTECTED_CONTENT).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, provider.requests.size) }

        provider.requests.single().complete(allowedContext())
        composeRule.waitForIdle()
        composeRule.onNodeWithText(PROTECTED_CONTENT).assertIsDisplayed()
    }

    private fun publicContract() = UniversalNavigationContract(
        routeId = "global:instrumented-test",
        destinationId = "instrumented-test",
        moduleId = "global",
        destinationType = NavigationDestinationType.GLOBAL,
        navigationLevel = NavigationLevel.L0,
        accessRequirement = NavigationAccessRequirement(NavigationLevel.L0),
        returnPolicy = NavigationReturnPolicy.NO_RETURN,
        restorationPolicy = NavigationRestorationPolicy.RESTORE_EXACT
    )

    private fun allowedContext() = NavigationAccessContext(contextValid = true)

    private class QueuedAccessContextProvider : NavigationAccessContextProvider {
        val requests = CopyOnWriteArrayList<CompletableFuture<NavigationAccessContext?>>()

        override fun currentContext(
            contract: UniversalNavigationContract
        ): CompletableFuture<NavigationAccessContext?> =
            CompletableFuture<NavigationAccessContext?>().also(requests::add)
    }

    private class ResumedTestLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this)

        override val lifecycle: Lifecycle
            get() = registry

        init {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
                registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
                registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            }
        }

        fun pauseAndResume() {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
    }

    private companion object {
        const val PROTECTED_CONTENT = "PROTECTED_CONTENT"
    }
}
