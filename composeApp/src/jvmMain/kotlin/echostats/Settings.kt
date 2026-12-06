package echostats

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import echostats.resources.*
import kotlinx.datetime.TimeZone

@Composable
internal fun SettingsPage(state: AppState, controller: AppController, actions: DocumentActions, showSidebar: Boolean) {
    val p = state.preferences
    val library = (state.library as? Load.Data)?.value
    var confirm by remember { mutableStateOf(false) }
    val periodLabels = Period.entries.filter { it != Period.Custom }.associateWith { periodLabel(it) }
    LazyColumn(Modifier.widthIn(max = 880.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(13.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                SectionTitle("Appearance", Res.drawable.lucide_sliders_horizontal)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val inline = maxWidth >= 410.dp
                    FilterRow("Theme") {
                        if (inline) Segments(ThemeMode.entries, p.theme, { it.name }) { controller.preferences(p.copy(theme = it)) }
                        else EchoMenu(p.theme.name, ThemeMode.entries, { it.name }) { controller.preferences(p.copy(theme = it)) }
                    }
                }
                FilterRow("Accent color") { EchoMenu(p.accent.name, Accent.entries, { it.name }) { controller.preferences(p.copy(accent = it)) } }
                FilterRow("Animations") { EchoSwitch("Animations", p.animate) { controller.preferences(p.copy(animate = it)) } }
                FilterRow("Compact layout") { EchoSwitch("Compact layout", p.compact) { controller.preferences(p.copy(compact = it)) } }
                if (showSidebar) FilterRow("Collapse sidebar") { EchoSwitch("Collapse sidebar", p.collapsed) { controller.preferences(p.copy(collapsed = it)) } }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                SectionTitle("Analytics", Res.drawable.lucide_activity)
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
                SectionTitle("Data", Res.drawable.lucide_folder_open)
                Txt("${library?.let { number(it.count) } ?: "—"} playback events in the local database.", muted = true)
                FilterRow("Spotify history") { EchoButton("Import", onClick = controller::showImport) }
                FilterRow("Export the complete history") {
                    EchoButton("Save JSON") { actions.export(Filters()) }
                }
                actions.backup?.let { backup ->
                    FilterRow("Back up the application’s SQLite database") { EchoButton("Save backup", onClick = backup) }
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
                SectionTitle("Privacy", Res.drawable.lucide_settings)
                Txt("Imported records stay in your local database. No account, telemetry, or metadata service is required.")
                Txt("EchoStats $APP_VERSION", 17, weight = FontWeight.SemiBold)
                EchoButton("Repository and documentation") { actions.openLink("https://github.com/XharityS/Resonance") }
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
