package app.lumiere.lifemanager.security

import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class EncryptedPayload(
    val formatVersion: Int,
    val keyId: String,
    val nonce: ByteArray,
    val ciphertext: ByteArray
)

/** Cifragem autenticada de dados com AES-256-GCM. */
object CryptoEngine {
    const val FORMAT_VERSION = 1
    private const val NONCE_SIZE_BYTES = 12
    private const val TAG_SIZE_BITS = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val MAX_AUTHENTICATED_CONTEXT_BYTES = 4096

    fun encrypt(
        plainText: ByteArray,
        dataKey: SecretKey,
        keyId: String,
        authenticatedContext: ByteArray = byteArrayOf()
    ): EncryptedPayload {
        require(keyId.isNotBlank() && keyId.length <= 128) {
            "Identificador de chave inválido."
        }
        require(authenticatedContext.size <= MAX_AUTHENTICATED_CONTEXT_BYTES)
        Aes256KeyValidator.requireAes256(dataKey)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, dataKey)
        val nonce = cipher.iv.copyOf()
        require(nonce.size == NONCE_SIZE_BYTES) {
            "O fornecedor criptográfico devolveu um nonce inválido."
        }
        cipher.updateAAD(dataAad(keyId))
        if (authenticatedContext.isNotEmpty()) cipher.updateAAD(authenticatedContext)

        return EncryptedPayload(
            formatVersion = FORMAT_VERSION,
            keyId = keyId,
            nonce = nonce,
            ciphertext = cipher.doFinal(plainText)
        )
    }

    fun decrypt(
        payload: EncryptedPayload,
        dataKey: SecretKey,
        expectedKeyId: String,
        authenticatedContext: ByteArray = byteArrayOf()
    ): ByteArray {
        Aes256KeyValidator.requireAes256(dataKey)
        require(payload.formatVersion == FORMAT_VERSION) {
            "Versão de conteúdo não suportada."
        }
        require(
            payload.keyId.isNotBlank() &&
                payload.keyId.length <= 128 &&
                expectedKeyId.isNotBlank() &&
                expectedKeyId.length <= 128
        ) {
            "Identificador de chave inválido."
        }
        require(payload.keyId == expectedKeyId) {
            "A chave indicada não corresponde ao conteúdo."
        }
        require(payload.nonce.size == NONCE_SIZE_BYTES) {
            "Nonce inválido."
        }
        require(payload.ciphertext.size >= 16) {
            "Conteúdo cifrado inválido."
        }
        require(authenticatedContext.size <= MAX_AUTHENTICATED_CONTEXT_BYTES)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            dataKey,
            GCMParameterSpec(TAG_SIZE_BITS, payload.nonce)
        )
        cipher.updateAAD(dataAad(payload.keyId))
        if (authenticatedContext.isNotEmpty()) cipher.updateAAD(authenticatedContext)
        return cipher.doFinal(payload.ciphertext)
    }

    private fun dataAad(keyId: String): ByteArray =
        "lumiere:data:v$FORMAT_VERSION:$keyId".toByteArray(StandardCharsets.UTF_8)
}
