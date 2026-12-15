package app.lumiere.lifemanager.actions

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lumiere.lifemanager.AppDatabase
import app.lumiere.lifemanager.DatabaseOperationCoordinator
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecoveryCoordinatorInstrumentedTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context: Context =
            InstrumentationRegistry.getInstrumentation().targetContext

        db = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun seedAttempt(
        status: RecoveryStatus = RecoveryStatus.RESERVED,
        nextAttemptAt: Long? = null,
        leaseOwner: String? = null,
        leaseExpiry: Long? = null,
        authorizationStatus: String? = ApprovalStatus.CONSUMED.name
    ): ExecutionAttemptEntity {
        db.actionStateDao().insert(
            ActionStateEntity(
                actionId = "action-recovery",
                state = ActionState.EXECUTING.name,
                actionVersion = 1L,
                dataRevision = 1L,
                updatedAtEpochMillis = 10L,
                reasonCode = null
            )
        )

        if (authorizationStatus != null) {
            db.actionApprovalDao().insert(
                ActionApprovalEntity(
                    approvalId = "approval-recovery",
                    actionId = "action-recovery",
                    actionVersion = 1L,
                    dataRevision = 1L,
                    purpose = "RECOVERY",
                    approvedAtEpochMillis = 10L,
                    expiresAtEpochMillis = Long.MAX_VALUE,
                    status = authorizationStatus
                )
            )
        }

        val attempt = ExecutionAttemptEntity(
            executionId = "execution-recovery",
            actionId = "action-recovery",
            approvalId = "approval-recovery",
            idempotencyKey = "idempotency-recovery",
            correlationId = "correlation-recovery",
            recoveryHandlerKey = "test.action.recovery",
            status = status.name,
            attemptCount = 0,
            createdAtEpochMillis = 10L,
            updatedAtEpochMillis = 10L,
            nextAttemptAtEpochMillis = nextAttemptAt,
            lastAttemptAtEpochMillis = null,
            lastErrorCode = null,
            checkpoint = null,
            recoveryLeaseOwner = leaseOwner,
            recoveryLeaseExpiresAtEpochMillis = leaseExpiry
        )

        db.executionAttemptDao().insert(attempt)
        return attempt
    }

    private fun coordinator(
        handler: RecoveryHandler,
        policy: RecoveryPolicy = RecoveryPolicy()
    ) = RecoveryCoordinator(
        database = db,
        handlers = listOf(handler),
        policy = policy
    )

    @Test
    fun appliedEffectCompletesActionAndCreatesRecord(): Unit = runBlocking {
        seedAttempt()

        val handler = FakeRecoveryHandler(
            inspection = RecoveryInspection(
                result = EffectInspection.APPLIED,
                resultPayload = "recovered-result"
            )
        )

        val result = coordinator(handler).recover(
            "execution-recovery", 100L
        )

        assertEquals(RecoveryStatus.COMPLETED, result.status)
        assertEquals(
            ActionState.EXECUTED.name,
            db.actionStateDao().get("action-recovery")?.state
        )

        val attempt = db.executionAttemptDao()
            .getByExecutionId("execution-recovery")
        assertEquals(RecoveryStatus.COMPLETED.name, attempt?.status)
        assertEquals(1, attempt?.attemptCount)
        assertNull(attempt?.recoveryLeaseOwner)

        val record = db.executionRecordDao()
            .getByExecutionId("execution-recovery")
        assertNotNull(record)
        assertEquals("recovered-result", record?.resultPayload)
    }

    @Test
    fun missingAuthorizationOriginStopsRecoveryBeforeHandler(): Unit = runBlocking {
        seedAttempt(authorizationStatus = null)

        val handler = FakeRecoveryHandler(
            inspection = RecoveryInspection(
                result = EffectInspection.NOT_APPLIED,
                errorCode = "EFFECT_NOT_FOUND"
            )
        )

        val result = coordinator(handler).recover(
            "execution-recovery", 100L
        )

        assertEquals(RecoveryStatus.MANUAL_INTERVENTION, result.status)
        assertEquals("AUTHORIZATION_ORIGIN_UNKNOWN", result.reasonCode)
        assertEquals(0, handler.inspectCalls)
        assertEquals(0, handler.retryCalls)
        assertEquals(
            RecoveryStatus.MANUAL_INTERVENTION.name,
            db.executionAttemptDao()
                .getByExecutionId("execution-recovery")?.status
        )
    }

    @Test
    fun unknownAuthorizationOriginStopsRecoveryBeforeHandler(): Unit = runBlocking {
        seedAttempt(authorizationStatus = "PENDING")

        val handler = FakeRecoveryHandler(
            inspection = RecoveryInspection(
                result = EffectInspection.NOT_APPLIED,
                errorCode = "EFFECT_NOT_FOUND"
            )
        )

        val result = coordinator(handler).recover(
            "execution-recovery", 100L
        )

        assertEquals(RecoveryStatus.MANUAL_INTERVENTION, result.status)
        assertEquals("AUTHORIZATION_ORIGIN_UNKNOWN", result.reasonCode)
        assertEquals(0, handler.inspectCalls)
        assertEquals(0, handler.retryCalls)
    }

    @Test
    fun notAppliedSchedulesRetry(): Unit = runBlocking {
        seedAttempt()

        val handler = FakeRecoveryHandler(
            inspection = RecoveryInspection(
                result = EffectInspection.NOT_APPLIED,
                errorCode = "EFFECT_NOT_FOUND"
            )
        )

        val result = coordinator(
            handler,
            RecoveryPolicy(maxAttempts = 3, retryDelayMillis = 500L)
        ).recover("execution-recovery", 1000L)

        assertEquals(RecoveryStatus.RETRY_WAIT, result.status)
        assertEquals(RecoveryDecision.RETRY, result.decision)

        val attempt = db.executionAttemptDao()
            .getByExecutionId("execution-recovery")

        assertEquals(RecoveryStatus.RETRY_WAIT.name, attempt?.status)
        assertEquals(1500L, attempt?.nextAttemptAtEpochMillis)
        assertEquals(1, attempt?.attemptCount)
        assertNull(attempt?.recoveryLeaseOwner)
    }

    @Test
    fun unknownEffectRequiresManualIntervention(): Unit = runBlocking {
        seedAttempt()

        val handler = FakeRecoveryHandler(
            inspection = RecoveryInspection(
                result = EffectInspection.UNKNOWN,
                errorCode = "REMOTE_STATE_UNKNOWN"
            )
        )

        val result = coordinator(handler).recover(
            "execution-recovery", 100L
        )

        assertEquals(
            RecoveryStatus.MANUAL_INTERVENTION,
            result.status
        )
        assertEquals(
            ActionState.EXECUTING.name,
            db.actionStateDao().get("action-recovery")?.state
        )
        assertNull(
            db.executionRecordDao().getByExecutionId("execution-recovery")
        )
    }

    @Test
    fun confirmedCompensationMarksActionFailed(): Unit = runBlocking {
        seedAttempt()

        val handler = FakeRecoveryHandler(
            inspection = RecoveryInspection(
                result = EffectInspection.PARTIALLY_APPLIED
            ),
            reconciliation = RecoveryInspection(
                result = EffectInspection.PARTIALLY_APPLIED,
                checkpoint = "reconciled"
            ),
            compensation = RecoveryInspection(
                result = EffectInspection.NOT_APPLIED,
                checkpoint = "compensated",
                compensationCompleted = true
            )
        )

        val result = coordinator(handler).recover(
            "execution-recovery", 100L
        )

        assertEquals(RecoveryStatus.COMPENSATED, result.status)
        assertEquals(
            ActionState.FAILED.name,
            db.actionStateDao().get("action-recovery")?.state
        )
        assertEquals(1, handler.reconcileCalls)
        assertEquals(1, handler.compensateCalls)
    }

    @Test
    fun unconfirmedCompensationCreatesConflict(): Unit = runBlocking {
        seedAttempt()

        val handler = FakeRecoveryHandler(
            inspection = RecoveryInspection(
                result = EffectInspection.PARTIALLY_APPLIED
            ),
            reconciliation = RecoveryInspection(
                result = EffectInspection.PARTIALLY_APPLIED
            ),
            compensation = RecoveryInspection(
                result = EffectInspection.UNKNOWN,
                errorCode = "COMPENSATION_UNCONFIRMED"
            )
        )

        val result = coordinator(handler).recover(
            "execution-recovery", 100L
        )

        assertEquals(
            RecoveryStatus.COMPENSATION_FAILED,
            result.status
        )
        assertEquals(
            RecoveryDecision.MANUAL_INTERVENTION,
            result.decision
        )
        assertEquals(
            ActionState.CONFLICT.name,
            db.actionStateDao().get("action-recovery")?.state
        )
    }

    @Test
    fun missingHandlerRequiresManualIntervention(): Unit = runBlocking {
        seedAttempt()

        val coordinator = RecoveryCoordinator(
            database = db,
            handlers = emptyList()
        )

        val result = coordinator.recover("execution-recovery", 100L)

        assertEquals(RecoveryStatus.MANUAL_INTERVENTION, result.status)
        assertEquals("RECOVERY_HANDLER_NOT_FOUND", result.reasonCode)
    }

    @Test
    fun activeLeaseCannotBeClaimedAgain(): Unit = runBlocking {
        seedAttempt(
            status = RecoveryStatus.RUNNING,
            leaseOwner = "owner-current",
            leaseExpiry = 1000L
        )

        val handler = FakeRecoveryHandler(
            inspection = RecoveryInspection(
                result = EffectInspection.APPLIED,
                resultPayload = "should-not-run"
            )
        )

        val result = coordinator(handler).recover(
            "execution-recovery", 100L
        )

        assertEquals(RecoveryDecision.WAIT, result.decision)
        assertEquals(0, handler.inspectCalls)

        val attempt = db.executionAttemptDao()
            .getByExecutionId("execution-recovery")
        assertEquals("owner-current", attempt?.recoveryLeaseOwner)
    }

    @Test
    fun expiredLeaseCanBeReclaimed(): Unit = runBlocking {
        seedAttempt(
            status = RecoveryStatus.RUNNING,
            leaseOwner = "old-owner",
            leaseExpiry = 100L
        )

        val handler = FakeRecoveryHandler(
            inspection = RecoveryInspection(
                result = EffectInspection.APPLIED,
                resultPayload = "recovered-after-expiry"
            )
        )

        val result = coordinator(handler).recover(
            "execution-recovery", 101L
        )

        assertEquals(RecoveryStatus.COMPLETED, result.status)
        assertEquals(1, handler.inspectCalls)

        val attempt = db.executionAttemptDao()
            .getByExecutionId("execution-recovery")
        assertEquals(RecoveryStatus.COMPLETED.name, attempt?.status)
        assertNull(attempt?.recoveryLeaseOwner)
    }

    @Test
    fun oldLeaseOwnerCannotUpdateAfterTakeover(): Unit = runBlocking {
        seedAttempt(
            status = RecoveryStatus.RUNNING,
            leaseOwner = "old-owner",
            leaseExpiry = 100L
        )

        val dao = db.executionAttemptDao()

        assertEquals(
            1,
            dao.claimForRecovery(
                executionId = "execution-recovery",
                expectedStatus = RecoveryStatus.RUNNING.name,
                now = 101L,
                owner = "new-owner",
                leaseExpiresAt = 301L
            )
        )

        val staleUpdate = dao.updateClaimed(
            executionId = "execution-recovery",
            owner = "old-owner",
            now = 102L,
            newStatus = RecoveryStatus.COMPLETED.name,
            attemptCount = 1,
            updatedAt = 102L,
            nextAttemptAt = null,
            lastAttemptAt = 101L,
            lastErrorCode = null,
            checkpoint = null
        )

        assertEquals(0, staleUpdate)

        val current = dao.getByExecutionId("execution-recovery")
        assertEquals(RecoveryStatus.RUNNING.name, current?.status)
        assertEquals("new-owner", current?.recoveryLeaseOwner)
    }

    @Test
    fun retryWaitDoesNotRunBeforeScheduledTime(): Unit = runBlocking {
        seedAttempt(
            status = RecoveryStatus.RETRY_WAIT,
            nextAttemptAt = 500L
        )

        val handler = FakeRecoveryHandler(
            inspection = RecoveryInspection(
                result = EffectInspection.APPLIED,
                resultPayload = "too-early"
            )
        )

        val result = coordinator(handler).recover(
            "execution-recovery", 499L
        )

        assertEquals(RecoveryDecision.WAIT, result.decision)
        assertEquals(0, handler.inspectCalls)
        assertEquals(
            RecoveryStatus.RETRY_WAIT.name,
            db.executionAttemptDao()
                .getByExecutionId("execution-recovery")?.status
        )
    }

    @Test
    fun retryPolicyRejectsTimestampOverflow() {
        val policy = RecoveryPolicy(
            maxAttempts = 3,
            retryDelayMillis = Long.MAX_VALUE
        )

        val result = policy.decide(
            RecoveryInspection(EffectInspection.NOT_APPLIED),
            attemptCount = 1,
            nowEpochMillis = 1L
        )

        assertEquals(RecoveryDecision.FAIL, result.first)
        assertEquals(false, result.second?.allowed)
    }


    @Test
    fun exclusiveMaintenanceWaitsForRecoveryHandlerToFinish(): Unit = runBlocking {
        seedAttempt()

        val operationCoordinator = DatabaseOperationCoordinator(db)
        val handlerEntered = CompletableDeferred<Unit>()
        val releaseHandler = CompletableDeferred<Unit>()

        val recoveryCoordinator = RecoveryCoordinator(
            handlers = listOf(
                BlockingRecoveryHandler(handlerEntered, releaseHandler)
            ),
            operationCoordinator = operationCoordinator
        )

        val recovery = async(start = CoroutineStart.UNDISPATCHED) {
            recoveryCoordinator.recover("execution-recovery", 100L)
        }

        withTimeout(5_000L) {
            handlerEntered.await()
        }

        val maintenanceEntered = CompletableDeferred<Unit>()

        val maintenance = async(start = CoroutineStart.UNDISPATCHED) {
            operationCoordinator.withExclusiveMaintenance {
                maintenanceEntered.complete(Unit)
            }
        }

        assertFalse(
            "A manutenção não deve começar enquanto a recuperação está ativa.",
            maintenanceEntered.isCompleted
        )

        releaseHandler.complete(Unit)

        assertEquals(
            RecoveryStatus.COMPLETED,
            withTimeout(5_000L) { recovery.await() }.status
        )

        withTimeout(5_000L) {
            maintenanceEntered.await()
        }
        maintenance.await()
    }

    @Test
    fun cancelledRecoveryReleasesAccessForExclusiveMaintenance(): Unit = runBlocking {
        seedAttempt()

        val operationCoordinator = DatabaseOperationCoordinator(db)
        val handlerEntered = CompletableDeferred<Unit>()
        val releaseHandler = CompletableDeferred<Unit>()

        val recoveryCoordinator = RecoveryCoordinator(
            handlers = listOf(
                BlockingRecoveryHandler(handlerEntered, releaseHandler)
            ),
            operationCoordinator = operationCoordinator
        )

        val recovery = async(start = CoroutineStart.UNDISPATCHED) {
            recoveryCoordinator.recover("execution-recovery", 100L)
        }

        withTimeout(5_000L) {
            handlerEntered.await()
        }

        recovery.cancelAndJoin()
        assertTrue("A recuperação deveria estar cancelada.", recovery.isCancelled)

        val maintenanceEntered = CompletableDeferred<Unit>()

        val maintenance = async(start = CoroutineStart.UNDISPATCHED) {
            operationCoordinator.withExclusiveMaintenance {
                maintenanceEntered.complete(Unit)
            }
        }

        withTimeout(5_000L) {
            maintenanceEntered.await()
        }
        maintenance.await()
    }

    private class BlockingRecoveryHandler(
        private val entered: CompletableDeferred<Unit>,
        private val release: CompletableDeferred<Unit>
    ) : RecoveryHandler {

        override val key: String = "test.action.recovery"

        override suspend fun inspect(
            attempt: ExecutionAttemptEntity
        ): RecoveryInspection {
            entered.complete(Unit)
            release.await()
            return RecoveryInspection(
                result = EffectInspection.APPLIED,
                resultPayload = "recovered-after-coordination"
            )
        }

        override suspend fun retry(
            attempt: ExecutionAttemptEntity
        ): RecoveryInspection = inspect(attempt)

        override suspend fun reconcile(
            attempt: ExecutionAttemptEntity,
            inspection: RecoveryInspection
        ): RecoveryInspection = RecoveryInspection(EffectInspection.UNKNOWN)

        override suspend fun compensate(
            attempt: ExecutionAttemptEntity,
            inspection: RecoveryInspection
        ): RecoveryInspection = RecoveryInspection(EffectInspection.UNKNOWN)
    }

    private class FakeRecoveryHandler(
        override val key: String = "test.action.recovery",
        var inspection: RecoveryInspection,
        var reconciliation: RecoveryInspection =
            RecoveryInspection(EffectInspection.UNKNOWN),
        var compensation: RecoveryInspection =
            RecoveryInspection(EffectInspection.UNKNOWN)
    ) : RecoveryHandler {

        var inspectCalls = 0
        var retryCalls = 0
        var reconcileCalls = 0
        var compensateCalls = 0

        override suspend fun inspect(
            attempt: ExecutionAttemptEntity
        ): RecoveryInspection {
            inspectCalls++
            return inspection
        }

        override suspend fun retry(
            attempt: ExecutionAttemptEntity
        ): RecoveryInspection {
            retryCalls++
            return inspection
        }

        override suspend fun reconcile(
            attempt: ExecutionAttemptEntity,
            inspection: RecoveryInspection
        ): RecoveryInspection {
            reconcileCalls++
            return reconciliation
        }

        override suspend fun compensate(
            attempt: ExecutionAttemptEntity,
            inspection: RecoveryInspection
        ): RecoveryInspection {
            compensateCalls++
            return compensation
        }
    }
}
