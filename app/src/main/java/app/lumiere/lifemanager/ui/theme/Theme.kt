package app.lumiere.lifemanager.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val LumiereDarkColorScheme = darkColorScheme(
    primary = LumiereColors.Gold,
    onPrimary = LumiereColors.Noir,
    primaryContainer = LumiereColors.SurfaceElevated,
    onPrimaryContainer = LumiereColors.Ivory,
    secondary = LumiereColors.Bronze,
    onSecondary = LumiereColors.Noir,
    secondaryContainer = LumiereColors.SurfaceElevated,
    onSecondaryContainer = LumiereColors.Ivory,
    tertiary = LumiereColors.Ivory,
    onTertiary = LumiereColors.Noir,
    background = LumiereColors.Noir,
    onBackground = LumiereColors.Ivory,
    surface = LumiereColors.Surface,
    onSurface = LumiereColors.Ivory,
    surfaceVariant = LumiereColors.SurfaceElevated,
    onSurfaceVariant = LumiereColors.MutedIvory,
    outline = LumiereColors.Border,
    outlineVariant = LumiereColors.Border,
    error = LumiereColors.Error,
    onError = LumiereColors.Noir
)

/** Single global theme entry point for every Lumière screen and reusable component. */
@Composable
fun LumiereTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LumiereDarkColorScheme,
        typography = LumiereTypography,
        shapes = LumiereShapes,
        content = content
    )
}
