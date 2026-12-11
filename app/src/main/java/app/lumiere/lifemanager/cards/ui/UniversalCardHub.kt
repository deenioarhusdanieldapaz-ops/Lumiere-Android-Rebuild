package app.lumiere.lifemanager.cards.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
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
private val CardSurface = Color(0xFF141414)
private val CardBorder = Color(0xFF34302A)

/**
 * [cards] is observable. Producers must classify and filter to L0 before passing data to this
 * presentation boundary, and publish new lists/collections through State when data changes.
 * In-place mutation is unsupported. The L0 check below is defense in depth, not the first
 * confidentiality boundary.
 *
 * [onActionRequested] must only forward the typed intent to the owning ViewModel/integration.
 * That receiver must revalidate permission and approval through official mechanisms. This
 * callback is not itself an authorization boundary and must never execute the operation directly.
 */
@Composable
fun UniversalCardHub(
    cards: State<List<UniversalCard>>,
    modifier: Modifier = Modifier,
    onActionRequested: ((UniversalCardActionIntent) -> Unit)? = null
) {
    // Minimize data entering presentation snapshots: private cards are not copied or rendered.
    // Producers must still filter before this composable; this is only a second L0 guard.
    val publicInputCards = cards.value.filter {
        CardAccessPolicy.canDisplay(it.privacyLevel, CardPrivacyLevel.L0)
    }
    // Snapshot nested collections so this composition reads a stable view of each public value.
    val cardSnapshot = publicInputCards.map { card ->
        card.copy(
            secondaryActions = card.secondaryActions.toList(),
            metadata = card.metadata.toMap()
        )
    }
    // Revalidate every published snapshot; never cache privacy or contract decisions.
    val visibleCards = run {
        val validPublicCards = cardSnapshot.filter {
            UniversalCardContractValidator.validate(it) == CardContractValidation.Valid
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
            color = Gold,
            modifier = Modifier.semantics { heading() }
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
            .semantics {
                contentDescription = "${isolateForDisplay(card.accessibilityLabel)}. ${isolateForDisplay(card.title)}. ${variantLabel(card.variant)}. Estado: ${stateLabel(card.state)}. Prioridade: ${priorityLabel(card.priority)}. Abrir cartão."
            },
        border = BorderStroke(1.dp, CardBorder),
        colors = CardDefaults.cardColors(containerColor = CardSurface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(isolateForDisplay(card.title), color = Ivory, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Spacer(modifier = Modifier.weight(1f))
                Text("›", color = Gold, style = MaterialTheme.typography.titleLarge)
            }
            card.subtitle?.let { Text(isolateForDisplay(it), color = Bronze) }
            Text(variantLabel(card.variant), color = Gold, style = MaterialTheme.typography.labelSmall)
            Text(isolateForDisplay(previewContentSummary(card.content)), color = Ivory)
            if (card.detailsText != null) {
                Text("Texto completo disponível no detalhe", color = Bronze, style = MaterialTheme.typography.labelSmall)
            }
            Text("Estado: ${stateLabel(card.state)} · Prioridade: ${priorityLabel(card.priority)}", color = Bronze)
        }
    }
}

@Composable
private fun CardDetail(
    card: UniversalCard,
    onBack: () -> Unit,
    onAction: ((UniversalCardAction) -> Unit)?
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, CardBorder),
        colors = CardDefaults.cardColors(containerColor = CardSurface)
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Text(isolateForDisplay(card.title), color = Ivory, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        card.subtitle?.let { Text(isolateForDisplay(it), color = Bronze) }
        Text(isolateForDisplay(contentSummary(card.content)), color = Ivory)
        card.detailsText?.let { fullText ->
            Text("Detalhes completos", color = Gold, style = MaterialTheme.typography.titleMedium)
            Text(isolateForDisplay(fullText), color = Ivory)
        }
        Text("Módulo: ${isolateForDisplay(card.sourceModuleId)}", color = Bronze)
        Text("Estado: ${stateLabel(card.state)}", color = Ivory)
        Text("Prioridade: ${priorityLabel(card.priority)}", color = Ivory)
        Text("Privacidade: ${card.privacyLevel}", color = Gold)
        card.metadata.forEach { (key, value) ->
            Text("${isolateForDisplay(key)}: ${isolateForDisplay(value)}", color = Ivory)
        }
        card.primaryAction?.let { action ->
            val enabled = action.available && onAction != null
            Button(
                enabled = enabled,
                onClick = { onAction?.invoke(action) },
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Gold,
                    contentColor = Noir
                )
            ) {
                Text(isolateForDisplay(actionDisplayLabel(action, enabled)))
            }
        }
        card.secondaryActions.forEach { action ->
            val enabled = action.available && onAction != null
            TextButton(
                enabled = enabled,
                onClick = { onAction?.invoke(action) },
                colors = TextButtonDefaults.textButtonColors(contentColor = Gold)
            ) {
                Text(isolateForDisplay(actionDisplayLabel(action, enabled)))
            }
        }
        TextButton(
            onClick = onBack,
            colors = TextButtonDefaults.textButtonColors(contentColor = Gold)
        ) { Text("Voltar") }
      }
    }
}


private fun isolateForDisplay(value: String): String = "\u2068$value\u2069"

private fun actionDisplayLabel(action: UniversalCardAction, enabled: Boolean): String = buildString {
    append(action.label)
    if (action.requiresApproval) append(" — requer aprovação")
    if (!enabled) append(" — indisponível")
}

private fun variantLabel(value: app.lumiere.lifemanager.cards.domain.UniversalCardVariant): String =
    when (value) {
        app.lumiere.lifemanager.cards.domain.UniversalCardVariant.SUMMARY -> "Resumo"
        app.lumiere.lifemanager.cards.domain.UniversalCardVariant.TASK -> "Tarefa"
        app.lumiere.lifemanager.cards.domain.UniversalCardVariant.HABIT -> "Hábito"
        app.lumiere.lifemanager.cards.domain.UniversalCardVariant.PROJECT -> "Projeto"
        app.lumiere.lifemanager.cards.domain.UniversalCardVariant.INSIGHT -> "Perspetiva"
        app.lumiere.lifemanager.cards.domain.UniversalCardVariant.ALERT -> "Alerta"
        app.lumiere.lifemanager.cards.domain.UniversalCardVariant.APPROVAL -> "Aprovação"
        app.lumiere.lifemanager.cards.domain.UniversalCardVariant.EVENT -> "Evento"
        app.lumiere.lifemanager.cards.domain.UniversalCardVariant.ENTITY -> "Elemento"
    }

private fun stateLabel(value: app.lumiere.lifemanager.cards.domain.CardState): String =
    when (value) {
        app.lumiere.lifemanager.cards.domain.CardState.NEUTRAL -> "Normal"
        app.lumiere.lifemanager.cards.domain.CardState.ACTIVE -> "Ativo"
        app.lumiere.lifemanager.cards.domain.CardState.COMPLETED -> "Concluído"
        app.lumiere.lifemanager.cards.domain.CardState.BLOCKED -> "Bloqueado"
        app.lumiere.lifemanager.cards.domain.CardState.PENDING -> "Pendente"
        app.lumiere.lifemanager.cards.domain.CardState.EXPIRED -> "Expirado"
        app.lumiere.lifemanager.cards.domain.CardState.FAILED -> "Falhou"
    }

private fun priorityLabel(value: app.lumiere.lifemanager.cards.domain.CardPriority): String =
    when (value) {
        app.lumiere.lifemanager.cards.domain.CardPriority.NEUTRAL -> "Sem prioridade"
        app.lumiere.lifemanager.cards.domain.CardPriority.LOW -> "Baixa"
        app.lumiere.lifemanager.cards.domain.CardPriority.NORMAL -> "Normal"
        app.lumiere.lifemanager.cards.domain.CardPriority.HIGH -> "Alta"
        app.lumiere.lifemanager.cards.domain.CardPriority.CRITICAL -> "Crítica"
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
