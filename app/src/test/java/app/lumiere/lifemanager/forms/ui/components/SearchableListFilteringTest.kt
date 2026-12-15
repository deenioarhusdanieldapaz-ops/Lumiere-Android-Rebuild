package app.lumiere.lifemanager.forms.ui.components

import app.lumiere.lifemanager.forms.domain.FormOption
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchableListFilteringTest {
    @Test
    fun filtersLabelsWithoutChangingStableOptionIds() {
        val options = listOf(
            FormOption("first_aid", "Primeiros socorros"),
            FormOption("irrigation", "Irrigação manual"),
            FormOption("harvest", "Corte de cana")
        )

        val filtered = filterFormOptions(options, "IRRIGA")

        assertEquals(listOf(FormOption("irrigation", "Irrigação manual")), filtered)
    }

    @Test
    fun blankQueryPreservesTheWholeDeclaredOptionList() {
        val options = listOf(FormOption("one", "Um"), FormOption("two", "Dois"))

        assertEquals(options, filterFormOptions(options, "  "))
    }
}
