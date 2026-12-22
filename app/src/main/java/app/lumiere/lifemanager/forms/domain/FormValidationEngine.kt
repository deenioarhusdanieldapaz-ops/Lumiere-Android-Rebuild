package app.lumiere.lifemanager.forms.domain

import java.math.BigDecimal
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.util.Collections
import java.util.LinkedHashMap

private const val MAX_VALIDATION_VALUES = 256
private const val MAX_VALIDATION_TEXT_CODE_POINTS = 16_384
private const val MAX_VALIDATION_DECIMAL_LENGTH = 256
private const val MAX_PATTERN_INPUT_CODE_POINTS = 4_096
private const val MAX_VALIDATION_SELECTIONS = 128
private val VALIDATION_VALUE_ID = Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")

sealed interface FormValidationResult {
    data class Completed(val issues: List<FormSessionIssue>) : FormValidationResult
    data class Rejected(val reasons: List<String>) : FormValidationResult
}

/** Outcome of evaluating one declared relational rule without changing submitted values. */
enum class FormRelationalEvaluationState {
    VALID,
    INVALID,
    PENDING,
    NOT_APPLICABLE
}

data class FormRelationalEvaluation(
    val ruleId: String,
    val sourceFieldId: String,
    val targetFieldId: String,
    val state: FormRelationalEvaluationState,
    val issueCode: String? = null
)

sealed interface FormRelationalEvaluationResult {
    data class Completed(val rules: List<FormRelationalEvaluation>) : FormRelationalEvaluationResult
    data class Rejected(val reasons: List<String>) : FormRelationalEvaluationResult
}

/** Field state is independent from form-session and submission state. */
enum class FormFieldValidationState {
    NOT_VALIDATED,
    VALIDATING,
    VALID,
    INVALID,
    NOT_APPLICABLE,
    ACCESS_DENIED,
    UNAVAILABLE
}

/** Safe field diagnostics contain identifiers and codes only, never submitted values. */
data class FormFieldValidationResult(
    val fieldId: String,
    val state: FormFieldValidationState,
    val issues: List<FormSessionIssue> = emptyList()
)

/** Access is decided by the owning module; the pure validator only consumes its explicit result. */
enum class FormFieldAccessState {
    GRANTED,
    DENIED,
    UNAVAILABLE
}

/** Owner-supplied policy; the engine never guesses accepted formats or size limits. */
data class FormAttachmentPolicy(
    val allowedMimeTypes: Set<String>,
    val maxBytes: Long
)

/**
 * Metadata attested by the attachment-owning provider after it has checked ownership
 * and content integrity. No bytes, filesystem paths, or sensitive file contents enter validation.
 */
data class FormAttachmentEvidence(
    val providerId: String,
    val referenceId: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val ownerVerified: Boolean,
    val integrityVerified: Boolean
)

sealed interface FormIndividualValidationResult {
    data class Completed(val fields: List<FormFieldValidationResult>) : FormIndividualValidationResult
    data class Rejected(val reasons: List<String>) : FormIndividualValidationResult
}

sealed interface FormValidationSessionResult {
    data class Completed(val session: FormSessionSnapshot, val issues: List<FormSessionIssue>) :
        FormValidationSessionResult
    data class Rejected(val reasons: List<String>) : FormValidationSessionResult
}

/** Pure validator: no persistence, authorization, action execution, or submitted values in errors. */
object FormValidationEngine {
    private val successfulValidationReceipt = Any()

    internal fun isTrustedValidationReceipt(receipt: Any?): Boolean =
        receipt === successfulValidationReceipt

    fun validate(
        input: FormDefinition,
        values: Map<String, FormValue?>,
        sectionId: String? = null
    ): FormValidationResult = validateInternal(input, values, sectionId, includeRelationalRules = true)

    /**
     * Evaluates every relational rule explicitly. Missing operands remain PENDING rather than
     * being silently treated as successful; hidden fields are NOT_APPLICABLE. This diagnostic
     * API does not submit, persist, authorize, or mutate any field value.
     */
    fun evaluateRelationalRules(
        input: FormDefinition,
        values: Map<String, FormValue?>
    ): FormRelationalEvaluationResult {
        val checked = FormDefinitionValidator.validateAndSnapshot(input)
        if (checked is FormDefinitionValidation.Invalid) {
            return FormRelationalEvaluationResult.Rejected(checked.reasons)
        }
        val definition = (checked as FormDefinitionValidation.Valid).snapshot
        if (values.size > MAX_VALIDATION_VALUES) {
            return FormRelationalEvaluationResult.Rejected(listOf("TOO_MANY_VALIDATION_VALUES"))
        }
        val fields = definition.fields.associateBy { it.fieldId }
        if (values.keys.any { it !in fields }) {
            return FormRelationalEvaluationResult.Rejected(listOf("UNKNOWN_VALUE_FIELD_ID"))
        }
        val visible = definition.visibleFieldIds(values)
        val individual = validateIndividual(definition, values)
        if (individual is FormIndividualValidationResult.Rejected) {
            return FormRelationalEvaluationResult.Rejected(individual.reasons)
        }
        val individualStates = (individual as FormIndividualValidationResult.Completed)
            .fields.associate { it.fieldId to it.state }
        val evaluations = definition.relationalRules.map { rule ->
            val source = values[rule.sourceFieldId]
            val target = values[rule.targetFieldId]
            val aggregateOperands = listOf(rule.sourceFieldId) + rule.additionalSourceFieldIds
            val aggregate = rule.operator == FormRelationalOperator.SUM_EQUALS_TARGET
            val conditional = rule.operator in setOf(
                FormRelationalOperator.REQUIRED_IF_SET,
                FormRelationalOperator.REQUIRED_IF_EQUALS,
                FormRelationalOperator.REQUIRED_IF_NOT_EQUALS
            )
            val sourceInvalid = aggregateOperands.any { individualStates[it] != FormFieldValidationState.VALID }
            val targetInvalid = individualStates[rule.targetFieldId] != FormFieldValidationState.VALID &&
                !(conditional && empty(target))
            val stateAndCode = when {
                aggregateOperands.any { it !in visible } || rule.targetFieldId !in visible ->
                    FormRelationalEvaluationState.NOT_APPLICABLE to null
                sourceInvalid || targetInvalid ->
                    FormRelationalEvaluationState.PENDING to null
                aggregate && (sourceInvalid || targetInvalid) ->
                    FormRelationalEvaluationState.PENDING to null
                aggregate && (aggregateOperands.any { empty(values[it]) } || empty(target)) ->
                    FormRelationalEvaluationState.PENDING to null
                aggregate -> {
                    val total = aggregateOperands.mapNotNull { number(values[it]!!) }
                        .fold(BigDecimal.ZERO, BigDecimal::add)
                    val expected = number(target!!)
                    if (expected != null && total.compareTo(expected) == 0)
                        FormRelationalEvaluationState.VALID to null
                    else FormRelationalEvaluationState.INVALID to rule.code
                }
                rule.operator in setOf(
                    FormRelationalOperator.REQUIRED_IF_SET,
                    FormRelationalOperator.REQUIRED_IF_EQUALS,
                    FormRelationalOperator.REQUIRED_IF_NOT_EQUALS
                ) -> {
                    val condition = when (rule.operator) {
                        FormRelationalOperator.REQUIRED_IF_SET -> !empty(source)
                        FormRelationalOperator.REQUIRED_IF_EQUALS ->
                            !empty(source) && equalValues(source, rule.expectedValue)
                        FormRelationalOperator.REQUIRED_IF_NOT_EQUALS ->
                            !empty(source) && !equalValues(source, rule.expectedValue)
                        else -> false
                    }
                    when {
                        !condition -> FormRelationalEvaluationState.VALID to null
                        empty(target) -> FormRelationalEvaluationState.INVALID to rule.code
                        else -> FormRelationalEvaluationState.VALID to null
                    }
                }
                empty(source) || empty(target) ->
                    FormRelationalEvaluationState.PENDING to null
                relationalMatch(source!!, target!!, rule.operator) ->
                    FormRelationalEvaluationState.VALID to null
                else -> FormRelationalEvaluationState.INVALID to rule.code
            }
            FormRelationalEvaluation(
                ruleId = rule.ruleId,
                sourceFieldId = rule.sourceFieldId,
                targetFieldId = rule.targetFieldId,
                state = stateAndCode.first,
                issueCode = stateAndCode.second
            )
        }
        return FormRelationalEvaluationResult.Completed(
            Collections.unmodifiableList(ArrayList(evaluations))
        )
    }

    private fun validateInternal(
        input: FormDefinition,
        values: Map<String, FormValue?>,
        sectionId: String?,
        includeRelationalRules: Boolean,
        excludedFieldIds: Set<String> = emptySet()
    ): FormValidationResult {
        val checked = FormDefinitionValidator.validateAndSnapshot(input)
        if (checked is FormDefinitionValidation.Invalid) return FormValidationResult.Rejected(checked.reasons)
        val definition = (checked as FormDefinitionValidation.Valid).snapshot
        if (sectionId != null && definition.sections.none { it.sectionId == sectionId }) {
            return FormValidationResult.Rejected(listOf("UNKNOWN_VALIDATION_SECTION"))
        }
        // Reject oversized caller-owned maps before allocating a defensive copy.
        if (values.size > MAX_VALIDATION_VALUES) {
            return FormValidationResult.Rejected(listOf("TOO_MANY_VALIDATION_VALUES"))
        }
        val suppliedValues = java.util.LinkedHashMap(values)
        val fields = definition.fields.associateBy { it.fieldId }
        val orderedSections = definition.sections.sortedBy { it.position }
        val sectionIndexes = orderedSections.mapIndexed { index, section -> section.sectionId to index }.toMap()
        if (suppliedValues.keys.any { it !in fields }) {
            return FormValidationResult.Rejected(listOf("UNKNOWN_VALUE_FIELD_ID"))
        }
        val visibleFieldIds = definition.visibleFieldIds(suppliedValues)
        val issues = linkedSetOf<FormSessionIssue>()
        val invalidValueFields = mutableSetOf<String>()
        suppliedValues.forEach { (id, value) ->
            if (id !in visibleFieldIds || id in excludedFieldIds) return@forEach
            val field = fields.getValue(id)
            if (!bounded(value)) {
                issues += FormSessionIssue(id, "VALUE_OUT_OF_BOUNDS")
                invalidValueFields += id
            } else if (value != null && !FormFieldValueCompatibility.accepts(field.type, value)) {
                issues += FormSessionIssue(id, individualValueIssueCode(field.type, value))
                invalidValueFields += id
            } else if (value is FormValue.Integer && field.type == FormFieldType.ORDER && value.value < 0) {
                issues += FormSessionIssue(id, "ORDER_MUST_BE_NON_NEGATIVE")
                invalidValueFields += id
            } else if (value is FormValue.Decimal && field.type == FormFieldType.PERCENTAGE &&
                (BigDecimal(value.exactValue) < BigDecimal.ZERO ||
                    BigDecimal(value.exactValue) > BigDecimal("100"))
            ) {
                issues += FormSessionIssue(id, "PERCENTAGE_OUT_OF_RANGE")
                invalidValueFields += id
            } else if (value is FormValue.Decimal && decimalScaleExceeded(field, value)) {
                issues += FormSessionIssue(id, "DECIMAL_SCALE_EXCEEDED")
                invalidValueFields += id
            } else if (value is FormValue.Selection &&
                (value.selectedIds.distinct().size != value.selectedIds.size ||
                    value.selectedIds.any { selected -> field.formatting.options.none { it.optionId == selected } })
            ) {
                issues += FormSessionIssue(id, "INVALID_SELECTION")
                invalidValueFields += id
            } else if (value is FormValue.Selection &&
                field.type in setOf(FormFieldType.SINGLE_SELECTION, FormFieldType.EXCLUSIVE_OPTIONS) &&
                value.selectedIds.size > 1
            ) {
                issues += FormSessionIssue(id, "INVALID_SELECTION")
                invalidValueFields += id
            }
        }
        val current = definition.fields.associate { field ->
            val value = suppliedValues[field.fieldId]
            field.fieldId to if (value is FormValue.Selection &&
                value.selectedIds.size <= MAX_VALIDATION_SELECTIONS
            ) value.copy(selectedIds = Collections.unmodifiableList(ArrayList(value.selectedIds)))
            else value
        }
        definition.fields.forEach { field ->
            if (sectionId != null && field.sectionId != sectionId) return@forEach
            if (field.fieldId !in visibleFieldIds || field.fieldId in excludedFieldIds) return@forEach
            val value = current[field.fieldId]
            if (field.fieldId in invalidValueFields) return@forEach
            if (field.required && empty(value)) issues += FormSessionIssue(field.fieldId, "REQUIRED")
            (field.validationRules + definition.validationRules.filter {
                it.targetFieldId == field.fieldId
            }).forEach { rule ->
                fieldRuleIssue(rule, value)?.let { issues += FormSessionIssue(field.fieldId, it) }
            }
        }

        if (includeRelationalRules) definition.relationalRules.forEach { rule ->
            if (sectionId != null) {
                val sourceIndex = sectionIndexes[fields.getValue(rule.sourceFieldId).sectionId] ?: return@forEach
                val targetIndex = sectionIndexes[fields.getValue(rule.targetFieldId).sectionId] ?: return@forEach
                if (maxOf(sourceIndex, targetIndex) != sectionIndexes[sectionId]) return@forEach
            }
            val aggregateOperands = listOf(rule.sourceFieldId) + rule.additionalSourceFieldIds
            if (aggregateOperands.any { it !in visibleFieldIds || it in invalidValueFields } ||
                rule.targetFieldId !in visibleFieldIds || rule.targetFieldId in invalidValueFields
            ) return@forEach
            val source = current[rule.sourceFieldId]
            val target = current[rule.targetFieldId]
            when (rule.operator) {
                FormRelationalOperator.SUM_EQUALS_TARGET -> {
                    val operands = aggregateOperands.map { current[it] }
                    if (operands.none(::empty) && !empty(target)) {
                        val total = operands.mapNotNull { number(it!!) }
                            .fold(BigDecimal.ZERO, BigDecimal::add)
                        val expected = number(target!!)
                        if (expected == null || total.compareTo(expected) != 0) {
                            issues += FormSessionIssue(rule.targetFieldId, rule.code)
                        }
                    }
                }
                FormRelationalOperator.REQUIRED_IF_SET,
                FormRelationalOperator.REQUIRED_IF_EQUALS,
                FormRelationalOperator.REQUIRED_IF_NOT_EQUALS -> {
                    val condition = when (rule.operator) {
                        FormRelationalOperator.REQUIRED_IF_SET -> !empty(source)
                        FormRelationalOperator.REQUIRED_IF_EQUALS ->
                            !empty(source) && equalValues(source, rule.expectedValue)
                        FormRelationalOperator.REQUIRED_IF_NOT_EQUALS ->
                            !empty(source) && !equalValues(source, rule.expectedValue)
                        else -> false
                    }
                    if (condition && empty(target)) issues += FormSessionIssue(rule.targetFieldId, rule.code)
                }
                else -> if (!empty(source) && !empty(target) &&
                    !relationalMatch(source!!, target!!, rule.operator)
                ) issues += FormSessionIssue(rule.targetFieldId, rule.code)
            }
        }
        return FormValidationResult.Completed(Collections.unmodifiableList(issues.toList()))
    }

    /**
     * Returns an explicit result for every field in scope. Authorization remains external:
     * this pure engine never grants access or converts a permission failure into VALID.
     */
    fun validateIndividual(
        input: FormDefinition,
        values: Map<String, FormValue?>,
        sectionId: String? = null,
        accessStates: Map<String, FormFieldAccessState> = emptyMap(),
        attachmentPolicies: Map<String, FormAttachmentPolicy> = emptyMap(),
        attachmentEvidence: Map<String, FormAttachmentEvidence> = emptyMap()
    ): FormIndividualValidationResult {
        val checked = FormDefinitionValidator.validateAndSnapshot(input)
        if (checked is FormDefinitionValidation.Invalid) {
            return FormIndividualValidationResult.Rejected(checked.reasons)
        }
        val definition = (checked as FormDefinitionValidation.Valid).snapshot
        if (sectionId != null && definition.sections.none { it.sectionId == sectionId }) {
            return FormIndividualValidationResult.Rejected(listOf("UNKNOWN_VALIDATION_SECTION"))
        }
        if (accessStates.keys.any { id -> definition.fields.none { it.fieldId == id } }) {
            return FormIndividualValidationResult.Rejected(listOf("UNKNOWN_ACCESS_FIELD_ID"))
        }
        val effectiveAccessStates = LinkedHashMap(accessStates)
        definition.fields.forEach { field ->
            if (field.classification in setOf(FormPrivacyLevel.L2, FormPrivacyLevel.L3) &&
                field.fieldId !in effectiveAccessStates
            ) {
                effectiveAccessStates[field.fieldId] = FormFieldAccessState.UNAVAILABLE
            }
        }
        if (attachmentPolicies.keys.any { id ->
                definition.fields.none { it.fieldId == id && it.type in ATTACHMENT_FIELD_TYPES }
            } || attachmentEvidence.keys.any { id ->
                definition.fields.none { it.fieldId == id && it.type in ATTACHMENT_FIELD_TYPES }
            }
        ) return FormIndividualValidationResult.Rejected(listOf("UNKNOWN_ATTACHMENT_FIELD_ID"))
        if (attachmentPolicies.values.any { policy ->
                policy.maxBytes <= 0 || policy.allowedMimeTypes.isEmpty() ||
                    policy.allowedMimeTypes.any { !FORM_MIME_TYPE.matches(it) }
            }
        ) return FormIndividualValidationResult.Rejected(listOf("INVALID_ATTACHMENT_POLICY"))
        if (values.size > MAX_VALIDATION_VALUES) {
            return FormIndividualValidationResult.Rejected(listOf("TOO_MANY_VALIDATION_VALUES"))
        }
        // Access is resolved by the owning module. Denied/unavailable fields are excluded
        // from value parsing and field rules, not merely hidden after diagnostics are produced.
        val excludedFieldIds = effectiveAccessStates
            .filterValues { it != FormFieldAccessState.GRANTED }
            .keys
        // Do not let inaccessible values influence visibility, parsing, or validation.
        val validationValues = values.filterKeys { it !in excludedFieldIds }
        val validation = validateInternal(
            definition,
            validationValues,
            sectionId,
            includeRelationalRules = false,
            excludedFieldIds = excludedFieldIds
        )
        return when (validation) {
            is FormValidationResult.Rejected ->
                FormIndividualValidationResult.Rejected(validation.reasons)
            is FormValidationResult.Completed -> {
                val visible = definition.visibleFieldIds(validationValues)
                val issuesByField = validation.issues.filter { it.fieldId != null }.groupBy { it.fieldId!! }
                val results = definition.fields.asSequence()
                    .filter { sectionId == null || it.sectionId == sectionId }
                    .map { field ->
                        val externallyUnavailable = effectiveAccessStates[field.fieldId] == FormFieldAccessState.DENIED ||
                            effectiveAccessStates[field.fieldId] == FormFieldAccessState.UNAVAILABLE
                        val attachmentIssue = if (externallyUnavailable || field.fieldId !in visible) {
                            null
                        } else attachmentIssue(
                            field,
                            validationValues[field.fieldId],
                            attachmentPolicies[field.fieldId],
                            attachmentEvidence[field.fieldId]
                        )
                        val fieldIssues = when {
                            externallyUnavailable -> emptyList()
                            attachmentIssue != null -> issuesByField[field.fieldId].orEmpty() +
                                FormSessionIssue(field.fieldId, attachmentIssue)
                            else -> issuesByField[field.fieldId].orEmpty()
                        }
                        val state = when {
                            field.fieldId !in visible ->
                                FormFieldValidationState.NOT_APPLICABLE
                            effectiveAccessStates[field.fieldId] == FormFieldAccessState.DENIED ->
                                FormFieldValidationState.ACCESS_DENIED
                            effectiveAccessStates[field.fieldId] == FormFieldAccessState.UNAVAILABLE ->
                                FormFieldValidationState.UNAVAILABLE
                            attachmentIssue == "ATTACHMENT_VALIDATION_UNAVAILABLE" ->
                                FormFieldValidationState.UNAVAILABLE
                            fieldIssues.any { it.code == "VALIDATION_UNAVAILABLE" } ->
                                FormFieldValidationState.UNAVAILABLE
                            fieldIssues.isNotEmpty() && effectiveAccessStates[field.fieldId] != FormFieldAccessState.DENIED ->
                                FormFieldValidationState.INVALID
                            else -> FormFieldValidationState.VALID
                        }
                        FormFieldValidationResult(
                            fieldId = field.fieldId,
                            state = state,
                            issues = Collections.unmodifiableList(ArrayList(fieldIssues))
                        )
                    }.toList()
                FormIndividualValidationResult.Completed(
                    Collections.unmodifiableList(ArrayList(results))
                )
            }
        }
    }

    private fun attachmentIssue(
        field: FormFieldDefinition,
        value: FormValue?,
        policy: FormAttachmentPolicy?,
        evidence: FormAttachmentEvidence?
    ): String? {
        if (field.type !in ATTACHMENT_FIELD_TYPES || value == null) return null
        val reference = value as? FormValue.Reference ?: return null
        if (policy == null || evidence == null) return "ATTACHMENT_VALIDATION_UNAVAILABLE"
        if (evidence.providerId != reference.providerId ||
            evidence.referenceId != reference.referenceId
        ) return "ATTACHMENT_REFERENCE_MISMATCH"
        if (!evidence.ownerVerified) return "ATTACHMENT_OWNER_UNVERIFIED"
        if (!evidence.integrityVerified || !FORM_SHA256.matches(evidence.sha256)) {
            return "ATTACHMENT_INTEGRITY_UNVERIFIED"
        }
        if (evidence.mimeType !in policy.allowedMimeTypes) return "ATTACHMENT_MIME_NOT_ALLOWED"
        if (evidence.sizeBytes <= 0 || evidence.sizeBytes > policy.maxBytes) {
            return "ATTACHMENT_SIZE_OUT_OF_RANGE"
        }
        return null
    }

    private val ATTACHMENT_FIELD_TYPES = setOf(
        FormFieldType.ATTACHMENT,
        FormFieldType.IMAGE,
        FormFieldType.DOCUMENT,
        FormFieldType.PERSONAL_DOCUMENT
    )
    private val FORM_MIME_TYPE = Regex("[A-Za-z0-9!#&^_.+-]{1,64}/[A-Za-z0-9!#&^_.+-]{1,64}")
    private val FORM_SHA256 = Regex("[A-Fa-f0-9]{64}")

    /** Runs validation through the existing reducer and its official session states. */
    fun validateSession(
        definition: FormDefinition,
        session: FormSessionSnapshot,
        accessStates: Map<String, FormFieldAccessState> = emptyMap(),
        attachmentPolicies: Map<String, FormAttachmentPolicy> = emptyMap(),
        attachmentEvidence: Map<String, FormAttachmentEvidence> = emptyMap()
    ): FormValidationSessionResult {
        if (session.formId != definition.formId || session.moduleId != definition.moduleId ||
            session.schemaVersion != definition.schemaVersion
        ) return FormValidationSessionResult.Rejected(listOf("FORM_SESSION_DEFINITION_MISMATCH"))
        val checked = FormDefinitionValidator.validateAndSnapshot(definition)
        if (checked is FormDefinitionValidation.Invalid) {
            return FormValidationSessionResult.Rejected(checked.reasons)
        }
        val safeDefinition = (checked as FormDefinitionValidation.Valid).snapshot
        val selectedMode = FormModeSelector.select(safeDefinition)
        if (selectedMode !is FormModeSelection.Selected || selectedMode.mode != session.mode) {
            return FormValidationSessionResult.Rejected(listOf("FORM_SESSION_MODE_MISMATCH"))
        }
        if (session.values.keys != safeDefinition.fields.map { it.fieldId }.toSet()) {
            return FormValidationSessionResult.Rejected(listOf("FORM_SESSION_FIELDS_MISMATCH"))
        }
        val started = FormSessionStateMachine.transition(session, FormSessionEvent.ValidationStarted)
        if (started is FormSessionTransition.Rejected) {
            return FormValidationSessionResult.Rejected(listOf(started.reason))
        }
        val validating = (started as FormSessionTransition.Accepted).session
        val isMultiStep = validating.mode == FormMode.MULTI_STEP
        val orderedSections = safeDefinition.sections.sortedBy { it.position }
        val activeSectionId = if (isMultiStep) {
            orderedSections.getOrNull(validating.currentSectionIndex)?.sectionId
        } else null
        if (isMultiStep && activeSectionId == null) {
            return FormValidationSessionResult.Rejected(listOf("UNKNOWN_VALIDATION_SECTION"))
        }
        val isFinalStep = !isMultiStep || validating.currentSectionIndex == orderedSections.lastIndex
        val individual = validateIndividual(
            safeDefinition,
            validating.values,
            sectionId = activeSectionId,
            accessStates = accessStates,
            attachmentPolicies = attachmentPolicies,
            attachmentEvidence = attachmentEvidence
        )
        if (individual is FormIndividualValidationResult.Rejected) {
            return FormValidationSessionResult.Rejected(individual.reasons)
        }
        val fieldResults = (individual as FormIndividualValidationResult.Completed).fields
        val inaccessibleIds = safeDefinition.fields.filter { field ->
            val explicit = accessStates[field.fieldId]
            explicit == FormFieldAccessState.DENIED ||
                explicit == FormFieldAccessState.UNAVAILABLE ||
                (explicit == null && field.classification in
                    setOf(FormPrivacyLevel.L2, FormPrivacyLevel.L3))
        }.map { it.fieldId }.toSet()
        val validationValues = validating.values.filterKeys { it !in inaccessibleIds }
        val validation = validateInternal(
            safeDefinition,
            validationValues,
            activeSectionId,
            includeRelationalRules = true,
            excludedFieldIds = inaccessibleIds
        )
        return when (validation) {
            is FormValidationResult.Rejected ->
                FormValidationSessionResult.Rejected(validation.reasons)
            is FormValidationResult.Completed -> {
                val accessAndFieldIssues = fieldResults.flatMap { field ->
                    when (field.state) {
                        FormFieldValidationState.ACCESS_DENIED ->
                            listOf(FormSessionIssue(field.fieldId, "FIELD_ACCESS_DENIED"))
                        FormFieldValidationState.UNAVAILABLE ->
                            listOf(FormSessionIssue(
                                field.fieldId,
                                field.issues.firstOrNull()?.code ?: "FIELD_ACCESS_UNAVAILABLE"
                            ))
                        else -> field.issues
                    }
                }
                val combinedIssues = (validation.issues + accessAndFieldIssues)
                    .distinctBy { it.fieldId to it.code }
                val finished = FormSessionStateMachine.transition(
                    validating,
                    FormSessionEvent.ValidationFinished(
                        issues = combinedIssues,
                        validatedSectionIndex = if (isMultiStep) validating.currentSectionIndex else null,
                        isFinalStep = isFinalStep,
                        validationReceipt = if (combinedIssues.isEmpty()) successfulValidationReceipt else null
                    )
                )
                when (finished) {
                    is FormSessionTransition.Accepted ->
                        FormValidationSessionResult.Completed(finished.session, combinedIssues)
                    is FormSessionTransition.Rejected ->
                        FormValidationSessionResult.Rejected(listOf(finished.reason))
                }
            }
        }
    }

    private fun individualValueIssueCode(type: FormFieldType, value: FormValue): String =
        when (type) {
            FormFieldType.INTEGER, FormFieldType.ORDER,
            FormFieldType.DECIMAL, FormFieldType.CURRENCY, FormFieldType.FINANCIAL,
            FormFieldType.PERCENTAGE, FormFieldType.QUANTITY ->
                if (value is FormValue.Text) "INVALID_FORMAT" else "VALUE_TYPE_MISMATCH"
            FormFieldType.DATE ->
                if (value is FormValue.Text || value is FormValue.DateValue) "INVALID_DATE"
                else "VALUE_TYPE_MISMATCH"
            FormFieldType.TIME ->
                if (value is FormValue.Text || value is FormValue.TimeValue) "INVALID_TIME"
                else "VALUE_TYPE_MISMATCH"
            FormFieldType.DATE_TIME ->
                if (value is FormValue.Text || value is FormValue.DateTimeValue) "INVALID_DATE_TIME"
                else "VALUE_TYPE_MISMATCH"
            FormFieldType.DATE_TIME_INTERVAL ->
                if (value is FormValue.Text || value is FormValue.DateTimeIntervalValue) "INVALID_INTERVAL"
                else "VALUE_TYPE_MISMATCH"
            FormFieldType.DURATION ->
                if (value is FormValue.Text || value is FormValue.DurationValue) "INVALID_DURATION"
                else "VALUE_TYPE_MISMATCH"
            FormFieldType.FREQUENCY ->
                if (value is FormValue.Text || value is FormValue.FrequencyValue) "INVALID_FREQUENCY"
                else "VALUE_TYPE_MISMATCH"
            else -> "VALUE_TYPE_MISMATCH"
        }

    private fun decimalScaleExceeded(field: FormFieldDefinition, value: FormValue.Decimal): Boolean {
        val declaredScale = field.semantics.decimalScale
        val scaleLimit = declaredScale ?: when (field.type) {
            FormFieldType.CURRENCY, FormFieldType.FINANCIAL -> {
                val code = field.semantics.currencyCode ?: return false
                runCatching { java.util.Currency.getInstance(code).defaultFractionDigits }
                    .getOrNull()?.takeIf { it >= 0 }
            }
            else -> null
        }
        return scaleLimit != null && BigDecimal(value.exactValue).scale().coerceAtLeast(0) > scaleLimit
    }

    private fun fieldRuleIssue(rule: FormValidationRule, value: FormValue?): String? {
        if (empty(value)) return null
        val parameter = rule.parameters["value"] ?: return "INVALID_VALIDATION_RULE"
        return when (rule.code) {
            FormValidationCode.MIN_LENGTH, FormValidationCode.MAX_LENGTH -> {
                val limit = parameter.toIntOrNull() ?: return "INVALID_VALIDATION_RULE"
                text(value)?.let {
                    val length = it.codePointCount(0, it.length)
                    if (rule.code == FormValidationCode.MIN_LENGTH && length < limit) "MIN_LENGTH"
                    else if (rule.code == FormValidationCode.MAX_LENGTH && length > limit) "MAX_LENGTH"
                    else null
                }
            }
            FormValidationCode.PATTERN -> text(value)?.let {
                if (it.codePointCount(0, it.length) > MAX_PATTERN_INPUT_CODE_POINTS) {
                    "VALUE_OUT_OF_BOUNDS"
                } else if (!isSafeFormValidationPattern(parameter)) {
                    "INVALID_VALIDATION_RULE"
                } else {
                    runCatching { Regex(parameter).matches(it) }.fold(
                        onSuccess = { matches -> if (matches) null else "PATTERN" },
                        onFailure = { "VALIDATION_UNAVAILABLE" }
                    )
                }
            }
            FormValidationCode.MIN_VALUE, FormValidationCode.MAX_VALUE -> {
                if (value == null) return null
                val number = number(value) ?: return null
                val bound = runCatching { BigDecimal(parameter) }.getOrNull()
                    ?: return "INVALID_VALIDATION_RULE"
                if (rule.code == FormValidationCode.MIN_VALUE && number < bound) "MIN_VALUE"
                else if (rule.code == FormValidationCode.MAX_VALUE && number > bound) "MAX_VALUE"
                else null
            }
            FormValidationCode.MIN_SELECTIONS, FormValidationCode.MAX_SELECTIONS -> {
                val count = (value as? FormValue.Selection)?.selectedIds?.size ?: return null
                val limit = parameter.toIntOrNull() ?: return "INVALID_VALIDATION_RULE"
                if (rule.code == FormValidationCode.MIN_SELECTIONS && count < limit) "MIN_SELECTIONS"
                else if (rule.code == FormValidationCode.MAX_SELECTIONS && count > limit) "MAX_SELECTIONS"
                else null
            }
            FormValidationCode.DATE_NOT_BEFORE, FormValidationCode.DATE_NOT_AFTER -> {
                val date = (value as? FormValue.DateValue)?.isoDate?.let {
                    runCatching { LocalDate.parse(it) }.getOrNull()
                } ?: return "INVALID_VALIDATION_RULE"
                val bound = runCatching { LocalDate.parse(parameter) }.getOrNull()
                    ?: return "INVALID_VALIDATION_RULE"
                if (rule.code == FormValidationCode.DATE_NOT_BEFORE && date.isBefore(bound)) "DATE_NOT_BEFORE"
                else if (rule.code == FormValidationCode.DATE_NOT_AFTER && date.isAfter(bound)) "DATE_NOT_AFTER"
                else null
            }
        }
    }

    private fun relationalMatch(left: FormValue, right: FormValue, operator: FormRelationalOperator): Boolean {
        if (operator == FormRelationalOperator.SUM_EQUALS_TARGET) return false
        if (operator == FormRelationalOperator.CONTAINS) return when {
            left is FormValue.Text && right is FormValue.Text -> left.value.contains(right.value)
            left is FormValue.Selection && right is FormValue.Text -> right.value in left.selectedIds
            else -> false
        }
        if (operator == FormRelationalOperator.EQUALS) return equalValues(left, right)
        if (operator == FormRelationalOperator.NOT_EQUALS) return !equalValues(left, right)
        val cmp = compare(left, right) ?: return false
        return when (operator) {
            FormRelationalOperator.LESS_THAN -> cmp < 0
            FormRelationalOperator.LESS_THAN_OR_EQUAL -> cmp <= 0
            FormRelationalOperator.GREATER_THAN -> cmp > 0
            FormRelationalOperator.GREATER_THAN_OR_EQUAL -> cmp >= 0
            else -> false
        }
    }

    private fun equalValues(left: FormValue?, right: FormValue?): Boolean {
        if (left == null || right == null) return left == right
        val a = number(left)
        val b = number(right)
        return when {
            a != null && b != null -> a.compareTo(b) == 0
            left is FormValue.DateTimeValue && right is FormValue.DateTimeValue ->
                runCatching {
                    OffsetDateTime.parse(left.isoDateTime).toInstant() ==
                        OffsetDateTime.parse(right.isoDateTime).toInstant()
                }.getOrDefault(false)
            else -> left == right
        }
    }

    private fun compare(left: FormValue, right: FormValue): Int? {
        val a = number(left)
        val b = number(right)
        if (a != null && b != null) return a.compareTo(b)
        return when {
            left is FormValue.Text && right is FormValue.Text -> left.value.compareTo(right.value)
            left is FormValue.DateValue && right is FormValue.DateValue ->
                LocalDate.parse(left.isoDate).compareTo(LocalDate.parse(right.isoDate))
            left is FormValue.TimeValue && right is FormValue.TimeValue ->
                LocalTime.parse(left.isoTime).compareTo(LocalTime.parse(right.isoTime))
            left is FormValue.DateTimeValue && right is FormValue.DateTimeValue ->
                OffsetDateTime.parse(left.isoDateTime).toInstant()
                    .compareTo(OffsetDateTime.parse(right.isoDateTime).toInstant())
            left is FormValue.DurationValue && right is FormValue.DurationValue ->
                Duration.ofSeconds(left.seconds, left.nanos.toLong())
                    .compareTo(Duration.ofSeconds(right.seconds, right.nanos.toLong()))
            else -> null
        }
    }

    private fun number(value: FormValue): BigDecimal? = when (value) {
        is FormValue.Integer -> BigDecimal.valueOf(value.value)
        is FormValue.Decimal -> BigDecimal(value.exactValue)
        else -> null
    }

    private fun visibilityMatches(
        value: FormValue?,
        operator: FormVisibilityOperator,
        expected: String?
    ): Boolean = when (operator) {
        FormVisibilityOperator.IS_SET -> !empty(value)
        FormVisibilityOperator.IS_NOT_SET -> empty(value)
        FormVisibilityOperator.EQUALS -> !empty(value) && asText(value) == expected
        FormVisibilityOperator.NOT_EQUALS -> !empty(value) && asText(value) != expected
        FormVisibilityOperator.CONTAINS -> when (value) {
            is FormValue.Text -> value.value.contains(expected.orEmpty())
            is FormValue.Selection -> expected in value.selectedIds
            else -> false
        }
    }

    private fun asText(value: FormValue?): String? = when (value) {
        is FormValue.Text -> value.value
        is FormValue.Integer -> value.value.toString()
        is FormValue.Decimal -> value.exactValue
        is FormValue.BooleanValue -> value.value.toString()
        is FormValue.DateValue -> value.isoDate
        is FormValue.TimeValue -> value.isoTime
        is FormValue.DateTimeValue -> value.isoDateTime
        is FormValue.Selection -> value.selectedIds.joinToString(",")
        is FormValue.Reference -> value.referenceId
        is FormValue.DateTimeIntervalValue -> "${value.start}/${value.end}"
        is FormValue.DurationValue -> "${value.seconds}:${value.nanos}"
        is FormValue.FrequencyValue -> "${value.intervalCount}:${value.unit.name}"
        else -> null
    }

    private fun text(value: FormValue?): String? = when (value) {
        is FormValue.Text -> value.value
        is FormValue.Reference -> value.referenceId
        else -> null
    }

    private fun empty(value: FormValue?): Boolean = when (value) {
        null -> true
        is FormValue.Text -> value.value.isBlank()
        is FormValue.Selection -> value.selectedIds.isEmpty()
        is FormValue.Reference -> value.referenceId.isBlank()
        else -> false
    }

    private fun bounded(value: FormValue?): Boolean = when (value) {
        null, is FormValue.Integer, is FormValue.BooleanValue -> true
        is FormValue.Text -> value.value.codePointCount(0, value.value.length) <= MAX_VALIDATION_TEXT_CODE_POINTS
        is FormValue.Decimal -> value.exactValue.length <= MAX_VALIDATION_DECIMAL_LENGTH &&
            runCatching { BigDecimal(value.exactValue) }.isSuccess
        is FormValue.DateValue -> value.isoDate.length <= 64 && runCatching { LocalDate.parse(value.isoDate) }.isSuccess
        is FormValue.TimeValue -> value.isoTime.length <= 64 && runCatching { LocalTime.parse(value.isoTime) }.isSuccess
        is FormValue.DateTimeValue -> value.isoDateTime.length <= 64 &&
            runCatching { OffsetDateTime.parse(value.isoDateTime) }.isSuccess
        is FormValue.DateTimeIntervalValue -> value.start.length <= 64 && value.end.length <= 64 &&
            runCatching { OffsetDateTime.parse(value.start).isBefore(OffsetDateTime.parse(value.end)) }.getOrDefault(false)
        is FormValue.DurationValue -> value.seconds >= 0 && value.nanos in 0..999_999_999
        is FormValue.FrequencyValue -> value.intervalCount > 0
        is FormValue.Selection -> value.selectedIds.size <= MAX_VALIDATION_SELECTIONS &&
            value.selectedIds.all(VALIDATION_VALUE_ID::matches)
        is FormValue.Reference -> value.referenceId.length <= 256
    }
}
