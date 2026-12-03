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
            // O Android Keystore gera o nonce quando a chave exige
            // cifragem aleatória. Nunca fornecemos o IV manualmente.
            cipher.init(Cipher.ENCRYPT_MODE, masterKey)

            val nonce = cipher.iv.copyOf()
            require(nonce.size == NONCE_SIZE_BYTES) {
                "O Keystore devolveu um nonce com tamanho inesperado."
            }

            cipher.updateAAD(keyAad(keyId))
            val encryptedKey = cipher.doFinal(rawDataKey)
            val dataKey = SecretKeySpec(rawDataKey, "AES")

            return GeneratedDataKey(
                keyId = keyId,
                key = dataKey,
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
     * O identificador da chave de dados permanece inalterado.
     */
    fun rewrap(
        envelope: WrappedKeyEnvelope,
        oldMasterKey: SecretKey,
        newMasterKey: SecretKey
    ): WrappedKeyEnvelope {
        val dataKey = unwrap(envelope, oldMasterKey)
        val rawDataKey = dataKey.encoded
            ?: throw IllegalStateException(
                "A chave de dados não pode ser exportada para rotação."
            )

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

        try {
            require(rawDataKey.size == KEY_SIZE_BYTES) {
                "Tamanho da chave de dados inválido."
            }
            return SecretKeySpec(rawDataKey, "AES")
        } finally {
            rawDataKey.fill(0)
        }
    }

    private fun keyAad(keyId: String): ByteArray {
        return "lumiere:data-key:v$FORMAT_VERSION:$keyId"
            .toByteArray(StandardCharsets.UTF_8)
    }
}
