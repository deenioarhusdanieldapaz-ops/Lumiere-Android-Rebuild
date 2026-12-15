package app.lumiere.lifemanager.forms.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FormDraftPresentationTest {
    @Test
    fun savingAndSavedStatesAreDistinct() {
        assertEquals(
            "A guardar rascunho…",
            formDraftStatusMessage(FormDraftPresentationState.Saving)
        )
        assertEquals(
            "Rascunho guardado neste dispositivo.",
            formDraftStatusMessage(FormDraftPresentationState.Saved)
        )
    }

    @Test
    fun failureCodesAreNeverShownToTheUser() {
        val secretLikeCode = "PRIVATE_FIELD_VALUE_123"
        val saveMessage = formDraftStatusMessage(
            FormDraftPresentationState.SaveFailed(secretLikeCode)
        )
        val recoveryMessage = formDraftStatusMessage(
            FormDraftPresentationState.RecoveryFailed(secretLikeCode)
        )

        assertFalse(saveMessage.contains(secretLikeCode))
        assertFalse(recoveryMessage.contains(secretLikeCode))
    }

    @Test
    fun recoveryRequiresAnExplicitChoiceAndNeverClaimsSubmission() {
        val message = formDraftStatusMessage(
            FormDraftPresentationState.RecoveryAvailable("draft-123")
        )

        assertEquals(
            "Existe um rascunho disponível. Escolha continuar ou descartar.",
            message
        )
        assertFalse(message.contains("submetido", ignoreCase = true))
    }

    @Test
    fun recoveredAndExpiredStatesRemainDistinct() {
        assertEquals(
            "Rascunho recuperado. Reveja os dados antes de continuar.",
            formDraftStatusMessage(FormDraftPresentationState.Recovered)
        )
        assertEquals(
            "Este rascunho expirou e já não pode ser recuperado.",
            formDraftStatusMessage(FormDraftPresentationState.Expired)
        )
    }
}
