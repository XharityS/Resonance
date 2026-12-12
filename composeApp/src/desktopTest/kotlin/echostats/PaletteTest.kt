package echostats

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.test.*

class PaletteTest {
    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance()
        val y = b.luminance()
        return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
    }

    @Test fun palettesKeepTextAndHeroContrast() {
        for (accent in Accent.entries) {
            for (dark in listOf(false, true)) with(palette(dark, accent)) {
                assertTrue(stage.luminance() < .1f)
                for ((a,b) in listOf(text to background, muted to surface, onAccent to this.accent,
                    this.accent to accentSurface, signal to stage, onStage to stage)) {
                    assertTrue(contrast(a,b) >= 4.5f, "$accent dark=$dark $a $b")
                }
            }
        }
    }

    @Test fun savedIdentifiersRoundTripIndependently() {
        for (accent in Accent.entries) for (theme in ThemeMode.entries) {
            val prefs = Preferences(accent = accent, theme = theme)
            assertEquals(prefs, Preferences.read(prefs.values()))
        }
        assertEquals(Accent.Iris, Preferences.read(mapOf("accent" to "removed")).accent)
    }
}
