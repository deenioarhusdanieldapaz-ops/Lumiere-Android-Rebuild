package app.lumiere.lifemanager.actions

enum class RecoveryStatus {
    RESERVED,
    RUNNING,
    PARTIAL,
    RETRY_WAIT,
    NEEDS_RECONCILIATION,
    COMPLETED,
    MANUAL_INTERVENTION,
    COMPENSATING,
    COMPENSATED,
    COMPENSATION_FAILED,
    FAILED,
    CANCELLED
}

enum class EffectInspection {
    NOT_APPLIED,
    APPLIED,
    PARTIALLY_APPLIED,
    UNKNOWN
}

enum class RecoveryDecision {
    RETRY,
    RECONCILE,
    COMPENSATE,
    WAIT,
    MANUAL_INTERVENTION,
    COMPLETE,
    FAIL
}

data class RecoveryInspection(
    val result: EffectInspection,
    val checkpoint: String? = null,
    val errorCode: String? = null,
    val resultPayload: String? = null,
    val compensationCompleted: Boolean = false
)

data class RetryDecision(
    val allowed: Boolean,
    val nextAttemptAtEpochMillis: Long? = null
)

data class RecoveryResult(
    val executionId: String,
    val status: RecoveryStatus,
    val decision: RecoveryDecision,
    val reasonCode: String? = null
)
