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
 * Gestão versionada das chaves mestras.
 *
 * A criação é explícita. Uma chave ausente nunca deve ser
 * interpretada como autorização para substituir uma chave antiga.
 *
 * Não disponibiliza eliminação até existir um registo persistente
 * e verificável de todas as dependências dos envelopes.
 */
class KeyManagement(
    private val aliasPrefix: String = "lumiere.master.wrap"
) {
    fun createMasterKey(version: Int = 1): SecretKey {
        require(version >= 1) { "Versão de chave inválida." }

        val alias = aliasFor(version)
        val store = loadKeyStore()

        check(!store.containsAlias(alias)) {
            "Esta versão já existe. Não será substituída."
        }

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

        val generatedKey = generator.generateKey()
        Aes256KeyValidator.requireAes256(generatedKey)
        return generatedKey
    }

    fun getExistingMasterKey(version: Int = 1): SecretKey? {
        require(version >= 1) { "Versão de chave inválida." }

        val alias = aliasFor(version)
        val store = loadKeyStore()

        if (!store.containsAlias(alias)) return null

        val key = try {
            store.getKey(alias, null) as? SecretKey
                ?: throw MasterKeyUnavailableException(
                    alias,
                    IllegalStateException("Tipo de chave inesperado.")
                )
        } catch (error: UnrecoverableKeyException) {
            throw MasterKeyUnavailableException(alias, error)
        }

        return try {
            Aes256KeyValidator.requireAes256(key)
            key
        } catch (error: IllegalArgumentException) {
            throw MasterKeyUnavailableException(alias, error)
        }
    }

    fun hasMasterKey(version: Int = 1): Boolean {
        require(version >= 1) { "Versão de chave inválida." }
        return loadKeyStore().containsAlias(aliasFor(version))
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
