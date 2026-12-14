package app.lumiere.lifemanager.actions

object ExecutionValidator {
    fun validate(request: ExecutionRequest) {
        require(request.executionId.isNotBlank())
        require(request.idempotencyKey.isNotBlank())
        require(request.correlationId.isNotBlank())
        require(request.recoveryHandlerKey.isNotBlank())
        require(request.revalidation.actionId.isNotBlank())
        require(request.revalidation.approvalId.isNotBlank())
        require(request.revalidation.purpose.isNotBlank())
        require(request.revalidation.principalId.isNotBlank())
        require(request.revalidation.scopeId.isNotBlank())

        if (request.revalidation.mode == SubmissionMode.STRICT) {
            require(!request.revalidation.authorizationEvidenceId.isNullOrBlank())
            require(
                request.revalidation.authorizationEvidenceId ==
                    request.revalidation.approvalId
            )
        }
    }
}
