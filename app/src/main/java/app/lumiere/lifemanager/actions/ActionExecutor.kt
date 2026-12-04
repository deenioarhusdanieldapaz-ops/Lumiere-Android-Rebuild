package app.lumiere.lifemanager.actions

import app.lumiere.lifemanager.AppDatabase

class ActionExecutor(
    private val database: AppDatabase,
    private val approvalRepository: ApprovalRepository =
        ApprovalRepository(database)
) {
    private val executionRepository =
        ExecutionRepository(database.executionRecordDao())

    private val idempotencyManager =
        IdempotencyManager(executionRepository)

    private val transactionManager =
        ExecutionTransactionManager(database, executionRepository)

    private val attempts get() = database.executionAttemptDao()

    suspend fun execute(
        request: ExecutionRequest,
        persistEffect: suspend (AppDatabase) -> String
    ): ExecutionResult {
        ExecutionValidator.validate(request)

        val actionId = request.revalidation.actionId

        val previous = idempotencyManager.findPrevious(
            request.idempotencyKey
        )

        if (previous != null) {
            return if (idempotencyManager.matchesAction(previous, actionId)) {
                ExecutionResult(
                    ExecutionStatus.ALREADY_EXECUTED,
                    actionId,
                    previous.executionId,
                    previous.resultPayload
                )
            } else {
                ExecutionResult(ExecutionStatus.KEY_CONFLICT, actionId)
            }
        }

        val byKey = attempts.getByIdempotencyKey(request.idempotencyKey)
        val byId = attempts.getByExecutionId(request.executionId)
        val existing = byKey ?: byId

        if (existing != null) {
            val sameRequest =
                existing.executionId == request.executionId &&
                existing.actionId == actionId &&
                existing.approvalId == request.revalidation.approvalId &&
                existing.idempotencyKey == request.idempotencyKey &&
                existing.correlationId == request.correlationId &&
                existing.recoveryHandlerKey == request.recoveryHandlerKey

            return if (sameRequest) {
                ExecutionResult(
                    ExecutionStatus.IN_PROGRESS,
                    actionId,
                    existing.executionId
                )
            } else {
                ExecutionResult(ExecutionStatus.KEY_CONFLICT, actionId)
            }
        }

        val reservation = approvalRepository.reserveForExecution(request)

        if (reservation != ApprovalResult.RESERVED) {
            if (reservation == ApprovalResult.CONSUMED) {
                val completed = idempotencyManager.findPrevious(
                    request.idempotencyKey
                )

                if (completed != null &&
                    idempotencyManager.matchesAction(completed, actionId)
                ) {
                    return ExecutionResult(
                        ExecutionStatus.ALREADY_EXECUTED,
                        actionId,
                        completed.executionId,
                        completed.resultPayload
                    )
                }

                val reservedByKey =
                    attempts.getByIdempotencyKey(request.idempotencyKey)
                val reservedById =
                    attempts.getByExecutionId(request.executionId)
                val existingAttempt = reservedByKey ?: reservedById

                if (existingAttempt != null) {
                    val sameRequest =
                        existingAttempt.executionId == request.executionId &&
                        existingAttempt.actionId == actionId &&
                        existingAttempt.approvalId == request.revalidation.approvalId &&
                        existingAttempt.idempotencyKey == request.idempotencyKey &&
                        existingAttempt.correlationId == request.correlationId &&
                        existingAttempt.recoveryHandlerKey == request.recoveryHandlerKey

                    if (!sameRequest) {
                        return ExecutionResult(
                            ExecutionStatus.KEY_CONFLICT,
                            actionId
                        )
                    }

                    return ExecutionResult(
                        ExecutionStatus.IN_PROGRESS,
                        actionId,
                        existingAttempt.executionId,
                        approvalResult = reservation
                    )
                }

                return ExecutionResult(
                    ExecutionStatus.IN_PROGRESS,
                    actionId,
                    approvalResult = reservation
                )
            }

            return ExecutionResult(
                ExecutionStatus.REJECTED,
                actionId,
                approvalResult = reservation
            )
        }

        return transactionManager.execute(request, persistEffect)
    }
}
