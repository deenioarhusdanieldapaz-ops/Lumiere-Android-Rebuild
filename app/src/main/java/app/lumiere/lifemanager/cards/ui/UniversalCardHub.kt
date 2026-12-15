package app.lumiere.lifemanager.cards.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import app.lumiere.lifemanager.cards.domain.CardContractValidation
import app.lumiere.lifemanager.cards.domain.PublicCardFeed
import app.lumiere.lifemanager.cards.domain.UniversalCard
import app.lumiere.lifemanager.cards.domain.UniversalCardAction
import app.lumiere.lifemanager.cards.domain.UniversalCardActionIntent
import app.lumiere.lifemanager.cards.domain.UniversalCardContent
import app.lumiere.lifemanager.cards.domain.UniversalCardContractValidator
import app.lumiere.lifemanager.cards.domain.UniversalCardVariant
import app.lumiere.lifemanager.ui.theme.LumiereColors

/** Typed destinations keep each card variant routed to its own future module. */
internal enum class CardDestination(val title: String) {
    SUMMARY("Indicadores"),
    TASKS("Tarefas"),
    HABITS("Hábitos"),
    PROJECTS("Projetos"),
    INSIGHTS("Recomendações"),
    ALERTS("Centro de alertas"),
    APPROVALS("Aprovações"),
    EVENTS("Agenda"),
    ENTITIES("Elementos")
}

internal fun destinationFor(variant: UniversalCardVariant): CardDestination =
    when (variant) {
        UniversalCardVariant.SUMMARY -> CardDestination.SUMMARY
        UniversalCardVariant.TASK -> CardDestination.TASKS
        UniversalCardVariant.HABIT -> CardDestination.HABITS
        UniversalCardVariant.PROJECT -> CardDestination.PROJECTS
        UniversalCardVariant.INSIGHT -> CardDestination.INSIGHTS
        UniversalCardVariant.ALERT -> CardDestination.ALERTS
        UniversalCardVariant.APPROVAL -> CardDestination.APPROVALS
        UniversalCardVariant.EVENT -> CardDestination.EVENTS
        UniversalCardVariant.ENTITY -> CardDestination.ENTITIES
    }

/**
 * [cards] is an observable, privacy-filtered PublicCardFeed. Producers must construct it with
 * PublicCardFeed.from(sourceCards) before publishing it to this UI, then publish a new feed
 * whenever source data changes. Its private constructor prevents passing an unfiltered list.
 * In-place mutation is unsupported. The UI still revalidates L0 as defense in depth.
 *
 * [onActionRequested] must only forward the typed intent to the owning ViewModel/integration.
 * That receiver must revalidate permission and approval through official mechanisms. This
 * callback is not itself an authorization boundary and must never execute the operation directly.
 */
@Composable
fun UniversalCardHub(
    cards: State<PublicCardFeed>,
    modifier: Modifier = Modifier,
    onActionRequested: ((UniversalCardActionIntent) -> Unit)? = null
) {
    val cardSnapshot = cards.value.cards.filter {
        CardAccessPolicy.canDisplay(it.privacyLevel, CardPrivacyLevel.L0)
    }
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
    var selectedDestination by remember { mutableStateOf<CardDestination?>(null) }
    val selected = visibleCards.firstOrNull { it.stableId == selectedCardId }

    Column(
        modifier = modifier.fillMaxWidth().background(LumiereColors.Noir).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = when {
                selectedDestination != null -> selectedDestination!!.title
                selected != null -> "Detalhe do cartão"
                showAll -> "Todos os cartões"
                else -> "Lumière"
            },
            style = MaterialTheme.typography.headlineSmall,
            color = LumiereColors.Gold,
            modifier = Modifier.semantics { heading() }
        )

        when {
            selectedDestination != null -> {
                CardDestinationPage(
                    destination = selectedDestination!!,
                    onBack = { selectedDestination = null }
                )
            }
            selected != null -> {
                CardDetail(
                    selected,
                    onBack = { selectedCardId = null },
                    onAction = onActionRequested?.let { callback -> { action ->
                        callback(
                            UniversalCardActionIntent(
                                cardId = selected.stableId,
                                sourceModuleId = selected.sourceModuleId,
                                actionId = action.actionId,
                                requiresApproval = action.requiresApproval
                            )
                        )
                    } }
                )
            }
            showAll -> {
                visibleCards.forEach { card ->
                    UniversalCardTile(
                        card = card,
                        onNavigate = { selectedDestination = destinationFor(card.variant) },
                        onOpenDetails = { selectedCardId = card.stableId }
                    )
                }
                Button(
                    onClick = { showAll = false },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = LumiereColors.Gold
                    )
                ) { Text("Voltar") }
            }
            else -> {
                visibleCards.take(4).forEach { card ->
                    UniversalCardTile(
                        card = card,
                        onNavigate = { selectedDestination = destinationFor(card.variant) },
                        onOpenDetails = { selectedCardId = card.stableId }
                    )
                }
                if (visibleCards.size > 4) {
                    Button(
                        onClick = { showAll = true },
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = LumiereColors.Gold,
                            contentColor = LumiereColors.Noir
                        )
                    ) {
                        Text("Ver todos os cartões")
                    }
                }
                if (visibleCards.isEmpty()) {
                    EmptyCardPlaceholder()
                }
            }
        }
    }
}

@Composable
private fun EmptyCardPlaceholder() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, LumiereColors.Border),
        colors = CardDefaults.cardColors(containerColor = LumiereColors.Surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Cartão disponível",
                color = LumiereColors.Ivory,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                "Aguardando conteúdo real dos módulos.",
                color = LumiereColors.Bronze
            )
        }
    }
}

@Composable
private fun CardDestinationPage(
    destination: CardDestination,
    onBack: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, LumiereColors.Border),
        colors = CardDefaults.cardColors(containerColor = LumiereColors.Surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                destination.title,
                color = LumiereColors.Ivory,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                "Esta área ainda não está integrada.",
                color = LumiereColors.Gold
            )
            Text(
                "O destino de navegação está preparado. O conteúdo e as operações reais só estarão disponíveis quando o módulo correspondente for implementado.",
                color = LumiereColors.Bronze
            )
            Button(
                onClick = onBack,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent,
                    contentColor = LumiereColors.Gold
                )
            ) { Text("Voltar") }
        }
    }
}

@Composable
private fun UniversalCardTile(
    card: UniversalCard,
    onNavigate: () -> Unit,
    onOpenDetails: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, LumiereColors.Border),
        colors = CardDefaults.cardColors(containerColor = LumiereColors.Surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button, onClick = onNavigate)
                    .semantics {
                        contentDescription = "${isolateForDisplay(card.accessibilityLabel)}. ${isolateForDisplay(card.title)}. ${variantLabel(card.variant)}. Abrir área correspondente."
                    }
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    isolateForDisplay(card.title),
                    color = LumiereColors.Ivory,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }
                )
                card.subtitle?.let { Text(isolateForDisplay(it), color = LumiereColors.Bronze) }
                Text(
                    variantLabel(card.variant),
                    color = LumiereColors.Gold,
                    style = MaterialTheme.typography.labelSmall
                )
                Text(isolateForDisplay(previewContentSummary(card.content)), color = LumiereColors.Ivory)
                if (card.detailsText != null) {
                    Text(
                        "Texto completo disponível nos detalhes",
                        color = LumiereColors.Bronze,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Text(
                    "Estado: ${stateLabel(card.state)} · Prioridade: ${priorityLabel(card.priority)}",
                    color = LumiereColors.Bronze
                )
            }
            IconButton(
                onClick = onOpenDetails,
                modifier = Modifier.semantics {
                    contentDescription = "Abrir detalhes de ${isolateForDisplay(card.title)}"
                }
            ) {
                Text("›", color = LumiereColors.Gold, style = MaterialTheme.typography.headlineMedium)
            }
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
        border = BorderStroke(1.dp, LumiereColors.Border),
        colors = CardDefaults.cardColors(containerColor = LumiereColors.Surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                isolateForDisplay(card.title),
                color = LumiereColors.Ivory,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }
            )
            card.subtitle?.let { Text(isolateForDisplay(it), color = LumiereColors.Bronze) }
            Text(isolateForDisplay(contentSummary(card.content)), color = LumiereColors.Ivory)
            card.detailsText?.let { fullText ->
                Text("Detalhes completos", color = LumiereColors.Gold, style = MaterialTheme.typography.titleMedium)
                Text(isolateForDisplay(fullText), color = LumiereColors.Ivory)
            }
            Text("Módulo: ${isolateForDisplay(card.sourceModuleId)}", color = LumiereColors.Bronze)
            Text("Estado: ${stateLabel(card.state)}", color = LumiereColors.Ivory)
            Text("Prioridade: ${priorityLabel(card.priority)}", color = LumiereColors.Ivory)
            Text("Privacidade: ${card.privacyLevel}", color = LumiereColors.Gold)
            card.metadata.forEach { (key, value) ->
                Text("${isolateForDisplay(key)}: ${isolateForDisplay(value)}", color = LumiereColors.Ivory)
            }
            card.primaryAction?.let { action ->
                val enabled = action.available && onAction != null
                Button(
                    enabled = enabled,
                    onClick = { onAction?.invoke(action) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = LumiereColors.Gold,
                        contentColor = LumiereColors.Noir
                    )
                ) {
                    Text(isolateForDisplay(actionDisplayLabel(action, enabled)))
                }
            }
            card.secondaryActions.forEach { action ->
                val enabled = action.available && onAction != null
                Button(
                    enabled = enabled,
                    onClick = { onAction?.invoke(action) },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = LumiereColors.Gold,
                        disabledContainerColor = Color.Transparent,
                        disabledContentColor = LumiereColors.Bronze
                    )
                ) {
                    Text(isolateForDisplay(actionDisplayLabel(action, enabled)))
                }
            }
            Button(
                onClick = onBack,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent,
                    contentColor = LumiereColors.Gold
                )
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

private fun variantLabel(value: UniversalCardVariant): String =
    when (value) {
        UniversalCardVariant.SUMMARY -> "Resumo"
        UniversalCardVariant.TASK -> "Tarefa"
        UniversalCardVariant.HABIT -> "Hábito"
        UniversalCardVariant.PROJECT -> "Projeto"
        UniversalCardVariant.INSIGHT -> "Perspetiva"
        UniversalCardVariant.ALERT -> "Alerta"
        UniversalCardVariant.APPROVAL -> "Aprovação"
        UniversalCardVariant.EVENT -> "Evento"
        UniversalCardVariant.ENTITY -> "Elemento"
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
