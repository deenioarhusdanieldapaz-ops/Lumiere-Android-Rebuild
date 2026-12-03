package app.lumiere.lifemanager.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class BiometricKeyUnavailableException(
    cause: Throwable
) : IllegalStateException(
    "A chave biométrica não está disponível.",
    cause
)

class BiometricKeyInvalidatedException(
    cause: Throwable
) : IllegalStateException(
    "A chave biométrica foi invalidada.",
    cause
)

/**
 * Chave independente da chave mestra de proteção dos envelopes.
 *
 * Exige biometria forte em cada operação criptográfica.
 * A invalidação por alteração das biometrias é intencional.
 */
class BiometricKeyManagement(
    private val alias: String = "lumiere.biometric.auth.v1"
) {
    fun createAuthenticationCipher(): Cipher {
        val key = getOrCreateKey()

        return try {
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, key)
            }
        } catch (error: android.security.keystore.KeyPermanentlyInvalidatedException) {
            throw BiometricKeyInvalidatedException(error)
        } catch (error: UnrecoverableKeyException) {
            throw BiometricKeyUnavailableException(error)
        }
    }

    private fun createNewKey(): SecretKey {
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )

        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(
                0,
                KeyProperties.AUTH_BIOMETRIC_STRONG
            )
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        generator.init(builder.build())
        return generator.generateKey()
    }

    private fun getOrCreateKey(): SecretKey {
        val store = loadKeyStore()

        if (store.containsAlias(alias)) {
            return try {
                store.getKey(alias, null) as? SecretKey
                    ?: throw BiometricKeyUnavailableException(
                        IllegalStateException("Tipo de chave inesperado.")
                    )
            } catch (error: android.security.keystore.KeyPermanentlyInvalidatedException) {
                throw BiometricKeyInvalidatedException(error)
            } catch (error: UnrecoverableKeyException) {
                throw BiometricKeyUnavailableException(error)
            }
        }

        return createNewKey()
    }

    private fun loadKeyStore(): KeyStore {
        return KeyStore.getInstance(ANDROID_KEYSTORE).apply {
            load(null)
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
