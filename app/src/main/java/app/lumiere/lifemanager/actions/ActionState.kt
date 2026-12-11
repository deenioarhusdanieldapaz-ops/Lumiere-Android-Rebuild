package app.lumiere.lifemanager.actions

enum class ActionState {
    DRAFT,
    PROPOSED,
    APPROVAL_REQUIRED,
    APPROVED,
    REJECTED,
    EXPIRED,
    EXECUTING,
    EXECUTED,
    CONFLICT,
    FAILED,
    CANCELLED
}
