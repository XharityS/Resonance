package echostats

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.awt.Window
import kotlinx.datetime.TimeZone

@Composable
internal fun SettingsPage(state: AppState, controller: AppController, window: Window) {
    val p = state.preferences
    val library = (state.library as? Load.Data)?.value
    var confirm by remember { mutableStateOf(false) }
    val periodLabels = Period.entries.filter { it != Period.Custom }.associateWith { periodLabel(it) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(13.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Txt("Appearance", 21, weight = FontWeight.SemiBold)
                FilterRow("Theme") { EchoMenu(p.theme.name, ThemeMode.entries, { it.name }) { controller.preferences(p.copy(theme = it)) } }
                FilterRow("Accent color") { EchoMenu(p.accent.name, Accent.entries, { it.name }) { controller.preferences(p.copy(accent = it)) } }
                FilterRow("Animations") { EchoButton(if (p.animate) "On" else "Off") { controller.preferences(p.copy(animate = !p.animate)) } }
                FilterRow("Layout density") { EchoButton(if (p.compact) "Compact" else "Comfortable") { controller.preferences(p.copy(compact = !p.compact)) } }
                FilterRow("Sidebar") { EchoButton(if (p.collapsed) "Collapsed" else "Expanded") { controller.preferences(p.copy(collapsed = !p.collapsed)) } }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Txt("Analytics", 21, weight = FontWeight.SemiBold)
                val zones = remember { listOf("System", "UTC") + (TimeZone.availableZoneIds - "UTC").sorted() }
                FilterRow("Time zone") { EchoMenu(p.zone, zones, { it }) { controller.preferences(p.copy(zone = it)) } }
                FilterRow("Session inactivity") {
                    EchoMenu("${p.gapMinutes} min", listOf(5L, 10L, 15L, 30L, 45L, 60L, 90L, 120L), { "$it min" }) {
                        controller.preferences(p.copy(gapMinutes = it))
                    }
                }
                FilterRow("Default minimum duration") {
                    EchoMenu("${p.minimumMs / 1000} s", listOf(0L, 1L, 10L, 30L, 60L), { "$it s" }) {
                        controller.preferences(p.copy(minimumMs = it * 1000))
                    }
                }
                FilterRow("Default period") {
                    EchoMenu(periodLabels.getValue(p.defaultPeriod), periodLabels.keys.toList(), periodLabels::getValue) {
                        controller.preferences(p.copy(defaultPeriod = it))
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Txt("Data", 21, weight = FontWeight.SemiBold)
                Txt("${library?.let { number(it.count) } ?: "—"} playback events in the local database.", muted = true)
                FilterRow("Spotify history") { EchoButton("Import", onClick = controller::showImport) }
                FilterRow("Export the complete history") {
                    EchoButton("Save JSON") { chooseDestination(window, "echostats-history.json")?.let { controller.export(it, Filters()) } }
                }
                FilterRow("Back up the application’s SQLite database") {
                    EchoButton("Save backup") { chooseDestination(window, "echostats-backup.db")?.let(controller::backup) }
                }
                FilterRow("Refresh analytics") { EchoButton("Recalculate", onClick = controller::recalculate) }
                FilterRow("Permanently remove listening history") {
                    EchoButton("Clear history", enabled = (library?.count ?: 0L) > 0) { confirm = true }
                }
                val batches = library?.batches.orEmpty()
                if (batches.isNotEmpty()) {
                    Txt("Recent imports", 16, weight = FontWeight.SemiBold)
                    batches.take(20).forEach {
                        Txt("${stamp(it.imported_at, p)} · ${number(it.added)} new / ${number(it.records)} read", muted = true)
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Txt("Privacy", 21, weight = FontWeight.SemiBold)
                Txt("Imported records stay in your local database. No account, telemetry, or metadata service is required.")
                Txt("About EchoStats 0.1.2", 17, weight = FontWeight.SemiBold)
                EchoButton("Repository and documentation") { openLink("https://github.com/XharityS/Resonance", controller) }
            }
        }
    }
    if (confirm) EchoDialog("Clear listening history?", { confirm = false }, 250) {
        Txt("This permanently removes imported events and import history from this database.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EchoButton("Clear all history", primary = true) { confirm = false; controller.clear() }
            EchoButton("Cancel") { confirm = false }
        }
    }
}
