package app.lumiere.lifemanager.forms.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Surface
import app.lumiere.lifemanager.forms.domain.FormOption
import app.lumiere.lifemanager.forms.domain.FormValue
import app.lumiere.lifemanager.ui.theme.LumiereSpacing
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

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
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = if (allowDecimal) androidx.compose.ui.text.input.KeyboardType.Decimal
            else androidx.compose.ui.text.input.KeyboardType.Number
        )
    )
}

/** Opens a visual Material calendar and returns the selected date as ISO-8601 (yyyy-MM-dd). */
@OptIn(ExperimentalMaterial3Api::class)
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
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val selectedDate = remember(isoDate) {
        runCatching { LocalDate.parse(isoDate) }.getOrNull()
    }
    val selectedDateMillis = selectedDate
        ?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = selectedDateMillis
    )
    LaunchedEffect(selectedDateMillis) {
        datePickerState.selectedDateMillis = selectedDateMillis
    }

    OutlinedTextField(
        value = isoDate,
        onValueChange = {},
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = { showPicker = true }
            )
            .semantics { contentDescription = "$label. Abrir calendário." },
        readOnly = true,
        enabled = enabled,
        label = { Text(if (required) "$label *" else label) },
        placeholder = { Text("Selecionar data") },
        trailingIcon = {
            TextButton(onClick = { showPicker = true }, enabled = enabled) {
                Text("Calendário")
            }
        },
        supportingText = {
            if (errorMessage != null) Text(errorMessage)
        },
        isError = errorMessage != null,
        singleLine = true
    )

    if (showPicker) {
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            onDateChange(
                                Instant.ofEpochMilli(millis)
                                    .atZone(ZoneOffset.UTC)
                                    .toLocalDate()
                                    .format(DateTimeFormatter.ISO_LOCAL_DATE)
                            )
                        }
                        showPicker = false
                    }
                ) { Text("Confirmar") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancelar") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

/** Opens a visual 24-hour clock and returns the selected time as ISO-8601 (HH:mm). */
@OptIn(ExperimentalMaterial3Api::class)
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
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val selectedTime = remember(isoTime) {
        runCatching { LocalTime.parse(isoTime) }.getOrNull()
    }

    OutlinedTextField(
        value = isoTime,
        onValueChange = {},
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = { showPicker = true }
            )
            .semantics { contentDescription = "$label. Abrir relógio." },
        readOnly = true,
        enabled = enabled,
        label = { Text(if (required) "$label *" else label) },
        placeholder = { Text("Selecionar hora") },
        trailingIcon = {
            TextButton(onClick = { showPicker = true }, enabled = enabled) {
                Text("Relógio")
            }
        },
        supportingText = {
            if (errorMessage != null) Text(errorMessage)
        },
        isError = errorMessage != null,
        singleLine = true
    )

    if (showPicker) {
        val timeState = rememberTimePickerState(
            initialHour = selectedTime?.hour ?: 8,
            initialMinute = selectedTime?.minute ?: 0,
            is24Hour = true
        )
        Dialog(
            onDismissRequest = { showPicker = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumiereSpacing.lg),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier.padding(LumiereSpacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(LumiereSpacing.md)
                ) {
                    Text("Selecionar hora", style = MaterialTheme.typography.titleLarge)
                    TimePicker(state = timeState)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showPicker = false }) {
                            Text("Cancelar")
                        }
                        TextButton(
                            onClick = {
                                onTimeChange(
                                    LocalTime.of(timeState.hour, timeState.minute)
                                        .format(DateTimeFormatter.ofPattern("HH:mm"))
                                )
                                showPicker = false
                            }
                        ) { Text("Confirmar") }
                    }
                }
            }
        }
    }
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
