package app.lumiere.lifemanager.security

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Registo persistente de um envelope de chave.
 * Contém apenas a chave de dados cifrada, nunca a chave mestra.
 */
@Entity(
    tableName = "security_keys",
    indices = [
        Index(value = ["wrappingKeyVersion"]),
        Index(value = ["purpose", "status"])
    ]
)
data class SecurityKeyEntity(
    @PrimaryKey
    val keyId: String,
    val formatVersion: Int,
    val wrappingKeyVersion: Int,
    val purpose: String,
    val nonce: ByteArray,
    val encryptedKey: ByteArray,
    val status: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long
)
