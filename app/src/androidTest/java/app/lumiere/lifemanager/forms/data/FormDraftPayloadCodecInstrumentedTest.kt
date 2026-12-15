package app.lumiere.lifemanager.forms.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lumiere.lifemanager.forms.domain.FormFrequencyUnit
import app.lumiere.lifemanager.forms.domain.FormValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FormDraftPayloadCodecInstrumentedTest {
    @Test
    fun roundTripPreservesExactDecimalAndTypedValues() {
        val payload = FormDraftPayload(
            currentSectionIndex = 2,
            sessionStatus = "EDITING",
            values = mapOf(
                "amount" to FormValue.Decimal("12345678901234567890.000001"),
                "count" to FormValue.Integer(42L),
                "enabled" to FormValue.BooleanValue(true),
                "frequency" to FormValue.FrequencyValue(3, FormFrequencyUnit.WEEK),
                "selection" to FormValue.Selection(listOf("one", "two")),
                "note" to FormValue.Text("texto privado")
            ),
            validatedSectionIndexes = setOf(0, 1)
        )

        val decoded = FormDraftPayloadCodec.decode(FormDraftPayloadCodec.encode(payload))

        assertEquals(payload.currentSectionIndex, decoded.currentSectionIndex)
        assertEquals(payload.sessionStatus, decoded.sessionStatus)
        assertEquals("12345678901234567890.000001",
            (decoded.values["amount"] as FormValue.Decimal).exactValue)
        assertEquals(payload.values, decoded.values)
        assertEquals(setOf(0, 1), decoded.validatedSectionIndexes)
    }

    @Test
    fun roundTripPreservesTagsResourcesSearchReferencesAndUnansweredValues() {
        val payload = FormDraftPayload(
            currentSectionIndex = 0,
            sessionStatus = "EDITING",
            values = mapOf(
                "tags" to FormValue.Selection(listOf("urgent", "follow_up")),
                "image" to FormValue.Reference("media_store", "img-42", "image"),
                "document" to FormValue.Reference("document_store", "doc-17", "document"),
                "search_result" to FormValue.Reference("contacts", "contact-9", "contact"),
                "toggle_false" to FormValue.BooleanValue(false),
                "empty_text" to FormValue.Text(""),
                "unanswered" to null,
                "formatted" to FormValue.Text("**negrito** <script>literal</script>")
            )
        )

        val restored = FormDraftPayloadCodec.decode(FormDraftPayloadCodec.encode(payload))

        assertEquals(payload.values, restored.values)
    }

    @Test
    fun unknownTypedFieldIsPreservedAcrossDecodeAndEncode() {
        val legacy = """{"formatVersion":1,"currentSectionIndex":0,"sessionStatus":"EDITING","values":{"futureField":{"type":"FUTURE_TYPE","payload":{"x":7}}},"validatedSectionIndexes":[]}"""
        val decoded = FormDraftPayloadCodec.decode(legacy.toByteArray())
        assertTrue(decoded.unknownFieldValues.containsKey("futureField"))

        val redecoded = FormDraftPayloadCodec.decode(FormDraftPayloadCodec.encode(decoded))
        assertEquals(
            decoded.unknownFieldValues["futureField"],
            redecoded.unknownFieldValues["futureField"]
        )
    }

    @Test
    fun submittingStateCannotBeRestoredFromDraft() {
        val invalid = FormDraftPayload(
            currentSectionIndex = 0,
            sessionStatus = "SUBMITTING",
            values = emptyMap()
        )
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            FormDraftPayloadCodec.encode(invalid)
        }
    }

}
