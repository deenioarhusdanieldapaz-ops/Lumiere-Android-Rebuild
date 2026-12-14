package app.lumiere.lifemanager.security

import app.lumiere.lifemanager.cards.domain.CardPrivacyLevel

/**
 * Shared fail-closed rules for every screen that displays classified content.
 * A successful authorization is scoped to one opening and is never cached here.
 */
object SensitiveContentAccessPolicy {
    fun requiresAuthentication(level: CardPrivacyLevel): Boolean =
        level == CardPrivacyLevel.L2 || level == CardPrivacyLevel.L3

    fun requiresSecureWindow(level: CardPrivacyLevel): Boolean =
        level == CardPrivacyLevel.L2 || level == CardPrivacyLevel.L3

    fun mayDisplay(
        level: CardPrivacyLevel,
        authenticatedForThisOpening: Boolean
    ): Boolean =
        !requiresAuthentication(level) || authenticatedForThisOpening

    fun mostRestrictive(levels: Iterable<CardPrivacyLevel>): CardPrivacyLevel =
        levels.maxByOrNull(::rank) ?: CardPrivacyLevel.L0

    private fun rank(level: CardPrivacyLevel): Int = when (level) {
        CardPrivacyLevel.L0 -> 0
        CardPrivacyLevel.L1 -> 1
        CardPrivacyLevel.L2 -> 2
        CardPrivacyLevel.L3 -> 3
    }
}
