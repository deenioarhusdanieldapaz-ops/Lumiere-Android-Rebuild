package app.lumiere.lifemanager

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.biometric.registerForAuthenticationResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.lumiere.lifemanager.forms.ui.LumiereUniversalFormPreviewScreen
import app.lumiere.lifemanager.navigation.NavControllerNavigationPort
import app.lumiere.lifemanager.navigation.AccessControlledDestination
import app.lumiere.lifemanager.navigation.AccessGatedNavigationCoordinatorPipeline
import app.lumiere.lifemanager.navigation.DestinationResolver
import app.lumiere.lifemanager.navigation.MainThreadNavigationCoordinatorPipeline
import app.lumiere.lifemanager.navigation.NavigationAccessGate
import app.lumiere.lifemanager.navigation.NavigationAccessRequirement
import app.lumiere.lifemanager.navigation.NavigationDestinationType
import app.lumiere.lifemanager.navigation.NavigationLevel
import app.lumiere.lifemanager.navigation.NavigationModuleManifest
import app.lumiere.lifemanager.navigation.NavigationRestorationPolicy
import app.lumiere.lifemanager.navigation.NavigationRestorationCoordinator
import app.lumiere.lifemanager.navigation.NavigationRestorationResult
import app.lumiere.lifemanager.navigation.NavigationReturnPolicy
import app.lumiere.lifemanager.navigation.NavigationRouteDefinition
import app.lumiere.lifemanager.navigation.ManifestRegistrationResult
import app.lumiere.lifemanager.navigation.PublicRoutesOnlyNavigationAccessContextProvider
import app.lumiere.lifemanager.navigation.RouteRegistry
import app.lumiere.lifemanager.navigation.UniversalNavigationContract
import app.lumiere.lifemanager.navigation.UniversalNavigationCoordinator
import app.lumiere.lifemanager.navigation.UniversalNavigationRequest
import app.lumiere.lifemanager.navigation.NavigationStateManager
import app.lumiere.lifemanager.security.BiometricKeyInvalidatedException
import app.lumiere.lifemanager.security.BiometricKeyManagement
import app.lumiere.lifemanager.security.BiometricKeyUnavailableException
import app.lumiere.lifemanager.ui.theme.LumiereTheme
import java.security.SecureRandom
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

private const val HOME_ROUTE = "global:home"
private const val UNIVERSAL_FORM_PREVIEW_ROUTE = "global:forms-preview"

private data class NavigationRuntime(
    val coordinator: UniversalNavigationCoordinator,
    val accessGate: NavigationAccessGate,
    val restorationCoordinator: NavigationRestorationCoordinator,
    val routes: Map<String, NavigationRouteDefinition>
)

class MainActivity : ComponentActivity() {
    private val biometricStatus = mutableStateOf("A proteção biométrica ainda não foi testada.")
    private val backupStatus = mutableStateOf("O backup ainda não foi testado.")
    private val navigationStatus = mutableStateOf("Navegação central ainda não foi utilizada.")
    private val biometricKeys = BiometricKeyManagement()
    private var pendingChallenge: ByteArray? = null

    private val biometricLauncher = registerForAuthenticationResult(
        object : AuthenticationResultCallback {
            override fun onAuthResult(result: AuthenticationResult) {
                when (result) {
                    is AuthenticationResult.Success -> completeBiometricOperation(result)
                    is AuthenticationResult.Error -> {
                        clearPendingChallenge()
                        biometricStatus.value = describeAuthenticationError(result.errorCode)
                    }
                    is AuthenticationResult.CustomFallbackSelected -> {
                        clearPendingChallenge()
                        biometricStatus.value = "A autenticação foi cancelada."
                    }
                }
            }

            override fun onAuthAttemptFailed() {
                biometricStatus.value = "Biometria não reconhecida. Tente novamente."
            }
        }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val scope = rememberCoroutineScope()
            val navController = rememberNavController()
            val navigationStateManager = remember(navController) {
                NavigationStateManager(NavControllerNavigationPort(navController), HOME_ROUTE)
            }
            val navigationRuntime = remember(navigationStateManager) {
                createNavigationRuntime(navigationStateManager)
            }
            val navigationCoordinator = navigationRuntime.coordinator
            val restorationTargetRoute = remember(navController) { mutableStateOf<String?>(null) }

            DisposableEffect(navigationStateManager, scope) {
                navigationStateManager.start(scope)
                onDispose { navigationStateManager.close() }
            }

            LaunchedEffect(navController, navigationRuntime) {
                val restoredRouteId = navController.currentBackStackEntryFlow.first()
                    .destination.route
                navigationRuntime.restorationCoordinator.restore(restoredRouteId)
                    .whenComplete { result, failure ->
                        Handler(Looper.getMainLooper()).post {
                            when {
                                failure != null -> {
                                    navigationStatus.value =
                                        "Restauração recusada: falha interna. Conteúdo permanece oculto."
                                }
                                result is NavigationRestorationResult.Resolved -> {
                                    restorationTargetRoute.value = result.destinationRouteId
                                    navigationStatus.value =
                                        "Restauração validada: ${result.destinationRouteId}."
                                }
                                result is NavigationRestorationResult.Rejected -> {
                                    navigationStatus.value =
                                        "Restauração recusada: ${result.reason}. Conteúdo permanece oculto."
                                }
                            }
                        }
                    }
            }

            LumiereTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NavHost(navController = navController, startDestination = HOME_ROUTE) {
                        composable(HOME_ROUTE) {
                            AccessControlledDestination(
                                contract = navigationRuntime.routes.getValue(HOME_ROUTE).contract,
                                accessGate = navigationRuntime.accessGate,
                                restorationReady = restorationTargetRoute.value == HOME_ROUTE
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(24.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("Lumière Life Manager")
                                    Button(
                                        onClick = {
                                            submitNavigation(
                                                navigationCoordinator,
                                                UNIVERSAL_FORM_PREVIEW_ROUTE,
                                                "open-public-form-preview"
                                            )
                                        },
                                        modifier = Modifier.padding(top = 24.dp)
                                    ) {
                                        Text("Pré-visualizar Formulário Universal")
                                    }
                                    Button(
                                        onClick = ::startBiometricCheck,
                                        modifier = Modifier.padding(top = 24.dp)
                                    ) {
                                        Text("Testar proteção biométrica")
                                    }
                                    Text(biometricStatus.value, modifier = Modifier.padding(top = 20.dp))
                                    Text(navigationStatus.value, modifier = Modifier.padding(top = 12.dp))
                                    Button(
                                        onClick = {
                                            backupStatus.value = "A criar e validar o backup..."
                                            scope.launch {
                                                try {
                                                    val app = application as LumiereApplication
                                                    val result = app.databaseBackupManager.createBackup()
                                                    backupStatus.value =
                                                        "Backup criado e validado.\n" +
                                                            "Ficheiro: ${result.file.name}\n" +
                                                            "Tamanho: ${result.sizeBytes} bytes\n" +
                                                            "SHA-256: ${result.sha256}"
                                                } catch (error: Exception) {
                                                    backupStatus.value =
                                                        "Falha no backup: " +
                                                            (error.message ?: "erro desconhecido")
                                                }
                                            }
                                        },
                                        modifier = Modifier.padding(top = 24.dp)
                                    ) {
                                        Text("Criar backup de teste")
                                    }
                                    Text(backupStatus.value, modifier = Modifier.padding(top = 16.dp))
                                }
                            }
                        }
                        composable(UNIVERSAL_FORM_PREVIEW_ROUTE) {
                            AccessControlledDestination(
                                contract = navigationRuntime.routes.getValue(UNIVERSAL_FORM_PREVIEW_ROUTE).contract,
                                accessGate = navigationRuntime.accessGate,
                                restorationReady = restorationTargetRoute.value == UNIVERSAL_FORM_PREVIEW_ROUTE
                            ) {
                                LumiereUniversalFormPreviewScreen(
                                    onBack = {
                                        submitNavigation(
                                            navigationCoordinator,
                                            HOME_ROUTE,
                                            "return-to-public-home"
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }


    private fun createNavigationRuntime(
        navigationStateManager: NavigationStateManager
    ): NavigationRuntime {
        val registry = RouteRegistry()
        val publicRoutes = listOf(
            NavigationRouteDefinition(
                contract = UniversalNavigationContract(
                    routeId = HOME_ROUTE,
                    destinationId = "global.home",
                    moduleId = "global",
                    destinationType = NavigationDestinationType.GLOBAL,
                    navigationLevel = NavigationLevel.L0,
                    accessRequirement = NavigationAccessRequirement(
                        level = NavigationLevel.L0,
                        authenticationRequired = false,
                        strongAuthenticationRequired = false
                    ),
                    returnPolicy = NavigationReturnPolicy.NO_RETURN,
                    restorationPolicy = NavigationRestorationPolicy.RESTORE_SAFE_ROOT
                )
            ),
            NavigationRouteDefinition(
                contract = UniversalNavigationContract(
                    routeId = UNIVERSAL_FORM_PREVIEW_ROUTE,
                    destinationId = "global.forms-preview",
                    moduleId = "global",
                    destinationType = NavigationDestinationType.GLOBAL,
                    navigationLevel = NavigationLevel.L0,
                    accessRequirement = NavigationAccessRequirement(
                        level = NavigationLevel.L0,
                        authenticationRequired = false,
                        strongAuthenticationRequired = false
                    ),
                    returnPolicy = NavigationReturnPolicy.RETURN_TO_ROOT,
                    restorationPolicy = NavigationRestorationPolicy.RESTORE_PARENT,
                    parentRouteId = HOME_ROUTE
                )
            )
        )
        val registration = registry.register(
            NavigationModuleManifest.create(moduleId = "global", routes = publicRoutes)
        )
        check(registration is ManifestRegistrationResult.Published) {
            "PUBLIC_ROUTE_MANIFEST_REJECTED"
        }

        val delegate = MainThreadNavigationCoordinatorPipeline(
            navigationStateManager = navigationStateManager,
            mainHandler = Handler(Looper.getMainLooper())
        )
        val accessGate = NavigationAccessGate(
            PublicRoutesOnlyNavigationAccessContextProvider()
        )
        val gatedPipeline = AccessGatedNavigationCoordinatorPipeline(
            delegate = delegate,
            accessGate = accessGate
        )
        val coordinator = UniversalNavigationCoordinator(
            destinationResolver = DestinationResolver(registry),
            pipeline = gatedPipeline
        )
        val restorationCoordinator = NavigationRestorationCoordinator(
            routeRegistry = registry,
            navigationCoordinator = coordinator,
            safeRootRouteId = HOME_ROUTE
        )
        return NavigationRuntime(
            coordinator = coordinator,
            accessGate = accessGate,
            restorationCoordinator = restorationCoordinator,
            routes = publicRoutes.associateBy { it.contract.routeId }
        )
    }

    private fun submitNavigation(
        coordinator: UniversalNavigationCoordinator,
        routeId: String,
        purpose: String
    ) {
        val request = UniversalNavigationRequest(
            requestId = UUID.randomUUID().toString(),
            routeId = routeId,
            requestedAtEpochMillis = System.currentTimeMillis(),
            purpose = purpose
        )
        coordinator.submit(request).whenComplete { result, failure ->
            Handler(Looper.getMainLooper()).post {
                navigationStatus.value = when {
                    failure != null -> "Navegação recusada: falha interna."
                    result?.outcome == app.lumiere.lifemanager.navigation.NavigationRequestOutcome.SUCCESS ->
                        "Navegação concluída pelo coordenador universal."
                    else -> "Navegação recusada: ${result?.outcome ?: "resultado indisponível"}."
                }
            }
        }
    }

    private fun startBiometricCheck() {
        val manager = BiometricManager.from(this)
        val availability = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
            biometricStatus.value = when (availability) {
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                    "Este dispositivo não possui hardware biométrico compatível."
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                    "O hardware biométrico está temporariamente indisponível."
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                    "Configure uma impressão digital ou outra biometria forte nas definições do Android."
                else -> "A biometria forte não está disponível neste momento."
            }
            return
        }

        clearPendingChallenge()
        val challenge = ByteArray(32)
        SecureRandom().nextBytes(challenge)
        pendingChallenge = challenge
        try {
            val cipher = biometricKeys.createAuthenticationCipher()
            val request = biometricRequest(title = "Confirmar identidade") {
                setSubtitle("Autorize esta operação protegida da Lumière.")
                setMinStrength(Biometric.Strength.Class3(BiometricPrompt.CryptoObject(cipher)))
            }
            biometricLauncher.launch(request)
        } catch (error: BiometricKeyInvalidatedException) {
            clearPendingChallenge()
            biometricStatus.value = "A chave biométrica foi invalidada. É necessária recuperação segura."
        } catch (error: BiometricKeyUnavailableException) {
            clearPendingChallenge()
            biometricStatus.value = "A chave biométrica está indisponível. Não foi substituída automaticamente."
        } catch (error: Exception) {
            clearPendingChallenge()
            biometricStatus.value = "Não foi possível preparar a autenticação biométrica."
        }
    }

    private fun describeAuthenticationError(code: Int): String = when (code) {
        BiometricPrompt.ERROR_USER_CANCELED,
        BiometricPrompt.ERROR_CANCELED,
        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> "Autenticação cancelada."
        BiometricPrompt.ERROR_LOCKOUT ->
            "Muitas tentativas. A biometria está temporariamente bloqueada."
        BiometricPrompt.ERROR_LOCKOUT_PERMANENT ->
            "A biometria está bloqueada. Desbloqueie o dispositivo e tente novamente."
        BiometricPrompt.ERROR_NO_BIOMETRICS -> "Nenhuma biometria está configurada no dispositivo."
        BiometricPrompt.ERROR_HW_NOT_PRESENT -> "O dispositivo não possui hardware biométrico compatível."
        BiometricPrompt.ERROR_HW_UNAVAILABLE -> "O hardware biométrico está temporariamente indisponível."
        BiometricPrompt.ERROR_TIMEOUT -> "A autenticação expirou. Tente novamente."
        else -> "A autenticação não foi concluída. Código: $code."
    }

    private fun completeBiometricOperation(result: AuthenticationResult.Success) {
        val challenge = pendingChallenge
        pendingChallenge = null
        if (challenge == null) {
            biometricStatus.value = "Não foi possível validar a operação. Repita o processo."
            return
        }
        try {
            val cipher = result.crypto?.cipher
                ?: throw IllegalStateException("Operação criptográfica ausente.")
            val proof = cipher.doFinal(challenge)
            biometricStatus.value = if (proof.isNotEmpty()) {
                "Biometria confirmada. Operação criptográfica concluída."
            } else {
                "A operação criptográfica não foi concluída."
            }
            proof.fill(0)
        } catch (error: Exception) {
            biometricStatus.value = "A autenticação ocorreu, mas a operação protegida falhou."
        } finally {
            challenge.fill(0)
        }
    }

    private fun clearPendingChallenge() {
        pendingChallenge?.fill(0)
        pendingChallenge = null
    }

    override fun onDestroy() {
        clearPendingChallenge()
        super.onDestroy()
    }
}
