package app.lumiere.lifemanager.security

import android.security.keystore.KeyInfo
import java.security.GeneralSecurityException
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory

/**
 * Valida chaves AES-256 sem exportar chaves protegidas pelo Android Keystore.
 */
object Aes256KeyValidator {

    fun requireAes256(key: SecretKey) {
        require(key.algorithm.equals("AES", ignoreCase = true)) {
            "A chave deve utilizar o algoritmo AES."
        }

        val encoded = key.encoded

        if (encoded != null) {
            require(encoded.size == KEY_SIZE_BYTES) {
                "A chave AES deve possuir 256 bits."
            }
            return
        }

        val keyInfo = try {
            SecretKeyFactory.getInstance(
                "AES",
                ANDROID_KEYSTORE
            ).getKeySpec(key, KeyInfo::class.java) as KeyInfo
        } catch (error: GeneralSecurityException) {
            throw IllegalArgumentException(
                "Não foi possível validar os metadados da chave protegida.",
                error
            )
        } catch (error: RuntimeException) {
            throw IllegalArgumentException(
                "Não foi possível validar a chave protegida.",
                error
            )
        }

        require(keyInfo.keySize == KEY_SIZE_BITS) {
            "A chave protegida deve possuir 256 bits."
        }
    }

    private const val KEY_SIZE_BYTES = 32
    private const val KEY_SIZE_BITS = 256
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
}
