package app.lumiere.lifemanager

import android.os.Bundle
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
import app.lumiere.lifemanager.navigation.NavigationOperation
import app.lumiere.lifemanager.navigation.NavigationStateManager
import app.lumiere.lifemanager.security.BiometricKeyInvalidatedException
import app.lumiere.lifemanager.security.BiometricKeyManagement
import app.lumiere.lifemanager.security.BiometricKeyUnavailableException
import app.lumiere.lifemanager.ui.theme.LumiereTheme
import java.security.SecureRandom
import kotlinx.coroutines.launch

private const val HOME_ROUTE = "global:home"
private const val UNIVERSAL_FORM_PREVIEW_ROUTE = "global:forms-preview"

class MainActivity : ComponentActivity() {
    private val biometricStatus = mutableStateOf("A proteção biométrica ainda não foi testada.")
    private val backupStatus = mutableStateOf("O backup ainda não foi testado.")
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

            DisposableEffect(navigationStateManager, scope) {
                navigationStateManager.start(scope)
                onDispose { navigationStateManager.close() }
            }

            LumiereTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NavHost(navController = navController, startDestination = HOME_ROUTE) {
                        composable(HOME_ROUTE) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("Lumière Life Manager")
                                Button(
                                    onClick = {
                                        navigationStateManager.execute(
                                            NavigationOperation.PUSH,
                                            route = UNIVERSAL_FORM_PREVIEW_ROUTE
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
                        composable(UNIVERSAL_FORM_PREVIEW_ROUTE) {
                            LumiereUniversalFormPreviewScreen(
                                onBack = {
                                    navigationStateManager.execute(
                                        operation = NavigationOperation.POP_TO,
                                        targetRoute = HOME_ROUTE
                                    )
                                }
                            )
                        }
                    }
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
