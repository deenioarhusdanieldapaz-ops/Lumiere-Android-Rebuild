package app.lumiere.lifemanager.forms.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "form_drafts",
    indices = [
        Index(value = ["moduleId", "status", "updatedAtEpochMillis"]),
        Index(value = ["expiresAtEpochMillis", "status"])
    ]
)
data class FormDraftEntity(
    @PrimaryKey val draftId: String,
    val moduleId: String,
    val formId: String,
    val schemaVersion: Int,
    val mode: String,
    val privacyLevel: String,
    val keyId: String,
    val payloadFormatVersion: Int,
    val nonce: ByteArray,
    val ciphertext: ByteArray,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
    val status: String
)
