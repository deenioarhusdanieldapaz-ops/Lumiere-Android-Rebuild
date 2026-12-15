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
import androidx.compose.material3.Switch
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.ui.state.ToggleableState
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Surface
import app.lumiere.lifemanager.forms.domain.FormFrequencyUnit
import app.lumiere.lifemanager.forms.domain.FormOption
import app.lumiere.lifemanager.forms.domain.FormValue
import app.lumiere.lifemanager.ui.theme.LumiereSpacing
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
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

/**
 * Safe Markdown-lite preview. Only **bold** and _italic_ spans are interpreted;
 * HTML, scripts, links and embedded content remain literal text.
 */
internal fun buildSafeFormattedText(value: String): AnnotatedString = buildAnnotatedString {
    var index = 0
    while (index < value.length) {
        val marker = when {
            value.startsWith("**", index) -> "**"
            value[index] == '_' -> "_"
            else -> null
        }
        if (marker == null) {
            append(value[index])
            index += 1
        } else {
            val contentStart = index + marker.length
            val closing = value.indexOf(marker, contentStart)
            if (closing <= contentStart) {
                append(marker)
                index += marker.length
            } else {
                val style = if (marker == "**") {
                    SpanStyle(fontWeight = FontWeight.Bold)
                } else {
                    SpanStyle(fontStyle = FontStyle.Italic)
                }
                pushStyle(style)
                append(value.substring(contentStart, closing))
                pop()
                index = closing + marker.length
            }
        }
    }
}

@Composable
fun LumiereFormattedTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    errorMessage: String? = null,
    supportingText: String? = null,
    required: Boolean = false,
    enabled: Boolean = true
) {
    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(if (required) "$label *" else label) },
            supportingText = {
                val message = errorMessage ?: supportingText
                    ?: "Use **negrito** e _itálico_. HTML e scripts são sempre texto literal."
                Text(message)
            },
            isError = errorMessage != null,
            singleLine = false,
            enabled = enabled
        )
        Text("Pré-visualização", style = MaterialTheme.typography.labelMedium)
        Text(
            text = buildSafeFormattedText(value),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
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

@Composable
fun LumiereFrequencyField(
    stateKey: String,
    label: String,
    value: FormValue?,
    onValueChange: (FormValue?) -> Unit,
    supportingText: String? = null,
    errorMessage: String? = null,
    required: Boolean = false,
    enabled: Boolean = true
) {
    val frequency = value as? FormValue.FrequencyValue
    val invalidDraft = value as? FormValue.Text
    var countDraft by rememberSaveable(stateKey) {
        mutableStateOf(frequency?.intervalCount?.toString() ?: invalidDraft?.value.orEmpty())
    }
    var unitDraft by rememberSaveable(stateKey) {
        mutableStateOf(frequency?.unit?.name.orEmpty())
    }
    LaunchedEffect(value) {
        when (value) {
            is FormValue.FrequencyValue -> {
                countDraft = value.intervalCount.toString()
                unitDraft = value.unit.name
            }
            is FormValue.Text -> countDraft = value.value
            null -> {
                countDraft = ""
                unitDraft = ""
            }
            else -> Unit
        }
    }
    val count = countDraft.toIntOrNull()
    val unit = runCatching { FormFrequencyUnit.valueOf(unitDraft) }.getOrNull()
    val localError = when {
        countDraft.isNotBlank() && (count == null || count <= 0) ->
            "O intervalo deve ser um número inteiro positivo."
        count != null && unit == null -> "Selecione a unidade do intervalo."
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)) {
        LumiereNumberField(
            label = "$label (intervalo)",
            value = countDraft,
            onValueChange = { raw ->
                countDraft = raw
                val nextCount = raw.toIntOrNull()
                val nextUnit = runCatching { FormFrequencyUnit.valueOf(unitDraft) }.getOrNull()
                when {
                    raw.isBlank() -> onValueChange(null)
                    nextCount != null && nextCount > 0 && nextUnit != null ->
                        onValueChange(FormValue.FrequencyValue(nextCount, nextUnit))
                    else -> onValueChange(FormValue.Text(raw))
                }
            },
            supportingText = errorMessage ?: localError ?: supportingText
                ?: "Defina o intervalo e escolha explicitamente a unidade.",
            required = required,
            enabled = enabled
        )
        LumiereSingleSelectionField(
            label = "Unidade do intervalo",
            options = FormFrequencyUnit.values().map {
                FormOption(it.name, it.name.lowercase().replaceFirstChar { char -> char.uppercase() })
            },
            selectedId = unitDraft.ifBlank { null },
            onSelectionChange = { selected ->
                unitDraft = selected
                val nextCount = countDraft.toIntOrNull()
                val nextUnit = runCatching { FormFrequencyUnit.valueOf(selected) }.getOrNull()
                when {
                    nextCount != null && nextCount > 0 && nextUnit != null ->
                        onValueChange(FormValue.FrequencyValue(nextCount, nextUnit))
                    countDraft.isBlank() -> onValueChange(null)
                    else -> onValueChange(FormValue.Text(countDraft))
                }
            },
            enabled = enabled
        )
    }
}

@Composable
fun LumiereToggleField(
    label: String,
    value: Boolean?,
    onValueChange: (Boolean) -> Unit,
    supportingText: String? = null,
    errorMessage: String? = null,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(
                errorMessage ?: supportingText ?: if (value == null) "Sem resposta" else if (value) "Ativo" else "Inativo",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Switch(checked = value == true, onCheckedChange = onValueChange, enabled = enabled)
    }
}

/** Tri-state checkbox preserves unanswered as distinct from false. */
@Composable
fun LumiereCheckboxField(
    label: String,
    value: Boolean?,
    onValueChange: (Boolean) -> Unit,
    errorMessage: String? = null,
    enabled: Boolean = true
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TriStateCheckbox(
            state = when (value) {
                null -> ToggleableState.Indeterminate
                true -> ToggleableState.On
                false -> ToggleableState.Off
            },
            onClick = { onValueChange(value != true) },
            enabled = enabled
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (errorMessage != null) {
                Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            } else if (value == null) {
                Text("Sem resposta", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Offset-aware input; no timezone or UTC offset is invented. */
@Composable
fun LumiereDateTimeField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    errorMessage: String? = null,
    enabled: Boolean = true
) {
    var draft by rememberSaveable(value) { mutableStateOf(value) }
    val valid = draft.isBlank() || runCatching { OffsetDateTime.parse(draft) }.isSuccess
    OutlinedTextField(
        value = draft,
        onValueChange = { candidate ->
            draft = candidate
            onValueChange(candidate)
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text("AAAA-MM-DDTHH:mm:ss+02:00") },
        supportingText = {
            Text(errorMessage ?: if (valid) "Inclua explicitamente o desvio UTC, por exemplo +02:00."
            else "Formato inválido. Use data, hora e desvio UTC.")
        },
        isError = errorMessage != null || !valid,
        singleLine = true,
        enabled = enabled
    )
}

/** Both interval endpoints remain explicit offset-aware date-times. */
@Composable
fun LumiereDateTimeIntervalField(
    label: String,
    start: String,
    end: String,
    onIntervalChange: (String, String) -> Unit,
    errorMessage: String? = null,
    enabled: Boolean = true
) {
    var startDraft by rememberSaveable(start, end) { mutableStateOf(start) }
    var endDraft by rememberSaveable(start, end) { mutableStateOf(end) }
    fun emitIfValid(candidateStart: String, candidateEnd: String) {
        if (candidateStart.isBlank() && candidateEnd.isBlank()) onIntervalChange("", "")
        else onIntervalChange(candidateStart, candidateEnd)
    }
    val parsedStart = runCatching { OffsetDateTime.parse(startDraft) }.getOrNull()
    val parsedEnd = runCatching { OffsetDateTime.parse(endDraft) }.getOrNull()
    val intervalValid = (startDraft.isBlank() && endDraft.isBlank()) ||
        (parsedStart != null && parsedEnd != null && parsedStart.isBefore(parsedEnd))
    val intervalMessage = errorMessage ?: if (intervalValid) null
        else "Indique início e fim válidos; o início deve anteceder o fim."
    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = startDraft,
            onValueChange = { startDraft = it; emitIfValid(it, endDraft) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Início") },
            placeholder = { Text("AAAA-MM-DDTHH:mm:ss+02:00") },
            isError = intervalMessage != null,
            supportingText = { if (intervalMessage != null) Text(intervalMessage) },
            singleLine = true,
            enabled = enabled
        )
        OutlinedTextField(
            value = endDraft,
            onValueChange = { endDraft = it; emitIfValid(startDraft, it) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Fim") },
            placeholder = { Text("AAAA-MM-DDTHH:mm:ss+02:00") },
            isError = intervalMessage != null,
            supportingText = { if (intervalMessage != null) Text(intervalMessage) },
            singleLine = true,
            enabled = enabled
        )
    }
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

internal fun filterFormOptions(options: List<FormOption>, query: String): List<FormOption> =
    if (query.isBlank()) options
    else options.filter { it.label.contains(query, ignoreCase = true) }

@Composable
fun LumiereSearchableListField(
    stateKey: String,
    label: String,
    options: List<FormOption>,
    selectedIds: Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
    enabled: Boolean = true
) {
    var query by rememberSaveable(stateKey) { mutableStateOf("") }
    val filteredOptions = filterFormOptions(options, query)
    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Pesquisar opções") },
            singleLine = true,
            enabled = enabled
        )
        Text("Selecionadas: ${selectedIds.size}", style = MaterialTheme.typography.bodySmall)
        if (filteredOptions.isEmpty()) {
            Text("Nenhuma opção corresponde à pesquisa.", style = MaterialTheme.typography.bodySmall)
        } else {
            LumiereMultiSelectionField(
                label = label,
                options = filteredOptions,
                selectedIds = selectedIds,
                onSelectionChange = onSelectionChange,
                enabled = enabled
            )
        }
    }
}

data class LumiereSearchResult(
    val providerId: String,
    val referenceId: String,
    val referenceType: String,
    val label: String
) {
    init {
        require(providerId.matches(Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")))
        require(referenceType.matches(Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")))
        require(referenceId.isNotBlank() && referenceId.length <= 256)
        require(label.isNotBlank() && label.length <= 160)
    }

    fun toReference() = FormValue.Reference(providerId, referenceId, referenceType)
}

/**
 * Search query is transient UI state; only a selected typed provider reference enters the form.
 * The provider must authorize and filter results before supplying them to this component.
 */
@Composable
fun LumiereSearchField(
    stateKey: String,
    label: String,
    selectedReference: FormValue.Reference?,
    results: List<LumiereSearchResult>,
    onSearch: ((String) -> Unit)?,
    onSelect: (FormValue.Reference) -> Unit,
    onClearSelection: () -> Unit,
    enabled: Boolean = true
) {
    var query by rememberSaveable(stateKey) { mutableStateOf("") }
    val queryTooLong = query.codePointCount(0, query.length) > 256
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Consulta") },
            singleLine = true,
            enabled = enabled && onSearch != null
        )
        if (onSearch != null) {
            Button(
                onClick = { onSearch(query) },
                enabled = enabled && query.isNotBlank() && !queryTooLong
            ) { Text("Pesquisar") }
            if (queryTooLong) {
                Text(
                    "A consulta não pode ultrapassar 256 caracteres.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else {
            Text(
                "Fornecedor autorizado de pesquisa ainda não integrado.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (selectedReference != null) {
            Text("Referência selecionada.", style = MaterialTheme.typography.bodySmall)
            Button(onClick = onClearSelection, enabled = enabled) { Text("Limpar seleção") }
        }
        results.take(20).forEach { result ->
            Button(
                onClick = { onSelect(result.toReference()) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) { Text(result.label) }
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
    onAddAttachment: (() -> Unit)?,
    onRemoveAttachment: (FormValue.Reference) -> Unit,
    modifier: Modifier = Modifier,
    resourceLabel: String = "Anexo",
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
                    text = "$resourceLabel ${index + 1} · selecionado",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                Button(
                    onClick = { onRemoveAttachment(attachment) },
                    enabled = enabled
                ) { Text("Remover") }
            }
        }
        if (onAddAttachment != null) {
            Button(onClick = onAddAttachment, enabled = enabled) {
                Text("Adicionar $resourceLabel")
            }
        } else {
            Text(
                "Fornecedor de $resourceLabel ainda não integrado.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
fun LumiereReferenceField(
    label: String,
    reference: FormValue.Reference?,
    referenceLabel: String,
    onSelect: (() -> Unit)?,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        if (reference != null) {
            Text(
                "$referenceLabel selecionado",
                style = MaterialTheme.typography.bodyMedium
            )
            Button(onClick = onClear, enabled = enabled) { Text("Limpar seleção") }
        } else {
            Text("Nenhuma referência selecionada.", style = MaterialTheme.typography.bodySmall)
        }
        if (onSelect != null) {
            Button(onClick = onSelect, enabled = enabled) { Text("Selecionar $referenceLabel") }
        } else {
            Text(
                "Fornecedor autorizado ainda não integrado.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}
