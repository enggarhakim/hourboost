package id.nggr.hourboost.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import id.nggr.hourboost.R
import id.nggr.hourboost.data.model.Accent
import id.nggr.hourboost.data.model.ThemeMode

@Immutable
data class PaletteColors(
    val isLight: Boolean,
    val background: Color,
    val surface: Color,
    val elevated: Color,
    val accent: Color,
    val text: Color,
    val textMuted: Color,
    val connected: Color,
    val warning: Color,
    val error: Color,
)

/** Builds the colors of a theme. The accent also tints the text a little, so it is visible throughout. */
fun paletteOf(mode: ThemeMode, accent: Accent): PaletteColors {
    val light = mode == ThemeMode.LIGHT
    val text = if (light) Color(0xFF0F172A) else Color(0xFFF1F5F9)
    val muted = if (light) Color(0xFF475569) else Color(0xFF94A3B8)
    val accentColor = when (accent) {
        Accent.RED -> if (light) Color(0xFFC8102E) else Color(0xFFFF7A85)
        Accent.BLUE -> if (light) Color(0xFF075985) else Color(0xFF66C0F4)
        Accent.GREEN -> if (light) Color(0xFF166534) else Color(0xFF4ADE80)
        Accent.AMBER -> if (light) Color(0xFF92400E) else Color(0xFFFBBF24)
        Accent.PINK -> if (light) Color(0xFF9D174D) else Color(0xFFF472B6)
        Accent.VIOLET -> if (light) Color(0xFF5B21B6) else Color(0xFFA78BFA)
        Accent.MONO -> text
    }
    return PaletteColors(
        isLight = light,
        background = when (mode) {
            ThemeMode.OLED -> Color.Black
            ThemeMode.DARK -> Color(0xFF0F141B)
            ThemeMode.LIGHT -> Color(0xFFF8FAFC)
        },
        surface = when (mode) {
            ThemeMode.OLED -> Color(0xFF0D1117)
            ThemeMode.DARK -> Color(0xFF19212B)
            ThemeMode.LIGHT -> Color(0xFFE9EEF4)
        },
        elevated = when (mode) {
            ThemeMode.OLED -> Color(0xFF1F2933)
            ThemeMode.DARK -> Color(0xFF222D39)
            ThemeMode.LIGHT -> Color(0xFFCBD5E1)
        },
        accent = accentColor,
        text = lerp(text, accentColor, 0.15f),
        textMuted = lerp(muted, accentColor, 0.35f),
        connected = if (light) Color(0xFF166534) else Color(0xFF4ADE80),
        warning = if (light) Color(0xFF92400E) else Color(0xFFFBBF24),
        error = if (light) Color(0xFFB91C1C) else Color(0xFFF87171),
    )
}

private val LocalPalette = staticCompositionLocalOf { paletteOf(ThemeMode.LIGHT, Accent.RED) }

/** The colors of the current theme. */
object Palette {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.surface
    val Elevated: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.elevated
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accent
    val Text: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.text
    val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.textMuted
    val Connected: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.connected
    val Warning: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.warning
    val Error: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.error
}

private fun schemeOf(colors: PaletteColors): ColorScheme =
    (if (colors.isLight) lightColorScheme() else darkColorScheme()).copy(
        primary = colors.accent,
        onPrimary = colors.background,
        background = colors.background,
        onBackground = colors.text,
        surface = colors.background,
        onSurface = colors.text,
        surfaceVariant = colors.elevated,
        onSurfaceVariant = colors.textMuted,
        outline = colors.textMuted,
        outlineVariant = colors.elevated,
        error = colors.error,
    )

private val Ubuntu = FontFamily(
    Font(R.font.ubuntu_regular, FontWeight.Normal),
    Font(R.font.ubuntu_bold, FontWeight.Bold),
)

/** For marks such as `[x]`, which must be as wide as `[ ]`. */
val UbuntuMono = FontFamily(Font(R.font.ubuntu_mono))

private fun ubuntu(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = Ubuntu,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
)

private val Type = Typography(
    headlineSmall = ubuntu(26, 32, FontWeight.Bold),
    titleMedium = ubuntu(16, 22, FontWeight.Bold),
    titleSmall = ubuntu(14, 19, FontWeight.Bold),
    bodyLarge = ubuntu(14, 19),
    bodyMedium = ubuntu(14, 19),
    bodySmall = ubuntu(13, 17),
    labelLarge = ubuntu(14, 19),
)

@Composable
fun HourBoostTheme(
    mode: ThemeMode = ThemeMode.LIGHT,
    accent: Accent = Accent.RED,
    content: @Composable () -> Unit,
) {
    val colors = remember(mode, accent) { paletteOf(mode, accent) }
    MaterialTheme(colorScheme = remember(colors) { schemeOf(colors) }, typography = Type) {
        CompositionLocalProvider(
            LocalPalette provides colors,
            LocalContentColor provides colors.text,
            content = content,
        )
    }
}
