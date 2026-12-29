package id.nggr.hourboost.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Palette {
    val Background = Color(0xFF0F141B)
    val Surface = Color(0xFF19212B)
    val Elevated = Color(0xFF222D39)
    val Accent = Color(0xFF66C0F4)
    val Text = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFF94A3B8)
    val Connected = Color(0xFF4ADE80)
    val Warning = Color(0xFFFBBF24)
    val Error = Color(0xFFEF4444)
}

private val Colors = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.Background,
    primaryContainer = Palette.Elevated,
    onPrimaryContainer = Palette.Accent,
    secondary = Palette.Accent,
    onSecondary = Palette.Background,
    secondaryContainer = Palette.Elevated,
    onSecondaryContainer = Palette.Text,
    background = Palette.Background,
    onBackground = Palette.Text,
    surface = Palette.Background,
    onSurface = Palette.Text,
    surfaceVariant = Palette.Elevated,
    onSurfaceVariant = Palette.TextMuted,
    surfaceContainerLowest = Palette.Background,
    surfaceContainerLow = Palette.Surface,
    surfaceContainer = Palette.Surface,
    surfaceContainerHigh = Palette.Elevated,
    surfaceContainerHighest = Palette.Elevated,
    inverseSurface = Palette.Elevated,
    inverseOnSurface = Palette.Text,
    inversePrimary = Palette.Accent,
    outline = Color(0xFF5B6B80),
    outlineVariant = Palette.Elevated,
    error = Palette.Error,
    onError = Palette.Text,
)

/** The phone's own monospaced font, so nothing has to be bundled. */
private fun mono(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
)

private val Type = Typography(
    titleMedium = mono(15, 20, FontWeight.Bold),
    titleSmall = mono(13, 18, FontWeight.Bold),
    bodyLarge = mono(13, 18),
    bodyMedium = mono(13, 18),
    bodySmall = mono(12, 16),
    labelLarge = mono(13, 18),
)

/** Dark only, like the terminal it is modelled on. */
@Composable
fun HourBoostTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = Colors,
    typography = Type,
) {
    CompositionLocalProvider(LocalContentColor provides Palette.Text, content = content)
}
