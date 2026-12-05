package echostats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import echostats.resources.*
import java.awt.Window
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

@Composable
internal fun HistoryScreen(state: AppState, controller: AppController, window: Window) {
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
        val compact = maxWidth < 570.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            EchoField(search, stringResource(Res.string.search), Modifier.fillMaxWidth(), icon = Res.drawable.lucide_search) { search = it }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                EchoButton(if (oldest) "Oldest first" else "Newest first") { oldest = !oldest }
                if (!compact) EchoButton("Columns") { editColumns = true }
                EchoButton("Export filtered JSON", icon = Res.drawable.lucide_download, enabled = (result as? Load.Data)?.value?.total?.let { it > 0 } == true) {
                    chooseDestination(window, "echostats-history.json")?.let { controller.export(it, filters) }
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
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(data.events, key = ListeningEvent::id) { event ->
                                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Echo.current.surface)
                                    .clickable { selection = event }.padding(vertical = 5.dp)) {
                                    if (compact) {
                                        Column(Modifier.padding(10.dp)) {
                                            Txt(event.title ?: "Unknown", weight = FontWeight.SemiBold)
                                            Txt(listOfNotNull(event.artist, duration(event.playedMs),
                                                stamp(event.timestamp, state.preferences)).joinToString(" · "), 12, muted = true)
                                        }
                                    } else HistoryRow(visible, event, state.preferences)
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EchoButton("Previous", icon = Res.drawable.lucide_chevron_left, enabled = page > 0) { page-- }
                        Txt("Page ${page + 1} of ${((data.total + 79) / 80).coerceAtLeast(1)}", 12, muted = true)
                        EchoButton("Next", trailingIcon = Res.drawable.lucide_chevron_right, enabled = (page + 1) * 80L < data.total) { page++ }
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
