package app.lumiere.lifemanager.actions

object ActionStateMachine {

    private val allowedTransitions: Map<ActionState, Set<ActionState>> = mapOf(
        ActionState.DRAFT to setOf(
            ActionState.PROPOSED,
            ActionState.CANCELLED
        ),
        ActionState.PROPOSED to setOf(
            ActionState.APPROVAL_REQUIRED,
            ActionState.REJECTED,
            ActionState.EXPIRED,
            ActionState.CANCELLED,
            ActionState.EXECUTING
        ),
        ActionState.APPROVAL_REQUIRED to setOf(
            ActionState.APPROVED,
            ActionState.REJECTED,
            ActionState.EXPIRED,
            ActionState.CANCELLED
        ),
        ActionState.APPROVED to setOf(
            ActionState.EXECUTING,
            ActionState.CONFLICT,
            ActionState.EXPIRED,
            ActionState.CANCELLED
        ),
        ActionState.EXECUTING to setOf(
            ActionState.EXECUTED,
            ActionState.CONFLICT,
            ActionState.FAILED,
            ActionState.CANCELLED
        )
    )

    fun canTransition(current: ActionState, target: ActionState): Boolean =
        target in allowedTransitions[current].orEmpty()

    fun requireTransition(current: ActionState, target: ActionState) {
        require(canTransition(current, target)) {
            "Transição não permitida: $current -> $target"
        }
    }
}
