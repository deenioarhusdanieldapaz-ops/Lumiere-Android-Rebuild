package app.lumiere.lifemanager.actions

import androidx.room.withTransaction
import app.lumiere.lifemanager.AppDatabase
import app.lumiere.lifemanager.DatabaseLifecycleManager
import app.lumiere.lifemanager.DatabaseOperationCoordinator
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class RecoveryCoordinator(
    database: AppDatabase? = null,
    handlers: Collection<RecoveryHandler>,
    private val policy: RecoveryPolicy = RecoveryPolicy(),
    private val leaseDurationMillis: Long = 300_000L,
    lifecycleManager: DatabaseLifecycleManager? = null,
    operationCoordinator: DatabaseOperationCoordinator? = null
) {
    private val coordinator by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        operationCoordinator
            ?: lifecycleManager?.coordinator()
            ?: DatabaseOperationCoordinator(
                requireNotNull(database) {
                    "É necessário indicar uma origem para a base de dados."
                }
            )
    }

    private val handlersByKey = handlers.associateBy { it.key }
    private val mutex = Mutex()

    init {
        require(
            listOf(
                database != null,
                lifecycleManager != null,
                operationCoordinator != null
            ).count { it } == 1
        ) {
            "Indica exatamente uma origem: database, lifecycleManager ou operationCoordinator."
        }
        require(handlersByKey.size == handlers.size) {
            "Existem recoveryHandlerKey duplicados."
        }
        require(handlersByKey.keys.all { it.isNotBlank() }) {
            "recoveryHandlerKey não pode estar vazio."
        }
        require(leaseDurationMillis > 0L) {
            "A duração do lease deve ser positiva."
        }
    }

    suspend fun recover(
        executionId: String,
        nowEpochMillis: Long
    ): RecoveryResult = coordinator.withOperation { session ->
        recoverWithinSession(session.database, executionId, nowEpochMillis)
    }

    private suspend fun recoverWithinSession(
        database: AppDatabase,
        executionId: String,
        nowEpochMillis: Long
    ): RecoveryResult = mutex.withLock {
        require(executionId.isNotBlank())
        require(nowEpochMillis >= 0L)
        require(nowEpochMillis <= Long.MAX_VALUE - leaseDurationMillis) {
            "Data de expiração do lease excede o limite."
        }

        val dao = database.executionAttemptDao()
        val original = dao.getByExecutionId(executionId)
            ?: error("Tentativa de execução inexistente.")

        val originalStatus = runCatching {
            RecoveryStatus.valueOf(original.status)
        }.getOrElse {
            return@withLock RecoveryResult(
                executionId,
                RecoveryStatus.MANUAL_INTERVENTION,
                RecoveryDecision.MANUAL_INTERVENTION,
                "UNKNOWN_ATTEMPT_STATUS"
            )
        }

        when (originalStatus) {
            RecoveryStatus.COMPLETED,
            RecoveryStatus.COMPENSATED,
            RecoveryStatus.COMPENSATION_FAILED,
            RecoveryStatus.FAILED,
            RecoveryStatus.CANCELLED,
            RecoveryStatus.MANUAL_INTERVENTION -> {
                val decision = when (originalStatus) {
                    RecoveryStatus.COMPLETED -> RecoveryDecision.COMPLETE
                    RecoveryStatus.COMPENSATION_FAILED,
                    RecoveryStatus.MANUAL_INTERVENTION ->
                        RecoveryDecision.MANUAL_INTERVENTION
                    else -> RecoveryDecision.FAIL
                }
                return@withLock RecoveryResult(
                    executionId,
                    originalStatus,
                    decision,
                    "TERMINAL_STATE"
                )
            }
            else -> Unit
        }

        if (
            originalStatus == RecoveryStatus.RETRY_WAIT &&
            (original.nextAttemptAtEpochMillis ?: Long.MAX_VALUE) > nowEpochMillis
        ) {
            return@withLock RecoveryResult(
                executionId,
                RecoveryStatus.RETRY_WAIT,
                RecoveryDecision.WAIT,
                "RETRY_NOT_DUE"
            )
        }

        val owner = UUID.randomUUID().toString()
        val leaseExpiresAt = nowEpochMillis + leaseDurationMillis

        // Claim atómico: também permite retomar RUNNING cujo lease expirou.
        val claimed = database.withTransaction {
            val current = dao.getByExecutionId(executionId)
                ?: return@withTransaction null

            if (current.status != original.status) {
                return@withTransaction null
            }

            val changed = dao.claimForRecovery(
                executionId = executionId,
                expectedStatus = current.status,
                now = nowEpochMillis,
                owner = owner,
                leaseExpiresAt = leaseExpiresAt
            )

            if (changed != 1) null
            else dao.getByExecutionId(executionId)
        } ?: return@withLock RecoveryResult(
            executionId,
            originalStatus,
            RecoveryDecision.WAIT,
            "RECOVERY_CLAIM_LOST_OR_LEASE_ACTIVE"
        )

        val authorizationOrigin = database.actionApprovalDao()
            .get(claimed.approvalId)?.status
        if (
            authorizationOrigin != ApprovalStatus.CONSUMED.name &&
            authorizationOrigin != ApprovalStatus.POLICY_CONSUMED.name
        ) {
            return@withLock persistStatus(
                database,
                claimed,
                RecoveryStatus.MANUAL_INTERVENTION,
                RecoveryDecision.MANUAL_INTERVENTION,
                nowEpochMillis,
                "AUTHORIZATION_ORIGIN_UNKNOWN"
            )
        }

        val handler = handlersByKey[claimed.recoveryHandlerKey]
            ?: return@withLock persistStatus(
                database,
                claimed,
                RecoveryStatus.MANUAL_INTERVENTION,
                RecoveryDecision.MANUAL_INTERVENTION,
                nowEpochMillis,
                "RECOVERY_HANDLER_NOT_FOUND"
            )

        var inspection = try {
            if (originalStatus == RecoveryStatus.RETRY_WAIT) {
                handler.retry(claimed)
            } else {
                handler.inspect(claimed)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            RecoveryInspection(
                result = EffectInspection.UNKNOWN,
                errorCode = "RECOVERY_HANDLER_EXCEPTION"
            )
        }

        if (inspection.result == EffectInspection.PARTIALLY_APPLIED) {
            inspection = try {
                handler.reconcile(claimed, inspection)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                RecoveryInspection(
                    result = EffectInspection.UNKNOWN,
                    errorCode = "RECONCILIATION_EXCEPTION"
                )
            }
        }

        if (inspection.result == EffectInspection.PARTIALLY_APPLIED) {
            val compensation = try {
                handler.compensate(claimed, inspection)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                RecoveryInspection(
                    result = EffectInspection.UNKNOWN,
                    errorCode = "COMPENSATION_EXCEPTION"
                )
            }

            return@withLock if (compensation.compensationCompleted) {
                finishAsFailure(
                    database,
                    claimed,
                    RecoveryStatus.COMPENSATED,
                    nowEpochMillis,
                    "COMPENSATION_CONFIRMED",
                    compensation.checkpoint
                )
            } else {
                finishAsFailure(
                    database,
                    claimed,
                    RecoveryStatus.COMPENSATION_FAILED,
                    nowEpochMillis,
                    compensation.errorCode ?: "COMPENSATION_NOT_CONFIRMED",
                    compensation.checkpoint,
                    RecoveryDecision.MANUAL_INTERVENTION
                )
            }
        }

        val (decision, retry) = policy.decide(
            inspection,
            claimed.attemptCount,
            nowEpochMillis
        )

        when (decision) {
            RecoveryDecision.COMPLETE -> {
                val payload = inspection.resultPayload
                if (payload.isNullOrBlank()) {
                    persistStatus(
                        database,
                        claimed,
                        RecoveryStatus.MANUAL_INTERVENTION,
                        RecoveryDecision.MANUAL_INTERVENTION,
                        nowEpochMillis,
                        "APPLIED_WITHOUT_RESULT_PAYLOAD",
                        inspection.checkpoint
                    )
                } else {
                    complete(database, claimed, payload, nowEpochMillis)
                }
            }

            RecoveryDecision.RETRY -> persistStatus(
                database,
                claimed,
                RecoveryStatus.RETRY_WAIT,
                RecoveryDecision.RETRY,
                nowEpochMillis,
                inspection.errorCode ?: "EFFECT_NOT_APPLIED",
                inspection.checkpoint,
                retry?.nextAttemptAtEpochMillis
            )

            RecoveryDecision.MANUAL_INTERVENTION -> persistStatus(
                database,
                claimed,
                RecoveryStatus.MANUAL_INTERVENTION,
                decision,
                nowEpochMillis,
                inspection.errorCode ?: "EFFECT_STATE_UNKNOWN",
                inspection.checkpoint
            )

            RecoveryDecision.FAIL -> finishAsFailure(
                database,
                claimed,
                RecoveryStatus.FAILED,
                nowEpochMillis,
                inspection.errorCode ?: "RETRY_LIMIT_REACHED",
                inspection.checkpoint
            )

            RecoveryDecision.RECONCILE,
            RecoveryDecision.COMPENSATE,
            RecoveryDecision.WAIT -> persistStatus(
                database,
                claimed,
                RecoveryStatus.NEEDS_RECONCILIATION,
                decision,
                nowEpochMillis,
                inspection.errorCode ?: "RECONCILIATION_REQUIRED",
                inspection.checkpoint
            )
        }
    }

    private suspend fun complete(
        database: AppDatabase,
        attempt: ExecutionAttemptEntity,
        payload: String,
        now: Long
    ): RecoveryResult = database.withTransaction {
        val attempts = database.executionAttemptDao()
        val current = attempts.getByExecutionId(attempt.executionId)
            ?: error("Tentativa desapareceu.")

        check(current.status == RecoveryStatus.RUNNING.name)
        check(current.recoveryLeaseOwner == attempt.recoveryLeaseOwner)
        check(current.recoveryLeaseOwner != null)

        val authorizationReference = database.actionApprovalDao()
            .get(attempt.approvalId)
        val authorizationOrigin = when (authorizationReference?.status) {
            ApprovalStatus.POLICY_CONSUMED.name -> "STRICT_POLICY"
            ApprovalStatus.CONSUMED.name -> "HUMAN_APPROVAL"
            else -> {
                val changed = attempts.updateClaimed(
                    executionId = attempt.executionId,
                    owner = requireNotNull(attempt.recoveryLeaseOwner),
                    now = now,
                    newStatus = RecoveryStatus.MANUAL_INTERVENTION.name,
                    attemptCount = current.attemptCount,
                    updatedAt = now,
                    nextAttemptAt = null,
                    lastAttemptAt = current.lastAttemptAtEpochMillis,
                    lastErrorCode = "AUTHORIZATION_ORIGIN_UNKNOWN",
                    checkpoint = "AUTHORIZATION_ORIGIN_UNKNOWN"
                )
                check(changed == 1)
                ActionAuditRecorder.record(
                    database, attempt.actionId, "RECOVERY_MANUAL_INTERVENTION", now,
                    executionId = attempt.executionId,
                    approvalId = attempt.approvalId,
                    correlationId = attempt.correlationId,
                    reasonCode = "AUTHORIZATION_ORIGIN_UNKNOWN"
                )
                return@withTransaction RecoveryResult(
                    attempt.executionId,
                    RecoveryStatus.MANUAL_INTERVENTION,
                    RecoveryDecision.MANUAL_INTERVENTION,
                    "AUTHORIZATION_ORIGIN_UNKNOWN"
                )
            }
        }

        val records = database.executionRecordDao()
        val existing = records.getByIdempotencyKey(attempt.idempotencyKey)

        if (existing == null) {
            check(records.getByExecutionId(attempt.executionId) == null)

            records.insert(
                ExecutionRecordEntity(
                    executionId = attempt.executionId,
                    actionId = attempt.actionId,
                    approvalId = attempt.approvalId,
                    idempotencyKey = attempt.idempotencyKey,
                    correlationId = attempt.correlationId,
                    resultPayload = payload,
                    completedAtEpochMillis = now
                )
            )
        } else {
            check(
                existing.executionId == attempt.executionId &&
                existing.actionId == attempt.actionId &&
                existing.approvalId == attempt.approvalId &&
                existing.idempotencyKey == attempt.idempotencyKey &&
                existing.correlationId == attempt.correlationId &&
                existing.resultPayload == payload
            ) {
                "Conflito com registo de execução existente."
            }
        }

        val actionDao = database.actionStateDao()
        val action = actionDao.get(attempt.actionId)
            ?: error("Estado da ação inexistente.")

        if (action.state == ActionState.EXECUTING.name) {
            ActionStateMachine.requireTransition(
                ActionState.EXECUTING,
                ActionState.EXECUTED
            )

            val changed = actionDao.compareAndSet(
                actionId = attempt.actionId,
                expectedState = ActionState.EXECUTING.name,
                expectedActionVersion = action.actionVersion,
                newState = ActionState.EXECUTED.name,
                newActionVersion = action.actionVersion,
                newDataRevision = action.dataRevision,
                updatedAt = now,
                reasonCode = "RECOVERY_EFFECT_CONFIRMED"
            )
            check(changed == 1)
        } else {
            check(action.state == ActionState.EXECUTED.name) {
                "Estado da ação incompatível com efeito aplicado."
            }
        }

        val changed = attempts.updateClaimed(
            executionId = attempt.executionId,
            owner = requireNotNull(attempt.recoveryLeaseOwner),
            now = now,
            newStatus = RecoveryStatus.COMPLETED.name,
            attemptCount = current.attemptCount,
            updatedAt = now,
            nextAttemptAt = null,
            lastAttemptAt = current.lastAttemptAtEpochMillis,
            lastErrorCode = null,
            checkpoint = null
        )

        check(changed == 1) {
            "Lease expirado ou proprietário alterado durante a conclusão."
        }

        ActionAuditRecorder.record(
            database = database,
            actionId = attempt.actionId,
            eventType = "RECOVERY_COMPLETED",
            occurredAtEpochMillis = now,
            executionId = attempt.executionId,
            approvalId = attempt.approvalId,
            correlationId = attempt.correlationId,
            fromState = ActionState.EXECUTING.name,
            toState = ActionState.EXECUTED.name,
            reasonCode = "RECOVERY_EFFECT_CONFIRMED",
            details = "authorizationOrigin=$authorizationOrigin"
        )

        RecoveryResult(
            attempt.executionId,
            RecoveryStatus.COMPLETED,
            RecoveryDecision.COMPLETE,
            "RECOVERY_COMPLETED"
        )
    }

    private suspend fun finishAsFailure(
        database: AppDatabase,
        attempt: ExecutionAttemptEntity,
        status: RecoveryStatus,
        now: Long,
        reason: String,
        checkpoint: String?,
        decision: RecoveryDecision = RecoveryDecision.FAIL
    ): RecoveryResult = database.withTransaction {
        val targetActionState = if (
            status == RecoveryStatus.COMPENSATION_FAILED
        ) {
            ActionState.CONFLICT
        } else {
            ActionState.FAILED
        }

        val actionDao = database.actionStateDao()
        val action = actionDao.get(attempt.actionId)
            ?: error("Estado da ação inexistente.")

        if (action.state == ActionState.EXECUTING.name) {
            ActionStateMachine.requireTransition(
                ActionState.EXECUTING,
                targetActionState
            )
            val changed = actionDao.compareAndSet(
                actionId = attempt.actionId,
                expectedState = ActionState.EXECUTING.name,
                expectedActionVersion = action.actionVersion,
                newState = targetActionState.name,
                newActionVersion = action.actionVersion,
                newDataRevision = action.dataRevision,
                updatedAt = now,
                reasonCode = reason
            )
            check(changed == 1)
        } else {
            check(action.state == targetActionState.name) {
                "Estado da ação incompatível com o resultado da recuperação."
            }
        }

        val changed = database.executionAttemptDao().updateClaimed(
            executionId = attempt.executionId,
            owner = requireNotNull(attempt.recoveryLeaseOwner),
            now = now,
            newStatus = status.name,
            attemptCount = attempt.attemptCount,
            updatedAt = now,
            nextAttemptAt = null,
            lastAttemptAt = attempt.lastAttemptAtEpochMillis,
            lastErrorCode = reason,
            checkpoint = checkpoint
        )
        check(changed == 1) {
            "Lease expirado ou proprietário alterado durante a finalização."
        }

        ActionAuditRecorder.record(
            database = database,
            actionId = attempt.actionId,
            eventType = "RECOVERY_FAILED",
            occurredAtEpochMillis = now,
            executionId = attempt.executionId,
            approvalId = attempt.approvalId,
            correlationId = attempt.correlationId,
            fromState = ActionState.EXECUTING.name,
            toState = targetActionState.name,
            reasonCode = reason
        )

        RecoveryResult(
            attempt.executionId,
            status,
            decision,
            reason
        )
    }

    private suspend fun persistStatus(
        database: AppDatabase,
        attempt: ExecutionAttemptEntity,
        status: RecoveryStatus,
        decision: RecoveryDecision,
        now: Long,
        reason: String,
        checkpoint: String? = null,
        nextAttemptAt: Long? = null
    ): RecoveryResult = database.withTransaction {
        val changed = database.executionAttemptDao().updateClaimed(
            executionId = attempt.executionId,
            owner = requireNotNull(attempt.recoveryLeaseOwner),
            now = now,
            newStatus = status.name,
            attemptCount = attempt.attemptCount,
            updatedAt = now,
            nextAttemptAt = nextAttemptAt,
            lastAttemptAt = attempt.lastAttemptAtEpochMillis,
            lastErrorCode = reason,
            checkpoint = checkpoint
        )
        check(changed == 1) {
            "Lease expirado ou proprietário alterado durante a atualização."
        }

        ActionAuditRecorder.record(
            database = database,
            actionId = attempt.actionId,
            eventType = "RECOVERY_STATUS_CHANGED",
            occurredAtEpochMillis = now,
            executionId = attempt.executionId,
            approvalId = attempt.approvalId,
            correlationId = attempt.correlationId,
            fromState = attempt.status,
            toState = status.name,
            reasonCode = reason
        )

        RecoveryResult(attempt.executionId, status, decision, reason)
    }
}
