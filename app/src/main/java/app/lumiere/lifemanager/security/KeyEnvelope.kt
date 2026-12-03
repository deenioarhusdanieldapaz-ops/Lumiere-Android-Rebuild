package app.lumiere.lifemanager.security

import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class WrappedKeyEnvelope(
    val formatVersion: Int,
    val keyId: String,
    val nonce: ByteArray,
    val encryptedKey: ByteArray
)

data class GeneratedDataKey(
    val keyId: String,
    val key: SecretKey,
    val envelope: WrappedKeyEnvelope
)

/**
 * Cria chaves AES independentes e protege-as com a chave mestra.
 */
object KeyEnvelope {
    private const val FORMAT_VERSION = 1
    private const val KEY_SIZE_BYTES = 32
    private const val NONCE_SIZE_BYTES = 12
    private const val TAG_SIZE_BITS = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private val random = SecureRandom()

    fun create(masterKey: SecretKey): GeneratedDataKey {
        val rawDataKey = ByteArray(KEY_SIZE_BYTES)
        random.nextBytes(rawDataKey)

        try {
            val keyId = UUID.randomUUID().toString()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, masterKey)

            val nonce = cipher.iv.copyOf()
            require(nonce.size == NONCE_SIZE_BYTES) {
                "O Keystore devolveu um nonce com tamanho inesperado."
            }

            cipher.updateAAD(keyAad(keyId))
            val encryptedKey = cipher.doFinal(rawDataKey)

            return GeneratedDataKey(
                keyId = keyId,
                key = SecretKeySpec(rawDataKey, "AES"),
                envelope = WrappedKeyEnvelope(
                    formatVersion = FORMAT_VERSION,
                    keyId = keyId,
                    nonce = nonce,
                    encryptedKey = encryptedKey
                )
            )
        } finally {
            rawDataKey.fill(0)
        }
    }

    /**
     * Reprotege a mesma chave de dados com uma nova chave mestra.
     * Evita criar uma SecretKeySpec intermédia durante a rotação.
     */
    fun rewrap(
        envelope: WrappedKeyEnvelope,
        oldMasterKey: SecretKey,
        newMasterKey: SecretKey
    ): WrappedKeyEnvelope {
        val rawDataKey = unwrapRaw(envelope, oldMasterKey)

        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, newMasterKey)

            val nonce = cipher.iv.copyOf()
            require(nonce.size == NONCE_SIZE_BYTES) {
                "O Keystore devolveu um nonce com tamanho inesperado."
            }

            cipher.updateAAD(keyAad(envelope.keyId))

            return envelope.copy(
                nonce = nonce,
                encryptedKey = cipher.doFinal(rawDataKey)
            )
        } finally {
            rawDataKey.fill(0)
        }
    }

    fun unwrap(
        envelope: WrappedKeyEnvelope,
        masterKey: SecretKey
    ): SecretKey {
        val rawDataKey = unwrapRaw(envelope, masterKey)

        try {
            return SecretKeySpec(rawDataKey, "AES")
        } finally {
            rawDataKey.fill(0)
        }
    }

    private fun unwrapRaw(
        envelope: WrappedKeyEnvelope,
        masterKey: SecretKey
    ): ByteArray {
        require(envelope.formatVersion == FORMAT_VERSION) {
            "Versão de envelope não suportada."
        }
        require(envelope.keyId.isNotBlank() && envelope.keyId.length <= 128) {
            "Identificador de chave inválido."
        }
        require(envelope.nonce.size == NONCE_SIZE_BYTES) {
            "Nonce do envelope inválido."
        }
        require(envelope.encryptedKey.size >= 16) {
            "Chave protegida inválida."
        }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            masterKey,
            GCMParameterSpec(TAG_SIZE_BITS, envelope.nonce)
        )
        cipher.updateAAD(keyAad(envelope.keyId))

        val rawDataKey = cipher.doFinal(envelope.encryptedKey)

        if (rawDataKey.size != KEY_SIZE_BYTES) {
            rawDataKey.fill(0)
            throw IllegalArgumentException(
                "Tamanho da chave de dados inválido."
            )
        }

        return rawDataKey
    }

    private fun keyAad(keyId: String): ByteArray {
        return "lumiere:data-key:v$FORMAT_VERSION:$keyId"
            .toByteArray(StandardCharsets.UTF_8)
    }
}
