package app.lumiere.lifemanager.forms.domain

import java.math.BigDecimal
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.util.Collections

private const val MAX_VALIDATION_VALUES = 256
private const val MAX_VALIDATION_TEXT_CODE_POINTS = 16_384
private const val MAX_VALIDATION_DECIMAL_LENGTH = 256
private const val MAX_VALIDATION_SELECTIONS = 128
private val VALIDATION_VALUE_ID = Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")

sealed interface FormValidationResult {
    data class Completed(val issues: List<FormSessionIssue>) : FormValidationResult
    data class Rejected(val reasons: List<String>) : FormValidationResult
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
        val issues = linkedSetOf<FormSessionIssue>()
        val invalidValueFields = mutableSetOf<String>()
        suppliedValues.forEach { (id, value) ->
            val field = fields.getValue(id)
            if (!bounded(value)) {
                issues += FormSessionIssue(id, "VALUE_OUT_OF_BOUNDS")
                invalidValueFields += id
            } else if (value != null && !accepts(field.type, value)) {
                issues += FormSessionIssue(id, "VALUE_TYPE_MISMATCH")
                invalidValueFields += id
            } else if (value is FormValue.Selection &&
                field.type != FormFieldType.TAGS &&
                value.selectedIds.any { selected -> field.formatting.options.none { it.optionId == selected } }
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
        val visibility = mutableMapOf<String, Boolean>()

        fun isVisible(id: String): Boolean {
            visibility[id]?.let { return it }
            val field = fields[id] ?: return false
            val rule = field.visibility ?: run {
                visibility[id] = true
                return true
            }
            val result = isVisible(rule.dependsOnFieldId) &&
                visibilityMatches(current[rule.dependsOnFieldId], rule.operator, rule.expectedValue)
            visibility[id] = result
            return result
        }

        definition.fields.forEach { field ->
            if (sectionId != null && field.sectionId != sectionId) return@forEach
            if (!isVisible(field.fieldId)) return@forEach
            val value = current[field.fieldId]
            if (field.fieldId in invalidValueFields) return@forEach
            if (field.required && empty(value)) issues += FormSessionIssue(field.fieldId, "REQUIRED")
            (field.validationRules + definition.validationRules.filter {
                it.targetFieldId == field.fieldId
            }).forEach { rule ->
                fieldRuleIssue(rule, value)?.let { issues += FormSessionIssue(field.fieldId, it) }
            }
        }

        definition.relationalRules.forEach { rule ->
            if (sectionId != null) {
                val sourceIndex = sectionIndexes[fields.getValue(rule.sourceFieldId).sectionId] ?: return@forEach
                val targetIndex = sectionIndexes[fields.getValue(rule.targetFieldId).sectionId] ?: return@forEach
                if (maxOf(sourceIndex, targetIndex) != sectionIndexes[sectionId]) return@forEach
            }
            if (!isVisible(rule.sourceFieldId) || !isVisible(rule.targetFieldId) ||
                rule.sourceFieldId in invalidValueFields || rule.targetFieldId in invalidValueFields
            ) return@forEach
            val source = current[rule.sourceFieldId]
            val target = current[rule.targetFieldId]
            when (rule.operator) {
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

    /** Runs validation through the existing reducer and its official session states. */
    fun validateSession(
        definition: FormDefinition,
        session: FormSessionSnapshot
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
        return when (val result = validate(safeDefinition, validating.values, activeSectionId)) {
            is FormValidationResult.Rejected -> FormValidationSessionResult.Rejected(result.reasons)
            is FormValidationResult.Completed -> {
                val finished = FormSessionStateMachine.transition(
                    validating,
                    FormSessionEvent.ValidationFinished(
                        issues = result.issues,
                        validatedSectionIndex = if (isMultiStep) validating.currentSectionIndex else null,
                        isFinalStep = isFinalStep,
                        validationReceipt = if (result.issues.isEmpty()) successfulValidationReceipt else null
                    )
                )
                when (finished) {
                    is FormSessionTransition.Accepted ->
                        FormValidationSessionResult.Completed(finished.session, result.issues)
                    is FormSessionTransition.Rejected ->
                        FormValidationSessionResult.Rejected(listOf(finished.reason))
                }
            }
        }
    }

    private fun fieldRuleIssue(rule: FormValidationRule, value: FormValue?): String? {
        if (empty(value)) return null
        val parameter = rule.parameters["value"] ?: return "INVALID_VALIDATION_RULE"
        return when (rule.code) {
            FormValidationCode.MIN_LENGTH -> text(value)?.let {
                if (it.codePointCount(0, it.length) < parameter.toInt()) "MIN_LENGTH" else null
            }
            FormValidationCode.MAX_LENGTH -> text(value)?.let {
                if (it.codePointCount(0, it.length) > parameter.toInt()) "MAX_LENGTH" else null
            }
            FormValidationCode.PATTERN -> text(value)?.let {
                if (!Regex(parameter).matches(it)) "PATTERN" else null
            }
            FormValidationCode.MIN_VALUE, FormValidationCode.MAX_VALUE -> {
                val number = number(value ?: return null) ?: return null
                val bound = BigDecimal(parameter)
                if (rule.code == FormValidationCode.MIN_VALUE && number < bound) "MIN_VALUE"
                else if (rule.code == FormValidationCode.MAX_VALUE && number > bound) "MAX_VALUE"
                else null
            }
            FormValidationCode.MIN_SELECTIONS, FormValidationCode.MAX_SELECTIONS -> {
                val count = (value as? FormValue.Selection)?.selectedIds?.size ?: return null
                if (rule.code == FormValidationCode.MIN_SELECTIONS && count < parameter.toInt()) "MIN_SELECTIONS"
                else if (rule.code == FormValidationCode.MAX_SELECTIONS && count > parameter.toInt()) "MAX_SELECTIONS"
                else null
            }
            FormValidationCode.DATE_NOT_BEFORE, FormValidationCode.DATE_NOT_AFTER -> {
                val date = (value as? FormValue.DateValue)?.isoDate?.let(LocalDate::parse) ?: return null
                val bound = LocalDate.parse(parameter)
                if (rule.code == FormValidationCode.DATE_NOT_BEFORE && date.isBefore(bound)) "DATE_NOT_BEFORE"
                else if (rule.code == FormValidationCode.DATE_NOT_AFTER && date.isAfter(bound)) "DATE_NOT_AFTER"
                else null
            }
        }
    }

    private fun relationalMatch(left: FormValue, right: FormValue, operator: FormRelationalOperator): Boolean {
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
        return if (a != null && b != null) a.compareTo(b) == 0 else left == right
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
                OffsetDateTime.parse(left.isoDateTime).compareTo(OffsetDateTime.parse(right.isoDateTime))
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

    private fun accepts(type: FormFieldType, value: FormValue): Boolean = when (type) {
        FormFieldType.INTEGER, FormFieldType.ORDER -> value is FormValue.Integer
        FormFieldType.DECIMAL, FormFieldType.CURRENCY, FormFieldType.PERCENTAGE,
        FormFieldType.QUANTITY, FormFieldType.FINANCIAL -> value is FormValue.Decimal
        FormFieldType.TOGGLE, FormFieldType.CHECKBOX -> value is FormValue.BooleanValue
        FormFieldType.DATE -> value is FormValue.DateValue && runCatching { LocalDate.parse(value.isoDate) }.isSuccess
        FormFieldType.TIME -> value is FormValue.TimeValue && runCatching { LocalTime.parse(value.isoTime) }.isSuccess
        FormFieldType.DATE_TIME -> value is FormValue.DateTimeValue &&
            runCatching { OffsetDateTime.parse(value.isoDateTime) }.isSuccess
        FormFieldType.DATE_TIME_INTERVAL -> value is FormValue.DateTimeIntervalValue &&
            runCatching { OffsetDateTime.parse(value.start).isBefore(OffsetDateTime.parse(value.end)) }.getOrDefault(false)
        FormFieldType.DURATION -> value is FormValue.DurationValue &&
            value.seconds >= 0 && value.nanos in 0..999_999_999
        FormFieldType.FREQUENCY -> value is FormValue.FrequencyValue && value.intervalCount > 0
        FormFieldType.SINGLE_SELECTION, FormFieldType.MULTI_SELECTION, FormFieldType.SEARCHABLE_LIST,
        FormFieldType.EXCLUSIVE_OPTIONS, FormFieldType.PRIORITY, FormFieldType.STATE,
        FormFieldType.CATEGORY, FormFieldType.TAGS -> value is FormValue.Selection
        FormFieldType.ATTACHMENT, FormFieldType.IMAGE, FormFieldType.DOCUMENT, FormFieldType.LOCATION,
        FormFieldType.CONTACT, FormFieldType.RELATION, FormFieldType.REFERENCE -> value is FormValue.Reference
        else -> value is FormValue.Text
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
            value.selectedIds.all(VALIDATION_VALUE_ID::matches) && value.selectedIds.distinct().size == value.selectedIds.size
        is FormValue.Reference -> VALIDATION_VALUE_ID.matches(value.providerId) &&
            VALIDATION_VALUE_ID.matches(value.referenceType) && value.referenceId.isNotBlank() &&
            value.referenceId.length <= 256
    }
}
