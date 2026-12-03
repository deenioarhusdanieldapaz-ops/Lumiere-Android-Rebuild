package app.lumiere.lifemanager.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class MasterKeyUnavailableException(
    alias: String,
    cause: Throwable
) : IllegalStateException(
    "A chave mestra não está disponível: $alias",
    cause
)

/**
 * Gere versões da chave mestra no Android Keystore.
 * As chaves não são exportadas pela aplicação.
 */
class KeyManagement(
    private val aliasPrefix: String = "lumiere.master.wrap"
) {
    fun getOrCreateMasterKey(version: Int = 1): SecretKey {
        require(version >= 1) { "Versão de chave inválida." }

        getExistingMasterKey(version)?.let { return it }

        val alias = aliasFor(version)
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )

        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or
                    KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(
                    KeyProperties.ENCRYPTION_PADDING_NONE
                )
                .setRandomizedEncryptionRequired(true)
                .build()
        )

        return generator.generateKey()
    }

    fun getExistingMasterKey(version: Int = 1): SecretKey? {
        require(version >= 1) { "Versão de chave inválida." }

        val alias = aliasFor(version)
        val store = loadKeyStore()

        if (!store.containsAlias(alias)) return null

        return try {
            store.getKey(alias, null) as? SecretKey
                ?: throw MasterKeyUnavailableException(
                    alias,
                    IllegalStateException("Tipo de chave inesperado.")
                )
        } catch (error: UnrecoverableKeyException) {
            throw MasterKeyUnavailableException(alias, error)
        }
    }

    /**
     * Só deve ser usado depois de confirmar que nenhum envelope
     * ou dado ainda depende desta versão.
     */
    fun deleteMasterKey(version: Int) {
        require(version >= 1) { "Versão de chave inválida." }

        val store = loadKeyStore()
        val alias = aliasFor(version)

        if (store.containsAlias(alias)) {
            store.deleteEntry(alias)
        }
    }

    private fun aliasFor(version: Int): String {
        return "$aliasPrefix.v$version"
    }

    private fun loadKeyStore(): KeyStore {
        return KeyStore.getInstance(ANDROID_KEYSTORE).apply {
            load(null)
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}
