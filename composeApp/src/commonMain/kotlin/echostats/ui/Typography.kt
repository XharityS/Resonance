package echostats

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import echostats.resources.*
import org.jetbrains.compose.resources.Font

internal val EchoFont = compositionLocalOf<FontFamily> { FontFamily.Default }

@Composable
internal fun EchoTypography(content: @Composable () -> Unit) {
    val font = Font(Res.font.inter)
    CompositionLocalProvider(EchoFont provides FontFamily(font), content = content)
}

@Composable
internal fun Txt(
    text: String,
    size: Int = 14,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
    weight: FontWeight = FontWeight.Normal,
    lines: Int = Int.MAX_VALUE,
    numeric: Boolean = false,
    color: Color = if (muted) Echo.current.muted else Echo.current.text
) {
    BasicText(text, modifier, style = TextStyle(
        color = color, fontSize = size.sp, fontWeight = weight,
        fontFamily = EchoFont.current, lineHeight = (size * if (size >= 32) 1.08f else 1.32f).sp,
        letterSpacing = (if (size >= 32) -size * .045f else 0f).sp,
        fontFeatureSettings = if (numeric) "tnum" else null
    ), maxLines = lines, overflow = TextOverflow.Ellipsis)
}
