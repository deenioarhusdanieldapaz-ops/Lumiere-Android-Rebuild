package app.lumiere.lifemanager.forms.data

import app.lumiere.lifemanager.forms.domain.FormFrequencyUnit
import app.lumiere.lifemanager.forms.domain.FormValue
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

data class FormDraftPayload(
    val currentSectionIndex: Int,
    val sessionStatus: String,
    val values: Map<String, FormValue?>,
    val unknownFieldValues: Map<String, String> = emptyMap(),
    val validatedSectionIndexes: Set<Int> = emptySet()
)

object FormDraftPayloadCodec {
    const val FORMAT_VERSION = 1
    private const val MAX_PAYLOAD_BYTES = 512 * 1024
    private const val MAX_FIELDS = 256
    private const val MAX_FIELD_ID_LENGTH = 128
    private const val MAX_RAW_VALUE_LENGTH = 16_384
    private val SAFE_DRAFT_SESSION_STATUSES = setOf("EDITING", "VALIDATION_FAILED")

    fun encode(payload: FormDraftPayload): ByteArray {
        require(payload.currentSectionIndex >= 0)
        require(payload.sessionStatus in SAFE_DRAFT_SESSION_STATUSES) {
            "O estado da sessão não pode ser restaurado como rascunho."
        }
        require(payload.values.size <= MAX_FIELDS)
        require(payload.unknownFieldValues.size <= MAX_FIELDS)
        require((payload.values.keys + payload.unknownFieldValues.keys).toSet().size <= MAX_FIELDS)
        require(payload.validatedSectionIndexes.size <= 64)
        val root = JSONObject()
            .put("formatVersion", FORMAT_VERSION)
            .put("currentSectionIndex", payload.currentSectionIndex)
            .put("sessionStatus", payload.sessionStatus)
        val values = JSONObject()
        payload.values.forEach { (fieldId, value) ->
            requireValidFieldId(fieldId)
            values.put(fieldId, value?.let(::encodeValue) ?: JSONObject.NULL)
        }
        payload.unknownFieldValues.forEach { (fieldId, raw) ->
            requireValidFieldId(fieldId)
            require(raw.length <= MAX_RAW_VALUE_LENGTH)
            if (!values.has(fieldId)) values.put(fieldId, JSONTokener(raw).nextValue())
        }
        root.put("values", values)
        root.put("validatedSectionIndexes", JSONArray().apply {
            payload.validatedSectionIndexes.sorted().forEach {
                require(it >= 0)
                put(it)
            }
        })
        val bytes = root.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_PAYLOAD_BYTES) {
            "O rascunho excede o limite permitido."
        }
        return bytes
    }

    fun decode(bytes: ByteArray): FormDraftPayload {
        require(bytes.isNotEmpty() && bytes.size <= MAX_PAYLOAD_BYTES)
        val root = JSONObject(bytes.toString(Charsets.UTF_8))
        require(root.getInt("formatVersion") == FORMAT_VERSION)
        val encodedValues = root.getJSONObject("values")
        require(encodedValues.length() <= MAX_FIELDS)
        val values = linkedMapOf<String, FormValue?>()
        val unknown = linkedMapOf<String, String>()
        val keys = encodedValues.keys()
        while (keys.hasNext()) {
            val fieldId = keys.next()
            requireValidFieldId(fieldId)
            val raw = encodedValues.get(fieldId)
            when {
                raw == JSONObject.NULL -> values[fieldId] = null
                raw is JSONObject -> {
                    val parsed = runCatching { decodeValue(raw) }.getOrNull()
                    if (parsed == null) unknown[fieldId] = raw.toString()
                    else values[fieldId] = parsed
                }
                raw is String -> unknown[fieldId] = JSONObject.quote(raw)
                else -> unknown[fieldId] = raw.toString()
            }
        }
        val validated = linkedSetOf<Int>()
        val indexes = root.optJSONArray("validatedSectionIndexes") ?: JSONArray()
        for (i in 0 until indexes.length()) {
            val index = indexes.getInt(i)
            require(index >= 0)
            validated += index
        }
        return FormDraftPayload(
            currentSectionIndex = root.getInt("currentSectionIndex").also { require(it >= 0) },
            sessionStatus = root.getString("sessionStatus").also {
                require(it in SAFE_DRAFT_SESSION_STATUSES)
            },
            values = values,
            unknownFieldValues = unknown,
            validatedSectionIndexes = validated
        )
    }

    private fun encodeValue(value: FormValue): JSONObject = when (value) {
        is FormValue.Text -> JSONObject().put("type", "TEXT").put("value", value.value)
        is FormValue.Integer -> JSONObject().put("type", "INTEGER").put("value", value.value)
        is FormValue.Decimal -> JSONObject().put("type", "DECIMAL").put("value", value.exactValue)
        is FormValue.BooleanValue -> JSONObject().put("type", "BOOLEAN").put("value", value.value)
        is FormValue.DateValue -> JSONObject().put("type", "DATE").put("value", value.isoDate)
        is FormValue.TimeValue -> JSONObject().put("type", "TIME").put("value", value.isoTime)
        is FormValue.DateTimeValue -> JSONObject().put("type", "DATE_TIME").put("value", value.isoDateTime)
        is FormValue.DateTimeIntervalValue -> JSONObject().put("type", "DATE_TIME_INTERVAL")
            .put("start", value.start).put("end", value.end)
        is FormValue.DurationValue -> JSONObject().put("type", "DURATION")
            .put("seconds", value.seconds).put("nanos", value.nanos)
        is FormValue.FrequencyValue -> JSONObject().put("type", "FREQUENCY")
            .put("count", value.intervalCount).put("unit", value.unit.name)
        is FormValue.Selection -> JSONObject().put("type", "SELECTION")
            .put("ids", JSONArray(value.selectedIds))
        is FormValue.Reference -> JSONObject().put("type", "REFERENCE")
            .put("providerId", value.providerId).put("referenceId", value.referenceId)
            .put("referenceType", value.referenceType)
    }

    private fun decodeValue(value: JSONObject): FormValue = when (value.getString("type")) {
        "TEXT" -> FormValue.Text(value.getString("value"))
        "INTEGER" -> FormValue.Integer(value.getLong("value"))
        "DECIMAL" -> FormValue.Decimal(value.getString("value"))
        "BOOLEAN" -> FormValue.BooleanValue(value.getBoolean("value"))
        "DATE" -> FormValue.DateValue(value.getString("value"))
        "TIME" -> FormValue.TimeValue(value.getString("value"))
        "DATE_TIME" -> FormValue.DateTimeValue(value.getString("value"))
        "DATE_TIME_INTERVAL" -> FormValue.DateTimeIntervalValue(
            value.getString("start"), value.getString("end")
        )
        "DURATION" -> FormValue.DurationValue(
            value.getLong("seconds"), value.getInt("nanos")
        )
        "FREQUENCY" -> FormValue.FrequencyValue(
            value.getInt("count"), FormFrequencyUnit.valueOf(value.getString("unit"))
        )
        "SELECTION" -> {
            val ids = value.getJSONArray("ids")
            require(ids.length() <= 128)
            FormValue.Selection((0 until ids.length()).map { ids.getString(it) })
        }
        "REFERENCE" -> FormValue.Reference(
            value.getString("providerId"), value.getString("referenceId"),
            value.getString("referenceType")
        )
        else -> throw IllegalArgumentException("Tipo de valor desconhecido.")
    }

    private fun requireValidFieldId(fieldId: String) {
        require(fieldId.length in 1..MAX_FIELD_ID_LENGTH &&
            fieldId.matches(Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")))
    }
}
