package app.lumiere.lifemanager.actions

object ApprovalPolicy {
    fun canTransition(from: ApprovalStatus, to: ApprovalStatus): Boolean =
        when (from) {
            ApprovalStatus.PENDING -> to in setOf(
                ApprovalStatus.APPROVED,
                ApprovalStatus.REJECTED,
                ApprovalStatus.INVALIDATED,
                ApprovalStatus.EXPIRED
            )
            ApprovalStatus.APPROVED -> to in setOf(
                ApprovalStatus.INVALIDATED,
                ApprovalStatus.EXPIRED,
                ApprovalStatus.REVOKED,
                ApprovalStatus.CONSUMED
            )
            ApprovalStatus.POLICY_AUTHORIZED -> to in setOf(
                ApprovalStatus.INVALIDATED,
                ApprovalStatus.EXPIRED,
                ApprovalStatus.POLICY_CONSUMED
            )
            else -> false
        }

    fun requireTransition(from: ApprovalStatus, to: ApprovalStatus) {
        require(canTransition(from, to)) {
            "Transição de aprovação não permitida: $from -> $to"
        }
    }
}
