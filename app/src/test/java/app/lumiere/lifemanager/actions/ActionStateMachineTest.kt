package app.lumiere.lifemanager.actions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionStateMachineTest {

    @Test
    fun allowsEveryApprovedTransition() {
        val allowed = listOf(
            ActionState.DRAFT to ActionState.PROPOSED,
            ActionState.DRAFT to ActionState.CANCELLED,

            ActionState.PROPOSED to ActionState.APPROVAL_REQUIRED,
            ActionState.PROPOSED to ActionState.REJECTED,
            ActionState.PROPOSED to ActionState.EXPIRED,
            ActionState.PROPOSED to ActionState.CANCELLED,
            ActionState.PROPOSED to ActionState.EXECUTING,

            ActionState.APPROVAL_REQUIRED to ActionState.APPROVED,
            ActionState.APPROVAL_REQUIRED to ActionState.REJECTED,
            ActionState.APPROVAL_REQUIRED to ActionState.EXPIRED,
            ActionState.APPROVAL_REQUIRED to ActionState.CANCELLED,

            ActionState.APPROVED to ActionState.EXECUTING,
            ActionState.APPROVED to ActionState.CONFLICT,
            ActionState.APPROVED to ActionState.EXPIRED,
            ActionState.APPROVED to ActionState.CANCELLED,

            ActionState.EXECUTING to ActionState.EXECUTED,
            ActionState.EXECUTING to ActionState.CONFLICT,
            ActionState.EXECUTING to ActionState.FAILED,
            ActionState.EXECUTING to ActionState.CANCELLED
        )

        allowed.forEach { (current, target) ->
            assertTrue(
                "Transição aprovada foi recusada: $current -> $target",
                ActionStateMachine.canTransition(current, target)
            )
        }
    }

    @Test
    fun rejectsEveryTransitionNotExplicitlyApproved() {
        val allowed = setOf(
            ActionState.DRAFT to ActionState.PROPOSED,
            ActionState.DRAFT to ActionState.CANCELLED,
            ActionState.PROPOSED to ActionState.APPROVAL_REQUIRED,
            ActionState.PROPOSED to ActionState.REJECTED,
            ActionState.PROPOSED to ActionState.EXPIRED,
            ActionState.PROPOSED to ActionState.CANCELLED,
            ActionState.PROPOSED to ActionState.EXECUTING,
            ActionState.APPROVAL_REQUIRED to ActionState.APPROVED,
            ActionState.APPROVAL_REQUIRED to ActionState.REJECTED,
            ActionState.APPROVAL_REQUIRED to ActionState.EXPIRED,
            ActionState.APPROVAL_REQUIRED to ActionState.CANCELLED,
            ActionState.APPROVED to ActionState.EXECUTING,
            ActionState.APPROVED to ActionState.CONFLICT,
            ActionState.APPROVED to ActionState.EXPIRED,
            ActionState.APPROVED to ActionState.CANCELLED,
            ActionState.EXECUTING to ActionState.EXECUTED,
            ActionState.EXECUTING to ActionState.CONFLICT,
            ActionState.EXECUTING to ActionState.FAILED,
            ActionState.EXECUTING to ActionState.CANCELLED
        )

        ActionState.values().forEach { current ->
            ActionState.values().forEach { target ->
                if ((current to target) !in allowed) {
                    assertFalse(
                        "Transição não aprovada foi aceite: $current -> $target",
                        ActionStateMachine.canTransition(current, target)
                    )
                }
            }
        }
    }

    @Test
    fun executedCanOnlyBeReachedFromExecuting() {
        ActionState.values().forEach { current ->
            val expected = current == ActionState.EXECUTING
            assertTrue(
                "Transição para EXECUTED incorreta a partir de $current",
                ActionStateMachine.canTransition(current, ActionState.EXECUTED) == expected
            )
        }
    }

    @Test
    fun conflictIsTerminal() {
        ActionState.values().forEach { target ->
            assertFalse(
                "CONFLICT não pode transitar para $target",
                ActionStateMachine.canTransition(ActionState.CONFLICT, target)
            )
        }
    }

    @Test
    fun terminalStatesCannotTransition() {
        val terminalStates = listOf(
            ActionState.EXECUTED,
            ActionState.REJECTED,
            ActionState.EXPIRED,
            ActionState.CONFLICT,
            ActionState.FAILED,
            ActionState.CANCELLED
        )

        terminalStates.forEach { state ->
            ActionState.values().forEach { target ->
                assertFalse(
                    "Estado terminal $state transitou para $target",
                    ActionStateMachine.canTransition(state, target)
                )
            }
        }
    }
}
