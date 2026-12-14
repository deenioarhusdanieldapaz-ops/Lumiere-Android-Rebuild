package app.lumiere.lifemanager.security

import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val DEFAULT_LEGACY_UNBOUND_PURPOSE = "legacy_unbound"

data class WrappedKeyEnvelope(
    val formatVersion: Int,
    val keyId: String,
    val wrappingKeyVersion: Int,
    val purpose: String = DEFAULT_LEGACY_UNBOUND_PURPOSE,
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
    private const val LEGACY_FORMAT_VERSION = 1
    private const val FORMAT_VERSION = 2
    const val LEGACY_UNBOUND_PURPOSE = DEFAULT_LEGACY_UNBOUND_PURPOSE
    private const val KEY_SIZE_BYTES = 32
    private const val NONCE_SIZE_BYTES = 12
    private const val TAG_SIZE_BITS = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private val random = SecureRandom()

    fun create(
        masterKey: SecretKey,
        masterKeyVersion: Int = 1,
        purpose: String = LEGACY_UNBOUND_PURPOSE
    ): GeneratedDataKey {
        require(purpose.isNotBlank() && purpose.length <= 64) {
            "Finalidade da chave inválida."
        }
        require(masterKeyVersion >= 1) {
            "Versão da chave mestra inválida."
        }
        Aes256KeyValidator.requireAes256(masterKey)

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

            cipher.updateAAD(keyAad(keyId, masterKeyVersion, purpose))
            val encryptedKey = cipher.doFinal(rawDataKey)

            return GeneratedDataKey(
                keyId = keyId,
                key = SecretKeySpec(rawDataKey, "AES"),
                envelope = WrappedKeyEnvelope(
                    formatVersion = FORMAT_VERSION,
                    keyId = keyId,
                    wrappingKeyVersion = masterKeyVersion,
                    purpose = purpose,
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
        newMasterKey: SecretKey,
        newMasterKeyVersion: Int
    ): WrappedKeyEnvelope {
        require(newMasterKeyVersion >= 1) {
            "Versão da nova chave mestra inválida."
        }
        Aes256KeyValidator.requireAes256(oldMasterKey)
        Aes256KeyValidator.requireAes256(newMasterKey)

        val rawDataKey = unwrapRaw(envelope, oldMasterKey)

        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, newMasterKey)

            val nonce = cipher.iv.copyOf()
            require(nonce.size == NONCE_SIZE_BYTES) {
                "O Keystore devolveu um nonce com tamanho inesperado."
            }

            cipher.updateAAD(keyAad(envelope.keyId, newMasterKeyVersion, envelope.purpose))

            return envelope.copy(
                formatVersion = FORMAT_VERSION,
                wrappingKeyVersion = newMasterKeyVersion,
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
        Aes256KeyValidator.requireAes256(masterKey)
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
        Aes256KeyValidator.requireAes256(masterKey)

        require(envelope.formatVersion == LEGACY_FORMAT_VERSION || envelope.formatVersion == FORMAT_VERSION) {
            "Versão de envelope não suportada."
        }
        if (envelope.formatVersion == FORMAT_VERSION) {
            require(envelope.purpose.isNotBlank() && envelope.purpose.length <= 64) {
                "Finalidade do envelope inválida."
            }
        }
        require(envelope.keyId.isNotBlank() && envelope.keyId.length <= 128) {
            "Identificador de chave inválido."
        }
        require(envelope.wrappingKeyVersion >= 1) {
            "Versão da chave mestra inválida."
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
        cipher.updateAAD(
            if (envelope.formatVersion == LEGACY_FORMAT_VERSION) {
                legacyKeyAad(envelope.keyId, envelope.wrappingKeyVersion)
            } else {
                keyAad(envelope.keyId, envelope.wrappingKeyVersion, envelope.purpose)
            }
        )

        val rawDataKey = cipher.doFinal(envelope.encryptedKey)

        if (rawDataKey.size != KEY_SIZE_BYTES) {
            rawDataKey.fill(0)
            throw IllegalArgumentException(
                "Tamanho da chave de dados inválido."
            )
        }

        return rawDataKey
    }

    private fun legacyKeyAad(keyId: String, masterKeyVersion: Int): ByteArray =
        "lumiere:data-key:v$LEGACY_FORMAT_VERSION:$masterKeyVersion:$keyId"
            .toByteArray(StandardCharsets.UTF_8)

    private fun keyAad(keyId: String, masterKeyVersion: Int, purpose: String): ByteArray =
        "lumiere:data-key:v$FORMAT_VERSION:$masterKeyVersion:$keyId:$purpose"
            .toByteArray(StandardCharsets.UTF_8)

}
