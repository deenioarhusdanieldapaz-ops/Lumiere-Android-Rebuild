package app.lumiere.lifemanager.forms

import app.lumiere.lifemanager.forms.data.FormDraftPayload
import app.lumiere.lifemanager.forms.data.FormDraftPayloadCodec
import app.lumiere.lifemanager.forms.domain.FormValue
import org.junit.Assert.assertEquals
import org.junit.Test

class FormDraftPayloadCodecTest {
    @Test
    fun roundTripsTypedSelectionsAndResourceReferencesWithoutLosingUnansweredValues() {
        val payload = FormDraftPayload(
            currentSectionIndex = 0,
            sessionStatus = "EDITING",
            values = mapOf(
                "tags" to FormValue.Selection(listOf("urgent", "follow_up")),
                "image" to FormValue.Reference("media_store", "img-42", "image"),
                "document" to FormValue.Reference("document_store", "doc-17", "document"),
                "search_result" to FormValue.Reference("contacts", "contact-9", "contact"),
                "toggle_false" to FormValue.BooleanValue(false),
                "unanswered" to null
            )
        )

        val restored = FormDraftPayloadCodec.decode(FormDraftPayloadCodec.encode(payload))

        assertEquals(payload, restored)
    }

    @Test
    fun roundTripsFormattedTextAsPlainTextWithoutInterpretingMarkup() {
        val original = FormValue.Text("Texto **simples** <script>não executar</script>")
        val payload = FormDraftPayload(
            currentSectionIndex = 0,
            sessionStatus = "EDITING",
            values = mapOf("description" to original)
        )

        val restored = FormDraftPayloadCodec.decode(FormDraftPayloadCodec.encode(payload))

        assertEquals(original, restored.values["description"])
    }
}
