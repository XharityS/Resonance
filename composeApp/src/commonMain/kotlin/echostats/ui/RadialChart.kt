package echostats
import echostats.resources.*
import org.jetbrains.compose.resources.stringResource

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.*

/** Buckets run clockwise from twelve o'clock. Each spoke measures time on the same linear scale. */
@Composable
internal fun HourDial(hours: List<Point>, modifier: Modifier) {
    val peak = remember(hours) { hours.indices.maxByOrNull { hours[it].ms } } ?: return
    var inspected by remember(hours) { mutableStateOf<Int?>(null) }
    val max = hours[peak].ms
    val current = hours[inspected ?: peak]
    val colors = Echo.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f).pointerInput(hours) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    val point = event.changes.firstOrNull()?.position ?: continue
                    val dx = point.x - size.width / 2f
                    val dy = point.y - size.height / 2f
                    val angle = atan2(dx, -dy).toDouble()
                    inspected = if (event.type == PointerEventType.Exit || hypot(dx, dy) < minOf(size.width, size.height) * .19f) null
                        else (angle * hours.size / (2 * PI)).roundToInt().mod(hours.size)
                }
            }
        }) {
            val radius = size.minDimension / 2 - 3.dp.toPx()
            hours.forEachIndexed { index, bucket ->
                val angle = index * 2 * PI / hours.size
                val direction = Offset(sin(angle).toFloat(), -cos(angle).toFloat())
                val start = center + direction * (radius * .43f)
                val trackEnd = center + direction * radius
                val length = (bucket.ms.toDouble() / max.coerceAtLeast(1)).toFloat()
                drawLine(colors.onStage.copy(alpha = .14f), start, trackEnd, 4.dp.toPx(), StrokeCap.Round)
                if (bucket.ms > 0) drawLine(if (index == (inspected ?: peak)) colors.onStage else colors.signal,
                    start, start + (trackEnd - start) * length, 4.dp.toPx(), StrokeCap.Round)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Txt(stringResource(if (inspected == null) Res.string.peak_hour else Res.string.single_hour), 12, color = colors.onStage)
            Txt(if (max == 0L && inspected == null) "—" else current.label, 21, numeric = true,
                weight = FontWeight.Medium, color = colors.signal)
            Txt(stringResource(Res.string.short_minutes, (current.ms / 60_000).toString()), 12, color = colors.onStage)
        }
    }
}
