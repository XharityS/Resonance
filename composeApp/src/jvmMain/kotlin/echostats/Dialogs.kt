package echostats

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import echostats.resources.*
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

@Composable
internal expect fun EchoDialog(
    title: String, onClose: () -> Unit, height: Int = 480,
    content: @Composable ColumnScope.() -> Unit
)

@Composable
internal fun DialogContent(title: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.clip(EchoShape.panel).background(Echo.current.overlay).padding(16.dp)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Txt(title, 26, weight = FontWeight.SemiBold)
            Rule()
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ImportWizard(stage: ImportStage, controller: AppController, pick: (Boolean) -> Unit, prefs: Preferences) {
    EchoDialog(stringResource(Res.string.import_data), controller::closeImport, height = 455) {
        when (stage) {
            ImportStage.Closed -> Unit
            ImportStage.Select -> {
                Txt("Choose your Spotify export", 18, weight = FontWeight.SemiBold)
                Txt("Select the downloaded ZIP, one or more JSON files, or a folder containing your exports.", muted = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EchoButton("Select files", primary = true, icon = Res.drawable.lucide_upload) { pick(false) }
                    EchoButton("Select folder", icon = Res.drawable.lucide_folder_open) { pick(true) }
                }
            }
            is ImportStage.Reading -> {
                Txt(if (stage.writing) "Saving playback events…" else "Scanning selected files…", 18)
                Txt("${number(stage.records)} records read", muted = true)
                if (stage.target > 0) Meter((stage.records.toDouble() / stage.target).toFloat())
                EchoButton(stringResource(Res.string.cancel), onClick = controller::closeImport)
            }
            is ImportStage.Preview -> {
                ImportScanDetails(stage.scan, prefs)
                if (stage.scan.valid == 0L) Txt("No Spotify playback records were found.", color = Echo.current.error)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EchoButton("Import ${number(stage.scan.valid)} records", primary = true, enabled = stage.scan.valid > 0) {
                        controller.commitImport(stage)
                    }
                    EchoButton("Choose another export", onClick = controller::showImport)
                }
            }
            is ImportStage.Done -> {
                val result = stage.result
                Txt("Import complete", 18, weight = FontWeight.SemiBold)
                ImportScanDetails(result.scan, prefs)
                Txt("${number(result.added)} new · ${number(result.duplicates)} duplicates · ${result.elapsedMs} ms")
                EchoButton("View analytics", primary = true) {
                    controller.closeImport()
                    controller.navigate(Screen.Overview)
                }
            }
            is ImportStage.Failed -> {
                Txt(stage.message, color = Echo.current.error)
                EchoButton("Choose another export", onClick = controller::showImport)
            }
        }
    }
}

@Composable
private fun ImportScanDetails(scan: ImportScan, prefs: Preferences) {
    Txt("${scan.files} JSON files · ${number(scan.records)} records read")
    Txt("${number(scan.invalid)} unsupported or incomplete records · ${scan.malformedFiles} damaged files", muted = true)
    if (scan.malformedFiles > 0) Txt("Only the readable part of a damaged file can be imported.", muted = true)
    val first = scan.first
    val last = scan.last
    if (first != null && last != null) Txt("${stamp(first, prefs)} – ${stamp(last, prefs)}", 13, muted = true)
}

@Composable
internal fun RangeDialog(initial: DateRange, onClose: () -> Unit, apply: (DateRange) -> Unit) {
    var start by remember { mutableStateOf(initial.first?.toString().orEmpty()) }
    var end by remember { mutableStateOf(initial.last?.toString().orEmpty()) }
    val first = runCatching { LocalDate.parse(start) }.getOrNull()
    val last = runCatching { LocalDate.parse(end) }.getOrNull()
    val valid = first != null && last != null && first <= last && first.year in 1900..9998 && last.year in 1900..9998
    EchoDialog("Select a date range", onClose, 340) {
        Txt("Enter inclusive dates in YYYY-MM-DD format.", muted = true)
        EchoField(start, "Start date", Modifier.fillMaxWidth()) { start = it }
        EchoField(end, "End date", Modifier.fillMaxWidth()) { end = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EchoButton("Apply", primary = true, enabled = valid) { apply(DateRange(first, last)) }
            EchoButton(stringResource(Res.string.cancel), onClick = onClose)
        }
    }
}

private data class FlagOption(val label: String, val value: Boolean?)
private val flags = listOf(FlagOption("Any", null), FlagOption("Yes", true), FlagOption("No", false))

@Composable
internal fun FiltersDialog(current: Filters, countries: List<String>, close: () -> Unit, apply: (Filters) -> Unit) {
    var filters by remember { mutableStateOf(current) }
    var duration by remember { mutableStateOf((current.minimumMs / 1000).toString()) }
    val seconds = duration.toLongOrNull()?.takeIf { it in 0..3600 }
    EchoDialog("Playback filters", close, height = 650) {
        FilterRow("Minimum play duration") {
            EchoMenu("Presets", listOf(0, 1, 10, 30, 60), { if (it == 0) "All events" else "At least $it s" }) { duration = it.toString() }
            EchoField(duration, "Seconds", Modifier.width(95.dp)) { duration = it }
        }
        FilterRow("Content") {
            val types = listOf(null) + ContentType.entries
            EchoMenu(filters.type?.name ?: "Any", types, { it?.name ?: "Any" }) { filters = filters.copy(type = it) }
        }
        FilterRow("Country") {
            EchoMenu(filters.country ?: "Any", listOf(null) + countries, { it ?: "Any" }) { filters = filters.copy(country = it) }
        }
        FilterRow(stringResource(Res.string.shuffle_label)) { FlagMenu(filters.shuffle) { filters = filters.copy(shuffle = it) } }
        FilterRow("Skipped") { FlagMenu(filters.skipped) { filters = filters.copy(skipped = it) } }
        FilterRow(stringResource(Res.string.offline_label)) { FlagMenu(filters.offline) { filters = filters.copy(offline = it) } }
        FilterRow("Incognito") { FlagMenu(filters.incognito) { filters = filters.copy(incognito = it) } }
        if (filters.artist != null || filters.track != null || filters.album != null || filters.device != null) {
            EchoButton("Remove catalog and device filters") {
                filters = filters.copy(artist = null, track = null, album = null, device = null)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EchoButton("Apply", primary = true, enabled = seconds != null) { apply(filters.copy(minimumMs = seconds!! * 1000)) }
            EchoButton("Reset") { filters = Filters(); duration = "0" }
            EchoButton(stringResource(Res.string.cancel), onClick = close)
        }
    }
}

@Composable
private fun FlagMenu(current: Boolean?, change: (Boolean?) -> Unit) =
    EchoMenu(flags.first { it.value == current }.label, flags, FlagOption::label) { change(it.value) }

@Composable
internal fun FilterRow(label: String, content: @Composable RowScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 345.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Txt(label, 13, muted = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp), content = content)
            }
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Txt(label, modifier = Modifier.weight(1f))
            content()
        }
    }
}
@Composable
internal fun RestoreDialog(state: RestoreState, controller: AppController) {
    EchoDialog(stringResource(Res.string.restore_title), controller::dismissRestore, 350) {
        when (state) {
            RestoreState.Deleting -> Txt(stringResource(Res.string.recovery_deleting))
            RestoreState.Checking -> Txt(stringResource(Res.string.restore_check))
            RestoreState.Writing -> Txt(stringResource(Res.string.restore_write))
            is RestoreState.Review -> {
                val item = state.candidate
                Fact(stringResource(Res.string.restore_schema), item.version.toString())
                Fact(stringResource(Res.string.chart_playback_events), number(item.events))
                Fact(stringResource(Res.string.restore_batches), number(item.batches))
                Txt(stringResource(Res.string.restore_warning))
                EchoButton(stringResource(Res.string.cancel), onClick = controller::dismissRestore)
                EchoButton(stringResource(Res.string.restore_confirm), primary = true, onClick = controller::confirmRestore)
            }
            else -> {
                Txt(stringResource(when (state) {
                    RestoreState.Busy -> Res.string.restore_busy
                    RestoreState.RollbackUnconfirmed -> Res.string.restore_rollback_unknown
                    RestoreState.Uncertain -> Res.string.restore_uncertain
                    RestoreState.DeleteFailed -> Res.string.recovery_failed
                    RestoreState.Done -> Res.string.restore_done
                    RestoreState.Rejected -> Res.string.restore_rejected
                    RestoreState.RefreshFailed -> Res.string.restore_refresh
                    else -> Res.string.restore_failed
                }))
                EchoButton(stringResource(Res.string.close), onClick = controller::dismissRestore)
            }
        }
    }
}
