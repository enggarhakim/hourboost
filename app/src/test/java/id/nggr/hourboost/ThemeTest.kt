package id.nggr.hourboost

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import id.nggr.hourboost.data.model.Accent
import id.nggr.hourboost.data.model.ThemeMode
import id.nggr.hourboost.ui.theme.paletteOf
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {

    /** 4.5 to 1 is what WCAG AA asks for with text of this size. */
    @Test fun `all text is readable in every theme with every accent`() {
        for (mode in ThemeMode.entries) {
            for (accent in Accent.entries) {
                val colors = paletteOf(mode, accent)
                val texts = with(colors) { listOf(this.accent, text, textMuted, connected, warning, error) }
                for (text in texts) {
                    for (background in listOf(colors.background, colors.surface)) {
                        val ratio = contrast(text, background)
                        assertTrue("$mode $accent $text on $background: $ratio", ratio >= 4.5f)
                    }
                }
            }
        }
    }

    @Test fun `dark and OLED do not look alike`() {
        val dark = paletteOf(ThemeMode.DARK, Accent.RED)
        val oled = paletteOf(ThemeMode.OLED, Accent.RED)
        assertTrue(contrast(dark.background, oled.background) >= 1.3f)
        assertTrue(contrast(dark.surface, oled.surface) >= 1.3f)
    }

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
