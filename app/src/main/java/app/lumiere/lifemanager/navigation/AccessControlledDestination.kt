package app.lumiere.lifemanager.navigation

import android.os.Handler
import android.os.Looper
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Keeps destination UI absent until the central access gate allows this opening.
 *
 * Every RESUME (initial display, return through Back, or app foreground) triggers a fresh
 * evaluation. PAUSE immediately hides content and invalidates any pending result. A late,
 * failed, or denied result can never reveal the destination.
 */
@Composable
fun AccessControlledDestination(
    contract: UniversalNavigationContract,
    accessGate: NavigationAccessGate,
    restorationReady: Boolean,
    content: @Composable () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var accessGranted by remember(contract.routeId) { mutableStateOf(false) }
    var status by remember(contract.routeId) {
        mutableStateOf("A verificar autorização de acesso...")
    }

    DisposableEffect(lifecycleOwner, contract, accessGate, restorationReady) {
        val lifecycle = lifecycleOwner.lifecycle
        val mainHandler = Handler(Looper.getMainLooper())
        var generation = 0

        fun revalidate() {
            generation += 1
            val requestGeneration = generation
            accessGranted = false
            status = "A verificar autorização de acesso..."

            try {
                accessGate.evaluate(contract).whenComplete { decision, failure ->
                    mainHandler.post {
                        if (requestGeneration == generation &&
                            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                        ) {
                            accessGranted =
                                failure == null && decision == NavigationAccessDecision.ALLOW
                            status = if (accessGranted) {
                                ""
                            } else {
                                "Acesso não autorizado. Conteúdo oculto."
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                accessGranted = false
                status = "Política de acesso indisponível. Conteúdo oculto."
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (restorationReady) {
                        revalidate()
                    } else {
                        accessGranted = false
                        status = "A validar política de restauração..."
                    }
                }
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP,
                Lifecycle.Event.ON_DESTROY -> {
                    generation += 1
                    accessGranted = false
                    status = "Conteúdo oculto até nova verificação."
                }
                else -> Unit
            }
        }

        lifecycle.addObserver(observer)
        onDispose {
            generation += 1
            accessGranted = false
            lifecycle.removeObserver(observer)
        }
    }

    if (restorationReady && accessGranted) {
        content()
    } else {
        Text(status)
    }
}
