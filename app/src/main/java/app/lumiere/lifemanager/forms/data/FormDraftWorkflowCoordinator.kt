package app.lumiere.lifemanager.forms.data

import app.lumiere.lifemanager.forms.domain.FormDefinition
import app.lumiere.lifemanager.forms.domain.FormDefinitionValidation
import app.lumiere.lifemanager.forms.domain.FormDefinitionValidator
import app.lumiere.lifemanager.forms.domain.FormMode
import app.lumiere.lifemanager.forms.domain.FormModeSelection
import app.lumiere.lifemanager.forms.domain.FormModeSelector
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.forms.domain.FormSessionCreation
import app.lumiere.lifemanager.forms.domain.FormSessionSnapshot
import app.lumiere.lifemanager.forms.domain.FormSessionStateMachine
import app.lumiere.lifemanager.forms.domain.FormSessionStatus

sealed interface FormDraftWorkflowResult {
    data class Saved(val entity: FormDraftEntity) : FormDraftWorkflowResult
    data class Recovered(val session: FormSessionSnapshot) : FormDraftWorkflowResult
    data object Discarded : FormDraftWorkflowResult
    data object NotFound : FormDraftWorkflowResult
    data object Expired : FormDraftWorkflowResult
    data object Submitted : FormDraftWorkflowResult
    data object SecureAccessRequired : FormDraftWorkflowResult
    data object SchemaUnavailable : FormDraftWorkflowResult
    data object Rejected : FormDraftWorkflowResult
}

/**
 * Coordinates draft persistence with the immutable form/session contracts.
 * Draft recovery restores editable values only; prior validation is never trusted.
 * L2/L3 are denied until a trusted per-opening authorization provider is integrated.
 */
class FormDraftWorkflowCoordinator(
    private val repository: FormDraftRepository
) {
    suspend fun save(
        definition: FormDefinition,
        session: FormSessionSnapshot
    ): FormDraftWorkflowResult {
        val safeDefinition = (FormDefinitionValidator.validateAndSnapshot(definition)
            as? FormDefinitionValidation.Valid)?.snapshot
            ?: return FormDraftWorkflowResult.Rejected

        if (!matches(safeDefinition, session) ||
            session.status !in setOf(
                FormSessionStatus.EDITING,
                FormSessionStatus.VALIDATION_FAILED
            )
        ) return FormDraftWorkflowResult.Rejected

        val selectedMode = (FormModeSelector.select(safeDefinition)
            as? FormModeSelection.Selected)?.mode
            ?: return FormDraftWorkflowResult.Rejected
        if (session.mode != selectedMode) return FormDraftWorkflowResult.Rejected

        val privacy = mostRestrictivePrivacy(safeDefinition)
        if (privacy == FormPrivacyLevel.L2 || privacy == FormPrivacyLevel.L3) {
            return FormDraftWorkflowResult.SecureAccessRequired
        }

        val payload = FormDraftPayload(
            currentSectionIndex = session.currentSectionIndex,
            sessionStatus = session.status.name,
            values = session.values,
            validatedSectionIndexes = session.validatedSectionIndexes
        )

        val entity = repository.saveDraft(
            moduleId = safeDefinition.moduleId,
            formId = safeDefinition.formId,
            schemaVersion = safeDefinition.schemaVersion,
            mode = session.mode,
            privacyLevel = privacy,
            payload = payload
        )
        return FormDraftWorkflowResult.Saved(entity)
    }

    suspend fun recover(
        definition: FormDefinition,
        draftId: String
    ): FormDraftWorkflowResult {
        val safeDefinition = (FormDefinitionValidator.validateAndSnapshot(definition)
            as? FormDefinitionValidation.Valid)?.snapshot
            ?: return FormDraftWorkflowResult.Rejected

        val created = FormSessionStateMachine.create(safeDefinition)
        val initial = (created as? FormSessionCreation.Created)?.session
            ?: return FormDraftWorkflowResult.Rejected

        val loaded = repository.loadDraft(
            draftId = draftId,
            moduleId = safeDefinition.moduleId,
            formId = safeDefinition.formId,
            expectedSchemaVersion = safeDefinition.schemaVersion
        )

        if (loaded !is FormDraftLoadResult.Available) {
            return when (loaded) {
                FormDraftLoadResult.NotFound -> FormDraftWorkflowResult.NotFound
                FormDraftLoadResult.Expired -> FormDraftWorkflowResult.Expired
                FormDraftLoadResult.Submitted -> FormDraftWorkflowResult.Submitted
                FormDraftLoadResult.SchemaUnavailable -> FormDraftWorkflowResult.SchemaUnavailable
                is FormDraftLoadResult.Available -> error("Unreachable")
            }
        }

        val entity = loaded.entity
        val privacy = runCatching { FormPrivacyLevel.valueOf(entity.privacyLevel) }
            .getOrNull() ?: return FormDraftWorkflowResult.SchemaUnavailable
        if (privacy == FormPrivacyLevel.L2 || privacy == FormPrivacyLevel.L3) {
            return FormDraftWorkflowResult.SecureAccessRequired
        }
        if (privacy != mostRestrictivePrivacy(safeDefinition)) {
            return FormDraftWorkflowResult.SchemaUnavailable
        }

        val payload = loaded.payload
        val expectedFieldIds = safeDefinition.fields.map { it.fieldId }.toSet()
        if (payload.unknownFieldValues.isNotEmpty() ||
            payload.values.keys != expectedFieldIds ||
            payload.currentSectionIndex !in 0 until initial.sectionCount
        ) return FormDraftWorkflowResult.SchemaUnavailable

        val storedMode = runCatching { FormMode.valueOf(entity.mode) }.getOrNull()
            ?: return FormDraftWorkflowResult.SchemaUnavailable
        val selectedMode = (FormModeSelector.select(safeDefinition)
            as? FormModeSelection.Selected)?.mode
            ?: return FormDraftWorkflowResult.SchemaUnavailable
        if (storedMode != selectedMode || storedMode != initial.mode) {
            return FormDraftWorkflowResult.SchemaUnavailable
        }

        // The restored session is EDITING, never READY_TO_SUBMIT. All prior
        // section-validation receipts are discarded and must be produced again.
        val restored = FormSessionSnapshot(
            formId = initial.formId,
            moduleId = initial.moduleId,
            schemaVersion = initial.schemaVersion,
            mode = initial.mode,
            sectionCount = initial.sectionCount,
            status = FormSessionStatus.EDITING,
            currentSectionIndex = payload.currentSectionIndex,
            validatedSectionIndexes = emptySet(),
            values = payload.values,
            issues = emptyList(),
            failureCode = null
        )
        return FormDraftWorkflowResult.Recovered(restored)
    }

    suspend fun discard(
        draftId: String,
        moduleId: String,
        formId: String
    ): FormDraftWorkflowResult =
        if (repository.discardExplicitly(draftId, moduleId, formId)) {
            FormDraftWorkflowResult.Discarded
        } else {
            FormDraftWorkflowResult.NotFound
        }

    private fun matches(
        definition: FormDefinition,
        session: FormSessionSnapshot
    ): Boolean =
        session.formId == definition.formId &&
            session.moduleId == definition.moduleId &&
            session.schemaVersion == definition.schemaVersion &&
            session.values.keys == definition.fields.map { it.fieldId }.toSet() &&
            session.currentSectionIndex in 0 until definition.sections.size

    private fun mostRestrictivePrivacy(definition: FormDefinition): FormPrivacyLevel =
        definition.fields.maxByOrNull { privacyRank(it.classification) }
            ?.classification
            ?: definition.security.defaultClassification

    private fun privacyRank(level: FormPrivacyLevel): Int = when (level) {
        FormPrivacyLevel.L0 -> 0
        FormPrivacyLevel.L1 -> 1
        FormPrivacyLevel.L2 -> 2
        FormPrivacyLevel.L3 -> 3
    }
}
