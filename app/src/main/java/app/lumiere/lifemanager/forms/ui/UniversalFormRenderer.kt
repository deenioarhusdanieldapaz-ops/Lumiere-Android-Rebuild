package app.lumiere.lifemanager.forms.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import app.lumiere.lifemanager.forms.domain.FormDefinition
import app.lumiere.lifemanager.forms.domain.FormDefinitionValidation
import app.lumiere.lifemanager.forms.domain.FormDefinitionValidator
import app.lumiere.lifemanager.forms.domain.FormFieldDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldType
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.forms.domain.FormSessionSnapshot
import app.lumiere.lifemanager.forms.domain.FormSessionStatus
import app.lumiere.lifemanager.forms.domain.FormSubmissionMode
import app.lumiere.lifemanager.forms.domain.FormValue
import app.lumiere.lifemanager.forms.domain.visibleFieldIds
import app.lumiere.lifemanager.forms.ui.components.LumiereAlertMessage
import app.lumiere.lifemanager.forms.ui.components.LumiereAttachmentField
import app.lumiere.lifemanager.forms.ui.components.LumiereDateField
import app.lumiere.lifemanager.forms.ui.components.LumiereDateTimeField
import app.lumiere.lifemanager.forms.ui.components.LumiereDateTimeIntervalField
import app.lumiere.lifemanager.forms.ui.components.LumiereFrequencyField
import app.lumiere.lifemanager.forms.ui.components.LumiereFormattedTextField
import app.lumiere.lifemanager.forms.ui.components.LumiereToggleField
import app.lumiere.lifemanager.forms.ui.components.LumiereCheckboxField
import app.lumiere.lifemanager.forms.ui.components.LumiereEmptyState
import app.lumiere.lifemanager.forms.ui.components.LumiereErrorState
import app.lumiere.lifemanager.forms.ui.components.LumiereInlineMessage
import app.lumiere.lifemanager.forms.ui.components.LumiereLoadingState
import app.lumiere.lifemanager.forms.ui.components.LumiereMultiSelectionField
import app.lumiere.lifemanager.forms.ui.components.LumiereNumberField
import app.lumiere.lifemanager.forms.ui.components.LumiereReferenceField
import app.lumiere.lifemanager.forms.ui.components.LumiereSearchField
import app.lumiere.lifemanager.forms.ui.components.LumiereSearchableListField
import app.lumiere.lifemanager.forms.ui.components.LumiereSearchResult
import app.lumiere.lifemanager.forms.ui.components.LumiereSingleSelectionField
import app.lumiere.lifemanager.forms.ui.components.LumiereTextField
import app.lumiere.lifemanager.forms.ui.components.LumiereTimeField
import app.lumiere.lifemanager.ui.theme.LumiereColors
import app.lumiere.lifemanager.ui.theme.LumiereSpacing

/**
 * Declarative Compose renderer for validated universal form definitions.
 *
 * The renderer only presents fields and forwards typed edits. It does not persist data,
 * authorize access, run module operations, or decide submission outcomes.
 */
@Composable
fun LumiereUniversalFormRenderer(
    definition: FormDefinition,
    session: FormSessionSnapshot,
    modifier: Modifier = Modifier,
    onValueChange: (fieldId: String, value: FormValue?) -> Unit,
    onAddAttachment: ((fieldId: String) -> Unit)? = null,
    onPreviousSection: () -> Unit,
    onContinueSection: () -> Unit,
    /** Returns from the review summary to editable fields. */
    onReturnToEdit: () -> Unit,
    /** Delegates authorization, idempotency and persistence to the owning module. */
    onConfirmSubmission: () -> Unit,
    draftState: FormDraftPresentationState = FormDraftPresentationState.Hidden,
    onSaveDraft: (() -> Unit)? = null,
    onResumeDraft: ((String) -> Unit)? = null,
    onDiscardDraft: ((String) -> Unit)? = null,
    onSelectReference: ((fieldId: String, type: FormFieldType) -> Unit)? = null,
    searchResults: Map<String, List<LumiereSearchResult>> = emptyMap(),
    onSearch: ((fieldId: String, query: String) -> Unit)? = null,
    /** Optional host callback that focuses or navigates to a field from the error summary. */
    onFocusField: ((fieldId: String) -> Unit)? = null
) {
    val validation = remember(definition) {
        FormDefinitionValidator.validateAndSnapshot(definition)
    }

    val safeDefinition = (validation as? FormDefinitionValidation.Valid)?.snapshot
    if (safeDefinition == null) {
        LumiereErrorState(
            message = "Não foi possível carregar este formulário. Verifique a definição e tente novamente.",
            modifier = modifier
        )
        return
    }

    if (session.formId != safeDefinition.formId ||
        session.moduleId != safeDefinition.moduleId ||
        session.schemaVersion != safeDefinition.schemaVersion ||
        session.values.keys != safeDefinition.fields.map { it.fieldId }.toSet()
    ) {
        LumiereErrorState(
            message = "A sessão deste formulário não corresponde à versão atual. Reabra o formulário.",
            modifier = modifier
        )
        return
    }

    val orderedSections = remember(safeDefinition) {
        safeDefinition.sections.sortedBy { it.position }
    }
    val visibleFieldIds = remember(safeDefinition, session.values) {
        safeDefinition.visibleFieldIds(session.values)
    }
    val editable = session.status == FormSessionStatus.EDITING ||
        session.status == FormSessionStatus.VALIDATION_FAILED
    val issuePresentations = formIssuePresentations(
        issues = session.issues,
        fields = safeDefinition.fields,
        visibleFieldIds = visibleFieldIds
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LumiereSpacing.lg)
    ) {
        Text(
            text = safeDefinition.title,
            style = MaterialTheme.typography.headlineSmall,
            color = LumiereColors.Ivory
        )

        if (shouldPresentDraftStatus(session.status)) {
            LumiereFormDraftStatus(
                state = draftState,
                onSaveDraft = onSaveDraft,
                onResumeDraft = onResumeDraft,
                onDiscardDraft = onDiscardDraft
            )
        }

        if (session.status == FormSessionStatus.VALIDATION_FAILED && issuePresentations.isNotEmpty()) {
            LumiereFormIssueSummary(issues = issuePresentations, onNavigateToField = onFocusField)
        }

        when (session.status) {
            FormSessionStatus.VALIDATING -> LumiereLoadingState(
                message = "A validar os dados. Os valores introduzidos estão preservados."
            )

            FormSessionStatus.ACCESS_DENIED -> LumiereAlertMessage(
                title = "Acesso não autorizado",
                message = "As permissões necessárias não estão disponíveis."
            )

            FormSessionStatus.CONFLICT -> LumiereAlertMessage(
                title = "Alterações em conflito",
                message = "Os dados foram alterados noutro local. Atualize a informação antes de tentar novamente."
            )

            FormSessionStatus.SUBMISSION_FAILED -> Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(LumiereSpacing.md)
            ) {
                LumiereAlertMessage(
                    title = "Não foi possível guardar",
                    message = "A gravação não foi confirmada. Os valores introduzidos foram preservados; reveja e tente novamente."
                )
                Button(onClick = onReturnToEdit, modifier = Modifier.fillMaxWidth()) {
                    Text("Voltar a editar")
                }
            }
            FormSessionStatus.READY_TO_SUBMIT -> {
                val review = remember(safeDefinition, session.values, visibleFieldIds) {
                    FormReviewBuilder.build(
                        definition = safeDefinition,
                        values = session.values,
                        visibleFieldIds = visibleFieldIds
                    )
                }
                LumiereFormReviewPanel(
                    review = review,
                    submissionMode = safeDefinition.submissionPolicy.mode,
                    onReturnToEdit = onReturnToEdit,
                    onConfirmSubmission = onConfirmSubmission
                )
            }

            FormSessionStatus.SUBMITTING -> LumiereAlertMessage(
                title = "Submissão em curso",
                message = "A operação está a ser processada. Aguarde a confirmação do módulo."
            )

            FormSessionStatus.SUBMITTED -> LumiereAlertMessage(
                title = "Submissão confirmada",
                message = "O módulo confirmou a gravação desta operação."
            )

            else -> when (session.mode) {
            app.lumiere.lifemanager.forms.domain.FormMode.QUICK -> {
                // QUICK is deliberately compact and only accepts definitions already
                // constrained to one simple section by FormModeSelector.
                val section = orderedSections.singleOrNull()
                if (section == null) {
                    LumiereErrorState(
                        message = "A apresentação compacta deste formulário não está disponível."
                    )
                } else {
                    val fields = safeDefinition.fields.filter {
                        it.sectionId == section.sectionId && it.fieldId in visibleFieldIds
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = LumiereColors.Surface,
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(
                            modifier = Modifier.padding(LumiereSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.md)
                        ) {
                            Text(
                                text = section.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = LumiereColors.Gold
                            )
                            section.description?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LumiereColors.MutedIvory
                                )
                            }
                            LumiereFormSectionFields(
                                fields = fields,
                                session = session,
                                editable = editable,
                                onValueChange = onValueChange,
                                onAddAttachment = onAddAttachment,
                                onSelectReference = onSelectReference,
                                searchResults = searchResults,
                                onSearch = onSearch
                            )
                            if (fields.isEmpty()) {
                                LumiereEmptyState(
                                    title = "Nenhum campo disponível",
                                    description = "Não existem campos visíveis nesta operação."
                                )
                            }
                        }
                    }
                }
            }

            app.lumiere.lifemanager.forms.domain.FormMode.FULL -> {
                // FULL is a single-page form: every visible section stays in the
                // same vertical document, without step navigation or hidden values.
                orderedSections.forEach { section ->
                    val fields = safeDefinition.fields.filter {
                        it.sectionId == section.sectionId && it.fieldId in visibleFieldIds
                    }
                    if (fields.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = LumiereColors.Surface,
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Column(
                                modifier = Modifier.padding(LumiereSpacing.lg),
                                verticalArrangement = Arrangement.spacedBy(LumiereSpacing.md)
                            ) {
                                Text(
                                    text = section.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = LumiereColors.Gold
                                )
                                section.description?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LumiereColors.MutedIvory
                                    )
                                }
                                LumiereFormSectionFields(
                                    fields = fields,
                                    session = session,
                                    editable = editable,
                                    onValueChange = onValueChange,
                                    onAddAttachment = onAddAttachment,
                                    onSelectReference = onSelectReference,
                                    searchResults = searchResults,
                                    onSearch = onSearch
                                )
                            }
                        }
                    }
                }
                if (visibleFieldIds.isEmpty()) {
                    LumiereEmptyState(
                        title = "Nenhum campo disponível",
                        description = "Os campos deste formulário ainda não estão visíveis."
                    )
                }
            }

            app.lumiere.lifemanager.forms.domain.FormMode.MULTI_STEP -> {
                val sectionIndex = session.currentSectionIndex
                val section = orderedSections.getOrNull(sectionIndex)

                if (orderedSections.size != session.sectionCount || section == null) {
                    LumiereErrorState(
                        message = "Não foi possível determinar a etapa atual do formulário."
                    )
                } else {
                    Text(
                        text = "Etapa ${sectionIndex + 1} de ${orderedSections.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = LumiereColors.Gold
                    )
                    LinearProgressIndicator(
                        progress = (sectionIndex + 1f) / orderedSections.size.toFloat(),
                        modifier = Modifier.fillMaxWidth(),
                        color = LumiereColors.Gold,
                        trackColor = LumiereColors.SurfaceElevated
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = LumiereColors.Surface,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(
                            modifier = Modifier.padding(LumiereSpacing.lg),
                            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.md)
                        ) {
                            Text(
                                text = section.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = LumiereColors.Gold
                            )
                            section.description?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = LumiereColors.MutedIvory
                                )
                            }
                            val fields = safeDefinition.fields.filter {
                                it.sectionId == section.sectionId && it.fieldId in visibleFieldIds
                            }
                            LumiereFormSectionFields(
                                fields = fields,
                                session = session,
                                editable = editable,
                                onValueChange = onValueChange,
                                onAddAttachment = onAddAttachment,
                                onSelectReference = onSelectReference,
                                searchResults = searchResults,
                                onSearch = onSearch
                            )
                            if (fields.isEmpty()) {
                                LumiereEmptyState(
                                    title = "Nenhum campo disponível",
                                    description = "Não existem campos visíveis nesta etapa."
                                )
                            }
                        }
                    }

                    session.issues.filter { it.fieldId == null }.forEach { issue ->
                        LumiereInlineMessage(formIssueMessage(issue.code), isError = true)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LumiereSpacing.md)
                    ) {
                        Button(
                            onClick = onPreviousSection,
                            enabled = editable && sectionIndex > 0,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Voltar")
                        }
                        Button(
                            onClick = onContinueSection,
                            enabled = editable,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (sectionIndex == orderedSections.lastIndex) {
                                    "Validar etapa"
                                } else {
                                    "Validar e continuar"
                                }
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

 
@Composable
private fun LumiereFormSectionFields(
    fields: List<FormFieldDefinition>,
    session: FormSessionSnapshot,
    editable: Boolean,
    onValueChange: (fieldId: String, value: FormValue?) -> Unit,
    onAddAttachment: ((fieldId: String) -> Unit)?,
    onSelectReference: ((fieldId: String, type: FormFieldType) -> Unit)?,
    searchResults: Map<String, List<LumiereSearchResult>>,
    onSearch: ((fieldId: String, query: String) -> Unit)?
) {
    fields.forEach { field ->
        val fieldIssues = session.issues
            .filter { it.fieldId == field.fieldId }
            .map { it.code }
        LumiereFormFieldRenderer(
            field = field,
            value = session.values[field.fieldId],
            issueCodes = fieldIssues,
            enabled = editable,
            onValueChange = { value -> onValueChange(field.fieldId, value) },
            onAddAttachment = onAddAttachment?.let { callback -> { callback(field.fieldId) } },
            onSelectReference = onSelectReference?.let { callback ->
                { type -> callback(field.fieldId, type) }
            },
            searchResults = searchResults[field.fieldId].orEmpty(),
            onSearch = onSearch?.let { callback -> { query -> callback(field.fieldId, query) } }
        )
    }
}

@Composable
private fun LumiereFormFieldRenderer(
    field: FormFieldDefinition,
    value: FormValue?,
    issueCodes: List<String>,
    enabled: Boolean,
    onValueChange: (FormValue?) -> Unit,
    onAddAttachment: (() -> Unit)?,
    onSelectReference: ((FormFieldType) -> Unit)?,
    searchResults: List<LumiereSearchResult>,
    onSearch: ((String) -> Unit)?
) {
    val errorMessage = issueCodes.firstOrNull()?.let(::formIssueMessage)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)
    ) {
        // Until the trusted sensitive-content gate is integrated, protected classifications
        // fail closed: neither values nor editable controls are exposed here.
        if (field.classification == FormPrivacyLevel.L2 ||
            field.classification == FormPrivacyLevel.L3
        ) {
            LumiereAlertMessage(
                title = "Conteúdo protegido",
                message = "Este campo requer a integração do controlo de privacidade."
            )
            return@Column
        }

        when (field.type) {
            FormFieldType.SHORT_TEXT,
            FormFieldType.LONG_TEXT,
            FormFieldType.NOTE -> {
                LumiereTextField(
                    label = field.label,
                    value = (value as? FormValue.Text)?.value.orEmpty(),
                    onValueChange = { onValueChange(FormValue.Text(it)) },
                    supportingText = field.description ?: if (field.type == FormFieldType.FORMATTED_TEXT) {
                        "Texto simples controlado; HTML e scripts não são aceites."
                    } else null,
                    errorMessage = errorMessage,
                    required = field.required,
                    singleLine = field.type == FormFieldType.SHORT_TEXT,
                    enabled = enabled
                )
            }

            FormFieldType.FORMATTED_TEXT -> {
                LumiereFormattedTextField(
                    label = field.label,
                    value = (value as? FormValue.Text)?.value.orEmpty(),
                    onValueChange = { onValueChange(FormValue.Text(it)) },
                    supportingText = field.description,
                    errorMessage = errorMessage,
                    required = field.required,
                    enabled = enabled
                )
            }

            FormFieldType.INTEGER,
            FormFieldType.ORDER,
            FormFieldType.DECIMAL,
            FormFieldType.CURRENCY,
            FormFieldType.PERCENTAGE,
            FormFieldType.QUANTITY,
            FormFieldType.FINANCIAL -> {
                val decimal = field.type in setOf(
                    FormFieldType.DECIMAL,
                    FormFieldType.CURRENCY,
                    FormFieldType.PERCENTAGE,
                    FormFieldType.QUANTITY,
                    FormFieldType.FINANCIAL
                )
                val current = when (value) {
                    is FormValue.Integer -> value.value.toString()
                    is FormValue.Decimal -> value.exactValue
                    is FormValue.Text -> value.value
                    else -> ""
                }
                LumiereNumberField(
                    label = field.label,
                    value = current,
                    onValueChange = { input ->
                        val next = when {
                            input.isBlank() -> null
                            decimal -> runCatching { FormValue.Decimal(input) }
                                .getOrElse { FormValue.Text(input) }
                            else -> input.toLongOrNull()?.let { FormValue.Integer(it) }
                                ?: FormValue.Text(input)
                        }
                        onValueChange(next)
                    },
                    allowDecimal = decimal,
                    supportingText = listOfNotNull(
                        field.description,
                        when (field.type) {
                            FormFieldType.CURRENCY, FormFieldType.FINANCIAL -> "Moeda: ${field.semantics.currencyCode}"
                            FormFieldType.QUANTITY -> "Unidade: ${field.semantics.unitId}"
                            FormFieldType.PERCENTAGE -> "Percentagem de 0 a 100"
                            FormFieldType.ORDER -> "Posição de apresentação (inteiro não negativo)"
                            else -> null
                        }
                    ).joinToString(" · ").ifBlank { null },
                    errorMessage = errorMessage,
                    required = field.required,
                    enabled = enabled
                )
            }

            FormFieldType.TOGGLE -> {
                LumiereToggleField(
                    label = field.label,
                    value = (value as? FormValue.BooleanValue)?.value,
                    onValueChange = { onValueChange(FormValue.BooleanValue(it)) },
                    supportingText = field.description,
                    errorMessage = errorMessage,
                    enabled = enabled
                )
            }

            FormFieldType.CHECKBOX -> {
                LumiereCheckboxField(
                    label = field.label,
                    value = (value as? FormValue.BooleanValue)?.value,
                    onValueChange = { onValueChange(FormValue.BooleanValue(it)) },
                    errorMessage = errorMessage,
                    enabled = enabled
                )
            }

            FormFieldType.DATE -> {
                LumiereDateField(
                    label = field.label,
                    isoDate = (value as? FormValue.DateValue)?.isoDate.orEmpty(),
                    onDateChange = { onValueChange(FormValue.DateValue(it)) },
                    errorMessage = errorMessage,
                    required = field.required,
                    enabled = enabled
                )
            }

            FormFieldType.TIME -> {
                LumiereTimeField(
                    label = field.label,
                    isoTime = (value as? FormValue.TimeValue)?.isoTime.orEmpty(),
                    onTimeChange = { onValueChange(FormValue.TimeValue(it)) },
                    errorMessage = errorMessage,
                    required = field.required,
                    enabled = enabled
                )
            }

            FormFieldType.DATE_TIME -> {
                LumiereDateTimeField(
                    label = field.label,
                    value = (value as? FormValue.DateTimeValue)?.isoDateTime.orEmpty(),
                    onValueChange = {
                        onValueChange(if (it.isBlank()) null else FormValue.DateTimeValue(it))
                    },
                    errorMessage = errorMessage,
                    enabled = enabled
                )
            }

            FormFieldType.DATE_TIME_INTERVAL -> {
                val interval = value as? FormValue.DateTimeIntervalValue
                LumiereDateTimeIntervalField(
                    label = field.label,
                    start = interval?.start.orEmpty(),
                    end = interval?.end.orEmpty(),
                    onIntervalChange = { start, end ->
                        onValueChange(
                            if (start.isBlank() && end.isBlank()) null
                            else FormValue.DateTimeIntervalValue(start, end)
                        )
                    },
                    errorMessage = errorMessage,
                    enabled = enabled
                )
            }

            FormFieldType.DURATION -> {
                val seconds = when (value) {
                    is FormValue.DurationValue -> value.seconds.toString()
                    is FormValue.Text -> value.value
                    else -> ""
                }
                LumiereNumberField(
                    label = "${field.label} (segundos)",
                    value = seconds,
                    onValueChange = { raw ->
                        onValueChange(if (raw.isBlank()) null else raw.toLongOrNull()?.let {
                            FormValue.DurationValue(it)
                        } ?: FormValue.Text(raw))
                    },
                    supportingText = field.description ?: "Duração não negativa em segundos.",
                    errorMessage = errorMessage,
                    required = field.required,
                    enabled = enabled
                )
            }

            FormFieldType.FREQUENCY -> {
                LumiereFrequencyField(
                    stateKey = field.fieldId,
                    label = field.label,
                    value = value,
                    onValueChange = { onValueChange(it) },
                    supportingText = field.description,
                    errorMessage = errorMessage,
                    required = field.required,
                    enabled = enabled
                )
            }

            FormFieldType.SINGLE_SELECTION,
            FormFieldType.EXCLUSIVE_OPTIONS,
            FormFieldType.PRIORITY,
            FormFieldType.STATE,
            FormFieldType.CATEGORY,
            -> {
                val selected = (value as? FormValue.Selection)?.selectedIds?.firstOrNull()
                LumiereSingleSelectionField(
                    label = field.label,
                    options = field.formatting.options,
                    selectedId = selected,
                    onSelectionChange = { onValueChange(FormValue.Selection(listOf(it))) },
                    enabled = enabled
                )
                if (errorMessage != null) LumiereInlineMessage(errorMessage, isError = true)
            }

            FormFieldType.MULTI_SELECTION,
            FormFieldType.TAGS -> {
                LumiereMultiSelectionField(
                    label = field.label,
                    options = field.formatting.options,
                    selectedIds = (value as? FormValue.Selection)?.selectedIds?.toSet().orEmpty(),
                    onSelectionChange = { onValueChange(FormValue.Selection(it.toList())) },
                    enabled = enabled
                )
                if (errorMessage != null) LumiereInlineMessage(errorMessage, isError = true)
            }

            FormFieldType.SEARCHABLE_LIST -> {
                LumiereSearchableListField(
                    stateKey = field.fieldId,
                    label = field.label,
                    options = field.formatting.options,
                    selectedIds = (value as? FormValue.Selection)?.selectedIds?.toSet().orEmpty(),
                    onSelectionChange = { onValueChange(FormValue.Selection(it.toList())) },
                    enabled = enabled
                )
                if (errorMessage != null) LumiereInlineMessage(errorMessage, isError = true)
            }

            FormFieldType.ATTACHMENT,
            FormFieldType.IMAGE,
            FormFieldType.DOCUMENT -> {
                val resource = value as? FormValue.Reference
                LumiereAttachmentField(
                    label = field.label,
                    attachments = listOfNotNull(resource),
                    onAddAttachment = if (enabled) onAddAttachment else null,
                    onRemoveAttachment = { onValueChange(null) },
                    resourceLabel = when (field.type) {
                        FormFieldType.IMAGE -> "Imagem"
                        FormFieldType.DOCUMENT -> "Documento"
                        else -> "Anexo"
                    },
                    enabled = enabled
                )
                if (errorMessage != null) LumiereInlineMessage(errorMessage, isError = true)
            }

            FormFieldType.LOCATION,
            FormFieldType.CONTACT,
            FormFieldType.RELATION,
            FormFieldType.REFERENCE,
            FormFieldType.PERSONAL_DOCUMENT -> {
                LumiereReferenceField(
                    label = field.label,
                    reference = value as? FormValue.Reference,
                    referenceLabel = when (field.type) {
                        FormFieldType.LOCATION -> "Localização"
                        FormFieldType.CONTACT -> "Contacto"
                        FormFieldType.RELATION -> "Relação"
                        FormFieldType.PERSONAL_DOCUMENT -> "Documento pessoal"
                        else -> "Referência"
                    },
                    onSelect = if (enabled) onSelectReference?.let { callback ->
                        { callback(field.type) }
                    } else null,
                    onClear = { if (enabled) onValueChange(null) },
                    enabled = enabled
                )
                if (errorMessage != null) LumiereInlineMessage(errorMessage, isError = true)
            }

            FormFieldType.SEARCH -> {
                LumiereSearchField(
                    stateKey = field.fieldId,
                    label = field.label,
                    selectedReference = value as? FormValue.Reference,
                    results = searchResults,
                    onSearch = if (enabled) onSearch else null,
                    onSelect = { onValueChange(it) },
                    onClearSelection = { if (enabled) onValueChange(null) },
                    enabled = enabled
                )
            }

            FormFieldType.CREDENTIAL,
            FormFieldType.PRIVATE_INFORMATION,
            FormFieldType.CRITICAL_INFORMATION -> {
                LumiereAlertMessage(
                    title = field.label,
                    message = "Este tipo requer um componente ou fornecedor autorizado ainda não integrado."
                )
            }

            else -> {
                LumiereAlertMessage(
                    title = field.label,
                    message = "Este tipo de campo ainda não tem um componente visual ligado."
                )
            }
        }

        if (field.description != null &&
            field.type !in setOf(
                FormFieldType.SHORT_TEXT,
                FormFieldType.LONG_TEXT,
                FormFieldType.FORMATTED_TEXT,
                FormFieldType.SEARCH,
                FormFieldType.NOTE,
                FormFieldType.INTEGER,
                FormFieldType.DECIMAL,
                FormFieldType.CURRENCY,
                FormFieldType.PERCENTAGE,
                FormFieldType.QUANTITY
            )
        ) {
            Text(
                text = field.description,
                style = MaterialTheme.typography.bodySmall,
                color = LumiereColors.MutedIvory
            )
        }
        if (errorMessage != null && field.type !in setOf(
                FormFieldType.SINGLE_SELECTION,
                FormFieldType.EXCLUSIVE_OPTIONS,
                FormFieldType.PRIORITY,
                FormFieldType.STATE,
                FormFieldType.CATEGORY,
                FormFieldType.ORDER,
                FormFieldType.MULTI_SELECTION,
                FormFieldType.SEARCHABLE_LIST,
                FormFieldType.TAGS,
                FormFieldType.ATTACHMENT,
                FormFieldType.IMAGE,
                FormFieldType.DOCUMENT
            )
        ) {
            LumiereInlineMessage(errorMessage, isError = true)
        }
    }
}
