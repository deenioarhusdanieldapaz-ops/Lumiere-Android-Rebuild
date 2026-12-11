package app.lumiere.lifemanager.actions

class ExecutionRepository(
    private val dao: ExecutionRecordDao
) {
    suspend fun findByIdempotencyKey(key: String): ExecutionRecordEntity? =
        dao.getByIdempotencyKey(key)

    suspend fun findByExecutionId(id: String): ExecutionRecordEntity? =
        dao.getByExecutionId(id)

    suspend fun findByActionId(actionId: String): List<ExecutionRecordEntity> =
        dao.getByActionId(actionId)

    suspend fun record(entity: ExecutionRecordEntity) {
        dao.insert(entity)
    }
}
