package app.lumiere.lifemanager.forms

import app.lumiere.lifemanager.forms.domain.FormContractValidation
import app.lumiere.lifemanager.forms.domain.FormDefinition
import app.lumiere.lifemanager.forms.domain.FormDefinitionValidator
import app.lumiere.lifemanager.forms.domain.FormFieldDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldType
import app.lumiere.lifemanager.forms.domain.FormModePolicy
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.forms.domain.FormSectionDefinition
import app.lumiere.lifemanager.forms.domain.FormSecurityPolicy
import app.lumiere.lifemanager.forms.domain.FormSubmissionMode
import app.lumiere.lifemanager.forms.domain.FormSubmissionPolicy
import app.lumiere.lifemanager.forms.domain.FormValue
import app.lumiere.lifemanager.forms.domain.FormVisibilityOperator
import app.lumiere.lifemanager.forms.domain.FormVisibilityRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormDefinitionContractTest {
    private fun definition(
        fields: List<FormFieldDefinition> = listOf(
            FormFieldDefinition(
                fieldId = "amount",
                sectionId = "main",
                type = FormFieldType.CURRENCY,
                label = "Valor",
                classification = FormPrivacyLevel.L2,
                initialValue = FormValue.Decimal("12345678901234567890.123456789")
            )
        )
    ) = FormDefinition(
        formId = "expense.create",
        moduleId = "finance",
        schemaVersion = 1,
        modePolicy = FormModePolicy.AUTOMATIC,
        title = "Registar despesa",
        sections = listOf(FormSectionDefinition("main", "Dados principais", position = 0)),
        fields = fields,
        validationRules = emptyList(),
        security = FormSecurityPolicy(defaultClassification = FormPrivacyLevel.L2),
        submissionPolicy = FormSubmissionPolicy(
            mode = FormSubmissionMode.STRICT,
            purpose = "Criar um registo local"
        )
    )

    private fun assertInvalid(value: FormDefinition, reason: String) {
        val result = FormDefinitionValidator.validate(value)
        assertTrue(result is FormContractValidation.Invalid)
        assertTrue((result as FormContractValidation.Invalid).reasons.contains(reason))
    }

    @Test
    fun acceptsTypedDefinitionAndPreservesExactDecimalString() {
        val value = definition()
        assertEquals(FormContractValidation.Valid, FormDefinitionValidator.validate(value))
        assertEquals(
            "12345678901234567890.123456789",
            (value.fields.single().initialValue as FormValue.Decimal).exactValue
        )
    }

    @Test
    fun rejectsDuplicateFieldIds() {
        val field = definition().fields.single()
        assertInvalid(definition(listOf(field, field)), "DUPLICATE_FIELD_ID")
    }

    @Test
    fun rejectsUnknownSectionReference() {
        val field = definition().fields.single().copy(sectionId = "missing")
        assertInvalid(definition(listOf(field)), "UNKNOWN_FIELD_SECTION")
    }

    @Test
    fun rejectsInitialValueWithWrongType() {
        val field = definition().fields.single().copy(
            type = FormFieldType.INTEGER,
            initialValue = FormValue.Text("10")
        )
        assertInvalid(definition(listOf(field)), "INITIAL_VALUE_TYPE_MISMATCH")
    }

    @Test
    fun rejectsUnknownVisibilityDependency() {
        val field = definition().fields.single().copy(
            visibility = FormVisibilityRule(
                dependsOnFieldId = "not-present",
                operator = FormVisibilityOperator.IS_SET
            )
        )
        assertInvalid(definition(listOf(field)), "UNKNOWN_VISIBILITY_DEPENDENCY")
    }

    @Test
    fun catalogContainsEveryRequiredFieldFamily() {
        val names = FormFieldType.values().map { it.name }.toSet()
        val required = setOf(
            "SHORT_TEXT", "LONG_TEXT", "FORMATTED_TEXT", "SEARCH", "REFERENCE",
            "INTEGER", "DECIMAL", "CURRENCY", "PERCENTAGE", "QUANTITY",
            "DATE", "TIME", "DATE_TIME", "DATE_TIME_INTERVAL", "DURATION", "FREQUENCY",
            "SINGLE_SELECTION", "MULTI_SELECTION", "SEARCHABLE_LIST", "TOGGLE",
            "CHECKBOX", "EXCLUSIVE_OPTIONS", "PRIORITY", "STATE", "CATEGORY", "TAGS",
            "RELATION", "ORDER", "ATTACHMENT", "IMAGE", "DOCUMENT", "NOTE",
            "LOCATION", "CONTACT", "FINANCIAL", "PERSONAL_DOCUMENT", "CREDENTIAL",
            "PRIVATE_INFORMATION", "CRITICAL_INFORMATION"
        )
        assertTrue(names.containsAll(required))
    }
}
