package app.lumiere.lifemanager.actions

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
abstract class ActionApprovalDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(entity: ActionApprovalEntity)

    @Query("SELECT * FROM action_approvals WHERE approvalId = :id LIMIT 1")
    abstract suspend fun get(id: String): ActionApprovalEntity?

    @Query("""
        UPDATE action_approvals
        SET status = :newStatus, approvedAtEpochMillis = :approvedAt
        WHERE approvalId = :id AND status = :expectedStatus
    """)
    abstract suspend fun compareAndSet(
        id: String,
        expectedStatus: String,
        newStatus: String,
        approvedAt: Long?
    ): Int
}
