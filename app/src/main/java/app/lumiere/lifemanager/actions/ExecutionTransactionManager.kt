package app.lumiere.lifemanager.actions

import androidx.room.withTransaction
import app.lumiere.lifemanager.AppDatabase

class ExecutionTransactionManager(
    private val database: AppDatabase,
    private val repository: ExecutionRepository
) {

    suspend fun execute(
        request: ExecutionRequest,
        persistEffect: suspend (AppDatabase) -> String
    ): ExecutionResult = database.withTransaction {
        val actionId = request.revalidation.actionId
        val attempts = database.executionAttemptDao()

        val previous = repository.findByIdempotencyKey(
            request.idempotencyKey
        )

        if (previous != null) {
            return@withTransaction if (previous.actionId == actionId) {
                ExecutionResult(
                    ExecutionStatus.ALREADY_EXECUTED,
                    actionId,
                    previous.executionId,
                    previous.resultPayload
                )
            } else {
                ExecutionResult(
                    ExecutionStatus.KEY_CONFLICT,
                    actionId
                )
            }
        }

        check(repository.findByExecutionId(request.executionId) == null) {
            "executionId já utilizado."
        }

        val attempt = attempts.getByExecutionId(request.executionId)
            ?: error("Tentativa durável inexistente.")

        check(
            attempt.actionId == actionId &&
            attempt.approvalId == request.revalidation.approvalId &&
            attempt.idempotencyKey == request.idempotencyKey &&
            attempt.correlationId == request.correlationId &&
            attempt.recoveryHandlerKey == request.recoveryHandlerKey
        ) {
            "A tentativa não corresponde ao pedido."
        }

        check(attempt.status == "RESERVED") {
            "A tentativa não está reservada."
        }

        val action = database.actionStateDao().get(actionId)
            ?: error("Ação inexistente.")

        check(action.state == ActionState.EXECUTING.name) {
            "A ação não está reservada para execução."
        }

        check(action.actionVersion == request.revalidation.actionVersion) {
            "A versão da ação mudou."
        }

        check(action.dataRevision == request.revalidation.dataRevision) {
            "Os dados da ação mudaram."
        }

        val payload = persistEffect(database)

        repository.record(
            ExecutionRecordEntity(
                executionId = request.executionId,
                actionId = actionId,
                approvalId = request.revalidation.approvalId,
                idempotencyKey = request.idempotencyKey,
                correlationId = request.correlationId,
                resultPayload = payload,
                completedAtEpochMillis =
                    request.revalidation.nowEpochMillis
            )
        )

        ActionStateMachine.requireTransition(
            ActionState.EXECUTING,
            ActionState.EXECUTED
        )

        val changed = database.actionStateDao().compareAndSet(
            actionId = actionId,
            expectedState = ActionState.EXECUTING.name,
            expectedActionVersion = action.actionVersion,
            newState = ActionState.EXECUTED.name,
            newActionVersion = action.actionVersion,
            newDataRevision = action.dataRevision,
            updatedAt = request.revalidation.nowEpochMillis,
            reasonCode = "EXECUTION_PERSISTED"
        )

        check(changed == 1) {
            "Não foi possível confirmar EXECUTED."
        }

        val attemptChanged = attempts.compareAndSet(
            executionId = request.executionId,
            expectedStatus = "RESERVED",
            newStatus = "COMPLETED",
            attemptCount = attempt.attemptCount + 1,
            updatedAt = request.revalidation.nowEpochMillis,
            nextAttemptAt = null,
            lastAttemptAt = request.revalidation.nowEpochMillis,
            lastErrorCode = null,
            checkpoint = null
        )

        check(attemptChanged == 1) {
            "Não foi possível concluir a tentativa."
        }

        ActionAuditRecorder.record(
            database = database,
            actionId = actionId,
            eventType = "EXECUTION_COMPLETED",
            occurredAtEpochMillis = request.revalidation.nowEpochMillis,
            executionId = request.executionId,
            approvalId = request.revalidation.approvalId,
            correlationId = request.correlationId,
            fromState = ActionState.EXECUTING.name,
            toState = ActionState.EXECUTED.name,
            reasonCode = "EXECUTION_PERSISTED"
        )

        ExecutionResult(
            ExecutionStatus.EXECUTED,
            actionId,
            request.executionId,
            payload
        )
    }
}
