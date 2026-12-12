package app.lumiere.lifemanager.forms.domain

import java.util.Collections
import java.util.LinkedHashMap

private val FORM_SESSION_CODE = Regex("[A-Z][A-Z0-9_]{0,63}")
private const val MAX_SESSION_ISSUES = 512

enum class FormSessionStatus {
    INITIALIZING,
    EDITING,
    VALIDATING,
    READY_TO_SUBMIT,
    SUBMITTING,
    SUBMITTED,
    VALIDATION_FAILED,
    SUBMISSION_FAILED,
    CONFLICT,
    ACCESS_DENIED,
    CANCELLED
}

/** Validation diagnostics contain identifiers and codes only, never submitted values. */
data class FormSessionIssue(
    val fieldId: String?,
    val code: String
)

class FormSessionSnapshot internal constructor(
    val formId: String,
    val moduleId: String,
    val schemaVersion: Int,
    val mode: FormMode,
    val sectionCount: Int,
    val status: FormSessionStatus,
    val currentSectionIndex: Int,
    values: Map<String, FormValue?>,
    issues: List<FormSessionIssue>,
    val failureCode: String? = null
) {
    val values: Map<String, FormValue?> = freezeValues(values)
    val issues: List<FormSessionIssue> =
        Collections.unmodifiableList(ArrayList(issues))

    internal fun changed(
        status: FormSessionStatus = this.status,
        currentSectionIndex: Int = this.currentSectionIndex,
        values: Map<String, FormValue?> = this.values,
        issues: List<FormSessionIssue> = this.issues,
        failureCode: String? = this.failureCode
    ) = FormSessionSnapshot(
        formId = formId,
        moduleId = moduleId,
        schemaVersion = schemaVersion,
        mode = mode,
        sectionCount = sectionCount,
        status = status,
        currentSectionIndex = currentSectionIndex,
        values = values,
        issues = issues,
        failureCode = failureCode
    )

    private companion object {
        fun freezeValues(source: Map<String, FormValue?>): Map<String, FormValue?> {
            val copy = LinkedHashMap<String, FormValue?>()
            source.forEach { (fieldId, value) ->
                copy[fieldId] = when (value) {
                    is FormValue.Selection -> value.copy(
                        selectedIds = Collections.unmodifiableList(
                            ArrayList(value.selectedIds)
                        )
                    )
                    else -> value
                }
            }
            return Collections.unmodifiableMap(copy)
        }
    }
}

sealed interface FormSessionCreation {
    data class Created(val session: FormSessionSnapshot) : FormSessionCreation
    data class Rejected(val reasons: List<String>) : FormSessionCreation
}

sealed interface FormSessionEvent {
    data object InitializationCompleted : FormSessionEvent
    data class FieldValueChanged(
        val fieldId: String,
        val value: FormValue?
    ) : FormSessionEvent
    data class SectionSelected(val index: Int) : FormSessionEvent
    data object ValidationStarted : FormSessionEvent
    data class ValidationFinished(
        val issues: List<FormSessionIssue>
    ) : FormSessionEvent
    data object SubmissionStarted : FormSessionEvent
    /** This event is accepted only after the owning module confirms durable persistence. */
    data object PersistenceConfirmed : FormSessionEvent
    data class SubmissionFailed(val code: String) : FormSessionEvent
    data class ConflictDetected(val code: String) : FormSessionEvent
    data class AccessDenied(val code: String) : FormSessionEvent
    data object ResumeEditing : FormSessionEvent
    data object Cancel : FormSessionEvent
}

sealed interface FormSessionTransition {
    data class Accepted(val session: FormSessionSnapshot) : FormSessionTransition
    data class Rejected(val reason: String) : FormSessionTransition
}

/**
 * Pure form-session reducer. It does not persist, authorize, execute module operations,
 * or infer that a submission succeeded. The owning module must confirm persistence.
 */
object FormSessionStateMachine {
    fun create(definition: FormDefinition): FormSessionCreation {
        val validated = FormDefinitionValidator.validateAndSnapshot(definition)
        if (validated is FormDefinitionValidation.Invalid) {
            return FormSessionCreation.Rejected(validated.reasons)
        }
        val snapshot = (validated as FormDefinitionValidation.Valid).snapshot
        val selectedMode = FormModeSelector.select(snapshot)
        if (selectedMode is FormModeSelection.Rejected) {
            return FormSessionCreation.Rejected(selectedMode.reasons)
        }
        val mode = (selectedMode as FormModeSelection.Selected).mode
        val initialValues = snapshot.fields.associate { it.fieldId to it.initialValue }
        return FormSessionCreation.Created(
            FormSessionSnapshot(
                formId = snapshot.formId,
                moduleId = snapshot.moduleId,
                schemaVersion = snapshot.schemaVersion,
                mode = mode,
                sectionCount = snapshot.sections.size,
                status = FormSessionStatus.INITIALIZING,
                currentSectionIndex = 0,
                values = initialValues,
                issues = emptyList()
            )
        )
    }

    fun transition(
        session: FormSessionSnapshot,
        event: FormSessionEvent
    ): FormSessionTransition {
        fun reject(reason: String) = FormSessionTransition.Rejected(reason)
        fun accept(updated: FormSessionSnapshot) = FormSessionTransition.Accepted(updated)

        return when (event) {
            FormSessionEvent.InitializationCompleted -> {
                if (session.status != FormSessionStatus.INITIALIZING) {
                    reject("INITIALIZATION_NOT_ALLOWED")
                } else {
                    accept(session.changed(status = FormSessionStatus.EDITING))
                }
            }

            is FormSessionEvent.FieldValueChanged -> {
                if (session.status !in EDITABLE_STATUSES) {
                    reject("FIELD_EDIT_NOT_ALLOWED")
                } else if (event.fieldId !in session.values) {
                    reject("UNKNOWN_FIELD_ID")
                } else {
                    val updatedValues = LinkedHashMap(session.values)
                    updatedValues[event.fieldId] = event.value
                    accept(
                        session.changed(
                            status = FormSessionStatus.EDITING,
                            values = updatedValues,
                            issues = emptyList(),
                            failureCode = null
                        )
                    )
                }
            }

            is FormSessionEvent.SectionSelected -> {
                if (session.mode != FormMode.MULTI_STEP) {
                    reject("SECTION_NAVIGATION_REQUIRES_MULTI_STEP")
                } else if (session.status !in EDITABLE_STATUSES) {
                    reject("SECTION_NAVIGATION_NOT_ALLOWED")
                } else if (event.index !in 0 until session.sectionCount) {
                    reject("SECTION_INDEX_OUT_OF_RANGE")
                } else if (event.index > session.currentSectionIndex + 1) {
                    reject("SECTION_FORWARD_SKIP_NOT_ALLOWED")
                } else {
                    accept(
                        session.changed(
                            status = FormSessionStatus.EDITING,
                            currentSectionIndex = event.index,
                            issues = emptyList(),
                            failureCode = null
                        )
                    )
                }
            }

            FormSessionEvent.ValidationStarted -> {
                if (session.status !in setOf(
                        FormSessionStatus.EDITING,
                        FormSessionStatus.VALIDATION_FAILED,
                        FormSessionStatus.READY_TO_SUBMIT
                    )
                ) {
                    reject("VALIDATION_NOT_ALLOWED")
                } else {
                    accept(
                        session.changed(
                            status = FormSessionStatus.VALIDATING,
                            issues = emptyList(),
                            failureCode = null
                        )
                    )
                }
            }

            is FormSessionEvent.ValidationFinished -> {
                if (session.status != FormSessionStatus.VALIDATING) {
                    reject("VALIDATION_RESULT_NOT_EXPECTED")
                } else {
                    // Bound producer-owned diagnostics before allocating a defensive snapshot.
                    if (event.issues.size > MAX_SESSION_ISSUES) {
                        reject("TOO_MANY_VALIDATION_ISSUES")
                    } else {
                        val issueSnapshot = ArrayList(event.issues)
                        val duplicateIssues = issueSnapshot
                            .map { it.fieldId to it.code }
                            .distinct()
                            .size != issueSnapshot.size
                        if (duplicateIssues || issueSnapshot.any {
                                (it.fieldId != null && it.fieldId !in session.values) ||
                                    !FORM_SESSION_CODE.matches(it.code)
                            }
                        ) {
                            reject("INVALID_VALIDATION_ISSUES")
                        } else {
                            val issues = Collections.unmodifiableList(issueSnapshot)
                            accept(
                                session.changed(
                                    status = if (issues.isEmpty()) {
                                        FormSessionStatus.READY_TO_SUBMIT
                                    } else {
                                        FormSessionStatus.VALIDATION_FAILED
                                    },
                                    issues = issues
                                )
                            )
                        }
                    }
                }
            }

            FormSessionEvent.SubmissionStarted -> {
                if (session.status != FormSessionStatus.READY_TO_SUBMIT) {
                    reject("SUBMISSION_REQUIRES_VALIDATED_SESSION")
                } else {
                    accept(session.changed(status = FormSessionStatus.SUBMITTING))
                }
            }

            FormSessionEvent.PersistenceConfirmed -> {
                if (session.status != FormSessionStatus.SUBMITTING) {
                    reject("PERSISTENCE_CONFIRMATION_NOT_EXPECTED")
                } else {
                    accept(session.changed(status = FormSessionStatus.SUBMITTED))
                }
            }

            is FormSessionEvent.SubmissionFailed -> {
                if (session.status != FormSessionStatus.SUBMITTING ||
                    !FORM_SESSION_CODE.matches(event.code)
                ) {
                    reject("INVALID_SUBMISSION_FAILURE")
                } else {
                    accept(
                        session.changed(
                            status = FormSessionStatus.SUBMISSION_FAILED,
                            failureCode = event.code
                        )
                    )
                }
            }

            is FormSessionEvent.ConflictDetected -> {
                if (session.status != FormSessionStatus.SUBMITTING ||
                    !FORM_SESSION_CODE.matches(event.code)
                ) {
                    reject("INVALID_CONFLICT")
                } else {
                    accept(
                        session.changed(
                            status = FormSessionStatus.CONFLICT,
                            failureCode = event.code
                        )
                    )
                }
            }

            is FormSessionEvent.AccessDenied -> {
                if (session.status !in ACCESS_DENIAL_STATUSES ||
                    !FORM_SESSION_CODE.matches(event.code)
                ) {
                    reject("ACCESS_DENIAL_NOT_ALLOWED")
                } else {
                    accept(
                        session.changed(
                            status = FormSessionStatus.ACCESS_DENIED,
                            failureCode = event.code
                        )
                    )
                }
            }

            FormSessionEvent.ResumeEditing -> {
                if (session.status !in RESUMABLE_STATUSES) {
                    reject("SESSION_CANNOT_RESUME")
                } else {
                    accept(
                        session.changed(
                            status = FormSessionStatus.EDITING,
                            issues = emptyList(),
                            failureCode = null
                        )
                    )
                }
            }

            FormSessionEvent.Cancel -> {
                if (session.status in TERMINAL_STATUSES ||
                    session.status == FormSessionStatus.SUBMITTING
                ) {
                    reject("CANCELLATION_NOT_ALLOWED")
                } else {
                    accept(session.changed(status = FormSessionStatus.CANCELLED))
                }
            }
        }
    }

    private val EDITABLE_STATUSES = setOf(
        FormSessionStatus.EDITING,
        FormSessionStatus.VALIDATION_FAILED,
        FormSessionStatus.READY_TO_SUBMIT
    )

    private val ACCESS_DENIAL_STATUSES = setOf(
        FormSessionStatus.INITIALIZING,
        FormSessionStatus.EDITING,
        FormSessionStatus.VALIDATING,
        FormSessionStatus.READY_TO_SUBMIT,
        FormSessionStatus.SUBMISSION_FAILED,
        FormSessionStatus.CONFLICT,
        FormSessionStatus.SUBMITTING
    )

    private val RESUMABLE_STATUSES = setOf(
        FormSessionStatus.VALIDATION_FAILED,
        FormSessionStatus.SUBMISSION_FAILED
    )

    private val TERMINAL_STATUSES = setOf(
        FormSessionStatus.SUBMITTED,
        FormSessionStatus.CANCELLED
    )
}
