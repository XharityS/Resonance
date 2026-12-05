package echostats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import echostats.resources.*
import java.awt.Window
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun EchoDialog(
    title: String, onClose: () -> Unit, height: Int = 480,
    content: @Composable ColumnScope.() -> Unit
) {
    DialogWindow(onCloseRequest = onClose, title = title, state = rememberDialogState(width = 560.dp, height = height.dp)) {
        Card(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Txt(title, 24, weight = FontWeight.SemiBold)
                content()
            }
        }
    }
}

@Composable
internal fun ImportWizard(stage: ImportStage, controller: AppController, window: Window, prefs: Preferences) {
    EchoDialog(stringResource(Res.string.import_data), controller::closeImport, height = 455) {
        when (stage) {
            ImportStage.Closed -> Unit
            ImportStage.Select -> {
                Txt("Choose your Spotify export", 18, weight = FontWeight.SemiBold)
                Txt("Select the downloaded ZIP, one or more JSON files, or a folder containing your exports.", muted = true)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    EchoButton("Select files", primary = true, icon = Res.drawable.lucide_upload) { controller.preview(chooseImport(window, false)) }
                    EchoButton("Select folder", icon = Res.drawable.lucide_folder_open) { controller.preview(chooseImport(window, true)) }
                }
            }
            is ImportStage.Reading -> {
                Txt(if (stage.writing) "Saving playback events…" else "Scanning selected files…", 18)
                Txt("${number(stage.records)} records read", muted = true)
                val colors = Echo.current
                if (stage.target > 0) {
                    val progress = (stage.records.toDouble() / stage.target).coerceIn(0.0, 1.0).toFloat()
                    Canvas(Modifier.fillMaxWidth().height(9.dp)) {
                        drawRoundRect(colors.secondary, cornerRadius = CornerRadius(10f))
                        drawRoundRect(colors.accent, size = Size(size.width * progress, size.height), cornerRadius = CornerRadius(10f))
                    }
                }
                EchoButton(stringResource(Res.string.cancel), onClick = controller::closeImport)
            }
            is ImportStage.Preview -> {
                ImportScanDetails(stage.scan, prefs)
                if (stage.scan.valid == 0L) Txt("No Spotify playback records were found.", color = Echo.current.error)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        FilterRow("Shuffle") { FlagMenu(filters.shuffle) { filters = filters.copy(shuffle = it) } }
        FilterRow("Skipped") { FlagMenu(filters.skipped) { filters = filters.copy(skipped = it) } }
        FilterRow("Offline") { FlagMenu(filters.offline) { filters = filters.copy(offline = it) } }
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
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Txt(label, modifier = Modifier.weight(1f))
        content()
    }
}
