package app.lumiere.lifemanager.actions

import app.lumiere.lifemanager.AppDatabase
import app.lumiere.lifemanager.DatabaseLifecycleManager
import app.lumiere.lifemanager.DatabaseOperationCoordinator

class ActionExecutor private constructor(
    private val coordinator: DatabaseOperationCoordinator,
    private val approvalRepositoryFactory:
        (AppDatabase, DatabaseOperationCoordinator) -> ApprovalRepository
) {

    constructor(database: AppDatabase) : this(
        DatabaseOperationCoordinator(database),
        { db, coord -> ApprovalRepository(db, coord) }
    )

    constructor(
        database: AppDatabase,
        approvalRepository: ApprovalRepository
    ) : this(
        DatabaseOperationCoordinator(database),
        { _, _ -> approvalRepository }
    )

    constructor(lifecycleManager: DatabaseLifecycleManager) : this(
        lifecycleManager.coordinator(),
        { db, coord -> ApprovalRepository(db, coord) }
    )

    suspend fun execute(
        request: ExecutionRequest,
        persistEffect: suspend (AppDatabase) -> String
    ): ExecutionResult {
        val preparation = coordinator.withOperation { session ->
            val database = session.database

            ExecutionValidator.validate(request)

            val approvalRepository = approvalRepositoryFactory(
                database,
                coordinator
            )

            val executionRepository = ExecutionRepository(
                database.executionRecordDao()
            )

            val attempts = database.executionAttemptDao()

            val previous = executionRepository.findByIdempotencyKey(
                request.idempotencyKey
            )

            if (previous != null) {
                return@withOperation PreparationResult.Finished(
                    if (sameCompletedRequest(previous, request)) {
                        ExecutionResult(
                            ExecutionStatus.ALREADY_EXECUTED,
                            request.revalidation.actionId,
                            previous.executionId,
                            previous.resultPayload
                        )
                    } else {
                        ExecutionResult(
                            ExecutionStatus.KEY_CONFLICT,
                            request.revalidation.actionId
                        )
                    }
                )
            }

            val existingByKey = attempts.getByIdempotencyKey(
                request.idempotencyKey
            )
            val existingByExecution = attempts.getByExecutionId(
                request.executionId
            )

            val existing = existingByKey ?: existingByExecution

            if (existing != null) {
                val approvalReference = database.actionApprovalDao()
                    .get(existing.approvalId)
                val sameRequest =
                    existing.executionId == request.executionId &&
                    existing.actionId == request.revalidation.actionId &&
                    existing.approvalId == request.revalidation.approvalId &&
                    existing.idempotencyKey == request.idempotencyKey &&
                    existing.correlationId == request.correlationId &&
                    existing.recoveryHandlerKey == request.recoveryHandlerKey &&
                    approvalReference?.actionVersion == request.revalidation.actionVersion &&
                    approvalReference?.dataRevision == request.revalidation.dataRevision &&
                    approvalReference?.purpose == request.revalidation.purpose &&
                    (if (request.revalidation.mode == SubmissionMode.STRICT) {
                        approvalReference?.status == ApprovalStatus.POLICY_AUTHORIZED.name ||
                            approvalReference?.status == ApprovalStatus.POLICY_CONSUMED.name
                    } else {
                        approvalReference?.status == ApprovalStatus.CONSUMED.name ||
                            approvalReference?.status == ApprovalStatus.APPROVED.name
                    })

                return@withOperation PreparationResult.Finished(
                    if (!sameRequest) {
                        ExecutionResult(
                            ExecutionStatus.KEY_CONFLICT,
                            request.revalidation.actionId
                        )
                    } else {
                        ExecutionResult(
                            ExecutionStatus.IN_PROGRESS,
                            request.revalidation.actionId,
                            request.executionId
                        )
                    }
                )
            }

            val reservation = approvalRepository.reserveForExecution(request)

            if (reservation != ApprovalResult.RESERVED) {
                return@withOperation PreparationResult.Finished(
                    ExecutionResult(
                        ExecutionStatus.REJECTED,
                        request.revalidation.actionId
                    )
                )
            }

            val transactionManager = ExecutionTransactionManager(
                database,
                executionRepository,
                coordinator
            )

            val prepared = transactionManager.prepareExecution(request)

            if (prepared != null) {
                PreparationResult.Finished(prepared)
            } else {
                PreparationResult.Ready(database)
            }
        }

        when (preparation) {
            is PreparationResult.Finished -> return preparation.result
            is PreparationResult.Ready -> Unit
        }

        val database = (preparation as PreparationResult.Ready).database

        // O efeito ocorre fora do coordenador e fora de uma transação Room.
        // Em caso de falha, a tentativa permanece RUNNING para recuperação.
        val payload = persistEffect(database)

        val transactionManager = ExecutionTransactionManager(
            database,
            ExecutionRepository(database.executionRecordDao()),
            coordinator
        )

        return transactionManager.completeExecution(request, payload)
    }

    private suspend fun sameCompletedRequest(
        previous: ExecutionRecordEntity,
        request: ExecutionRequest
    ): Boolean {
        val authorizationReference = coordinator.withOperation { session ->
            session.database.actionApprovalDao().get(previous.approvalId)
        }
        val expectedStatus = if (request.revalidation.mode == SubmissionMode.STRICT)
            ApprovalStatus.POLICY_CONSUMED.name else ApprovalStatus.CONSUMED.name
        return previous.actionId == request.revalidation.actionId &&
            previous.approvalId == request.revalidation.approvalId &&
            previous.correlationId == request.correlationId &&
            authorizationReference?.actionVersion == request.revalidation.actionVersion &&
            authorizationReference?.dataRevision == request.revalidation.dataRevision &&
            authorizationReference?.purpose == request.revalidation.purpose &&
            authorizationReference?.status == expectedStatus
    }

    private sealed class PreparationResult {
        data class Ready(val database: AppDatabase) : PreparationResult()
        data class Finished(val result: ExecutionResult) : PreparationResult()
    }
}
