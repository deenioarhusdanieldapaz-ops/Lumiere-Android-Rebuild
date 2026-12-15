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
            val evidenceId = request.revalidation.authorizationEvidenceId
            if (evidenceId != null) {
                require(evidenceId.isNotBlank())
                require(evidenceId == request.revalidation.approvalId)
            }
            // Null evidence is valid only for the human-approval path.
            // ApprovalRepository revalidates the persisted approval before execution.
        }
    }
}
