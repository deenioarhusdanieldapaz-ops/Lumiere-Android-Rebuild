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
import app.lumiere.lifemanager.forms.domain.FormDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldDefinition
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.forms.domain.FormSubmissionMode
import app.lumiere.lifemanager.forms.domain.FormValue
import app.lumiere.lifemanager.forms.ui.components.LumiereAlertMessage
import app.lumiere.lifemanager.ui.theme.LumiereColors
import app.lumiere.lifemanager.ui.theme.LumiereSpacing

data class FormReviewItem(
    val fieldId: String,
    val label: String,
    val displayValue: String
)

data class FormReviewSection(
    val sectionId: String,
    val title: String,
    val items: List<FormReviewItem>
)

data class FormReviewSnapshot(
    val sections: List<FormReviewSection>,
    val hasProtectedContent: Boolean,
    val visibleFieldCount: Int
)

/**
 * Builds a display-only snapshot. It never exposes L2/L3 values, stable reference IDs,
 * attachment identifiers, or values from fields hidden by visibility rules.
 */
object FormReviewBuilder {
    fun build(
        definition: FormDefinition,
        values: Map<String, FormValue?>,
        visibleFieldIds: Set<String>
    ): FormReviewSnapshot {
        val visibleFields = definition.fields.filter { it.fieldId in visibleFieldIds }
        val protected = visibleFields.any {
            it.classification == FormPrivacyLevel.L2 ||
                it.classification == FormPrivacyLevel.L3
        }
        val sections = definition.sections.sortedBy { it.position }.mapNotNull { section ->
            val items = visibleFields
                .filter {
                    it.sectionId == section.sectionId &&
                        it.classification != FormPrivacyLevel.L2 &&
                        it.classification != FormPrivacyLevel.L3
                }
                .map { field ->
                    FormReviewItem(
                        fieldId = field.fieldId,
                        label = field.label,
                        displayValue = displayValue(field, values[field.fieldId])
                    )
                }
            if (items.isEmpty()) null else FormReviewSection(
                sectionId = section.sectionId,
                title = section.title,
                items = items
            )
        }
        return FormReviewSnapshot(
            sections = sections,
            hasProtectedContent = protected,
            visibleFieldCount = sections.sumOf { it.items.size }
        )
    }

    private fun displayValue(field: FormFieldDefinition, value: FormValue?): String =
        when (value) {
            null -> "Não preenchido"
            is FormValue.Text -> value.value.ifBlank { "Não preenchido" }
            is FormValue.Integer -> value.value.toString()
            is FormValue.Decimal -> value.exactValue
            is FormValue.BooleanValue -> if (value.value) "Sim" else "Não"
            is FormValue.DateValue -> value.isoDate
            is FormValue.TimeValue -> value.isoTime
            is FormValue.DateTimeValue -> value.isoDateTime
            is FormValue.DateTimeIntervalValue -> "${value.start} – ${value.end}"
            is FormValue.DurationValue -> "${value.seconds} s"
            is FormValue.FrequencyValue ->
                "${value.intervalCount} ${value.unit.name.lowercase().replace('_', ' ')}"
            is FormValue.Selection -> {
                val labels = value.selectedIds.mapNotNull { selectedId ->
                    field.formatting.options.firstOrNull { it.optionId == selectedId }?.label
                }
                if (labels.isNotEmpty()) labels.joinToString(", ")
                else if (value.selectedIds.isNotEmpty()) {
                    "${value.selectedIds.size} opção(ões) selecionada(s)"
                } else "Não preenchido"
            }
            is FormValue.Reference -> "Registo associado"
        }
}

@Composable
fun LumiereFormReviewPanel(
    review: FormReviewSnapshot,
    submissionMode: FormSubmissionMode,
    onReturnToEdit: () -> Unit,
    onConfirmSubmission: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = LumiereColors.Surface,
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier.padding(LumiereSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.md)
        ) {
            Text(
                text = "Rever antes de continuar",
                style = MaterialTheme.typography.titleLarge,
                color = LumiereColors.Gold
            )
            Text(
                text = "Confirma se as informações apresentadas estão corretas.",
                style = MaterialTheme.typography.bodyMedium,
                color = LumiereColors.MutedIvory
            )

            review.sections.forEach { section ->
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = LumiereColors.Gold
                )
                section.items.forEach { item ->
                    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)) {
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = LumiereColors.MutedIvory
                        )
                        Text(
                            text = item.displayValue,
                            style = MaterialTheme.typography.bodyLarge,
                            color = LumiereColors.Ivory
                        )
                    }
                }
            }

            if (review.hasProtectedContent) {
                LumiereAlertMessage(
                    title = "Conteúdo protegido",
                    message = "A submissão está bloqueada até existir autorização visual segura para os campos protegidos."
                )
            }
            if (review.visibleFieldCount == 0) {
                LumiereAlertMessage(
                    title = "Nada disponível para rever",
                    message = "Não é possível confirmar uma submissão sem campos visíveis e autorizados."
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LumiereSpacing.md)
            ) {
                Button(
                    onClick = onReturnToEdit,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Voltar à edição")
                }
                Button(
                    onClick = onConfirmSubmission,
                    enabled = review.visibleFieldCount > 0 && !review.hasProtectedContent,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (submissionMode == FormSubmissionMode.APPROVAL) {
                            "Solicitar aprovação"
                        } else {
                            "Confirmar e continuar"
                        }
                    )
                }
            }
        }
    }
}
