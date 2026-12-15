package app.lumiere.lifemanager.actions

import androidx.room.withTransaction
import app.lumiere.lifemanager.AppDatabase
import app.lumiere.lifemanager.DatabaseOperationCoordinator
import kotlinx.coroutines.CancellationException

class ApprovalRepository(
    private val database: AppDatabase,
    private val coordinator: DatabaseOperationCoordinator =
        DatabaseOperationCoordinator(database),
    private val authorizationProvider: ActionAuthorizationProvider =
        DenyByDefaultAuthorizationProvider
) {

    private val approvals get() = database.actionApprovalDao()
    private val actions get() = database.actionStateDao()

    suspend fun submit(
        mode: SubmissionMode,
        approvalId: String,
        actionId: String,
        actionVersion: Long,
        dataRevision: Long,
        purpose: String,
        principalId: String,
        scopeId: String,
        now: Long,
        expiresAt: Long
    ): SubmissionOutcome = coordinator.withOperation { session ->
        check(session.database === database)
        require(approvalId.isNotBlank() && actionId.isNotBlank())
        require(actionVersion > 0L && dataRevision >= 0L)
        require(purpose.isNotBlank() && principalId.isNotBlank() && scopeId.isNotBlank())
        require(now >= 0L && expiresAt > now)

        val context = AuthorizationContext(
            actionId, actionVersion, dataRevision, purpose,
            principalId, scopeId, mode, now
        )
        val decision = evaluate(context, null)

        database.withTransaction {
            val action = actions.get(actionId)
                ?: return@withTransaction SubmissionOutcome(
                    SubmissionStatus.BLOCKED, reasonCode = "ACTION_NOT_FOUND"
                )
            if (action.actionVersion != actionVersion) {
                return@withTransaction SubmissionOutcome(
                    SubmissionStatus.BLOCKED, reasonCode = "VERSION_MISMATCH"
                )
            }
            if (action.dataRevision != dataRevision) {
                return@withTransaction SubmissionOutcome(
                    SubmissionStatus.BLOCKED, reasonCode = "DATA_CHANGED"
                )
            }

            when (decision) {
                AuthorizationDecision.Denied -> {
                    ActionAuditRecorder.record(
                        database, actionId, "SUBMISSION_BLOCKED", now,
                        reasonCode = "AUTHORIZATION_DENIED"
                    )
                    SubmissionOutcome(SubmissionStatus.BLOCKED, reasonCode = "AUTHORIZATION_DENIED")
                }
                AuthorizationDecision.Conflict -> {
                    ActionAuditRecorder.record(
                        database, actionId, "SUBMISSION_BLOCKED", now,
                        reasonCode = "ACTION_CONFLICT"
                    )
                    SubmissionOutcome(SubmissionStatus.CONFLICT, reasonCode = "ACTION_CONFLICT")
                }
                AuthorizationDecision.RequiresApproval -> {
                    if (action.state == ActionState.PROPOSED.name) {
                        check(transitionAction(
                            action, ActionState.APPROVAL_REQUIRED, now,
                            "EXPLICIT_APPROVAL_REQUIRED"
                        ))
                    } else if (action.state != ActionState.APPROVAL_REQUIRED.name) {
                        return@withTransaction SubmissionOutcome(
                            SubmissionStatus.BLOCKED, reasonCode = "ACTION_NOT_SUBMITTABLE"
                        )
                    }
                    if (approvals.get(approvalId) != null) {
                        return@withTransaction SubmissionOutcome(
                            SubmissionStatus.BLOCKED, reasonCode = "APPROVAL_ID_ALREADY_USED"
                        )
                    }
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
                        database, actionId, "APPROVAL_REQUEST_CREATED", now,
                        approvalId = approvalId,
                        fromState = action.state,
                        toState = ApprovalStatus.PENDING.name,
                        reasonCode = if (mode == SubmissionMode.APPROVAL)
                            "APPROVAL_MODE_MANDATORY" else "STRICT_REQUIRES_APPROVAL"
                    )
                    SubmissionOutcome(
                        SubmissionStatus.PENDING_APPROVAL,
                        approvalId = approvalId,
                        reasonCode = "EXPLICIT_APPROVAL_REQUIRED"
                    )
                }
                is AuthorizationDecision.Authorized -> {
                    if (mode == SubmissionMode.APPROVAL) {
                        if (action.state == ActionState.PROPOSED.name) {
                            check(transitionAction(
                                action, ActionState.APPROVAL_REQUIRED, now,
                                "APPROVAL_MODE_MANDATORY"
                            ))
                        } else if (action.state != ActionState.APPROVAL_REQUIRED.name) {
                            return@withTransaction SubmissionOutcome(
                                SubmissionStatus.BLOCKED, reasonCode = "ACTION_NOT_SUBMITTABLE"
                            )
                        }
                        if (approvals.get(approvalId) != null) {
                            return@withTransaction SubmissionOutcome(
                                SubmissionStatus.BLOCKED, reasonCode = "APPROVAL_ID_ALREADY_USED"
                            )
                        }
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
                            database, actionId, "APPROVAL_REQUEST_CREATED", now,
                            approvalId = approvalId,
                            fromState = action.state,
                            toState = ApprovalStatus.PENDING.name,
                            reasonCode = "APPROVAL_MODE_MANDATORY"
                        )
                        SubmissionOutcome(
                            SubmissionStatus.PENDING_APPROVAL,
                            approvalId = approvalId,
                            reasonCode = "APPROVAL_MODE_MANDATORY"
                        )
                    } else {
                        val evidence = decision.evidence
                        if (!evidence.matches(context) ||
                            action.state != ActionState.PROPOSED.name
                        ) {
                            return@withTransaction SubmissionOutcome(
                                SubmissionStatus.BLOCKED, reasonCode = "INVALID_POLICY_EVIDENCE"
                            )
                        }
                        if (approvals.get(evidence.evidenceId) != null) {
                            return@withTransaction SubmissionOutcome(
                                SubmissionStatus.BLOCKED, reasonCode = "AUTHORIZATION_EVIDENCE_ALREADY_USED"
                            )
                        }
                        approvals.insert(
                            ActionApprovalEntity(
                                approvalId = evidence.evidenceId,
                                actionId = actionId,
                                actionVersion = actionVersion,
                                dataRevision = dataRevision,
                                purpose = purpose,
                                approvedAtEpochMillis = null,
                                expiresAtEpochMillis = evidence.expiresAtEpochMillis,
                                status = ApprovalStatus.POLICY_AUTHORIZED.name
                            )
                        )
                        ActionAuditRecorder.record(
                            database, actionId, "STRICT_POLICY_AUTHORIZED", now,
                            approvalId = evidence.evidenceId,
                            fromState = action.state,
                            toState = ApprovalStatus.POLICY_AUTHORIZED.name,
                            reasonCode = "VALID_POLICY_EVIDENCE",
                            details = "policyId=${evidence.policyId};policyVersion=${evidence.policyVersion}"
                        )
                        SubmissionOutcome(
                            SubmissionStatus.AUTOMATICALLY_AUTHORIZED,
                            approvalId = evidence.evidenceId,
                            authorizationEvidenceId = evidence.evidenceId,
                            reasonCode = "VALID_POLICY_EVIDENCE"
                        )
                    }
                }
            }
        }
    }

    suspend fun createPending(
        approvalId: String,
        actionId: String,
        actionVersion: Long,
        dataRevision: Long,
        purpose: String,
        now: Long,
        expiresAt: Long
    ): ApprovalResult = coordinator.withOperation { session ->
        check(session.database === database)
        database.withTransaction {
            require(approvalId.isNotBlank() && actionId.isNotBlank())
            require(purpose.isNotBlank() && actionVersion > 0L)
            require(dataRevision >= 0L && expiresAt > now)

            if (approvals.get(approvalId) != null)
                return@withTransaction ApprovalResult.NOT_READY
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
                    approvalId, actionId, actionVersion, dataRevision, purpose,
                    null, expiresAt, ApprovalStatus.PENDING.name
                )
            )
            ActionAuditRecorder.record(
                database, actionId, "APPROVAL_REQUEST_CREATED", now,
                approvalId = approvalId,
                toState = ApprovalStatus.PENDING.name,
                reasonCode = "APPROVAL_REQUEST_CREATED"
            )
            ApprovalResult.CREATED
        }
    }

    suspend fun approve(id: String, now: Long): ApprovalResult =
        coordinator.withOperation { session ->
            check(session.database === database)
            database.withTransaction {
                val item = approvals.get(id)
                    ?: return@withTransaction ApprovalResult.NOT_FOUND
                if (item.status != ApprovalStatus.PENDING.name)
                    return@withTransaction ApprovalResult.NOT_PENDING
                if (now >= item.expiresAtEpochMillis) {
                    return@withTransaction if (transitionApproval(
                        id, ApprovalStatus.PENDING, ApprovalStatus.EXPIRED, null
                    )) ApprovalResult.EXPIRED else ApprovalResult.NOT_PENDING
                }

                val action = actions.get(item.actionId)
                    ?: return@withTransaction ApprovalResult.NOT_FOUND
                if (action.actionVersion != item.actionVersion) {
                    transitionApproval(id, ApprovalStatus.PENDING, ApprovalStatus.INVALIDATED, null)
                    return@withTransaction ApprovalResult.VERSION_MISMATCH
                }
                if (action.dataRevision != item.dataRevision) {
                    transitionApproval(id, ApprovalStatus.PENDING, ApprovalStatus.INVALIDATED, null)
                    return@withTransaction ApprovalResult.DATA_CHANGED
                }
                if (action.state != ActionState.APPROVAL_REQUIRED.name) {
                    transitionApproval(id, ApprovalStatus.PENDING, ApprovalStatus.INVALIDATED, null)
                    return@withTransaction ApprovalResult.NOT_READY
                }

                check(transitionAction(action, ActionState.APPROVED, now, "APPROVAL_GRANTED"))
                check(transitionApproval(id, ApprovalStatus.PENDING, ApprovalStatus.APPROVED, now))
                ActionAuditRecorder.record(
                    database, item.actionId, "APPROVAL_GRANTED", now,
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
        check(session.database === database)
        database.withTransaction {
            val item = approvals.get(id)
                ?: return@withTransaction ApprovalResult.NOT_FOUND
            val currentStatus = runCatching {
                ApprovalStatus.valueOf(item.status)
            }.getOrNull() ?: return@withTransaction ApprovalResult.NOT_READY
            val targetStatus = when (currentStatus) {
                ApprovalStatus.APPROVED -> ApprovalStatus.REVOKED
                ApprovalStatus.POLICY_AUTHORIZED -> ApprovalStatus.INVALIDATED
                else -> return@withTransaction ApprovalResult.NOT_READY
            }
            if (transitionApproval(
                id, currentStatus, targetStatus, item.approvedAtEpochMillis
            )) {
                ActionAuditRecorder.record(
                    database, item.actionId,
                    if (currentStatus == ApprovalStatus.POLICY_AUTHORIZED)
                        "STRICT_POLICY_AUTHORIZATION_REVOKED" else "APPROVAL_REVOKED",
                    System.currentTimeMillis(),
                    approvalId = id,
                    fromState = currentStatus.name,
                    toState = targetStatus.name,
                    reasonCode = targetStatus.name
                )
                ApprovalResult.REVOKED
            } else ApprovalResult.NOT_READY
        }
    }

    private suspend fun changePending(
        id: String,
        target: ApprovalStatus,
        result: ApprovalResult
    ): ApprovalResult = coordinator.withOperation { session ->
        check(session.database === database)
        database.withTransaction {
            val item = approvals.get(id)
                ?: return@withTransaction ApprovalResult.NOT_FOUND
            if (item.status != ApprovalStatus.PENDING.name)
                return@withTransaction ApprovalResult.NOT_PENDING
            if (transitionApproval(id, ApprovalStatus.PENDING, target, null)) {
                ActionAuditRecorder.record(
                    database, item.actionId,
                    if (target == ApprovalStatus.REJECTED) "APPROVAL_REJECTED" else "APPROVAL_CHANGED",
                    System.currentTimeMillis(),
                    approvalId = id,
                    fromState = ApprovalStatus.PENDING.name,
                    toState = target.name,
                    reasonCode = target.name
                )
                result
            } else ApprovalResult.NOT_PENDING
        }
    }

    suspend fun revalidate(request: RevalidationRequest): RevalidationResult =
        coordinator.withOperation { session ->
            check(session.database === database)
            val decision = evaluate(context(request), request.authorizationEvidenceId)
            database.withTransaction { validate(request, decision) }
        }

    suspend fun reserveForExecution(request: ExecutionRequest): ApprovalResult =
        coordinator.withOperation { session ->
            check(session.database === database)
            require(request.executionId.isNotBlank())
            require(request.idempotencyKey.isNotBlank())
            require(request.correlationId.isNotBlank())
            require(request.recoveryHandlerKey.isNotBlank())

            val revalidation = request.revalidation
            val decision = evaluate(context(revalidation), revalidation.authorizationEvidenceId)

            database.withTransaction {
                val attempts = database.executionAttemptDao()
                if (attempts.getByIdempotencyKey(request.idempotencyKey) != null ||
                    attempts.getByExecutionId(request.executionId) != null
                ) return@withTransaction ApprovalResult.CONSUMED

                val validation = validate(revalidation, decision)
                if (validation != RevalidationResult.READY) {
                    ActionAuditRecorder.record(
                        database, revalidation.actionId, "EXECUTION_BLOCKED",
                        revalidation.nowEpochMillis,
                        executionId = request.executionId,
                        approvalId = revalidation.approvalId,
                        correlationId = request.correlationId,
                        reasonCode = validation.name
                    )
                    return@withTransaction when (validation) {
                        RevalidationResult.CONSUMED -> ApprovalResult.CONSUMED
                        RevalidationResult.EXPIRED -> ApprovalResult.EXPIRED
                        RevalidationResult.DATA_CHANGED -> ApprovalResult.DATA_CHANGED
                        RevalidationResult.VERSION_MISMATCH -> ApprovalResult.VERSION_MISMATCH
                        RevalidationResult.ACTION_MISMATCH -> ApprovalResult.ACTION_MISMATCH
                        RevalidationResult.PURPOSE_MISMATCH -> ApprovalResult.PURPOSE_MISMATCH
                        RevalidationResult.PERMISSION_DENIED -> ApprovalResult.PERMISSION_DENIED
                        RevalidationResult.CONFLICT -> ApprovalResult.CONFLICT
                        RevalidationResult.NOT_FOUND -> ApprovalResult.NOT_FOUND
                        else -> ApprovalResult.NOT_READY
                    }
                }

                val item = approvals.get(revalidation.approvalId)
                    ?: return@withTransaction ApprovalResult.NOT_FOUND
                val action = actions.get(revalidation.actionId)
                    ?: return@withTransaction ApprovalResult.NOT_FOUND
                val strictPolicyAuthorization =
                    revalidation.mode == SubmissionMode.STRICT &&
                        revalidation.authorizationEvidenceId != null
                val expectedState = if (strictPolicyAuthorization)
                    ActionState.PROPOSED else ActionState.APPROVED
                val expectedApproval = if (strictPolicyAuthorization)
                    ApprovalStatus.POLICY_AUTHORIZED else ApprovalStatus.APPROVED

                check(transitionAction(
                    action, ActionState.EXECUTING,
                    revalidation.nowEpochMillis, "EXECUTION_RESERVED",
                    allowStrictExecution = revalidation.mode == SubmissionMode.STRICT
                )) { "Não foi possível reservar a ação." }
                val consumedStatus = if (strictPolicyAuthorization)
                    ApprovalStatus.POLICY_CONSUMED else ApprovalStatus.CONSUMED
                check(transitionApproval(
                    revalidation.approvalId, expectedApproval,
                    consumedStatus, item.approvedAtEpochMillis
                )) { "A autorização/aprovação já foi consumida." }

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

                val evidence =
                    (decision as? AuthorizationDecision.Authorized)?.evidence
                val policyAuthorized = strictPolicyAuthorization && evidence != null
                ActionAuditRecorder.record(
                    database, revalidation.actionId, "EXECUTION_RESERVED",
                    revalidation.nowEpochMillis,
                    executionId = request.executionId,
                    approvalId = revalidation.approvalId,
                    correlationId = request.correlationId,
                    fromState = expectedState.name,
                    toState = ActionState.EXECUTING.name,
                    reasonCode = if (policyAuthorized)
                        "STRICT_POLICY_RESERVED" else "HUMAN_APPROVAL_RESERVED",
                    details = if (policyAuthorized) {
                        "origin=STRICT_POLICY;policyId=${evidence!!.policyId};policyVersion=${evidence.policyVersion};evidenceId=${evidence.evidenceId}"
                    } else {
                        "origin=HUMAN_APPROVAL;approvalId=${revalidation.approvalId}"
                    }
                )
                ApprovalResult.RESERVED
            }
        }

    private suspend fun validate(
        request: RevalidationRequest,
        decision: AuthorizationDecision
    ): RevalidationResult {
        val item = approvals.get(request.approvalId)
            ?: return RevalidationResult.NOT_FOUND
        val strictPolicyAuthorization =
            request.mode == SubmissionMode.STRICT &&
                request.authorizationEvidenceId != null
        val expectedStatus = if (strictPolicyAuthorization)
            ApprovalStatus.POLICY_AUTHORIZED else ApprovalStatus.APPROVED
        if (item.status == ApprovalStatus.CONSUMED.name ||
            item.status == ApprovalStatus.POLICY_CONSUMED.name
        ) return RevalidationResult.CONSUMED
        if (item.status != expectedStatus.name)
            return RevalidationResult.NOT_APPROVED
        if (strictPolicyAuthorization &&
            request.authorizationEvidenceId != item.approvalId
        ) return RevalidationResult.PERMISSION_DENIED
        if (item.actionId != request.actionId)
            return RevalidationResult.ACTION_MISMATCH
        if (item.purpose != request.purpose)
            return RevalidationResult.PURPOSE_MISMATCH

        if (request.nowEpochMillis >= item.expiresAtEpochMillis) {
            return if (transitionApproval(
                item.approvalId, expectedStatus, ApprovalStatus.EXPIRED,
                item.approvedAtEpochMillis
            )) RevalidationResult.EXPIRED else RevalidationResult.NOT_READY
        }

        val action = actions.get(item.actionId)
            ?: return RevalidationResult.NOT_FOUND
        if (action.actionVersion != item.actionVersion ||
            request.actionVersion != item.actionVersion
        ) {
            transitionApproval(
                item.approvalId, expectedStatus, ApprovalStatus.INVALIDATED,
                item.approvedAtEpochMillis
            )
            return RevalidationResult.VERSION_MISMATCH
        }
        if (action.dataRevision != item.dataRevision ||
            request.dataRevision != item.dataRevision
        ) {
            return if (transitionApproval(
                item.approvalId, expectedStatus, ApprovalStatus.INVALIDATED,
                item.approvedAtEpochMillis
            )) RevalidationResult.DATA_CHANGED else RevalidationResult.NOT_READY
        }

        val expectedActionState = if (strictPolicyAuthorization)
            ActionState.PROPOSED.name else ActionState.APPROVED.name
        if (action.state != expectedActionState)
            return RevalidationResult.NOT_READY

        return when (decision) {
            is AuthorizationDecision.Authorized -> {
                val evidence = decision.evidence
                if (!evidence.matches(context(request))) {
                    RevalidationResult.PERMISSION_DENIED
                } else if (
                    request.authorizationEvidenceId != null &&
                    request.authorizationEvidenceId != evidence.evidenceId
                ) {
                    RevalidationResult.PERMISSION_DENIED
                } else if (
                    strictPolicyAuthorization &&
                    evidence.evidenceId != item.approvalId
                ) {
                    RevalidationResult.PERMISSION_DENIED
                } else {
                    RevalidationResult.READY
                }
            }
            // A decisão RequiresApproval só fica satisfeita depois de uma
            // aprovação humana persistida e ainda válida. A política técnica
            // é reavaliada acima e Denied/Conflict continuam sempre a bloquear.
            AuthorizationDecision.RequiresApproval ->
                if (item.status == ApprovalStatus.APPROVED.name &&
                    action.state == ActionState.APPROVED.name
                ) RevalidationResult.READY else RevalidationResult.NOT_APPROVED
            AuthorizationDecision.Denied -> RevalidationResult.PERMISSION_DENIED
            AuthorizationDecision.Conflict -> RevalidationResult.CONFLICT
        }
    }

    private fun context(request: RevalidationRequest) = AuthorizationContext(
        actionId = request.actionId,
        actionVersion = request.actionVersion,
        dataRevision = request.dataRevision,
        purpose = request.purpose,
        principalId = request.principalId,
        scopeId = request.scopeId,
        mode = request.mode,
        nowEpochMillis = request.nowEpochMillis
    )

    private suspend fun evaluate(
        context: AuthorizationContext,
        evidenceId: String?
    ): AuthorizationDecision = try {
        authorizationProvider.evaluate(context, evidenceId)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        AuthorizationDecision.Denied
    }

    private suspend fun transitionApproval(
        id: String,
        from: ApprovalStatus,
        to: ApprovalStatus,
        approvedAt: Long?
    ): Boolean {
        ApprovalPolicy.requireTransition(from, to)
        return approvals.compareAndSet(id, from.name, to.name, approvedAt) == 1
    }

    private suspend fun transitionAction(
        action: ActionStateEntity,
        target: ActionState,
        now: Long,
        reason: String,
        allowStrictExecution: Boolean = false
    ): Boolean {
        val current = ActionState.valueOf(action.state)
        if (!(allowStrictExecution &&
                current == ActionState.PROPOSED &&
                target == ActionState.EXECUTING)
        ) {
            ActionStateMachine.requireTransition(current, target)
        }
        return actions.compareAndSet(
            action.actionId, current.name, action.actionVersion,
            target.name, action.actionVersion, action.dataRevision,
            now, reason
        ) == 1
    }
}
