package app.lumiere.lifemanager.actions

class IdempotencyManager(
    private val repository: ExecutionRepository
) {
    suspend fun findPrevious(key: String): ExecutionRecordEntity? {
        require(key.isNotBlank())
        return repository.findByIdempotencyKey(key)
    }

    fun matchesAction(
        record: ExecutionRecordEntity,
        actionId: String
    ): Boolean = record.actionId == actionId
}
