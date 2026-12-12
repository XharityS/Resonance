package echostats

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import echostats.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.datetime.TimeZone

@Composable
internal fun SettingsPage(state: AppState, controller: AppController, actions: DocumentActions, showSidebar: Boolean) {
    val p = state.preferences
    val library = (state.library as? Load.Data)?.value
    var deleting by remember { mutableStateOf<Recovery?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val periodLabels = Period.entries.filter { it != Period.Custom }.associateWith { periodLabel(it) }
    LazyColumn(Modifier.widthIn(max = 880.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(13.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                SectionTitle(stringResource(Res.string.appearance_heading), Res.drawable.lucide_sliders_horizontal)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val inline = maxWidth >= 410.dp
                    val modes = listOf(Res.string.theme_auto, Res.string.theme_day, Res.string.theme_night).map { stringResource(it) }
                    FilterRow(stringResource(Res.string.theme_setting)) {
                        if (inline) Segments(ThemeMode.entries, p.theme, { modes[it.ordinal] }) { controller.preferences(p.copy(theme = it)) }
                        else EchoMenu(modes[p.theme.ordinal], ThemeMode.entries, { modes[it.ordinal] }) { controller.preferences(p.copy(theme = it)) }
                    }
                }
                Txt(stringResource(Res.string.accent_setting), muted = true)
                AccentPreview(Echo.current.background.luminance() < .5f, p.accent) { controller.preferences(p.copy(accent = it)) }
                actions.language?.let { initial ->
                    val languages = mapOf("" to stringResource(Res.string.theme_auto), "en" to "English", "ru" to "Русский")
                    var selected by remember(initial) { mutableStateOf(initial) }
                    FilterRow(stringResource(Res.string.language_setting)) {
                        EchoMenu(languages[selected] ?: selected, languages.keys.toList(), languages::getValue) {
                            actions.setLanguage(it)
                            selected = it
                        }
                    }
                    if (selected != initial) Txt(stringResource(Res.string.language_notice), 12, muted = true)
                }
                FilterRow(stringResource(Res.string.animate_setting)) { EchoSwitch(stringResource(Res.string.animate_setting), p.animate) { controller.preferences(p.copy(animate = it)) } }
                FilterRow(stringResource(Res.string.compact_setting)) { EchoSwitch(stringResource(Res.string.compact_setting), p.compact) { controller.preferences(p.copy(compact = it)) } }
                if (showSidebar) FilterRow(stringResource(Res.string.collapse_setting)) { EchoSwitch(stringResource(Res.string.collapse_setting), p.collapsed) { controller.preferences(p.copy(collapsed = it)) } }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                SectionTitle(stringResource(Res.string.analytics_title), Res.drawable.lucide_activity)
                val zones = remember { listOf("System", "UTC") + (TimeZone.availableZoneIds - "UTC").sorted() }
                FilterRow(stringResource(Res.string.zone_setting)) { EchoMenu(p.zone, zones, { it }) { controller.preferences(p.copy(zone = it)) } }
                FilterRow(stringResource(Res.string.gap_setting)) {
                    EchoMenu("${p.gapMinutes} min", listOf(5L, 10L, 15L, 30L, 45L, 60L, 90L, 120L), { "$it min" }) {
                        controller.preferences(p.copy(gapMinutes = it))
                    }
                }
                FilterRow(stringResource(Res.string.minimum_setting)) {
                    EchoMenu("${p.minimumMs / 1000} s", listOf(0L, 1L, 10L, 30L, 60L), { "$it s" }) {
                        controller.preferences(p.copy(minimumMs = it * 1000))
                    }
                }
                FilterRow(stringResource(Res.string.period_setting)) {
                    EchoMenu(periodLabels.getValue(p.defaultPeriod), periodLabels.keys.toList(), periodLabels::getValue) {
                        controller.preferences(p.copy(defaultPeriod = it))
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                SectionTitle(stringResource(Res.string.data_title), Res.drawable.lucide_folder_open)
                Txt(stringResource(Res.string.local_count, library?.let { number(it.count) } ?: "—"), muted = true)
                FilterRow(stringResource(Res.string.history_source)) { EchoButton(stringResource(Res.string.import_action), onClick = controller::showImport) }
                var inspect by remember { mutableStateOf(false) }
                EchoButton(stringResource(Res.string.quality), selected = inspect) { inspect = !inspect }
                if (inspect) when (val coverage = loadData(state.revision) { controller.coverage() }) {
                    Load.Loading -> Loading()
                    is Load.Failed -> Failure(coverage.message)
                    is Load.Data -> with(coverage.value) {
                        if (count > 0) {
                            Txt("${stamp(first, p)} – ${stamp(last, p)}", 13)
                            Fact(stringResource(Res.string.qualified), number(qualified))
                            for ((label, n) in listOf(Res.string.quality_titles to titles, Res.string.quality_artists to artists,
                                Res.string.quality_albums to albums, Res.string.quality_links to links,
                                Res.string.quality_skip to skip, Res.string.quality_shuffle to shuffle)) {
                                Fact(stringResource(label), "${number(n)} · ${percent(ratio(n, count))}")
                            }
                        }
                    }
                }
                FilterRow(stringResource(Res.string.export_all)) {
                    EchoButton(stringResource(Res.string.save_json)) { actions.export(Filters(), false) }
                }
                if (actions.restore != null) EchoButton(stringResource(Res.string.restore_title), onClick = actions.restore)
                else Txt(stringResource(Res.string.restore_unavailable), muted = true)
                Txt(stringResource(Res.string.recovery_heading), weight = FontWeight.SemiBold)
                if (state.recoveryIssue) Txt(stringResource(Res.string.recovery_issue))
                for (item in state.recoveries) {
                    Txt("${stamp(item.modified, p)} · ${number(item.bytes)} B", 13)
                    if (actions.restore != null) EchoButton(stringResource(Res.string.recovery_review)) {
                        controller.inspectBackup(item) { java.nio.file.Files.newInputStream(item.file, java.nio.file.LinkOption.NOFOLLOW_LINKS) }
                    }
                    EchoButton(stringResource(Res.string.recovery_delete)) { deleting = item }
                }
                actions.backup?.let { backup ->
                    FilterRow(stringResource(Res.string.backup_setting)) { EchoButton(stringResource(Res.string.save_copy), onClick = backup) }
                }
                FilterRow(stringResource(Res.string.refresh_setting)) { EchoButton(stringResource(Res.string.recalculate_action), onClick = controller::recalculate) }
                FilterRow(stringResource(Res.string.delete_setting)) {
                    EchoButton(stringResource(Res.string.delete_action), enabled = (library?.count ?: 0L) > 0) { confirm = true }
                }
                val batches = library?.batches.orEmpty()
                if (batches.isNotEmpty()) {
                    Txt(stringResource(Res.string.recent_imports), 16, weight = FontWeight.SemiBold)
                    batches.take(20).forEach {
                        Txt("${stamp(it.imported_at, p)} · ${number(it.added)} new / ${number(it.records)} read", muted = true)
                        Txt(stringResource(Res.string.quality_batch, number(it.files), number(it.invalid), number(it.malformed_files)), 12, muted = true)
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                SectionTitle(stringResource(Res.string.privacy_title), Res.drawable.lucide_settings)
                Txt(stringResource(Res.string.privacy_note))
                Txt("Resonance $APP_VERSION", 17, weight = FontWeight.SemiBold)
                EchoButton(stringResource(Res.string.repo_link)) { actions.openLink("https://github.com/XharityS/Resonance") }
            }
        }
    }
    deleting?.let { item ->
        EchoDialog(stringResource(Res.string.recovery_delete), { deleting = null }, 320) {
            Txt("${stamp(item.modified, p)} · ${number(item.bytes)} B")
            Txt(stringResource(Res.string.recovery_confirm))
            EchoButton(stringResource(Res.string.cancel)) { deleting = null }
            EchoButton(stringResource(Res.string.recovery_delete), primary = true) {
                deleting = null
                controller.deleteRecovery(item)
            }
        }
    }
    if (confirm) EchoDialog(stringResource(Res.string.clear_question), { confirm = false }, 350) {
        Txt(stringResource(Res.string.clear_note))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EchoButton(stringResource(Res.string.clear_action), primary = true) { confirm = false; controller.clear() }
            EchoButton(stringResource(Res.string.abort_action)) { confirm = false }
        }
    }
}
