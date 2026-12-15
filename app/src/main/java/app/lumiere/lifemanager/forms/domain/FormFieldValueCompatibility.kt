package app.lumiere.lifemanager.forms.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime

/**
 * Single authority for the semantic compatibility of a field type and its value.
 * Both definition validation and runtime value validation must use this contract.
 */
internal object FormFieldValueCompatibility {
    private val stableId = Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")

    fun accepts(type: FormFieldType, value: FormValue): Boolean = when (type) {
        FormFieldType.INTEGER, FormFieldType.ORDER -> value is FormValue.Integer
        FormFieldType.DECIMAL, FormFieldType.CURRENCY, FormFieldType.PERCENTAGE,
        FormFieldType.QUANTITY, FormFieldType.FINANCIAL -> value is FormValue.Decimal
        FormFieldType.TOGGLE, FormFieldType.CHECKBOX -> value is FormValue.BooleanValue
        FormFieldType.DATE -> value is FormValue.DateValue &&
            runCatching { LocalDate.parse(value.isoDate) }.isSuccess
        FormFieldType.TIME -> value is FormValue.TimeValue &&
            runCatching { LocalTime.parse(value.isoTime) }.isSuccess
        FormFieldType.DATE_TIME -> value is FormValue.DateTimeValue &&
            runCatching { OffsetDateTime.parse(value.isoDateTime) }.isSuccess
        FormFieldType.DATE_TIME_INTERVAL -> value is FormValue.DateTimeIntervalValue &&
            runCatching {
                OffsetDateTime.parse(value.start).isBefore(OffsetDateTime.parse(value.end))
            }.getOrDefault(false)
        FormFieldType.DURATION -> value is FormValue.DurationValue &&
            value.seconds >= 0 && value.nanos in 0..999_999_999
        FormFieldType.FREQUENCY -> value is FormValue.FrequencyValue &&
            value.intervalCount > 0
        FormFieldType.SINGLE_SELECTION, FormFieldType.MULTI_SELECTION,
        FormFieldType.SEARCHABLE_LIST, FormFieldType.EXCLUSIVE_OPTIONS,
        FormFieldType.PRIORITY, FormFieldType.STATE, FormFieldType.CATEGORY,
        FormFieldType.TAGS -> value is FormValue.Selection
        FormFieldType.ATTACHMENT, FormFieldType.IMAGE, FormFieldType.DOCUMENT,
        FormFieldType.LOCATION, FormFieldType.CONTACT, FormFieldType.RELATION,
        FormFieldType.REFERENCE -> value is FormValue.Reference &&
            stableId.matches(value.providerId) &&
            stableId.matches(value.referenceType) &&
            value.referenceId.isNotBlank() &&
            value.referenceId.codePointCount(0, value.referenceId.length) <= 256
        else -> value is FormValue.Text
    }
}
