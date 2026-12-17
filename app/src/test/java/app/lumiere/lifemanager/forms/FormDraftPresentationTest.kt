package app.lumiere.lifemanager.forms

import app.lumiere.lifemanager.forms.domain.FormSessionStatus
import app.lumiere.lifemanager.forms.ui.shouldPresentDraftStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormDraftPresentationTest {
    @Test
    fun accessDeniedHidesDraftStatusAndActions() {
        assertFalse(shouldPresentDraftStatus(FormSessionStatus.ACCESS_DENIED))
    }

    @Test
    fun otherSessionStatesMayPresentDraftStatus() {
        assertTrue(shouldPresentDraftStatus(FormSessionStatus.EDITING))
        assertTrue(shouldPresentDraftStatus(FormSessionStatus.VALIDATION_FAILED))
    }
}
