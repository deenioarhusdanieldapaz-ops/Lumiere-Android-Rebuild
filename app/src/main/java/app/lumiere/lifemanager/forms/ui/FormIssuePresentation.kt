package app.lumiere.lifemanager.forms.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import app.lumiere.lifemanager.ui.theme.LumiereColors
import app.lumiere.lifemanager.ui.theme.LumiereSpacing
import app.lumiere.lifemanager.forms.domain.FormFieldDefinition
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.forms.domain.FormSessionIssue

/** Safe, user-facing validation issue. It never carries submitted values or raw codes. */
internal data class FormIssuePresentation(
    val fieldId: String?,
    val fieldLabel: String?,
    val message: String
)

/** Filters hidden fields and masks labels for protected classifications before presentation. */
internal fun formIssuePresentations(
    issues: List<FormSessionIssue>,
    fields: List<FormFieldDefinition>,
    visibleFieldIds: Set<String>
): List<FormIssuePresentation> {
    val fieldsById = fields.associateBy { it.fieldId }
    return issues.asSequence()
        .filter { it.fieldId == null || it.fieldId in visibleFieldIds }
        .map { issue ->
            val field = issue.fieldId?.let(fieldsById::get)
            val protectedField = field?.classification == FormPrivacyLevel.L2 ||
                field?.classification == FormPrivacyLevel.L3
            FormIssuePresentation(
                fieldId = if (protectedField) null else field?.fieldId,
                fieldLabel = if (protectedField) "Campo protegido" else field?.label,
                message = if (protectedField) {
                    "Um campo protegido precisa de atenção."
                } else {
                    formIssueMessage(issue.code)
                }
            )
        }
        .toList()
}

/** Unknown and internal diagnostic codes deliberately collapse to a neutral message. */
internal fun formIssueMessage(code: String): String = when (code) {
    "REQUIRED", "FIELD_REQUIRED", "NOTE_REQUIRED" ->
        "Este campo é obrigatório."
    "MIN_LENGTH" -> "O texto é demasiado curto."
    "MAX_LENGTH", "INITIAL_TEXT_TOO_LONG" -> "O texto excede o limite permitido."
    "PATTERN", "INVALID_FORMAT", "INVALID_DATE", "INVALID_TIME",
    "INVALID_DATE_TIME", "INVALID_INTERVAL", "INVALID_DURATION", "INVALID_FREQUENCY" ->
        "O formato introduzido não é válido."
    "MIN_VALUE" -> "O valor está abaixo do mínimo permitido."
    "MAX_VALUE" -> "O valor ultrapassa o máximo permitido."
    "MIN_SELECTIONS" -> "Selecione mais opções."
    "MAX_SELECTIONS", "TOO_MANY_SINGLE_SELECTION_VALUES" ->
        "Reduza o número de opções selecionadas."
    "DATE_NOT_BEFORE" -> "A data está antes do limite permitido."
    "DATE_NOT_AFTER" -> "A data está depois do limite permitido."
    "VALUE_TYPE_MISMATCH" -> "O tipo de valor introduzido não é válido."
    "RELATIONAL_VALIDATION_UNAVAILABLE", "VALIDATION_UNAVAILABLE" ->
        "Não foi possível validar este campo agora. Tente novamente."
    "ATTACHMENT_VALIDATION_UNAVAILABLE" ->
        "Não foi possível verificar o anexo agora. Tente novamente."
    "ATTACHMENT_REFERENCE_MISMATCH", "ATTACHMENT_OWNER_UNVERIFIED",
    "ATTACHMENT_INTEGRITY_UNVERIFIED", "ATTACHMENT_MIME_NOT_ALLOWED",
    "ATTACHMENT_SIZE_OUT_OF_RANGE" ->
        "O anexo não passou na verificação. Escolha outro ficheiro."
    "DATE_ORDER" -> "A data inicial deve ser anterior à data final."
    else -> "Verifique este campo e tente novamente."
}

@Composable
internal fun LumiereFormIssueSummary(
    issues: List<FormIssuePresentation>,
    modifier: Modifier = Modifier,
    onNavigateToField: ((String) -> Unit)? = null
) {
    if (issues.isEmpty()) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = LumiereColors.SurfaceElevated,
        contentColor = LumiereColors.Ivory,
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LumiereSpacing.md)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)
        ) {
            Text(
                text = "Há " + issues.size + " " + if (issues.size == 1) "ponto a corrigir" else "pontos a corrigir",
                style = MaterialTheme.typography.titleSmall,
                color = LumiereColors.Error
            )
            issues.forEach { issue ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)
                ) {
                    Text("•", color = LumiereColors.Error)
                    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)) {
                        issue.fieldLabel?.let {
                            Text(it, style = MaterialTheme.typography.labelMedium, color = LumiereColors.Gold)
                        }
                        Text(issue.message, style = MaterialTheme.typography.bodySmall)
                        if (issue.fieldId != null && onNavigateToField != null) {
                            Button(onClick = { onNavigateToField(issue.fieldId) }) {
                                Text("Ir para campo")
                            }
                        }
                    }
                }
            }
            Text(
                text = "Os valores introduzidos foram mantidos.",
                style = MaterialTheme.typography.bodySmall,
                color = LumiereColors.MutedIvory
            )
        }
    }
}
