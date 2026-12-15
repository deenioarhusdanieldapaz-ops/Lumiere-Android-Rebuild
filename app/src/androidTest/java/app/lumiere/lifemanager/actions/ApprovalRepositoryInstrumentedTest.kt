package app.lumiere.lifemanager.actions

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lumiere.lifemanager.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ApprovalRepositoryInstrumentedTest {

    private fun trustedTestProvider(): ActionAuthorizationProvider =
    ActionAuthorizationProvider { context, presentedEvidenceId ->
        val evidenceId = presentedEvidenceId ?: "evidence-${context.actionId}"
        AuthorizationDecision.Authorized(
            AuthorizationEvidence(
                evidenceId = evidenceId,
                policyId = "test-policy",
                policyVersion = 1L,
                actionId = context.actionId,
                actionVersion = context.actionVersion,
                dataRevision = context.dataRevision,
                purpose = context.purpose,
                principalId = context.principalId,
                scopeId = context.scopeId,
                expiresAtEpochMillis = maxOf(context.nowEpochMillis + 10_000L, 100_000L)
            )
        )
    }

    private fun repository(db: AppDatabase) =
        ApprovalRepository(db, authorizationProvider = trustedTestProvider())

    private fun database(): AppDatabase =
        Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java
        ).allowMainThreadQueries().build()

    private suspend fun seedProposedAction(db: AppDatabase) {
        db.actionStateDao().insert(
            ActionStateEntity(
                actionId = "action-1",
                state = ActionState.PROPOSED.name,
                actionVersion = 1L,
                dataRevision = 1L,
                updatedAtEpochMillis = 10L,
                reasonCode = "TEST"
            )
        )
    }

    private suspend fun seedAction(db: AppDatabase) {
        db.actionStateDao().insert(
            ActionStateEntity(
                actionId = "action-1",
                state = ActionState.APPROVAL_REQUIRED.name,
                actionVersion = 1L,
                dataRevision = 1L,
                updatedAtEpochMillis = 10L,
                reasonCode = "TEST"
            )
        )
    }

    private suspend fun prepareApproved(
        db: AppDatabase,
        expiresAt: Long = 1_000L
    ): ApprovalRepository {
        seedAction(db)
        val repository = repository(db)

        assertEquals(
            ApprovalResult.CREATED,
            repository.createPending(
                "approval-1", "action-1", 1L, 1L,
                "EXECUTE_TASK", 10L, expiresAt
            )
        )

        assertEquals(
            ApprovalResult.APPROVED,
            repository.approve("approval-1", 20L)
        )
        return repository
    }

    private fun request(
        purpose: String = "EXECUTE_TASK",
        permission: Boolean = true,
        conflict: Boolean = false
    ) = RevalidationRequest(
        approvalId = "approval-1",
        actionId = "action-1",
        actionVersion = 1L,
        dataRevision = 1L,
        purpose = purpose,
        nowEpochMillis = 30L,
        permissionGranted = permission,
        hasConflict = conflict,
        principalId = "test-owner",
        scopeId = "test-scope"
    )

    private fun executionRequest() = ExecutionRequest(
        executionId = "execution-1",
        idempotencyKey = "idempotency-1",
        correlationId = "correlation-1",
        revalidation = request(),
        recoveryHandlerKey = "test.action.recovery"
    )

    @Test
    fun approvalCanBeReservedOnlyOnce(): Unit = runBlocking {
        val db = database()
        try {
            val repository = prepareApproved(db)

            assertEquals(
                RevalidationResult.READY,
                repository.revalidate(request())
            )
            assertEquals(
                ApprovalResult.RESERVED,
                repository.reserveForExecution(executionRequest())
            )
            assertEquals(
                ApprovalResult.CONSUMED,
                repository.reserveForExecution(executionRequest())
            )

            val attempt = db.executionAttemptDao()
                .getByExecutionId("execution-1")

            assertEquals("action-1", attempt?.actionId)
            assertEquals("approval-1", attempt?.approvalId)
            assertEquals("idempotency-1", attempt?.idempotencyKey)
            assertEquals("test.action.recovery", attempt?.recoveryHandlerKey)
            assertEquals("RESERVED", attempt?.status)
            assertEquals(0, attempt?.attemptCount)

            assertEquals(
                ActionState.EXECUTING.name,
                db.actionStateDao().get("action-1")?.state
            )
            assertEquals(
                ApprovalStatus.CONSUMED.name,
                db.actionApprovalDao().get("approval-1")?.status
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun concurrentReservationsCannotExecuteTwice(): Unit = runBlocking {
        val db = database()
        try {
            val repository = prepareApproved(db)

            val first = async(Dispatchers.IO) {
                repository.reserveForExecution(executionRequest())
            }
            val second = async(Dispatchers.IO) {
                repository.reserveForExecution(executionRequest())
            }

            val results = listOf(first.await(), second.await())

            assertEquals(
                1,
                results.count { it == ApprovalResult.RESERVED }
            )
            assertTrue(
                results.all {
                    it == ApprovalResult.RESERVED ||
                    it == ApprovalResult.CONSUMED ||
                    it == ApprovalResult.NOT_READY
                }
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun concurrentStrictReservationsCannotConsumePolicyAuthorizationTwice(): Unit = runBlocking {
        val db = database()
        try {
            seedProposedAction(db)
            val repository = repository(db)
            val submission = repository.submit(
                mode = SubmissionMode.STRICT,
                approvalId = "unused-pending-id",
                actionId = "action-1",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_TASK",
                principalId = "test-owner",
                scopeId = "test-scope",
                now = 20L,
                expiresAt = 900L
            )
            assertEquals(
                SubmissionStatus.AUTOMATICALLY_AUTHORIZED,
                submission.status
            )
            val evidenceId = requireNotNull(submission.authorizationEvidenceId)
            val strictRequest = RevalidationRequest(
                approvalId = evidenceId,
                actionId = "action-1",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_TASK",
                nowEpochMillis = 30L,
                mode = SubmissionMode.STRICT,
                authorizationEvidenceId = evidenceId,
                principalId = "test-owner",
                scopeId = "test-scope",
                permissionGranted = false,
                hasConflict = false
            )
            val execution = ExecutionRequest(
                "execution-strict-race",
                "key-strict-race",
                "correlation-strict-race",
                strictRequest,
                "test.action.recovery"
            )

            val first = async(Dispatchers.IO) {
                repository.reserveForExecution(execution)
            }
            val second = async(Dispatchers.IO) {
                repository.reserveForExecution(execution)
            }
            val results = listOf(first.await(), second.await())

            assertEquals(
                1,
                results.count { it == ApprovalResult.RESERVED }
            )
            assertTrue(
                results.all {
                    it == ApprovalResult.RESERVED ||
                    it == ApprovalResult.CONSUMED ||
                    it == ApprovalResult.NOT_READY
                }
            )
            assertEquals(
                ApprovalStatus.POLICY_CONSUMED.name,
                db.actionApprovalDao().get(evidenceId)?.status
            )
            assertEquals(
                1,
                db.executionAttemptDao().getByExecutionId("execution-strict-race")
                    .let { if (it == null) 0 else 1 }
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun expiredPendingApprovalCannotBeApproved(): Unit = runBlocking {
        val db = database()
        try {
            seedAction(db)
            val repository = ApprovalRepository(db)

            repository.createPending(
                "approval-1", "action-1", 1L, 1L,
                "EXECUTE_TASK", 10L, 100L
            )

            assertEquals(
                ApprovalResult.EXPIRED,
                repository.approve("approval-1", 100L)
            )
            assertEquals(
                ApprovalStatus.EXPIRED.name,
                db.actionApprovalDao().get("approval-1")?.status
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun changedDataInvalidatesPendingApproval(): Unit = runBlocking {
        val db = database()
        try {
            seedAction(db)
            val repository = ApprovalRepository(db)

            repository.createPending(
                "approval-1", "action-1", 1L, 1L,
                "EXECUTE_TASK", 10L, 1_000L
            )

            db.actionStateDao().compareAndSet(
                "action-1",
                ActionState.APPROVAL_REQUIRED.name,
                1L,
                ActionState.APPROVAL_REQUIRED.name,
                1L,
                2L,
                25L,
                "DATA_CHANGED"
            )

            assertEquals(
                ApprovalResult.DATA_CHANGED,
                repository.approve("approval-1", 30L)
            )
            assertEquals(
                ApprovalStatus.INVALIDATED.name,
                db.actionApprovalDao().get("approval-1")?.status
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun revalidationChecksPurposePermissionAndConflict(): Unit = runBlocking {
        val db = database()
        try {
            val repository = prepareApproved(db)

            assertEquals(
                RevalidationResult.PURPOSE_MISMATCH,
                repository.revalidate(request(purpose = "OTHER"))
            )
            // Os Booleanos antigos são ignorados; só o provider confiável decide.
            assertEquals(
                RevalidationResult.READY,
                repository.revalidate(request(permission = false))
            )
            assertEquals(
                RevalidationResult.READY,
                repository.revalidate(request(conflict = true))
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun strictPolicyAuthorizationIsPersistedAndConsumedSeparately(): Unit = runBlocking {
        val db = database()
        try {
            seedProposedAction(db)
            val repository = repository(db)
            val submission = repository.submit(
                mode = SubmissionMode.STRICT,
                approvalId = "unused-pending-id",
                actionId = "action-1",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_TASK",
                principalId = "test-owner",
                scopeId = "test-scope",
                now = 20L,
                expiresAt = 900L
            )
            assertEquals(SubmissionStatus.AUTOMATICALLY_AUTHORIZED, submission.status)
            val evidenceId = submission.authorizationEvidenceId!!
            assertEquals(evidenceId, submission.approvalId)

            val request = RevalidationRequest(
                approvalId = evidenceId,
                actionId = "action-1",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_TASK",
                nowEpochMillis = 30L,
                permissionGranted = false,
                hasConflict = true,
                mode = SubmissionMode.STRICT,
                authorizationEvidenceId = evidenceId,
                principalId = "test-owner",
                scopeId = "test-scope"
            )
            assertEquals(RevalidationResult.READY, repository.revalidate(request))
            assertEquals(
                ApprovalResult.RESERVED,
                repository.reserveForExecution(
                    ExecutionRequest(
                        "execution-strict", "key-strict", "correlation-strict",
                        request, "test.action.recovery"
                    )
                )
            )
            assertEquals(
                ApprovalStatus.POLICY_CONSUMED.name,
                db.actionApprovalDao().get(evidenceId)?.status
            )
            assertEquals(
                ActionState.EXECUTING.name,
                db.actionStateDao().get("action-1")?.state
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun strictWithoutAutomaticAuthorizationRequiresHumanApproval(): Unit = runBlocking {
        val db = database()
        try {
            seedProposedAction(db)
            val requiresApproval = ActionAuthorizationProvider { _, _ ->
                AuthorizationDecision.RequiresApproval
            }
            val repository = ApprovalRepository(
                db, authorizationProvider = requiresApproval
            )
            val outcome = repository.submit(
                mode = SubmissionMode.STRICT,
                approvalId = "strict-pending",
                actionId = "action-1",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_TASK",
                principalId = "test-owner",
                scopeId = "test-scope",
                now = 20L,
                expiresAt = 900L
            )
            assertEquals(SubmissionStatus.PENDING_APPROVAL, outcome.status)
            assertEquals(
                ApprovalStatus.PENDING.name,
                db.actionApprovalDao().get("strict-pending")?.status
            )
            assertEquals(
                ActionState.APPROVAL_REQUIRED.name,
                db.actionStateDao().get("action-1")?.state
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun strictHumanApprovalCanBeReservedAndExecuted(): Unit = runBlocking {
        val db = database()
        try {
            seedProposedAction(db)
            val requiresApproval = ActionAuthorizationProvider { _, _ ->
                AuthorizationDecision.RequiresApproval
            }
            val repository = ApprovalRepository(
                db, authorizationProvider = requiresApproval
            )
            val submission = repository.submit(
                mode = SubmissionMode.STRICT,
                approvalId = "strict-human-approval",
                actionId = "action-1",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_TASK",
                principalId = "test-owner",
                scopeId = "test-scope",
                now = 20L,
                expiresAt = 900L
            )
            assertEquals(SubmissionStatus.PENDING_APPROVAL, submission.status)
            assertEquals(
                ApprovalResult.APPROVED,
                repository.approve("strict-human-approval", 30L)
            )

            val strictHumanRequest = RevalidationRequest(
                approvalId = "strict-human-approval",
                actionId = "action-1",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_TASK",
                nowEpochMillis = 40L,
                permissionGranted = false,
                hasConflict = true,
                mode = SubmissionMode.STRICT,
                authorizationEvidenceId = null,
                principalId = "test-owner",
                scopeId = "test-scope"
            )
            val execution = ExecutionRequest(
                "execution-strict-human",
                "key-strict-human",
                "correlation-strict-human",
                strictHumanRequest,
                "test.action.recovery"
            )

            assertEquals(
                RevalidationResult.READY,
                repository.revalidate(strictHumanRequest)
            )
            assertEquals(
                ApprovalResult.RESERVED,
                repository.reserveForExecution(execution)
            )
            assertEquals(
                ApprovalStatus.CONSUMED.name,
                db.actionApprovalDao().get("strict-human-approval")?.status
            )
            assertEquals(
                ActionState.EXECUTING.name,
                db.actionStateDao().get("action-1")?.state
            )
            assertEquals(
                "strict-human-approval",
                db.executionAttemptDao()
                    .getByExecutionId("execution-strict-human")?.approvalId
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun strictHumanApprovalStillBlocksTechnicalDenialAndConflict(): Unit = runBlocking {
        for (blockedDecision in listOf(
            AuthorizationDecision.Denied,
            AuthorizationDecision.Conflict
        )) {
            val db = database()
            try {
                seedProposedAction(db)
                var currentDecision: AuthorizationDecision =
                    AuthorizationDecision.RequiresApproval
                val provider = ActionAuthorizationProvider { _, _ -> currentDecision }
                val repository = ApprovalRepository(
                    db, authorizationProvider = provider
                )
                val submission = repository.submit(
                    mode = SubmissionMode.STRICT,
                    approvalId = "strict-blocked",
                    actionId = "action-1",
                    actionVersion = 1L,
                    dataRevision = 1L,
                    purpose = "EXECUTE_TASK",
                    principalId = "test-owner",
                    scopeId = "test-scope",
                    now = 20L,
                    expiresAt = 900L
                )
                assertEquals(SubmissionStatus.PENDING_APPROVAL, submission.status)
                assertEquals(
                    ApprovalResult.APPROVED,
                    repository.approve("strict-blocked", 30L)
                )

                currentDecision = blockedDecision
                val strictRequest = RevalidationRequest(
                    approvalId = "strict-blocked",
                    actionId = "action-1",
                    actionVersion = 1L,
                    dataRevision = 1L,
                    purpose = "EXECUTE_TASK",
                    nowEpochMillis = 40L,
                    permissionGranted = true,
                    hasConflict = false,
                    mode = SubmissionMode.STRICT,
                    principalId = "test-owner",
                    scopeId = "test-scope"
                )
                val result = repository.reserveForExecution(
                    ExecutionRequest(
                        "execution-blocked",
                        "key-blocked",
                        "correlation-blocked",
                        strictRequest,
                        "test.action.recovery"
                    )
                )
                assertEquals(
                    if (blockedDecision == AuthorizationDecision.Denied)
                        ApprovalResult.PERMISSION_DENIED else ApprovalResult.CONFLICT,
                    result
                )
                assertEquals(
                    ApprovalStatus.APPROVED.name,
                    db.actionApprovalDao().get("strict-blocked")?.status
                )
                assertEquals(
                    ActionState.APPROVED.name,
                    db.actionStateDao().get("action-1")?.state
                )
                assertEquals(
                    null,
                    db.executionAttemptDao().getByExecutionId("execution-blocked")
                )
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun approvalModeAlwaysCreatesPendingEvenWhenPolicyCouldAuthorize(): Unit = runBlocking {
        val db = database()
        try {
            seedProposedAction(db)
            val repository = repository(db)
            val outcome = repository.submit(
                mode = SubmissionMode.APPROVAL,
                approvalId = "mandatory-approval",
                actionId = "action-1",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_TASK",
                principalId = "test-owner",
                scopeId = "test-scope",
                now = 20L,
                expiresAt = 900L
            )
            assertEquals(SubmissionStatus.PENDING_APPROVAL, outcome.status)
            assertEquals(
                ApprovalStatus.PENDING.name,
                db.actionApprovalDao().get("mandatory-approval")?.status
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun approvalModeIsBlockedWhenTechnicalPolicyDenies(): Unit = runBlocking {
        val db = database()
        try {
            seedProposedAction(db)
            val denyingProvider = ActionAuthorizationProvider { _, _ ->
                AuthorizationDecision.Denied
            }
            val repository = ApprovalRepository(db, authorizationProvider = denyingProvider)
            val outcome = repository.submit(
                mode = SubmissionMode.APPROVAL,
                approvalId = "approval-denied",
                actionId = "action-1",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_TASK",
                principalId = "test-owner",
                scopeId = "test-scope",
                now = 20L,
                expiresAt = 900L
            )
            assertEquals(SubmissionStatus.BLOCKED, outcome.status)
            assertEquals(null, db.actionApprovalDao().get("approval-denied"))
            assertEquals(
                ActionState.PROPOSED.name,
                db.actionStateDao().get("action-1")?.state
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun strictAuthorizationDenialAndConflictNeverCreateApproval(): Unit = runBlocking {
        for (decision in listOf(
            AuthorizationDecision.Denied,
            AuthorizationDecision.Conflict
        )) {
            val db = database()
            try {
                seedProposedAction(db)
                val provider = ActionAuthorizationProvider { _, _ -> decision }
                val repository = ApprovalRepository(db, authorizationProvider = provider)
                val outcome = repository.submit(
                    mode = SubmissionMode.STRICT,
                    approvalId = "must-not-be-created",
                    actionId = "action-1",
                    actionVersion = 1L,
                    dataRevision = 1L,
                    purpose = "EXECUTE_TASK",
                    principalId = "test-owner",
                    scopeId = "test-scope",
                    now = 20L,
                    expiresAt = 900L
                )
                assertEquals(
                    if (decision == AuthorizationDecision.Conflict)
                        SubmissionStatus.CONFLICT else SubmissionStatus.BLOCKED,
                    outcome.status
                )
                assertEquals(null, db.actionApprovalDao().get("must-not-be-created"))
                assertEquals(
                    ActionState.PROPOSED.name,
                    db.actionStateDao().get("action-1")?.state
                )
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun defaultProviderDeniesStrictAutomaticExecution(): Unit = runBlocking {
        val db = database()
        try {
            seedProposedAction(db)
            val repository = ApprovalRepository(db)
            val outcome = repository.submit(
                mode = SubmissionMode.STRICT,
                approvalId = "no-auto-approval",
                actionId = "action-1",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_TASK",
                principalId = "test-owner",
                scopeId = "test-scope",
                now = 20L,
                expiresAt = 900L
            )
            assertEquals(SubmissionStatus.BLOCKED, outcome.status)
            assertEquals(
                ActionState.PROPOSED.name,
                db.actionStateDao().get("action-1")?.state
            )
            assertEquals(null, db.actionApprovalDao().get("no-auto-approval"))
        } finally {
            db.close()
        }
    }

    @Test
    fun changedVersionInvalidatesPreviouslyIssuedPolicyEvidence(): Unit = runBlocking {
        val db = database()
        try {
            seedProposedAction(db)
            val repository = repository(db)
            val submission = repository.submit(
                mode = SubmissionMode.STRICT,
                approvalId = "unused",
                actionId = "action-1",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_TASK",
                principalId = "test-owner",
                scopeId = "test-scope",
                now = 20L,
                expiresAt = 900L
            )
            val evidenceId = submission.authorizationEvidenceId!!
            db.actionStateDao().compareAndSet(
                "action-1",
                ActionState.PROPOSED.name,
                1L,
                ActionState.PROPOSED.name,
                2L,
                1L,
                25L,
                "VERSION_CHANGED"
            )
            val request = RevalidationRequest(
                approvalId = evidenceId,
                actionId = "action-1",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_TASK",
                nowEpochMillis = 30L,
                permissionGranted = true,
                hasConflict = false,
                mode = SubmissionMode.STRICT,
                authorizationEvidenceId = evidenceId,
                principalId = "test-owner",
                scopeId = "test-scope"
            )
            assertEquals(
                RevalidationResult.VERSION_MISMATCH,
                repository.revalidate(request)
            )
            assertEquals(
                ApprovalStatus.INVALIDATED.name,
                db.actionApprovalDao().get(evidenceId)?.status
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun publicStateRepositoryCannotBypassExecutionReservation(): Unit = runBlocking {
        val db = database()
        try {
            db.actionStateDao().insert(
                ActionStateEntity(
                    actionId = "action-1",
                    state = ActionState.APPROVED.name,
                    actionVersion = 1L,
                    dataRevision = 1L,
                    updatedAtEpochMillis = 10L,
                    reasonCode = "TEST"
                )
            )
            val repository = ActionStateRepository(db)
            try {
                repository.transition(
                    actionId = "action-1",
                    expectedState = ActionState.APPROVED,
                    targetState = ActionState.EXECUTING,
                    expectedActionVersion = 1L,
                    newDataRevision = 1L,
                    nowEpochMillis = 20L,
                    reasonCode = "BYPASS_ATTEMPT"
                )
                throw AssertionError("A transição direta para EXECUTING devia ser bloqueada.")
            } catch (expected: IllegalArgumentException) {
                assertEquals(
                    ActionState.APPROVED.name,
                    db.actionStateDao().get("action-1")?.state
                )
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun rejectedApprovalCannotBeApprovedLater(): Unit = runBlocking {
        val db = database()
        try {
            seedAction(db)
            val repository = ApprovalRepository(db)

            repository.createPending(
                "approval-1", "action-1", 1L, 1L,
                "EXECUTE_TASK", 10L, 1_000L
            )

            assertEquals(
                ApprovalResult.REJECTED,
                repository.reject("approval-1")
            )
            assertEquals(
                ApprovalResult.NOT_PENDING,
                repository.approve("approval-1", 20L)
            )
            assertEquals(
                ApprovalStatus.REJECTED.name,
                db.actionApprovalDao().get("approval-1")?.status
            )
        } finally {
            db.close()
        }
    }
}
