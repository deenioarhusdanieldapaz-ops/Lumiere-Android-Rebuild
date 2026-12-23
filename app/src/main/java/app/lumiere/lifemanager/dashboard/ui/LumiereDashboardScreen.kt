package app.lumiere.lifemanager.dashboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
 * Global Dashboard shell.
 *
 * Domain modules are intentionally outside this screen in the current phase. The layout provides
 * a stable global entry point and keeps existing global actions available without fabricated data.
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
    val dateLabel = LocalDate.now().format(
        DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy", locale)
    ).replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }

    Surface(modifier = modifier.fillMaxSize(), color = LumiereColors.Noir) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LumiereSpacing.lg)
                .padding(top = LumiereSpacing.lg, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.lg)
        ) {
            DashboardHeader()

            WelcomePanel(dateLabel = dateLabel)

            SectionHeading(
                title = "O teu espaço",
                subtitle = "Um ponto de partida para organizar a tua vida."
            )
            OverviewPanel()

            SectionHeading(
                title = "Ferramentas globais",
                subtitle = "Ações disponíveis nesta versão."
            )
            GlobalTools(
                onOpenFormsPreview = onOpenFormsPreview,
                onStartBiometricCheck = onStartBiometricCheck,
                onCreateBackup = onCreateBackup
            )

            SectionHeading(
                title = "Estado da aplicação",
                subtitle = "Informação das funcionalidades globais ligadas."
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = LumiereSpacing.sm)
            )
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
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "✦  LUMIÈRE",
                style = MaterialTheme.typography.headlineSmall,
                color = LumiereColors.Gold,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "LIFE MANAGER",
                style = MaterialTheme.typography.labelSmall,
                color = LumiereColors.MutedIvory
            )
        }
        Surface(
            color = LumiereColors.SurfaceElevated,
            shape = RoundedCornerShape(50)
        ) {
            Text(
                text = "ESPAÇO PESSOAL",
                style = MaterialTheme.typography.labelSmall,
                color = LumiereColors.Bronze,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun WelcomePanel(dateLabel: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = LumiereColors.SurfaceElevated)
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)
        ) {
            Text(
                text = "Bem-vindo à tua Lumière.",
                style = MaterialTheme.typography.headlineMedium,
                color = LumiereColors.Ivory,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = dateLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = LumiereColors.Gold
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(LumiereColors.Border)
            )
            Text(
                text = "O teu espaço para acompanhar, organizar e cuidar do que é importante.",
                style = MaterialTheme.typography.bodyLarge,
                color = LumiereColors.MutedIvory
            )
        }
    }
}

@Composable
private fun OverviewPanel() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = LumiereColors.Surface)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)
        ) {
            Text(
                text = "Uma visão, tudo no seu lugar.",
                style = MaterialTheme.typography.titleMedium,
                color = LumiereColors.Ivory
            )
            Text(
                text = "Este Dashboard é a entrada principal da aplicação. As áreas de trabalho serão ligadas aqui nas próximas fases, respeitando a navegação, os dados e as permissões de cada área.",
                style = MaterialTheme.typography.bodyMedium,
                color = LumiereColors.MutedIvory
            )
            Text(
                text = "Estrutura global preparada para crescer.",
                style = MaterialTheme.typography.labelMedium,
                color = LumiereColors.Gold
            )
        }
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = LumiereColors.Ivory,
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
private fun GlobalTools(
    onOpenFormsPreview: () -> Unit,
    onStartBiometricCheck: () -> Unit,
    onCreateBackup: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)) {
        GlobalToolButton(
            title = "Formulário Universal",
            description = "Abrir a pré-visualização do sistema de formulários.",
            onClick = onOpenFormsPreview
        )
        GlobalToolButton(
            title = "Proteção biométrica",
            description = "Verificar a autenticação biométrica deste dispositivo.",
            onClick = onStartBiometricCheck
        )
        GlobalToolButton(
            title = "Backup e recuperação",
            description = "Criar um backup de teste dos dados locais.",
            onClick = onCreateBackup
        )
    }
}

@Composable
private fun GlobalToolButton(
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(76.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = LumiereColors.SurfaceElevated,
            contentColor = LumiereColors.Ivory
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 16.dp,
            vertical = 10.dp
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp)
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
        colors = CardDefaults.cardColors(containerColor = LumiereColors.Surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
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
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
