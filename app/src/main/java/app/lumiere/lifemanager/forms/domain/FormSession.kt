package app.lumiere.lifemanager.forms.domain

import java.util.Collections
import java.util.LinkedHashMap

private val FORM_SESSION_CODE = Regex("[A-Z][A-Z0-9_]{0,63}")
private const val MAX_SESSION_ISSUES = 512
private const val MAX_SESSION_TEXT_CODE_POINTS = 16_384
private const val MAX_SESSION_DECIMAL_LENGTH = 256
private const val MAX_SESSION_SELECTION_ITEMS = 128
private const val MAX_SESSION_REFERENCE_LENGTH = 256
private val FORM_SESSION_VALUE_ID = Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")

private fun isBoundedSessionValue(value: FormValue?): Boolean = when (value) {
    null, is FormValue.Integer, is FormValue.BooleanValue -> true
    is FormValue.Text ->
        value.value.codePointCount(0, value.value.length) <= MAX_SESSION_TEXT_CODE_POINTS
    is FormValue.Decimal ->
        value.exactValue.length <= MAX_SESSION_DECIMAL_LENGTH &&
            runCatching { java.math.BigDecimal(value.exactValue) }.isSuccess
    is FormValue.DateValue -> value.isoDate.length <= 64
    is FormValue.TimeValue -> value.isoTime.length <= 64
    is FormValue.DateTimeValue -> value.isoDateTime.length <= 64
    is FormValue.DateTimeIntervalValue ->
        value.start.length <= 64 && value.end.length <= 64
    is FormValue.DurationValue ->
        value.seconds >= 0 && value.nanos in 0..999_999_999
    is FormValue.FrequencyValue -> value.intervalCount > 0
    is FormValue.Selection ->
        value.selectedIds.size <= MAX_SESSION_SELECTION_ITEMS &&
            value.selectedIds.all(FORM_SESSION_VALUE_ID::matches) &&
            value.selectedIds.distinct().size == value.selectedIds.size
    is FormValue.Reference ->
        FORM_SESSION_VALUE_ID.matches(value.providerId) &&
            FORM_SESSION_VALUE_ID.matches(value.referenceType) &&
            value.referenceId.isNotBlank() &&
            value.referenceId.length <= MAX_SESSION_REFERENCE_LENGTH
}

/**
 * Tracks the durable submission independently from visual/access status. This is necessary
 * when access is revoked while the owning module still has an operation in flight.
 */
enum class FormSubmissionOutcome {
    NONE,
    IN_FLIGHT,
    PERSISTED,
    FAILED,
    CONFLICT
}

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
    val submissionOutcome: FormSubmissionOutcome = FormSubmissionOutcome.NONE,
    val accessDeniedCode: String? = null,
    val currentSectionIndex: Int,
    validatedSectionIndexes: Set<Int> = emptySet(),
    values: Map<String, FormValue?>,
    issues: List<FormSessionIssue>,
    val failureCode: String? = null
) {
    val values: Map<String, FormValue?> = freezeValues(values)
    val issues: List<FormSessionIssue> =
        Collections.unmodifiableList(ArrayList(issues))
    val validatedSectionIndexes: Set<Int> =
        Collections.unmodifiableSet(LinkedHashSet(validatedSectionIndexes))

    internal fun changed(
        status: FormSessionStatus = this.status,
        submissionOutcome: FormSubmissionOutcome = this.submissionOutcome,
        accessDeniedCode: String? = this.accessDeniedCode,
        currentSectionIndex: Int = this.currentSectionIndex,
        validatedSectionIndexes: Set<Int> = this.validatedSectionIndexes,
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
        submissionOutcome = submissionOutcome,
        accessDeniedCode = accessDeniedCode,
        currentSectionIndex = currentSectionIndex,
        validatedSectionIndexes = validatedSectionIndexes,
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
        val issues: List<FormSessionIssue>,
        val validatedSectionIndex: Int? = null,
        val isFinalStep: Boolean = true,
        internal val validationReceipt: Any? = null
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
                } else if (!isBoundedSessionValue(event.value)) {
                    reject("FIELD_VALUE_OUT_OF_BOUNDS")
                } else {
                    val updatedValues = LinkedHashMap(session.values)
                    updatedValues[event.fieldId] = event.value
                    accept(
                        session.changed(
                            status = FormSessionStatus.EDITING,
                            values = updatedValues,
                            validatedSectionIndexes = emptySet(),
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
                } else if (event.index == session.currentSectionIndex + 1 &&
                    session.currentSectionIndex !in session.validatedSectionIndexes
                ) {
                    reject("CURRENT_SECTION_NOT_VALIDATED")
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
                        } else if (issueSnapshot.isEmpty() &&
                            !FormValidationEngine.isTrustedValidationReceipt(event.validationReceipt)
                        ) {
                            reject("UNTRUSTED_VALIDATION_RESULT")
                        } else if (session.mode == FormMode.MULTI_STEP &&
                            (event.validatedSectionIndex != session.currentSectionIndex ||
                                event.isFinalStep != (session.currentSectionIndex == session.sectionCount - 1))
                        ) {
                            reject("INVALID_MULTI_STEP_VALIDATION_RESULT")
                        } else if (session.mode != FormMode.MULTI_STEP &&
                            (event.validatedSectionIndex != null || !event.isFinalStep)
                        ) {
                            reject("SECTION_VALIDATION_NOT_APPLICABLE")
                        } else {
                            val issues = Collections.unmodifiableList(issueSnapshot)
                            val validatedSections = LinkedHashSet(session.validatedSectionIndexes)
                            if (session.mode == FormMode.MULTI_STEP) {
                                if (issues.isEmpty()) {
                                    validatedSections += session.currentSectionIndex
                                } else {
                                    validatedSections -= session.currentSectionIndex
                                }
                            }
                            val allSectionsValidated = session.mode != FormMode.MULTI_STEP ||
                                (0 until session.sectionCount).all { it in validatedSections }
                            accept(
                                session.changed(
                                    status = when {
                                        issues.isNotEmpty() -> FormSessionStatus.VALIDATION_FAILED
                                        session.mode == FormMode.MULTI_STEP &&
                                            (!event.isFinalStep || !allSectionsValidated) ->
                                            FormSessionStatus.EDITING
                                        else -> FormSessionStatus.READY_TO_SUBMIT
                                    },
                                    validatedSectionIndexes = validatedSections,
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
                    accept(
                        session.changed(
                            status = FormSessionStatus.SUBMITTING,
                            submissionOutcome = FormSubmissionOutcome.IN_FLIGHT
                        )
                    )
                }
            }

            FormSessionEvent.PersistenceConfirmed -> {
                if (!session.hasSubmissionInFlight()) {
                    reject("PERSISTENCE_CONFIRMATION_NOT_EXPECTED")
                } else {
                    val accessWasRevoked = session.status == FormSessionStatus.ACCESS_DENIED
                    accept(
                        session.changed(
                            status = if (accessWasRevoked) {
                                FormSessionStatus.ACCESS_DENIED
                            } else {
                                FormSessionStatus.SUBMITTED
                            },
                            submissionOutcome = FormSubmissionOutcome.PERSISTED
                        )
                    )
                }
            }

            is FormSessionEvent.SubmissionFailed -> {
                if (!session.hasSubmissionInFlight() ||
                    !FORM_SESSION_CODE.matches(event.code)
                ) {
                    reject("INVALID_SUBMISSION_FAILURE")
                } else {
                    val accessWasRevoked = session.status == FormSessionStatus.ACCESS_DENIED
                    accept(
                        session.changed(
                            status = if (accessWasRevoked) {
                                FormSessionStatus.ACCESS_DENIED
                            } else {
                                FormSessionStatus.SUBMISSION_FAILED
                            },
                            submissionOutcome = FormSubmissionOutcome.FAILED,
                            failureCode = event.code
                        )
                    )
                }
            }

            is FormSessionEvent.ConflictDetected -> {
                if (!session.hasSubmissionInFlight() ||
                    !FORM_SESSION_CODE.matches(event.code)
                ) {
                    reject("INVALID_CONFLICT")
                } else {
                    val accessWasRevoked = session.status == FormSessionStatus.ACCESS_DENIED
                    accept(
                        session.changed(
                            status = if (accessWasRevoked) {
                                FormSessionStatus.ACCESS_DENIED
                            } else {
                                FormSessionStatus.CONFLICT
                            },
                            submissionOutcome = FormSubmissionOutcome.CONFLICT,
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
                            accessDeniedCode = event.code,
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
                    session.submissionOutcome == FormSubmissionOutcome.IN_FLIGHT
                ) {
                    reject("CANCELLATION_NOT_ALLOWED")
                } else {
                    accept(session.changed(status = FormSessionStatus.CANCELLED))
                }
            }
        }
    }

    private fun FormSessionSnapshot.hasSubmissionInFlight(): Boolean =
        submissionOutcome == FormSubmissionOutcome.IN_FLIGHT &&
            status in setOf(FormSessionStatus.SUBMITTING, FormSessionStatus.ACCESS_DENIED)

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
        FormSessionStatus.READY_TO_SUBMIT,
        FormSessionStatus.VALIDATION_FAILED,
        FormSessionStatus.SUBMISSION_FAILED
    )

    private val TERMINAL_STATUSES = setOf(
        FormSessionStatus.SUBMITTED,
        FormSessionStatus.CANCELLED
    )
}
