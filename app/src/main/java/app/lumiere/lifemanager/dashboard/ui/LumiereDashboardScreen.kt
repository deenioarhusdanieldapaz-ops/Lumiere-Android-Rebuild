package app.lumiere.lifemanager.dashboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lumiere.lifemanager.ui.theme.LumiereColors
import app.lumiere.lifemanager.ui.theme.LumiereSpacing
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Global Dashboard entry point.
 *
 * Domain sources are not integrated in this phase. Their sections therefore render UNAVAILABLE
 * instead of fabricated examples, counters, empty lists or sample commitments. Existing global
 * actions remain available through their existing callbacks.
 */
@Composable
fun LumiereDashboardScreen(
    biometricStatus: String,
    backupStatus: String,
    navigationStatus: String,
    onOpenFormsPreview: () -> Unit,
    onStartBiometricCheck: () -> Unit,
    onCreateBackup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = Locale("pt", "MZ")
    val today = LocalDate.now()
    val dateLabel = today.format(
        DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy", locale)
    ).replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    val weekNumber = today.get(WeekFields.of(locale).weekOfWeekBasedYear())

    Surface(modifier = modifier.fillMaxSize(), color = LumiereColors.Noir) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LumiereSpacing.lg)
                .padding(top = LumiereSpacing.md, bottom = LumiereSpacing.xxxl),
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.lg)
        ) {
            DashboardBrandHeader()
            DashboardContextHeader(dateLabel = dateLabel, weekNumber = weekNumber)

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth >= 600.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(LumiereSpacing.md)) {
                        DashboardSectionPanel(
                            title = "Resumo principal",
                            description = "A síntese geral aparecerá quando existir uma fonte real integrada.",
                            state = DashboardSectionState.UNAVAILABLE,
                            modifier = Modifier.weight(1f)
                        )
                        DashboardSectionPanel(
                            title = "A tua atenção",
                            description = "Alertas, prioridades e pedidos só serão apresentados após confirmação pela respetiva fonte.",
                            state = DashboardSectionState.UNAVAILABLE,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.md)) {
                        DashboardSectionPanel(
                            title = "Resumo principal",
                            description = "A síntese geral aparecerá quando existir uma fonte real integrada.",
                            state = DashboardSectionState.UNAVAILABLE
                        )
                        DashboardSectionPanel(
                            title = "A tua atenção",
                            description = "Alertas, prioridades e pedidos só serão apresentados após confirmação pela respetiva fonte.",
                            state = DashboardSectionState.UNAVAILABLE
                        )
                    }
                }
            }

            DashboardSectionPanel(
                title = "Compromissos próximos",
                description = "Os compromissos serão apresentados aqui quando uma fonte válida estiver integrada.",
                state = DashboardSectionState.UNAVAILABLE
            )

            SectionHeading(
                title = "As tuas áreas",
                subtitle = "Secções preparadas para integração futura."
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth >= 600.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.md)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(LumiereSpacing.md)) {
                            DomainSectionPanel("Tarefas", "Atividades e prazos.", Modifier.weight(1f))
                            DomainSectionPanel("Projetos e objetivos", "Acompanhamento de projetos.", Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(LumiereSpacing.md)) {
                            DomainSectionPanel("Hábitos e continuidade", "Continuidade e consistência.", Modifier.weight(1f))
                            DomainSectionPanel("Insights e recomendações", "Perspetivas fundamentadas em dados.", Modifier.weight(1f))
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.md)) {
                        DomainSectionPanel("Tarefas", "Atividades e prazos.")
                        DomainSectionPanel("Projetos e objetivos", "Acompanhamento de projetos.")
                        DomainSectionPanel("Hábitos e continuidade", "Continuidade e consistência.")
                        DomainSectionPanel("Insights e recomendações", "Perspetivas fundamentadas em dados.")
                    }
                }
            }

            SectionHeading(
                title = "Acessos rápidos",
                subtitle = "Ferramentas globais disponíveis nesta versão."
            )
            GlobalQuickActions(
                onOpenFormsPreview = onOpenFormsPreview,
                onStartBiometricCheck = onStartBiometricCheck,
                onCreateBackup = onCreateBackup
            )

            SectionHeading(
                title = "Estado da aplicação",
                subtitle = "Estado das ferramentas globais ligadas."
            )
            ApplicationStatus(
                biometricStatus = biometricStatus,
                backupStatus = backupStatus,
                navigationStatus = navigationStatus
            )

            Text(
                text = "LUMIÈRE  •  LIFE MANAGER",
                style = MaterialTheme.typography.labelSmall,
                color = LumiereColors.Bronze,
                modifier = Modifier.fillMaxWidth().padding(top = LumiereSpacing.sm)
            )
        }
    }
}

private enum class DashboardSectionState {
    INITIAL_LOADING,
    CONTENT,
    EMPTY,
    PARTIAL,
    REFRESHING,
    ERROR,
    UNAVAILABLE,
    ACCESS_DENIED
}

@Composable
private fun DashboardBrandHeader() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "LUMIÈRE",
                    style = MaterialTheme.typography.headlineMedium,
                    color = LumiereColors.Gold,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "LIFE MANAGER",
                    style = MaterialTheme.typography.labelSmall,
                    color = LumiereColors.MutedIvory
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "ESPAÇO PESSOAL",
                style = MaterialTheme.typography.labelSmall,
                color = LumiereColors.Bronze
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(LumiereColors.Border)
        )
    }
}

@Composable
private fun DashboardContextHeader(dateLabel: String, weekNumber: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)) {
        Text(
            text = "O teu dia",
            style = MaterialTheme.typography.headlineLarge,
            color = LumiereColors.Ivory,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = dateLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = LumiereColors.MutedIvory
        )
        Text(
            text = "Semana $weekNumber",
            style = MaterialTheme.typography.labelMedium,
            color = LumiereColors.Bronze
        )
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xxs)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = LumiereColors.Gold,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = LumiereColors.MutedIvory
        )
    }
}

@Composable
private fun DashboardSectionPanel(
    title: String,
    description: String,
    state: DashboardSectionState,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, LumiereColors.Border),
        colors = CardDefaults.cardColors(containerColor = LumiereColors.Surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(LumiereSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = LumiereColors.Ivory,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = stateMessage(state),
                style = MaterialTheme.typography.labelMedium,
                color = if (state == DashboardSectionState.ACCESS_DENIED) {
                    LumiereColors.MutedIvory
                } else {
                    LumiereColors.Gold
                }
            )
            if (state != DashboardSectionState.ACCESS_DENIED) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = LumiereColors.MutedIvory
                )
            }
        }
    }
}

@Composable
private fun DomainSectionPanel(
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    DashboardSectionPanel(
        title = title,
        description = description,
        state = DashboardSectionState.UNAVAILABLE,
        modifier = modifier
    )
}

private fun stateMessage(state: DashboardSectionState): String = when (state) {
    DashboardSectionState.INITIAL_LOADING -> "A carregar…"
    DashboardSectionState.CONTENT -> "Conteúdo disponível"
    DashboardSectionState.EMPTY -> "Sem conteúdo"
    DashboardSectionState.PARTIAL -> "Informação parcial"
    DashboardSectionState.REFRESHING -> "A atualizar…"
    DashboardSectionState.ERROR -> "Não foi possível carregar esta informação."
    DashboardSectionState.UNAVAILABLE -> "Fonte não integrada"
    DashboardSectionState.ACCESS_DENIED -> "Conteúdo indisponível"
}

@Composable
private fun GlobalQuickActions(
    onOpenFormsPreview: () -> Unit,
    onStartBiometricCheck: () -> Unit,
    onCreateBackup: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)) {
        QuickActionButton(
            title = "Formulário Universal",
            description = "Abrir a pré-visualização disponível.",
            onClick = onOpenFormsPreview
        )
        QuickActionButton(
            title = "Proteção biométrica",
            description = "Verificar a autenticação biométrica deste dispositivo.",
            onClick = onStartBiometricCheck
        )
        QuickActionButton(
            title = "Backup e recuperação",
            description = "Criar um backup dos dados locais.",
            onClick = onCreateBackup
        )
    }
}

@Composable
private fun QuickActionButton(
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = LumiereColors.SurfaceElevated,
            contentColor = LumiereColors.Ivory
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = LumiereSpacing.lg,
            vertical = LumiereSpacing.md
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xxs)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = LumiereColors.Gold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = LumiereColors.MutedIvory,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ApplicationStatus(
    biometricStatus: String,
    backupStatus: String,
    navigationStatus: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, LumiereColors.Border),
        colors = CardDefaults.cardColors(containerColor = LumiereColors.Surface)
    ) {
        Column(
            modifier = Modifier.padding(LumiereSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.md)
        ) {
            StatusLine(title = "Biometria", status = biometricStatus)
            StatusDivider()
            StatusLine(title = "Backup", status = backupStatus)
            StatusDivider()
            StatusLine(title = "Navegação", status = navigationStatus)
        }
    }
}

@Composable
private fun StatusLine(title: String, status: String) {
    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xxs)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = LumiereColors.Gold
        )
        Text(
            text = status,
            style = MaterialTheme.typography.bodySmall,
            color = LumiereColors.MutedIvory
        )
    }
}

@Composable
private fun StatusDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(LumiereColors.Border)
    )
}
