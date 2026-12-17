package app.lumiere.lifemanager.forms.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import app.lumiere.lifemanager.ui.theme.LumiereColors
import app.lumiere.lifemanager.ui.theme.LumiereSpacing
import app.lumiere.lifemanager.forms.domain.FormSessionStatus

/**
 * Presentation-only state supplied by the owner of the draft workflow.
 * "Saved" must only be emitted after FormDraftRepository confirms persistence.
 * Recovery is always an explicit user action and never submits the form.
 */
sealed interface FormDraftPresentationState {
    data object Hidden : FormDraftPresentationState
    data object Idle : FormDraftPresentationState
    data object Saving : FormDraftPresentationState
    data object Saved : FormDraftPresentationState
    data class SaveFailed(val reasonCode: String) : FormDraftPresentationState
    data class RecoveryAvailable(val draftId: String) : FormDraftPresentationState
    data class Recovering(val draftId: String) : FormDraftPresentationState
    data class RecoveryFailed(val reasonCode: String) : FormDraftPresentationState
    data object Recovered : FormDraftPresentationState
    data object Expired : FormDraftPresentationState
}

internal fun shouldPresentDraftStatus(sessionStatus: FormSessionStatus): Boolean =
    sessionStatus != FormSessionStatus.ACCESS_DENIED

internal fun formDraftStatusMessage(state: FormDraftPresentationState): String =
    when (state) {
        FormDraftPresentationState.Hidden -> ""
        FormDraftPresentationState.Idle -> "As alterações ainda não foram guardadas."
        FormDraftPresentationState.Saving -> "A guardar rascunho…"
        FormDraftPresentationState.Saved -> "Rascunho guardado neste dispositivo."
        is FormDraftPresentationState.SaveFailed ->
            "Não foi possível guardar o rascunho. Tente novamente."
        is FormDraftPresentationState.RecoveryAvailable ->
            "Existe um rascunho disponível. Escolha continuar ou descartar."
        is FormDraftPresentationState.Recovering -> "A recuperar o rascunho…"
        is FormDraftPresentationState.RecoveryFailed ->
            "Não foi possível recuperar o rascunho. Os dados permanecem protegidos."
        FormDraftPresentationState.Recovered ->
            "Rascunho recuperado. Reveja os dados antes de continuar."
        FormDraftPresentationState.Expired ->
            "Este rascunho expirou e já não pode ser recuperado."
    }

@Composable
fun LumiereFormDraftStatus(
    state: FormDraftPresentationState,
    modifier: Modifier = Modifier,
    onSaveDraft: (() -> Unit)? = null,
    onResumeDraft: ((String) -> Unit)? = null,
    onDiscardDraft: ((String) -> Unit)? = null
) {
    if (state == FormDraftPresentationState.Hidden) return
    val recovery = state as? FormDraftPresentationState.RecoveryAvailable
    val (confirmDiscard, setConfirmDiscard) = remember(state) { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = LumiereColors.Surface,
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(LumiereSpacing.md),
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)
        ) {
            Text(
                text = "Rascunho",
                style = MaterialTheme.typography.titleSmall,
                color = LumiereColors.Gold
            )
            Text(
                text = formDraftStatusMessage(state),
                style = MaterialTheme.typography.bodySmall,
                color = LumiereColors.Ivory
            )

            when (state) {
                FormDraftPresentationState.Idle,
                is FormDraftPresentationState.SaveFailed -> {
                    if (onSaveDraft != null) {
                        Button(
                            onClick = onSaveDraft,
                            enabled = state != FormDraftPresentationState.Saving
                        ) {
                            Text("Guardar rascunho")
                        }
                    }
                }

                is FormDraftPresentationState.RecoveryAvailable -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)
                    ) {
                        if (onResumeDraft != null) {
                            Button(
                                onClick = { onResumeDraft(state.draftId) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Continuar")
                            }
                        }
                        if (onDiscardDraft != null) {
                            Button(
                                onClick = { setConfirmDiscard(true) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Descartar")
                            }
                        }
                    }
                }

                else -> Unit
            }
        }
    }

    if (confirmDiscard && recovery != null && onDiscardDraft != null) {
        AlertDialog(
            onDismissRequest = { setConfirmDiscard(false) },
            title = { Text("Descartar rascunho?") },
            text = { Text("Esta ação elimina o rascunho guardado. Não altera nenhum registo oficial.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        setConfirmDiscard(false)
                        onDiscardDraft(recovery.draftId)
                    }
                ) {
                    Text("Descartar")
                }
            },
            dismissButton = {
                TextButton(onClick = { setConfirmDiscard(false) }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
