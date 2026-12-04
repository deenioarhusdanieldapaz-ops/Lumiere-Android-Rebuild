package app.lumiere.lifemanager.security

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Estado durável de uma operação de rotação.
 * O cursor permite retomar o processamento após uma interrupção.
 */
@Entity(
    tableName = "key_rotations",
    indices = [
        Index(value = ["status"]),
        Index(value = ["sourceVersion", "targetVersion"])
    ]
)
data class KeyRotationEntity(
    @PrimaryKey
    val operationId: String,
    val sourceVersion: Int,
    val targetVersion: Int,
    val status: String,
    val totalEnvelopeCount: Int,
    val processedEnvelopeCount: Int,
    val startedAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val lastProcessedKeyId: String? = null,
    val lastErrorCode: String? = null
)
