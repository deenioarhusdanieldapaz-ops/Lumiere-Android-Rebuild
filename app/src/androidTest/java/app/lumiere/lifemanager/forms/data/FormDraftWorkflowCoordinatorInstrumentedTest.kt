package app.lumiere.lifemanager.forms.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lumiere.lifemanager.LumiereApplication
import app.lumiere.lifemanager.forms.domain.FormDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldType
import app.lumiere.lifemanager.forms.domain.FormModePolicy
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.forms.domain.FormSectionDefinition
import app.lumiere.lifemanager.forms.domain.FormSecurityPolicy
import app.lumiere.lifemanager.forms.domain.FormSessionCreation
import app.lumiere.lifemanager.forms.domain.FormSessionEvent
import app.lumiere.lifemanager.forms.domain.FormSessionStateMachine
import app.lumiere.lifemanager.forms.domain.FormSessionStatus
import app.lumiere.lifemanager.forms.domain.FormSubmissionMode
import app.lumiere.lifemanager.forms.domain.FormSubmissionPolicy
import app.lumiere.lifemanager.forms.domain.FormSessionTransition
import app.lumiere.lifemanager.forms.domain.FormValue
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FormDraftWorkflowCoordinatorInstrumentedTest {

    private val application: LumiereApplication
        get() = ApplicationProvider.getApplicationContext<Context>()
            .applicationContext as LumiereApplication

    private fun definition(
        schemaVersion: Int = 1,
        classification: FormPrivacyLevel = FormPrivacyLevel.L1
    ) = FormDefinition(
        formId = "draft.workflow",
        moduleId = "forms-test",
        schemaVersion = schemaVersion,
        modePolicy = FormModePolicy.AUTOMATIC,
        title = "Rascunho de teste",
        sections = listOf(FormSectionDefinition("main", "Principal", 0)),
        fields = listOf(
            FormFieldDefinition(
                fieldId = "note",
                sectionId = "main",
                type = FormFieldType.SHORT_TEXT,
                label = "Nota",
                classification = classification,
                initialValue = FormValue.Text("Inicial")
            )
        ),
        validationRules = emptyList(),
        security = FormSecurityPolicy(defaultClassification = classification),
        submissionPolicy = FormSubmissionPolicy(
            mode = FormSubmissionMode.STRICT,
            purpose = "Teste de recuperação de rascunho"
        )
    )

    private fun editing(value: FormDefinition, text: String) =
        (FormSessionStateMachine.create(value) as FormSessionCreation.Created).session.let {
            (FormSessionStateMachine.transition(
                it,
                FormSessionEvent.InitializationCompleted
            ) as FormSessionTransition.Accepted).session
        }.let {
            (FormSessionStateMachine.transition(
                it,
                FormSessionEvent.FieldValueChanged("note", FormValue.Text(text))
            ) as FormSessionTransition.Accepted).session
        }

    @Test
    fun saveAndRecoverPreservesValuesButRequiresRevalidation(): Unit = runBlocking {
        val coordinator = FormDraftWorkflowCoordinator(application.formDraftRepository)
        val form = definition()
        val draftId = "workflow-roundtrip-${UUID.randomUUID()}"

        try {
            val saved = coordinator.save(form, editing(form, "Valor que deve permanecer"))
            assertTrue(saved is FormDraftWorkflowResult.Saved)
            val recovered = coordinator.recover(form, draftId = draftId)

            // Save generates its own identifier; obtain it from the saved result.
            val id = (saved as FormDraftWorkflowResult.Saved).entity.draftId
            val actual = coordinator.recover(form, id)
            assertTrue(recovered is FormDraftWorkflowResult.NotFound)
            assertTrue(actual is FormDraftWorkflowResult.Recovered)
            val session = (actual as FormDraftWorkflowResult.Recovered).session
            assertEquals("Valor que deve permanecer", (session.values["note"] as FormValue.Text).value)
            assertEquals(FormSessionStatus.EDITING, session.status)
            assertTrue(session.validatedSectionIndexes.isEmpty())
            assertTrue(session.issues.isEmpty())
        } finally {
            application.formDraftRepository.discardExplicitly(
                draftId, "forms-test", "draft.workflow"
            )
        }
    }

    @Test
    fun incompatibleSchemaIsNotRecovered(): Unit = runBlocking {
        val coordinator = FormDraftWorkflowCoordinator(application.formDraftRepository)
        val form = definition(schemaVersion = 1)
        val draftId = "workflow-schema-${UUID.randomUUID()}"

        try {
            val saved = application.formDraftRepository.saveDraft(
                draftId = draftId,
                moduleId = "forms-test",
                formId = "draft.workflow",
                schemaVersion = 1,
                mode = app.lumiere.lifemanager.forms.domain.FormMode.QUICK,
                privacyLevel = FormPrivacyLevel.L1,
                payload = FormDraftPayload(
                    currentSectionIndex = 0,
                    sessionStatus = "EDITING",
                    values = mapOf("note" to FormValue.Text("Não migrar automaticamente"))
                ),
                expiresAtEpochMillis = System.currentTimeMillis() + 10 * 60_000L
            )
            assertEquals(draftId, saved.draftId)
            assertTrue(
                coordinator.recover(definition(schemaVersion = 2), draftId) is
                    FormDraftWorkflowResult.SchemaUnavailable
            )
        } finally {
            application.formDraftRepository.discardExplicitly(
                draftId, "forms-test", "draft.workflow"
            )
        }
    }

    @Test
    fun l2AndL3AreBlockedWithoutTrustedAuthorization(): Unit = runBlocking {
        val coordinator = FormDraftWorkflowCoordinator(application.formDraftRepository)

        for (level in listOf(FormPrivacyLevel.L2, FormPrivacyLevel.L3)) {
            val form = definition(classification = level)
            val result = coordinator.save(form, editing(form, "Conteúdo sensível"))
            assertEquals(FormDraftWorkflowResult.SecureAccessRequired, result)
        }
    }
}
