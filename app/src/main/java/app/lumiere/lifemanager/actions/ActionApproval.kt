package app.lumiere.lifemanager.actions

enum class ApprovalStatus {
    PENDING, APPROVED, REJECTED, INVALIDATED, EXPIRED, REVOKED, CONSUMED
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
    val permissionGranted: Boolean,
    val hasConflict: Boolean
)
