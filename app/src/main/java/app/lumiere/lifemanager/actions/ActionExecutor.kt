package app.lumiere.lifemanager.actions

import app.lumiere.lifemanager.AppDatabase
import app.lumiere.lifemanager.DatabaseLifecycleManager
import app.lumiere.lifemanager.DatabaseOperationCoordinator

/**
 * Executa uma operação completa sob uma única sessão coordenada.
 *
 * Em produção, utiliza o coordenador central da aplicação.
 * Em testes, permite uma base de dados isolada e um repositório
 * de aprovação personalizado.
 */
class ActionExecutor private constructor(
    private val coordinator: DatabaseOperationCoordinator,
    private val approvalRepositoryFactory: (AppDatabase) -> ApprovalRepository
) {

    /**
     * Mantém compatibilidade com o construtor original.
     */
    constructor(
        database: AppDatabase,
        approvalRepository: ApprovalRepository = ApprovalRepository(database)
    ) : this(
        DatabaseOperationCoordinator(database),
        { approvalRepository }
    )

    /**
     * Construtor de produção: reutiliza o coordenador central.
     */
    constructor(
        lifecycleManager: DatabaseLifecycleManager
    ) : this(
        lifecycleManager.coordinator(),
        { database -> ApprovalRepository(database) }
    )

    suspend fun execute(
        request: ExecutionRequest,
        persistEffect: suspend (AppDatabase) -> String
    ): ExecutionResult = coordinator.withOperation { session ->

        val database = session.database

        ExecutionValidator.validate(request)

        val actionId = request.revalidation.actionId

        val executionRepository =
            ExecutionRepository(database.executionRecordDao())

        val idempotencyManager =
            IdempotencyManager(executionRepository)

        val approvalRepository =
            approvalRepositoryFactory(database)

        val transactionManager =
            ExecutionTransactionManager(database, executionRepository)

        val attempts = database.executionAttemptDao()

        val previous = idempotencyManager.findPrevious(
            request.idempotencyKey
        )

        if (previous != null) {
            return@withOperation if (
                idempotencyManager.matchesAction(previous, actionId)
            ) {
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

        val byKey = attempts.getByIdempotencyKey(
            request.idempotencyKey
        )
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

            return@withOperation if (sameRequest) {
                ExecutionResult(
                    ExecutionStatus.IN_PROGRESS,
                    actionId,
                    existing.executionId
                )
            } else {
                ExecutionResult(
                    ExecutionStatus.KEY_CONFLICT,
                    actionId
                )
            }
        }

        val reservation = approvalRepository.reserveForExecution(request)

        if (reservation != ApprovalResult.RESERVED) {
            if (reservation == ApprovalResult.CONSUMED) {
                val completed = idempotencyManager.findPrevious(
                    request.idempotencyKey
                )

                if (
                    completed != null &&
                    idempotencyManager.matchesAction(completed, actionId)
                ) {
                    return@withOperation ExecutionResult(
                        ExecutionStatus.ALREADY_EXECUTED,
                        actionId,
                        completed.executionId,
                        completed.resultPayload
                    )
                }

                val reservedByKey = attempts.getByIdempotencyKey(
                    request.idempotencyKey
                )
                val reservedById = attempts.getByExecutionId(
                    request.executionId
                )
                val existingAttempt = reservedByKey ?: reservedById

                if (existingAttempt != null) {
                    val sameRequest =
                        existingAttempt.executionId == request.executionId &&
                        existingAttempt.actionId == actionId &&
                        existingAttempt.approvalId ==
                            request.revalidation.approvalId &&
                        existingAttempt.idempotencyKey ==
                            request.idempotencyKey &&
                        existingAttempt.correlationId ==
                            request.correlationId &&
                        existingAttempt.recoveryHandlerKey ==
                            request.recoveryHandlerKey

                    if (!sameRequest) {
                        return@withOperation ExecutionResult(
                            ExecutionStatus.KEY_CONFLICT,
                            actionId
                        )
                    }

                    return@withOperation ExecutionResult(
                        ExecutionStatus.IN_PROGRESS,
                        actionId,
                        existingAttempt.executionId,
                        approvalResult = reservation
                    )
                }

                return@withOperation ExecutionResult(
                    ExecutionStatus.IN_PROGRESS,
                    actionId,
                    approvalResult = reservation
                )
            }

            return@withOperation ExecutionResult(
                ExecutionStatus.REJECTED,
                actionId,
                approvalResult = reservation
            )
        }

        transactionManager.execute(request, persistEffect)
    }
}
