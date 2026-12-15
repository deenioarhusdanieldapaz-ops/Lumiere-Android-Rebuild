package app.lumiere.lifemanager.actions

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lumiere.lifemanager.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class ActionExecutorInstrumentedTest {

    private lateinit var db: AppDatabase
    private lateinit var approvals: ApprovalRepository
    private lateinit var executor: ActionExecutor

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

    @Before
    fun setUp() {
        val context: Context =
            InstrumentationRegistry.getInstrumentation().targetContext

        db = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).allowMainThreadQueries().build()

        approvals = ApprovalRepository(db, authorizationProvider = trustedTestProvider())
        executor = ActionExecutor(db, approvals)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun approvedRequest(
        actionId: String = "action-1",
        approvalId: String = "approval-1",
        executionId: String = "execution-1",
        key: String = "idempotency-1"
    ): ExecutionRequest {
        db.actionStateDao().insert(
            ActionStateEntity(
                actionId = actionId,
                state = ActionState.APPROVAL_REQUIRED.name,
                actionVersion = 1L,
                dataRevision = 1L,
                updatedAtEpochMillis = 10L,
                reasonCode = null
            )
        )

        assertEquals(
            ApprovalResult.CREATED,
            approvals.createPending(
                approvalId, actionId, 1L, 1L,
                "EXECUTE_ACTION", 10L, 1000L
            )
        )

        assertEquals(
            ApprovalResult.APPROVED,
            approvals.approve(approvalId, 20L)
        )

        return ExecutionRequest(
            executionId,
            key,
            "correlation-$actionId",
            RevalidationRequest(
                approvalId, actionId, 1L, 1L,
                "EXECUTE_ACTION", 30L, true, false,
                principalId = "test-owner",
                scopeId = "test-scope"
            ),
            "test.action.recovery"
        )
    }

    private suspend fun strictRequest(): ExecutionRequest {
        db.actionStateDao().insert(
            ActionStateEntity(
                actionId = "action-strict",
                state = ActionState.PROPOSED.name,
                actionVersion = 1L,
                dataRevision = 1L,
                updatedAtEpochMillis = 10L,
                reasonCode = null
            )
        )
        val submission = approvals.submit(
            mode = SubmissionMode.STRICT,
            approvalId = "unused-pending",
            actionId = "action-strict",
            actionVersion = 1L,
            dataRevision = 1L,
            purpose = "EXECUTE_ACTION",
            principalId = "test-owner",
            scopeId = "test-scope",
            now = 20L,
            expiresAt = 1_000L
        )
        check(submission.status == SubmissionStatus.AUTOMATICALLY_AUTHORIZED)
        val evidenceId = requireNotNull(submission.authorizationEvidenceId)
        return ExecutionRequest(
            "execution-strict",
            "idempotency-strict",
            "correlation-strict",
            RevalidationRequest(
                approvalId = evidenceId,
                actionId = "action-strict",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_ACTION",
                nowEpochMillis = 30L,
                permissionGranted = false,
                hasConflict = true,
                mode = SubmissionMode.STRICT,
                authorizationEvidenceId = evidenceId,
                principalId = "test-owner",
                scopeId = "test-scope"
            ),
            "test.action.recovery"
        )
    }

    @Test
    fun strictPolicyAuthorizedExecutionPersistsWithPolicyOrigin(): Unit = runBlocking {
        val request = strictRequest()
        val result = executor.execute(request) { _ -> "strict-effect-persisted" }

        assertEquals(ExecutionStatus.EXECUTED, result.status)
        assertEquals(
            ActionState.EXECUTED.name,
            db.actionStateDao().get("action-strict")?.state
        )
        assertEquals(
            ApprovalStatus.POLICY_CONSUMED.name,
            db.actionApprovalDao().get(request.revalidation.approvalId)?.status
        )
        val record = db.executionRecordDao().getByIdempotencyKey("idempotency-strict")
        assertEquals(request.revalidation.approvalId, record?.approvalId)
        assertEquals("strict-effect-persisted", record?.resultPayload)
    }

    @Test
    fun strictHumanApprovalExecutesEffectAndPersistsHumanOrigin(): Unit = runBlocking {
        db.actionStateDao().insert(
            ActionStateEntity(
                actionId = "action-strict-human",
                state = ActionState.PROPOSED.name,
                actionVersion = 1L,
                dataRevision = 1L,
                updatedAtEpochMillis = 10L,
                reasonCode = null
            )
        )
        val requiresApproval = ActionAuthorizationProvider { _, _ ->
            AuthorizationDecision.RequiresApproval
        }
        val humanApprovals = ApprovalRepository(
            db, authorizationProvider = requiresApproval
        )
        val humanExecutor = ActionExecutor(db, humanApprovals)
        val submission = humanApprovals.submit(
            mode = SubmissionMode.STRICT,
            approvalId = "approval-strict-human",
            actionId = "action-strict-human",
            actionVersion = 1L,
            dataRevision = 1L,
            purpose = "EXECUTE_ACTION",
            principalId = "test-owner",
            scopeId = "test-scope",
            now = 20L,
            expiresAt = 1_000L
        )
        assertEquals(SubmissionStatus.PENDING_APPROVAL, submission.status)
        assertEquals(
            ApprovalResult.APPROVED,
            humanApprovals.approve("approval-strict-human", 25L)
        )

        val request = ExecutionRequest(
            "execution-strict-human",
            "idempotency-strict-human",
            "correlation-strict-human",
            RevalidationRequest(
                approvalId = "approval-strict-human",
                actionId = "action-strict-human",
                actionVersion = 1L,
                dataRevision = 1L,
                purpose = "EXECUTE_ACTION",
                nowEpochMillis = 30L,
                permissionGranted = false,
                hasConflict = true,
                mode = SubmissionMode.STRICT,
                authorizationEvidenceId = null,
                principalId = "test-owner",
                scopeId = "test-scope"
            ),
            "test.action.recovery"
        )
        val effectCalls = AtomicInteger(0)
        val result = humanExecutor.execute(request) { _ ->
            effectCalls.incrementAndGet()
            "strict-human-effect"
        }

        assertEquals(ExecutionStatus.EXECUTED, result.status)
        assertEquals(1, effectCalls.get())
        assertEquals(
            ActionState.EXECUTED.name,
            db.actionStateDao().get("action-strict-human")?.state
        )
        assertEquals(
            ApprovalStatus.CONSUMED.name,
            db.actionApprovalDao().get("approval-strict-human")?.status
        )
        val record = db.executionRecordDao()
            .getByIdempotencyKey("idempotency-strict-human")
        assertEquals("approval-strict-human", record?.approvalId)
        assertEquals("strict-human-effect", record?.resultPayload)
    }

    @Test
    fun defaultExecutorProviderFailsClosedBeforeEffect(): Unit = runBlocking {
        val request = approvedRequest()
        val denyByDefaultExecutor = ActionExecutor(db)
        val calls = AtomicInteger(0)
        val result = denyByDefaultExecutor.execute(request) { _ ->
            calls.incrementAndGet()
            "must-not-run"
        }
        assertEquals(ExecutionStatus.REJECTED, result.status)
        assertEquals(0, calls.get())
        assertNull(db.executionAttemptDao().getByExecutionId(request.executionId))
        assertEquals(
            ActionState.APPROVED.name,
            db.actionStateDao().get("action-1")?.state
        )
    }

    @Test
    fun completedExecutionIsNotRepeated(): Unit = runBlocking {
        val request = approvedRequest()
        val calls = AtomicInteger(0)

        val first = executor.execute(request) { _ ->
            calls.incrementAndGet()
            "effect-persisted"
        }

        val second = executor.execute(request) { _ ->
            calls.incrementAndGet()
            "must-not-run"
        }

        assertEquals(ExecutionStatus.EXECUTED, first.status)
        assertEquals(ExecutionStatus.ALREADY_EXECUTED, second.status)
        assertEquals("effect-persisted", second.resultPayload)
        assertEquals(1, calls.get())
        assertEquals(
            ActionState.EXECUTED.name,
            db.actionStateDao().get("action-1")?.state
        )

        val attempt = db.executionAttemptDao()
            .getByExecutionId(request.executionId)

        assertEquals("COMPLETED", attempt?.status)
        assertEquals(1, attempt?.attemptCount)

        val record = db.executionRecordDao()
            .getByIdempotencyKey(request.idempotencyKey)

        assertEquals(request.executionId, record?.executionId)
        assertEquals("effect-persisted", record?.resultPayload)
    }

    @Test
    fun concurrentRequestsCannotPersistEffectTwice(): Unit = runBlocking {
        val request = approvedRequest()
        val calls = AtomicInteger(0)

        val first = async(Dispatchers.IO) {
            executor.execute(request) { _ ->
                calls.incrementAndGet()
                "persisted"
            }
        }
        val second = async(Dispatchers.IO) {
            executor.execute(request) { _ ->
                calls.incrementAndGet()
                "duplicate"
            }
        }

        val results = listOf(first.await(), second.await())

        assertEquals(1, calls.get())
        assertTrue(results.any { it.status == ExecutionStatus.EXECUTED })
        assertTrue(
            results.all {
                it.status == ExecutionStatus.EXECUTED ||
                it.status == ExecutionStatus.IN_PROGRESS ||
                it.status == ExecutionStatus.ALREADY_EXECUTED ||
                it.status == ExecutionStatus.REJECTED
            }
        )
        assertEquals(
            1,
            db.executionRecordDao().getByActionId("action-1").size
        )
    }

    @Test
    fun idempotencyKeyCannotBeReusedForAnotherAction(): Unit = runBlocking {
        val first = executor.execute(approvedRequest()) { _ -> "first-effect" }
        assertEquals(ExecutionStatus.EXECUTED, first.status)

        val secondRequest = approvedRequest(
            "action-2", "approval-2", "execution-2", "idempotency-1"
        )

        val second = executor.execute(secondRequest) { _ ->
            "must-not-persist"
        }

        assertEquals(ExecutionStatus.KEY_CONFLICT, second.status)
    }

    @Test
    fun failedEffectDoesNotCreateCompletedRecord(): Unit = runBlocking {
        val request = approvedRequest()

        try {
            executor.execute(request) { _ ->
                error("Simulated persistence failure")
            }
            fail("A falha esperada não ocorreu.")
        } catch (expected: IllegalStateException) {
            assertEquals(
                "Simulated persistence failure",
                expected.message
            )
        }

        assertNull(
            db.executionRecordDao().getByIdempotencyKey("idempotency-1")
        )
        assertEquals(
            ActionState.EXECUTING.name,
            db.actionStateDao().get("action-1")?.state
        )

        val attempt = db.executionAttemptDao()
            .getByExecutionId(request.executionId)

        assertEquals("RUNNING", attempt?.status)
        assertEquals(1, attempt?.attemptCount)
        assertEquals("EFFECT_STARTED", attempt?.checkpoint)
        assertEquals(30L, attempt?.lastAttemptAtEpochMillis)
    }

    @Test
    fun executionRecordCanBeQueriedByAction(): Unit = runBlocking {
        val request = approvedRequest()
        val result = executor.execute(request) { _ -> "stored-result" }

        assertEquals(ExecutionStatus.EXECUTED, result.status)

        val records = db.executionRecordDao()
            .getByActionId("action-1")

        assertEquals(1, records.size)
        assertEquals("correlation-action-1", records.first().correlationId)
        assertEquals("approval-1", records.first().approvalId)
    }
}
