package app.lumiere.lifemanager.forms.ui

import app.lumiere.lifemanager.forms.domain.FormDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldFormatting
import app.lumiere.lifemanager.forms.domain.FormFieldType
import app.lumiere.lifemanager.forms.domain.FormModePolicy
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.forms.domain.FormSectionDefinition
import app.lumiere.lifemanager.forms.domain.FormSecurityPolicy
import app.lumiere.lifemanager.forms.domain.FormSubmissionMode
import app.lumiere.lifemanager.forms.domain.FormSubmissionPolicy
import app.lumiere.lifemanager.forms.domain.FormValue
import app.lumiere.lifemanager.forms.domain.FormOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormReviewPresentationTest {
    private fun definition() = FormDefinition(
        formId = "review.test",
        moduleId = "test",
        schemaVersion = 1,
        modePolicy = FormModePolicy.AUTOMATIC,
        title = "Revisão",
        sections = listOf(FormSectionDefinition("main", "Principal", 0)),
        fields = listOf(
            FormFieldDefinition(
                fieldId = "name",
                sectionId = "main",
                type = FormFieldType.SHORT_TEXT,
                label = "Nome",
                classification = FormPrivacyLevel.L1
            ),
            FormFieldDefinition(
                fieldId = "choice",
                sectionId = "main",
                type = FormFieldType.SINGLE_SELECTION,
                label = "Escolha",
                classification = FormPrivacyLevel.L1,
                formatting = FormFieldFormatting(
                    options = listOf(FormOption("internal-id", "Opção visível"))
                )
            ),
            FormFieldDefinition(
                fieldId = "secret",
                sectionId = "main",
                type = FormFieldType.PRIVATE_INFORMATION,
                label = "Segredo",
                classification = FormPrivacyLevel.L2
            )
        ),
        validationRules = emptyList(),
        security = FormSecurityPolicy(defaultClassification = FormPrivacyLevel.L1),
        submissionPolicy = FormSubmissionPolicy(
            mode = FormSubmissionMode.STRICT,
            purpose = "Teste"
        )
    )

    @Test
    fun reviewMapsVisibleOptionsAndNeverExposesStableIdentifiers() {
        val result = FormReviewBuilder.build(
            definition = definition(),
            values = mapOf(
                "name" to FormValue.Text("Ana"),
                "choice" to FormValue.Selection(listOf("internal-id")),
                "secret" to FormValue.Text("conteúdo privado")
            ),
            visibleFieldIds = setOf("name", "choice", "secret")
        )

        assertEquals(2, result.visibleFieldCount)
        assertEquals("Opção visível", result.sections.single().items[1].displayValue)
        assertFalse(result.sections.toString().contains("internal-id"))
        assertFalse(result.sections.toString().contains("conteúdo privado"))
        assertTrue(result.hasProtectedContent)
    }

    @Test
    fun hiddenFieldsAreNotIncludedInReview() {
        val result = FormReviewBuilder.build(
            definition = definition(),
            values = mapOf("name" to FormValue.Text("Ana")),
            visibleFieldIds = setOf("name")
        )

        assertEquals(1, result.visibleFieldCount)
        assertFalse(result.hasProtectedContent)
        assertEquals(listOf("name"), result.sections.single().items.map { it.fieldId })
    }
}
