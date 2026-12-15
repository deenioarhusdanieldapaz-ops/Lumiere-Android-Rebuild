package app.lumiere.lifemanager.actions

import androidx.room.withTransaction
import app.lumiere.lifemanager.AppDatabase
import app.lumiere.lifemanager.DatabaseOperationCoordinator

class ExecutionTransactionManager(
    private val database: AppDatabase,
    private val repository: ExecutionRepository,
    private val coordinator: DatabaseOperationCoordinator =
        DatabaseOperationCoordinator(database)
) {

    /**
     * FASE 1:
     * Valida a tentativa e reclama a execução numa transação curta.
     *
     * null significa que a execução foi reservada para este executor.
     * Um resultado significa que não deve executar novamente o efeito.
     */
    suspend fun prepareExecution(
        request: ExecutionRequest
    ): ExecutionResult? = coordinator.withOperation { session ->
        check(session.database === database) {
            "A sessão não corresponde à base de dados."
        }

        database.withTransaction {
            val actionId = request.revalidation.actionId
            val attempts = database.executionAttemptDao()

            val previous = repository.findByIdempotencyKey(
                request.idempotencyKey
            )

            if (previous != null) {
                return@withTransaction if (sameCompletedRequest(previous, request, actionId)) {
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

            if (attempt.status != "RESERVED") {
                return@withTransaction ExecutionResult(
                    ExecutionStatus.IN_PROGRESS,
                    actionId,
                    request.executionId
                )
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

            val now = request.revalidation.nowEpochMillis

            val claimed = attempts.compareAndSet(
                executionId = request.executionId,
                expectedStatus = "RESERVED",
                newStatus = "RUNNING",
                attemptCount = attempt.attemptCount + 1,
                updatedAt = now,
                nextAttemptAt = null,
                lastAttemptAt = now,
                lastErrorCode = null,
                checkpoint = "EFFECT_STARTED"
            )

            check(claimed == 1) {
                "A tentativa já foi reclamada por outro executor."
            }

            null
        }
    }

    /**
     * FASE 2:
     * Guarda o resultado do efeito numa transação independente.
     * O efeito externo já deve ter terminado antes desta chamada.
     */
    suspend fun completeExecution(
        request: ExecutionRequest,
        payload: String
    ): ExecutionResult = coordinator.withOperation { session ->
        check(session.database === database) {
            "A sessão não corresponde à base de dados."
        }

        database.withTransaction {
            val actionId = request.revalidation.actionId
            val attempts = database.executionAttemptDao()

            val previous = repository.findByIdempotencyKey(
                request.idempotencyKey
            )

            if (previous != null) {
                return@withTransaction if (sameCompletedRequest(previous, request, actionId)) {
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

            check(attempt.status == "RUNNING") {
                "A tentativa não está em execução."
            }

            check(attempt.lastAttemptAtEpochMillis != null) {
                "A tentativa não possui registo de início."
            }

            check(attempt.checkpoint == "EFFECT_STARTED") {
                "A tentativa não possui o checkpoint de execução esperado."
            }

            val action = database.actionStateDao().get(actionId)
                ?: error("Ação inexistente.")

            check(action.state == ActionState.EXECUTING.name) {
                "A ação deixou de estar em execução."
            }

            check(action.actionVersion == request.revalidation.actionVersion) {
                "A versão da ação mudou."
            }

            check(action.dataRevision == request.revalidation.dataRevision) {
                "Os dados da ação mudaram."
            }

            val authorizationReference = database.actionApprovalDao()
                .get(request.revalidation.approvalId)
                ?: error("Referência de autorização/aprovação inexistente.")
            val strictPolicyAuthorization =
                request.revalidation.mode == SubmissionMode.STRICT &&
                    request.revalidation.authorizationEvidenceId != null
            val expectedAuthorizationStatus = if (strictPolicyAuthorization)
                ApprovalStatus.POLICY_CONSUMED.name else ApprovalStatus.CONSUMED.name
            check(authorizationReference.status == expectedAuthorizationStatus) {
                "A origem da autorização não corresponde ao modo de submissão."
            }

            val now = request.revalidation.nowEpochMillis

            repository.record(
                ExecutionRecordEntity(
                    executionId = request.executionId,
                    actionId = actionId,
                    approvalId = request.revalidation.approvalId,
                    idempotencyKey = request.idempotencyKey,
                    correlationId = request.correlationId,
                    resultPayload = payload,
                    completedAtEpochMillis = now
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
                updatedAt = now,
                reasonCode = "EXECUTION_PERSISTED"
            )

            check(changed == 1) {
                "Não foi possível confirmar EXECUTED."
            }

            val attemptChanged = attempts.compareAndSet(
                executionId = request.executionId,
                expectedStatus = "RUNNING",
                newStatus = "COMPLETED",
                attemptCount = attempt.attemptCount,
                updatedAt = now,
                nextAttemptAt = null,
                lastAttemptAt = attempt.lastAttemptAtEpochMillis,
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
                occurredAtEpochMillis = now,
                executionId = request.executionId,
                approvalId = request.revalidation.approvalId,
                correlationId = request.correlationId,
                fromState = ActionState.EXECUTING.name,
                toState = ActionState.EXECUTED.name,
                reasonCode = "EXECUTION_PERSISTED",
                details = "authorizationOrigin=${request.revalidation.mode};authorizationReference=${request.revalidation.approvalId}"
            )

            ExecutionResult(
                ExecutionStatus.EXECUTED,
                actionId,
                request.executionId,
                payload
            )
        }
    }

    private suspend fun sameCompletedRequest(
        previous: ExecutionRecordEntity,
        request: ExecutionRequest,
        actionId: String
    ): Boolean {
        val authorizationReference = database.actionApprovalDao().get(previous.approvalId)
        val strictPolicyAuthorization =
            request.revalidation.mode == SubmissionMode.STRICT &&
                request.revalidation.authorizationEvidenceId != null
        val expectedStatus = if (strictPolicyAuthorization)
            ApprovalStatus.POLICY_CONSUMED.name else ApprovalStatus.CONSUMED.name
        return previous.actionId == actionId &&
            previous.approvalId == request.revalidation.approvalId &&
            previous.correlationId == request.correlationId &&
            authorizationReference?.actionVersion == request.revalidation.actionVersion &&
            authorizationReference?.dataRevision == request.revalidation.dataRevision &&
            authorizationReference?.purpose == request.revalidation.purpose &&
            authorizationReference?.status == expectedStatus
    }

    /**
     * Compatibilidade temporária com os chamadores existentes.
     * A integração de produção será transferida para o ActionExecutor.
     */
    suspend fun execute(
        request: ExecutionRequest,
        persistEffect: suspend (AppDatabase) -> String
    ): ExecutionResult {
        val prepared = prepareExecution(request)
        if (prepared != null) return prepared

        val payload = persistEffect(database)

        return completeExecution(request, payload)
    }
}
