package app.lumiere.lifemanager.actions

object ExecutionValidator {
    fun validate(request: ExecutionRequest) {
        require(request.executionId.isNotBlank())
        require(request.idempotencyKey.isNotBlank())
        require(request.correlationId.isNotBlank())
        require(request.recoveryHandlerKey.isNotBlank())
        require(request.revalidation.actionId.isNotBlank())
        require(request.revalidation.approvalId.isNotBlank())
    }
}
