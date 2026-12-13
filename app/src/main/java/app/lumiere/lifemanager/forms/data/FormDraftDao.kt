package app.lumiere.lifemanager.forms.data

import androidx.room.Dao
import androidx.room.Query

@Dao
interface FormDraftDao {
    @Query("SELECT * FROM form_drafts WHERE draftId = :draftId LIMIT 1")
    suspend fun findByIdForWrite(draftId: String): FormDraftEntity?

    @Query("""
        SELECT * FROM form_drafts
        WHERE draftId = :draftId AND moduleId = :moduleId AND formId = :formId
        LIMIT 1
    """)
    suspend fun findByIdentity(
        draftId: String,
        moduleId: String,
        formId: String
    ): FormDraftEntity?

    @Query("""
        SELECT * FROM form_drafts
        WHERE moduleId = :moduleId AND status IN ('ACTIVE', 'EXPIRED')
        ORDER BY updatedAtEpochMillis DESC
        LIMIT :limit
    """)
    suspend fun listForModule(moduleId: String, limit: Int): List<FormDraftEntity>

    /**
     * Inserts only ACTIVE drafts. The SQL predicate prevents callers from creating
     * a SUBMITTED record through the DAO; a conflicting ID is never replaced.
     */
    @Query("""
        INSERT OR IGNORE INTO form_drafts (
            draftId, moduleId, formId, schemaVersion, mode, privacyLevel,
            keyId, payloadFormatVersion, nonce, ciphertext, createdAtEpochMillis,
            updatedAtEpochMillis, expiresAtEpochMillis, status
        )
        SELECT
            :draftId, :moduleId, :formId, :schemaVersion, :mode, :privacyLevel,
            :keyId, :payloadFormatVersion, :nonce, :ciphertext, :createdAtEpochMillis,
            :updatedAtEpochMillis, :expiresAtEpochMillis, :status
        WHERE :status = 'ACTIVE'
    """)
    suspend fun insertActiveIfAbsent(
        draftId: String,
        moduleId: String,
        formId: String,
        schemaVersion: Int,
        mode: String,
        privacyLevel: String,
        keyId: String,
        payloadFormatVersion: Int,
        nonce: ByteArray,
        ciphertext: ByteArray,
        createdAtEpochMillis: Long,
        updatedAtEpochMillis: Long,
        expiresAtEpochMillis: Long,
        status: String
    ): Long

    /**
     * Compare-and-set update. The previous timestamp, nonce and ciphertext identify
     * the exact snapshot that was read. A concurrent update, expiry or discard makes
     * this statement affect zero rows.
     */
    @Query("""
        UPDATE form_drafts
        SET schemaVersion = :schemaVersion,
            mode = :mode,
            privacyLevel = :privacyLevel,
            keyId = :keyId,
            payloadFormatVersion = :payloadFormatVersion,
            nonce = :nonce,
            ciphertext = :ciphertext,
            updatedAtEpochMillis = :updatedAtEpochMillis,
            expiresAtEpochMillis = :expiresAtEpochMillis
        WHERE draftId = :draftId
          AND moduleId = :moduleId
          AND formId = :formId
          AND status = 'ACTIVE'
          AND expiresAtEpochMillis > :nowEpochMillis
          AND createdAtEpochMillis = :expectedCreatedAtEpochMillis
          AND updatedAtEpochMillis = :expectedUpdatedAtEpochMillis
          AND keyId = :expectedKeyId
          AND nonce = :expectedNonce
          AND ciphertext = :expectedCiphertext
    """)
    suspend fun updateIfUnchanged(
        draftId: String,
        moduleId: String,
        formId: String,
        schemaVersion: Int,
        mode: String,
        privacyLevel: String,
        keyId: String,
        payloadFormatVersion: Int,
        nonce: ByteArray,
        ciphertext: ByteArray,
        updatedAtEpochMillis: Long,
        expiresAtEpochMillis: Long,
        nowEpochMillis: Long,
        expectedCreatedAtEpochMillis: Long,
        expectedUpdatedAtEpochMillis: Long,
        expectedKeyId: String,
        expectedNonce: ByteArray,
        expectedCiphertext: ByteArray
    ): Int

    @Query("""
        UPDATE form_drafts
        SET status = 'EXPIRED', updatedAtEpochMillis = :nowEpochMillis
        WHERE status = 'ACTIVE' AND expiresAtEpochMillis <= :nowEpochMillis
    """)
    suspend fun expireDue(nowEpochMillis: Long): Int

    @Query("""
        DELETE FROM form_drafts
        WHERE draftId = :draftId AND moduleId = :moduleId AND formId = :formId
    """)
    suspend fun deleteExplicitly(draftId: String, moduleId: String, formId: String): Int
}
