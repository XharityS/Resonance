package echostats

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import echostats.resources.*
import kotlinx.datetime.*
import org.jetbrains.compose.resources.stringResource
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun CalendarScreen(state: AppState, controller: AppController, wide: Boolean) {
    key(state.query(), state.preferences.zone, state.revision) {
        when (val result = loadData { controller.calendar(state) }) {
            Load.Loading -> Loading()
            is Load.Failed -> Failure(result.message)
            is Load.Data -> if (result.value.isEmpty()) Empty() else CalendarBody(result.value, state, controller, wide)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CalendarBody(days: Map<LocalDate, DailyRecord>, state: AppState, controller: AppController, wide: Boolean) {
    val first = remember(days) { days.keys.first() }
    val last = remember(days) { days.keys.last() }
    val date = state.route.day?.coerceIn(first, last) ?: last
    val year = date.year
    val start = LocalDate(year, 1, 1)
    val weeks = remember(year) { calendarWeeks(start, LocalDate(year + 1, 1, 1)) }
    val metrics = listOf(Res.string.total_time, Res.string.chart_playback_events, Res.string.qualified,
        Res.string.artists, Res.string.tracks).map { stringResource(it) }
    var metric by remember { mutableStateOf(0) }
    val peak = remember(year, metric, days) { weeks.flatten().filterNotNull().mapNotNull { days[it]?.metric(metric) }.maxOrNull() }
    val colors = Echo.current
    val blank = stringResource(Res.string.blank_day)
    val outside = stringResource(Res.string.unknown_day)
    val unknown = stringResource(Res.string.missing_metric)
    var hover by remember(year) { mutableStateOf<LocalDate?>(null) }
    fun display(n: Long) = if (metric == 0) duration(n) else number(n)
    fun label(day: LocalDate): String {
        val record = days[day]
        return when {
            day !in first..last -> outside
            record == null -> blank
            else -> record.metric(metric)?.let(::display) ?: unknown
        }
    }
    fun pick(day: LocalDate) = controller.calendarDay(day.coerceIn(first, last))
    val locale = Locale.getDefault()
    val weekdays = remember(locale) { java.time.DayOfWeek.values().map { it.getDisplayName(TextStyle.SHORT, locale) } }
    val months = remember(locale) { java.time.Month.values().map { it.getDisplayName(TextStyle.SHORT_STANDALONE, locale) } }
    val record = days[date]
    val range = DateRange(date, date)
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CalendarArrow("‹", stringResource(Res.string.prior_year), enabled = year > first.year) { pick(date.minus(1, DateTimeUnit.YEAR)) }
                    EchoMenu(year.toString(), (last.year downTo first.year).toList(), Int::toString) {
                        pick(date.plus(it - year, DateTimeUnit.YEAR))
                    }
                    CalendarArrow("›", stringResource(Res.string.following_year), enabled = year < last.year) { pick(date.plus(1, DateTimeUnit.YEAR)) }
                    EchoMenu(metrics[metric], metrics.indices.toList(), { metrics[it] }) { metric = it }
                    EchoButton(stringResource(Res.string.latest_day)) { pick(last) }
                }
                Txt(stringResource(Res.string.date_coverage, first.toString(), last.toString()), 12, muted = true)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val annual = maxWidth >= 810.dp
                    val cell = if (annual) (maxWidth - 40.dp) / weeks.size else maxWidth / 7
                    val tile: @Composable (LocalDate?) -> Unit = { day ->
                        val size = Modifier.width(cell).height(if (annual) cell.coerceAtMost(24.dp) else 44.dp).padding(1.dp)
                        if (day == null) Spacer(size) else {
                            val value = days[day]?.metric(metric)
                            val fraction = if (peak != null && peak > 0 && value != null) value.toFloat() / peak else 0f
                            val shape = RoundedCornerShape(if (annual) 3.dp else 9.dp)
                            val fill = when {
                                day !in first..last -> lerp(colors.surface, colors.line, .24f)
                                value == null -> colors.secondary
                                else -> lerp(colors.secondary, colors.accent, .15f + .85f * fraction)
                            }
                            Box(size.clip(shape).background(fill)
                                .then(if (day == date || day == hover) Modifier.border(2.dp, colors.text, shape) else Modifier)
                                .semantics { contentDescription = "$day · ${metrics[metric]} · ${label(day)}" }
                                .pointerInput(day) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            if (event.type == PointerEventType.Enter) hover = day
                                            if (event.type == PointerEventType.Exit && hover == day) hover = null
                                        }
                                    }
                                }
                                .clickable(enabled = day in first..last) { pick(day) }, contentAlignment = Alignment.Center) {
                                if (!annual) Txt(day.day.toString(), 13, color = when {
                                    day !in first..last -> colors.muted
                                    fraction > .55f -> colors.onAccent
                                    else -> colors.text
                                })
                            }
                        }
                    }
                    Column {
                        if (annual) {
                            Row(Modifier.padding(start = 40.dp)) {
                                months.forEachIndexed { index, name ->
                                    val count = weeks.count { week -> week.filterNotNull().first().month.ordinal == index }
                                    Txt(name, 12, Modifier.width(cell * count), muted = true)
                                }
                            }
                            weekdays.forEachIndexed { row, name ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Txt(name, 11, Modifier.width(40.dp), muted = true)
                                    weeks.forEach { tile(it[row]) }
                                }
                            }
                        } else {
                            val month = LocalDate(year, date.month, 1)
                            val end = month.plus(1, DateTimeUnit.MONTH)
                            Row {
                                CalendarArrow("‹", stringResource(Res.string.prior_month), enabled = month > first) { pick(month.minus(1, DateTimeUnit.DAY)) }
                                EchoMenu(months[date.month.ordinal], months.indices.toList(), { months[it] }) {
                                    pick(LocalDate(year, it + 1, 1))
                                }
                                CalendarArrow("›", stringResource(Res.string.following_month), enabled = end <= last) { pick(end) }
                            }
                            Row { weekdays.forEach { Box(Modifier.width(cell), contentAlignment = Alignment.Center) { Txt(it, 12) } } }
                            calendarWeeks(month, end).forEach { week -> Row { week.forEach { tile(it) } } }
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Txt("0", 12)
                    repeat(5) { Box(Modifier.size(13.dp).background(lerp(colors.secondary, colors.accent, .15f + .85f * it / 4), RoundedCornerShape(3.dp))) }
                    Txt(peak?.let(::display) ?: unknown, 12)
                }
                val inspected = hover ?: date
                Txt("$inspected · ${label(inspected)}", 15)
            }
        }
        item {
            Card(Modifier.fillMaxWidth(), hero = true) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CalendarArrow("‹", stringResource(Res.string.prior_day), enabled = date > first) { pick(date.minus(1, DateTimeUnit.DAY)) }
                    Txt(date.toString(), 16, Modifier.padding(vertical = 12.dp))
                    CalendarArrow("›", stringResource(Res.string.following_day), enabled = date < last) { pick(date.plus(1, DateTimeUnit.DAY)) }
                    EchoButton(stringResource(Res.string.apply_day)) { controller.custom(range); controller.navigate(Screen.Overview) }
                    for (screen in listOf(Screen.Sessions, Screen.History)) {
                        EchoButton(screenLabel(screen)) { controller.custom(range); controller.navigate(screen) }
                    }
                }
                if (record != null) Txt("${stamp(record.first, state.preferences)} – ${stamp(record.last, state.preferences)}", 13)
                else Txt(blank)
            }
        }
        if (record != null) item {
            key(date) {
                val filters = state.query(range)
                when (val day = loadData(state.preferences.gapMinutes) {
                    controller.dashboard(filters, null, state.preferences, state.today, state.revision)
                }) {
                    Load.Loading -> Loading()
                    is Load.Failed -> Failure(day.message)
                    is Load.Data -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val s = day.value.current
                        Bento(wide, first = { ListeningStage(day.value, it, 1f, daily = true) }, second = {
                            Card(it) {
                                Txt(stringResource(Res.string.day_hour), 17)
                                SeriesChart(s.hours, false, valueLabel = ::duration)
                            }
                        })
                        for ((dimension, title) in listOf(Dimension.Artist to Res.string.artists,
                            Dimension.Track to Res.string.tracks, Dimension.Album to Res.string.albums)) {
                            if (s.ranks(dimension).isNotEmpty()) TopRanks(stringResource(title), s, dimension, controller, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarArrow(symbol: String, description: String, enabled: Boolean, click: () -> Unit) {
    EchoButton(symbol, Modifier.semantics { contentDescription = description }, enabled = enabled, onClick = click)
}
