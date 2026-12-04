package app.lumiere.lifemanager.actions

interface RecoveryHandler {
    val key: String

    suspend fun inspect(
        attempt: ExecutionAttemptEntity
    ): RecoveryInspection

    suspend fun retry(
        attempt: ExecutionAttemptEntity
    ): RecoveryInspection

    suspend fun reconcile(
        attempt: ExecutionAttemptEntity,
        inspection: RecoveryInspection
    ): RecoveryInspection

    suspend fun compensate(
        attempt: ExecutionAttemptEntity,
        inspection: RecoveryInspection
    ): RecoveryInspection
}
