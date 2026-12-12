package echostats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import echostats.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Evolution(periods: List<ListeningPeriod>, selected: Int, open: (Entity) -> Unit, select: (Int) -> Unit) {
    val start = selected / 8 * 8
    val page = remember(periods, start) { periods.subList(start, minOf(start + 8, periods.size)) }
    val spans = remember(page) { page.map { dateSpan(page.first().first, page.last().last, it.first, it.last) } }
    val leaders = remember(page) {
        val dominant = page.map { it.artists.first().id }.toSet()
        page.flatMap { it.artists }.groupBy { it.id }.values.sortedByDescending { group -> group.sumOf { it.plays } }
            .sortedByDescending { it.first().id in dominant }.take(3).map { it.first() }
    }
    val colors = Echo.current
    val swatches = listOf(Color(0xff368b70), Color(0xff609ccd), Color(0xffd69a58),
        Color(0xffa680c4), Color(0xffc46073), Color(0xff8c9940), Color(0xff48abaf))
    val slots = remember(leaders) { artistSlots(leaders.map { it.id }, swatches.size) }
    val palette = leaders.map { swatches[slots.getValue(it.id)] } + colors.line
    val peak = page.maxOf { it.plays.toDouble() / it.days }
    val label = stringResource(Res.string.mix)
    Txt(label, 14)
    Canvas(Modifier.fillMaxWidth().height(166.dp).semantics { contentDescription = label }
        .pointerInput(spans, start) {
            detectTapGestures { point ->
                val x = point.x / size.width
                val index = spans.indexOfFirst { x >= it.start && x < it.end }
                if (index >= 0) select(start + index)
            }
        }) {
        page.forEachIndexed { index, p ->
            val span = spans[index]
            val x = span.start * size.width
            val width = (span.end - span.start) * size.width
            val w = width - minOf(width * .1f, 3.dp.toPx())
            var bottom = 100.dp.toPx()
            drawRect(palette.last(), Offset(x, 0f), Size(w, bottom))
            leaders.forEachIndexed { i, leader ->
                val count = p.artists.find { it.id == leader.id }?.plays ?: 0L
                val height = 100.dp.toPx() * (count.toFloat() / p.plays)
                bottom -= height
                drawRect(palette[i], Offset(x, bottom), Size(w, height))
            }
            val intensity = 24.dp.toPx() * (p.plays / peak / p.days).toFloat()
            drawRect(colors.muted, Offset(x, 145.dp.toPx() - intensity), Size(w, intensity))
            p.shift?.let {
                drawCircle(colors.text, (2 + 5 * it.toFloat()).dp.toPx(), Offset(x, 110.dp.toPx()))
            }
            if (start + index == selected) drawRect(colors.text, Offset(x, 153.dp.toPx()), Size(w, 4.dp.toPx()))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Txt(page.first().first.toString(), 12)
        Txt(page.last().last.toString(), 12)
    }
    val p = periods[selected]
    var rest = p.plays
    for (i in 0..leaders.size) {
        val artist = leaders.getOrNull(i)
        val count = if (artist == null) rest else p.artists.find { it.id == artist.id }?.plays ?: 0L
        rest -= count
        Row(Modifier.fillMaxWidth().then(if (artist == null) Modifier else Modifier.clickable {
            open(Entity(Dimension.Artist, artist.id, artist.name))
        }.heightIn(min = 40.dp)), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Txt("■  ", color = if (artist == null) colors.line else palette[i])
            Txt(artist?.name ?: stringResource(Res.string.remaining), 13, Modifier.weight(1f), lines = 1)
            Txt(if (count == 0L) "—" else percent(count.toDouble() / p.plays), 13)
        }
    }
    Txt(stringResource(Res.string.read_mix), 12, muted = true)
    val labels = listOf(Res.string.earliest, Res.string.earlier, Res.string.later, Res.string.latest)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("⇤" to 0, "‹" to selected - 1, "›" to selected + 1, "⇥" to periods.lastIndex).forEachIndexed { index, (text, target) ->
            val desc = stringResource(labels[index])
            EchoButton(text, Modifier.semantics { contentDescription = desc }, enabled = target in periods.indices && target != selected) { select(target) }
        }
    }
}
