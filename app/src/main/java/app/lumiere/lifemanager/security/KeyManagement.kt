package app.lumiere.lifemanager.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Gere a chave mestra dentro do Android Keystore.
 * A chave privada nunca é exportada pela aplicação.
 */
class KeyManagement(
    private val alias: String = "lumiere.master.wrap.v1"
) {
    fun getOrCreateMasterKey(): SecretKey {
        val store = loadKeyStore()

        if (store.containsAlias(alias)) {
            return store.getKey(alias, null) as SecretKey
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

        return generator.generateKey()
    }

    fun getExistingMasterKey(): SecretKey? {
        val store = loadKeyStore()
        if (!store.containsAlias(alias)) return null
        return store.getKey(alias, null) as SecretKey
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
