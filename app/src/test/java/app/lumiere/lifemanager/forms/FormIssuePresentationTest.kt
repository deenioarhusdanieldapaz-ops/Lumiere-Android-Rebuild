package app.lumiere.lifemanager.forms

import app.lumiere.lifemanager.forms.ui.FormIssuePresentation
import app.lumiere.lifemanager.forms.ui.formIssueMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FormIssuePresentationTest {
    @Test
    fun knownValidationCodesUseSafePortugueseMessages() {
        assertEquals("Este campo é obrigatório.", formIssueMessage("REQUIRED"))
        assertEquals("O valor ultrapassa o máximo permitido.", formIssueMessage("MAX_VALUE"))
        assertEquals("A data inicial deve ser anterior à data final.", formIssueMessage("DATE_ORDER"))
    }

    @Test
    fun unknownAndInternalCodesNeverAppearInUserMessage() {
        val internalCode = "INTERNAL_DATABASE_FAILURE_987"
        val message = formIssueMessage(internalCode)
        assertEquals("Verifique este campo e tente novamente.", message)
        assertFalse(message.contains(internalCode))
    }

    @Test
    fun rawValuesAreNeverInterpolatedIntoMessages() {
        val message = formIssueMessage("INVALID_FORMAT")
        assertEquals("O formato introduzido não é válido.", message)
        assertFalse(message.contains("123456"))
    }
}
