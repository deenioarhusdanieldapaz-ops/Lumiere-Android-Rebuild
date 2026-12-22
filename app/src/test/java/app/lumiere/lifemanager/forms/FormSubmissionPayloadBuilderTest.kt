package app.lumiere.lifemanager.forms

import app.lumiere.lifemanager.forms.domain.FormDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldAccessState
import app.lumiere.lifemanager.forms.domain.FormFieldDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldType
import app.lumiere.lifemanager.forms.domain.FormModePolicy
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.forms.domain.FormSectionDefinition
import app.lumiere.lifemanager.forms.domain.FormSecurityPolicy
import app.lumiere.lifemanager.forms.domain.FormSessionCreation
import app.lumiere.lifemanager.forms.domain.FormSessionEvent
import app.lumiere.lifemanager.forms.domain.FormSessionStateMachine
import app.lumiere.lifemanager.forms.domain.FormSessionTransition
import app.lumiere.lifemanager.forms.domain.FormSubmissionMode
import app.lumiere.lifemanager.forms.domain.FormSubmissionPayloadBuilder
import app.lumiere.lifemanager.forms.domain.FormSubmissionPayloadResult
import app.lumiere.lifemanager.forms.domain.FormSubmissionPolicy
import app.lumiere.lifemanager.forms.domain.FormValue
import app.lumiere.lifemanager.forms.domain.FormVisibilityOperator
import app.lumiere.lifemanager.forms.domain.FormVisibilityRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormSubmissionPayloadBuilderTest {
    private fun definition(showSensitive: Boolean) = FormDefinition(
        formId = "payload.test",
        moduleId = "payload-owner",
        schemaVersion = 1,
        modePolicy = FormModePolicy.AUTOMATIC,
        title = "Payload",
        sections = listOf(FormSectionDefinition("main", "Principal", 0)),
        fields = listOf(
            FormFieldDefinition(
                fieldId = "show_sensitive",
                sectionId = "main",
                type = FormFieldType.TOGGLE,
                label = "Mostrar conteúdo",
                classification = FormPrivacyLevel.L0,
                initialValue = FormValue.BooleanValue(showSensitive)
            ),
            FormFieldDefinition(
                fieldId = "sensitive",
                sectionId = "main",
                type = FormFieldType.SHORT_TEXT,
                label = "Conteúdo protegido",
                classification = FormPrivacyLevel.L3,
                initialValue = FormValue.Text("não deve sair quando oculto"),
                visibility = FormVisibilityRule(
                    dependsOnFieldId = "show_sensitive",
                    operator = FormVisibilityOperator.EQUALS,
                    expectedValue = "true"
                )
            )
        ),
        validationRules = emptyList(),
        security = FormSecurityPolicy(defaultClassification = FormPrivacyLevel.L0),
        submissionPolicy = FormSubmissionPolicy(
            mode = FormSubmissionMode.STRICT,
            purpose = "Teste de filtragem do payload"
        )
    )

    private fun editing(definition: FormDefinition) =
        (FormSessionStateMachine.create(definition) as FormSessionCreation.Created).session.let {
            (FormSessionStateMachine.transition(
                it,
                FormSessionEvent.InitializationCompleted
            ) as FormSessionTransition.Accepted).session
        }

    @Test
    fun hiddenL3ValueIsExcludedAndDoesNotBlockSubmission() {
        val form = definition(showSensitive = false)
        val result = FormSubmissionPayloadBuilder.build(form, editing(form))
        assertTrue(result is FormSubmissionPayloadResult.Ready)
        val payload = (result as FormSubmissionPayloadResult.Ready).values
        assertEquals(setOf("show_sensitive"), payload.keys)
        assertEquals(FormValue.BooleanValue(false), payload["show_sensitive"])
        assertTrue("sensitive" !in payload)
    }

    @Test
    fun visibleL3ValueRequiresExplicitOwnerGrant() {
        val form = definition(showSensitive = true)
        val deniedByDefault = FormSubmissionPayloadBuilder.build(form, editing(form))
        assertTrue(deniedByDefault is FormSubmissionPayloadResult.Rejected)
    }

    @Test
    fun visibleL3ValueIsIncludedOnlyAfterOwnerGrant() {
        val form = definition(showSensitive = true)
        val result = FormSubmissionPayloadBuilder.build(
            form,
            editing(form),
            accessStates = mapOf("sensitive" to FormFieldAccessState.GRANTED)
        )
        assertTrue(result is FormSubmissionPayloadResult.Ready)
        val payload = (result as FormSubmissionPayloadResult.Ready).values
        assertEquals(setOf("show_sensitive", "sensitive"), payload.keys)
    }
}
