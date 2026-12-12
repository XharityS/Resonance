package echostats
import echostats.resources.*
import org.jetbrains.compose.resources.stringResource

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp


@Composable
internal fun SeriesChart(
    points: List<Point>,
    counts: Boolean,
    modifier: Modifier = Modifier,
    line: Boolean = false,
    valueLabel: (Long) -> String
) {
    if (points.isEmpty()) {
        Txt("No observations in this selection.", muted = true)
        return
    }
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
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val focus = selected?.let(grouped::get)
        Txt(focus?.let { it.label + " · " + valueLabel(value(it)) } ?: stringResource(Res.string.chart_peak, valueLabel(grouped.maxOf(::value))),
            12, muted = true)
        Row(Modifier.fillMaxWidth().height(if (line) 125.dp else 145.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val upper = grouped.maxOf(::value)
            Column(Modifier.widthIn(max = 90.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Txt(valueLabel(upper), 12, muted = true, numeric = true)
                if (upper > 1) Txt(valueLabel(upper / 2), 12, muted = true, numeric = true)
                Txt("0", 12, muted = true, numeric = true)
            }
            Canvas(Modifier.weight(1f).fillMaxHeight()
                .chartPointer(grouped.size) { selected = it }) {
                val yStep = size.height / 2
                repeat(3) { i ->
                    val y = yStep * i
                    drawLine(colors.line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
                val step = size.width / grouped.size
                val positions = grouped.mapIndexed { i, point ->
                    Offset(step * (i + .5f), size.height * (1f - value(point) / max))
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
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Txt(grouped.first().label, 12, muted = true)
            if (grouped.size > 1) Txt(grouped.last().label, 12, muted = true)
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.height(step * rows - gap), verticalArrangement = Arrangement.SpaceBetween) {
                Txt("Mon", 12, muted = true)
                Txt("Thu", 12, muted = true)
                Txt("Sun", 12, muted = true)
            }
            Column(Modifier.draggable(drag, Orientation.Horizontal, enabled = scroll.maxValue > 0)
                .horizontalScroll(scroll), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Canvas(Modifier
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
                Row(Modifier.width(step * columns - gap)) {
                    listOf("00", "06", "12", "18").forEach { Txt(it, 12, Modifier.weight(1f), muted = true) }
                }
            }
        }
        Txt(index?.takeIf { it in values.indices }?.let { cell ->
            val day = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[cell / columns]
            "$day ${cell % columns}:00 · ${values[cell] / 60_000} min"
        } ?: "Listening time by day and hour", 12, muted = true)
    }
}

@Composable
internal fun Meter(fraction: Float, modifier: Modifier = Modifier.fillMaxWidth()) {
    val colors = Echo.current
    Canvas(modifier.height(4.dp)) {
        drawRoundRect(colors.line, cornerRadius = CornerRadius(size.height / 2))
        drawRoundRect(colors.accent, size = Size(size.width * fraction.coerceIn(0f, 1f), size.height),
            cornerRadius = CornerRadius(size.height / 2))
    }
}
