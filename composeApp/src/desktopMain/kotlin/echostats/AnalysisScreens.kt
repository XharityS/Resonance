package echostats

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import echostats.resources.*
import java.text.NumberFormat
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import org.jetbrains.compose.resources.stringResource

internal fun number(n: Long) = NumberFormat.getIntegerInstance().format(n)
internal fun duration(ms: Long): String {
    val h = ms / 3_600_000
    val m = ms / 60_000 % 60
    return when {
        h > 0 -> "${number(h)} h $m min"
        m > 0 -> "$m min"
        ms >= 1000 -> "${ms / 1000} s"
        else -> "$ms ms"
    }
}
internal fun percent(value: Double?): String = value?.let { NumberFormat.getPercentInstance().format(it) } ?: "—"

@Composable
internal fun AnalysisScreen(state: AppState, controller: AppController, wide: Boolean) {
    val route = state.route
    val prefs = state.preferences
    val now = state.today
    val query = state.query()
    val previous = state.dateRange.previous()?.let { state.query(it) }?.takeIf {
        route.screen == Screen.Overview || route.entity != null
    }
    val interest = route.screen == Screen.Patterns
    when (val loaded = loadData(query, previous, prefs.zone, prefs.gapMinutes, now, state.revision, interest) {
        controller.dashboard(query, previous, prefs, now, interest)
    }) {
        Load.Loading -> Loading()
        is Load.Failed -> Failure(loaded.message)
        is Load.Data -> {
            val dashboard = loaded.value
            val summary = dashboard.current
            if (summary.count == 0L) {
                Empty()
                return
            }
            key(route) {
                val entity = route.entity
                if (entity != null) {
                    EntityScreen(entity, dashboard, state, controller, wide)
                } else {
                    when (route.screen) {
                        Screen.Artists -> Catalog(Dimension.Artist, summary, prefs, controller)
                        Screen.Tracks -> Catalog(Dimension.Track, summary, prefs, controller)
                        Screen.Albums -> Catalog(Dimension.Album, summary, prefs, controller)
                        Screen.Wrapped -> WrappedScreen(summary, prefs)
                        else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(bottom = 26.dp)) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    when (route.screen) {
                                        Screen.Overview -> Overview(dashboard, wide, controller)
                                        Screen.Activity -> Activity(summary, wide)
                                        Screen.Patterns -> Patterns(summary, wide, controller)
                                        Screen.Discovery -> Discoveries(summary, prefs, controller)
                                        Screen.Sessions -> Sessions(summary, state, controller)
                                        Screen.Devices -> Devices(summary, controller)
                                        else -> Unit
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Overview(data: Dashboard, wide: Boolean, controller: AppController) {
    val s = data.current
    val prior = data.previous?.takeIf { it.count > 0 }
    Bento(wide, leftWeight = 1.7f, first = { modifier ->
        Card(modifier, hero = true) {
            Txt(stringResource(Res.string.total_time), 15, weight = FontWeight.Medium)
            Txt(duration(s.ms), if (wide) 51 else 38, numeric = true, weight = FontWeight.SemiBold)
            delta(s.ms, prior?.ms)?.let { Txt(it, 12, muted = true) }
            SeriesChart(s.timeline, counts = false, line = true, valueLabel = ::duration)
        }
    }, second = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat(stringResource(Res.string.playback_events), number(s.count), Modifier.weight(1f), delta(s.count, prior?.count))
                Stat(stringResource(Res.string.qualified), number(s.qualified), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat(stringResource(Res.string.artists), number(s.ranks(Dimension.Artist).size.toLong()), Modifier.weight(1f))
                Stat(stringResource(Res.string.tracks), number(s.ranks(Dimension.Track).size.toLong()), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat(stringResource(Res.string.albums), number(s.ranks(Dimension.Album).size.toLong()), Modifier.weight(1f))
                Stat("Current streak", "${s.currentStreak} days", Modifier.weight(1f))
            }
        }
    })
    Bento(wide, first = { modifier ->
        Card(modifier) {
            Txt("Listening heatmap", 20, weight = FontWeight.SemiBold)
            Heatmap(s.heat)
            val peak = s.timeline.maxByOrNull { it.ms }
            if (peak != null) Txt("Most active day · ${peak.label} · ${duration(peak.ms)}", 12, muted = true)
        }
    }, second = { modifier ->
        TopRanks("Top artists", s, Dimension.Artist, controller, modifier)
    })
    Bento(wide, first = { modifier -> TopRanks("Top tracks", s, Dimension.Track, controller, modifier) },
        second = { modifier -> TopRanks("Top albums", s, Dimension.Album, controller, modifier) })
    Bento(wide, first = { modifier ->
        Card(modifier) {
            Txt("Listening habits", 20, weight = FontWeight.SemiBold)
            Txt("Average per active day · ${duration(s.ms / s.timeline.size.coerceAtLeast(1))}")
            Txt("Average session span · ${s.averageSession?.let(::duration) ?: "—"}")
            Txt("Skip rate · ${percent(s.skipRate)}")
            Txt("Longest streak · ${s.streak} days")
            EchoButton("Listening patterns") { controller.navigate(Screen.Patterns) }
        }
    }, second = { modifier ->
        Card(modifier) {
            Txt("First recorded listens", 20, weight = FontWeight.SemiBold)
            val first = s.discoveries.filter { it.dimension == Dimension.Artist }.sortedByDescending { it.first }
            Txt("${number(first.size.toLong())} artists first heard in this selection", muted = true)
            first.take(3).forEach { Txt(it.name) }
            EchoButton("Discovery") { controller.navigate(Screen.Discovery) }
        }
    })
}

private fun delta(now: Long, prior: Long?): String? = prior?.takeIf { it > 0 }?.let {
    val change = (now - it).toDouble() / it
    (if (change > 0) "+" else "") + percent(change) + " vs prior period"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Bento(
    wide: Boolean,
    leftWeight: Float = 1f,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit
) {
    FlowRow(
        Modifier.fillMaxWidth(), maxItemsInEachRow = if (wide) 2 else 1,
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        first(if (wide) Modifier.weight(leftWeight) else Modifier.fillMaxWidth())
        second(if (wide) Modifier.weight(1f) else Modifier.fillMaxWidth())
    }
}

@Composable
private fun TopRanks(title: String, data: Summary, dimension: Dimension, controller: AppController, modifier: Modifier) {
    Card(modifier) {
        Txt(title, 20, weight = FontWeight.SemiBold)
        val rows = data.ranks(dimension).take(4)
        if (rows.isEmpty()) Txt("No names available for this selection.", muted = true)
        rows.forEach { rank -> RankRow(rank, dimension, controller) }
    }
}

@Composable
private fun RankRow(rank: Rank, dimension: Dimension, controller: AppController, meta: String? = null) {
    val colors = Echo.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
        controller.details(Entity(dimension, rank.key, rank.name))
    }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(35.dp).clip(RoundedCornerShape(11.dp)).background(colors.accentSurface),
            contentAlignment = Alignment.Center) {
            Txt(rank.name.take(1).uppercase(), 15, weight = FontWeight.SemiBold, color = colors.accent)
        }
        Column(Modifier.weight(1f)) {
            Txt(rank.name, 14, weight = FontWeight.SemiBold, lines = 1)
            (meta ?: rank.subtitle)?.let { Txt(it, 12, muted = true, lines = 1) }
        }
        Column(horizontalAlignment = Alignment.End) {
            Txt(duration(rank.ms), 13, weight = FontWeight.SemiBold, numeric = true)
            Txt("${number(rank.count)} events", 11, muted = true)
        }
    }
}

private enum class Sort(val label: String) {
    Time("Listening time"), Events("Playback count"), Unique("Unique tracks"),
    First("First listened"), Last("Last listened"), Frequency("Active days"), Name("Name")
}

@Composable
private fun Catalog(dimension: Dimension, summary: Summary, prefs: Preferences, controller: AppController) {
    var search by remember { mutableStateOf("") }
    var applied by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(Sort.Time) }
    LaunchedEffect(search) { delay(180); applied = search.trim() }
    val rows = remember(summary, dimension, applied, sort) {
        val matches = summary.ranks(dimension).filter {
            it.name.contains(applied, ignoreCase = true) || it.subtitle?.contains(applied, ignoreCase = true) == true
        }
        when (sort) {
            Sort.Time -> matches
            Sort.Events -> matches.sortedByDescending { it.count }
            Sort.Unique -> matches.sortedByDescending { it.tracks }
            Sort.First -> matches.sortedBy { it.first }
            Sort.Last -> matches.sortedByDescending { it.last }
            Sort.Frequency -> matches.sortedByDescending { it.activeDays }
            Sort.Name -> matches.sortedBy { it.name.lowercase() }
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EchoField(search, stringResource(Res.string.search), Modifier.weight(1f), icon = Res.drawable.lucide_search) { search = it }
            EchoMenu(sort.label, Sort.entries.filter { dimension != Dimension.Track || it != Sort.Unique }, Sort::label) { sort = it }
        }
        Txt("${number(rows.size.toLong())} results", 12, muted = true)
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (prefs.compact) 3.dp else 6.dp),
            contentPadding = PaddingValues(bottom = 25.dp)) {
            items(rows, key = { it.key }) { rank ->
                Box(Modifier.clip(RoundedCornerShape(13.dp)).background(Echo.current.surface).padding(horizontal = 11.dp)) {
                    val metadata = listOfNotNull(rank.subtitle, when (sort) {
                        Sort.First -> stamp(rank.first, prefs)
                        Sort.Last -> stamp(rank.last, prefs)
                        Sort.Unique -> "${rank.tracks} tracks"
                        Sort.Frequency -> "${rank.activeDays} active days"
                        else -> null
                    }).joinToString(" · ").ifBlank { null }
                    RankRow(rank, dimension, controller, metadata)
                }
            }
        }
    }
}

@Composable
private fun EntityScreen(entity: Entity, data: Dashboard, state: AppState, controller: AppController, wide: Boolean) {
    val s = data.current
    val prefs = state.preferences
    val history = loadData(state.query(), state.revision) { controller.history(state.query(), false, 0) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(13.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Bento(wide, first = { modifier ->
                Card(modifier, hero = true) {
                    Txt(stringResource(Res.string.total_time), muted = true)
                    Txt(duration(s.ms), 40, weight = FontWeight.SemiBold)
                    delta(s.ms, data.previous?.ms)?.let { Txt(it, 12, muted = true) }
                    Txt("${number(s.count)} events · ${s.ranks(Dimension.Track).size} tracks · ${s.ranks(Dimension.Album).size} albums")
                    s.ranks(entity.dimension).firstOrNull()?.let { rank ->
                        Txt("First in selection · ${stamp(rank.first, prefs)}", 12, muted = true)
                        Txt("Most recent · ${stamp(rank.last, prefs)}", 12, muted = true)
                    }
                    EchoButton("Apply to global filters") {
                        controller.filters(state.filters.withEntity(entity.dimension, entity.key))
                        controller.back()
                    }
                }
            }, second = { modifier ->
                Card(modifier) {
                    Txt("Daily playback", 20, weight = FontWeight.SemiBold)
                    SeriesChart(s.timeline, false, valueLabel = ::duration)
                }
            })
        }
        item {
            if (entity.dimension == Dimension.Track || entity.dimension == Dimension.Device) {
                Card(Modifier.fillMaxWidth()) {
                    Txt("Playback behavior", 20, weight = FontWeight.SemiBold)
                    Txt("Skip rate  ${percent(s.skipRate)}    Shuffle  ${percent(s.shuffleRate)}    Offline  ${percent(s.offlineRate)}")
                    if (entity.dimension == Dimension.Track) {
                        s.startReasons.take(5).forEach { Txt("Started · ${it.label} · ${number(it.count)}", 12, muted = true) }
                        s.endReasons.take(5).forEach { Txt("Ended · ${it.label} · ${number(it.count)}", 12, muted = true) }
                    }
                    Heatmap(s.heat)
                }
            } else {
                TopRanks("Top tracks", s, Dimension.Track, controller, Modifier.fillMaxWidth())
            }
        }
        if (entity.dimension == Dimension.Artist) item {
            TopRanks("Top albums", s, Dimension.Album, controller, Modifier.fillMaxWidth())
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Txt("Recent playback", 20, weight = FontWeight.SemiBold)
                val page = (history as? Load.Data)?.value
                page?.events?.take(8)?.forEach { event ->
                    Txt("${stamp(event.timestamp, prefs)} · ${event.title ?: "Unknown"} · ${duration(event.playedMs)}", 13)
                }
                EchoButton("Open filtered history") {
                    controller.filters(state.filters.withEntity(entity.dimension, entity.key))
                    controller.navigate(Screen.History)
                }
            }
        }
    }
}

private enum class Granularity(val label: String) { Day("Days"), Week("Weeks"), Month("Months"), Year("Years") }

private fun rollup(points: List<Point>, grain: Granularity): List<Point> {
    if (grain == Granularity.Day) return points
    return points.groupBy { point ->
        when (grain) {
            Granularity.Week -> LocalDate.parse(point.label).let { it.minus(it.dayOfWeek.ordinal, DateTimeUnit.DAY).toString() }
            Granularity.Month -> point.label.substringBeforeLast("-")
            Granularity.Year -> point.label.substringBefore("-")
            Granularity.Day -> point.label
        }
    }.map { (label, values) -> Point(label, values.sumOf(Point::ms), values.sumOf(Point::count)) }
}

@Composable
private fun Activity(s: Summary, wide: Boolean) {
    var grain by remember { mutableStateOf(Granularity.Day) }
    var counts by remember { mutableStateOf(false) }
    val format: (Long) -> String = if (counts) ::number else ::duration
    Card(Modifier.fillMaxWidth()) {
        Txt("Listening activity", 21, weight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EchoMenu(grain.label, Granularity.entries, Granularity::label) { grain = it }
            EchoButton(if (counts) "Events" else "Listening time") { counts = !counts }
        }
        val points = remember(s.timeline, grain) { rollup(s.timeline, grain) }
        SeriesChart(points, counts, line = true, valueLabel = format)
    }
    Bento(wide, first = { modifier ->
        Card(modifier) {
            Txt("Time of day", 20, weight = FontWeight.SemiBold)
            SeriesChart(s.hours, counts, valueLabel = format)
        }
    }, second = { modifier ->
        Card(modifier) {
            Txt("Day of week", 20, weight = FontWeight.SemiBold)
            SeriesChart(s.weekdays, counts, valueLabel = format)
        }
    })
    Card(Modifier.fillMaxWidth()) {
        Txt("Weekly rhythm", 20, weight = FontWeight.SemiBold)
        Heatmap(s.heat)
    }
}

@Composable
private fun Patterns(s: Summary, wide: Boolean, controller: AppController) {
    Bento(wide, first = { modifier -> Stat("Repeat intensity", percent(s.repeatRate), modifier, "Repeat events among identified tracks") },
        second = { modifier -> Stat("Artist diversity", percent(s.artistDiversity), modifier, "Normalized listening entropy") })
    Bento(wide, first = { modifier -> Stat("Track diversity", percent(s.trackDiversity), modifier) },
        second = { modifier -> Stat("Longest consecutive track run", "${s.longestRepeat}", modifier) })
    Bento(wide, first = { modifier -> Stat("Shuffle ratio", percent(s.shuffleRate), modifier, "Known shuffle values only") },
        second = { modifier -> Stat("Skip rate", percent(s.skipRate), modifier, "Known skipped values only") })
    Bento(wide, first = { modifier ->
        InterestCard("Artist phases", "Peak 14-day windows with at least five plays and 35% of listening time.",
            s.phases, Dimension.Artist, modifier, controller)
    }, second = { modifier ->
        InterestCard("Track obsessions", "Peak 7-day windows scored by repeats, share and concentration.",
            s.obsessions, Dimension.Track, modifier, controller)
    })
    Card(Modifier.fillMaxWidth()) {
        Txt("Artist loyalty", 20, weight = FontWeight.SemiBold)
        s.ranks(Dimension.Artist).sortedByDescending { it.activeDays }.take(8).forEach { rank ->
            RankRow(rank, Dimension.Artist, controller, "${rank.activeDays} distinct active days")
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Txt("Listening rhythm", 20, weight = FontWeight.SemiBold)
        Heatmap(s.heat)
    }
}

@Composable
private fun InterestCard(
    title: String, description: String, entries: List<Interest>, dimension: Dimension,
    modifier: Modifier, controller: AppController
) {
    Card(modifier) {
        Txt(title, 20, weight = FontWeight.SemiBold)
        Txt(description, 12, muted = true)
        if (entries.isEmpty()) Txt("No qualifying windows.", muted = true)
        entries.take(5).forEach { entry ->
            EchoButton(entry.name) { controller.details(Entity(dimension, entry.key, entry.name)) }
            Txt("${entry.first} – ${entry.last} · ${entry.events} events · ${percent(entry.share)} of time", 12, muted = true)
        }
    }
}

@Composable
private fun Discoveries(s: Summary, prefs: Preferences, controller: AppController) {
    var kind by remember { mutableStateOf(Dimension.Artist) }
    val selected = remember(s.discoveries, kind) { s.discoveries.filter { it.dimension == kind }.sortedByDescending { it.first } }
    var page by remember(kind) { mutableStateOf(0) }
    Card(Modifier.fillMaxWidth()) {
        Txt("First recorded listens", 21, weight = FontWeight.SemiBold)
        Txt("First dates are checked against all imported history.", muted = true)
        EchoMenu(kind.name, listOf(Dimension.Artist, Dimension.Track, Dimension.Album), { it.name }) { kind = it }
        Txt("${number(selected.size.toLong())} first recorded listens in this selection")
        selected.drop(page * 20).take(20).forEach { d ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                EchoButton(d.name, Modifier.weight(1f)) { controller.details(Entity(d.dimension, d.key, d.name)) }
                Txt(stamp(d.first, prefs), 12, Modifier.padding(start = 11.dp), muted = true)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EchoButton("Previous", icon = Res.drawable.lucide_chevron_left, enabled = page > 0) { page-- }
            EchoButton("Next", trailingIcon = Res.drawable.lucide_chevron_right, enabled = (page + 1) * 20 < selected.size) { page++ }
        }
    }
}

@Composable
private fun Sessions(s: Summary, state: AppState, controller: AppController) {
    var selected by remember { mutableStateOf<Session?>(null) }
    Card(Modifier.fillMaxWidth()) {
        Txt("Listening sessions", 21, weight = FontWeight.SemiBold)
        Txt("${number(s.sessionCount)} sessions · ${s.averageSession?.let(::duration) ?: "—"} average span · " +
            "${s.longestSession?.span?.let(::duration) ?: "—"} longest")
        Txt("Starts are estimated from playback duration. Inactivity threshold: ${state.preferences.gapMinutes} min.", muted = true)
        s.recentSessions.forEach { session ->
            val start = stamp(session.start, state.preferences)
            EchoButton("$start · ${duration(session.ms)} listened · ${session.count} events", Modifier.fillMaxWidth()) { selected = session }
        }
    }
    selected?.let { session ->
        val filters = state.query().let { it.copy(from = maxOf(it.from, session.start), until = minOf(it.until, session.end + 1)) }
        val playback = loadData(filters, state.revision) { controller.history(filters, true, 0) }
        EchoDialog("Session details", { selected = null }) {
            Txt("Approximate start · ${stamp(session.start, state.preferences)}")
            Txt("Ended · ${stamp(session.end, state.preferences)}")
            Txt("${duration(session.span)} span · ${duration(session.ms)} played · ${session.tracks} tracks · ${session.artists} artists")
            Txt(listOfNotNull(session.mainArtist, session.devices.joinToString(", ").ifBlank { null }).joinToString(" · "), muted = true)
            (playback as? Load.Data)?.value?.events?.take(80)?.forEach { event ->
                Txt("${event.title ?: "Unknown"} · ${duration(event.playedMs)}", 13)
            }
        }
    }
}

@Composable
private fun Devices(s: Summary, controller: AppController) {
    Card(Modifier.fillMaxWidth()) {
        Txt("Playback platforms", 21, weight = FontWeight.SemiBold)
        Txt("Offline ${percent(s.offlineRate)} · Shuffle ${percent(s.shuffleRate)} · Skipped ${percent(s.skipRate)}", muted = true)
        SeriesChart(s.ranks(Dimension.Device).take(12).map { Point(it.name, it.ms, it.count) }, false, valueLabel = ::duration)
        s.ranks(Dimension.Device).forEach { rank ->
            RankRow(rank, Dimension.Device, controller,
                "Offline ${percent(rank.offlineRate)} · Shuffle ${percent(rank.shuffleRate)} · Skipped ${percent(rank.skipRate)}")
        }
    }
}

@Composable
internal fun CompareScreen(state: AppState, controller: AppController) {
    val a = state.compareA ?: Period.Last30.range(state.today)
    val b = state.compareB ?: Period.Last30.range(state.today).previous()!!
    var editing by remember { mutableStateOf<Boolean?>(null) }
    val qa = state.query(a, null)
    val qb = state.query(b, null)
    val data = loadData(qa, qb, state.preferences.zone, state.preferences.gapMinutes, state.revision) {
        controller.dashboard(qa, qb, state.preferences, state.today)
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                FilterRow("Period A") { EchoButton(a.label()) { editing = true } }
                FilterRow("Period B") { EchoButton(b.label()) { editing = false } }
                Txt("Both periods use the current playback filters.", muted = true)
            }
        }
        item {
            when (data) {
                Load.Loading -> Loading()
                is Load.Failed -> Failure(data.message)
                is Load.Data -> {
                    val x = data.value.current
                    val y = requireNotNull(data.value.previous)
                    val aDays = a.first!!.daysUntil(a.last!!) + 1
                    val bDays = b.first!!.daysUntil(b.last!!) + 1
                    Card(Modifier.fillMaxWidth()) {
                        CompareRow("Metric", "Period A", "Period B")
                        CompareRow("Listening time", duration(x.ms), duration(y.ms))
                        CompareRow("Time per calendar day", duration(x.ms / aDays), duration(y.ms / bDays))
                        CompareRow("Playback events", number(x.count), number(y.count))
                        CompareRow("Artists", x.ranks(Dimension.Artist).size.toString(), y.ranks(Dimension.Artist).size.toString())
                        CompareRow("Tracks", x.ranks(Dimension.Track).size.toString(), y.ranks(Dimension.Track).size.toString())
                        CompareRow("First recorded artists", x.discoveries.count { it.dimension == Dimension.Artist }.toString(),
                            y.discoveries.count { it.dimension == Dimension.Artist }.toString())
                        CompareRow("Skip rate", percent(x.skipRate), percent(y.skipRate))
                        CompareRow("Artist diversity", percent(x.artistDiversity), percent(y.artistDiversity))
                        CompareRow("Average session span", x.averageSession?.let(::duration) ?: "—", y.averageSession?.let(::duration) ?: "—")
                        val old = y.ranks(Dimension.Artist).associateBy { it.key }
                        val current = x.ranks(Dimension.Artist).associateBy { it.key }
                        val changes = (current.keys + old.keys).map { key ->
                            val left = current[key]
                            val right = old[key]
                            (left ?: right!!).name to ((left?.ms ?: 0L) - (right?.ms ?: 0L))
                        }
                        Txt("Artist changes from B to A", 17, weight = FontWeight.SemiBold)
                        Txt("${current.keys.intersect(old.keys).size} shared artists", 13, muted = true)
                        (changes.filter { it.second > 0 }.sortedByDescending { it.second }.take(4) +
                            changes.filter { it.second < 0 }.sortedBy { it.second }.take(4)).forEach { (name, change) ->
                            Txt("$name · ${if (change > 0) "+" else "−"}${duration(kotlin.math.abs(change))}")
                        }
                    }
                }
            }
        }
    }
    editing?.let { first ->
        RangeDialog(if (first) a else b, { editing = null }) {
            controller.compare(first, it)
            editing = null
        }
    }
}

@Composable
private fun CompareRow(label: String, left: String, right: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Txt(label, 13, Modifier.weight(1.5f), muted = true)
        Txt(left, 14, Modifier.weight(1f), weight = FontWeight.SemiBold)
        Txt(right, 14, Modifier.weight(1f), weight = FontWeight.SemiBold)
    }
}

private data class Slide(val title: String, val value: String, val detail: List<String> = emptyList())

@Composable
private fun WrappedScreen(s: Summary, prefs: Preferences) {
    val slides = remember(s, prefs) {
        val artists = s.ranks(Dimension.Artist)
        val tracks = s.ranks(Dimension.Track)
        val peak = rollup(s.timeline, Granularity.Month).maxByOrNull { it.ms }
        listOf(
            Slide("Total listening time", duration(s.ms)),
            Slide("Unique tracks", number(tracks.size.toLong())),
            Slide("Top artist", artists.firstOrNull()?.name ?: "—"),
            Slide("Your five top artists", artists.firstOrNull()?.name ?: "—", artists.drop(1).take(4).map { it.name }),
            Slide("Top track", tracks.firstOrNull()?.name ?: "—"),
            Slide("Your five top tracks", tracks.firstOrNull()?.name ?: "—", tracks.drop(1).take(4).map { it.name }),
            Slide("Most active month", peak?.label ?: "—", listOfNotNull(peak?.ms?.let(::duration))),
            Slide("Longest listening session", s.longestSession?.span?.let(::duration) ?: "—"),
            Slide("Longest listening streak", "${s.streak} days"),
            Slide("New-to-you artists", number(s.discoveries.count { it.dimension == Dimension.Artist }.toLong())),
            Slide("Listening diversity", percent(s.artistDiversity), listOf("Repeat intensity · ${percent(s.repeatRate)}")),
            Slide("Your listening summary", "${number(s.count)} plays", listOf("${duration(s.ms)} listened", "${artists.size} artists"))
        )
    }
    var index by remember(slides) { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val slideContent: @Composable (Int) -> Unit = { i ->
            val slide = slides[i]
            Card(Modifier.fillMaxSize(), hero = true) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
                    verticalArrangement = Arrangement.Center) {
                    EchoLogo(Modifier.size(63.dp))
                    Spacer(Modifier.height(20.dp))
                    Txt(slide.title, 20, weight = FontWeight.Medium, color = Echo.current.accent)
                    Txt(slide.value, 52, weight = FontWeight.SemiBold)
                    slide.detail.forEach { Txt(it, 17, muted = true) }
                }
            }
        }
        if (prefs.animate) Crossfade(index, Modifier.weight(1f), animationSpec = tween(280), label = "Wrapped slides", content = slideContent)
        else Box(Modifier.weight(1f)) { slideContent(index) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            EchoButton("Previous", icon = Res.drawable.lucide_chevron_left, enabled = index > 0) { index-- }
            Txt("${index + 1} / ${slides.size}", muted = true)
            EchoButton("Next", trailingIcon = Res.drawable.lucide_chevron_right, primary = true, enabled = index < slides.lastIndex) { index++ }
        }
    }
}
