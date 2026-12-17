package app.lumiere.lifemanager.forms

import app.lumiere.lifemanager.forms.domain.FormContractValidation
import app.lumiere.lifemanager.forms.domain.FormDefinition
import app.lumiere.lifemanager.forms.domain.FormDefinitionValidator
import app.lumiere.lifemanager.forms.domain.FormDefinitionValidation
import app.lumiere.lifemanager.forms.domain.FormFieldDefinition
import app.lumiere.lifemanager.forms.domain.FormFieldFormatting
import app.lumiere.lifemanager.forms.domain.FormFieldSemantics
import app.lumiere.lifemanager.forms.domain.FormOption
import app.lumiere.lifemanager.forms.domain.FormValidationCode
import app.lumiere.lifemanager.forms.domain.FormValidationRule
import app.lumiere.lifemanager.forms.domain.FormRelationalOperator
import app.lumiere.lifemanager.forms.domain.FormRelationalRule
import app.lumiere.lifemanager.forms.domain.immutableSnapshot
import app.lumiere.lifemanager.forms.domain.FormFieldType
import app.lumiere.lifemanager.forms.domain.FormModePolicy
import app.lumiere.lifemanager.forms.domain.FormMode
import app.lumiere.lifemanager.forms.domain.FormModeSelection
import app.lumiere.lifemanager.forms.domain.FormModeSelector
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
import org.junit.Assert.fail
import org.junit.Test

class FormDefinitionContractTest {
    private fun definition(
        fields: List<FormFieldDefinition> = listOf(
            FormFieldDefinition(
                fieldId = "amount",
                sectionId = "main",
                type = FormFieldType.DECIMAL,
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
    fun immutableSnapshotDefensivelyCopiesNestedCollections() {
        val mutableIds = mutableListOf("cash")
        val mutableOptions = mutableListOf(FormOption("cash", "Dinheiro"))
        val mutableAttributes = mutableMapOf("mask" to "currency")
        val mutableRules = mutableListOf<FormValidationRule>()
        val field = FormFieldDefinition(
            fieldId = "payment",
            sectionId = "main",
            type = FormFieldType.SINGLE_SELECTION,
            label = "Pagamento",
            classification = FormPrivacyLevel.L2,
            initialValue = FormValue.Selection(mutableIds),
            formatting = FormFieldFormatting(
                options = mutableOptions,
                attributes = mutableAttributes
            ),
            validationRules = mutableRules
        )
        val originalFields = mutableListOf(field)
        val originalSections = mutableListOf(FormSectionDefinition("main", "Principal", 0))
        val frozen = definition(originalFields).copy(sections = originalSections).immutableSnapshot()

        mutableIds += "bank"
        mutableOptions += FormOption("bank", "Banco")
        mutableAttributes["mask"] = "changed"
        mutableRules += FormValidationRule("late", FormValidationCode.MIN_LENGTH, "payment", mapOf("value" to "1"))
        originalFields.clear()
        originalSections.clear()

        val frozenField = frozen.fields.single()
        assertEquals(listOf("cash"), (frozenField.initialValue as FormValue.Selection).selectedIds)
        assertEquals(listOf("cash"), frozenField.formatting.options.map { it.optionId })
        assertEquals("currency", frozenField.formatting.attributes["mask"])
        assertTrue(frozenField.validationRules.isEmpty())
        assertEquals(1, frozen.sections.size)
        try {
            (frozen.fields as MutableList<FormFieldDefinition>).clear()
            fail("A lista congelada aceitou alteração.")
        } catch (_: UnsupportedOperationException) {
            // Expected: snapshot collections are read-only.
        }
    }

    @Test
    fun acceptsStrictlyTypedTemporalValues() {
        val base = definition().fields.single()
        val temporalFields = listOf(
            base.copy(fieldId = "date", type = FormFieldType.DATE, initialValue = FormValue.DateValue("2026-12-12")),
            base.copy(fieldId = "time", type = FormFieldType.TIME, initialValue = FormValue.TimeValue("09:30:00")),
            base.copy(fieldId = "datetime", type = FormFieldType.DATE_TIME, initialValue = FormValue.DateTimeValue("2026-12-12T09:30:00Z")),
            base.copy(fieldId = "interval", type = FormFieldType.DATE_TIME_INTERVAL, initialValue = FormValue.DateTimeIntervalValue("2026-12-12T09:00:00Z", "2026-12-12T10:00:00Z")),
            base.copy(
                fieldId = "duration",
                type = FormFieldType.DURATION,
                initialValue = FormValue.DurationValue(3600),
                semantics = FormFieldSemantics(unitId = "second", decimalScale = 0)
            ),
            base.copy(fieldId = "frequency", type = FormFieldType.FREQUENCY, initialValue = FormValue.FrequencyValue(2, app.lumiere.lifemanager.forms.domain.FormFrequencyUnit.WEEK))
        )
        assertEquals(FormContractValidation.Valid, FormDefinitionValidator.validate(definition(temporalFields)))
    }

    @Test
    fun rejectsMalformedTemporalValue() {
        val field = definition().fields.single().copy(
            type = FormFieldType.DATE,
            initialValue = FormValue.DateValue("12/12/2026")
        )
        assertInvalid(definition(listOf(field)), "INITIAL_VALUE_TYPE_MISMATCH")
    }

    @Test
    fun rejectsDuplicateInitialSelectionIdentifiers() {
        val field = definition().fields.single().copy(
            type = FormFieldType.MULTI_SELECTION,
            initialValue = FormValue.Selection(listOf("same", "same")),
            formatting = FormFieldFormatting(options = listOf(FormOption("same", "Mesmo")))
        )
        assertInvalid(definition(listOf(field)), "INVALID_INITIAL_SELECTION_IDS")
    }

    @Test
    fun rejectsSelectionValuesOutsideDeclaredOptions() {
        val field = definition().fields.single().copy(
            type = FormFieldType.SINGLE_SELECTION,
            initialValue = FormValue.Selection(listOf("unknown")),
            formatting = FormFieldFormatting(options = listOf(FormOption("cash", "Dinheiro")))
        )
        assertInvalid(definition(listOf(field)), "UNKNOWN_INITIAL_SELECTION")
    }

    @Test
    fun rejectsMultipleValuesForSingleSelection() {
        val field = definition().fields.single().copy(
            type = FormFieldType.SINGLE_SELECTION,
            initialValue = FormValue.Selection(listOf("cash", "bank")),
            formatting = FormFieldFormatting(options = listOf(
                FormOption("cash", "Dinheiro"), FormOption("bank", "Banco")
            ))
        )
        assertInvalid(definition(listOf(field)), "TOO_MANY_SINGLE_SELECTION_VALUES")
    }

    @Test
    fun rejectsCircularVisibilityDependencies() {
        val first = definition().fields.single().copy(
            fieldId = "first",
            type = FormFieldType.SHORT_TEXT,
            initialValue = null,
            visibility = FormVisibilityRule("second", FormVisibilityOperator.IS_SET)
        )
        val second = first.copy(
            fieldId = "second",
            visibility = FormVisibilityRule("first", FormVisibilityOperator.IS_SET)
        )
        assertInvalid(definition(listOf(first, second)), "VISIBILITY_DEPENDENCY_CYCLE")
    }

    @Test
    fun durationRequiresExplicitSecondsUnitAndZeroFractionalPrecision() {
        val base = definition().fields.single().copy(
            type = FormFieldType.DURATION,
            initialValue = null,
            semantics = FormFieldSemantics()
        )
        assertInvalid(definition(listOf(base)), "INVALID_DURATION_SEMANTICS")
        val valid = base.copy(semantics = FormFieldSemantics(unitId = "second", decimalScale = 0))
        assertEquals(FormContractValidation.Valid, FormDefinitionValidator.validate(definition(listOf(valid))))
    }

    @Test
    fun percentageRequiresAnExplicitDecimalScale() {
        val base = definition().fields.single().copy(
            type = FormFieldType.PERCENTAGE,
            initialValue = null,
            semantics = FormFieldSemantics()
        )
        assertInvalid(definition(listOf(base)), "INVALID_PERCENTAGE_SEMANTICS")
        val valid = base.copy(semantics = FormFieldSemantics(decimalScale = 2))
        assertEquals(FormContractValidation.Valid, FormDefinitionValidator.validate(definition(listOf(valid))))
    }

    @Test
    fun rejectsNegativeInitialOrderPosition() {
        val base = definition().fields.single().copy(
            type = FormFieldType.ORDER,
            initialValue = FormValue.Integer(-1)
        )
        assertInvalid(definition(listOf(base)), "ORDER_MUST_BE_NON_NEGATIVE")
    }

    @Test
    fun currencyRequiresAnExplicitValidIsoCurrencyCode() {
        val base = definition().fields.single().copy(initialValue = null)
        val missing = base.copy(type = FormFieldType.CURRENCY, semantics = FormFieldSemantics())
        assertInvalid(definition(listOf(missing)), "INVALID_CURRENCY_SEMANTICS")
        val valid = missing.copy(semantics = FormFieldSemantics(currencyCode = "MZN"))
        assertEquals(FormContractValidation.Valid, FormDefinitionValidator.validate(definition(listOf(valid))))
    }

    @Test
    fun quantityRequiresStableUnitAndDeclaredPrecision() {
        val base = definition().fields.single().copy(initialValue = null)
        val missing = base.copy(type = FormFieldType.QUANTITY, semantics = FormFieldSemantics())
        assertInvalid(definition(listOf(missing)), "INVALID_QUANTITY_SEMANTICS")
        val valid = missing.copy(semantics = FormFieldSemantics(unitId = "kilogram", decimalScale = 3))
        assertEquals(FormContractValidation.Valid, FormDefinitionValidator.validate(definition(listOf(valid))))
    }

    @Test
    fun intrinsicallySensitiveTypesRaiseTheirMinimumClassification() {
        val base = definition().fields.single()
        val credential = base.copy(type = FormFieldType.CREDENTIAL, classification = FormPrivacyLevel.L0, initialValue = null)
        val result = FormDefinitionValidator.validateAndSnapshot(
            definition(listOf(credential)).copy(security = FormSecurityPolicy(defaultClassification = FormPrivacyLevel.L0))
        )
        assertTrue(result is FormDefinitionValidation.Valid)
        assertEquals(FormPrivacyLevel.L3, (result as FormDefinitionValidation.Valid).snapshot.fields.single().classification)
    }

    @Test
    fun rejectsMalformedValidationRuleParameters() {
        val rule = FormValidationRule(
            ruleId = "pattern",
            code = FormValidationCode.PATTERN,
            targetFieldId = "amount",
            parameters = mapOf("value" to "[")
        )
        assertInvalid(definition().copy(validationRules = listOf(rule)), "INVALID_VALIDATION_RULE_PARAMETERS")
    }

    @Test
    fun rejectsRegexPatternsOutsideTheBoundedSafeGrammar() {
        val base = definition().fields.single().copy(type = FormFieldType.SHORT_TEXT, initialValue = null)
        listOf("(a+)+$", "(a|aa)+$", "a*a*", "\\\\1").forEachIndexed { index, pattern ->
            val field = base.copy(validationRules = listOf(
                FormValidationRule(
                    ruleId = "unsafe.$index",
                    code = FormValidationCode.PATTERN,
                    parameters = mapOf("value" to pattern)
                )
            ))
            assertInvalid(
                definition(listOf(field)),
                "INVALID_VALIDATION_RULE_PARAMETERS"
            )
        }
    }

    @Test
    fun validateAndSnapshotReturnsTheExactImmutableValidatedDefinition() {
        val mutableFields = mutableListOf(definition().fields.single())
        val input = definition(mutableFields)
        val result = FormDefinitionValidator.validateAndSnapshot(input)
        assertTrue(result is FormDefinitionValidation.Valid)
        mutableFields.clear()
        val snapshot = (result as FormDefinitionValidation.Valid).snapshot
        assertEquals(1, snapshot.fields.size)
        try {
            (snapshot.fields as MutableList<FormFieldDefinition>).clear()
            fail("A validação devolveu uma lista modificável.")
        } catch (_: UnsupportedOperationException) {
            // Expected.
        }
    }

    @Test
    fun rejectsSecurityPolicyThatWeakensL3Protections() {
        val weakened = definition().copy(
            security = FormSecurityPolicy(
                defaultClassification = FormPrivacyLevel.L2,
                requireStrongAuthenticationForL3 = false,
                clearL3OnBackground = true
            )
        )
        assertInvalid(weakened, "L3_SECURITY_POLICY_WEAKENED")
    }

    @Test
    fun validatedSnapshotRaisesFieldClassificationToTheFormMinimum() {
        val field = definition().fields.single().copy(classification = FormPrivacyLevel.L0)
        val original = definition(listOf(field))
        val result = FormDefinitionValidator.validateAndSnapshot(original)
        assertTrue(result is FormDefinitionValidation.Valid)
        assertEquals(FormPrivacyLevel.L0, original.fields.single().classification)
        assertEquals(
            FormPrivacyLevel.L2,
            (result as FormDefinitionValidation.Valid).snapshot.fields.single().classification
        )
    }

    @Test
    fun rejectsFormattingMetadataWithInvalidAttributeKeys() {
        val field = definition().fields.single().copy(
            formatting = FormFieldFormatting(attributes = mapOf("unsafe key" to "value"))
        )
        assertInvalid(definition(listOf(field)), "INVALID_FORMATTING_ATTRIBUTES")
    }

    @Test
    fun rejectsOversizedFormattingMetadataBeforeSnapshot() {
        val field = definition().fields.single().copy(
            formatting = FormFieldFormatting(attributes = mapOf("mask" to "x".repeat(257)))
        )
        assertInvalid(definition(listOf(field)), "FORMATTING_ATTRIBUTE_LIMIT_EXCEEDED")
    }

    @Test
    fun strictSubmissionRequiresIdempotency() {
        val value = definition().copy(
            submissionPolicy = definition().submissionPolicy.copy(requireIdempotency = false)
        )
        assertInvalid(value, "STRICT_SUBMISSION_GUARANTEES_REQUIRED")
    }

    @Test
    fun strictSubmissionRequiresExpectedRevision() {
        val value = definition().copy(
            submissionPolicy = definition().submissionPolicy.copy(requireExpectedRevision = false)
        )
        assertInvalid(value, "STRICT_SUBMISSION_GUARANTEES_REQUIRED")
    }

    @Test
    fun oversizedDefinitionIsRejectedBeforeSnapshotCreation() {
        val tooManyFields = List(257) { index ->
            definition().fields.single().copy(
                fieldId = "amount_$index",
                initialValue = null
            )
        }
        assertInvalid(definition(tooManyFields), "INVALID_FIELD_COUNT")
    }

    @Test
    fun approvalSubmissionDoesNotRequireStrictModeFlags() {
        val value = definition().copy(
            submissionPolicy = definition().submissionPolicy.copy(
                mode = FormSubmissionMode.APPROVAL,
                requireIdempotency = false,
                requireExpectedRevision = false
            )
        )
        assertEquals(FormContractValidation.Valid, FormDefinitionValidator.validate(value))
    }

    @Test
    fun rejectsInvalidProviderReference() {
        val field = definition().fields.single().copy(
            type = FormFieldType.ATTACHMENT,
            initialValue = FormValue.Reference("", "file-1", "document")
        )
        assertInvalid(definition(listOf(field)), "INITIAL_VALUE_TYPE_MISMATCH")
    }

    @Test
    fun formattedTextOnlyAcceptsTheControlledMarkdownLiteFormat() {
        val base = definition().fields.single().copy(
            type = FormFieldType.FORMATTED_TEXT,
            initialValue = null
        )
        val invalid = base.copy(formatting = FormFieldFormatting(formatId = "html"))
        assertInvalid(definition(listOf(invalid)), "UNSUPPORTED_FORMATTED_TEXT_FORMAT")
        val valid = base.copy(formatting = FormFieldFormatting(formatId = "markdown_lite"))
        assertEquals(FormContractValidation.Valid, FormDefinitionValidator.validate(definition(listOf(valid))))
    }

    @Test
    fun resourceReferenceTypeMustMatchTheFieldCategory() {
        val valid = definition().fields.single().copy(
            type = FormFieldType.IMAGE,
            initialValue = FormValue.Reference("media", "image-1", "image")
        )
        assertEquals(FormContractValidation.Valid, FormDefinitionValidator.validate(definition(listOf(valid))))
        val invalid = valid.copy(initialValue = FormValue.Reference("media", "image-1", "document"))
        assertInvalid(definition(listOf(invalid)), "INITIAL_VALUE_TYPE_MISMATCH")
    }

    @Test
    fun searchStoresASelectedTypedReferenceNotTheQueryText() {
        val valid = definition().fields.single().copy(
            type = FormFieldType.SEARCH,
            initialValue = FormValue.Reference("catalog", "customer-42", "customer")
        )
        assertEquals(FormContractValidation.Valid, FormDefinitionValidator.validate(definition(listOf(valid))))
        val invalid = valid.copy(initialValue = FormValue.Text("cliente"))
        assertInvalid(definition(listOf(invalid)), "INITIAL_VALUE_TYPE_MISMATCH")
    }

    @Test
    fun rejectsValidationRuleIncompatibleWithFieldType() {
        val field = definition().fields.single().copy(
            validationRules = listOf(
                FormValidationRule(
                    ruleId = "length",
                    code = FormValidationCode.MIN_LENGTH,
                    parameters = mapOf("value" to "2")
                )
            )
        )
        assertInvalid(definition(listOf(field)), "VALIDATION_RULE_TYPE_MISMATCH")
    }

    @Test
    fun tagsRequireADeclaredSetOfStableOptions() {
        val base = definition().fields.single().copy(
            type = FormFieldType.TAGS,
            initialValue = FormValue.Selection(emptyList()),
            required = false
        )
        assertInvalid(definition(listOf(base)), "SELECTION_OPTIONS_REQUIRED")
        val configured = base.copy(
            formatting = FormFieldFormatting(options = listOf(FormOption("urgent", "Urgente")))
        )
        assertEquals(FormContractValidation.Valid, FormDefinitionValidator.validate(definition(listOf(configured))))
    }

    @Test
    fun rejectsOversizedInitialText() {
        val field = definition().fields.single().copy(
            type = FormFieldType.SHORT_TEXT,
            initialValue = FormValue.Text("x".repeat(16_385))
        )
        assertInvalid(definition(listOf(field)), "INITIAL_TEXT_TOO_LONG")
    }

    @Test
    fun rejectsUnexpectedVisibilityExpectedValue() {
        val field = definition().fields.single().copy(
            visibility = FormVisibilityRule(
                dependsOnFieldId = "amount",
                operator = FormVisibilityOperator.IS_SET,
                expectedValue = "unexpected"
            )
        )
        assertInvalid(definition(listOf(field)), "UNEXPECTED_VISIBILITY_EXPECTED_VALUE")
    }

    @Test
    fun automaticModeSelectsQuickForSmallSingleSectionForm() {
        val value = definition().copy(
            fields = listOf(
                definition().fields.single().copy(initialValue = null, fieldId = "one")
            )
        )
        assertEquals(FormModeSelection.Selected(FormMode.QUICK), FormModeSelector.select(value))
    }

    @Test
    fun automaticModeSelectsFullForMediumForm() {
        val base = definition().fields.single().copy(initialValue = null)
        val sections = listOf(
            FormSectionDefinition("first", "Primeira", 0),
            FormSectionDefinition("second", "Segunda", 1)
        )
        val fields = listOf(
            base.copy(fieldId = "one", sectionId = "first"),
            base.copy(fieldId = "two", sectionId = "second"),
            base.copy(fieldId = "three", sectionId = "second"),
            base.copy(fieldId = "four", sectionId = "second"),
            base.copy(fieldId = "five", sectionId = "second")
        )
        val value = definition(fields).copy(sections = sections)
        assertEquals(FormModeSelection.Selected(FormMode.FULL), FormModeSelector.select(value))
    }

    @Test
    fun automaticModeSelectsMultiStepForThreeOrMoreSections() {
        val value = definition().copy(
            fields = listOf(definition().fields.single().copy(sectionId = "one")),
            sections = listOf(
                FormSectionDefinition("one", "Um", 0),
                FormSectionDefinition("two", "Dois", 1),
                FormSectionDefinition("three", "Três", 2)
            )
        )
        assertEquals(FormModeSelection.Selected(FormMode.MULTI_STEP), FormModeSelector.select(value))
    }

    @Test
    fun automaticModeSelectsFullForMoreThanEightFieldsInOneSection() {
        val base = definition().fields.single().copy(initialValue = null)
        val fields = (1..9).map { base.copy(fieldId = "field_$it") }
        assertEquals(
            FormModeSelection.Selected(FormMode.FULL),
            FormModeSelector.select(definition(fields))
        )
    }

    @Test
    fun automaticModeSelectsMultiStepForMoreThanEightFieldsAcrossRealSections() {
        val base = definition().fields.single().copy(initialValue = null)
        val sections = listOf(
            FormSectionDefinition("first", "Primeira", 0),
            FormSectionDefinition("second", "Segunda", 1)
        )
        val fields = (1..9).map { index ->
            base.copy(
                fieldId = "field_$index",
                sectionId = if (index <= 4) "first" else "second"
            )
        }
        assertEquals(
            FormModeSelection.Selected(FormMode.MULTI_STEP),
            FormModeSelector.select(definition(fields).copy(sections = sections))
        )
    }

    @Test
    fun automaticModeKeepsComplexVisibilityChainInFullWhenOnlyOneSectionExists() {
        val base = definition().fields.single().copy(type = FormFieldType.SHORT_TEXT, initialValue = null)
        val first = base.copy(fieldId = "first")
        val second = base.copy(
            fieldId = "second",
            visibility = FormVisibilityRule("first", FormVisibilityOperator.IS_SET)
        )
        val third = base.copy(
            fieldId = "third",
            visibility = FormVisibilityRule("second", FormVisibilityOperator.IS_SET)
        )
        assertEquals(
            FormModeSelection.Selected(FormMode.FULL),
            FormModeSelector.select(definition(listOf(first, second, third)))
        )
    }

    @Test
    fun automaticModeSelectsMultiStepForComplexVisibilityChainAcrossSections() {
        val base = definition().fields.single().copy(type = FormFieldType.SHORT_TEXT, initialValue = null)
        val first = base.copy(fieldId = "first", sectionId = "first")
        val second = base.copy(
            fieldId = "second",
            sectionId = "second",
            visibility = FormVisibilityRule("first", FormVisibilityOperator.IS_SET)
        )
        val third = base.copy(
            fieldId = "third",
            sectionId = "second",
            visibility = FormVisibilityRule("second", FormVisibilityOperator.IS_SET)
        )
        val sections = listOf(
            FormSectionDefinition("first", "Primeira", 0),
            FormSectionDefinition("second", "Segunda", 1)
        )
        assertEquals(
            FormModeSelection.Selected(FormMode.MULTI_STEP),
            FormModeSelector.select(definition(listOf(first, second, third)).copy(sections = sections))
        )
    }

    @Test
    fun explicitQuickPolicyIsRejectedWhenProgressionIsRequired() {
        val value = definition().copy(
            modePolicy = FormModePolicy.QUICK_ONLY,
            fields = listOf(definition().fields.single().copy(sectionId = "one")),
            sections = listOf(
                FormSectionDefinition("one", "Um", 0),
                FormSectionDefinition("two", "Dois", 1),
                FormSectionDefinition("three", "Três", 2)
            )
        )
        assertEquals(
            FormModeSelection.Rejected(listOf("QUICK_MODE_INCOMPATIBLE_WITH_FORM_COMPLEXITY")),
            FormModeSelector.select(value)
        )
    }

    @Test
    fun explicitFullPolicyIsRejectedWhenProgressionIsRequired() {
        val sections = listOf(
            FormSectionDefinition("first", "Primeira", 0),
            FormSectionDefinition("second", "Segunda", 1)
        )
        val fields = (1..9).map { index ->
            definition().fields.single().copy(
                fieldId = "field_$index",
                sectionId = if (index <= 4) "first" else "second",
                initialValue = null
            )
        }
        val value = definition(fields).copy(
            modePolicy = FormModePolicy.FULL_ONLY,
            sections = sections
        )
        assertEquals(
            FormModeSelection.Rejected(listOf("FULL_MODE_CANNOT_SATISFY_REQUIRED_PROGRESSION")),
            FormModeSelector.select(value)
        )
    }

    @Test
    fun explicitMultiStepPolicyIsRejectedWithoutRealSections() {
        val value = definition().copy(modePolicy = FormModePolicy.MULTI_STEP_ONLY)
        assertEquals(
            FormModeSelection.Rejected(listOf("MULTI_STEP_REQUIRES_MULTIPLE_SECTIONS")),
            FormModeSelector.select(value)
        )
    }

    @Test
    fun explicitMultiStepPolicyIsHonouredWithRealSections() {
        val value = definition().copy(
            modePolicy = FormModePolicy.MULTI_STEP_ONLY,
            sections = listOf(
                FormSectionDefinition("main", "Principal", 0),
                FormSectionDefinition("details", "Detalhes", 1)
            )
        )
        assertEquals(FormModeSelection.Selected(FormMode.MULTI_STEP), FormModeSelector.select(value))
    }

    @Test
    fun modeSelectionRejectsInvalidDefinition() {
        val value = definition().copy(fields = emptyList())
        assertTrue(FormModeSelector.select(value) is FormModeSelection.Rejected)
    }

    @Test
    fun immutableSnapshotFreezesRelationalSelectionConstants() {
        val source = definition().fields.single().copy(
            fieldId = "category",
            type = FormFieldType.MULTI_SELECTION,
            initialValue = FormValue.Selection(listOf("a")),
            formatting = FormFieldFormatting(options = listOf(FormOption("a", "A")))
        )
        val target = source.copy(
            fieldId = "note",
            type = FormFieldType.LONG_TEXT,
            initialValue = null,
            formatting = FormFieldFormatting()
        )
        val mutableExpectedIds = mutableListOf("a")
        val value = definition(listOf(source, target)).copy(
            relationalRules = listOf(
                FormRelationalRule(
                    ruleId = "category.required",
                    sourceFieldId = "category",
                    operator = FormRelationalOperator.REQUIRED_IF_EQUALS,
                    targetFieldId = "note",
                    expectedValue = FormValue.Selection(mutableExpectedIds),
                    code = "NOTE_REQUIRED"
                )
            )
        )
        val snapshot = value.immutableSnapshot()
        mutableExpectedIds += "b"
        val frozen = snapshot.relationalRules.single().expectedValue as FormValue.Selection
        assertEquals(listOf("a"), frozen.selectedIds)
    }

    @Test
    fun acceptsTypedRelationalDateRule() {
        val start = definition().fields.single().copy(
            fieldId = "start",
            type = FormFieldType.DATE,
            initialValue = FormValue.DateValue("2026-12-01")
        )
        val end = start.copy(fieldId = "end", initialValue = FormValue.DateValue("2026-12-02"))
        val value = definition(listOf(start, end)).copy(
            relationalRules = listOf(
                FormRelationalRule(
                    ruleId = "date.order",
                    sourceFieldId = "start",
                    operator = FormRelationalOperator.LESS_THAN,
                    targetFieldId = "end",
                    code = "DATE_ORDER"
                )
            )
        )
        assertEquals(FormContractValidation.Valid, FormDefinitionValidator.validate(value))
    }

    @Test
    fun rejectsRelationalRuleWithUnknownTarget() {
        val source = definition().fields.single().copy(
            fieldId = "start",
            type = FormFieldType.DATE,
            initialValue = FormValue.DateValue("2026-12-01")
        )
        val value = definition(listOf(source)).copy(
            relationalRules = listOf(
                FormRelationalRule(
                    "date.order", "start", FormRelationalOperator.LESS_THAN,
                    "missing", code = "DATE_ORDER"
                )
            )
        )
        assertInvalid(value, "UNKNOWN_RELATIONAL_TARGET_FIELD")
    }

    @Test
    fun rejectsIncompatibleRelationalComparisonTypes() {
        val date = definition().fields.single().copy(
            fieldId = "date",
            type = FormFieldType.DATE,
            initialValue = FormValue.DateValue("2026-12-01")
        )
        val amount = definition().fields.single().copy(
            fieldId = "amount",
            type = FormFieldType.CURRENCY,
            initialValue = FormValue.Decimal("10.00")
        )
        val value = definition(listOf(date, amount)).copy(
            relationalRules = listOf(
                FormRelationalRule(
                    "invalid.compare", "date", FormRelationalOperator.LESS_THAN,
                    "amount", code = "INVALID_COMPARE"
                )
            )
        )
        assertInvalid(value, "RELATIONAL_FIELD_TYPE_MISMATCH")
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
    @Test
    fun rejectsMalformedInitialReferenceThroughSharedTypeCompatibility() {
        val field = definition().fields.single().copy(
            fieldId = "attachment",
            type = FormFieldType.ATTACHMENT,
            initialValue = FormValue.Reference(
                providerId = "invalid provider",
                referenceId = "file-1",
                referenceType = "document"
            )
        )
        assertInvalid(definition(listOf(field)), "INITIAL_VALUE_TYPE_MISMATCH")
    }
}
