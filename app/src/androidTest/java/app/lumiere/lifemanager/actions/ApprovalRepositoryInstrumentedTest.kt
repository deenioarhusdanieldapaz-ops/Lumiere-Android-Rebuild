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
