package app.lumiere.lifemanager.security

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.biometric.registerForAuthenticationResult
import app.lumiere.lifemanager.cards.domain.CardPrivacyLevel
import java.security.SecureRandom

/**
 * Base activity for screens that open L2/L3 content.
 *
 * Call openClassifiedContent for every opening. The callback that renders or
 * releases protected data runs only after a fresh strong-biometric operation
 * succeeds. No authenticated session is cached or reused.
 */
abstract class ProtectedContentActivity : ComponentActivity() {
    private val biometricKeys = BiometricKeyManagement()
    private var pendingChallenge: ByteArray? = null
    private var authorizedCallback: (() -> Unit)? = null
    private var deniedCallback: ((String) -> Unit)? = null
    private var activePrivacyLevel: CardPrivacyLevel = CardPrivacyLevel.L0

    private val biometricLauncher = registerForAuthenticationResult(
        object : AuthenticationResultCallback {
            override fun onAuthResult(result: AuthenticationResult) {
                when (result) {
                    is AuthenticationResult.Success -> completeAuthentication(result)
                    is AuthenticationResult.Error -> deny(
                        "A autenticação não foi concluída."
                    )
                    is AuthenticationResult.CustomFallbackSelected -> deny(
                        "A autenticação foi cancelada."
                    )
                }
            }

            override fun onAuthAttemptFailed() {
                // A tentativa falhou; o diálogo pode permitir nova tentativa.
                // Nenhum conteúdo é libertado.
            }
        }
    )

    protected fun openClassifiedContent(
        level: CardPrivacyLevel,
        onAuthorized: () -> Unit,
        onDenied: (String) -> Unit
    ) {
        clearPendingOperation()
        activePrivacyLevel = level
        SensitiveWindowProtection.apply(window, level)

        if (!SensitiveContentAccessPolicy.requiresAuthentication(level)) {
            onAuthorized()
            return
        }

        authorizedCallback = onAuthorized
        deniedCallback = onDenied

        val availability = BiometricManager.from(this).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG
        )
        if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
            deny("A biometria forte não está disponível. O conteúdo permanece bloqueado.")
            return
        }

        val challenge = ByteArray(32)
        SecureRandom().nextBytes(challenge)
        pendingChallenge = challenge

        try {
            val cipher = biometricKeys.createAuthenticationCipher()
            val request = biometricRequest(title = "Confirmar identidade") {
                setSubtitle("Autorize a abertura deste conteúdo protegido.")
                setMinStrength(
                    Biometric.Strength.Class3(
                        BiometricPrompt.CryptoObject(cipher)
                    )
                )
            }
            biometricLauncher.launch(request)
        } catch (_: BiometricKeyInvalidatedException) {
            deny("A chave biométrica foi invalidada. O conteúdo permanece bloqueado.")
        } catch (_: BiometricKeyUnavailableException) {
            deny("A chave biométrica está indisponível. O conteúdo permanece bloqueado.")
        } catch (_: Exception) {
            deny("Não foi possível iniciar a autenticação. O conteúdo permanece bloqueado.")
        }
    }

    private fun completeAuthentication(result: AuthenticationResult.Success) {
        val challenge = pendingChallenge
        val callback = authorizedCallback
        pendingChallenge = null
        authorizedCallback = null

        if (challenge == null || callback == null) {
            challenge?.fill(0)
            deny("A autorização expirou. O conteúdo permanece bloqueado.")
            return
        }

        try {
            val cipher = result.crypto?.cipher
                ?: throw IllegalStateException("Prova criptográfica ausente.")
            val proof = cipher.doFinal(challenge)
            val valid = proof.isNotEmpty() &&
                SensitiveContentAccessPolicy.mayDisplay(
                    activePrivacyLevel,
                    authenticatedForThisOpening = true
                )
            proof.fill(0)

            if (valid) {
                deniedCallback = null
                callback()
            } else {
                deny("A autorização não pôde ser validada. O conteúdo permanece bloqueado.")
            }
        } catch (_: Exception) {
            deny("A autenticação não autorizou a abertura. O conteúdo permanece bloqueado.")
        } finally {
            challenge.fill(0)
        }
    }

    private fun deny(reason: String) {
        clearPendingChallenge()
        authorizedCallback = null
        val callback = deniedCallback
        deniedCallback = null
        callback?.invoke(reason)
    }

    private fun clearPendingChallenge() {
        pendingChallenge?.fill(0)
        pendingChallenge = null
    }

    private fun clearPendingOperation() {
        clearPendingChallenge()
        authorizedCallback = null
        deniedCallback = null
    }

    override fun onPause() {
        super.onPause()
        if (SensitiveContentAccessPolicy.requiresSecureWindow(activePrivacyLevel)) {
            SensitiveWindowProtection.apply(window, activePrivacyLevel)
        }
    }

    override fun onDestroy() {
        clearPendingOperation()
        super.onDestroy()
    }
}
