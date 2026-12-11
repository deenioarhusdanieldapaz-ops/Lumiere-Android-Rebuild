package app.lumiere.lifemanager.cards.ui

import app.lumiere.lifemanager.cards.domain.UniversalCardVariant
import org.junit.Assert.assertEquals
import org.junit.Test

class CardDestinationTest {

    @Test
    fun mapsEveryCardVariantToItsOwnDestination() {
        val mappings = mapOf(
            UniversalCardVariant.SUMMARY to CardDestination.SUMMARY,
            UniversalCardVariant.TASK to CardDestination.TASKS,
            UniversalCardVariant.HABIT to CardDestination.HABITS,
            UniversalCardVariant.PROJECT to CardDestination.PROJECTS,
            UniversalCardVariant.INSIGHT to CardDestination.INSIGHTS,
            UniversalCardVariant.ALERT to CardDestination.ALERTS,
            UniversalCardVariant.APPROVAL to CardDestination.APPROVALS,
            UniversalCardVariant.EVENT to CardDestination.EVENTS,
            UniversalCardVariant.ENTITY to CardDestination.ENTITIES
        )

        mappings.forEach { (variant, expectedDestination) ->
            assertEquals(expectedDestination, destinationFor(variant))
        }
        assertEquals(9, mappings.values.toSet().size)
    }
}
