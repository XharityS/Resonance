package echostats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import echostats.resources.Res
import echostats.resources.inter
import org.jetbrains.compose.resources.Font

enum class ThemeMode { System, Light, Dark }
enum class Accent { Iris, Jade, Rose }

internal data class EchoColors(
    val background: Color, val surface: Color, val secondary: Color,
    val accentSurface: Color, val accent: Color, val onAccent: Color,
    val text: Color, val muted: Color, val line: Color, val error: Color,
    val chart: Color, val logo: Color
)

internal val Echo = compositionLocalOf { palette(false, Accent.Iris) }
internal val Motion = compositionLocalOf { true }
private val EchoFont = compositionLocalOf<FontFamily> { FontFamily.Default }

@Composable
internal fun EchoTypography(content: @Composable () -> Unit) {
    val font = Font(Res.font.inter)
    CompositionLocalProvider(EchoFont provides FontFamily(font), content = content)
}

internal fun palette(dark: Boolean, accent: Accent): EchoColors {
    val key = when (accent) {
        Accent.Iris -> if (dark) Color(0xFFC0B4FF) else Color(0xFF5743AE)
        Accent.Jade -> if (dark) Color(0xFF8DE1C1) else Color(0xFF186B53)
        Accent.Rose -> if (dark) Color(0xFFFFB0C7) else Color(0xFFA1335B)
    }
    return if (dark) EchoColors(
        Color(0xFF15141A), Color(0xFF211F29), Color(0xFF2C2937), Color(0xFF302A47),
        key, Color(0xFF202035), Color(0xFFF6F3FF), Color(0xFFB4AEC4), Color(0xFF3B3748),
        Color(0xFFFFACB5), Color(0xFF83D6BA), Color(0xFF262139)
    ) else EchoColors(
        Color(0xFFF3F2F8), Color(0xFFFFFFFF), Color(0xFFEEECF5), Color(0xFFE9E2FA),
        key, Color(0xFFFFFFFF), Color(0xFF201D2B), Color(0xFF635E73), Color(0xFFE2DFEA),
        Color(0xFFA72843), Color(0xFF256E62), Color(0xFFDDD2FC)
    )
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
        fontFamily = EchoFont.current, lineHeight = (size * 1.28f).sp,
        fontFeatureSettings = if (numeric) "tnum" else null
    ), maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun EchoButton(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val colors = Echo.current
    val hover = remember { MutableInteractionSource() }
    val hovering by hover.collectIsHoveredAsState()
    val background = when {
        !enabled -> colors.secondary
        primary -> if (hovering) colors.accent.copy(alpha = .87f) else colors.accent
        selected -> colors.accentSurface
        hovering -> colors.line
        else -> colors.secondary
    }
    Box(modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(13.dp)).background(background)
        .hoverable(hover, enabled).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 13.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
        Txt(label, 13, weight = FontWeight.SemiBold, lines = 1,
            color = if (!enabled) colors.muted else if (primary) colors.onAccent else if (selected) colors.accent else colors.text)
    }
}

@Composable
internal fun EchoField(value: String, hint: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val colors = Echo.current
    BasicTextField(
        value, onChange, modifier.heightIn(min = 42.dp),
        textStyle = TextStyle(color = colors.text, fontSize = 14.sp, fontFamily = EchoFont.current),
        singleLine = true, cursorBrush = SolidColor(colors.accent),
        decorationBox = { input ->
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.secondary)
                .border(1.dp, colors.line, RoundedCornerShape(12.dp)).padding(12.dp)) {
                if (value.isEmpty()) Txt(hint, muted = true, lines = 1)
                input()
            }
        }
    )
}

@Composable
internal fun <T> EchoMenu(label: String, items: List<T>, describe: (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        EchoButton(label + "  ▾") { open = true }
        if (open) Popup(
            alignment = Alignment.TopStart,
            offset = androidx.compose.ui.unit.IntOffset(0, 40),
            onDismissRequest = { open = false },
            properties = PopupProperties(focusable = true)
        ) {
            val shape = RoundedCornerShape(16.dp)
            androidx.compose.foundation.lazy.LazyColumn(
                Modifier.widthIn(min = 190.dp, max = 330.dp).heightIn(max = 350.dp)
                    .clip(shape).background(Echo.current.surface).border(1.dp, Echo.current.line, shape)
                    .padding(6.dp)
            ) {
                items(items.size) { i ->
                    EchoButton(describe(items[i]), Modifier.fillMaxWidth()) {
                        open = false
                        onPick(items[i])
                    }
                    Spacer(Modifier.height(3.dp))
                }
            }
        }
    }
}

@Composable
internal fun Card(
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.clip(RoundedCornerShape(if (hero) 32.dp else 24.dp))
        .background(if (hero) Echo.current.accentSurface else Echo.current.surface)
        .padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
internal fun Stat(label: String, value: String, modifier: Modifier = Modifier, foot: String? = null) {
    Card(modifier) {
        Txt(label, 13, muted = true, weight = FontWeight.Medium)
        Txt(value, 27, weight = FontWeight.SemiBold, numeric = true)
        if (foot != null) Txt(foot, 12, muted = true)
    }
}

@Composable
internal fun EchoLogo(modifier: Modifier = Modifier) {
    val colors = Echo.current
    Canvas(modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(colors.logo)) {
        val heights = listOf(.24f, .52f, .69f, .43f, .24f)
        for ((i, h) in heights.withIndex()) {
            val width = size.width * .072f
            val height = size.height * h
            drawRoundRect(colors.accent, Offset(size.width * (.205f + i * .13f), (size.height - height) / 2),
                Size(width, height), CornerRadius(width / 2))
        }
    }
}

@Composable
internal fun SeriesChart(
    points: List<Point>,
    counts: Boolean,
    modifier: Modifier = Modifier,
    line: Boolean = false,
    valueLabel: (Long) -> String
) {
    if (points.isEmpty()) return
    val colors = Echo.current
    val grouped = remember(points) {
        val step = (points.size + 119) / 120
        points.chunked(step).map { chunk ->
            val label = if (chunk.size == 1) chunk.first().label else "${chunk.first().label} – ${chunk.last().label}"
            Point(label, chunk.sumOf { it.ms }, chunk.sumOf { it.count })
        }
    }
    fun value(point: Point) = if (counts) point.count else point.ms
    val max = grouped.maxOf(::value).coerceAtLeast(1L).toFloat()
    var selected by remember(grouped, counts) { mutableStateOf<Int?>(null) }
    val motion = Motion.current
    val phase = remember(grouped, counts, motion) { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(phase) { if (motion) phase.animateTo(1f, tween(430)) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val focus = selected?.let(grouped::get)
        Txt(focus?.let { it.label + " · " + valueLabel(value(it)) } ?: valueLabel(grouped.maxOf(::value)),
            12, muted = true)
        Canvas(Modifier.fillMaxWidth().height(if (line) 125.dp else 145.dp)
            .chartPointer(grouped.size) { selected = it }) {
            val yStep = size.height / 3
            repeat(4) { i ->
                val y = yStep * i
                drawLine(colors.line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
            val step = size.width / grouped.size
            val positions = grouped.mapIndexed { i, point ->
                Offset(step * (i + .5f), size.height * (1f - value(point) / max * .91f * phase.value))
            }
            if (line && positions.size > 1) {
                val area = Path().apply {
                    moveTo(positions.first().x, size.height)
                    positions.forEach { lineTo(it.x, it.y) }
                    lineTo(positions.last().x, size.height)
                    close()
                }
                drawPath(area, colors.accent.copy(alpha = .11f))
                positions.zipWithNext().forEach { (a, b) ->
                    drawLine(colors.accent, a, b, strokeWidth = 2.5.dp.toPx())
                }
                selected?.let { drawCircle(colors.accent, 4.dp.toPx(), positions[it]) }
            } else {
                positions.forEachIndexed { index, p ->
                    val width = (step * .7f).coerceAtMost(34.dp.toPx())
                    drawRoundRect(if (selected == index) colors.chart else colors.accent.copy(alpha = .76f),
                        Offset(p.x - width / 2, p.y), Size(width, size.height - p.y), CornerRadius(3.dp.toPx()))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Txt(grouped.first().label, 11, muted = true)
            if (grouped.size > 1) Txt(grouped.last().label, 11, muted = true)
        }
    }
}

@Composable
internal fun Heatmap(values: List<Long>, modifier: Modifier = Modifier) {
    val colors = Echo.current
    val max = values.maxOrNull()?.coerceAtLeast(1) ?: 1L
    var index by remember(values) { mutableStateOf<Int?>(null) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(100.dp).heatPointer { index = it }) {
            val width = size.width / 24
            val height = size.height / 7
            values.forEachIndexed { cell, amount ->
                val strength = if (amount == 0L) 0f else (.18 + .82 * kotlin.math.sqrt(amount.toDouble() / max)).toFloat()
                drawRoundRect(if (strength == 0f) colors.secondary else colors.accent.copy(alpha = strength),
                    Offset(cell % 24 * width, cell / 24 * height), Size(width * .86f, height * .83f),
                    CornerRadius(2.dp.toPx()))
            }
        }
        Txt(index?.let { cell ->
            val day = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[cell / 24]
            "$day ${cell % 24}:00 · ${values[cell] / 60_000} min"
        } ?: "Monday to Sunday · 00:00–23:00", 12, muted = true)
    }
}
