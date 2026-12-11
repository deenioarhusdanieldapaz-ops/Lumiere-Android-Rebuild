package app.lumiere.lifemanager.cards.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumiere.lifemanager.cards.domain.CardAccessPolicy
import app.lumiere.lifemanager.cards.domain.CardPrivacyLevel
import app.lumiere.lifemanager.cards.domain.UniversalCard
import app.lumiere.lifemanager.cards.domain.UniversalCardAction
import app.lumiere.lifemanager.cards.domain.UniversalCardActionIntent
import app.lumiere.lifemanager.cards.domain.UniversalCardContent
import app.lumiere.lifemanager.cards.domain.UniversalCardContractValidator
import app.lumiere.lifemanager.cards.domain.CardContractValidation

private val Noir = Color(0xFF101010)
private val Ivory = Color(0xFFF2EBDD)
private val Gold = Color(0xFFC5A46D)
private val Bronze = Color(0xFF9F7A50)

@Composable
fun UniversalCardHub(
    cards: List<UniversalCard>,
    modifier: Modifier = Modifier,
    onActionRequested: ((UniversalCardActionIntent) -> Unit)? = null
) {
    // Snapshot the incoming list so in-place mutations cannot reuse stale privacy filtering.
    val cardSnapshot = cards.toList()
    val visibleCards = remember(cardSnapshot) {
        val validPublicCards = cardSnapshot.filter {
            UniversalCardContractValidator.validate(it) == CardContractValidation.Valid &&
                CardAccessPolicy.canDisplay(it.privacyLevel, CardPrivacyLevel.L0)
        }
        val duplicateIds = validPublicCards
            .groupingBy { it.stableId }
            .eachCount()
            .filterValues { it > 1 }
            .keys
        validPublicCards.filter { it.stableId !in duplicateIds }
    }
    var showAll by remember { mutableStateOf(false) }
    var selectedCardId by remember { mutableStateOf<String?>(null) }
    val selected = visibleCards.firstOrNull { it.stableId == selectedCardId }

    Column(
        modifier = modifier.fillMaxWidth().background(Noir).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = when {
                selected != null -> "Detalhe do cartão"
                showAll -> "Todos os cartões"
                else -> "Lumière"
            },
            style = MaterialTheme.typography.headlineSmall,
            color = Gold
        )

        when {
            selected != null -> {
                CardDetail(
                    selected,
                    onBack = { selectedCardId = null },
                    onAction = onActionRequested?.let { callback -> { action -> callback(
                        UniversalCardActionIntent(
                            cardId = selected.stableId,
                            sourceModuleId = selected.sourceModuleId,
                            actionId = action.actionId,
                            requiresApproval = action.requiresApproval
                        )
                    ) } }
                )
            }
            showAll -> {
                visibleCards.forEach { card ->
                    UniversalCardTile(card, onOpen = { selectedCardId = card.stableId })
                }
                TextButton(
                    onClick = { showAll = false },
                    colors = TextButtonDefaults.textButtonColors(contentColor = Gold)
                ) { Text("Voltar") }
            }
            else -> {
                visibleCards.take(4).forEach { card ->
                    UniversalCardTile(card, onOpen = { selectedCardId = card.stableId })
                }
                if (visibleCards.size > 4) {
                    Button(
                        onClick = { showAll = true },
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = Gold,
                            contentColor = Noir
                        )
                    ) {
                        Text("Ver todos os cartões")
                    }
                }
                if (visibleCards.isEmpty()) {
                    Text("Não existem cartões públicos disponíveis.")
                }
            }
        }
    }
}

@Composable
private fun UniversalCardTile(card: UniversalCard, onOpen: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen)
            .semantics { contentDescription = card.accessibilityLabel },
        colors = CardDefaults.cardColors(containerColor = Noir)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(card.title, color = Ivory, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.weight(1f))
                Text("›", color = Gold, style = MaterialTheme.typography.titleLarge)
            }
            card.subtitle?.let { Text(it, color = Bronze) }
            Text(card.variant.name, color = Gold, style = MaterialTheme.typography.labelSmall)
            Text(previewContentSummary(card.content), color = Ivory)
            if (card.detailsText != null) {
                Text("Texto completo disponível no detalhe", color = Bronze, style = MaterialTheme.typography.labelSmall)
            }
            Text("Estado: ${card.state} · Prioridade: ${card.priority}", color = Bronze)
        }
    }
}

@Composable
private fun CardDetail(
    card: UniversalCard,
    onBack: () -> Unit,
    onAction: ((UniversalCardAction) -> Unit)?
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(card.title, color = Ivory, style = MaterialTheme.typography.titleLarge)
        card.subtitle?.let { Text(it, color = Bronze) }
        Text(contentSummary(card.content), color = Ivory)
        card.detailsText?.let { fullText ->
            Text("Detalhes completos", color = Gold, style = MaterialTheme.typography.titleMedium)
            Text(fullText, color = Ivory)
        }
        Text("Módulo: ${card.sourceModuleId}", color = Bronze)
        Text("Estado: ${card.state}", color = Ivory)
        Text("Prioridade: ${card.priority}", color = Ivory)
        Text("Privacidade: ${card.privacyLevel}", color = Gold)
        card.metadata.forEach { (key, value) ->
            Text("$key: $value", color = Ivory)
        }
        card.primaryAction?.let { action ->
            if (action.available && onAction != null) {
                Button(
                    onClick = { onAction?.invoke(action) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Gold,
                        contentColor = Noir
                    )
                ) {
                    Text(action.label)
                }
            } else {
                Text(action.label + " — indisponível", color = Bronze)
            }
        }
        card.secondaryActions.forEach { action ->
            if (action.available && onAction != null) {
                TextButton(
                    onClick = { onAction?.invoke(action) },
                    colors = TextButtonDefaults.textButtonColors(contentColor = Gold)
                ) { Text(action.label) }
            } else {
                Text(action.label + " — indisponível", color = Bronze)
            }
        }
        TextButton(
            onClick = onBack,
            colors = TextButtonDefaults.textButtonColors(contentColor = Gold)
        ) { Text("Voltar") }
    }
}

private const val CARD_PREVIEW_CODE_POINTS = 240

private fun previewContentSummary(content: UniversalCardContent): String {
    val full = contentSummary(content)
    val count = full.codePointCount(0, full.length)
    if (count <= CARD_PREVIEW_CODE_POINTS) return full
    val end = full.offsetByCodePoints(0, CARD_PREVIEW_CODE_POINTS)
    return full.substring(0, end) + "…"
}

private fun contentSummary(content: UniversalCardContent): String =
    when (content) {
        is UniversalCardContent.Summary ->
            listOfNotNull(content.primaryValue, content.supportingText).joinToString(" · ")
        is UniversalCardContent.Task ->
            listOfNotNull(content.description, content.dueLabel, content.priorityLabel).joinToString(" · ")
        is UniversalCardContent.Habit ->
            listOfNotNull(content.description, content.progressLabel, content.streakLabel).joinToString(" · ")
        is UniversalCardContent.Project ->
            listOfNotNull(content.description, content.stageLabel, content.progressPercent?.let { "$it%" }).joinToString(" · ")
        is UniversalCardContent.Insight ->
            listOfNotNull(content.explanation, content.recommendation).joinToString(" · ")
        is UniversalCardContent.Alert ->
            listOfNotNull(content.explanation, content.impactLabel).joinToString(" · ")
        is UniversalCardContent.Approval ->
            listOfNotNull(content.explanation, content.requestedBy).joinToString(" · ")
        is UniversalCardContent.Event ->
            listOfNotNull(content.description, content.dateTimeLabel, content.locationLabel).joinToString(" · ")
        is UniversalCardContent.Entity ->
            listOfNotNull(content.description, content.typeLabel).joinToString(" · ")
    }
