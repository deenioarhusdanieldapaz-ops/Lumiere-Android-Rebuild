package app.lumiere.lifemanager.actions

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
abstract class ExecutionRecordDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(record: ExecutionRecordEntity)

    @Query("SELECT * FROM execution_records WHERE idempotencyKey = :key LIMIT 1")
    abstract suspend fun getByIdempotencyKey(key: String): ExecutionRecordEntity?

    @Query("SELECT * FROM execution_records WHERE executionId = :id LIMIT 1")
    abstract suspend fun getByExecutionId(id: String): ExecutionRecordEntity?

    @Query("SELECT * FROM execution_records WHERE actionId = :actionId ORDER BY completedAtEpochMillis")
    abstract suspend fun getByActionId(actionId: String): List<ExecutionRecordEntity>
}
