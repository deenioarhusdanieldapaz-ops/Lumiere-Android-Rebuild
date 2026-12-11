package app.lumiere.lifemanager.cards.domain

private const val CARD_CONTRACT_VERSION = 1
private const val MAX_TITLE_LENGTH = 160
private const val MAX_SUBTITLE_LENGTH = 240
private const val MAX_ACCESSIBILITY_LABEL_LENGTH = 200
private const val MAX_ACTION_LABEL_LENGTH = 128
private const val MAX_METADATA_VALUE_LENGTH = 512
private const val MAX_METADATA_ENTRIES = 32
private const val MAX_SECONDARY_ACTIONS = 16
private const val MAX_LONG_CONTENT_LENGTH = 2048
private const val MAX_DETAILS_TEXT_LENGTH = 16384
private val STABLE_ID = Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")
private val BIDI_CONTROL_CODE_POINTS = setOf(
    0x061C, 0x200E, 0x200F,
    0x202A, 0x202B, 0x202C, 0x202D, 0x202E,
    0x2066, 0x2067, 0x2068, 0x2069
)
private val INVISIBLE_FORMAT_CODE_POINTS = setOf(
    0x00AD, 0x034F, 0x180E, 0x200B, 0x2060, 0xFEFF
)

private fun containsUnsafeDisplayCharacters(value: String): Boolean {
    var offset = 0
    while (offset < value.length) {
        val codePoint = value.codePointAt(offset)
        if (codePoint in BIDI_CONTROL_CODE_POINTS ||
            codePoint in INVISIBLE_FORMAT_CODE_POINTS ||
            (Character.isISOControl(codePoint) && codePoint != '\n'.code)
        ) return true
        offset += Character.charCount(codePoint)
    }
    return false
}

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

/**
 * An emitted request descriptor, not an authorization or approval result.
 * The receiving ViewModel/integration must revalidate and route it through the owning module's
 * official action and approval mechanisms; this value must never be executed directly by UI.
 */
data class UniversalCardActionIntent(
    val cardId: String,
    val sourceModuleId: String,
    val actionId: String,
    val requiresApproval: Boolean
)

/** `available` describes presentation/integration availability only; it is not permission. */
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
    /** Complete supplementary narrative shown on the detail page; never silently truncated. */
    val detailsText: String? = null,
    val content: UniversalCardContent,
    val state: CardState = CardState.NEUTRAL,
    val priority: CardPriority = CardPriority.NEUTRAL,
    val primaryAction: UniversalCardAction? = null,
    val secondaryActions: List<UniversalCardAction> = emptyList(),
    val metadata: Map<String, String> = emptyMap(),
    /** Conservative default: internal data stays hidden unless explicitly classified. */
    val privacyLevel: CardPrivacyLevel = CardPrivacyLevel.L1,
    val accessibilityLabel: String,
    val contractVersion: Int = CARD_CONTRACT_VERSION
)

sealed interface CardContractValidation {
    data object Valid : CardContractValidation
    data class Invalid(val reasons: List<String>) : CardContractValidation
}

/**
 * Structural validation only. A Valid result does not authenticate the producer, prove data
 * correctness, establish privacy classification, or authorize an action.
 */
object UniversalCardContractValidator {
    private fun textLength(value: String): Int = value.codePointCount(0, value.length)

    fun validate(card: UniversalCard): CardContractValidation {
        val errors = mutableListOf<String>()

        fun required(value: String, maxLength: Int, error: String) {
            if (value.isBlank() || textLength(value) > maxLength || containsUnsafeDisplayCharacters(value)) errors += error
        }

        fun optional(value: String?, maxLength: Int, error: String) {
            if (value != null &&
                (value.isBlank() || textLength(value) > maxLength || containsUnsafeDisplayCharacters(value))
            ) errors += error
        }

        if (!STABLE_ID.matches(card.stableId)) errors += "INVALID_STABLE_ID"
        if (!STABLE_ID.matches(card.sourceModuleId)) errors += "INVALID_SOURCE_MODULE_ID"
        required(card.title, MAX_TITLE_LENGTH, "INVALID_TITLE")
        optional(card.subtitle, MAX_SUBTITLE_LENGTH, "INVALID_SUBTITLE")
        optional(card.detailsText, MAX_DETAILS_TEXT_LENGTH, "INVALID_DETAILS_TEXT")
        required(
            card.accessibilityLabel,
            MAX_ACCESSIBILITY_LABEL_LENGTH,
            "INVALID_ACCESSIBILITY_LABEL"
        )
        if (card.contractVersion != CARD_CONTRACT_VERSION) errors += "UNSUPPORTED_CONTRACT_VERSION"
        if (card.variant != card.content.variant) errors += "CONTENT_VARIANT_MISMATCH"

        val actions = listOfNotNull(card.primaryAction) + card.secondaryActions
        if (actions.any {
                !STABLE_ID.matches(it.actionId) ||
                    it.label.isBlank() ||
                    textLength(it.label) > MAX_ACTION_LABEL_LENGTH ||
                    containsUnsafeDisplayCharacters(it.label)
            }
        ) {
            errors += "INVALID_ACTION_DESCRIPTOR"
        }
        if (actions.map { it.actionId }.distinct().size != actions.size) {
            errors += "DUPLICATE_ACTION_ID"
        }
        if (card.secondaryActions.size > MAX_SECONDARY_ACTIONS) {
            errors += "TOO_MANY_SECONDARY_ACTIONS"
        }

        if (card.metadata.keys.any { !STABLE_ID.matches(it) }) {
            errors += "INVALID_METADATA_KEY"
        }
        if (card.metadata.size > MAX_METADATA_ENTRIES) errors += "TOO_MUCH_METADATA"
        if (card.metadata.values.any {
                it.isBlank() || textLength(it) > MAX_METADATA_VALUE_LENGTH || containsUnsafeDisplayCharacters(it)
            }
        ) {
            errors += "INVALID_METADATA_VALUE"
        }

        when (val content = card.content) {
            is UniversalCardContent.Summary -> {
                required(content.primaryValue, 256, "INVALID_SUMMARY_VALUE")
                optional(content.supportingText, 512, "INVALID_SUMMARY_SUPPORTING_TEXT")
                if (content.progressPercent != null && content.progressPercent !in 0..100) {
                    errors += "INVALID_PROGRESS"
                }
            }
            is UniversalCardContent.Task -> {
                required(content.description, MAX_LONG_CONTENT_LENGTH, "INVALID_TASK_DESCRIPTION")
                optional(content.dueLabel, 128, "INVALID_TASK_DUE_LABEL")
                optional(content.priorityLabel, 128, "INVALID_TASK_PRIORITY_LABEL")
            }
            is UniversalCardContent.Habit -> {
                required(content.description, MAX_LONG_CONTENT_LENGTH, "INVALID_HABIT_DESCRIPTION")
                required(content.progressLabel, 256, "INVALID_HABIT_PROGRESS_LABEL")
                optional(content.streakLabel, 128, "INVALID_HABIT_STREAK_LABEL")
            }
            is UniversalCardContent.Project -> {
                required(content.description, MAX_LONG_CONTENT_LENGTH, "INVALID_PROJECT_DESCRIPTION")
                optional(content.stageLabel, 128, "INVALID_PROJECT_STAGE_LABEL")
                if (content.progressPercent != null && content.progressPercent !in 0..100) {
                    errors += "INVALID_PROGRESS"
                }
            }
            is UniversalCardContent.Insight -> {
                required(content.explanation, MAX_LONG_CONTENT_LENGTH, "INVALID_INSIGHT_EXPLANATION")
                optional(content.recommendation, MAX_LONG_CONTENT_LENGTH, "INVALID_INSIGHT_RECOMMENDATION")
            }
            is UniversalCardContent.Alert -> {
                required(content.explanation, MAX_LONG_CONTENT_LENGTH, "INVALID_ALERT_EXPLANATION")
                optional(content.impactLabel, 256, "INVALID_ALERT_IMPACT_LABEL")
            }
            is UniversalCardContent.Approval -> {
                required(content.explanation, MAX_LONG_CONTENT_LENGTH, "INVALID_APPROVAL_EXPLANATION")
                optional(content.requestedBy, 256, "INVALID_APPROVAL_REQUESTED_BY")
            }
            is UniversalCardContent.Event -> {
                required(content.description, MAX_LONG_CONTENT_LENGTH, "INVALID_EVENT_DESCRIPTION")
                optional(content.dateTimeLabel, 128, "INVALID_EVENT_DATETIME_LABEL")
                optional(content.locationLabel, 256, "INVALID_EVENT_LOCATION_LABEL")
            }
            is UniversalCardContent.Entity -> {
                required(content.description, MAX_LONG_CONTENT_LENGTH, "INVALID_ENTITY_DESCRIPTION")
                optional(content.typeLabel, 128, "INVALID_ENTITY_TYPE_LABEL")
            }
        }

        return if (errors.isEmpty()) CardContractValidation.Valid
        else CardContractValidation.Invalid(errors)
    }
}

/**
 * A presentation-safe feed. Its private constructor ensures the UI receives only L0 cards.
 * Producers must create a new feed whenever the source data changes.
 */
class PublicCardFeed private constructor(
    val cards: List<UniversalCard>
) {
    companion object {
        fun from(sourceCards: Iterable<UniversalCard>): PublicCardFeed {
            val publicCards = sourceCards
                .filter { CardAccessPolicy.canDisplay(it.privacyLevel, CardPrivacyLevel.L0) }
                .map { card ->
                    card.copy(
                        secondaryActions = java.util.Collections.unmodifiableList(
                            ArrayList(card.secondaryActions)
                        ),
                        metadata = java.util.Collections.unmodifiableMap(
                            HashMap(card.metadata)
                        )
                    )
                }
            return PublicCardFeed(java.util.Collections.unmodifiableList(publicCards))
        }
    }
}

/** No caller may display above L0 unless a trusted authorization integration is supplied. */
object CardAccessPolicy {
    private fun rank(level: CardPrivacyLevel): Int = when (level) {
        CardPrivacyLevel.L0 -> 0
        CardPrivacyLevel.L1 -> 1
        CardPrivacyLevel.L2 -> 2
        CardPrivacyLevel.L3 -> 3
    }

    fun canDisplay(
        required: CardPrivacyLevel,
        authorizedThrough: CardPrivacyLevel? = CardPrivacyLevel.L0
    ): Boolean = authorizedThrough != null && rank(required) <= rank(authorizedThrough)
}
