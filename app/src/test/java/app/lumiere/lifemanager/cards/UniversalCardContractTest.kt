package app.lumiere.lifemanager.cards

import app.lumiere.lifemanager.cards.domain.CardAccessPolicy
import app.lumiere.lifemanager.cards.domain.CardContractValidation
import app.lumiere.lifemanager.cards.domain.CardPrivacyLevel
import app.lumiere.lifemanager.cards.domain.PublicCardFeed
import app.lumiere.lifemanager.cards.domain.UniversalCard
import app.lumiere.lifemanager.cards.domain.UniversalCardAction
import app.lumiere.lifemanager.cards.domain.UniversalCardContent
import app.lumiere.lifemanager.cards.domain.UniversalCardContractValidator
import app.lumiere.lifemanager.cards.domain.UniversalCardVariant
import app.lumiere.lifemanager.cards.domain.toUniversalCardPrivacyLevel
import app.lumiere.lifemanager.notifications.NotificationPrivacyLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalCardContractTest {
    private fun card(
        privacy: CardPrivacyLevel = CardPrivacyLevel.L0,
        version: Int = 1,
        variant: UniversalCardVariant = UniversalCardVariant.SUMMARY,
        content: UniversalCardContent = UniversalCardContent.Summary("12")
    ) = UniversalCard(
        stableId = "card-1",
        sourceModuleId = "tasks",
        variant = variant,
        title = "Resumo",
        content = content,
        privacyLevel = privacy,
        accessibilityLabel = "Cartão de resumo",
        contractVersion = version
    )

    private fun assertInvalid(card: UniversalCard, reason: String) {
        val result = UniversalCardContractValidator.validate(card)
        assertTrue(result is CardContractValidation.Invalid)
        assertTrue((result as CardContractValidation.Invalid).reasons.contains(reason))
    }

    @Test
    fun defaultsPrivacyToInternalL1() {
        val cardWithoutPrivacyArgument = UniversalCard(
            stableId = "card-default-privacy",
            sourceModuleId = "tasks",
            variant = UniversalCardVariant.SUMMARY,
            title = "Resumo",
            content = UniversalCardContent.Summary("12"),
            accessibilityLabel = "Cartão de resumo"
        )
        assertEquals(CardPrivacyLevel.L1, cardWithoutPrivacyArgument.privacyLevel)
        assertFalse(CardAccessPolicy.canDisplay(cardWithoutPrivacyArgument.privacyLevel))
    }

    @Test
    fun publicFeedFiltersPrivateCardsBeforeUiDelivery() {
        val publicCard = card(privacy = CardPrivacyLevel.L0)
        val internalCard = card(privacy = CardPrivacyLevel.L1).copy(stableId = "internal")
        val privateCard = card(privacy = CardPrivacyLevel.L2).copy(stableId = "private")
        val restrictedCard = card(privacy = CardPrivacyLevel.L3).copy(stableId = "restricted")

        val feed = PublicCardFeed.from(
            listOf(publicCard, internalCard, privateCard, restrictedCard)
        )

        assertEquals(listOf("card-1"), feed.cards.map { it.stableId })
        assertTrue(feed.cards.all { it.privacyLevel == CardPrivacyLevel.L0 })
    }

    @Test
    fun publicFeedSnapshotsAreImmutable() {
        val source = card().copy(
            secondaryActions = mutableListOf(UniversalCardAction("open", "Abrir", true)),
            metadata = mutableMapOf("origin" to "tasks")
        )
        val feed = PublicCardFeed.from(listOf(source))
        val delivered = feed.cards.single()

        assertTrue(runCatching { (feed.cards as MutableList).clear() }.isFailure)
        assertTrue(runCatching {
            (delivered.metadata as MutableMap)["origin"] = "changed"
        }.isFailure)
        assertTrue(runCatching {
            (delivered.secondaryActions as MutableList).clear()
        }.isFailure)
    }

    @Test
    fun acceptsValidSummaryContract() {
        assertEquals(CardContractValidation.Valid, UniversalCardContractValidator.validate(card()))
    }

    @Test
    fun rejectsUnsupportedContractVersion() {
        assertInvalid(card(version = 99), "UNSUPPORTED_CONTRACT_VERSION")
    }

    @Test
    fun rejectsContentVariantMismatch() {
        assertInvalid(card(variant = UniversalCardVariant.TASK), "CONTENT_VARIANT_MISMATCH")
    }

    @Test
    fun hidesNonPublicContentWithoutAuthorization() {
        assertTrue(CardAccessPolicy.canDisplay(CardPrivacyLevel.L0))
        assertFalse(CardAccessPolicy.canDisplay(CardPrivacyLevel.L1))
        assertFalse(CardAccessPolicy.canDisplay(CardPrivacyLevel.L2))
        assertFalse(CardAccessPolicy.canDisplay(CardPrivacyLevel.L3))
    }

    @Test
    fun authorizationIsLevelBounded() {
        assertTrue(CardAccessPolicy.canDisplay(CardPrivacyLevel.L1, CardPrivacyLevel.L2))
        assertTrue(CardAccessPolicy.canDisplay(CardPrivacyLevel.L2, CardPrivacyLevel.L2))
        assertFalse(CardAccessPolicy.canDisplay(CardPrivacyLevel.L3, CardPrivacyLevel.L2))
    }

    @Test
    fun definesAllNineRequiredVariants() {
        assertEquals(
            setOf("SUMMARY", "TASK", "HABIT", "PROJECT", "INSIGHT", "ALERT", "APPROVAL", "EVENT", "ENTITY"),
            UniversalCardVariant.values().map { it.name }.toSet()
        )
    }

    @Test
    fun validatesContentContractForEachOfTheNineVariants() {
        val contents = listOf(
            UniversalCardContent.Summary("12"),
            UniversalCardContent.Task("Concluir tarefa"),
            UniversalCardContent.Habit("Ler", "3 dias"),
            UniversalCardContent.Project("Projeto", "Planeamento", 40),
            UniversalCardContent.Insight("Análise disponível"),
            UniversalCardContent.Alert("Atenção necessária"),
            UniversalCardContent.Approval("Aguarda decisão"),
            UniversalCardContent.Event("Reunião"),
            UniversalCardContent.Entity("Elemento genérico")
        )

        contents.forEach { content ->
            val result = UniversalCardContractValidator.validate(
                card(variant = content.variant, content = content)
            )
            assertEquals("A variante ${content.variant} deve validar", CardContractValidation.Valid, result)
        }
    }

    @Test
    fun rejectsProgressOutsideZeroToOneHundred() {
        assertInvalid(
            card(content = UniversalCardContent.Summary("12", progressPercent = 101)),
            "INVALID_PROGRESS"
        )
    }

    @Test
    fun rejectsOverlongTitle() {
        assertInvalid(card().copy(title = "x".repeat(161)), "INVALID_TITLE")
    }

    @Test
    fun rejectsWhitespaceOnlyOptionalSubtitle() {
        assertInvalid(card().copy(subtitle = "   "), "INVALID_SUBTITLE")
    }

    @Test
    fun rejectsOverlongActionLabel() {
        val action = UniversalCardAction("open", "x".repeat(129), available = true)
        assertInvalid(card().copy(primaryAction = action), "INVALID_ACTION_DESCRIPTOR")
    }

    @Test
    fun rejectsOverlongMetadataValue() {
        assertInvalid(
            card().copy(metadata = mapOf("origin" to "x".repeat(513))),
            "INVALID_METADATA_VALUE"
        )
    }

    @Test
    fun rejectsOverlongTypedContent() {
        assertInvalid(
            card(content = UniversalCardContent.Task("x".repeat(2049))),
            "INVALID_TASK_DESCRIPTION"
        )
    }

    @Test
    fun acceptsFullDetailsWithinLimit() {
        val fullText = "x".repeat(16_384)
        assertEquals(
            CardContractValidation.Valid,
            UniversalCardContractValidator.validate(card().copy(detailsText = fullText))
        )
    }

    @Test
    fun rejectsFullDetailsBeyondLimitWithoutTruncating() {
        val fullText = "x".repeat(16_385)
        assertInvalid(card().copy(detailsText = fullText), "INVALID_DETAILS_TEXT")
        assertEquals(16_385, card().copy(detailsText = fullText).detailsText?.length)
    }

    @Test
    fun countsUnicodeCodePointsForTextLimits() {
        val validSupplementaryCharacters = "😀".repeat(160)
        assertEquals(
            CardContractValidation.Valid,
            UniversalCardContractValidator.validate(card().copy(title = validSupplementaryCharacters))
        )
    }

    @Test
    fun countsUnicodeCodePointsInOptionalSubtitleLimit() {
        val validSubtitle = "😀".repeat(240)
        val invalidSubtitle = "😀".repeat(241)
        assertEquals(
            CardContractValidation.Valid,
            UniversalCardContractValidator.validate(card().copy(subtitle = validSubtitle))
        )
        assertInvalid(card().copy(subtitle = invalidSubtitle), "INVALID_SUBTITLE")
    }

    @Test
    fun countsUnicodeCodePointsInOptionalDetailsLimit() {
        val validDetails = "😀".repeat(16_384)
        val invalidDetails = "😀".repeat(16_385)
        assertEquals(
            CardContractValidation.Valid,
            UniversalCardContractValidator.validate(card().copy(detailsText = validDetails))
        )
        assertInvalid(card().copy(detailsText = invalidDetails), "INVALID_DETAILS_TEXT")
    }

    @Test
    fun rejectsBidirectionalOverrideInTitle() {
        assertInvalid(card().copy(title = "Resumo\u202Etxt"), "INVALID_TITLE")
    }

    @Test
    fun rejectsBidirectionalIsolatesInMetadata() {
        assertInvalid(
            card().copy(metadata = mapOf("origin" to "\u2066confidential\u2069")),
            "INVALID_METADATA_VALUE"
        )
    }

    @Test
    fun rejectsZeroWidthSpaceInTitle() {
        assertInvalid(card().copy(title = "Re\u200Bsumo"), "INVALID_TITLE")
    }

    @Test
    fun rejectsWordJoinerInMetadata() {
        assertInvalid(
            card().copy(metadata = mapOf("origin" to "private\u2060value")),
            "INVALID_METADATA_VALUE"
        )
    }

    @Test
    fun preservesEmojiZeroWidthJoinerSequences() {
        assertEquals(
            CardContractValidation.Valid,
            UniversalCardContractValidator.validate(card().copy(title = "Família 👨‍👩‍👧‍👦"))
        )
    }

    @Test
    fun rejectsNullControlCharacterInDetails() {
        assertInvalid(card().copy(detailsText = "linha\u0000oculta"), "INVALID_DETAILS_TEXT")
    }

    @Test
    fun acceptsMultilineDetailsText() {
        assertEquals(
            CardContractValidation.Valid,
            UniversalCardContractValidator.validate(card().copy(detailsText = "Primeira linha\nSegunda linha"))
        )
    }

    @Test
    fun mapsLegacyNotificationPrivacyWithoutDowngrade() {
        assertEquals(CardPrivacyLevel.L0, NotificationPrivacyLevel.PUBLIC.toUniversalCardPrivacyLevel())
        assertEquals(CardPrivacyLevel.L2, NotificationPrivacyLevel.PRIVATE.toUniversalCardPrivacyLevel())
        assertEquals(CardPrivacyLevel.L3, NotificationPrivacyLevel.L3.toUniversalCardPrivacyLevel())
    }
}
