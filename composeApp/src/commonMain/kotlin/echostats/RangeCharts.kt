package echostats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

internal data class Span(val start: Float, val end: Float)
internal fun dateSpan(first: LocalDate, last: LocalDate, from: LocalDate, to: LocalDate): Span {
    val days = first.daysUntil(last) + 1f
    return Span(first.daysUntil(from) / days, (first.daysUntil(to) + 1) / days)
}

// Supporting labels and values are supplied by the containing row.
@Composable
internal fun RangeBar(span: Span, center: Boolean = false) {
    val colors = Echo.current
    Canvas(Modifier.fillMaxWidth().height(9.dp)) {
        drawRect(colors.secondary)
        drawRect(colors.accent, Offset(span.start * size.width, 0f),
            Size((span.end - span.start) * size.width, size.height))
        if (center) drawLine(colors.text, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 1.dp.toPx())
    }
}

internal fun diverging(value: Double, max: Double): Span {
    val x = if (max > 0) .5f + .5f * (value / max).toFloat() else .5f
    return Span(minOf(.5f, x), maxOf(.5f, x))
}
