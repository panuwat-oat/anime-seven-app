package local.animeseven.ui.theme

import local.animeseven.tv.TvFocusRing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AppColorScheme = darkColorScheme(
    primary = accent,
    onPrimary = text,
    primaryContainer = accentPress,
    onPrimaryContainer = text,
    secondary = op,
    tertiary = ed,
    background = bg,
    onBackground = text,
    surface = surface,
    onSurface = text,
    surfaceVariant = surface2,
    onSurfaceVariant = text2,
    surfaceContainer = surface2,
    surfaceContainerHigh = surface3,
    surfaceContainerHighest = surface3,
    outline = line,
    outlineVariant = lineStrong,
    error = err,
    onError = text,
    errorContainer = errSoft,
    scrim = scrim,
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun AnimeSevenTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = { TvFocusRing(content) },
    )
}
