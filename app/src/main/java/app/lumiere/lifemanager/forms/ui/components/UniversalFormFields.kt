package app.lumiere.lifemanager.forms.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import app.lumiere.lifemanager.forms.domain.FormOption
import app.lumiere.lifemanager.forms.domain.FormValue
import app.lumiere.lifemanager.ui.theme.LumiereSpacing

/**
 * Reusable, controlled form fields.
 *
 * These composables only present and collect typed input. They do not authorize operations,
 * persist values, resolve provider references, or replace module-owned business validation.
 */
@Composable
fun LumiereTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    errorMessage: String? = null,
    required: Boolean = false,
    singleLine: Boolean = true,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(if (required) "$label *" else label) },
        supportingText = {
            val message = errorMessage ?: supportingText
            if (message != null) Text(message)
        },
        isError = errorMessage != null,
        singleLine = singleLine,
        enabled = enabled
    )
}

@Composable
fun LumiereNumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    allowDecimal: Boolean = false,
    supportingText: String? = null,
    errorMessage: String? = null,
    required: Boolean = false,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(if (required) "$label *" else label) },
        supportingText = {
            val message = errorMessage ?: supportingText
            if (message != null) Text(message)
        },
        isError = errorMessage != null,
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (allowDecimal) KeyboardType.Decimal else KeyboardType.Number
        )
    )
}

/** Date values are exchanged as ISO-8601 text (yyyy-MM-dd). */
@Composable
fun LumiereDateField(
    label: String,
    isoDate: String,
    onDateChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    required: Boolean = false,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = isoDate,
        onValueChange = onDateChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(if (required) "$label *" else label) },
        supportingText = {
            Text(errorMessage ?: "Formato: AAAA-MM-DD")
        },
        isError = errorMessage != null,
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    )
}

/** Time values are exchanged as 24-hour ISO-8601 text (HH:mm). */
@Composable
fun LumiereTimeField(
    label: String,
    isoTime: String,
    onTimeChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    required: Boolean = false,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = isoTime,
        onValueChange = onTimeChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(if (required) "$label *" else label) },
        supportingText = {
            Text(errorMessage ?: "Formato: HH:mm (24 horas)")
        },
        isError = errorMessage != null,
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    )
}

@Composable
fun LumiereSingleSelectionField(
    label: String,
    options: List<FormOption>,
    selectedId: String?,
    onSelectionChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        options.forEach { option ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "$label: ${option.label}" },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = selectedId == option.optionId,
                    onClick = { onSelectionChange(option.optionId) },
                    enabled = enabled
                )
                Text(option.label, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun LumiereMultiSelectionField(
    label: String,
    options: List<FormOption>,
    selectedIds: Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        options.forEach { option ->
            val checked = option.optionId in selectedIds
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "$label: ${option.label}" },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { isChecked ->
                        onSelectionChange(
                            if (isChecked) selectedIds + option.optionId
                            else selectedIds - option.optionId
                        )
                    },
                    enabled = enabled
                )
                Text(option.label, modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Displays provider references only. File bytes, filesystem paths and URI secrets must stay
 * outside FormValue and outside this presentation component.
 */
@Composable
fun LumiereAttachmentField(
    label: String,
    attachments: List<FormValue.Reference>,
    onAddAttachment: () -> Unit,
    onRemoveAttachment: (FormValue.Reference) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        attachments.forEachIndexed { index, attachment ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)
            ) {
                Text(
                    text = "Anexo ${index + 1} · ${attachment.referenceType}",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                Button(
                    onClick = { onRemoveAttachment(attachment) },
                    enabled = enabled
                ) { Text("Remover") }
            }
        }
        Button(onClick = onAddAttachment, enabled = enabled) {
            Text("Adicionar anexo")
        }
    }
}
