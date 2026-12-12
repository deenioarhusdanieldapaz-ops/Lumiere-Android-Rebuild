package app.lumiere.lifemanager.forms.domain

import java.math.BigDecimal

private val FORM_STABLE_ID = Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")
private const val CURRENT_FORM_SCHEMA_VERSION = 1
private const val MAX_FORM_TITLE_LENGTH = 160
private const val MAX_FIELD_LABEL_LENGTH = 160
private const val MAX_DESCRIPTION_LENGTH = 512
private const val MAX_SECTIONS = 64
private const val MAX_FIELDS = 256
private const val MAX_RULES = 512
private const val MAX_OPTIONS = 128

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
            require(exactValue.isNotBlank() && runCatching {
                BigDecimal(exactValue)
            }.isSuccess) { "Valor decimal inválido." }
        }
    }
    data class BooleanValue(val value: Boolean) : FormValue
    data class Selection(val selectedIds: List<String>) : FormValue
    /** A provider reference only; attachment bytes and filesystem paths are never embedded. */
    data class Reference(
        val providerId: String,
        val referenceId: String,
        val referenceType: String
    ) : FormValue
}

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

data class FormOption(val optionId: String, val label: String)

data class FormFieldFormatting(
    val formatId: String? = null,
    val options: List<FormOption> = emptyList(),
    val attributes: Map<String, String> = emptyMap()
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
    val updateBehavior: FormUpdateBehavior = FormUpdateBehavior.ON_SUBMIT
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
    val submissionPolicy: FormSubmissionPolicy
)

sealed interface FormContractValidation {
    data object Valid : FormContractValidation
    data class Invalid(val reasons: List<String>) : FormContractValidation
}

/**
 * Structural validation only. Valid does not authenticate a producer, grant permissions,
 * authorize submission, or prove that a module accepts the supplied values.
 */
object FormDefinitionValidator {
    fun validate(definition: FormDefinition): FormContractValidation {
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
            if (field.initialValue != null && !accepts(field.type, field.initialValue)) {
                errors += "INITIAL_VALUE_TYPE_MISMATCH"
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
            }
            if (field.permissions.any { !validId(it.capabilityId) }) {
                errors += "INVALID_PERMISSION_REQUIREMENT"
            }
            if (field.formatting.options.size > MAX_OPTIONS) errors += "TOO_MANY_FIELD_OPTIONS"
            if (field.formatting.options.any {
                    !validId(it.optionId) || !validText(it.label, MAX_FIELD_LABEL_LENGTH)
                }
            ) errors += "INVALID_FIELD_OPTION"
            if (field.formatting.options.map { it.optionId }.distinct().size !=
                field.formatting.options.size
            ) errors += "DUPLICATE_FIELD_OPTION_ID"
            if (field.validationRules.any {
                    it.targetFieldId != null && it.targetFieldId != field.fieldId
                }
            ) errors += "FIELD_RULE_TARGET_MISMATCH"
        }

        val allRules = definition.validationRules + definition.fields.flatMap { it.validationRules }
        if (allRules.size > MAX_RULES) errors += "TOO_MANY_FORM_RULES"
        if (allRules.map { it.ruleId }.distinct().size != allRules.size) {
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
        }

        return if (errors.isEmpty()) FormContractValidation.Valid
        else FormContractValidation.Invalid(errors.toList())
    }

    private fun accepts(type: FormFieldType, value: FormValue): Boolean = when (type) {
        FormFieldType.INTEGER, FormFieldType.ORDER -> value is FormValue.Integer
        FormFieldType.DECIMAL, FormFieldType.CURRENCY, FormFieldType.PERCENTAGE,
        FormFieldType.QUANTITY, FormFieldType.FINANCIAL -> value is FormValue.Decimal
        FormFieldType.TOGGLE, FormFieldType.CHECKBOX -> value is FormValue.BooleanValue
        FormFieldType.SINGLE_SELECTION, FormFieldType.MULTI_SELECTION,
        FormFieldType.SEARCHABLE_LIST, FormFieldType.EXCLUSIVE_OPTIONS,
        FormFieldType.PRIORITY, FormFieldType.STATE, FormFieldType.CATEGORY,
        FormFieldType.TAGS -> value is FormValue.Selection
        FormFieldType.ATTACHMENT, FormFieldType.IMAGE, FormFieldType.DOCUMENT,
        FormFieldType.LOCATION, FormFieldType.CONTACT, FormFieldType.RELATION,
        FormFieldType.REFERENCE -> value is FormValue.Reference
        else -> value is FormValue.Text
    }
}
