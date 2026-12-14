package app.lumiere.lifemanager.actions

enum class ApprovalStatus {
    PENDING, APPROVED, POLICY_AUTHORIZED, REJECTED, INVALIDATED, EXPIRED, REVOKED, CONSUMED, POLICY_CONSUMED
}

enum class SubmissionMode {
    STRICT, APPROVAL
}

enum class ApprovalResult {
    CREATED, APPROVED, REJECTED, REVOKED, RESERVED,
    NOT_FOUND, NOT_PENDING, NOT_READY, EXPIRED,
    VERSION_MISMATCH, DATA_CHANGED, ACTION_MISMATCH,
    PURPOSE_MISMATCH, PERMISSION_DENIED, CONFLICT, CONSUMED
}

enum class RevalidationResult {
    READY, NOT_FOUND, NOT_APPROVED, NOT_READY,
    EXPIRED, VERSION_MISMATCH, DATA_CHANGED,
    ACTION_MISMATCH, PURPOSE_MISMATCH,
    PERMISSION_DENIED, CONFLICT, CONSUMED
}

data class RevalidationRequest(
    val approvalId: String,
    val actionId: String,
    val actionVersion: Long,
    val dataRevision: Long,
    val purpose: String,
    val nowEpochMillis: Long,
    @Deprecated("Não é prova de autorização; ignorado pela política.")
    val permissionGranted: Boolean,
    @Deprecated("Não é prova de ausência de conflito; ignorado pela política.")
    val hasConflict: Boolean,
    val mode: SubmissionMode = SubmissionMode.APPROVAL,
    val authorizationEvidenceId: String? = null,
    val principalId: String = "",
    val scopeId: String = ""
)
