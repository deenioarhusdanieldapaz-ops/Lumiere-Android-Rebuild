package app.lumiere.lifemanager.forms.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import app.lumiere.lifemanager.ui.theme.LumiereColors
import app.lumiere.lifemanager.ui.theme.LumiereSpacing

/** Loading, empty, error and alert presentations shared by forms and future module screens. */

@Composable
fun LumiereLoadingState(
    message: String = "A carregar…",
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(LumiereSpacing.lg)
            .semantics { contentDescription = message },
        horizontalArrangement = Arrangement.spacedBy(LumiereSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(color = LumiereColors.Gold)
        Text(message, color = LumiereColors.Ivory)
    }
}

@Composable
fun LumiereEmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(LumiereSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = LumiereColors.Ivory)
        Text(description, style = MaterialTheme.typography.bodyMedium, color = LumiereColors.MutedIvory)
        if (actionLabel != null && onAction != null) {
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun LumiereErrorState(
    message: String,
    modifier: Modifier = Modifier,
    retryLabel: String? = null,
    onRetry: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = LumiereColors.Surface,
        contentColor = LumiereColors.Error,
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .padding(LumiereSpacing.lg)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.sm)
        ) {
            Text("Não foi possível concluir", style = MaterialTheme.typography.titleSmall)
            Text(message, style = MaterialTheme.typography.bodyMedium)
            if (retryLabel != null && onRetry != null) {
                Button(onClick = onRetry) { Text(retryLabel) }
            }
        }
    }
}

@Composable
fun LumiereAlertMessage(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    isCritical: Boolean = false
) {
    val semanticColor = if (isCritical) LumiereColors.Error else LumiereColors.Warning
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = LumiereColors.SurfaceElevated,
        contentColor = LumiereColors.Ivory,
        shape = MaterialTheme.shapes.small
    ) {
        Column(
            modifier = Modifier
                .padding(LumiereSpacing.md)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(LumiereSpacing.xs)
        ) {
            Text(title, color = semanticColor, style = MaterialTheme.typography.titleSmall)
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun LumiereInlineMessage(
    message: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false
) {
    Text(
        text = message,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (isError) LumiereColors.Error else LumiereColors.MutedIvory,
        style = MaterialTheme.typography.bodySmall
    )
}
