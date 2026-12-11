package app.lumiere.lifemanager.actions

import androidx.room.withTransaction
import app.lumiere.lifemanager.AppDatabase
import app.lumiere.lifemanager.DatabaseOperationCoordinator

class ApprovalRepository(
    private val database: AppDatabase,
    private val coordinator: DatabaseOperationCoordinator =
        DatabaseOperationCoordinator(database)
) {

    private val approvals get() = database.actionApprovalDao()
    private val actions get() = database.actionStateDao()

    suspend fun createPending(
        approvalId: String,
        actionId: String,
        actionVersion: Long,
        dataRevision: Long,
        purpose: String,
        now: Long,
        expiresAt: Long
    ): ApprovalResult = coordinator.withOperation { session ->
            check(session.database === database) {
                "O repositório não corresponde à base de dados da sessão."
            }
            database.withTransaction {
        require(approvalId.isNotBlank() && actionId.isNotBlank())
        require(purpose.isNotBlank() && actionVersion > 0L)
        require(dataRevision >= 0L && expiresAt > now)

        val action = actions.get(actionId)
            ?: return@withTransaction ApprovalResult.NOT_FOUND

        if (action.state != ActionState.APPROVAL_REQUIRED.name)
            return@withTransaction ApprovalResult.NOT_READY
        if (action.actionVersion != actionVersion)
            return@withTransaction ApprovalResult.VERSION_MISMATCH
        if (action.dataRevision != dataRevision)
            return@withTransaction ApprovalResult.DATA_CHANGED

        approvals.insert(
            ActionApprovalEntity(
                approvalId = approvalId,
                actionId = actionId,
                actionVersion = actionVersion,
                dataRevision = dataRevision,
                purpose = purpose,
                approvedAtEpochMillis = null,
                expiresAtEpochMillis = expiresAt,
                status = ApprovalStatus.PENDING.name
            )
        )
        ActionAuditRecorder.record(
            database = database,
            actionId = actionId,
            eventType = "APPROVAL_REQUEST_CREATED",
            occurredAtEpochMillis = now,
            approvalId = approvalId,
            toState = ApprovalStatus.PENDING.name,
            reasonCode = "APPROVAL_REQUEST_CREATED"
        )
        ApprovalResult.CREATED
    }
    }

    suspend fun approve(id: String, now: Long): ApprovalResult =
        coordinator.withOperation { session ->
            check(session.database === database) {
                "O repositório não corresponde à base de dados da sessão."
            }
            database.withTransaction {
            val item = approvals.get(id)
                ?: return@withTransaction ApprovalResult.NOT_FOUND

            if (item.status != ApprovalStatus.PENDING.name)
                return@withTransaction ApprovalResult.NOT_PENDING

            if (now >= item.expiresAtEpochMillis) {
                val changed = transitionApproval(
                    id, ApprovalStatus.PENDING, ApprovalStatus.EXPIRED, null
                )
                return@withTransaction if (changed) {
                    ApprovalResult.EXPIRED
                } else {
                    ApprovalResult.NOT_PENDING
                }
            }

            val action = actions.get(item.actionId)
                ?: return@withTransaction ApprovalResult.NOT_FOUND

            if (action.actionVersion != item.actionVersion) {
                transitionApproval(
                    id, ApprovalStatus.PENDING, ApprovalStatus.INVALIDATED, null
                )
                return@withTransaction ApprovalResult.VERSION_MISMATCH
            }

            if (action.dataRevision != item.dataRevision) {
                transitionApproval(
                    id, ApprovalStatus.PENDING, ApprovalStatus.INVALIDATED, null
                )
                return@withTransaction ApprovalResult.DATA_CHANGED
            }

            if (action.state != ActionState.APPROVAL_REQUIRED.name) {
                transitionApproval(
                    id, ApprovalStatus.PENDING, ApprovalStatus.INVALIDATED, null
                )
                return@withTransaction ApprovalResult.NOT_READY
            }

            check(
                transitionAction(action, ActionState.APPROVED, now, "APPROVAL_GRANTED")
            ) { "Ação alterada durante a aprovação." }

            check(
                transitionApproval(
                    id, ApprovalStatus.PENDING, ApprovalStatus.APPROVED, now
                )
            ) { "Aprovação alterada simultaneamente." }

            ActionAuditRecorder.record(
                database = database,
                actionId = item.actionId,
                eventType = "APPROVAL_GRANTED",
                occurredAtEpochMillis = now,
                approvalId = id,
                fromState = ActionState.APPROVAL_REQUIRED.name,
                toState = ActionState.APPROVED.name,
                reasonCode = "APPROVAL_GRANTED"
            )

            ApprovalResult.APPROVED
        }
    }

    suspend fun reject(id: String): ApprovalResult =
        changePending(id, ApprovalStatus.REJECTED, ApprovalResult.REJECTED)

    suspend fun revoke(id: String): ApprovalResult = coordinator.withOperation { session ->
            check(session.database === database) {
                "O repositório não corresponde à base de dados da sessão."
            }
            database.withTransaction {
        val item = approvals.get(id)
            ?: return@withTransaction ApprovalResult.NOT_FOUND

        if (item.status != ApprovalStatus.APPROVED.name)
            return@withTransaction ApprovalResult.NOT_READY

        if (transitionApproval(
                id, ApprovalStatus.APPROVED, ApprovalStatus.REVOKED,
                item.approvedAtEpochMillis
            )
        ) {
            ActionAuditRecorder.record(
                database = database,
                actionId = item.actionId,
                eventType = "APPROVAL_REVOKED",
                occurredAtEpochMillis = System.currentTimeMillis(),
                approvalId = id,
                fromState = ApprovalStatus.APPROVED.name,
                toState = ApprovalStatus.REVOKED.name,
                reasonCode = "APPROVAL_REVOKED"
            )
            ApprovalResult.REVOKED
        } else {
            ApprovalResult.NOT_READY
        }
    }
    }

    private suspend fun changePending(
        id: String,
        target: ApprovalStatus,
        result: ApprovalResult
    ): ApprovalResult = coordinator.withOperation { session ->
            check(session.database === database) {
                "O repositório não corresponde à base de dados da sessão."
            }
            database.withTransaction {
        val item = approvals.get(id)
            ?: return@withTransaction ApprovalResult.NOT_FOUND

        if (item.status != ApprovalStatus.PENDING.name)
            return@withTransaction ApprovalResult.NOT_PENDING

        if (transitionApproval(id, ApprovalStatus.PENDING, target, null)) {
            ActionAuditRecorder.record(
                database = database,
                actionId = item.actionId,
                eventType = if (target == ApprovalStatus.REJECTED)
                    "APPROVAL_REJECTED" else "APPROVAL_CHANGED",
                occurredAtEpochMillis = System.currentTimeMillis(),
                approvalId = id,
                fromState = ApprovalStatus.PENDING.name,
                toState = target.name,
                reasonCode = target.name
            )
            result
        } else {
            ApprovalResult.NOT_PENDING
        }
    }
    }

    suspend fun revalidate(
        request: RevalidationRequest
    ): RevalidationResult = coordinator.withOperation { session ->
            check(session.database === database) {
                "O repositório não corresponde à base de dados da sessão."
            }
            database.withTransaction {
        validate(request)
    }
    }

    suspend fun reserveForExecution(
        request: ExecutionRequest
    ): ApprovalResult = coordinator.withOperation { session ->
            check(session.database === database) {
                "O repositório não corresponde à base de dados da sessão."
            }
            database.withTransaction {
        require(request.executionId.isNotBlank())
        require(request.idempotencyKey.isNotBlank())
        require(request.correlationId.isNotBlank())
        require(request.recoveryHandlerKey.isNotBlank())

        val attempts = database.executionAttemptDao()

        if (attempts.getByIdempotencyKey(request.idempotencyKey) != null ||
            attempts.getByExecutionId(request.executionId) != null
        ) {
            return@withTransaction ApprovalResult.CONSUMED
        }

        val revalidation = request.revalidation

        when (validate(revalidation)) {
            RevalidationResult.READY -> Unit
            RevalidationResult.CONSUMED ->
                return@withTransaction ApprovalResult.CONSUMED
            RevalidationResult.EXPIRED ->
                return@withTransaction ApprovalResult.EXPIRED
            RevalidationResult.DATA_CHANGED ->
                return@withTransaction ApprovalResult.DATA_CHANGED
            RevalidationResult.VERSION_MISMATCH ->
                return@withTransaction ApprovalResult.VERSION_MISMATCH
            RevalidationResult.ACTION_MISMATCH ->
                return@withTransaction ApprovalResult.ACTION_MISMATCH
            RevalidationResult.PURPOSE_MISMATCH ->
                return@withTransaction ApprovalResult.PURPOSE_MISMATCH
            RevalidationResult.PERMISSION_DENIED ->
                return@withTransaction ApprovalResult.PERMISSION_DENIED
            RevalidationResult.CONFLICT ->
                return@withTransaction ApprovalResult.CONFLICT
            RevalidationResult.NOT_FOUND ->
                return@withTransaction ApprovalResult.NOT_FOUND
            else -> return@withTransaction ApprovalResult.NOT_READY
        }

        val item = approvals.get(revalidation.approvalId)
            ?: return@withTransaction ApprovalResult.NOT_FOUND
        val action = actions.get(revalidation.actionId)
            ?: return@withTransaction ApprovalResult.NOT_FOUND

        check(
            transitionAction(
                action, ActionState.EXECUTING,
                revalidation.nowEpochMillis, "EXECUTION_RESERVED"
            )
        ) { "Não foi possível reservar a ação." }

        check(
            transitionApproval(
                revalidation.approvalId, ApprovalStatus.APPROVED,
                ApprovalStatus.CONSUMED, item.approvedAtEpochMillis
            )
        ) { "A aprovação já foi consumida." }

        attempts.insert(
            ExecutionAttemptEntity(
                executionId = request.executionId,
                actionId = revalidation.actionId,
                approvalId = revalidation.approvalId,
                idempotencyKey = request.idempotencyKey,
                correlationId = request.correlationId,
                recoveryHandlerKey = request.recoveryHandlerKey,
                status = "RESERVED",
                attemptCount = 0,
                createdAtEpochMillis = revalidation.nowEpochMillis,
                updatedAtEpochMillis = revalidation.nowEpochMillis,
                nextAttemptAtEpochMillis = null,
                lastAttemptAtEpochMillis = null,
                lastErrorCode = null,
                checkpoint = null
            )
        )

        ActionAuditRecorder.record(
            database = database,
            actionId = revalidation.actionId,
            eventType = "EXECUTION_RESERVED",
            occurredAtEpochMillis = revalidation.nowEpochMillis,
            executionId = request.executionId,
            approvalId = revalidation.approvalId,
            correlationId = request.correlationId,
            fromState = ActionState.APPROVED.name,
            toState = ActionState.EXECUTING.name,
            reasonCode = "EXECUTION_RESERVED"
        )

        ApprovalResult.RESERVED
    }
    }

    private suspend fun validate(
        request: RevalidationRequest
    ): RevalidationResult {
        val item = approvals.get(request.approvalId)
            ?: return RevalidationResult.NOT_FOUND

        if (item.status == ApprovalStatus.CONSUMED.name)
            return RevalidationResult.CONSUMED
        if (item.status != ApprovalStatus.APPROVED.name)
            return RevalidationResult.NOT_APPROVED
        if (item.actionId != request.actionId)
            return RevalidationResult.ACTION_MISMATCH
        if (item.purpose != request.purpose)
            return RevalidationResult.PURPOSE_MISMATCH

        if (request.nowEpochMillis >= item.expiresAtEpochMillis) {
            return if (transitionApproval(
                    item.approvalId, ApprovalStatus.APPROVED,
                    ApprovalStatus.EXPIRED, item.approvedAtEpochMillis
                )
            ) RevalidationResult.EXPIRED else RevalidationResult.NOT_READY
        }

        val action = actions.get(item.actionId)
            ?: return RevalidationResult.NOT_FOUND

        if (action.actionVersion != item.actionVersion ||
            request.actionVersion != item.actionVersion
        ) return RevalidationResult.VERSION_MISMATCH

        if (action.dataRevision != item.dataRevision ||
            request.dataRevision != item.dataRevision
        ) {
            return if (transitionApproval(
                    item.approvalId, ApprovalStatus.APPROVED,
                    ApprovalStatus.INVALIDATED, item.approvedAtEpochMillis
                )
            ) RevalidationResult.DATA_CHANGED else RevalidationResult.NOT_READY
        }

        if (action.state != ActionState.APPROVED.name)
            return RevalidationResult.NOT_READY
        if (!request.permissionGranted)
            return RevalidationResult.PERMISSION_DENIED
        if (request.hasConflict)
            return RevalidationResult.CONFLICT

        return RevalidationResult.READY
    }

    private suspend fun transitionApproval(
        id: String,
        from: ApprovalStatus,
        to: ApprovalStatus,
        approvedAt: Long?
    ): Boolean {
        ApprovalPolicy.requireTransition(from, to)
        return approvals.compareAndSet(
            id, from.name, to.name, approvedAt
        ) == 1
    }

    private suspend fun transitionAction(
        action: ActionStateEntity,
        target: ActionState,
        now: Long,
        reason: String
    ): Boolean {
        val current = ActionState.valueOf(action.state)
        ActionStateMachine.requireTransition(current, target)

        return actions.compareAndSet(
            action.actionId,
            current.name,
            action.actionVersion,
            target.name,
            action.actionVersion,
            action.dataRevision,
            now,
            reason
        ) == 1
    }
}
