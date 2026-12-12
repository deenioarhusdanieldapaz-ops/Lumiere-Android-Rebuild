package app.lumiere.lifemanager.forms

import app.lumiere.lifemanager.forms.domain.FormDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldType
import app.lumiere.lifemanager.forms.domain.FormMode
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.forms.domain.FormSectionDefinition
import app.lumiere.lifemanager.forms.domain.FormSecurityPolicy
import app.lumiere.lifemanager.forms.domain.FormSessionCreation
import app.lumiere.lifemanager.forms.domain.FormSessionEvent
import app.lumiere.lifemanager.forms.domain.FormSessionIssue
import app.lumiere.lifemanager.forms.domain.FormSessionStateMachine
import app.lumiere.lifemanager.forms.domain.FormSessionStatus
import app.lumiere.lifemanager.forms.domain.FormSubmissionOutcome
import app.lumiere.lifemanager.forms.domain.FormSessionTransition
import app.lumiere.lifemanager.forms.domain.FormSubmissionMode
import app.lumiere.lifemanager.forms.domain.FormSubmissionPolicy
import app.lumiere.lifemanager.forms.domain.FormValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FormSessionStateMachineTest {
    private fun definition(
        sections: List<FormSectionDefinition> = listOf(
            FormSectionDefinition("main", "Principal", 0)
        ),
        fields: List<FormFieldDefinition> = listOf(
            FormFieldDefinition(
                fieldId = "name",
                sectionId = sections.first().sectionId,
                type = FormFieldType.SHORT_TEXT,
                label = "Nome",
                classification = FormPrivacyLevel.L1,
                initialValue = FormValue.Text("Inicial")
            )
        )
    ) = FormDefinition(
        formId = "profile.edit",
        moduleId = "profile",
        schemaVersion = 1,
        modePolicy = app.lumiere.lifemanager.forms.domain.FormModePolicy.AUTOMATIC,
        title = "Editar perfil",
        sections = sections,
        fields = fields,
        validationRules = emptyList(),
        security = FormSecurityPolicy(defaultClassification = FormPrivacyLevel.L1),
        submissionPolicy = FormSubmissionPolicy(
            mode = FormSubmissionMode.STRICT,
            purpose = "Atualizar perfil"
        )
    )

    private fun created(value: FormDefinition = definition()) =
        (FormSessionStateMachine.create(value) as FormSessionCreation.Created).session

    private fun initialized(value: FormDefinition = definition()) =
        accepted(
            created(value),
            FormSessionEvent.InitializationCompleted
        )

    private fun accepted(
        session: app.lumiere.lifemanager.forms.domain.FormSessionSnapshot,
        event: FormSessionEvent
    ) = (FormSessionStateMachine.transition(session, event) as FormSessionTransition.Accepted).session

    private fun rejected(
        session: app.lumiere.lifemanager.forms.domain.FormSessionSnapshot,
        event: FormSessionEvent,
        reason: String
    ) {
        val result = FormSessionStateMachine.transition(session, event)
        assertTrue(result is FormSessionTransition.Rejected)
        assertEquals(reason, (result as FormSessionTransition.Rejected).reason)
    }

    private fun readyToSubmit(session: app.lumiere.lifemanager.forms.domain.FormSessionSnapshot) =
        accepted(
            accepted(session, FormSessionEvent.ValidationStarted),
            FormSessionEvent.ValidationFinished(emptyList())
        )

    @Test
    fun creationStartsInitializingWithImmutableInitialValues() {
        val session = created()
        assertEquals(FormSessionStatus.INITIALIZING, session.status)
        assertEquals(FormValue.Text("Inicial"), session.values["name"])
        try {
            (session.values as MutableMap<String, FormValue?>).clear()
            fail("A sessão permitiu alterar os valores.")
        } catch (_: UnsupportedOperationException) {
            // Expected: the session snapshot is immutable.
        }
    }

    @Test
    fun initializationMovesSessionIntoEditing() {
        assertEquals(FormSessionStatus.EDITING, initialized().status)
    }

    @Test
    fun fieldChangesPreserveOtherValuesAndReturnToEditing() {
        val editing = initialized()
        val changed = accepted(
            editing,
            FormSessionEvent.FieldValueChanged("name", FormValue.Text("Novo"))
        )
        assertEquals(FormSessionStatus.EDITING, changed.status)
        assertEquals(FormValue.Text("Novo"), changed.values["name"])
    }

    @Test
    fun unknownFieldCannotBeChanged() {
        rejected(
            initialized(),
            FormSessionEvent.FieldValueChanged("unknown", FormValue.Text("x")),
            "UNKNOWN_FIELD_ID"
        )
    }

    @Test
    fun validationFailureRetainsValuesAndIssues() {
        val editing = accepted(
            initialized(),
            FormSessionEvent.FieldValueChanged("name", FormValue.Text("Valor"))
        )
        val validating = accepted(editing, FormSessionEvent.ValidationStarted)
        val failed = accepted(
            validating,
            FormSessionEvent.ValidationFinished(
                listOf(FormSessionIssue("name", "REQUIRED"))
            )
        )
        assertEquals(FormSessionStatus.VALIDATION_FAILED, failed.status)
        assertEquals(FormValue.Text("Valor"), failed.values["name"])
        assertEquals("REQUIRED", failed.issues.single().code)
    }

    @Test
    fun submissionRequiresSuccessfulValidation() {
        rejected(
            initialized(),
            FormSessionEvent.SubmissionStarted,
            "SUBMISSION_REQUIRES_VALIDATED_SESSION"
        )
    }

    @Test
    fun submittedStateRequiresExplicitPersistenceConfirmation() {
        val ready = readyToSubmit(initialized())
        val submitting = accepted(ready, FormSessionEvent.SubmissionStarted)
        assertEquals(FormSessionStatus.SUBMITTING, submitting.status)
        assertEquals(
            FormSessionStatus.SUBMITTED,
            accepted(submitting, FormSessionEvent.PersistenceConfirmed).status
        )
        rejected(
            ready,
            FormSessionEvent.PersistenceConfirmed,
            "PERSISTENCE_CONFIRMATION_NOT_EXPECTED"
        )
    }

    @Test
    fun submissionFailureRetainsValuesAndCanResumeEditing() {
        val ready = readyToSubmit(initialized())
        val submitting = accepted(ready, FormSessionEvent.SubmissionStarted)
        val failed = accepted(
            submitting,
            FormSessionEvent.SubmissionFailed("MODULE_WRITE_FAILED")
        )
        assertEquals(FormSessionStatus.SUBMISSION_FAILED, failed.status)
        assertEquals(FormValue.Text("Inicial"), failed.values["name"])
        val resumed = accepted(failed, FormSessionEvent.ResumeEditing)
        assertEquals(FormSessionStatus.EDITING, resumed.status)
        assertEquals(FormValue.Text("Inicial"), resumed.values["name"])
    }

    @Test
    fun conflictAndAccessDeniedAreExplicitRecoverableStates() {
        val ready = readyToSubmit(initialized())
        val conflict = accepted(
            accepted(ready, FormSessionEvent.SubmissionStarted),
            FormSessionEvent.ConflictDetected("REVISION_CHANGED")
        )
        assertEquals(FormSessionStatus.CONFLICT, conflict.status)
        val denied = accepted(
            initialized(),
            FormSessionEvent.AccessDenied("PERMISSION_REQUIRED")
        )
        assertEquals(FormSessionStatus.ACCESS_DENIED, denied.status)
        rejected(
            denied,
            FormSessionEvent.ResumeEditing,
            "SESSION_CANNOT_RESUME"
        )
        rejected(
            conflict,
            FormSessionEvent.ResumeEditing,
            "SESSION_CANNOT_RESUME"
        )
    }

    @Test
    fun accessCanBeDeniedWhileSubmissionIsInFlight() {
        val submitting = accepted(
            readyToSubmit(initialized()),
            FormSessionEvent.SubmissionStarted
        )
        val denied = accepted(
            submitting,
            FormSessionEvent.AccessDenied("AUTHORIZATION_REVOKED")
        )
        assertEquals(FormSessionStatus.ACCESS_DENIED, denied.status)
        assertEquals("AUTHORIZATION_REVOKED", denied.failureCode)
    }

    @Test
    fun persistenceOutcomeIsRecordedAfterAccessIsRevoked() {
        val submitting = accepted(
            readyToSubmit(initialized()),
            FormSessionEvent.SubmissionStarted
        )
        val denied = accepted(
            submitting,
            FormSessionEvent.AccessDenied("AUTHORIZATION_REVOKED")
        )
        assertEquals(FormSubmissionOutcome.IN_FLIGHT, denied.submissionOutcome)
        assertEquals("AUTHORIZATION_REVOKED", denied.accessDeniedCode)

        val completed = accepted(denied, FormSessionEvent.PersistenceConfirmed)
        assertEquals(FormSessionStatus.ACCESS_DENIED, completed.status)
        assertEquals(FormSubmissionOutcome.PERSISTED, completed.submissionOutcome)
        assertEquals("AUTHORIZATION_REVOKED", completed.accessDeniedCode)
        rejected(
            completed,
            FormSessionEvent.PersistenceConfirmed,
            "PERSISTENCE_CONFIRMATION_NOT_EXPECTED"
        )
    }

    @Test
    fun revokedInFlightSubmissionCannotBeCancelledBeforeOutcome() {
        val submitting = accepted(
            readyToSubmit(initialized()),
            FormSessionEvent.SubmissionStarted
        )
        val denied = accepted(
            submitting,
            FormSessionEvent.AccessDenied("AUTHORIZATION_REVOKED")
        )
        rejected(
            denied,
            FormSessionEvent.Cancel,
            "CANCELLATION_NOT_ALLOWED"
        )
    }

    @Test
    fun submissionFailureIsRecordedAfterAccessIsRevoked() {
        val submitting = accepted(
            readyToSubmit(initialized()),
            FormSessionEvent.SubmissionStarted
        )
        val denied = accepted(
            submitting,
            FormSessionEvent.AccessDenied("AUTHORIZATION_REVOKED")
        )
        val failed = accepted(
            denied,
            FormSessionEvent.SubmissionFailed("MODULE_WRITE_FAILED")
        )
        assertEquals(FormSessionStatus.ACCESS_DENIED, failed.status)
        assertEquals(FormSubmissionOutcome.FAILED, failed.submissionOutcome)
        assertEquals("MODULE_WRITE_FAILED", failed.failureCode)
        assertEquals("AUTHORIZATION_REVOKED", failed.accessDeniedCode)
    }

    @Test
    fun conflictIsRecordedAfterAccessIsRevoked() {
        val submitting = accepted(
            readyToSubmit(initialized()),
            FormSessionEvent.SubmissionStarted
        )
        val denied = accepted(
            submitting,
            FormSessionEvent.AccessDenied("AUTHORIZATION_REVOKED")
        )
        val conflict = accepted(
            denied,
            FormSessionEvent.ConflictDetected("REVISION_CHANGED")
        )
        assertEquals(FormSessionStatus.ACCESS_DENIED, conflict.status)
        assertEquals(FormSubmissionOutcome.CONFLICT, conflict.submissionOutcome)
        assertEquals("REVISION_CHANGED", conflict.failureCode)
        assertEquals("AUTHORIZATION_REVOKED", conflict.accessDeniedCode)
    }

    @Test
    fun oversizedTextValueIsRejectedBeforeSnapshotting() {
        val oversized = FormValue.Text("x".repeat(16_385))
        rejected(
            initialized(),
            FormSessionEvent.FieldValueChanged("name", oversized),
            "FIELD_VALUE_OUT_OF_BOUNDS"
        )
    }

    @Test
    fun oversizedSelectionIsRejectedBeforeSnapshotting() {
        val oversized = FormValue.Selection(
            List(129) { index -> "option_$index" }
        )
        rejected(
            initialized(),
            FormSessionEvent.FieldValueChanged("name", oversized),
            "FIELD_VALUE_OUT_OF_BOUNDS"
        )
    }

    @Test
    fun duplicateSelectionIdentifiersAreRejected() {
        val duplicate = FormValue.Selection(listOf("option_a", "option_a"))
        rejected(
            initialized(),
            FormSessionEvent.FieldValueChanged("name", duplicate),
            "FIELD_VALUE_OUT_OF_BOUNDS"
        )
    }

    @Test
    fun multiStepNavigationUsesDeclaredSectionBoundsAndPreservesValues() {
        val sections = listOf(
            FormSectionDefinition("one", "Um", 0),
            FormSectionDefinition("two", "Dois", 1),
            FormSectionDefinition("three", "Três", 2)
        )
        val fields = sections.mapIndexed { index, section ->
            FormFieldDefinition(
                fieldId = "field_$index",
                sectionId = section.sectionId,
                type = FormFieldType.SHORT_TEXT,
                label = "Campo $index",
                classification = FormPrivacyLevel.L1
            )
        }
        val session = initialized(definition(sections, fields))
        assertEquals(FormMode.MULTI_STEP, session.mode)
        val changed = accepted(
            session,
            FormSessionEvent.FieldValueChanged("field_0", FormValue.Text("Guardado"))
        )
        rejected(
            changed,
            FormSessionEvent.SectionSelected(1),
            "CURRENT_SECTION_NOT_VALIDATED"
        )
        val firstValidation = accepted(changed, FormSessionEvent.ValidationStarted)
        val firstValidated = accepted(
            firstValidation,
            FormSessionEvent.ValidationFinished(
                issues = emptyList(),
                validatedSectionIndex = 0,
                isFinalStep = false
            )
        )
        assertEquals(FormSessionStatus.EDITING, firstValidated.status)
        val firstNext = accepted(firstValidated, FormSessionEvent.SectionSelected(1))
        val secondValidation = accepted(firstNext, FormSessionEvent.ValidationStarted)
        val secondValidated = accepted(
            secondValidation,
            FormSessionEvent.ValidationFinished(
                issues = emptyList(),
                validatedSectionIndex = 1,
                isFinalStep = false
            )
        )
        val next = accepted(secondValidated, FormSessionEvent.SectionSelected(2))
        assertEquals(2, next.currentSectionIndex)
        assertEquals(FormValue.Text("Guardado"), next.values["field_0"])
        rejected(
            next,
            FormSessionEvent.SectionSelected(3),
            "SECTION_INDEX_OUT_OF_RANGE"
        )
        rejected(
            changed,
            FormSessionEvent.SectionSelected(2),
            "SECTION_FORWARD_SKIP_NOT_ALLOWED"
        )
    }

    @Test
    fun finalStepCannotBecomeReadyWhenEarlierStepWasInvalidated() {
        val sections = listOf(
            FormSectionDefinition("one", "Um", 0),
            FormSectionDefinition("two", "Dois", 1),
            FormSectionDefinition("three", "Três", 2)
        )
        val fields = sections.mapIndexed { index, section ->
            FormFieldDefinition(
                fieldId = "field_$index",
                sectionId = section.sectionId,
                type = FormFieldType.SHORT_TEXT,
                label = "Campo $index",
                classification = FormPrivacyLevel.L1
            )
        }
        var session = initialized(definition(sections, fields))
        for (index in 0..2) {
            val validating = accepted(session, FormSessionEvent.ValidationStarted)
            session = accepted(
                validating,
                FormSessionEvent.ValidationFinished(
                    emptyList(),
                    validatedSectionIndex = index,
                    isFinalStep = index == 2
                )
            )
            if (index < 2) {
                session = accepted(session, FormSessionEvent.SectionSelected(index + 1))
            }
        }
        assertEquals(FormSessionStatus.READY_TO_SUBMIT, session.status)
        val editedEarlierField = accepted(
            session,
            FormSessionEvent.FieldValueChanged("field_0", FormValue.Text("Alterado"))
        )
        val revalidatedFinal = accepted(
            accepted(editedEarlierField, FormSessionEvent.ValidationStarted),
            FormSessionEvent.ValidationFinished(
                emptyList(),
                validatedSectionIndex = 2,
                isFinalStep = true
            )
        )
        assertEquals(FormSessionStatus.EDITING, revalidatedFinal.status)
        rejected(
            revalidatedFinal,
            FormSessionEvent.SubmissionStarted,
            "SUBMISSION_REQUIRES_VALIDATED_SESSION"
        )
    }

    @Test
    fun editingAnyFieldInvalidatesPreviouslyValidatedSections() {
        val sections = listOf(
            FormSectionDefinition("one", "Um", 0),
            FormSectionDefinition("two", "Dois", 1),
            FormSectionDefinition("three", "Três", 2)
        )
        val fields = sections.mapIndexed { index, section ->
            FormFieldDefinition(
                fieldId = "field_$index",
                sectionId = section.sectionId,
                type = FormFieldType.SHORT_TEXT,
                label = "Campo $index",
                classification = FormPrivacyLevel.L1
            )
        }
        val session = initialized(definition(sections, fields))
        val validating = accepted(session, FormSessionEvent.ValidationStarted)
        val validated = accepted(
            validating,
            FormSessionEvent.ValidationFinished(emptyList(), validatedSectionIndex = 0, isFinalStep = false)
        )
        val next = accepted(validated, FormSessionEvent.SectionSelected(1))
        val edited = accepted(
            next,
            FormSessionEvent.FieldValueChanged("field_1", FormValue.Text("Alterado"))
        )
        assertTrue(edited.validatedSectionIndexes.isEmpty())
        rejected(
            edited,
            FormSessionEvent.SectionSelected(2),
            "CURRENT_SECTION_NOT_VALIDATED"
        )
    }

    @Test
    fun quickAndFullFormsCannotUseMultiStepSectionNavigation() {
        rejected(
            initialized(),
            FormSessionEvent.SectionSelected(0),
            "SECTION_NAVIGATION_REQUIRES_MULTI_STEP"
        )
    }

    @Test
    fun submittingSessionCannotBeCancelled() {
        val submitting = accepted(
            readyToSubmit(initialized()),
            FormSessionEvent.SubmissionStarted
        )
        rejected(
            submitting,
            FormSessionEvent.Cancel,
            "CANCELLATION_NOT_ALLOWED"
        )
    }

    @Test
    fun cancellationIsTerminal() {
        val cancelled = accepted(initialized(), FormSessionEvent.Cancel)
        assertEquals(FormSessionStatus.CANCELLED, cancelled.status)
        rejected(
            cancelled,
            FormSessionEvent.ResumeEditing,
            "SESSION_CANNOT_RESUME"
        )
    }

    @Test
    fun invalidDefinitionCannotCreateSession() {
        val invalid = definition().copy(fields = emptyList())
        assertTrue(FormSessionStateMachine.create(invalid) is FormSessionCreation.Rejected)
    }

    @Test
    fun oversizedValidationIssueListIsRejectedBeforeSnapshotting() {
        val validating = accepted(initialized(), FormSessionEvent.ValidationStarted)
        val tooMany = List(513) { index ->
            FormSessionIssue("name", "ISSUE_$index")
        }
        rejected(
            validating,
            FormSessionEvent.ValidationFinished(tooMany),
            "TOO_MANY_VALIDATION_ISSUES"
        )
    }

    @Test
    fun duplicateValidationIssuesAreRejected() {
        val validating = accepted(initialized(), FormSessionEvent.ValidationStarted)
        val duplicate = FormSessionIssue("name", "REQUIRED")
        rejected(
            validating,
            FormSessionEvent.ValidationFinished(listOf(duplicate, duplicate)),
            "INVALID_VALIDATION_ISSUES"
        )
    }
}