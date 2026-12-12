package echostats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import echostats.resources.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

private enum class ColumnField(val label: String, val weight: Float) {
    Date("Timestamp", 1.55f), Track("Track", 1.65f), Artist("Artist", 1.35f), Album("Album", 1.35f),
    Time("Played", .85f), Device("Platform", .85f), Start("Started", .9f), End("Ended", .9f),
    Skipped("Skipped", .8f), Shuffle("Shuffle", .8f), Offline("Offline", .8f)
}

private fun flag(value: Boolean?) = when (value) {
    true -> "Yes"
    false -> "No"
    null -> "—"
}

private fun ColumnField.value(event: ListeningEvent, prefs: Preferences): String = when (this) {
    ColumnField.Date -> stamp(event.timestamp, prefs)
    ColumnField.Track -> event.title ?: "Unknown"
    ColumnField.Artist -> event.artist ?: "—"
    ColumnField.Album -> event.album ?: "—"
    ColumnField.Time -> duration(event.playedMs)
    ColumnField.Device -> event.platform ?: "—"
    ColumnField.Start -> event.startReason ?: "—"
    ColumnField.End -> event.endReason ?: "—"
    ColumnField.Skipped -> flag(event.skipped)
    ColumnField.Shuffle -> flag(event.shuffle)
    ColumnField.Offline -> flag(event.offline)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryScreen(state: AppState, controller: AppController, export: (Filters, Boolean) -> Unit) {
    var search by remember { mutableStateOf("") }
    var applied by remember { mutableStateOf("") }
    var oldest by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<ListeningEvent?>(null) }
    var editColumns by remember { mutableStateOf(false) }
    var columns by remember { mutableStateOf(setOf(ColumnField.Date, ColumnField.Track, ColumnField.Artist, ColumnField.Time, ColumnField.Device)) }
    LaunchedEffect(search) { delay(240); applied = search.trim() }
    val filters = state.query().copy(search = applied)
    var page by remember(filters, oldest, state.revision) { mutableStateOf(0) }
    val result = loadData(filters, oldest, page, state.revision) { controller.history(filters, oldest, page) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val allowColumns = maxWidth >= 570.dp
        val compact = !allowColumns || maxWidth < (columns.size * 90).dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            EchoField(search, stringResource(Res.string.search), Modifier.fillMaxWidth(), icon = Res.drawable.lucide_search) { search = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                EchoButton(if (oldest) "Oldest first" else "Newest first", shape = EchoShape.segment(0, 1)) { oldest = !oldest }
                if (allowColumns) EchoButton(stringResource(Res.string.history_columns), shape = EchoShape.segment(1, 2)) { editColumns = true }
                EchoButton(stringResource(Res.string.history_json), shape = EchoShape.segment(1, 1), icon = Res.drawable.lucide_download, enabled = (result as? Load.Data)?.value?.total?.let { it > 0 } == true) {
                    export(filters, false)
                }
                EchoButton(stringResource(Res.string.csv_export), icon = Res.drawable.lucide_download,
                    enabled = (result as? Load.Data)?.value?.total?.let { it > 0 } == true) {
                    export(filters, true)
                }
            }
            when (result) {
                Load.Loading -> Loading()
                is Load.Failed -> Failure(result.message)
                is Load.Data -> {
                    val data = result.value
                    Txt("${number(data.total)} matching events", 13, muted = true)
                    if (data.events.isEmpty()) Empty()
                    else {
                        val visible = ColumnField.entries.filter { it in columns }
                        if (!compact) HistoryRow(visible, null, state.preferences)
                        LazyColumn(Modifier.weight(1f).fillMaxWidth().clip(EchoShape.panel).background(Echo.current.surface)) {
                            items(data.events, key = ListeningEvent::id) { event ->
                                Column(Modifier.fillMaxWidth()
                                    .clickable { selection = event }.padding(top = if (state.preferences.compact) 1.dp else 5.dp)) {
                                    if (compact) {
                                        Column(Modifier.padding(10.dp)) {
                                            Txt(event.title ?: "Unknown", weight = FontWeight.SemiBold)
                                            Txt(listOfNotNull(event.artist, duration(event.playedMs),
                                                stamp(event.timestamp, state.preferences)).joinToString(" · "), 12, muted = true)
                                        }
                                    } else HistoryRow(visible, event, state.preferences)
                                    Rule()
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EchoButton(stringResource(Res.string.history_previous), icon = Res.drawable.lucide_chevron_left, iconOnly = compact, enabled = page > 0) { page-- }
                        Txt("Page ${page + 1} of ${((data.total + 79) / 80).coerceAtLeast(1)}", 12, muted = true)
                        EchoButton(stringResource(Res.string.history_next), icon = Res.drawable.lucide_chevron_right, iconOnly = compact, enabled = (page + 1) * 80L < data.total) { page++ }
                    }
                }
            }
        }
    }
    if (editColumns) EchoDialog("History columns", { editColumns = false }, height = 635) {
        ColumnField.entries.forEach { field ->
            FilterRow(field.label) {
                EchoButton(if (field in columns) "Shown" else "Hidden", selected = field in columns,
                    enabled = field !in columns || columns.size > 1) {
                    columns = if (field in columns) columns - field else columns + field
                }
            }
        }
    }
    selection?.let { event ->
        EchoDialog(event.title ?: "Playback event", { selection = null }, height = 600) {
            Txt(stamp(event.timestamp, state.preferences), muted = true)
            Txt("${duration(event.playedMs)} · ${event.type.name} · ${event.platform ?: "Unknown platform"}")
            event.spotifyDestination()?.let { SpotifyButton(it) }
            listOf(
                Triple(Dimension.Track, event.trackId, event.title),
                Triple(Dimension.Artist, event.artistId, event.artist),
                Triple(Dimension.Album, event.albumId, event.album)
            ).forEach { (dimension, identifier, label) ->
                if (identifier != null && label != null) {
                    EchoButton("${dimension.name} · $label") {
                        selection = null
                        controller.details(Entity(dimension, identifier, label))
                    }
                }
            }
            Txt("Country · ${event.country ?: "—"}")
            Txt("Start reason · ${event.startReason ?: "—"}")
            Txt("End reason · ${event.endReason ?: "—"}")
            Txt("Skipped · ${flag(event.skipped)}")
            Txt("Shuffle · ${flag(event.shuffle)}")
            Txt("Offline · ${flag(event.offline)}")
            Txt("Incognito · ${flag(event.incognito)}")
            Txt("Source · ${event.source}", muted = true)
        }
    }
}

@Composable
private fun HistoryRow(columns: List<ColumnField>, event: ListeningEvent?, prefs: Preferences) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        columns.forEach { field ->
            Txt(event?.let { field.value(it, prefs) } ?: field.label, if (event == null) 11 else 13,
                Modifier.weight(field.weight), muted = event == null || field != ColumnField.Track,
                weight = if (event == null || field == ColumnField.Track) FontWeight.SemiBold else FontWeight.Normal, lines = 1)
        }
    }
}
