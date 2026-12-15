package app.lumiere.lifemanager.forms.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumiere.lifemanager.forms.domain.FormDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldType
import app.lumiere.lifemanager.forms.domain.FormModePolicy
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.forms.domain.FormSectionDefinition
import app.lumiere.lifemanager.forms.domain.FormSecurityPolicy
import app.lumiere.lifemanager.forms.domain.FormSessionCreation
import app.lumiere.lifemanager.forms.domain.FormSessionEvent
import app.lumiere.lifemanager.forms.domain.FormSessionSnapshot
import app.lumiere.lifemanager.forms.domain.FormSessionStateMachine
import app.lumiere.lifemanager.forms.domain.FormSessionStatus
import app.lumiere.lifemanager.forms.domain.FormSessionTransition
import app.lumiere.lifemanager.forms.domain.FormSubmissionMode
import app.lumiere.lifemanager.forms.domain.FormSubmissionPolicy
import app.lumiere.lifemanager.forms.domain.FormValue
import app.lumiere.lifemanager.forms.domain.FormValidationEngine
import app.lumiere.lifemanager.forms.domain.FormValidationSessionResult
import app.lumiere.lifemanager.ui.theme.LumiereColors

/**
 * Isolated visual preview only. Values remain in Compose memory and are discarded
 * when the preview closes. Confirmation is deliberately blocked; no module is called.
 */
@Composable
fun LumiereUniversalFormPreviewScreen(
    onBack: () -> Unit
) {
    val definition = remember { createUniversalFormPreviewDefinition() }
    var session by remember(definition) {
        val created = FormSessionStateMachine.create(definition)
        val initial = (created as? FormSessionCreation.Created)?.session
            ?: error("A definição de demonstração do formulário é inválida.")
        val initialized = FormSessionStateMachine.transition(
            initial,
            FormSessionEvent.InitializationCompleted
        ) as? FormSessionTransition.Accepted
            ?: error("Não foi possível inicializar a sessão de demonstração.")
        mutableStateOf(initialized.session)
    }
    var notice by remember {
        mutableStateOf("Demonstração isolada: os dados não são gravados.")
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = LumiereColors.Noir
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "LUMIÈRE  /  PRÉ-VISUALIZAÇÃO",
                style = MaterialTheme.typography.labelLarge,
                color = LumiereColors.Gold
            )
            Text(
                text = "Formulário Universal",
                style = MaterialTheme.typography.headlineMedium,
                color = LumiereColors.Ivory
            )
            Text(
                text = "Exemplo visual para testar campos, validação e revisão. Não pertence a nenhum módulo real.",
                style = MaterialTheme.typography.bodyMedium,
                color = LumiereColors.MutedIvory
            )

            LumiereUniversalFormRenderer(
                definition = definition,
                session = session,
                modifier = Modifier.fillMaxWidth(),
                onValueChange = { fieldId, value ->
                    val result = FormSessionStateMachine.transition(
                        session,
                        FormSessionEvent.FieldValueChanged(fieldId, value)
                    )
                    if (result is FormSessionTransition.Accepted) {
                        session = result.session
                        notice = "Alteração mantida apenas nesta pré-visualização."
                    } else if (result is FormSessionTransition.Rejected) {
                        notice = "Edição não aceite: ${result.reason}"
                    }
                },
                onPreviousSection = {},
                onContinueSection = { validatePreview(definition, session) { session = it; notice = "Validação concluída." } },
                onReturnToEdit = {
                    val result = FormSessionStateMachine.transition(
                        session,
                        FormSessionEvent.ResumeEditing
                    )
                    if (result is FormSessionTransition.Accepted) {
                        session = result.session
                        notice = "Regressaste à edição. Os valores continuam apenas na memória."
                    }
                },
                onConfirmSubmission = {
                    notice = "Confirmação bloqueada nesta demonstração. Nenhum dado foi enviado ou gravado."
                }
            )

            if (session.status == FormSessionStatus.EDITING ||
                session.status == FormSessionStatus.VALIDATION_FAILED
            ) {
                Button(
                    onClick = {
                        validatePreview(definition, session) { updated ->
                            session = updated
                            notice = if (updated.status == FormSessionStatus.READY_TO_SUBMIT) {
                                "Validação aprovada. Podes rever os dados abaixo."
                            } else {
                                "A validação encontrou campos que precisam de atenção."
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Validar e rever")
                }
            }

            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                color = LumiereColors.Gold
            )
            Text(
                text = "AMBIENTE DE TESTE • SEM SUBMISSÃO • SEM PERSISTÊNCIA",
                style = MaterialTheme.typography.labelSmall,
                color = LumiereColors.MutedIvory
            )
            Button(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Voltar ao ecrã técnico")
            }
        }
    }
}

private fun validatePreview(
    definition: FormDefinition,
    session: FormSessionSnapshot,
    onResult: (FormSessionSnapshot) -> Unit
) {
    when (val result = FormValidationEngine.validateSession(definition, session)) {
        is FormValidationSessionResult.Completed -> onResult(result.session)
        is FormValidationSessionResult.Rejected -> Unit
    }
}

private fun createUniversalFormPreviewDefinition() = FormDefinition(
    formId = "demo.form.universal",
    moduleId = "preview",
    schemaVersion = 1,
    modePolicy = FormModePolicy.AUTOMATIC,
    title = "Registo de demonstração",
    sections = listOf(
        FormSectionDefinition(
            sectionId = "details",
            title = "Informação principal",
            position = 0,
            description = "Preenche os campos para experimentar o formulário."
        )
    ),
    fields = listOf(
        FormFieldDefinition(
            fieldId = "title",
            sectionId = "details",
            type = FormFieldType.SHORT_TEXT,
            label = "Título",
            classification = FormPrivacyLevel.L0,
            description = "Campo obrigatório de exemplo.",
            required = true
        ),
        FormFieldDefinition(
            fieldId = "description",
            sectionId = "details",
            type = FormFieldType.LONG_TEXT,
            label = "Descrição",
            classification = FormPrivacyLevel.L0,
            description = "Campo opcional para testar texto mais longo."
        )
    ),
    validationRules = emptyList(),
    security = FormSecurityPolicy(),
    submissionPolicy = FormSubmissionPolicy(
        mode = FormSubmissionMode.STRICT,
        purpose = "Pré-visualização visual sem submissão."
    )
)
