package app.lumiere.lifemanager.actions

import androidx.room.withTransaction
import app.lumiere.lifemanager.AppDatabase

class ActionStateRepository(
    private val database: AppDatabase
) {
    private val dao get() = database.actionStateDao()

    suspend fun create(
        actionId: String,
        dataRevision: Long,
        nowEpochMillis: Long
    ): ActionStateEntity = database.withTransaction {
        require(actionId.isNotBlank()) { "actionId não pode estar vazio." }
        require(dataRevision >= 0L) { "dataRevision inválida." }

        val entity = ActionStateEntity(
            actionId = actionId,
            state = ActionState.DRAFT.name,
            actionVersion = 1L,
            dataRevision = dataRevision,
            updatedAtEpochMillis = nowEpochMillis,
            reasonCode = null
        )
        dao.insert(entity)
        ActionAuditRecorder.record(
            database = database,
            actionId = actionId,
            eventType = "ACTION_CREATED",
            occurredAtEpochMillis = nowEpochMillis,
            toState = ActionState.DRAFT.name,
            reasonCode = "ACTION_CREATED"
        )
        entity
    }

    suspend fun transition(
        actionId: String,
        expectedState: ActionState,
        targetState: ActionState,
        expectedActionVersion: Long,
        newDataRevision: Long,
        nowEpochMillis: Long,
        reasonCode: String? = null
    ): ActionStateEntity = database.withTransaction {
        ActionStateMachine.requireTransition(expectedState, targetState)

        require(targetState != ActionState.EXECUTED) {
            "EXECUTED só pode ser definido após confirmação do efeito persistido."
        }
        require(targetState != ActionState.EXECUTING) {
            "EXECUTING só pode ser reservado pelo fluxo de autorização transacional."
        }
        require(expectedActionVersion > 0L) { "Versão da ação inválida." }
        require(newDataRevision >= 0L) { "dataRevision inválida." }

        val changed = dao.compareAndSet(
            actionId = actionId,
            expectedState = expectedState.name,
            expectedActionVersion = expectedActionVersion,
            newState = targetState.name,
            newActionVersion = expectedActionVersion,
            newDataRevision = newDataRevision,
            updatedAt = nowEpochMillis,
            reasonCode = reasonCode
        )
        check(changed == 1) {
            "Estado alterado por outra operação ou ação inexistente."
        }

        ActionAuditRecorder.record(
            database = database,
            actionId = actionId,
            eventType = "STATE_CHANGED",
            occurredAtEpochMillis = nowEpochMillis,
            fromState = expectedState.name,
            toState = targetState.name,
            reasonCode = reasonCode
        )

        dao.get(actionId)
            ?: error("Estado desapareceu após a transição.")
    }
}
