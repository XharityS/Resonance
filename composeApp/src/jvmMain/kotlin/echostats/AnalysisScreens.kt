package echostats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import org.jetbrains.compose.resources.stringResource

internal fun number(n: Long) = NumberFormat.getIntegerInstance().format(n)
internal fun duration(ms: Long): String {
    val ru = java.util.Locale.getDefault().language == "ru"
    val h = ms / 3_600_000
    val m = ms / 60_000 % 60
    return when {
        h > 0 -> if (ru) "${number(h)} ч $m мин" else "${number(h)} h $m min"
        m > 0 -> if (ru) "$m мин" else "$m min"
        ms >= 1000 -> if (ru) "${ms / 1000} с" else "${ms / 1000} s"
        else -> if (ru) "$ms мс" else "$ms ms"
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
    val journey = route.screen == Screen.Wrapped && route.entity == null
    val discovery = when (route.screen) {
        Screen.Discovery -> DiscoveryScope.All
        Screen.Overview -> DiscoveryScope.Artists
        else -> DiscoveryScope.None
    }
    when (val loaded = loadData(query, previous, prefs.zone, prefs.gapMinutes, now, state.revision, interest, discovery, journey) {
        controller.dashboard(query, previous, prefs, now, state.revision, interest = interest, discovery = discovery, journey = journey)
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
                        Screen.Wrapped -> JourneyScreen(summary.journey, summary.periods, controller, wide)
                        else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(bottom = 26.dp)) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    when (route.screen) {
                                        Screen.Overview -> Overview(dashboard, controller)
                                        Screen.Activity -> Activity(summary, wide)
                                        Screen.Patterns -> Patterns(summary, wide, controller)
                                        Screen.Discovery -> Discoveries(summary, prefs, controller, wide)
                                        Screen.Sessions -> Sessions(summary, state, controller, wide)
                                        Screen.Devices -> Devices(summary, controller, wide)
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

internal fun delta(now: Long, prior: Long?): String? = prior?.takeIf { it > 0 }?.let {
    val change = (now - it).toDouble() / it
    (if (change > 0) "+" else "") + percent(change) + " vs prior period"
}

@Composable
internal fun TopRanks(title: String, data: Summary, dimension: Dimension, controller: AppController, modifier: Modifier, limit: Int = 4) {
    Card(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt(title, 21, Modifier.weight(1f), weight = FontWeight.SemiBold)
            EchoButton("Open $title", icon = Res.drawable.lucide_chevron_right, iconOnly = true) {
                controller.navigate(when (dimension) {
                    Dimension.Artist -> Screen.Artists
                    Dimension.Track -> Screen.Tracks
                    Dimension.Album -> Screen.Albums
                    Dimension.Device -> Screen.Devices
                })
            }
        }
        val rows = data.ranks(dimension).take(limit)
        if (rows.isEmpty()) Txt(stringResource(Res.string.no_names), muted = true)
        rows.forEachIndexed { index, rank -> RankRow(rank, dimension, controller, position = index + 1, maximum = rows.first().ms) }
    }
}

@Composable
private fun RankRow(rank: Rank, dimension: Dimension, controller: AppController, meta: String? = null,
    position: Int? = null, maximum: Long? = null, measure: Long = rank.ms) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        RankDetails(rank, dimension, controller, Modifier.weight(1f), meta, position, maximum, measure)
        if (dimension == Dimension.Track) StoredSpotifyButton(rank.key, rank, controller, iconOnly = true)
    }
}

@Composable
private fun RankDetails(rank: Rank, dimension: Dimension, controller: AppController, modifier: Modifier,
    meta: String?, position: Int?, maximum: Long?, measure: Long) {
    Row(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable {
        controller.details(Entity(dimension, rank.key, rank.name))
    }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (position != null) Txt(position.toString().padStart(2, '0'), 15, Modifier.widthIn(min = 26.dp),
            muted = true, numeric = true)
        Column(Modifier.weight(1f)) {
            Txt(rank.name, 14, weight = FontWeight.SemiBold, lines = 1)
            (meta ?: rank.subtitle)?.let { Txt(it, 12, muted = true, lines = 1) }
            if (maximum != null && maximum > 0) {
                Spacer(Modifier.height(5.dp))
                Meter((measure.toDouble() / maximum).toFloat(), Modifier.widthIn(max = 200.dp).fillMaxWidth())
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Txt(duration(rank.ms), 13, weight = FontWeight.SemiBold, numeric = true)
            Txt(stringResource(Res.string.count_events, number(rank.count)), 11, muted = true)
        }
    }
}

internal enum class Sort(val label: org.jetbrains.compose.resources.StringResource) {
    Time(Res.string.chart_listening_time), Events(Res.string.sort_count), Qualified(Res.string.qualified),
    Unique(Res.string.sort_unique), First(Res.string.sort_first), Last(Res.string.sort_last),
    Frequency(Res.string.chart_active_days), Name(Res.string.sort_name);

    fun measure(rank: Rank): Long = when (this) {
        Events -> rank.count
        Qualified -> rank.qualified
        Unique -> rank.tracks.toLong()
        Frequency -> rank.activeDays.toLong()
        else -> rank.ms
    }
}

internal suspend fun catalogRows(library: List<Rank>, search: String, sort: Sort): List<Rank> {
    if (search.isEmpty() && sort == Sort.Time) return library
    return withContext(Dispatchers.Default) {
        val matches = if (search.isEmpty()) library else library.filterIndexed { index, rank ->
            if (index % 128 == 0) ensureActive()
            rank.name.contains(search, ignoreCase = true) || rank.subtitle?.contains(search, ignoreCase = true) == true
        }
        when (sort) {
            Sort.Time -> matches
            Sort.Events, Sort.Qualified -> matches.sortedByDescending { sort.measure(it) }
            Sort.Unique -> matches.sortedByDescending { it.tracks }
            Sort.First -> matches.sortedBy { it.first }
            Sort.Last -> matches.sortedByDescending { it.last }
            Sort.Frequency -> matches.sortedByDescending { it.activeDays }
            Sort.Name -> matches.map { it to it.name.lowercase() }.sortedBy { it.second }.map { it.first }
        }
    }
}

@Composable
private fun Catalog(dimension: Dimension, summary: Summary, prefs: Preferences, controller: AppController) {
    var search by remember { mutableStateOf("") }
    var applied by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(Sort.Time) }
    LaunchedEffect(search) { delay(180); applied = search.trim() }
    val library = summary.ranks(dimension)
    var selection by remember(summary, dimension) { mutableStateOf(library to Sort.Time) }
    LaunchedEffect(summary, dimension, applied, sort) {
        selection = catalogRows(library, applied, sort) to sort
    }
    val (rows, displayedSort) = selection
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EchoField(search, stringResource(Res.string.search), Modifier.weight(1f), icon = Res.drawable.lucide_search) { search = it }
            val labels = Sort.entries.map { stringResource(it.label) }
            EchoMenu(labels[sort.ordinal], Sort.entries.filter { dimension != Dimension.Track || it != Sort.Unique }, { labels[it.ordinal] }) { sort = it }
        }
        val maximum = when (displayedSort) {
            Sort.First, Sort.Last, Sort.Name -> library.firstOrNull()?.ms
            else -> rows.firstOrNull()?.let(displayedSort::measure)
        }
        if (rows.isEmpty()) {
            Card(Modifier.fillMaxWidth()) { Txt(stringResource(Res.string.no_results), muted = true) }
        } else LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).clip(EchoShape.panel).background(Echo.current.surface),
            verticalArrangement = Arrangement.spacedBy(if (prefs.compact) 0.dp else 3.dp),
            contentPadding = PaddingValues(bottom = 8.dp)) {
            item(contentType = "catalog header") {
                Row(Modifier.fillMaxWidth().background(Echo.current.accentSurface).padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    LucideIcon(when (dimension) {
                        Dimension.Artist -> Res.drawable.lucide_users_round
                        Dimension.Album -> Res.drawable.lucide_album
                        Dimension.Track -> Res.drawable.lucide_music
                        Dimension.Device -> Res.drawable.lucide_monitor_smartphone
                    }, size = 24.dp, color = Echo.current.accent)
                    Column {
                        Txt(number(rows.size.toLong()), 28, weight = FontWeight.SemiBold, numeric = true)
                        Txt(stringResource(if (applied.isEmpty()) Res.string.catalog_selection else Res.string.catalog_matches),
                            13, muted = true)
                    }
                }
            }
            itemsIndexed(rows, key = { _, rank -> rank.key }, contentType = { _, _ -> "catalog row" }) { index, rank ->
                Column(Modifier.padding(horizontal = 15.dp)) {
                    val detail = when (displayedSort) {
                        Sort.Qualified -> stringResource(Res.string.qualified) + " · " + number(rank.qualified)
                        Sort.First -> stamp(rank.first, prefs)
                        Sort.Last -> stamp(rank.last, prefs)
                        Sort.Unique -> stringResource(Res.string.count_tracks, rank.tracks.toString())
                        Sort.Frequency -> stringResource(Res.string.count_days, rank.activeDays.toString())
                        else -> null
                    }
                    val metadata = if (detail == null) rank.subtitle else rank.subtitle?.let { "$detail · $it" } ?: detail
                    RankRow(rank, dimension, controller, metadata, position = index + 1, maximum = maximum,
                        measure = displayedSort.measure(rank))
                    Rule()
                }
            }
        }
    }
}

@Composable
private fun EntityScreen(entity: Entity, data: Dashboard, state: AppState, controller: AppController, wide: Boolean) {
    val s = data.current
    val prefs = state.preferences
    val query = state.query()
    val history = loadData(query, state.revision) { controller.recentPlayback(query) }
    val base = state.query(entity = null).let { filters ->
        when (entity.dimension) {
            Dimension.Artist -> filters.copy(artist = null)
            Dimension.Track -> filters.copy(track = null)
            Dimension.Album -> filters.copy(album = null)
            Dimension.Device -> filters.copy(device = null)
        }
    }
    val context = loadData(base, query, prefs.zone, prefs.gapMinutes, state.revision) {
        val scope = controller.dashboard(base, null, prefs, state.today, state.revision,
            interest = entity.dimension == Dimension.Artist || entity.dimension == Dimension.Track).current
        val run = if (entity.dimension == Dimension.Track) scope.ranks(Dimension.Track).find { it.key == entity.key }?.longestRun else null
        Triple(scope, entitySeries(s.timeline, scope.timeline, false) to entitySeries(s.timeline, scope.timeline, true), run)
    }
    val comparison = (context as? Load.Data)?.value
    val scope = comparison?.first
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(13.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Bento(wide, first = { modifier ->
                Card(modifier, hero = true) {
                    Txt(stringResource(Res.string.total_time), muted = true)
                    Txt(duration(s.ms), if (wide) 48 else 36, numeric = true, weight = FontWeight.Medium)
                    delta(s.ms, data.previous?.ms)?.let { Txt(it, 12, muted = true) }
                    Txt("${number(s.count)} events · ${s.ranks(Dimension.Track).size} tracks · ${s.ranks(Dimension.Album).size} albums")
                    Fact(stringResource(Res.string.qualified), number(s.qualified))
                    Fact(stringResource(Res.string.chart_active_days), number(s.timeline.size.toLong()))
                    scope?.let {
                        Fact(stringResource(Res.string.cal_share), percent(ratio(s.ms, it.ms)))
                        Fact(stringResource(Res.string.cal_event_share), percent(ratio(s.count, it.count)))
                    }
                    s.ranks(entity.dimension).firstOrNull()?.let { rank ->
                        Txt("First in selection · ${stamp(rank.first, prefs)}", 12, muted = true)
                        Txt("Most recent · ${stamp(rank.last, prefs)}", 12, muted = true)
                    }
                    if (entity.dimension == Dimension.Track) {
                        StoredSpotifyButton(entity.key, state.revision, controller)
                    }
                    EchoButton(stringResource(Res.string.global_action)) {
                        controller.filters(state.filters.withEntity(entity.dimension, entity.key))
                        controller.back()
                    }
                }
            }, second = { modifier ->
                Card(modifier) {
                    SectionTitle(stringResource(Res.string.daily_label), Res.drawable.lucide_activity)
                    when (context) {
                        Load.Loading -> Loading()
                        is Load.Failed -> Failure(context.message)
                        is Load.Data -> {
                            var mode by remember { mutableStateOf(0) }
                            val labels = listOf(stringResource(Res.string.total_time), stringResource(Res.string.chart_playback_events),
                                stringResource(Res.string.cal_share))
                            EchoMenu(labels[mode], labels.indices.toList(), { labels[it] }) { mode = it }
                            val series = context.value.second
                            SeriesChart(if (mode == 2) series.second else series.first, mode == 1) {
                                when (mode) {
                                    0 -> duration(it)
                                    1 -> number(it)
                                    else -> percent(it / 10000.0)
                                }
                            }
                            Txt(stringResource(Res.string.observed_days_only), 12, muted = true)
                        }
                    }
                    val interests = if (entity.dimension == Dimension.Artist) scope?.phases else scope?.obsessions
                    if (entity.dimension == Dimension.Artist || entity.dimension == Dimension.Track) {
                        interests?.find { it.key == entity.key }?.let { phase ->
                            ActionRow("${phase.first} – ${phase.last}", stringResource(Res.string.cal_baseline,
                                percent(phase.share), percent(phase.baseline))) { controller.calendarDay(phase.first) }
                            phase.returnStart?.let { Txt(stringResource(Res.string.cal_return, it.toString()), 13) }
                        }
                    }
                    comparison?.third?.let { Fact(stringResource(Res.string.chart_longest_consecutive_track_run), number(it.toLong())) }
                    s.timeline.lastOrNull()?.let { point ->
                        EchoButton(stringResource(Res.string.cal_range)) { controller.calendarDay(LocalDate.parse(point.label)) }
                    }
                }
            })
        }
        item {
            if (entity.dimension == Dimension.Track || entity.dimension == Dimension.Device) {
                Card(Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(Res.string.behavior_title), Res.drawable.lucide_sliders_horizontal)
                    Fact(stringResource(Res.string.skip_label), percent(s.skipRate))
                    Fact(stringResource(Res.string.shuffle_label), percent(s.shuffleRate))
                    Fact(stringResource(Res.string.offline_label), percent(s.offlineRate))
                    if (entity.dimension == Dimension.Track) {
                        s.startReasons.take(5).forEach { Txt("Started · ${it.label} · ${number(it.count)}", 12, muted = true) }
                        s.endReasons.take(5).forEach { Txt("Ended · ${it.label} · ${number(it.count)}", 12, muted = true) }
                    }
                    Heatmap(s.heat)
                }
            } else {
                TopRanks(stringResource(Res.string.top_tracks_label), s, Dimension.Track, controller, Modifier.fillMaxWidth())
            }
        }
        if (entity.dimension == Dimension.Track || entity.dimension == Dimension.Album) item {
            TopRanks(stringResource(Res.string.artists), s, Dimension.Artist, controller, Modifier.fillMaxWidth())
        }
        if (entity.dimension == Dimension.Track && s.ranks(Dimension.Album).isNotEmpty()) item {
            TopRanks(stringResource(Res.string.albums), s, Dimension.Album, controller, Modifier.fillMaxWidth())
        }
        if (entity.dimension == Dimension.Artist) item {
            val links = scope?.sequence?.links.orEmpty().filter { it.fromId == entity.key || it.toId == entity.key }
            if (links.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
                SectionTitle(stringResource(Res.string.cal_transitions), Res.drawable.lucide_arrow_left_right)
                Txt(stringResource(Res.string.links_help), 12, muted = true)
                for (link in links) {
                    val outgoing = link.fromId == entity.key
                    ActionRow("${link.from} → ${link.to}", "${link.count} / ${link.outgoing} · ${percent(ratio(link.count.toLong(), link.outgoing.toLong()))}") {
                        controller.details(Entity(Dimension.Artist, if (outgoing) link.toId else link.fromId,
                            if (outgoing) link.to else link.from))
                    }
                }
            }
        }
        if (entity.dimension == Dimension.Artist) item {
            TopRanks(stringResource(Res.string.top_albums_label), s, Dimension.Album, controller, Modifier.fillMaxWidth())
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                SectionTitle(stringResource(Res.string.recent_label), Res.drawable.lucide_history)
                val page = (history as? Load.Data)?.value
                page?.forEach { event ->
                    ActionRow(event.title ?: "—", "${stamp(event.timestamp, prefs)} · ${duration(event.playedMs)}") {
                        controller.calendarDay(event.date(prefs.timeZone))
                    }
                }
                EchoButton(stringResource(Res.string.history_action)) {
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
        SectionTitle(stringResource(Res.string.activity_label), Res.drawable.lucide_audio_waveform)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EchoMenu(grain.label, Granularity.entries, Granularity::label, shape = EchoShape.segment(0, 1)) { grain = it }
            EchoButton(if (counts) "Events" else "Listening time", shape = EchoShape.segment(1, 1)) { counts = !counts }
        }
        val points = remember(s.timeline, grain) { rollup(s.timeline, grain) }
        SeriesChart(points, counts, line = true, valueLabel = format)
    }
    Bento(wide, first = { modifier ->
        Card(modifier) {
            SectionTitle(stringResource(Res.string.hour_label), Res.drawable.lucide_clock_3)
            SeriesChart(s.hours, counts, valueLabel = format)
            val band = remember(s.hours, counts) { halfMassBand(s.hours.map { if (counts) it.count else it.ms }) }
            if (band != null) {
                val metric = if (counts) "events" else "reported listening time"
                val start = band.starts.singleOrNull()
                val interval = if (start == null) "${band.starts.size} equally short windows" else
                    "${s.hours[start].label}–${s.hours[(start + band.width) % 24].label}"
                Fact("Shortest window covering half of $metric", "${band.width} h")
                Txt("$interval · grouped by local playback end hour", 13, muted = true)
            }
        }
    }, second = { modifier ->
        Card(modifier) {
            SectionTitle(stringResource(Res.string.weekday_label), Res.drawable.lucide_calendar_days)
            SeriesChart(s.weekdays, counts, valueLabel = format)
        }
    })
    Card(Modifier.fillMaxWidth()) {
        SectionTitle(stringResource(Res.string.overview_rhythm), Res.drawable.lucide_activity)
        Heatmap(s.heat)
    }
}

@Composable
private fun Patterns(s: Summary, wide: Boolean, controller: AppController) {
    Card(Modifier.fillMaxWidth(), hero = true) {
        SectionTitle(stringResource(Res.string.chart_playback_behavior), Res.drawable.lucide_audio_waveform)
        Bento(wide, first = { space ->
            Column(space, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Stat(stringResource(Res.string.chart_repeat_intensity), percent(s.repeatRate), foot = stringResource(Res.string.chart_repeat_events_among_identified_tracks))
                Meter(s.repeatRate?.toFloat() ?: 0f)
                Fact(stringResource(Res.string.chart_longest_consecutive_track_run), s.longestRepeat.toString())
                Fact(stringResource(Res.string.chart_shuffle_ratio), percent(s.shuffleRate))
                Fact(stringResource(Res.string.chart_skip_rate), percent(s.skipRate))
                Txt(stringResource(Res.string.chart_shuffle_and_skip_rates_use_events_with_a_known), 12, muted = true)
            }
        }, second = { space ->
            Column(space, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Stat(stringResource(Res.string.chart_artist_diversity), percent(s.artistDiversity), foot = stringResource(Res.string.chart_how_evenly_plays_are_distributed_among_artists))
                Meter(s.artistDiversity?.toFloat() ?: 0f)
                Fact(stringResource(Res.string.chart_track_diversity), percent(s.trackDiversity))
            }
        })
    }
    s.sequence?.let { sequence ->
        Card(Modifier.fillMaxWidth()) {
            SectionTitle(stringResource(Res.string.chart_recurring_artist_transitions), Res.drawable.lucide_arrow_left_right)
            Txt(stringResource(Res.string.sample_edges, number(sequence.sampled.toLong()).toString(), number(sequence.eligible).toString()), 13, muted = true)
            if (sequence.links.isEmpty()) Txt(stringResource(Res.string.chart_no_links), muted = true)
            if (sequence.links.isNotEmpty()) Txt(stringResource(Res.string.links_help), 12, muted = true)
            sequence.links.forEach { link ->
                Rule()
                Txt("${link.from} → ${link.to}", 16, weight = FontWeight.SemiBold)
                Meter(link.count.toFloat() / link.outgoing)
                Txt(stringResource(Res.string.edge_stats, link.count.toString(), link.sessions.toString(), percent(link.count.toDouble() / link.outgoing).toString(), link.from.toString(), percent(link.incoming.toDouble() / sequence.sampled).toString(), link.to.toString()), 13, muted = true)
            }
        }
    }
    Bento(wide, first = { modifier ->
        InterestCard(stringResource(Res.string.chart_artist_phases), stringResource(Res.string.chart_consecutive_active_days_above_the_artists_usua),
            s.phases, Dimension.Artist, modifier, controller)
    }, second = { modifier ->
        InterestCard(stringResource(Res.string.chart_track_obsessions), stringResource(Res.string.chart_consecutive_active_days_above_the_tracks_usual),
            s.obsessions, Dimension.Track, modifier, controller)
    })
    Card(Modifier.fillMaxWidth()) {
        SectionTitle(stringResource(Res.string.chart_artist_loyalty), Res.drawable.lucide_users_round)
        val loyal = remember(s) { s.ranks(Dimension.Artist).sortedByDescending { it.activeDays }.take(8) }
        loyal.forEachIndexed { i, rank ->
            RankRow(rank, Dimension.Artist, controller, "${rank.activeDays} distinct active days",
                i + 1, loyal.first().activeDays.toLong(), rank.activeDays.toLong())
        }
    }
    Card(Modifier.fillMaxWidth()) {
        SectionTitle(stringResource(Res.string.chart_listening_rhythm), Res.drawable.lucide_audio_waveform)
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
        if (entries.isEmpty()) Txt(stringResource(Res.string.chart_no_qualifying_windows), muted = true)
        val shown = remember(entries) { entries.take(5).sortedBy { it.first } }
        if (shown.isNotEmpty()) Fact(shown.first().first.toString(), shown.maxOf { it.last }.toString())
        shown.forEach { entry ->
            RangeBar(dateSpan(shown.first().first, shown.maxOf { it.last }, entry.first, entry.last))
            ActionRow(entry.name, stringResource(Res.string.window_stats, entry.first.toString(), entry.last.toString(), entry.activeDays.toString(), entry.events.toString(), percent(entry.share).toString(), percent(entry.baseline).toString())) {
                controller.details(Entity(dimension, entry.key, entry.name))
            }
            entry.previousEnd?.let { Txt(stringResource(Res.string.repeat_window, it.toString(), entry.returnStart.toString()), 12, muted = true) }
        }
    }
}

@Composable
private fun Discoveries(s: Summary, prefs: Preferences, controller: AppController, wide: Boolean) {
    var kind by remember { mutableStateOf(Dimension.Artist) }
    val selected = remember(s.discoveries, kind) { s.discoveries.filter { it.dimension == kind }.sortedByDescending { it.first } }
    var page by remember(selected) { mutableStateOf(0) }
    Bento(wide, .72f, first = { space ->
        Card(space, hero = true) {
            SectionTitle(stringResource(Res.string.recorded_label), Res.drawable.lucide_compass)
            Stat("${kind.name}s first heard", number(selected.size.toLong()))
            Segments(listOf(Dimension.Artist, Dimension.Track, Dimension.Album), kind, { it.name }) { kind = it }
            Txt("First dates are checked against all imported history.", 13, muted = true)
        }
    }, second = { space ->
        Card(space) {
            SectionTitle("By first listen", Res.drawable.lucide_calendar_days)
            if (selected.isEmpty()) Txt("No discoveries in this selection.", muted = true)
            selected.drop(page * 20).take(20).forEach { d ->
                ActionRow(d.name, stamp(d.first, prefs)) { controller.details(Entity(d.dimension, d.key, d.name)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EchoButton(stringResource(Res.string.history_previous), icon = Res.drawable.lucide_chevron_left, enabled = page > 0) { page-- }
                EchoButton(stringResource(Res.string.history_next), trailingIcon = Res.drawable.lucide_chevron_right, enabled = (page + 1) * 20 < selected.size) { page++ }
            }
        }
    })
}

@Composable
private fun Sessions(s: Summary, state: AppState, controller: AppController, wide: Boolean) {
    var selected by remember { mutableStateOf<Session?>(null) }
    Bento(wide, .72f, first = { space ->
        Card(space, hero = true) {
            SectionTitle(stringResource(Res.string.session_title), Res.drawable.lucide_clock_3)
            Stat(stringResource(Res.string.session_total), number(s.sessionCount))
            Fact(stringResource(Res.string.session_average), s.averageSession?.let(::duration) ?: "—")
            Fact(stringResource(Res.string.session_long), s.longestSession?.span?.let(::duration) ?: "—")
            Txt("A gap of ${state.preferences.gapMinutes} min starts a new session. Start times are estimated from playback duration.",
                13, muted = true)
        }
    }, second = { space ->
        Card(space) {
            SectionTitle(stringResource(Res.string.session_recent), Res.drawable.lucide_history)
            s.recentSessions.forEach { session ->
                ActionRow(stamp(session.start, state.preferences), "${duration(session.ms)} listened · ${session.count} events") {
                    selected = session
                }
            }
        }
    })
    selected?.let { session ->
        val filters = state.query().let { it.copy(from = maxOf(it.from, session.start), until = minOf(it.until, session.end + 1)) }
        val playback = loadData(filters, state.revision) { controller.history(filters, true, 0) }
        EchoDialog(stringResource(Res.string.session_detail), { selected = null }) {
            Txt("Approximate start · ${stamp(session.start, state.preferences)}")
            Txt("Ended · ${stamp(session.end, state.preferences)}")
            Txt("${duration(session.span)} span · ${duration(session.ms)} played · ${session.tracks} tracks · ${session.artists} artists")
            if (session.span > 0) Meter(session.coveredMs.toFloat() / session.span)
            Fact(stringResource(Res.string.session_coverage), duration(session.coveredMs))
            Fact(stringResource(Res.string.session_idle), duration(session.span - session.coveredMs))
            Txt("Simultaneous playback counts once in covered time. Played time adds the durations reported by all devices.", 13, muted = true)
            Txt(listOfNotNull(session.mainArtist, session.devices.joinToString(", ").ifBlank { null }).joinToString(" · "), muted = true)
            (playback as? Load.Data)?.value?.events?.take(80)?.forEach { event ->
                Txt("${event.title ?: "Unknown"} · ${duration(event.playedMs)}", 13)
            }
        }
    }
}

@Composable
private fun Devices(s: Summary, controller: AppController, wide: Boolean) {
    val devices = s.ranks(Dimension.Device)
    Bento(wide, 1.2f, first = { space ->
        Card(space) {
            SectionTitle("Time by platform", Res.drawable.lucide_monitor_smartphone)
            SeriesChart(devices.take(12).map { Point(it.name, it.ms, it.count) }, false, valueLabel = ::duration)
        }
    }, second = { space ->
        Card(space, hero = true) {
            SectionTitle(stringResource(Res.string.chart_playback_behavior), Res.drawable.lucide_sliders_horizontal)
            Fact(stringResource(Res.string.offline_label), percent(s.offlineRate))
            Fact(stringResource(Res.string.shuffle_label), percent(s.shuffleRate))
            Fact("Skipped", percent(s.skipRate))
        }
    })
    Card(Modifier.fillMaxWidth()) {
        SectionTitle("Platform ranking", Res.drawable.lucide_activity)
        devices.forEachIndexed { index, rank ->
            RankRow(rank, Dimension.Device, controller,
                "Offline ${percent(rank.offlineRate)} · Shuffle ${percent(rank.shuffleRate)} · Skipped ${percent(rank.skipRate)}",
                index + 1, devices.first().ms)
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
    val data = loadData(qa, qb, state.preferences.zone, state.preferences.gapMinutes, state.today, state.revision) {
        controller.dashboard(qa, qb, state.preferences, state.today, state.revision,
            discovery = DiscoveryScope.Artists, previousDiscovery = DiscoveryScope.Artists, compare = true)
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    Bento(maxWidth >= 520.dp,
                        first = { space -> PeriodSelector(stringResource(Res.string.chart_period_a), a, (data as? Load.Data)?.value?.current?.ms, space) { editing = true } },
                        second = { space -> PeriodSelector(stringResource(Res.string.chart_period_b), b, (data as? Load.Data)?.value?.previous?.ms, space) { editing = false } })
                }
                Txt(stringResource(Res.string.chart_both_periods_use_the_current_playback_filters), muted = true)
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
                        val difference = x.ms - y.ms
                        val sign = if (difference < 0) "−" else if (difference > 0) "+" else ""
                        Stat(stringResource(Res.string.chart_listening_time_change_from_b_to_a), sign + duration(kotlin.math.abs(difference)),
                            foot = if (y.ms > 0) sign + percent(kotlin.math.abs(difference.toDouble() / y.ms)) else stringResource(Res.string.chart_period_b_has_no_listening_time))
                        Rule()
                        CompareRow(stringResource(Res.string.chart_metric), stringResource(Res.string.chart_period_a), stringResource(Res.string.chart_period_b))
                        CompareRow(stringResource(Res.string.chart_listening_time), duration(x.ms), duration(y.ms))
                        CompareRow(stringResource(Res.string.chart_time_per_calendar_day), duration(x.ms / aDays), duration(y.ms / bDays))

                        CompareRow(stringResource(Res.string.chart_time_per_active_day), x.timeline.size.takeIf { it > 0 }?.let { duration(x.ms / it) } ?: "—",
                            y.timeline.size.takeIf { it > 0 }?.let { duration(y.ms / it) } ?: "—")
                        CompareRow(stringResource(Res.string.chart_playback_events), number(x.count), number(y.count))
                        CompareRow(stringResource(Res.string.chart_artist_diversity), percent(x.artistDiversity), percent(y.artistDiversity))
                        var details by remember { mutableStateOf(false) }
                        EchoButton(stringResource(Res.string.evidence), selected = details) { details = !details }
                        if (details) {
                            CompareRow(stringResource(Res.string.chart_observed_active_days), x.timeline.size.toString(), y.timeline.size.toString())
                            CompareRow("Artists", x.ranks(Dimension.Artist).size.toString(), y.ranks(Dimension.Artist).size.toString())
                            CompareRow("Tracks", x.ranks(Dimension.Track).size.toString(), y.ranks(Dimension.Track).size.toString())
                            CompareRow(stringResource(Res.string.chart_first_recorded_artists), x.discoveries.count { it.dimension == Dimension.Artist }.toString(),
                                y.discoveries.count { it.dimension == Dimension.Artist }.toString())
                            CompareRow(stringResource(Res.string.chart_skip_rate), percent(x.skipRate), percent(y.skipRate))
                            CompareRow(stringResource(Res.string.chart_average_session_span), x.averageSession?.let(::duration) ?: "—", y.averageSession?.let(::duration) ?: "—")
                        }
                    }
                    Card(Modifier.fillMaxWidth(), hero = true) {
                        val comparison = requireNotNull(data.value.comparison)
                        SectionTitle(stringResource(Res.string.chart_artist_changes_from_b_to_a), Res.drawable.lucide_arrow_left_right)
                        Fact(stringResource(Res.string.chart_artist_play_share_redistributed), percent(comparison.turnover))
                        Txt(stringResource(Res.string.mix_counts, comparison.shared.toString(), number(comparison.playsA).toString(), number(comparison.playsB).toString()), 13, muted = true)
                        comparison.turnover?.let { Meter(it.toFloat()) }
                        Txt(stringResource(Res.string.share_help), 12, muted = true)
                        val scale = comparison.shareMovers.maxOfOrNull { kotlin.math.abs(it.shareChange) } ?: 0.0
                        comparison.shareMovers.forEach { mover ->
                            Column(Modifier.fillMaxWidth().clickable {
                                mover.id?.let { controller.details(Entity(Dimension.Artist, it, mover.name)) }
                            }.heightIn(min = 48.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Fact(mover.name, "%+.1f".format(mover.shareChange * 100) + stringResource(Res.string.points))
                                RangeBar(diverging(mover.shareChange, scale), center = true)
                                Txt("B  ${number(mover.b)}   →   A  ${number(mover.a)}", 12, muted = true)
                            }
                        }
                        Rule()
                        Txt(stringResource(Res.string.absolute_time), weight = FontWeight.SemiBold)
                        comparison.changes.forEach { (name, change) ->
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
private fun PeriodSelector(label: String, range: DateRange, listeningMs: Long?, modifier: Modifier, edit: () -> Unit) {
    Column(modifier.clip(EchoShape.panel).background(Echo.current.secondary).padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Stat(label, listeningMs?.let(::duration) ?: "—")
        EchoButton(range.label(), icon = Res.drawable.lucide_calendar_days, onClick = edit)
    }
}

@Composable
private fun CompareRow(label: String, left: String, right: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Txt(label, 13, Modifier.weight(1.5f), muted = true)
        Txt(left, 14, Modifier.weight(1f), numeric = true, weight = FontWeight.SemiBold)
        Txt(right, 14, Modifier.weight(1f), numeric = true, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun JourneyScreen(months: List<ListeningMonth>, periods: List<ListeningPeriod>, controller: AppController, wide: Boolean) {
    var monthly by remember(months) { mutableStateOf(false) }
    var selected by remember(periods) { mutableStateOf(periods.lastIndex) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            val tabs = listOf(stringResource(Res.string.chart_periods), stringResource(Res.string.chart_months))
            Segments(listOf(false, true), monthly, { tabs[if (it) 1 else 0] }) { monthly = it }
        }
        if (!monthly) item {
            val identity = loadData(periods) { withContext(Dispatchers.Default) { journeyIdentity(periods) } }
            if (periods.isEmpty()) Card(Modifier.fillMaxWidth()) {
                Txt(stringResource(Res.string.chart_at_least_four_days_with_identified_artists_are))
            } else if (identity is Load.Data) {
                val period = periods[selected]
                Bento(wide, 1.25f, first = { space ->
                    Card(space.fillMaxWidth(), hero = true) {
                        SectionTitle(stringResource(Res.string.chart_listening_periods), Res.drawable.lucide_audio_waveform)
                        Txt("${period.first} – ${period.last}", 21, weight = FontWeight.SemiBold)
                        if (periods.size > 8) {
                            val starts = remember(periods) { periods.indices.groupBy { periods[it].first.year } }
                            val year = period.first.year
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (starts.size > 1) EchoMenu(year.toString(), starts.keys.toList(), Int::toString) {
                                    selected = starts.getValue(it).first()
                                }
                                EchoMenu("${selected + 1} / ${periods.size}", starts.getValue(year),
                                    { periods[it].first.toString() }) { selected = it }
                            }
                        }
                        Evolution(identity.value, periods, selected, controller::details) { selected = it }
                        EchoButton(stringResource(Res.string.cal_range)) { controller.calendarDay(period.first) }
                        Fact(stringResource(Res.string.intensity), "%.1f".format(period.plays.toDouble() / period.days))
                        period.shift?.let { Fact(stringResource(Res.string.boundary), percent(it)) }
                        period.track?.let { title ->
                            period.trackId?.let { id ->
                                ActionRow(title, stringResource(Res.string.lead_track)) { controller.details(Entity(Dimension.Track, id, title)) }
                            }
                        }
                        var expanded by remember { mutableStateOf(false) }
                        EchoButton(stringResource(Res.string.evidence), selected = expanded) { expanded = !expanded }
                        if (expanded) {
                            Fact(stringResource(Res.string.chart_calendar_days_spanned), (period.first.daysUntil(period.last) + 1).toString())
                            Fact(stringResource(Res.string.chart_active_days), period.days.toString())
                            Fact(stringResource(Res.string.chart_identified_plays), number(period.plays))
                            Fact(stringResource(Res.string.chart_effective_artists_by_plays), "%.1f".format(period.effective))
                            Fact(stringResource(Res.string.chart_observed_artists), period.richness.toString())
                            Fact(stringResource(Res.string.chart_effective_artists_by_time), period.effectiveByTime?.let { "%.1f".format(it) } ?: "No positive duration")
                            Fact("Common artists by plays (q=2)", "%.1f".format(period.commonByPlays))
                            Fact("Common artists by time (q=2)", period.commonByTime?.let { "%.1f".format(it) } ?: "No positive duration")
                            Txt("The q=2 measure gives more weight to frequently heard artists.", 12, muted = true)
                            Txt("Effective artists counts equally represented artists giving the same diversity. Shares below use identified plays.", 12, muted = true)
                        }
                    }
                }, second = { space ->
                    Card(space.fillMaxWidth()) {
                        SectionTitle(stringResource(Res.string.artists), Res.drawable.lucide_users_round)
                        period.artists.forEach { artist ->
                            val share = artist.plays.toDouble() / period.plays
                            ActionRow(artist.name, stringResource(Res.string.leader_stats, number(artist.plays).toString(), percent(share).toString())) {
                                controller.details(Entity(Dimension.Artist, artist.id, artist.name))
                            }
                            val history = if (artist.seenBefore && artist.previousShare == 0.0) stringResource(Res.string.returned) else if (artist.seenBefore) stringResource(Res.string.chart_heard_earlier_in_selection) else stringResource(Res.string.chart_first_observed_in_selection)
                            val delta = artist.previousShare?.let { " · %+.1f".format((share - it) * 100) + stringResource(Res.string.points) }.orEmpty()
                            Txt(history + delta, 12, muted = true)
                            Meter(share.toFloat())
                        }
                        val others = period.plays - period.artists.sumOf { it.plays }
                        if (others > 0) Fact(stringResource(Res.string.chart_other_artists), percent(others.toDouble() / period.plays))
                    }
                })
            } else if (identity is Load.Failed) Failure(identity.message) else Loading()
        }
        if (monthly) itemsIndexed(months.asReversed(), key = { _, m -> m.firstDay.toString() }) { _, month ->
            Card(Modifier.fillMaxWidth()) {
                Txt(month.firstDay.toString().substringBeforeLast("-"), 21, weight = FontWeight.SemiBold)
                Txt("${month.activeDays} active days · ${number(month.identified)} of ${number(month.events)} events with an artist", 13, muted = true)
                Fact(stringResource(Res.string.chart_effective_artists_by_plays), month.byPlays?.let { "%.1f".format(it) } ?: "Insufficient data")
                Fact(stringResource(Res.string.chart_effective_artists_by_time), month.byTime?.let { "%.1f".format(it) } ?: "Insufficient data")
                Fact("Plays of artists heard in earlier selected months", percent(ratio(month.returningPlays, month.identified)))
                Rule()
                val shift = month.turnover
                if (shift == null) Txt("Artist mix comparison needs identified plays in both adjacent months.", muted = true)
                else {
                    Fact("Artist play share redistributed since last month", percent(shift))
                    Meter(shift.toFloat())
                    listOfNotNull(month.largestGain, month.largestLoss).forEach {
                        Fact(it.name, "%+.1f pp".format(it.shareChange * 100))
                    }
                    if (month.replicatedShift) Txt("Artist mix changed across both alternating-day samples. Each cross-month difference exceeded variation within either month.", 13, muted = true)
                }
                month.path?.let { path ->
                    Rule()
                    Txt("Since ${path.start.toString().substringBeforeLast("-")}", 16, weight = FontWeight.SemiBold)
                    Fact("Net artist mix change", percent(path.endpointChange))
                    Fact("Sum of three monthly changes", percent(path.totalMovement))
                    Txt("A larger sum means some movement reversed along the way. The sum can exceed 100%.", 13, muted = true)
                }
            }
        }
    }
}
