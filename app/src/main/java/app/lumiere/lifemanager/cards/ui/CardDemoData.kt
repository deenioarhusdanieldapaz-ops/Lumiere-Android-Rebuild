package app.lumiere.lifemanager.cards.ui

import app.lumiere.lifemanager.cards.domain.CardPriority
import app.lumiere.lifemanager.cards.domain.CardPrivacyLevel
import app.lumiere.lifemanager.cards.domain.CardState
import app.lumiere.lifemanager.cards.domain.UniversalCard
import app.lumiere.lifemanager.cards.domain.UniversalCardContent
import app.lumiere.lifemanager.cards.domain.UniversalCardVariant

/**
 * Conteúdo exclusivamente fictício para avaliação visual da Área 1.
 * Não representa dados do utilizador nem está ligado a módulos funcionais.
 * Remover integralmente depois da aprovação visual.
 */
internal object CardDemoData {
    val cards = listOf(
        UniversalCard(
            stableId = "demo.summary",
            sourceModuleId = "demo",
            variant = UniversalCardVariant.SUMMARY,
            title = "Resumo de demonstração",
            subtitle = "Conteúdo fictício",
            detailsText = "Exemplo visual de um cartão de resumo. Estes valores não pertencem ao utilizador.",
            content = UniversalCardContent.Summary(
                primaryValue = "12 itens fictícios",
                supportingText = "Indicador ilustrativo",
                progressPercent = 65
            ),
            state = CardState.ACTIVE,
            priority = CardPriority.NORMAL,
            privacyLevel = CardPrivacyLevel.L0,
            accessibilityLabel = "Cartão de resumo de demonstração"
        ),
        UniversalCard(
            stableId = "demo.task",
            sourceModuleId = "demo",
            variant = UniversalCardVariant.TASK,
            title = "Tarefa de demonstração",
            subtitle = "Conteúdo fictício",
            detailsText = "Exemplo de descrição e prazo. Não existe tarefa real associada.",
            content = UniversalCardContent.Task(
                description = "Preparar uma atividade ilustrativa",
                dueLabel = "Prazo fictício: amanhã",
                priorityLabel = "Prioridade normal"
            ),
            state = CardState.PENDING,
            priority = CardPriority.NORMAL,
            privacyLevel = CardPrivacyLevel.L0,
            accessibilityLabel = "Cartão de tarefa de demonstração"
        ),
        UniversalCard(
            stableId = "demo.habit",
            sourceModuleId = "demo",
            variant = UniversalCardVariant.HABIT,
            title = "Hábito de demonstração",
            subtitle = "Conteúdo fictício",
            detailsText = "Exemplo de acompanhamento de hábito, sem registo real.",
            content = UniversalCardContent.Habit(
                description = "Exemplo de hábito diário",
                progressLabel = "3 de 5 dias fictícios",
                streakLabel = "Sequência ilustrativa"
            ),
            state = CardState.ACTIVE,
            priority = CardPriority.LOW,
            privacyLevel = CardPrivacyLevel.L0,
            accessibilityLabel = "Cartão de hábito de demonstração"
        ),
        UniversalCard(
            stableId = "demo.project",
            sourceModuleId = "demo",
            variant = UniversalCardVariant.PROJECT,
            title = "Projeto de demonstração",
            subtitle = "Conteúdo fictício",
            detailsText = "Exemplo visual de etapas e progresso. Não representa um projeto real.",
            content = UniversalCardContent.Project(
                description = "Projeto ilustrativo",
                stageLabel = "Etapa fictícia",
                progressPercent = 40
            ),
            state = CardState.ACTIVE,
            priority = CardPriority.NORMAL,
            privacyLevel = CardPrivacyLevel.L0,
            accessibilityLabel = "Cartão de projeto de demonstração"
        ),
        UniversalCard(
            stableId = "demo.insight",
            sourceModuleId = "demo",
            variant = UniversalCardVariant.INSIGHT,
            title = "Perspetiva de demonstração",
            subtitle = "Conteúdo fictício",
            detailsText = "Exemplo de recomendação ilustrativa. Não foi gerada por inteligência real.",
            content = UniversalCardContent.Insight(
                explanation = "Este é um exemplo de análise visual.",
                recommendation = "Nenhuma ação real é recomendada."
            ),
            state = CardState.NEUTRAL,
            priority = CardPriority.LOW,
            privacyLevel = CardPrivacyLevel.L0,
            accessibilityLabel = "Cartão de perspetiva de demonstração"
        ),
        UniversalCard(
            stableId = "demo.alert",
            sourceModuleId = "demo",
            variant = UniversalCardVariant.ALERT,
            title = "Alerta de demonstração",
            subtitle = "Conteúdo fictício",
            detailsText = "Aviso exclusivamente ilustrativo, sem risco real associado.",
            content = UniversalCardContent.Alert(
                explanation = "Exemplo de apresentação de um aviso.",
                impactLabel = "Impacto fictício"
            ),
            state = CardState.NEUTRAL,
            priority = CardPriority.HIGH,
            privacyLevel = CardPrivacyLevel.L0,
            accessibilityLabel = "Cartão de alerta de demonstração"
        ),
        UniversalCard(
            stableId = "demo.approval",
            sourceModuleId = "demo",
            variant = UniversalCardVariant.APPROVAL,
            title = "Aprovação de demonstração",
            subtitle = "Conteúdo fictício",
            detailsText = "Exemplo visual de um pedido pendente. Não existe pedido real nem aprovação executável.",
            content = UniversalCardContent.Approval(
                explanation = "Pedido ilustrativo aguardando decisão.",
                requestedBy = "Origem fictícia"
            ),
            state = CardState.PENDING,
            priority = CardPriority.NORMAL,
            privacyLevel = CardPrivacyLevel.L0,
            accessibilityLabel = "Cartão de aprovação de demonstração"
        ),
        UniversalCard(
            stableId = "demo.event",
            sourceModuleId = "demo",
            variant = UniversalCardVariant.EVENT,
            title = "Evento de demonstração",
            subtitle = "Conteúdo fictício",
            detailsText = "Exemplo de compromisso. Data, hora e local não são reais.",
            content = UniversalCardContent.Event(
                description = "Encontro ilustrativo",
                dateTimeLabel = "Data e hora fictícias",
                locationLabel = "Local de demonstração"
            ),
            state = CardState.NEUTRAL,
            priority = CardPriority.NORMAL,
            privacyLevel = CardPrivacyLevel.L0,
            accessibilityLabel = "Cartão de evento de demonstração"
        ),
        UniversalCard(
            stableId = "demo.entity",
            sourceModuleId = "demo",
            variant = UniversalCardVariant.ENTITY,
            title = "Elemento de demonstração",
            subtitle = "Conteúdo fictício",
            detailsText = "Exemplo genérico para avaliar a apresentação de uma entidade.",
            content = UniversalCardContent.Entity(
                description = "Elemento ilustrativo sem registo real.",
                typeLabel = "Tipo fictício"
            ),
            state = CardState.NEUTRAL,
            priority = CardPriority.NEUTRAL,
            privacyLevel = CardPrivacyLevel.L0,
            accessibilityLabel = "Cartão de elemento de demonstração"
        )
    )
}
