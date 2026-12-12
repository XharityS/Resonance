package echostats

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemeMode { System, Light, Dark }
enum class Accent { Iris, Jade, Rose, Ocean, Amber, Slate, Teal }

internal data class EchoColors(
    val background: Color, val surface: Color, val secondary: Color, val overlay: Color,
    val selected: Color, val accentSurface: Color, val accent: Color, val onAccent: Color,
    val text: Color, val muted: Color, val line: Color, val error: Color,
    val stage: Color, val onStage: Color, val signal: Color
) {
    val logo get() = selected
    val chart get() = accent
}

internal val Echo = compositionLocalOf { palette(false, Accent.Iris) }

internal fun palette(dark: Boolean, accent: Accent): EchoColors {
    val (key, tint, signal) = when (accent) {
        Accent.Iris -> Triple(if (dark) 0xFFD4C8FF else 0xFF60478C, if (dark) 0xFF37313E else 0xFFEDE7F4, 0xFFDCC6FF)
        Accent.Jade -> Triple(if (dark) 0xFFBEDEAA else 0xFF386047, if (dark) 0xFF283B31 else 0xFFE2EDDB, 0xFFC6EC9F)
        Accent.Rose -> Triple(if (dark) 0xFFFFBDAD else 0xFF8F4A42, if (dark) 0xFF46312F else 0xFFF9E5DF, 0xFFFFBFA9)
        Accent.Ocean -> Triple(if (dark) 0xFFA3CEFF else 0xFF16548A, if (dark) 0xFF20344A else 0xFFE0EEFC, 0xFF9CD6FF)
        Accent.Amber -> Triple(if (dark) 0xFFF9CA77 else 0xFF795000, if (dark) 0xFF403423 else 0xFFFBEDCF, 0xFFFFD683)
        Accent.Slate -> Triple(if (dark) 0xFFC1CEE0 else 0xFF44566E, if (dark) 0xFF2C3541 else 0xFFE5EBF2, 0xFFD4DFF1)
        Accent.Teal -> Triple(if (dark) 0xFF75DACE else 0xFF00665D, if (dark) 0xFF193C39 else 0xFFD8F3EF, 0xFF78EFE0)
    }
    return EchoColors(
        background = Color(if (dark) 0xFF141814 else 0xFFF4F4ED),
        surface = Color(if (dark) 0xFF202620 else 0xFFFFFEF8),
        secondary = Color(if (dark) 0xFF2C322B else 0xFFE9EBE2),
        overlay = Color(if (dark) 0xFF333B33 else 0xFFFFFFFF),
        selected = androidx.compose.ui.graphics.lerp(Color(tint), Color(key), .11f),
        accentSurface = Color(tint), accent = Color(key), onAccent = if (dark) Color(0xFF1E231E) else Color.White,
        text = Color(if (dark) 0xFFF1F4E9 else 0xFF202820), muted = Color(if (dark) 0xFFB4BDAF else 0xFF596454),
        line = Color(if (dark) 0xFF3A4339 else 0xFFD6DCD0), error = Color(if (dark) 0xFFFFB5AA else 0xFF9A3834),
        stage = Color(if (dark) 0xFF25382F else 0xFF263B31), onStage = Color(0xFFF4F6EA), signal = Color(signal)
    )
}
