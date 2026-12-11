package app.lumiere.lifemanager.cards.domain

private const val CARD_CONTRACT_VERSION = 1
private val STABLE_ID = Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")

enum class UniversalCardVariant {
    SUMMARY, TASK, HABIT, PROJECT, INSIGHT, ALERT, APPROVAL, EVENT, ENTITY
}

enum class CardPrivacyLevel {
    L0, L1, L2, L3
}

enum class CardState {
    NEUTRAL, ACTIVE, COMPLETED, BLOCKED, PENDING, EXPIRED, FAILED
}

enum class CardPriority {
    NEUTRAL, LOW, NORMAL, HIGH, CRITICAL
}

/** Typed, display-only content. Module-owned data remains owned by its source module. */
sealed interface UniversalCardContent {
    val variant: UniversalCardVariant

    data class Summary(
        val primaryValue: String,
        val supportingText: String? = null,
        val progressPercent: Int? = null
    ) : UniversalCardContent {
        override val variant = UniversalCardVariant.SUMMARY
    }

    data class Task(
        val description: String,
        val dueLabel: String? = null,
        val priorityLabel: String? = null
    ) : UniversalCardContent {
        override val variant = UniversalCardVariant.TASK
    }

    data class Habit(
        val description: String,
        val progressLabel: String,
        val streakLabel: String? = null
    ) : UniversalCardContent {
        override val variant = UniversalCardVariant.HABIT
    }

    data class Project(
        val description: String,
        val stageLabel: String? = null,
        val progressPercent: Int? = null
    ) : UniversalCardContent {
        override val variant = UniversalCardVariant.PROJECT
    }

    data class Insight(
        val explanation: String,
        val recommendation: String? = null
    ) : UniversalCardContent {
        override val variant = UniversalCardVariant.INSIGHT
    }

    data class Alert(
        val explanation: String,
        val impactLabel: String? = null
    ) : UniversalCardContent {
        override val variant = UniversalCardVariant.ALERT
    }

    data class Approval(
        val explanation: String,
        val requestedBy: String? = null
    ) : UniversalCardContent {
        override val variant = UniversalCardVariant.APPROVAL
    }

    data class Event(
        val description: String,
        val dateTimeLabel: String? = null,
        val locationLabel: String? = null
    ) : UniversalCardContent {
        override val variant = UniversalCardVariant.EVENT
    }

    data class Entity(
        val description: String,
        val typeLabel: String? = null
    ) : UniversalCardContent {
        override val variant = UniversalCardVariant.ENTITY
    }
}

/** Actions are identifiers and labels only; they never contain executable code. */
data class UniversalCardActionIntent(
    val cardId: String,
    val sourceModuleId: String,
    val actionId: String,
    val requiresApproval: Boolean
)

data class UniversalCardAction(
    val actionId: String,
    val label: String,
    val available: Boolean,
    val requiresApproval: Boolean = false
)

data class UniversalCard(
    val stableId: String,
    val sourceModuleId: String,
    val variant: UniversalCardVariant,
    val title: String,
    val subtitle: String? = null,
    val content: UniversalCardContent,
    val state: CardState = CardState.NEUTRAL,
    val priority: CardPriority = CardPriority.NEUTRAL,
    val primaryAction: UniversalCardAction? = null,
    val secondaryActions: List<UniversalCardAction> = emptyList(),
    val metadata: Map<String, String> = emptyMap(),
    val privacyLevel: CardPrivacyLevel = CardPrivacyLevel.L0,
    val accessibilityLabel: String,
    val contractVersion: Int = CARD_CONTRACT_VERSION
)

sealed interface CardContractValidation {
    data object Valid : CardContractValidation
    data class Invalid(val reasons: List<String>) : CardContractValidation
}

object UniversalCardContractValidator {
    fun validate(card: UniversalCard): CardContractValidation {
        val errors = mutableListOf<String>()
        if (!STABLE_ID.matches(card.stableId)) errors += "INVALID_STABLE_ID"
        if (!STABLE_ID.matches(card.sourceModuleId)) errors += "INVALID_SOURCE_MODULE_ID"
        if (card.title.isBlank()) errors += "EMPTY_TITLE"
        if (card.accessibilityLabel.isBlank()) errors += "EMPTY_ACCESSIBILITY_LABEL"
        if (card.contractVersion != CARD_CONTRACT_VERSION) errors += "UNSUPPORTED_CONTRACT_VERSION"
        if (card.variant != card.content.variant) errors += "CONTENT_VARIANT_MISMATCH"

        val actions = listOfNotNull(card.primaryAction) + card.secondaryActions
        if (actions.any { !STABLE_ID.matches(it.actionId) || it.label.isBlank() }) {
            errors += "INVALID_ACTION_DESCRIPTOR"
        }
        if (actions.map { it.actionId }.distinct().size != actions.size) {
            errors += "DUPLICATE_ACTION_ID"
        }
        if (card.metadata.keys.any { !STABLE_ID.matches(it) }) {
            errors += "INVALID_METADATA_KEY"
        }
        when (val content = card.content) {
            is UniversalCardContent.Summary -> {
                if (content.primaryValue.isBlank()) errors += "EMPTY_SUMMARY_VALUE"
                if (content.progressPercent != null && content.progressPercent !in 0..100) {
                    errors += "INVALID_PROGRESS"
                }
            }
            is UniversalCardContent.Task -> if (content.description.isBlank()) errors += "EMPTY_TASK_DESCRIPTION"
            is UniversalCardContent.Habit -> if (content.description.isBlank() || content.progressLabel.isBlank()) errors += "EMPTY_HABIT_CONTENT"
            is UniversalCardContent.Project -> {
                if (content.description.isBlank()) errors += "EMPTY_PROJECT_DESCRIPTION"
                if (content.progressPercent != null && content.progressPercent !in 0..100) errors += "INVALID_PROGRESS"
            }
            is UniversalCardContent.Insight -> if (content.explanation.isBlank()) errors += "EMPTY_INSIGHT"
            is UniversalCardContent.Alert -> if (content.explanation.isBlank()) errors += "EMPTY_ALERT"
            is UniversalCardContent.Approval -> if (content.explanation.isBlank()) errors += "EMPTY_APPROVAL"
            is UniversalCardContent.Event -> if (content.description.isBlank()) errors += "EMPTY_EVENT_DESCRIPTION"
            is UniversalCardContent.Entity -> if (content.description.isBlank()) errors += "EMPTY_ENTITY_DESCRIPTION"
        }
        if (card.secondaryActions.size > 16) errors += "TOO_MANY_SECONDARY_ACTIONS"
        if (card.metadata.size > 32) errors += "TOO_MUCH_METADATA"
        if (card.metadata.values.any { it.length > 2048 }) {
            errors += "METADATA_VALUE_TOO_LONG"
        }

        return if (errors.isEmpty()) CardContractValidation.Valid
        else CardContractValidation.Invalid(errors)
    }
}

/** No caller may display above L0 unless a trusted authorization integration is supplied. */
object CardAccessPolicy {
    fun canDisplay(
        required: CardPrivacyLevel,
        authorizedThrough: CardPrivacyLevel? = CardPrivacyLevel.L0
    ): Boolean = authorizedThrough != null && required.ordinal <= authorizedThrough.ordinal
}
