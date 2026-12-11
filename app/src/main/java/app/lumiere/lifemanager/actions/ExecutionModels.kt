package app.lumiere.lifemanager.actions

enum class ExecutionStatus {
    EXECUTED,
    ALREADY_EXECUTED,
    IN_PROGRESS,
    KEY_CONFLICT,
    REJECTED
}

data class ExecutionRequest(
    val executionId: String,
    val idempotencyKey: String,
    val correlationId: String,
    val revalidation: RevalidationRequest,
    val recoveryHandlerKey: String
)

data class ExecutionResult(
    val status: ExecutionStatus,
    val actionId: String,
    val executionId: String? = null,
    val resultPayload: String? = null,
    val approvalResult: ApprovalResult? = null
)
