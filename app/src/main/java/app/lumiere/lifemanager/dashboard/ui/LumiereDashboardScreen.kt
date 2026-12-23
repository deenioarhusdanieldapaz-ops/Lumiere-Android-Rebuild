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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import java.util.Locale

/**
 * Dashboard shell for the approved Phase 4 / Block 2 / Area 2 design.
 *
 * Only device date and already-existing actions are shown as available. Domain sections remain
 * explicitly unavailable until their owning modules expose trusted read contracts. No sample,
 * placeholder, or fabricated business data is generated here.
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
    val today = LocalDate.now()
    val dateLabel = today.format(
        DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy", Locale("pt", "MZ"))
    ).replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("pt", "MZ")) else it.toString() }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = LumiereColors.Noir
    ) {
        BoxWithConstraints {
            val wideLayout = maxWidth >= 600.dp
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (wideLayout) 32.dp else 20.dp)
                    .padding(top = 24.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(LumiereSpacing.lg)
            ) {
                DashboardHeader()
                WelcomeCard(dateLabel = dateLabel)

                SectionHeading(title = "A tua atenção", subtitle = "O que merece a tua atenção")
                UnavailableSectionCard(
                    description = "Os alertas e itens prioritários aparecerão quando as respetivas fontes estiverem integradas."
                )

                SectionHeading(title = "Compromissos próximos", subtitle = "O que tens agendado")
                UnavailableSectionCard(
                    description = "Ainda não existe uma fonte de compromissos ligada ao Dashboard."
                )

                if (wideLayout) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LumiereSpacing.md)
                    ) {
                        Column(Modifier.weight(1f)) {
                            SectionHeading(title = "Tarefas e atividades")
                            UnavailableSectionCard(
                                description = "Os dados serão apresentados a partir do módulo responsável."
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            SectionHeading(title = "Projetos e objetivos")
                            UnavailableSectionCard(
                                description = "Os dados serão apresentados a partir do módulo responsável."
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LumiereSpacing.md)
                    ) {
                        Column(Modifier.weight(1f)) {
                            SectionHeading(title = "Hábitos")
                            UnavailableSectionCard(
                                description = "A informação dos hábitos ainda não está ligada."
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            SectionHeading(title = "Insights e recomendações")
                            UnavailableSectionCard(
                                description = "Não serão mostradas recomendações sem uma fonte real."
                            )
                        }
                    }
                } else {
                    SectionHeading(title = "Tarefas e atividades")
                    UnavailableSectionCard(
                        description = "Os dados serão apresentados a partir do módulo responsável."
                    )
                    SectionHeading(title = "Projetos e objetivos")
                    UnavailableSectionCard(
                        description = "Os dados serão apresentados a partir do módulo responsável."
                    )
                    SectionHeading(title = "Hábitos")
                    UnavailableSectionCard(
                        description = "A informação dos hábitos ainda não está ligada."
                    )
                    SectionHeading(title = "Insights e recomendações")
                    UnavailableSectionCard(
                        description = "Não serão mostradas recomendações sem uma fonte real."
                    )
                }

                SectionHeading(title = "Acessos rápidos", subtitle = "Ferramentas já disponíveis")
                QuickActions(
                    onOpenFormsPreview = onOpenFormsPreview,
                    onStartBiometricCheck = onStartBiometricCheck,
                    onCreateBackup = onCreateBackup
                )

                StatusCard(title = "Proteção biométrica", status = biometricStatus)
                StatusCard(title = "Backup", status = backupStatus)
                StatusCard(title = "Navegação", status = navigationStatus)

                Text(
                    text = "LUMIÈRE LIFE MANAGER",
                    style = MaterialTheme.typography.labelSmall,
                    color = LumiereColors.MutedIvory,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LumiereSpacing.sm),
                )
            }
        }
    }
}

@Composable
private fun DashboardHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                text = "✦  LUMIÈRE",
                style = MaterialTheme.typography.titleLarge,
                color = LumiereColors.Gold,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "LIFE MANAGER",
                style = MaterialTheme.typography.labelSmall,
                color = LumiereColors.MutedIvory
            )
        }
        Text(
            text = "NOIR  /  DOURADO",
            style = MaterialTheme.typography.labelSmall,
            color = LumiereColors.Bronze
        )
    }
}

@Composable
private fun WelcomeCard(dateLabel: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = LumiereColors.SurfaceElevated)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)
        ) {
            Text(
                text = "O teu espaço. O teu ritmo.",
                style = MaterialTheme.typography.headlineSmall,
                color = LumiereColors.Ivory
            )
            Text(
                text = dateLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = LumiereColors.Gold
            )
            Text(
                text = "Uma visão clara do que está ligado à tua Lumière.",
                style = MaterialTheme.typography.bodyMedium,
                color = LumiereColors.MutedIvory
            )
        }
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = LumiereColors.Ivory,
            modifier = Modifier.semantics { heading() }
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LumiereColors.MutedIvory
            )
        }
    }
}

@Composable
private fun UnavailableSectionCard(description: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = LumiereColors.Surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(42.dp)
                    .background(LumiereColors.Bronze, RoundedCornerShape(2.dp))
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Indisponível nesta integração",
                    style = MaterialTheme.typography.titleSmall,
                    color = LumiereColors.Gold
                )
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
private fun QuickActions(
    onOpenFormsPreview: () -> Unit,
    onStartBiometricCheck: () -> Unit,
    onCreateBackup: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)) {
        QuickActionButton(
            label = "Pré-visualizar Formulário Universal",
            onClick = onOpenFormsPreview
        )
        QuickActionButton(
            label = "Testar proteção biométrica",
            onClick = onStartBiometricCheck
        )
        QuickActionButton(
            label = "Criar backup de teste",
            onClick = onCreateBackup
        )
    }
}

@Composable
private fun QuickActionButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = LumiereColors.SurfaceElevated,
            contentColor = LumiereColors.Gold
        )
    ) {
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StatusCard(title: String, status: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = LumiereColors.Surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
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
}
