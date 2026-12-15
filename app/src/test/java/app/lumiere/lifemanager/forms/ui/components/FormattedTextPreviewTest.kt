package app.lumiere.lifemanager.forms.ui.components

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattedTextPreviewTest {
    @Test
    fun interpretsOnlyTheSupportedBoldAndItalicMarkers() {
        val preview = buildSafeFormattedText("**Forte** e _inclinado_ <script>alert(1)</script>")

        assertEquals("Forte e inclinado <script>alert(1)</script>", preview.text)
        assertTrue(preview.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(preview.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
    }

    @Test
    fun keepsUnclosedMarkersAsLiteralText() {
        val preview = buildSafeFormattedText("Texto **sem fecho _também")

        assertEquals("Texto **sem fecho _também", preview.text)
        assertTrue(preview.spanStyles.isEmpty())
    }
}
