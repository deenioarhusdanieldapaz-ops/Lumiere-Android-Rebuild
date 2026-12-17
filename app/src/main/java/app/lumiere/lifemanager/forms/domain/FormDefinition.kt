package app.lumiere.lifemanager.forms.domain

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.util.Collections
import java.util.LinkedHashMap

private val FORM_STABLE_ID = Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")
private val FORM_SESSION_CODE_FORMS = Regex("[A-Z][A-Z0-9_]{0,63}")
private const val CURRENT_FORM_SCHEMA_VERSION = 1
private const val MAX_FORM_TITLE_LENGTH = 160
private const val MAX_FIELD_LABEL_LENGTH = 160
private const val MAX_DESCRIPTION_LENGTH = 512
private const val MAX_SECTIONS = 64
private const val MAX_FIELDS = 256
private const val MAX_RULES = 512
private const val MAX_OPTIONS = 128
private const val MAX_INITIAL_TEXT_LENGTH = 16_384
private const val MAX_DECIMAL_LENGTH = 256

enum class FormModePolicy {
    AUTOMATIC,
    QUICK_ONLY,
    FULL_ONLY,
    MULTI_STEP_ONLY
}

enum class FormMode {
    QUICK,
    FULL,
    MULTI_STEP
}

/** Declarative field catalog. Definitions never contain executable UI or business code. */
enum class FormFieldType {
    SHORT_TEXT, LONG_TEXT, FORMATTED_TEXT, SEARCH, REFERENCE,
    INTEGER, DECIMAL, CURRENCY, PERCENTAGE, QUANTITY,
    DATE, TIME, DATE_TIME, DATE_TIME_INTERVAL, DURATION, FREQUENCY,
    SINGLE_SELECTION, MULTI_SELECTION, SEARCHABLE_LIST, TOGGLE, CHECKBOX, EXCLUSIVE_OPTIONS,
    PRIORITY, STATE, CATEGORY, TAGS, RELATION, ORDER,
    ATTACHMENT, IMAGE, DOCUMENT, NOTE, LOCATION, CONTACT,
    FINANCIAL, PERSONAL_DOCUMENT, CREDENTIAL, PRIVATE_INFORMATION, CRITICAL_INFORMATION
}

/** Decimal values retain their exact representation; binary floating point is not used. */
sealed interface FormValue {
    data class Text(val value: String) : FormValue
    data class Integer(val value: Long) : FormValue
    data class Decimal(val exactValue: String) : FormValue {
        init {
            require(exactValue.isNotBlank() && exactValue.length <= MAX_DECIMAL_LENGTH && runCatching {
                BigDecimal(exactValue)
            }.isSuccess) { "Valor decimal inválido." }
        }
    }
    data class BooleanValue(val value: Boolean) : FormValue
    data class DateValue(val isoDate: String) : FormValue
    data class TimeValue(val isoTime: String) : FormValue
    data class DateTimeValue(val isoDateTime: String) : FormValue
    data class DateTimeIntervalValue(val start: String, val end: String) : FormValue
    data class DurationValue(val seconds: Long, val nanos: Int = 0) : FormValue
    data class FrequencyValue(val intervalCount: Int, val unit: FormFrequencyUnit) : FormValue
    data class Selection(val selectedIds: List<String>) : FormValue
    /** A provider reference only; attachment bytes and filesystem paths are never embedded. */
    data class Reference(
        val providerId: String,
        val referenceId: String,
        val referenceType: String
    ) : FormValue
}

enum class FormFrequencyUnit { MINUTE, HOUR, DAY, WEEK, MONTH, YEAR }

enum class FormPrivacyLevel { L0, L1, L2, L3 }

enum class FormVisibilityOperator {
    IS_SET, IS_NOT_SET, EQUALS, NOT_EQUALS, CONTAINS
}

data class FormVisibilityRule(
    val dependsOnFieldId: String,
    val operator: FormVisibilityOperator,
    val expectedValue: String? = null
)

enum class FormValidationCode {
    MIN_LENGTH, MAX_LENGTH, PATTERN, MIN_VALUE, MAX_VALUE,
    MIN_SELECTIONS, MAX_SELECTIONS, DATE_NOT_BEFORE, DATE_NOT_AFTER
}

data class FormValidationRule(
    val ruleId: String,
    val code: FormValidationCode,
    val targetFieldId: String? = null,
    val parameters: Map<String, String> = emptyMap()
)

/** Typed cross-field comparisons and conditional requiredness; no executable expressions. */
enum class FormRelationalOperator {
    EQUALS, NOT_EQUALS, LESS_THAN, LESS_THAN_OR_EQUAL,
    GREATER_THAN, GREATER_THAN_OR_EQUAL, CONTAINS,
    SUM_EQUALS_TARGET,
    REQUIRED_IF_SET, REQUIRED_IF_EQUALS, REQUIRED_IF_NOT_EQUALS
}

data class FormRelationalRule(
    val ruleId: String,
    /** Condition/left-hand field. */
    val sourceFieldId: String,
    val operator: FormRelationalOperator,
    /** Right-hand/comparison field, or the field conditionally required. */
    val targetFieldId: String,
    /** Typed constant used only by REQUIRED_IF_EQUALS / REQUIRED_IF_NOT_EQUALS. */
    val expectedValue: FormValue? = null,
    /** Additional numeric operands for SUM_EQUALS_TARGET; sourceFieldId is the first operand. */
    val additionalSourceFieldIds: List<String> = emptyList(),
    /** Safe diagnostic code; never contains a submitted value. */
    val code: String
)

data class FormOption(val optionId: String, val label: String)

data class FormFieldFormatting(
    val formatId: String? = null,
    val options: List<FormOption> = emptyList(),
    val attributes: Map<String, String> = emptyMap()
)

/** Explicit machine-readable semantics; currency and units are never inferred from locale. */
data class FormFieldSemantics(
    val currencyCode: String? = null,
    val unitId: String? = null,
    /** Maximum fractional digits; null uses ISO-4217 currency precision where applicable. */
    val decimalScale: Int? = null
)

enum class FormUpdateBehavior { ON_CHANGE, ON_BLUR, ON_SUBMIT, MANUAL }

data class FormPermissionRequirement(
    val capabilityId: String,
    val required: Boolean = true
)

data class FormSectionDefinition(
    val sectionId: String,
    val title: String,
    val position: Int,
    val description: String? = null
)

data class FormFieldDefinition(
    val fieldId: String,
    val sectionId: String,
    val type: FormFieldType,
    val label: String,
    val classification: FormPrivacyLevel,
    val description: String? = null,
    val initialValue: FormValue? = null,
    val required: Boolean = false,
    val validationRules: List<FormValidationRule> = emptyList(),
    val visibility: FormVisibilityRule? = null,
    val permissions: List<FormPermissionRequirement> = emptyList(),
    val formatting: FormFieldFormatting = FormFieldFormatting(),
    val updateBehavior: FormUpdateBehavior = FormUpdateBehavior.ON_SUBMIT,
    val semantics: FormFieldSemantics = FormFieldSemantics()
)

data class FormSecurityPolicy(
    val defaultClassification: FormPrivacyLevel = FormPrivacyLevel.L1,
    val requireStrongAuthenticationForL3: Boolean = true,
    val clearL3OnBackground: Boolean = true
)

enum class FormSubmissionMode { STRICT, APPROVAL }

data class FormSubmissionPolicy(
    val mode: FormSubmissionMode,
    val purpose: String,
    val requireIdempotency: Boolean = true,
    val requireExpectedRevision: Boolean = true
)

data class FormDefinition(
    val formId: String,
    val moduleId: String,
    val schemaVersion: Int,
    val modePolicy: FormModePolicy,
    val title: String,
    val sections: List<FormSectionDefinition>,
    val fields: List<FormFieldDefinition>,
    val validationRules: List<FormValidationRule>,
    val security: FormSecurityPolicy,
    val submissionPolicy: FormSubmissionPolicy,
    val relationalRules: List<FormRelationalRule> = emptyList()
)

/**
 * Returns a deep, read-only snapshot. Consumers must retain and use this snapshot after
 * validation rather than the producer-owned definition and collections.
 */
fun FormDefinition.immutableSnapshot(): FormDefinition {
    fun <T> immutableList(values: List<T>): List<T> =
        Collections.unmodifiableList(ArrayList(values))
    fun immutableMap(values: Map<String, String>): Map<String, String> =
        Collections.unmodifiableMap(LinkedHashMap(values))
    fun freezeRule(rule: FormValidationRule) =
        rule.copy(parameters = immutableMap(rule.parameters))
    fun freezeValue(value: FormValue?): FormValue? = when (value) {
        is FormValue.Selection -> value.copy(selectedIds = immutableList(value.selectedIds))
        else -> value
    }
    val frozenFields = fields.map { field ->
        field.copy(
            initialValue = freezeValue(field.initialValue),
            validationRules = immutableList(field.validationRules.map(::freezeRule)),
            permissions = immutableList(field.permissions.toList()),
            formatting = field.formatting.copy(
                options = immutableList(field.formatting.options.toList()),
                attributes = immutableMap(field.formatting.attributes)
            )
        )
    }
    return copy(
        sections = immutableList(sections.toList()),
        fields = immutableList(frozenFields),
        validationRules = immutableList(validationRules.map(::freezeRule)),
        relationalRules = immutableList(relationalRules.map { rule ->
            rule.copy(
                expectedValue = freezeValue(rule.expectedValue),
                additionalSourceFieldIds = immutableList(rule.additionalSourceFieldIds)
            )
        })
    )
}

/**
 * Resolves visibility from the current values using the same declarative rules
 * used by the renderer and validation engine. Invalid dependency values fail closed.
 */
fun FormDefinition.visibleFieldIds(values: Map<String, FormValue?>): Set<String> {
    val fieldsById = fields.associateBy { it.fieldId }
    val resolved = HashMap<String, Boolean>()

    fun isEmpty(value: FormValue?): Boolean = when (value) {
        null -> true
        is FormValue.Text -> value.value.isBlank()
        is FormValue.Selection -> value.selectedIds.isEmpty()
        is FormValue.Reference -> value.referenceId.isBlank()
        else -> false
    }

    fun asText(value: FormValue?): String? = when (value) {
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
        null -> null
    }

    fun matches(value: FormValue?, rule: FormVisibilityRule): Boolean = when (rule.operator) {
        FormVisibilityOperator.IS_SET -> !isEmpty(value)
        FormVisibilityOperator.IS_NOT_SET -> isEmpty(value)
        FormVisibilityOperator.EQUALS -> !isEmpty(value) && asText(value) == rule.expectedValue
        FormVisibilityOperator.NOT_EQUALS -> !isEmpty(value) && asText(value) != rule.expectedValue
        FormVisibilityOperator.CONTAINS -> when (value) {
            is FormValue.Text -> value.value.contains(rule.expectedValue.orEmpty())
            is FormValue.Selection -> rule.expectedValue in value.selectedIds
            else -> false
        }
    }

    fun visible(fieldId: String): Boolean {
        resolved[fieldId]?.let { return it }
        val field = fieldsById[fieldId] ?: return false
        val rule = field.visibility ?: run {
            resolved[fieldId] = true
            return true
        }
        val dependency = fieldsById[rule.dependsOnFieldId] ?: return false
        val dependencyValue = values[dependency.fieldId]
        val dependencyIsValid = dependencyValue == null ||
            FormFieldValueCompatibility.accepts(dependency.type, dependencyValue)
        val result = visible(dependency.fieldId) && dependencyIsValid &&
            matches(dependencyValue, rule)
        resolved[fieldId] = result
        return result
    }

    return Collections.unmodifiableSet(
        fields.asSequence().filter { visible(it.fieldId) }.map { it.fieldId }.toSet()
    )
}

/**
 * Builds the only values map suitable for a submission payload: currently visible
 * fields only. The caller must validate the form and re-run this projection immediately
 * before handing the payload to the owning module. Draft/session values are not modified.
 */
fun FormDefinition.submissionValues(values: Map<String, FormValue?>): Map<String, FormValue?> {
    val knownFieldIds = fields.map { it.fieldId }.toSet()
    require(values.keys.all { it in knownFieldIds }) { "UNKNOWN_VALUE_FIELD_ID" }
    val visible = visibleFieldIds(values)
    val projected = LinkedHashMap<String, FormValue?>()
    fields.forEach { field ->
        if (field.fieldId in visible && values.containsKey(field.fieldId)) {
            projected[field.fieldId] = values[field.fieldId]
        }
    }
    return Collections.unmodifiableMap(projected)
}

sealed interface FormContractValidation {
    data object Valid : FormContractValidation
    data class Invalid(val reasons: List<String>) : FormContractValidation
}

sealed interface FormDefinitionValidation {
    data class Valid(val snapshot: FormDefinition) : FormDefinitionValidation
    data class Invalid(val reasons: List<String>) : FormDefinitionValidation
}

/**
 * Deliberately small regex grammar for user-authored validation patterns.
 * It excludes groups, alternation, backreferences and unbounded quantifiers.
 * At most one bounded repetition is allowed to prevent catastrophic backtracking.
 */
internal fun isSafeFormValidationPattern(pattern: String): Boolean {
    if (pattern.isEmpty() || pattern.length > 256) return false
    var index = 0
    var hasBoundedRepetition = false
    while (index < pattern.length) {
        val current = pattern[index]
        if (current == '^') {
            if (index != 0) return false
            index++
            continue
        }
        if (current.code == 36) {
            if (index != pattern.lastIndex) return false
            index++
            continue
        }

        when (current) {
            '\\' -> {
                index++
                if (index >= pattern.length || pattern[index] !in "dws") return false
                index++
            }
            '[' -> {
                val end = pattern.indexOf(']', startIndex = index + 1)
                if (end <= index + 1) return false
                val body = pattern.substring(index + 1, end)
                if (body.any { !it.isLetterOrDigit() && it != '-' && it != '_' }) return false
                index = end + 1
            }
            '.', '_', '-', ' ' -> index++
            else -> {
                if (!current.isLetterOrDigit()) return false
                index++
            }
        }

        if (index < pattern.length && pattern[index] == '{') {
            if (hasBoundedRepetition) return false
            val end = pattern.indexOf('}', startIndex = index + 1)
            if (end < 0) return false
            val bounds = pattern.substring(index + 1, end).split(',')
            if (bounds.isEmpty() || bounds.size > 2 ||
                bounds.any { it.isEmpty() || it.length > 3 || it.any { char -> !char.isDigit() } }
            ) return false
            val minimum = bounds[0].toIntOrNull() ?: return false
            val maximum = if (bounds.size == 2) bounds[1].toIntOrNull() ?: return false else minimum
            if (minimum > maximum || maximum > 256) return false
            hasBoundedRepetition = true
            index = end + 1
        }
    }
    return runCatching { Regex(pattern) }.isSuccess
}

/**
 * Structural validation only. Valid does not authenticate a producer, grant permissions,
 * authorize submission, or prove that a module accepts the supplied values.
 */
object FormDefinitionValidator {
    /**
     * Compatibility-only structural check. For processing, use validateAndSnapshot() and
     * retain its returned snapshot; this method intentionally does not return that snapshot.
     */
    fun validate(input: FormDefinition): FormContractValidation =
        when (val result = validateAndSnapshot(input)) {
            is FormDefinitionValidation.Valid -> FormContractValidation.Valid
            is FormDefinitionValidation.Invalid -> FormContractValidation.Invalid(result.reasons)
        }

    /**
     * Preferred trust-boundary API: callers receive the exact immutable snapshot that was
     * validated and must use this snapshot for all subsequent processing.
     */
    fun validateAndSnapshot(input: FormDefinition): FormDefinitionValidation {
        // Reject oversized producer-owned collections before allocating the immutable snapshot.
        // These bounds are intentionally checked on the original definition at the trust boundary.
        val preflightErrors = linkedSetOf<String>()
        if (input.sections.isEmpty() || input.sections.size > MAX_SECTIONS) {
            preflightErrors += "INVALID_SECTION_COUNT"
        }
        if (input.fields.isEmpty() || input.fields.size > MAX_FIELDS) {
            preflightErrors += "INVALID_FIELD_COUNT"
        }
        val totalRuleCount = input.validationRules.size +
            input.fields.sumOf { it.validationRules.size } +
            input.relationalRules.size
        if (totalRuleCount > MAX_RULES) preflightErrors += "TOO_MANY_FORM_RULES"
        fun hasOversizedParameters(rules: List<FormValidationRule>): Boolean =
            rules.any { rule ->
                rule.parameters.size > 1 ||
                    rule.parameters.any { (key, value) -> key.length > 128 || value.length > 256 }
            }
        if (hasOversizedParameters(input.validationRules) ||
            input.fields.any { hasOversizedParameters(it.validationRules) }
        ) preflightErrors += "VALIDATION_PARAMETER_LIMIT_EXCEEDED"
        fun oversizedRelationalValue(value: FormValue?): Boolean = when (value) {
            is FormValue.Text -> value.value.codePointCount(0, value.value.length) > MAX_INITIAL_TEXT_LENGTH
            is FormValue.Decimal -> value.exactValue.length > MAX_DECIMAL_LENGTH
            is FormValue.DateValue -> value.isoDate.length > 64
            is FormValue.TimeValue -> value.isoTime.length > 64
            is FormValue.DateTimeValue -> value.isoDateTime.length > 64
            is FormValue.DateTimeIntervalValue -> value.start.length > 64 || value.end.length > 64
            is FormValue.Selection -> value.selectedIds.size > MAX_OPTIONS ||
                value.selectedIds.any { !FORM_STABLE_ID.matches(it) } ||
                value.selectedIds.distinct().size != value.selectedIds.size
            is FormValue.Reference -> value.referenceId.length > 256 ||
                !FORM_STABLE_ID.matches(value.providerId) || !FORM_STABLE_ID.matches(value.referenceType)
            else -> false
        }
        if (input.relationalRules.any { oversizedRelationalValue(it.expectedValue) }) {
            preflightErrors += "RELATIONAL_EXPECTED_VALUE_LIMIT_EXCEEDED"
        }
        input.fields.forEach { field ->
            if (field.validationRules.size > MAX_RULES ||
                field.permissions.size > MAX_OPTIONS ||
                field.formatting.options.size > MAX_OPTIONS ||
                field.formatting.attributes.size > 32 ||
                ((field.initialValue as? FormValue.Selection)?.selectedIds?.size ?: 0) > MAX_OPTIONS
            ) preflightErrors += "FIELD_COLLECTION_LIMIT_EXCEEDED"
            if (field.formatting.attributes.any { (key, value) ->
                    key.length > 128 || value.length > 256
                }
            ) preflightErrors += "FORMATTING_ATTRIBUTE_LIMIT_EXCEEDED"
            if (field.validationRules.any { rule ->
                    rule.parameters.size > 1 ||
                        rule.parameters.any { (key, value) -> key.length > 128 || value.length > 256 }
                }
            ) preflightErrors += "VALIDATION_PARAMETER_LIMIT_EXCEEDED"
        }
        if (preflightErrors.isNotEmpty()) {
            return FormDefinitionValidation.Invalid(
                Collections.unmodifiableList(preflightErrors.toList())
            )
        }

        val immutableInput = input.immutableSnapshot()
        // Field classification is explicit in the current contract. The form default
        // acts as a minimum protection floor and is inherited by safer snapshots.
        val definition = immutableInput.copy(
            fields = Collections.unmodifiableList(
                immutableInput.fields.map { field ->
                    val typeMinimum = when (field.type) {
                        FormFieldType.PERSONAL_DOCUMENT,
                        FormFieldType.PRIVATE_INFORMATION -> FormPrivacyLevel.L2
                        FormFieldType.CREDENTIAL,
                        FormFieldType.CRITICAL_INFORMATION -> FormPrivacyLevel.L3
                        else -> FormPrivacyLevel.L0
                    }
                    val minimum = if (typeMinimum.ordinal > immutableInput.security.defaultClassification.ordinal) {
                        typeMinimum
                    } else immutableInput.security.defaultClassification
                    if (field.classification.ordinal < minimum.ordinal) field.copy(classification = minimum)
                    else field
                }
            )
        )
        val errors = linkedSetOf<String>()
        fun validId(value: String) = FORM_STABLE_ID.matches(value)
        fun validText(value: String, max: Int) =
            value.isNotBlank() && value.codePointCount(0, value.length) <= max

        if (!validId(definition.formId)) errors += "INVALID_FORM_ID"
        if (!validId(definition.moduleId)) errors += "INVALID_MODULE_ID"
        if (definition.schemaVersion != CURRENT_FORM_SCHEMA_VERSION) {
            errors += "UNSUPPORTED_SCHEMA_VERSION"
        }
        if (!validText(definition.title, MAX_FORM_TITLE_LENGTH)) errors += "INVALID_FORM_TITLE"
        if (definition.sections.isEmpty() || definition.sections.size > MAX_SECTIONS) {
            errors += "INVALID_SECTION_COUNT"
        }
        if (definition.fields.isEmpty() || definition.fields.size > MAX_FIELDS) {
            errors += "INVALID_FIELD_COUNT"
        }
        if (definition.validationRules.size > MAX_RULES) errors += "TOO_MANY_FORM_RULES"
        if (!validText(definition.submissionPolicy.purpose, MAX_DESCRIPTION_LENGTH)) {
            errors += "INVALID_SUBMISSION_PURPOSE"
        }
        if (definition.submissionPolicy.mode == FormSubmissionMode.STRICT &&
            (!definition.submissionPolicy.requireIdempotency ||
                !definition.submissionPolicy.requireExpectedRevision)
        ) errors += "STRICT_SUBMISSION_GUARANTEES_REQUIRED"
        if (!definition.security.requireStrongAuthenticationForL3 ||
            !definition.security.clearL3OnBackground
        ) errors += "L3_SECURITY_POLICY_WEAKENED"

        if (definition.sections.map { it.sectionId }.distinct().size != definition.sections.size) {
            errors += "DUPLICATE_SECTION_ID"
        }
        if (definition.sections.any {
                !validId(it.sectionId) || !validText(it.title, MAX_FIELD_LABEL_LENGTH) ||
                    (it.description != null && !validText(it.description, MAX_DESCRIPTION_LENGTH)) ||
                    it.position < 0
            }
        ) errors += "INVALID_SECTION_DEFINITION"
        if (definition.sections.map { it.position }.distinct().size != definition.sections.size) {
            errors += "DUPLICATE_SECTION_POSITION"
        }

        val sectionIds = definition.sections.map { it.sectionId }.toSet()
        val fieldIds = definition.fields.map { it.fieldId }.toSet()
        if (fieldIds.size != definition.fields.size) errors += "DUPLICATE_FIELD_ID"

        definition.fields.forEach { field ->
            if (!validId(field.fieldId)) errors += "INVALID_FIELD_ID"
            if (field.sectionId !in sectionIds) errors += "UNKNOWN_FIELD_SECTION"
            if (!validText(field.label, MAX_FIELD_LABEL_LENGTH)) errors += "INVALID_FIELD_LABEL"
            if (field.description != null && !validText(field.description, MAX_DESCRIPTION_LENGTH)) {
                errors += "INVALID_FIELD_DESCRIPTION"
            }
            if (field.formatting.formatId != null && !validId(field.formatting.formatId)) {
                errors += "INVALID_FORMAT_ID"
            }
            if (field.type == FormFieldType.FORMATTED_TEXT &&
                field.formatting.formatId !in setOf(null, "markdown_lite")
            ) errors += "UNSUPPORTED_FORMATTED_TEXT_FORMAT"
            if (field.formatting.attributes.size > 32 ||
                field.formatting.attributes.any { (key, value) ->
                    !validId(key) || value.isBlank() || value.codePointCount(0, value.length) > 256
                }
            ) errors += "INVALID_FORMATTING_ATTRIBUTES"

            val semantics = field.semantics
            val validScale = semantics.decimalScale == null || semantics.decimalScale in 0..12
            val validCurrency = semantics.currencyCode?.let { code ->
                code.matches(Regex("[A-Z]{3}")) &&
                    runCatching { java.util.Currency.getInstance(code).currencyCode == code }.getOrDefault(false)
            } == true
            when (field.type) {
                FormFieldType.CURRENCY, FormFieldType.FINANCIAL -> {
                    if (!validCurrency || semantics.unitId != null || !validScale) errors += "INVALID_CURRENCY_SEMANTICS"
                }
                FormFieldType.QUANTITY -> {
                    if (semantics.currencyCode != null || !validId(semantics.unitId.orEmpty()) ||
                        semantics.decimalScale == null || !validScale
                    ) errors += "INVALID_QUANTITY_SEMANTICS"
                }
                FormFieldType.PERCENTAGE -> {
                    if (semantics.currencyCode != null || semantics.unitId != null ||
                        semantics.decimalScale == null || !validScale
                    ) errors += "INVALID_PERCENTAGE_SEMANTICS"
                }
                FormFieldType.DURATION -> {
                    if (semantics.currencyCode != null || semantics.unitId != "second" ||
                        semantics.decimalScale != 0
                    ) errors += "INVALID_DURATION_SEMANTICS"
                }
                FormFieldType.DECIMAL -> {
                    if (semantics.currencyCode != null || semantics.unitId != null || !validScale) {
                        errors += "INVALID_DECIMAL_SEMANTICS"
                    }
                }
                else -> if (semantics.currencyCode != null || semantics.unitId != null ||
                    semantics.decimalScale != null
                ) errors += "UNEXPECTED_FIELD_SEMANTICS"
            }
            if (field.initialValue != null && !FormFieldValueCompatibility.accepts(field.type, field.initialValue)) {
                errors += "INITIAL_VALUE_TYPE_MISMATCH"
            }
            if (field.type == FormFieldType.ORDER &&
                (field.initialValue as? FormValue.Integer)?.value?.let { it < 0 } == true
            ) errors += "ORDER_MUST_BE_NON_NEGATIVE"
            when (val initial = field.initialValue) {
                is FormValue.Text ->
                    if (initial.value.codePointCount(0, initial.value.length) > MAX_INITIAL_TEXT_LENGTH) {
                        errors += "INITIAL_TEXT_TOO_LONG"
                    }
                is FormValue.Decimal ->
                    if (initial.exactValue.length > MAX_DECIMAL_LENGTH) errors += "INITIAL_DECIMAL_TOO_LONG"
                is FormValue.Selection -> {
                    if (initial.selectedIds.size > MAX_OPTIONS ||
                        initial.selectedIds.distinct().size != initial.selectedIds.size ||
                        initial.selectedIds.any { !FORM_STABLE_ID.matches(it) }
                    ) errors += "INVALID_INITIAL_SELECTION_IDS"
                }
                else -> Unit
            }
            if (field.initialValue is FormValue.Reference) {
                val reference = field.initialValue
                if (!validId(reference.providerId) ||
                    !validId(reference.referenceType) ||
                    !validText(reference.referenceId, 256)
                ) errors += "INVALID_INITIAL_REFERENCE"
            }
            if (field.initialValue is FormValue.Selection) {
                val selectedIds = field.initialValue.selectedIds
                val optionIds = field.formatting.options.map { it.optionId }.toSet()
                if (selectedIds.distinct().size != selectedIds.size) {
                    errors += "DUPLICATE_INITIAL_SELECTION"
                }
                if (selectedIds.any { it !in optionIds }) {
                    errors += "UNKNOWN_INITIAL_SELECTION"
                }
                if (field.type in setOf(
                        FormFieldType.SINGLE_SELECTION,
                        FormFieldType.EXCLUSIVE_OPTIONS
                    ) && selectedIds.size > 1
                ) {
                    errors += "TOO_MANY_SINGLE_SELECTION_VALUES"
                }
                if (field.required && selectedIds.isEmpty()) {
                    errors += "REQUIRED_SELECTION_EMPTY"
                }
            }
            if (field.type in OPTION_BACKED_SELECTION_TYPES && field.formatting.options.isEmpty()) {
                errors += "SELECTION_OPTIONS_REQUIRED"
            }
            field.visibility?.let { visibility ->
                if (visibility.dependsOnFieldId !in fieldIds) errors += "UNKNOWN_VISIBILITY_DEPENDENCY"
                if (visibility.dependsOnFieldId == field.fieldId) errors += "SELF_VISIBILITY_DEPENDENCY"
                if (visibility.operator in setOf(
                        FormVisibilityOperator.EQUALS,
                        FormVisibilityOperator.NOT_EQUALS,
                        FormVisibilityOperator.CONTAINS
                    ) && visibility.expectedValue.isNullOrBlank()
                ) errors += "MISSING_VISIBILITY_EXPECTED_VALUE"
                if (visibility.expectedValue != null &&
                    (visibility.expectedValue.isBlank() ||
                        visibility.expectedValue.codePointCount(0, visibility.expectedValue.length) > MAX_DESCRIPTION_LENGTH)
                ) errors += "INVALID_VISIBILITY_EXPECTED_VALUE"
                if (visibility.operator in setOf(
                        FormVisibilityOperator.IS_SET,
                        FormVisibilityOperator.IS_NOT_SET
                    ) && visibility.expectedValue != null
                ) errors += "UNEXPECTED_VISIBILITY_EXPECTED_VALUE"
            }
            if (field.permissions.any { !validId(it.capabilityId) }) {
                errors += "INVALID_PERMISSION_REQUIREMENT"
            }
            if (field.formatting.options.size > MAX_OPTIONS) errors += "TOO_MANY_FIELD_OPTIONS"
            if (field.formatting.options.any {
                    !validId(it.optionId) || !validText(it.label, MAX_FIELD_LABEL_LENGTH)
                }
            ) errors += "INVALID_FIELD_OPTION"
            if (field.formatting.options.size > MAX_OPTIONS ||
                field.formatting.options.map { it.label }.distinct().size != field.formatting.options.size
            ) errors += "INVALID_OR_DUPLICATE_FIELD_OPTION_LABEL"
            if (field.formatting.options.map { it.optionId }.distinct().size !=
                field.formatting.options.size
            ) errors += "DUPLICATE_FIELD_OPTION_ID"
            if (field.validationRules.any {
                    it.targetFieldId != null && it.targetFieldId != field.fieldId
                }
            ) errors += "FIELD_RULE_TARGET_MISMATCH"
        }

        val visibilityDependencies = definition.fields.associate { field ->
            field.fieldId to field.visibility?.dependsOnFieldId
        }
        if (hasVisibilityCycle(visibilityDependencies)) errors += "VISIBILITY_DEPENDENCY_CYCLE"
        val relationalDependencies = definition.fields.associate { it.fieldId to mutableListOf<String>() }
        definition.fields.forEach { field ->
            field.visibility?.dependsOnFieldId?.let { dependency ->
                relationalDependencies[dependency]?.add(field.fieldId)
            }
        }
        definition.relationalRules.filter { it.operator in setOf(
            FormRelationalOperator.REQUIRED_IF_SET,
            FormRelationalOperator.REQUIRED_IF_EQUALS,
            FormRelationalOperator.REQUIRED_IF_NOT_EQUALS
        ) }.forEach { rule ->
            relationalDependencies[rule.sourceFieldId]?.add(rule.targetFieldId)
        }
        if (hasDependencyCycle(relationalDependencies)) errors += "RELATIONAL_DEPENDENCY_CYCLE"

        val allRules = definition.validationRules + definition.fields.flatMap { it.validationRules }
        if (allRules.size + definition.relationalRules.size > MAX_RULES) {
            errors += "TOO_MANY_FORM_RULES"
        }
        val allRuleIds = allRules.map { it.ruleId } + definition.relationalRules.map { it.ruleId }
        if (allRuleIds.distinct().size != allRuleIds.size) {
            errors += "DUPLICATE_VALIDATION_RULE_ID"
        }
        allRules.forEach { rule ->
            if (!validId(rule.ruleId)) errors += "INVALID_VALIDATION_RULE_ID"
            if (rule.targetFieldId != null && rule.targetFieldId !in fieldIds) {
                errors += "UNKNOWN_VALIDATION_RULE_FIELD"
            }
            if (rule.parameters.keys.any { !validId(it) }) {
                errors += "INVALID_VALIDATION_PARAMETER_KEY"
            }
            if (!validRuleParameters(rule)) errors += "INVALID_VALIDATION_RULE_PARAMETERS"
        }
        definition.fields.forEach { field ->
            field.validationRules.forEach { rule ->
                val target = rule.targetFieldId ?: field.fieldId
                val targetField = definition.fields.firstOrNull { it.fieldId == target }
                if (targetField != null && !isRuleCompatible(targetField.type, rule.code)) {
                    errors += "VALIDATION_RULE_TYPE_MISMATCH"
                }
            }
        }
        definition.validationRules.forEach { rule ->
            val target = rule.targetFieldId
            val targetField = target?.let { id -> definition.fields.firstOrNull { it.fieldId == id } }
            if (target == null || (targetField != null && !isRuleCompatible(targetField.type, rule.code))) {
                errors += "VALIDATION_RULE_TYPE_MISMATCH"
            }
        }

        definition.relationalRules.forEach { rule ->
            if (!validId(rule.ruleId)) errors += "INVALID_RELATIONAL_RULE_ID"
            if (!validId(rule.sourceFieldId) || rule.sourceFieldId !in fieldIds) {
                errors += "UNKNOWN_RELATIONAL_SOURCE_FIELD"
            }
            if (!validId(rule.targetFieldId) || rule.targetFieldId !in fieldIds) {
                errors += "UNKNOWN_RELATIONAL_TARGET_FIELD"
            }
            if (rule.sourceFieldId == rule.targetFieldId) errors += "RELATIONAL_FIELDS_MUST_DIFFER"
            if (!FORM_SESSION_CODE_FORMS.matches(rule.code)) errors += "INVALID_RELATIONAL_RULE_CODE"
            val aggregateOperands = listOf(rule.sourceFieldId) + rule.additionalSourceFieldIds
            if (rule.additionalSourceFieldIds.size > MAX_FIELDS ||
                rule.additionalSourceFieldIds.any { !validId(it) || it !in fieldIds } ||
                aggregateOperands.distinct().size != aggregateOperands.size ||
                rule.targetFieldId in aggregateOperands
            ) errors += "INVALID_RELATIONAL_OPERANDS"
            if (rule.operator == FormRelationalOperator.SUM_EQUALS_TARGET) {
                if (aggregateOperands.size < 2) errors += "RELATIONAL_AGGREGATE_REQUIRES_MULTIPLE_OPERANDS"
                if (rule.expectedValue != null) errors += "UNEXPECTED_RELATIONAL_EXPECTED_VALUE"
                val targetField = definition.fields.firstOrNull { it.fieldId == rule.targetFieldId }
                if (targetField != null && aggregateOperands.all { it in fieldIds }) {
                    aggregateOperands.mapNotNull { id -> definition.fields.firstOrNull { it.fieldId == id } }
                        .forEach { operand ->
                            if (!areRelationalTypesCompatible(operand, targetField, FormRelationalOperator.EQUALS)) {
                                errors += "RELATIONAL_FIELD_TYPE_MISMATCH"
                            }
                        }
                }
            } else if (rule.additionalSourceFieldIds.isNotEmpty()) {
                errors += "UNEXPECTED_RELATIONAL_OPERANDS"
            }
            val source = definition.fields.firstOrNull { it.fieldId == rule.sourceFieldId }
            val target = definition.fields.firstOrNull { it.fieldId == rule.targetFieldId }
            when (rule.operator) {
                FormRelationalOperator.SUM_EQUALS_TARGET -> Unit
                FormRelationalOperator.REQUIRED_IF_SET -> {
                    if (rule.expectedValue != null) errors += "UNEXPECTED_RELATIONAL_EXPECTED_VALUE"
                }
                FormRelationalOperator.REQUIRED_IF_EQUALS,
                FormRelationalOperator.REQUIRED_IF_NOT_EQUALS -> {
                    val expected = rule.expectedValue
                    if (expected == null || source == null ||
                        !FormFieldValueCompatibility.accepts(source.type, expected) || isEmptyRuleValue(expected)
                    ) {
                        errors += "INVALID_RELATIONAL_EXPECTED_VALUE"
                    } else if (expected is FormValue.Selection &&
                        (expected.selectedIds.distinct().size != expected.selectedIds.size ||
                            expected.selectedIds.any { id -> source.formatting.options.none { it.optionId == id } } ||
                            (source.type in setOf(
                                FormFieldType.SINGLE_SELECTION,
                                FormFieldType.EXCLUSIVE_OPTIONS
                            ) && expected.selectedIds.size > 1))
                    ) {
                        errors += "INVALID_RELATIONAL_EXPECTED_VALUE"
                    }
                }
                else -> {
                    if (rule.expectedValue != null) errors += "UNEXPECTED_RELATIONAL_EXPECTED_VALUE"
                    if (source != null && target != null &&
                        !areRelationalTypesCompatible(source, target, rule.operator)
                    ) errors += "RELATIONAL_FIELD_TYPE_MISMATCH"
                }
            }
        }

        return if (errors.isEmpty()) FormDefinitionValidation.Valid(definition)
        else FormDefinitionValidation.Invalid(Collections.unmodifiableList(errors.toList()))
    }

    private val SELECTION_FIELD_TYPES = setOf(
        FormFieldType.SINGLE_SELECTION, FormFieldType.MULTI_SELECTION,
        FormFieldType.SEARCHABLE_LIST, FormFieldType.EXCLUSIVE_OPTIONS,
        FormFieldType.PRIORITY, FormFieldType.STATE, FormFieldType.CATEGORY,
        FormFieldType.TAGS
    )
    private val OPTION_BACKED_SELECTION_TYPES = SELECTION_FIELD_TYPES

    private fun hasVisibilityCycle(dependencies: Map<String, String?>): Boolean =
        hasDependencyCycle(dependencies.mapValues { (_, dependency) ->
            dependency?.let(::listOf).orEmpty()
        })

    private fun hasDependencyCycle(dependencies: Map<String, List<String>>): Boolean {
        val visiting = mutableSetOf<String>()
        val visited = mutableSetOf<String>()
        fun visit(fieldId: String): Boolean {
            if (fieldId in visiting) return true
            if (fieldId in visited) return false
            visiting += fieldId
            if (dependencies[fieldId].orEmpty().any(::visit)) return true
            visiting -= fieldId
            visited += fieldId
            return false
        }
        return dependencies.keys.any(::visit)
    }

    private fun isRuleCompatible(type: FormFieldType, code: FormValidationCode): Boolean = when (code) {
        FormValidationCode.MIN_LENGTH, FormValidationCode.MAX_LENGTH, FormValidationCode.PATTERN ->
            type in setOf(
                FormFieldType.SHORT_TEXT, FormFieldType.LONG_TEXT, FormFieldType.FORMATTED_TEXT,
                FormFieldType.NOTE,
                FormFieldType.CREDENTIAL, FormFieldType.PRIVATE_INFORMATION,
                FormFieldType.CRITICAL_INFORMATION
            )
        FormValidationCode.MIN_VALUE, FormValidationCode.MAX_VALUE ->
            type in setOf(
                FormFieldType.INTEGER, FormFieldType.DECIMAL, FormFieldType.CURRENCY,
                FormFieldType.PERCENTAGE, FormFieldType.QUANTITY, FormFieldType.FINANCIAL
            )
        FormValidationCode.MIN_SELECTIONS, FormValidationCode.MAX_SELECTIONS ->
            type in SELECTION_FIELD_TYPES
        FormValidationCode.DATE_NOT_BEFORE, FormValidationCode.DATE_NOT_AFTER ->
            type == FormFieldType.DATE
    }

    private fun isEmptyRuleValue(value: FormValue): Boolean = when (value) {
        is FormValue.Text -> value.value.isBlank()
        is FormValue.Selection -> value.selectedIds.isEmpty()
        is FormValue.Reference -> value.referenceId.isBlank()
        else -> false
    }

    private fun areRelationalTypesCompatible(
        leftField: FormFieldDefinition,
        rightField: FormFieldDefinition,
        operator: FormRelationalOperator
    ): Boolean {
        val left = leftField.type
        val right = rightField.type
        val numeric = setOf(
            FormFieldType.INTEGER, FormFieldType.DECIMAL, FormFieldType.CURRENCY,
            FormFieldType.PERCENTAGE, FormFieldType.QUANTITY, FormFieldType.FINANCIAL
        )
        val dateLike = setOf(FormFieldType.DATE, FormFieldType.TIME, FormFieldType.DATE_TIME)
        if (operator == FormRelationalOperator.CONTAINS) {
            return (left in setOf(FormFieldType.SHORT_TEXT, FormFieldType.LONG_TEXT,
                FormFieldType.FORMATTED_TEXT, FormFieldType.NOTE) &&
                right in setOf(FormFieldType.SHORT_TEXT, FormFieldType.LONG_TEXT,
                    FormFieldType.FORMATTED_TEXT, FormFieldType.NOTE)) ||
                (left in SELECTION_FIELD_TYPES && right in setOf(
                    FormFieldType.SHORT_TEXT, FormFieldType.FORMATTED_TEXT
                ))
        }
        if (left in numeric && right in numeric) {
            val leftCurrency = left in setOf(FormFieldType.CURRENCY, FormFieldType.FINANCIAL)
            val rightCurrency = right in setOf(FormFieldType.CURRENCY, FormFieldType.FINANCIAL)
            if (leftCurrency || rightCurrency) {
                return leftCurrency && rightCurrency &&
                    leftField.semantics.currencyCode == rightField.semantics.currencyCode
            }
            if (left == FormFieldType.QUANTITY || right == FormFieldType.QUANTITY) {
                return left == FormFieldType.QUANTITY && right == FormFieldType.QUANTITY &&
                    leftField.semantics.unitId == rightField.semantics.unitId
            }
            if (left == FormFieldType.PERCENTAGE || right == FormFieldType.PERCENTAGE) {
                return left == FormFieldType.PERCENTAGE && right == FormFieldType.PERCENTAGE
            }
            return true
        }
        if (operator in setOf(FormRelationalOperator.LESS_THAN,
                FormRelationalOperator.LESS_THAN_OR_EQUAL,
                FormRelationalOperator.GREATER_THAN,
                FormRelationalOperator.GREATER_THAN_OR_EQUAL)
        ) {
            return (left == right && left in dateLike) ||
                (left == FormFieldType.DURATION && right == FormFieldType.DURATION)
        }
        return left == right
    }

    private fun validRuleParameters(rule: FormValidationRule): Boolean {
        if (rule.parameters.keys != setOf("value")) return false
        val value = rule.parameters["value"] ?: return false
        return when (rule.code) {
            FormValidationCode.MIN_LENGTH, FormValidationCode.MAX_LENGTH,
            FormValidationCode.MIN_SELECTIONS, FormValidationCode.MAX_SELECTIONS ->
                value.toIntOrNull()?.let { it >= 0 } == true
            FormValidationCode.MIN_VALUE, FormValidationCode.MAX_VALUE ->
                runCatching { BigDecimal(value) }.isSuccess
            FormValidationCode.PATTERN ->
                isSafeFormValidationPattern(value)
            FormValidationCode.DATE_NOT_BEFORE, FormValidationCode.DATE_NOT_AFTER ->
                runCatching { LocalDate.parse(value) }.isSuccess
        }
    }

}

/** Result of deterministic presentation-mode selection; rejection never mutates the definition. */
sealed interface FormModeSelection {
    data class Selected(val mode: FormMode) : FormModeSelection
    data class Rejected(val reasons: List<String>) : FormModeSelection
}

/**
 * Selects a presentation mode from a validated immutable snapshot.
 *
 * Automatic thresholds:
 * - MULTI_STEP when there are at least 3 real sections, or at least 2 sections combined
 *   with more than 8 fields or a visibility dependency chain spanning at least 3 fields.
 * - QUICK when there are at most 4 fields, exactly 1 section, and no visibility dependencies.
 * - FULL for all remaining forms. A single section is never presented as multiple steps.
 *
 * Explicit module policies are honoured, except QUICK_ONLY/FULL_ONLY are rejected when they
 * would suppress progression required by the complexity thresholds. MULTI_STEP_ONLY requires
 * at least 2 real sections; the selector never invents section boundaries.
 */
object FormModeSelector {
    fun select(input: FormDefinition): FormModeSelection =
        when (val validation = FormDefinitionValidator.validateAndSnapshot(input)) {
            is FormDefinitionValidation.Invalid ->
                FormModeSelection.Rejected(validation.reasons)
            is FormDefinitionValidation.Valid -> selectValidated(validation.snapshot)
        }

    private fun selectValidated(definition: FormDefinition): FormModeSelection {
        val dependencies = definition.fields.associate { field ->
            field.fieldId to field.visibility?.dependsOnFieldId
        }
        val dependencyDepth = dependencies.keys.maxOfOrNull { start ->
            var current = start
            var depth = 1
            val visited = mutableSetOf<String>()
            while (visited.add(current)) {
                val next = dependencies[current] ?: break
                current = next
                depth++
            }
            depth
        } ?: 0

        val hasMultipleSections = definition.sections.size >= 2
        val requiresProgression = definition.sections.size >= 3 ||
            (hasMultipleSections && (
                definition.fields.size > 8 || dependencyDepth >= 3
            ))
        val quickEligible = definition.fields.size <= 4 &&
            definition.sections.size == 1 &&
            dependencies.values.all { it == null }

        return when (definition.modePolicy) {
            FormModePolicy.AUTOMATIC -> when {
                requiresProgression -> FormModeSelection.Selected(FormMode.MULTI_STEP)
                quickEligible -> FormModeSelection.Selected(FormMode.QUICK)
                else -> FormModeSelection.Selected(FormMode.FULL)
            }
            FormModePolicy.QUICK_ONLY -> if (quickEligible && !requiresProgression) {
                FormModeSelection.Selected(FormMode.QUICK)
            } else {
                FormModeSelection.Rejected(listOf("QUICK_MODE_INCOMPATIBLE_WITH_FORM_COMPLEXITY"))
            }
            FormModePolicy.FULL_ONLY -> if (!requiresProgression) {
                FormModeSelection.Selected(FormMode.FULL)
            } else {
                FormModeSelection.Rejected(listOf("FULL_MODE_CANNOT_SATISFY_REQUIRED_PROGRESSION"))
            }
            FormModePolicy.MULTI_STEP_ONLY -> if (hasMultipleSections) {
                FormModeSelection.Selected(FormMode.MULTI_STEP)
            } else {
                FormModeSelection.Rejected(listOf("MULTI_STEP_REQUIRES_MULTIPLE_SECTIONS"))
            }
        }
    }
}
