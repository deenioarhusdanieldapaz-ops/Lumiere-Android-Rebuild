package app.lumiere.lifemanager.forms.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface FormDraftDao {
    /** Internal collision check before save; callers must verify the stored identity. */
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(entity: FormDraftEntity)

    @Query("""
        UPDATE form_drafts
        SET status = 'EXPIRED', updatedAtEpochMillis = :nowEpochMillis
        WHERE status = 'ACTIVE' AND expiresAtEpochMillis <= :nowEpochMillis
    """)
    suspend fun expireDue(nowEpochMillis: Long): Int

    @Query("""
        UPDATE form_drafts
        SET status = 'SUBMITTED', updatedAtEpochMillis = :nowEpochMillis
        WHERE draftId = :draftId
          AND moduleId = :moduleId
          AND formId = :formId
          AND status = 'ACTIVE'
    """)
    suspend fun markSubmitted(
        draftId: String,
        moduleId: String,
        formId: String,
        nowEpochMillis: Long
    ): Int

    @Query("""
        DELETE FROM form_drafts
        WHERE draftId = :draftId AND moduleId = :moduleId AND formId = :formId
    """)
    suspend fun deleteExplicitly(draftId: String, moduleId: String, formId: String): Int
}
