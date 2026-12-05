package echostats

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import echostats.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.painterResource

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
internal fun LucideIcon(
    icon: DrawableResource,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    color: Color = Echo.current.muted
) {
    Image(painterResource(icon), contentDescription = null, modifier.size(size), colorFilter = ColorFilter.tint(color))
}

@Composable
internal fun EchoEntrance(transitionKey: Any, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val animate = Motion.current
    val progress = remember(transitionKey, animate) { Animatable(if (animate) 0f else 1f) }
    val distance = with(LocalDensity.current) { 12.dp.toPx() }
    LaunchedEffect(progress) {
        if (animate) progress.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
    }
    Box(modifier.graphicsLayer {
        alpha = .35f + .65f * progress.value
        translationY = distance * (1f - progress.value)
    }, content = content)
}

@Composable
internal fun EchoButton(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    selected: Boolean = false,
    enabled: Boolean = true,
    icon: DrawableResource? = null,
    trailingIcon: DrawableResource? = null,
    iconOnly: Boolean = false,
    onClick: () -> Unit
) {
    val colors = Echo.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val motion = Motion.current
    val background by animateColorAsState(
        when {
            !enabled -> colors.secondary
            primary -> if (hovered) colors.accent.copy(alpha = .85f) else colors.accent
            selected -> colors.accentSurface
            hovered || pressed -> colors.line
            else -> colors.secondary
        },
        animationSpec = if (motion) tween(150) else snap(),
        label = "button surface"
    )
    val scale by animateFloatAsState(
        if (pressed && enabled && motion) .95f else 1f,
        animationSpec = if (motion) tween(150) else snap(),
        label = "button press"
    )
    val foreground = when {
        !enabled -> colors.muted
        primary -> colors.onAccent
        selected -> colors.accent
        else -> colors.text
    }
    val shape = RoundedCornerShape(13.dp)
    Row(modifier.heightIn(min = 40.dp).graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(shape).background(background)
        .then(if (focused) Modifier.border(2.dp, if (primary) foreground else colors.accent, shape) else Modifier)
        .then(if (iconOnly) Modifier.semantics { contentDescription = label } else Modifier)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 13.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)) {
        if (icon != null) LucideIcon(icon, size = 16.dp, color = foreground)
        if (!iconOnly) Txt(label, 13, weight = FontWeight.SemiBold, lines = 1, color = foreground)
        if (trailingIcon != null) LucideIcon(trailingIcon, size = 15.dp, color = foreground)
    }
}

@Composable
internal fun EchoField(
    value: String, hint: String, modifier: Modifier = Modifier, icon: DrawableResource? = null,
    onChange: (String) -> Unit
) {
    val colors = Echo.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    BasicTextField(
        value, onChange, modifier.heightIn(min = 42.dp),
        textStyle = TextStyle(color = colors.text, fontSize = 14.sp, fontFamily = EchoFont.current),
        singleLine = true, cursorBrush = SolidColor(colors.accent), interactionSource = interaction,
        decorationBox = { input ->
            val shape = RoundedCornerShape(12.dp)
            Row(Modifier.fillMaxWidth().clip(shape).background(colors.secondary)
                .border(1.dp, if (focused) colors.accent else colors.line, shape).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) LucideIcon(icon, size = 16.dp)
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Txt(hint, muted = true, lines = 1)
                    input()
                }
            }
        }
    )
}

@Composable
internal fun <T> EchoMenu(
    label: String, items: List<T>, describe: (T) -> String, icon: DrawableResource? = null,
    onPick: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        EchoButton(label, selected = open, icon = icon,
            trailingIcon = if (open) Res.drawable.lucide_chevron_up else Res.drawable.lucide_chevron_down) { open = true }
        val offset = with(LocalDensity.current) { 44.dp.roundToPx() }
        if (open) Popup(
            alignment = Alignment.TopStart,
            offset = androidx.compose.ui.unit.IntOffset(0, offset),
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
    Box(modifier.size(42.dp).clip(RoundedCornerShape(percent = 30)).background(colors.logo),
        contentAlignment = Alignment.Center) {
        LucideIcon(Res.drawable.lucide_audio_lines, Modifier.fillMaxSize(.62f), color = colors.accent)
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
                drawPath(area, Brush.verticalGradient(
                    0f to colors.accent.copy(alpha = .24f),
                    1f to colors.accent.copy(alpha = .03f)
                ))
                val trace = Path().apply {
                    moveTo(positions.first().x, positions.first().y)
                    positions.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(trace, colors.accent, style = Stroke(
                    width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round
                ))
                selected?.let {
                    val point = positions[it]
                    drawLine(colors.accent.copy(alpha = .3f), Offset(point.x, 0f), Offset(point.x, size.height))
                    drawCircle(colors.accent, 6.dp.toPx(), point)
                    drawCircle(colors.surface, 2.5.dp.toPx(), point)
                }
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
    val columns = 24
    val rows = 7
    val cellSize = 12.dp
    val gap = 3.dp
    val step = cellSize + gap
    val max = values.maxOrNull()?.coerceAtLeast(1) ?: 1L
    var index by remember(values) { mutableStateOf<Int?>(null) }
    val scroll = rememberScrollState()
    val drag = rememberDraggableState { scroll.dispatchRawDelta(-it) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(
            Modifier.draggable(drag, Orientation.Horizontal, enabled = scroll.maxValue > 0)
                .horizontalScroll(scroll)
                .size(step * columns - gap, step * rows - gap)
                .heatPointer(cellSize, step, columns, rows) { index = it }
        ) {
            val side = cellSize.toPx()
            val pitch = step.toPx()
            values.forEachIndexed { cell, amount ->
                val strength = if (amount == 0L) 0f else (.18 + .82 * kotlin.math.sqrt(amount.toDouble() / max)).toFloat()
                drawRoundRect(if (strength == 0f) colors.secondary else colors.accent.copy(alpha = strength),
                    Offset(cell % columns * pitch, cell / columns * pitch), Size(side, side),
                    CornerRadius(2.dp.toPx()))
            }
        }
        Txt(index?.let { cell ->
            val day = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[cell / columns]
            "$day ${cell % columns}:00 · ${values[cell] / 60_000} min"
        } ?: "Monday to Sunday · 00:00–23:00", 12, muted = true)
    }
}
