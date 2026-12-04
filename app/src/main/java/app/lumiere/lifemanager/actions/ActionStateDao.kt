package app.lumiere.lifemanager.actions

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
abstract class ActionStateDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(entity: ActionStateEntity)

    @Query("SELECT * FROM action_states WHERE actionId = :actionId LIMIT 1")
    abstract suspend fun get(actionId: String): ActionStateEntity?

    @Query(
        """UPDATE action_states
           SET state = :newState,
               actionVersion = :newActionVersion,
               dataRevision = :newDataRevision,
               updatedAtEpochMillis = :updatedAt,
               reasonCode = :reasonCode
           WHERE actionId = :actionId
             AND state = :expectedState
             AND actionVersion = :expectedActionVersion"""
    )
    abstract suspend fun compareAndSet(
        actionId: String,
        expectedState: String,
        expectedActionVersion: Long,
        newState: String,
        newActionVersion: Long,
        newDataRevision: Long,
        updatedAt: Long,
        reasonCode: String?
    ): Int
}
