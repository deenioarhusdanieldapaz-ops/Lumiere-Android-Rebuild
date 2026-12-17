package app.lumiere.lifemanager.forms

import app.lumiere.lifemanager.forms.domain.FormDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldFormatting
import app.lumiere.lifemanager.forms.domain.FormFieldSemantics
import app.lumiere.lifemanager.forms.domain.FormOption
import app.lumiere.lifemanager.forms.domain.FormFieldType
import app.lumiere.lifemanager.forms.domain.FormModePolicy
import app.lumiere.lifemanager.forms.domain.FormPrivacyLevel
import app.lumiere.lifemanager.forms.domain.FormRelationalEvaluationResult
import app.lumiere.lifemanager.forms.domain.FormRelationalEvaluationState
import app.lumiere.lifemanager.forms.domain.FormRelationalOperator
import app.lumiere.lifemanager.forms.domain.FormRelationalRule
import app.lumiere.lifemanager.forms.domain.FormSectionDefinition
import app.lumiere.lifemanager.forms.domain.FormSecurityPolicy
import app.lumiere.lifemanager.forms.domain.FormSessionCreation
import app.lumiere.lifemanager.forms.domain.FormSessionEvent
import app.lumiere.lifemanager.forms.domain.FormSessionStateMachine
import app.lumiere.lifemanager.forms.domain.FormSessionStatus
import app.lumiere.lifemanager.forms.domain.FormSubmissionMode
import app.lumiere.lifemanager.forms.domain.FormSubmissionPolicy
import app.lumiere.lifemanager.forms.domain.FormValidationCode
import app.lumiere.lifemanager.forms.domain.FormValidationEngine
import app.lumiere.lifemanager.forms.domain.FormFieldValidationState
import app.lumiere.lifemanager.forms.domain.FormIndividualValidationResult
import app.lumiere.lifemanager.forms.domain.FormValidationResult
import app.lumiere.lifemanager.forms.domain.FormValidationRule
import app.lumiere.lifemanager.forms.domain.FormValidationSessionResult
import app.lumiere.lifemanager.forms.domain.FormValue
import app.lumiere.lifemanager.forms.domain.FormVisibilityOperator
import app.lumiere.lifemanager.forms.domain.FormVisibilityRule
import app.lumiere.lifemanager.forms.domain.submissionValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormValidationEngineTest {
    private fun field(
        id: String,
        type: FormFieldType = FormFieldType.SHORT_TEXT,
        required: Boolean = false,
        classification: FormPrivacyLevel = FormPrivacyLevel.L1,
        rules: List<FormValidationRule> = emptyList(),
        visibility: FormVisibilityRule? = null
    ) = FormFieldDefinition(
        fieldId = id,
        sectionId = "main",
        type = type,
        label = id,
        classification = classification,
        required = required,
        validationRules = rules,
        visibility = visibility,
        semantics = when (type) {
            FormFieldType.CURRENCY, FormFieldType.FINANCIAL -> FormFieldSemantics(currencyCode = "MZN")
            FormFieldType.QUANTITY -> FormFieldSemantics(unitId = "unit", decimalScale = 3)
            FormFieldType.PERCENTAGE -> FormFieldSemantics(decimalScale = 2)
            FormFieldType.DURATION -> FormFieldSemantics(unitId = "second", decimalScale = 0)
            else -> FormFieldSemantics()
        }
    )

    private fun definition(
        fields: List<FormFieldDefinition>,
        relational: List<FormRelationalRule> = emptyList(),
        rules: List<FormValidationRule> = emptyList()
    ) = FormDefinition(
        formId = "test.form",
        moduleId = "test",
        schemaVersion = 1,
        modePolicy = FormModePolicy.AUTOMATIC,
        title = "Teste",
        sections = listOf(FormSectionDefinition("main", "Principal", 0)),
        fields = fields,
        validationRules = rules,
        security = FormSecurityPolicy(),
        submissionPolicy = FormSubmissionPolicy(FormSubmissionMode.STRICT, "Validar formulário"),
        relationalRules = relational
    )

    private fun issues(result: FormValidationResult): List<app.lumiere.lifemanager.forms.domain.FormSessionIssue> {
        assertTrue(result is FormValidationResult.Completed)
        return (result as FormValidationResult.Completed).issues
    }

    @Test
    fun individualValidationReportsValidInvalidAndNotApplicableWithoutValues() {
        val form = definition(listOf(
            field("name", required = true),
            field(
                "details",
                visibility = FormVisibilityRule(
                    "enabled", FormVisibilityOperator.EQUALS, "true"
                )
            ),
            field("enabled", FormFieldType.TOGGLE)
        ))
        val result = FormValidationEngine.validateIndividual(
            form,
            mapOf(
                "name" to FormValue.Text(""),
                "enabled" to FormValue.BooleanValue(false),
                "details" to FormValue.Text("private draft")
            )
        )
        assertTrue(result is FormIndividualValidationResult.Completed)
        val fields = (result as FormIndividualValidationResult.Completed).fields.associateBy { it.fieldId }
        assertEquals(FormFieldValidationState.INVALID, fields.getValue("name").state)
        assertEquals("REQUIRED", fields.getValue("name").issues.single().code)
        assertEquals(FormFieldValidationState.NOT_APPLICABLE, fields.getValue("details").state)
        assertTrue(fields.getValue("details").issues.isEmpty())
        assertEquals(FormFieldValidationState.VALID, fields.getValue("enabled").state)
        assertTrue(fields.values.flatMap { it.issues }.none { it.code.contains("private draft") })
    }

    @Test
    fun individualValidationRejectsInvalidDefinitionInsteadOfMarkingFieldsValid() {
        val invalid = definition(listOf(
            field("name", rules = listOf(
                FormValidationRule("bad.pattern", FormValidationCode.PATTERN, parameters = emptyMap())
            ))
        ))
        val result = FormValidationEngine.validateIndividual(invalid, emptyMap())
        assertTrue(result is FormIndividualValidationResult.Rejected)
    }

    @Test
    fun rejectsOversizedValueMapBeforeIteratingOrCopyingIt() {
        val oversized = object : Map<String, FormValue?> {
            override val size: Int get() = 257
            override fun isEmpty(): Boolean = false
            override fun containsKey(key: String): Boolean = false
            override fun containsValue(value: FormValue?): Boolean = false
            override fun get(key: String): FormValue? = null
            override val entries: Set<Map.Entry<String, FormValue?>>
                get() = error("Oversized map must be rejected before iteration.")
            override val keys: Set<String>
                get() = error("Oversized map must be rejected before iteration.")
            override val values: Collection<FormValue?>
                get() = error("Oversized map must be rejected before iteration.")
        }
        val result = FormValidationEngine.validate(
            definition(listOf(field("name"))),
            oversized
        )
        assertTrue(result is FormValidationResult.Rejected)
        assertEquals(
            listOf("TOO_MANY_VALIDATION_VALUES"),
            (result as FormValidationResult.Rejected).reasons
        )
    }

    @Test
    fun reportsRequiredAndTextLengthErrorsWithoutReturningValue() {
        val secret = "private-value-should-not-appear"
        val form = definition(listOf(
            field("name", required = true),
            field(
                "secret",
                type = FormFieldType.PRIVATE_INFORMATION,
                classification = FormPrivacyLevel.L3,
                rules = listOf(FormValidationRule(
                    "secret.min", FormValidationCode.MIN_LENGTH, parameters = mapOf("value" to "10")
                ))
            )
        ))
        val result = issues(FormValidationEngine.validate(
            form, mapOf("name" to FormValue.Text(""), "secret" to FormValue.Text("x"))
        ))
        assertEquals(setOf("REQUIRED", "MIN_LENGTH"), result.map { it.code }.toSet())
        assertFalse(result.toString().contains(secret))
        assertFalse(result.toString().contains("x"))
    }

    @Test
    fun skipsNumericBoundsForMissingOptionalValue() {
        val form = definition(listOf(
            field(
                "amount",
                type = FormFieldType.CURRENCY,
                rules = listOf(
                    FormValidationRule(
                        "amount.min", FormValidationCode.MIN_VALUE,
                        parameters = mapOf("value" to "10")
                    ),
                    FormValidationRule(
                        "amount.max", FormValidationCode.MAX_VALUE,
                        parameters = mapOf("value" to "100")
                    )
                )
            )
        ))
        val result = issues(FormValidationEngine.validate(form, mapOf("amount" to null)))
        assertTrue(result.isEmpty())
    }

    @Test
    fun percentageMustRemainWithinZeroAndOneHundred() {
        val result = issues(FormValidationEngine.validate(
            definition(listOf(field("ratio", FormFieldType.PERCENTAGE))),
            mapOf("ratio" to FormValue.Decimal("100.01"))
        ))
        assertEquals("PERCENTAGE_OUT_OF_RANGE", result.single().code)
    }

    @Test
    fun currencyRejectsFractionalDigitsBeyondDeclaredPrecision() {
        val currency = field("amount", FormFieldType.CURRENCY).copy(
            semantics = FormFieldSemantics(currencyCode = "MZN", decimalScale = 2)
        )
        val result = issues(FormValidationEngine.validate(
            definition(listOf(currency)), mapOf("amount" to FormValue.Decimal("10.123"))
        ))
        assertEquals("DECIMAL_SCALE_EXCEEDED", result.single().code)
    }

    @Test
    fun orderMustBeANonNegativePresentationPosition() {
        val result = issues(FormValidationEngine.validate(
            definition(listOf(field("position", FormFieldType.ORDER))),
            mapOf("position" to FormValue.Integer(-1))
        ))
        assertEquals("ORDER_MUST_BE_NON_NEGATIVE", result.single().code)
    }

    @Test
    fun durationRequiresWholeSecondsAndAnExplicitUnitContract() {
        val result = issues(FormValidationEngine.validate(
            definition(listOf(field("duration", FormFieldType.DURATION))),
            mapOf("duration" to FormValue.DurationValue(3, 500_000_000))
        ))
        assertEquals("INVALID_DURATION", result.single().code)
    }

    @Test
    fun dateTimeRequiresAnExplicitOffset() {
        val result = issues(FormValidationEngine.validate(
            definition(listOf(field("appointment", FormFieldType.DATE_TIME))),
            mapOf("appointment" to FormValue.DateTimeValue("2026-12-15T10:00:00"))
        ))
        assertEquals("VALUE_OUT_OF_BOUNDS", result.single().code)
    }

    @Test
    fun dateTimeIntervalRequiresValidOrderedEndpoints() {
        val result = issues(FormValidationEngine.validate(
            definition(listOf(field("period", FormFieldType.DATE_TIME_INTERVAL))),
            mapOf("period" to FormValue.DateTimeIntervalValue(
                "2026-12-15T12:00:00+02:00",
                "2026-12-15T10:00:00+02:00"
            ))
        ))
        assertEquals("VALUE_OUT_OF_BOUNDS", result.single().code)
    }

    @Test
    fun validatesExactDecimalBoundsWithoutFloatingPointRounding() {
        val form = definition(listOf(
            field(
                "amount",
                type = FormFieldType.DECIMAL,
                rules = listOf(FormValidationRule(
                    "amount.min", FormValidationCode.MIN_VALUE,
                    parameters = mapOf("value" to "1.0000000000000000002")
                ))
            )
        ))
        val result = issues(FormValidationEngine.validate(
            form, mapOf("amount" to FormValue.Decimal("1.0000000000000000001"))
        ))
        assertEquals("MIN_VALUE", result.single().code)
    }

    @Test
    fun falseAndZeroArePresentValuesForRequiredFields() {
        val form = definition(listOf(
            field("enabled", FormFieldType.TOGGLE, required = true),
            field("position", FormFieldType.INTEGER, required = true)
        ))
        val values = mapOf(
            "enabled" to FormValue.BooleanValue(false),
            "position" to FormValue.Integer(0)
        )
        assertTrue(issues(FormValidationEngine.validate(form, values)).isEmpty())
        assertEquals(FormValue.BooleanValue(false), values["enabled"])
        assertEquals(FormValue.Integer(0), values["position"])
    }

    @Test
    fun validationDoesNotMutateOriginalValuesAfterAFieldFails() {
        val form = definition(listOf(
            field("code", rules = listOf(
                FormValidationRule(
                    "code.min", FormValidationCode.MIN_LENGTH,
                    parameters = mapOf("value" to "4")
                )
            ))
        ))
        val original = FormValue.Text(" x ")
        val values = mapOf("code" to original)
        assertEquals("MIN_LENGTH", issues(FormValidationEngine.validate(form, values)).single().code)
        assertEquals(original, values["code"])
    }

    @Test
    fun validatesPatternAndMaximumTextLength() {
        val form = definition(listOf(
            field("code", rules = listOf(
                FormValidationRule("code.pattern", FormValidationCode.PATTERN, parameters = mapOf("value" to "[A-Z]{3}")),
                FormValidationRule("code.max", FormValidationCode.MAX_LENGTH, parameters = mapOf("value" to "3"))
            ))
        ))
        val result = issues(FormValidationEngine.validate(form, mapOf("code" to FormValue.Text("ab12"))))
        assertEquals(setOf("PATTERN", "MAX_LENGTH"), result.map { it.code }.toSet())
    }

    @Test
    fun validatesMinimumAndMaximumSelectionCounts() {
        val choices = field("choices", FormFieldType.MULTI_SELECTION).copy(
            formatting = FormFieldFormatting(options = listOf(
                FormOption("a", "A"), FormOption("b", "B"), FormOption("c", "C")
            )),
            validationRules = listOf(
                FormValidationRule("choices.min", FormValidationCode.MIN_SELECTIONS, parameters = mapOf("value" to "2")),
                FormValidationRule("choices.max", FormValidationCode.MAX_SELECTIONS, parameters = mapOf("value" to "3"))
            )
        )
        val form = definition(listOf(choices))
        val result = issues(FormValidationEngine.validate(
            form, mapOf("choices" to FormValue.Selection(listOf("a")))
        ))
        assertEquals(listOf("MIN_SELECTIONS"), result.map { it.code })
    }

    @Test
    fun rejectsDuplicateSelectionIdentifiers() {
        val choices = field("choices", FormFieldType.MULTI_SELECTION).copy(
            formatting = FormFieldFormatting(options = listOf(FormOption("a", "A")))
        )
        val result = issues(FormValidationEngine.validate(
            definition(listOf(choices)),
            mapOf("choices" to FormValue.Selection(listOf("a", "a")))
        ))
        assertEquals("INVALID_SELECTION", result.single().code)
    }

    @Test
    fun rejectsSelectionIdentifiersNotDeclaredByField() {
        val choices = field("choices", FormFieldType.MULTI_SELECTION).copy(
            formatting = FormFieldFormatting(options = listOf(FormOption("a", "A")))
        )
        val result = issues(FormValidationEngine.validate(
            definition(listOf(choices)),
            mapOf("choices" to FormValue.Selection(listOf("unknown")))
        ))
        assertEquals("INVALID_SELECTION", result.single().code)
    }

    @Test
    fun tagsMustUseConfiguredOptionIdsAtRuntime() {
        val tags = field("tags", FormFieldType.TAGS).copy(
            formatting = FormFieldFormatting(options = listOf(FormOption("urgent", "Urgente")))
        )
        val result = issues(FormValidationEngine.validate(
            definition(listOf(tags)),
            mapOf("tags" to FormValue.Selection(listOf("unknown")))
        ))
        assertEquals("INVALID_SELECTION", result.single().code)
    }

    @Test
    fun validatesDateOrderingBetweenFields() {
        val form = definition(
            listOf(field("start", FormFieldType.DATE), field("end", FormFieldType.DATE)),
            relational = listOf(FormRelationalRule(
                ruleId = "date.order",
                sourceFieldId = "start",
                operator = FormRelationalOperator.LESS_THAN,
                targetFieldId = "end",
                code = "DATE_ORDER"
            ))
        )
        val result = issues(FormValidationEngine.validate(form, mapOf(
            "start" to FormValue.DateValue("2026-12-20"),
            "end" to FormValue.DateValue("2026-12-10")
        )))
        assertEquals(listOf("end" to "DATE_ORDER"), result.map { it.fieldId to it.code })
    }

    @Test
    fun conditionalRequirednessActivatesOnlyWhenConditionMatches() {
        val form = definition(
            listOf(field("category"), field("reason", FormFieldType.LONG_TEXT)),
            relational = listOf(FormRelationalRule(
                ruleId = "reason.when.other",
                sourceFieldId = "category",
                operator = FormRelationalOperator.REQUIRED_IF_EQUALS,
                targetFieldId = "reason",
                expectedValue = FormValue.Text("OTHER"),
                code = "REASON_REQUIRED"
            ))
        )
        val missing = issues(FormValidationEngine.validate(form, mapOf(
            "category" to FormValue.Text("OTHER")
        )))
        assertEquals("REASON_REQUIRED", missing.single().code)

        val notApplicable = issues(FormValidationEngine.validate(form, mapOf(
            "category" to FormValue.Text("FOOD")
        )))
        assertTrue(notApplicable.isEmpty())
    }

    @Test
    fun hiddenRequiredFieldIsNotValidatedUntilVisible() {
        val form = definition(listOf(
            field("enabled", FormFieldType.TOGGLE),
            field(
                "details",
                type = FormFieldType.LONG_TEXT,
                required = true,
                visibility = FormVisibilityRule("enabled", FormVisibilityOperator.EQUALS, "true")
            )
        ))
        val hidden = issues(FormValidationEngine.validate(form, mapOf(
            "enabled" to FormValue.BooleanValue(false)
        )))
        assertTrue(hidden.isEmpty())
        val visible = issues(FormValidationEngine.validate(form, mapOf(
            "enabled" to FormValue.BooleanValue(true)
        )))
        assertEquals("REQUIRED", visible.single().code)
    }

    @Test
    fun hiddenConditionalFieldValueIsPreservedAndRevalidatedWhenShown() {
        val form = definition(listOf(
            field("enabled", FormFieldType.TOGGLE),
            field(
                "details",
                type = FormFieldType.LONG_TEXT,
                required = true,
                visibility = FormVisibilityRule("enabled", FormVisibilityOperator.EQUALS, "true")
            ).copy(initialValue = FormValue.Text("Rascunho preservado"))
        ))
        val created = FormSessionStateMachine.create(form) as FormSessionCreation.Created
        val initialized = (FormSessionStateMachine.transition(
            created.session, FormSessionEvent.InitializationCompleted
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted).session

        val hiddenValidation = FormValidationEngine.validateSession(form, initialized) as
            FormValidationSessionResult.Completed
        assertTrue(hiddenValidation.issues.isEmpty())
        assertEquals(
            FormValue.Text("Rascunho preservado"),
            hiddenValidation.session.values["details"]
        )

        val enabled = (FormSessionStateMachine.transition(
            hiddenValidation.session,
            FormSessionEvent.FieldValueChanged("enabled", FormValue.BooleanValue(true))
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted).session
        val visibleValidation = FormValidationEngine.validateSession(form, enabled) as
            FormValidationSessionResult.Completed

        assertTrue(visibleValidation.issues.isEmpty())
        assertEquals(
            FormValue.Text("Rascunho preservado"),
            visibleValidation.session.values["details"]
        )
    }

    @Test
    fun submissionProjectionExcludesHiddenValuesWithoutMutatingDraftValues() {
        val form = definition(listOf(
            field("enabled", FormFieldType.TOGGLE),
            field(
                "details",
                type = FormFieldType.LONG_TEXT,
                visibility = FormVisibilityRule("enabled", FormVisibilityOperator.EQUALS, "true")
            )
        ))
        val draftValues = mapOf(
            "enabled" to FormValue.BooleanValue(false),
            "details" to FormValue.Text("Manter no rascunho")
        )

        val payloadValues = form.submissionValues(draftValues)

        assertEquals(setOf("enabled"), payloadValues.keys)
        assertEquals(FormValue.BooleanValue(false), payloadValues["enabled"])
        assertEquals(FormValue.Text("Manter no rascunho"), draftValues["details"])
    }

    @Test
    fun hiddenWrongTypeValueDoesNotBlockValidationOrEnterSubmissionProjection() {
        val form = definition(listOf(
            field("enabled", FormFieldType.TOGGLE),
            field(
                "details",
                type = FormFieldType.LONG_TEXT,
                visibility = FormVisibilityRule("enabled", FormVisibilityOperator.EQUALS, "true")
            )
        ))
        val values = mapOf(
            "enabled" to FormValue.BooleanValue(false),
            "details" to FormValue.Integer(42)
        )

        val result = issues(FormValidationEngine.validate(form, values))
        assertTrue(result.isEmpty())
        assertEquals(setOf("enabled"), form.submissionValues(values).keys)
    }

    @Test
    fun rejectsUnknownAndWronglyTypedValuesAtBoundary() {
        val form = definition(listOf(field("amount", FormFieldType.CURRENCY)))
        val unknown = FormValidationEngine.validate(form, mapOf("other" to FormValue.Text("x")))
        assertEquals(
            listOf("UNKNOWN_VALUE_FIELD_ID"),
            (unknown as FormValidationResult.Rejected).reasons
        )
        val wrongType = FormValidationEngine.validate(form, mapOf("amount" to FormValue.Text("10")))
        assertTrue(wrongType is FormValidationResult.Completed)
        assertEquals(
            "INVALID_FORMAT",
            (wrongType as FormValidationResult.Completed).issues.single().code
        )
    }

    @Test
    fun invalidDefinitionIsRejectedBeforeValuesAreProcessed() {
        val invalid = definition(
            listOf(field("start", FormFieldType.DATE)),
            relational = listOf(FormRelationalRule(
                "unknown.target", "start", FormRelationalOperator.LESS_THAN,
                "missing", code = "DATE_ORDER"
            ))
        )
        val result = FormValidationEngine.validate(invalid, emptyMap())
        assertTrue(result is FormValidationResult.Rejected)
        assertTrue((result as FormValidationResult.Rejected).reasons.contains("UNKNOWN_RELATIONAL_TARGET_FIELD"))
    }

    @Test
    fun validationFlowsThroughSessionStateMachine() {
        val form = definition(listOf(field("name", required = true)))
        val created = FormSessionStateMachine.create(form) as FormSessionCreation.Created
        val editing = (FormSessionStateMachine.transition(
            created.session, FormSessionEvent.InitializationCompleted
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted)
        val result = FormValidationEngine.validateSession(form, editing.session)
        assertTrue(result is FormValidationSessionResult.Completed)
        val validated = (result as FormValidationSessionResult.Completed).session
        assertEquals(FormSessionStatus.VALIDATION_FAILED, validated.status)
        assertEquals("REQUIRED", validated.issues.single().code)
    }

    @Test
    fun multiStepSessionValidatesEachSectionBeforeFinalSubmissionReadiness() {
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
                classification = FormPrivacyLevel.L1,
                required = index == 0
            )
        }
        val form = FormDefinition(
            formId = "test.multistep",
            moduleId = "test",
            schemaVersion = 1,
            modePolicy = FormModePolicy.AUTOMATIC,
            title = "Teste por etapas",
            sections = sections,
            fields = fields,
            validationRules = emptyList(),
            security = FormSecurityPolicy(),
            submissionPolicy = FormSubmissionPolicy(FormSubmissionMode.STRICT, "Validar por etapas")
        )
        val created = FormSessionStateMachine.create(form) as FormSessionCreation.Created
        val initialized = (FormSessionStateMachine.transition(
            created.session, FormSessionEvent.InitializationCompleted
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted).session

        val firstInvalid = FormValidationEngine.validateSession(form, initialized) as
            FormValidationSessionResult.Completed
        assertEquals(FormSessionStatus.VALIDATION_FAILED, firstInvalid.session.status)

        val corrected = (FormSessionStateMachine.transition(
            firstInvalid.session, FormSessionEvent.FieldValueChanged("field_0", FormValue.Text("OK"))
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted).session
        val firstValid = FormValidationEngine.validateSession(form, corrected) as
            FormValidationSessionResult.Completed
        assertEquals(FormSessionStatus.EDITING, firstValid.session.status)
        assertTrue(firstValid.session.validatedSectionIndexes.contains(0))

        val second = (FormSessionStateMachine.transition(
            firstValid.session, FormSessionEvent.SectionSelected(1)
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted).session
        val secondValid = FormValidationEngine.validateSession(form, second) as
            FormValidationSessionResult.Completed
        assertEquals(FormSessionStatus.EDITING, secondValid.session.status)

        val third = (FormSessionStateMachine.transition(
            secondValid.session, FormSessionEvent.SectionSelected(2)
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted).session
        val finalValid = FormValidationEngine.validateSession(form, third) as
            FormValidationSessionResult.Completed
        assertEquals(FormSessionStatus.READY_TO_SUBMIT, finalValid.session.status)
        assertEquals(setOf(0, 1, 2), finalValid.session.validatedSectionIndexes)
    }

    @Test
    fun successfulSessionValidationMovesToReadyToSubmit() {
        val form = definition(listOf(field("name", required = true)))
        val created = FormSessionStateMachine.create(form) as FormSessionCreation.Created
        val initialized = (FormSessionStateMachine.transition(
            created.session, FormSessionEvent.InitializationCompleted
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted).session
        val changed = (FormSessionStateMachine.transition(
            initialized, FormSessionEvent.FieldValueChanged("name", FormValue.Text("Ana"))
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted).session
        val result = FormValidationEngine.validateSession(form, changed) as FormValidationSessionResult.Completed
        assertEquals(FormSessionStatus.READY_TO_SUBMIT, result.session.status)
        assertTrue(result.issues.isEmpty())
    }
    @Test
    fun searchRequiresAProviderReferenceRatherThanRawQueryText() {
        val form = definition(listOf(field("customer", FormFieldType.SEARCH)))
        val selected = issues(FormValidationEngine.validate(
            form, mapOf("customer" to FormValue.Reference("catalog", "customer-42", "customer"))
        ))
        assertTrue(selected.isEmpty())
        val query = issues(FormValidationEngine.validate(
            form, mapOf("customer" to FormValue.Text("Ana"))
        ))
        assertEquals("VALUE_TYPE_MISMATCH", query.single().code)
    }

    @Test
    fun rejectsMalformedReferenceValuesUsingSameCompatibilityContractAsDefinitions() {
        val form = definition(listOf(field("attachment", FormFieldType.ATTACHMENT)))
        val result = issues(FormValidationEngine.validate(
            form,
            mapOf(
                "attachment" to FormValue.Reference(
                    providerId = "invalid provider",
                    referenceId = "file-1",
                    referenceType = "document"
                )
            )
        ))
        assertEquals("VALUE_TYPE_MISMATCH", result.single().code)
    }

    @Test
    fun rejectsCyclesAcrossVisibilityAndConditionalRelationalDependencies() {
        val form = definition(
            listOf(
                field(
                    "first",
                    visibility = FormVisibilityRule(
                        "second", FormVisibilityOperator.IS_SET
                    )
                ),
                field("second")
            ),
            relational = listOf(FormRelationalRule(
                "second.requires.first",
                "first",
                FormRelationalOperator.REQUIRED_IF_SET,
                "second",
                code = "DEPENDENCY_MISSING"
            ))
        )
        val result = FormValidationEngine.evaluateRelationalRules(form, emptyMap())
        assertTrue(result is FormRelationalEvaluationResult.Rejected)
        assertTrue((result as FormRelationalEvaluationResult.Rejected)
            .reasons.contains("RELATIONAL_DEPENDENCY_CYCLE"))
    }

    @Test
    fun relationalEvaluationRejectsIncompatibleCurrenciesAndUnitsAtDefinitionBoundary() {
        val currencyForm = definition(
            listOf(
                field("mzn", FormFieldType.CURRENCY),
                field("usd", FormFieldType.CURRENCY).copy(
                    semantics = FormFieldSemantics(currencyCode = "USD")
                )
            ),
            relational = listOf(FormRelationalRule(
                "currency.compare", "mzn", FormRelationalOperator.EQUALS, "usd",
                code = "CURRENCY_MISMATCH"
            ))
        )
        val currencyResult = FormValidationEngine.evaluateRelationalRules(
            currencyForm,
            mapOf(
                "mzn" to FormValue.Decimal("100"),
                "usd" to FormValue.Decimal("100")
            )
        )
        assertTrue(currencyResult is FormRelationalEvaluationResult.Rejected)
        assertTrue((currencyResult as FormRelationalEvaluationResult.Rejected)
            .reasons.contains("RELATIONAL_FIELD_TYPE_MISMATCH"))

        val quantityForm = definition(
            listOf(
                field("kg", FormFieldType.QUANTITY),
                field("litres", FormFieldType.QUANTITY).copy(
                    semantics = FormFieldSemantics(unitId = "litre", decimalScale = 3)
                )
            ),
            relational = listOf(FormRelationalRule(
                "quantity.compare", "kg", FormRelationalOperator.LESS_THAN, "litres",
                code = "UNIT_MISMATCH"
            ))
        )
        val quantityResult = FormValidationEngine.evaluateRelationalRules(
            quantityForm,
            mapOf("kg" to FormValue.Decimal("2"), "litres" to FormValue.Decimal("3"))
        )
        assertTrue(quantityResult is FormRelationalEvaluationResult.Rejected)
        assertTrue((quantityResult as FormRelationalEvaluationResult.Rejected)
            .reasons.contains("RELATIONAL_FIELD_TYPE_MISMATCH"))
    }

    @Test
    fun relationalEvaluationDistinguishesPendingInvalidAndNotApplicable() {
        val form = definition(
            listOf(
                field("start", FormFieldType.DATE),
                field("end", FormFieldType.DATE),
                field("enabled", FormFieldType.TOGGLE),
                field(
                    "conditional",
                    visibility = FormVisibilityRule(
                        "enabled", FormVisibilityOperator.EQUALS, "true"
                    )
                )
            ),
            relational = listOf(
                FormRelationalRule(
                    "date.order", "start", FormRelationalOperator.LESS_THAN, "end",
                    code = "DATE_ORDER"
                ),
                FormRelationalRule(
                    "conditional.required", "enabled",
                    FormRelationalOperator.REQUIRED_IF_SET, "conditional",
                    code = "CONDITIONAL_REQUIRED"
                )
            )
        )
        val result = FormValidationEngine.evaluateRelationalRules(
            form,
            mapOf("start" to FormValue.DateValue("2026-12-01"))
        )
        assertTrue(result is FormRelationalEvaluationResult.Completed)
        val rules = (result as FormRelationalEvaluationResult.Completed).rules.associateBy { it.ruleId }
        assertEquals(FormRelationalEvaluationState.PENDING, rules.getValue("date.order").state)
        assertEquals(FormRelationalEvaluationState.NOT_APPLICABLE, rules.getValue("conditional.required").state)

        val invalid = FormValidationEngine.evaluateRelationalRules(
            form,
            mapOf(
                "start" to FormValue.DateValue("2026-12-20"),
                "end" to FormValue.DateValue("2026-12-01")
            )
        )
        assertTrue(invalid is FormRelationalEvaluationResult.Completed)
        assertEquals(
            FormRelationalEvaluationState.INVALID,
            (invalid as FormRelationalEvaluationResult.Completed).rules
                .single { it.ruleId == "date.order" }.state
        )
    }


    @Test
    fun aggregateRelationalRuleSumsMultipleCompatibleOperandsWithoutMutatingInput() {
        val form = definition(
            listOf(
                field("part_a", FormFieldType.CURRENCY),
                field("part_b", FormFieldType.CURRENCY),
                field("part_c", FormFieldType.CURRENCY),
                field("total", FormFieldType.CURRENCY)
            ),
            relational = listOf(FormRelationalRule(
                ruleId = "parts.total",
                sourceFieldId = "part_a",
                operator = FormRelationalOperator.SUM_EQUALS_TARGET,
                targetFieldId = "total",
                additionalSourceFieldIds = listOf("part_b", "part_c"),
                code = "RELATION_FAILED"
            ))
        )
        val values = linkedMapOf(
            "part_a" to FormValue.Decimal("10.10"),
            "part_b" to FormValue.Decimal("2.20"),
            "part_c" to FormValue.Decimal("0.70"),
            "total" to FormValue.Decimal("13.00")
        )
        val before = values.toMap()
        val evaluated = FormValidationEngine.evaluateRelationalRules(form, values)
            as FormRelationalEvaluationResult.Completed
        assertEquals(FormRelationalEvaluationState.VALID, evaluated.rules.single().state)
        assertTrue(issues(FormValidationEngine.validate(form, values)).isEmpty())
        assertEquals(before, values)
        values["total"] = FormValue.Decimal("12.99")
        assertEquals(
            FormRelationalEvaluationState.INVALID,
            (FormValidationEngine.evaluateRelationalRules(form, values)
                as FormRelationalEvaluationResult.Completed).rules.single().state
        )
    }

    @Test
    fun aggregateRelationalRuleRemainsPendingWhenAnyOperandIsMissingOrInvalid() {
        val form = definition(
            listOf(
                field("one", FormFieldType.DECIMAL),
                field("two", FormFieldType.DECIMAL),
                field("total", FormFieldType.DECIMAL)
            ),
            relational = listOf(FormRelationalRule(
                "sum.total", "one", FormRelationalOperator.SUM_EQUALS_TARGET, "total",
                additionalSourceFieldIds = listOf("two"), code = "RELATION_FAILED"
            ))
        )
        val result = FormValidationEngine.evaluateRelationalRules(
            form, mapOf("one" to FormValue.Decimal("2"), "total" to FormValue.Decimal("5"))
        ) as FormRelationalEvaluationResult.Completed
        assertEquals(FormRelationalEvaluationState.PENDING, result.rules.single().state)
    }


    @Test
    fun dateTimeRelationsCompareInstantsAcrossDifferentOffsets() {
        val form = definition(
            listOf(field("start", FormFieldType.DATE_TIME), field("same_instant", FormFieldType.DATE_TIME)),
            relational = listOf(FormRelationalRule(
                "instant.equal", "start", FormRelationalOperator.EQUALS, "same_instant",
                code = "INCOMPATIBLE_VALUES"
            ))
        )
        val result = FormValidationEngine.evaluateRelationalRules(
            form,
            mapOf(
                "start" to FormValue.DateTimeValue("2026-12-17T10:00:00+02:00"),
                "same_instant" to FormValue.DateTimeValue("2026-12-17T08:00:00Z")
            )
        ) as FormRelationalEvaluationResult.Completed
        assertEquals(FormRelationalEvaluationState.VALID, result.rules.single().state)
    }

    @Test
    fun intervalValueRejectsNonPositiveDurationAcrossOffsets() {
        val form = definition(listOf(field("period", FormFieldType.DATE_TIME_INTERVAL)))
        val result = issues(FormValidationEngine.validate(
            form,
            mapOf("period" to FormValue.DateTimeIntervalValue(
                "2026-12-17T10:00:00+02:00",
                "2026-12-17T08:00:00Z"
            ))
        ))
        assertEquals("VALUE_OUT_OF_BOUNDS", result.single().code)
    }

    @Test
    fun selectionRelationsUseStableOptionIdsRatherThanTranslatedLabels() {
        val optionsA = listOf(FormOption("opt_a", "Opção A"), FormOption("opt_b", "Opção B"))
        val optionsB = listOf(FormOption("opt_a", "Option A"), FormOption("opt_b", "Option B"))
        val form = definition(listOf(
            field("first", FormFieldType.MULTI_SELECTION).copy(formatting = FormFieldFormatting(options = optionsA)),
            field("second", FormFieldType.MULTI_SELECTION).copy(formatting = FormFieldFormatting(options = optionsB))
        ), relational = listOf(FormRelationalRule(
            "selection.equal", "first", FormRelationalOperator.EQUALS, "second",
            code = "SELECTION_CONFLICT"
        )))
        val result = FormValidationEngine.evaluateRelationalRules(
            form,
            mapOf(
                "first" to FormValue.Selection(listOf("opt_a", "opt_b")),
                "second" to FormValue.Selection(listOf("opt_a", "opt_b"))
            )
        ) as FormRelationalEvaluationResult.Completed
        assertEquals(FormRelationalEvaluationState.VALID, result.rules.single().state)
    }

    @Test
    fun selectionContainsChecksStableIdsAndExclusiveFieldsRejectMultipleIds() {
        val form = definition(listOf(
            field("tags", FormFieldType.TAGS).copy(
                formatting = FormFieldFormatting(options = listOf(
                    FormOption("tag_one", "Primeira etiqueta"),
                    FormOption("tag_two", "Segunda etiqueta")
                ))
            ),
            field("exclusive", FormFieldType.EXCLUSIVE_OPTIONS).copy(
                formatting = FormFieldFormatting(options = listOf(
                    FormOption("one", "Um"), FormOption("two", "Dois")
                ))
            ),
            field("required_tag", FormFieldType.SHORT_TEXT)
        ), relational = listOf(FormRelationalRule(
            "tag.contains", "tags", FormRelationalOperator.CONTAINS, "required_tag",
            code = "SELECTION_CONFLICT"
        )))
        val relation = FormValidationEngine.evaluateRelationalRules(
            form,
            mapOf(
                "tags" to FormValue.Selection(listOf("tag_one", "tag_two")),
                "required_tag" to FormValue.Text("tag_two")
            )
        ) as FormRelationalEvaluationResult.Completed
        assertEquals(FormRelationalEvaluationState.VALID, relation.rules.single().state)

        val invalid = issues(FormValidationEngine.validate(
            form,
            mapOf("exclusive" to FormValue.Selection(listOf("one", "two")))
        ))
        assertTrue(invalid.any { it.code == "INVALID_SELECTION" })
    }

    @Test
    fun individualValidationDoesNotRunRelationalRules() {
        val form = definition(
            listOf(field("start", FormFieldType.DATE), field("end", FormFieldType.DATE)),
            relational = listOf(FormRelationalRule(
                ruleId = "date.order",
                sourceFieldId = "start",
                operator = FormRelationalOperator.LESS_THAN,
                targetFieldId = "end",
                code = "DATE_ORDER"
            ))
        )
        val result = FormValidationEngine.validateIndividual(form, mapOf(
            "start" to FormValue.DateValue("2026-12-20"),
            "end" to FormValue.DateValue("2026-12-10")
        )) as FormIndividualValidationResult.Completed

        assertTrue(result.fields.all { it.state == FormFieldValidationState.VALID })
        assertTrue(result.fields.all { it.issues.isEmpty() })
    }

    @Test
    fun individualValidationConsumesExplicitAccessOutcomesWithoutInventingPermission() {
        val form = definition(listOf(
            field("secret", required = true),
            field("remote", required = true),
            field("ordinary", required = true)
        ))
        val result = FormValidationEngine.validateIndividual(
            form,
            mapOf(
                "secret" to FormValue.Integer(99),
                "remote" to FormValue.Integer(88)
            ),
            accessStates = mapOf(
                "secret" to app.lumiere.lifemanager.forms.domain.FormFieldAccessState.DENIED,
                "remote" to app.lumiere.lifemanager.forms.domain.FormFieldAccessState.UNAVAILABLE
            )
        ) as FormIndividualValidationResult.Completed

        assertEquals(FormFieldValidationState.ACCESS_DENIED, result.fields[0].state)
        assertTrue(result.fields[0].issues.isEmpty())
        assertEquals(FormFieldValidationState.UNAVAILABLE, result.fields[1].state)
        assertTrue(result.fields[1].issues.isEmpty())
        assertEquals(FormFieldValidationState.INVALID, result.fields[2].state)
        assertEquals("REQUIRED", result.fields[2].issues.single().code)
    }

    @Test
    fun individualValidationRejectsAccessDecisionsForUnknownFields() {
        val form = definition(listOf(field("name")))
        val result = FormValidationEngine.validateIndividual(
            form,
            emptyMap(),
            accessStates = mapOf(
                "unknown" to app.lumiere.lifemanager.forms.domain.FormFieldAccessState.DENIED
            )
        )
        assertTrue(result is FormIndividualValidationResult.Rejected)
    }

    @Test
    fun individualValidationPreservesIncompleteNumericInputAndReturnsSpecificFormatIssue() {
        val form = definition(listOf(field("amount", FormFieldType.DECIMAL)))
        val original = mapOf("amount" to FormValue.Text("-"))
        val result = FormValidationEngine.validateIndividual(form, original)
            as FormIndividualValidationResult.Completed

        assertEquals(FormFieldValidationState.INVALID, result.fields.single().state)
        assertEquals("INVALID_FORMAT", result.fields.single().issues.single().code)
        assertEquals("-", (original.getValue("amount") as FormValue.Text).value)
    }

    @Test
    fun individualValidationRequiresOwnerAttestedAttachmentMetadata() {
        val form = definition(listOf(field("file", FormFieldType.ATTACHMENT)))
        val values = mapOf(
            "file" to FormValue.Reference("storage", "file-1", "attachment")
        )
        val missing = FormValidationEngine.validateIndividual(form, values)
            as FormIndividualValidationResult.Completed
        assertEquals(FormFieldValidationState.UNAVAILABLE, missing.fields.single().state)
        assertEquals(
            "ATTACHMENT_VALIDATION_UNAVAILABLE",
            missing.fields.single().issues.single().code
        )

        val policy = app.lumiere.lifemanager.forms.domain.FormAttachmentPolicy(
            allowedMimeTypes = setOf("application/pdf"),
            maxBytes = 10_000
        )
        val evidence = app.lumiere.lifemanager.forms.domain.FormAttachmentEvidence(
            providerId = "storage",
            referenceId = "file-1",
            mimeType = "application/pdf",
            sizeBytes = 512,
            sha256 = "a".repeat(64),
            ownerVerified = true,
            integrityVerified = true
        )
        val verified = FormValidationEngine.validateIndividual(
            form,
            values,
            attachmentPolicies = mapOf("file" to policy),
            attachmentEvidence = mapOf("file" to evidence)
        ) as FormIndividualValidationResult.Completed
        assertEquals(FormFieldValidationState.VALID, verified.fields.single().state)
        assertTrue(verified.fields.single().issues.isEmpty())
    }

    @Test
    fun individualValidationRejectsAttachmentMetadataOutsideOwnerPolicy() {
        val form = definition(listOf(field("file", FormFieldType.ATTACHMENT)))
        val values = mapOf(
            "file" to FormValue.Reference("storage", "file-1", "attachment")
        )
        val result = FormValidationEngine.validateIndividual(
            form,
            values,
            attachmentPolicies = mapOf(
                "file" to app.lumiere.lifemanager.forms.domain.FormAttachmentPolicy(
                    allowedMimeTypes = setOf("application/pdf"),
                    maxBytes = 1000
                )
            ),
            attachmentEvidence = mapOf(
                "file" to app.lumiere.lifemanager.forms.domain.FormAttachmentEvidence(
                    providerId = "storage",
                    referenceId = "file-1",
                    mimeType = "image/png",
                    sizeBytes = 512,
                    sha256 = "b".repeat(64),
                    ownerVerified = true,
                    integrityVerified = true
                )
            )
        ) as FormIndividualValidationResult.Completed

        assertEquals(FormFieldValidationState.INVALID, result.fields.single().state)
        assertEquals("ATTACHMENT_MIME_NOT_ALLOWED", result.fields.single().issues.single().code)
    }


    @Test
    fun sessionRetainsIncompleteNumericDraftAcrossValidationFailure() {
        val form = definition(listOf(field("amount", FormFieldType.DECIMAL)))
        val created = FormSessionStateMachine.create(form) as FormSessionCreation.Created
        val initialized = FormSessionStateMachine.transition(
            created.session,
            FormSessionEvent.InitializationCompleted
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted
        val edited = FormSessionStateMachine.transition(
            initialized.session,
            FormSessionEvent.FieldValueChanged("amount", FormValue.Text("-"))
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted

        val result = FormValidationEngine.validateSession(form, edited.session)
            as FormValidationSessionResult.Completed

        assertEquals("-", (result.session.values.getValue("amount") as FormValue.Text).value)
        assertEquals("INVALID_FORMAT", result.issues.single().code)
    }

    @Test
    fun sessionValidationRequiresExplicitAccessForL3Fields() {
        val form = definition(listOf(field("secret", required = true, classification = FormPrivacyLevel.L3)))
        val created = FormSessionStateMachine.create(form) as FormSessionCreation.Created
        val initialized = FormSessionStateMachine.transition(
            created.session, FormSessionEvent.InitializationCompleted
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted
        val edited = FormSessionStateMachine.transition(
            initialized.session, FormSessionEvent.FieldValueChanged("secret", FormValue.Text("private"))
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted
        val result = FormValidationEngine.validateSession(form, edited.session)
            as FormValidationSessionResult.Completed
        assertEquals(FormSessionStatus.VALIDATION_FAILED, result.session.status)
        assertTrue(result.issues.any { it.fieldId == "secret" && it.code == "FIELD_ACCESS_UNAVAILABLE" })
    }

    @Test
    fun sessionValidationAcceptsL3OnlyWithExplicitGrantedAccess() {
        val form = definition(listOf(field("secret", required = true, classification = FormPrivacyLevel.L3)))
        val created = FormSessionStateMachine.create(form) as FormSessionCreation.Created
        val initialized = FormSessionStateMachine.transition(
            created.session, FormSessionEvent.InitializationCompleted
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted
        val edited = FormSessionStateMachine.transition(
            initialized.session, FormSessionEvent.FieldValueChanged("secret", FormValue.Text("private"))
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted
        val result = FormValidationEngine.validateSession(
            form, edited.session,
            accessStates = mapOf("secret" to app.lumiere.lifemanager.forms.domain.FormFieldAccessState.GRANTED)
        ) as FormValidationSessionResult.Completed
        assertEquals(FormSessionStatus.READY_TO_SUBMIT, result.session.status)
        assertTrue(result.issues.isEmpty())
    }

    @Test
    fun sessionValidationRequiresOwnerEvidenceForAttachments() {
        val form = definition(listOf(field("file", FormFieldType.ATTACHMENT, required = true)))
        val created = FormSessionStateMachine.create(form) as FormSessionCreation.Created
        val initialized = FormSessionStateMachine.transition(
            created.session, FormSessionEvent.InitializationCompleted
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted
        val edited = FormSessionStateMachine.transition(
            initialized.session,
            FormSessionEvent.FieldValueChanged("file", FormValue.Reference("storage", "file-1", "attachment"))
        ) as app.lumiere.lifemanager.forms.domain.FormSessionTransition.Accepted
        val missing = FormValidationEngine.validateSession(form, edited.session)
            as FormValidationSessionResult.Completed
        assertEquals(FormSessionStatus.VALIDATION_FAILED, missing.session.status)
        assertTrue(missing.issues.any { it.fieldId == "file" && it.code == "ATTACHMENT_VALIDATION_UNAVAILABLE" })
        val policy = app.lumiere.lifemanager.forms.domain.FormAttachmentPolicy(
            allowedMimeTypes = setOf("application/pdf"), maxBytes = 10_000
        )
        val evidence = app.lumiere.lifemanager.forms.domain.FormAttachmentEvidence(
            providerId = "storage", referenceId = "file-1", mimeType = "application/pdf",
            sizeBytes = 512, sha256 = "a".repeat(64), ownerVerified = true, integrityVerified = true
        )
        val verified = FormValidationEngine.validateSession(
            form, edited.session,
            attachmentPolicies = mapOf("file" to policy),
            attachmentEvidence = mapOf("file" to evidence)
        ) as FormValidationSessionResult.Completed
        assertEquals(FormSessionStatus.READY_TO_SUBMIT, verified.session.status)
        assertTrue(verified.issues.isEmpty())
    }

}
