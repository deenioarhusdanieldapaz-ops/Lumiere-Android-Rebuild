package app.lumiere.lifemanager.forms.domain

import java.util.Collections
import java.util.LinkedHashMap

sealed interface FormSubmissionPayloadResult {
    data class Ready(
        val session: FormSessionSnapshot,
        val values: Map<String, FormValue?>
    ) : FormSubmissionPayloadResult

    data class Rejected(val reasons: List<String>) : FormSubmissionPayloadResult
}

/**
 * Builds the minimal owner-module payload from the current validated session.
 *
 * Hidden and inaccessible values are excluded. The builder does not authorize access:
 * it consumes owner-supplied access decisions and delegates all validation to the existing
 * FormValidationEngine and FormSessionStateMachine.
 */
object FormSubmissionPayloadBuilder {
    fun build(
        definition: FormDefinition,
        session: FormSessionSnapshot,
        accessStates: Map<String, FormFieldAccessState> = emptyMap(),
        attachmentPolicies: Map<String, FormAttachmentPolicy> = emptyMap(),
        attachmentEvidence: Map<String, FormAttachmentEvidence> = emptyMap()
    ): FormSubmissionPayloadResult {
        val validation = FormValidationEngine.validateSession(
            definition = definition,
            session = session,
            accessStates = accessStates,
            attachmentPolicies = attachmentPolicies,
            attachmentEvidence = attachmentEvidence
        )
        if (validation is FormValidationSessionResult.Rejected) {
            return FormSubmissionPayloadResult.Rejected(validation.reasons)
        }

        val completed = validation as FormValidationSessionResult.Completed
        if (completed.issues.isNotEmpty() ||
            completed.session.status != FormSessionStatus.READY_TO_SUBMIT
        ) {
            return FormSubmissionPayloadResult.Rejected(
                listOf("FORM_NOT_READY_TO_SUBMIT")
            )
        }

        val checked = FormDefinitionValidator.validateAndSnapshot(definition)
        if (checked is FormDefinitionValidation.Invalid) {
            return FormSubmissionPayloadResult.Rejected(checked.reasons)
        }
        val safeDefinition = (checked as FormDefinitionValidation.Valid).snapshot
        val inaccessibleIds = safeDefinition.fields.filter { field ->
            val access = accessStates[field.fieldId]
            access == FormFieldAccessState.DENIED ||
                access == FormFieldAccessState.UNAVAILABLE ||
                (access == null && field.classification in
                    setOf(FormPrivacyLevel.L2, FormPrivacyLevel.L3))
        }.map { it.fieldId }.toSet()

        // Inaccessible values cannot influence visibility of other fields.
        val visibilityValues = session.values.filterKeys { it !in inaccessibleIds }
        val visibleIds = safeDefinition.visibleFieldIds(visibilityValues)
        val payload = LinkedHashMap<String, FormValue?>()
        safeDefinition.fields.forEach { field ->
            if (field.fieldId in visibleIds) {
                if (field.fieldId in inaccessibleIds) {
                    return FormSubmissionPayloadResult.Rejected(
                        listOf("FIELD_ACCESS_NOT_CONFIRMED")
                    )
                }
                payload[field.fieldId] = session.values[field.fieldId]
            }
        }

        return FormSubmissionPayloadResult.Ready(
            session = completed.session,
            values = Collections.unmodifiableMap(payload)
        )
    }
}
