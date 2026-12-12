package echostats

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import echostats.resources.*
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource

internal data class DocumentActions(
    val import: (directory: Boolean) -> Unit,
    val export: (Filters, Boolean) -> Unit,
    val backup: (() -> Unit)?,
    val restore: (() -> Unit)?,
    val language: String?,
    val setLanguage: (String) -> Unit,
    val openLink: (String) -> Unit
)

@Composable
internal fun screenLabel(screen: Screen): String = stringResource(when (screen) {
    Screen.Overview -> Res.string.overview
    Screen.Artists -> Res.string.artists
    Screen.Tracks -> Res.string.tracks
    Screen.Albums -> Res.string.albums
    Screen.Calendar -> Res.string.calendar_title
    Screen.Activity -> Res.string.activity
    Screen.Patterns -> Res.string.patterns
    Screen.Discovery -> Res.string.discovery
    Screen.Sessions -> Res.string.sessions
    Screen.Devices -> Res.string.devices
    Screen.Compare -> Res.string.compare
    Screen.History -> Res.string.history
    Screen.Wrapped -> Res.string.wrapped
    Screen.Settings -> Res.string.settings
})

internal val Screen.icon get() = when (this) {
    Screen.Overview -> Res.drawable.lucide_layout_dashboard
    Screen.Artists -> Res.drawable.lucide_users_round
    Screen.Tracks -> Res.drawable.lucide_music
    Screen.Albums -> Res.drawable.lucide_album
    Screen.Calendar -> Res.drawable.lucide_calendar_days
    Screen.Activity -> Res.drawable.lucide_activity
    Screen.Patterns -> Res.drawable.lucide_audio_waveform
    Screen.Discovery -> Res.drawable.lucide_compass
    Screen.Sessions -> Res.drawable.lucide_clock_3
    Screen.Devices -> Res.drawable.lucide_monitor_smartphone
    Screen.Compare -> Res.drawable.lucide_arrow_left_right
    Screen.History -> Res.drawable.lucide_history
    Screen.Wrapped -> Res.drawable.lucide_sparkles
    Screen.Settings -> Res.drawable.lucide_settings
}

@Composable
internal fun periodLabel(period: Period): String = when (period) {
    Period.AllTime -> stringResource(Res.string.all_time)
    Period.Today -> "Today"
    Period.Yesterday -> "Yesterday"
    Period.Last7 -> "Last 7 days"
    Period.Last30 -> "Last 30 days"
    Period.Last90 -> "Last 90 days"
    Period.ThisMonth -> "This month"
    Period.LastMonth -> "Last month"
    Period.ThisYear -> "This year"
    Period.LastYear -> "Last year"
    Period.Custom -> "Custom range"
}

internal fun DateRange.label() = if (first == null && last == null) "All time" else "${first ?: "Beginning"} – ${last ?: "Today"}"

@Composable
internal fun EchoApp(
    controller: AppController,
    actions: DocumentActions,
    mobile: Boolean = false,
    modifier: Modifier = Modifier
) {
    val state by controller.state.collectAsState()
    val prefs = state.preferences
    val isDark = prefs.theme == ThemeMode.Dark || prefs.theme == ThemeMode.System && isSystemInDarkTheme()
    val colors = palette(isDark, prefs.accent)
    var showNavigation by remember { mutableStateOf(false) }
    var editPeriod by remember { mutableStateOf(false) }
    var editFilters by remember { mutableStateOf(false) }
    val library = (state.library as? Load.Data)?.value
    CompositionLocalProvider(Echo provides colors, Motion provides prefs.animate) {
        BoxWithConstraints(Modifier.fillMaxSize().background(colors.background).then(modifier)) {
            val narrow = maxWidth < 620.dp
            val automaticRail = maxWidth < 1040.dp || (mobile && maxWidth < 1180.dp)
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    if (!narrow) Sidebar(
                        state, controller, collapsed = automaticRail || prefs.collapsed,
                        showCollapse = !automaticRail
                    )
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                        Column(Modifier.widthIn(max = 2240.dp).fillMaxSize().padding(horizontal = if (narrow) 14.dp else 26.dp)) {
                            Column(Modifier.fillMaxWidth().padding(top = if (prefs.compact) 12.dp else 22.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                val periodTools: @Composable () -> Unit = {
                                    if (library != null && library.count > 0 && state.route.screen != Screen.Settings) {
                                        PeriodTools(state, controller, { editPeriod = true }, { editFilters = true })
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (state.routes.size > 1) EchoButton(
                                        stringResource(Res.string.back), icon = Res.drawable.lucide_arrow_left,
                                        iconOnly = true, onClick = controller::back
                                    )
                                    Txt(state.route.entity?.name ?: screenLabel(state.route.screen), if (narrow) 26 else 40,
                                        Modifier.weight(1f), weight = FontWeight.SemiBold, lines = if (narrow) 2 else 1)
                                    if (!automaticRail) periodTools()
                                    EchoButton(stringResource(Res.string.import_data), primary = true,
                                        icon = Res.drawable.lucide_upload, iconOnly = narrow,
                                        enabled = state.importing == ImportStage.Closed, onClick = controller::showImport)
                                }
                                if (automaticRail) periodTools()
                            }
                            val notice = state.message
                            if (notice != null) {
                                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp))
                                    .background(colors.accentSurface).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Txt(notice, modifier = Modifier.weight(1f))
                                    EchoButton(stringResource(Res.string.close), icon = Res.drawable.lucide_x, iconOnly = true) {
                                        controller.message(null)
                                    }
                                }
                            }
                            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                                val wide = maxWidth >= 820.dp
                                EchoEntrance(state.route.copy(day = null), Modifier.fillMaxSize()) {
                                    when {
                                        state.route.screen == Screen.Settings -> SettingsPage(state, controller, actions, showSidebar = !automaticRail)
                                        state.library is Load.Failed -> Failure((state.library as Load.Failed).message)
                                        library == null -> Loading()
                                        library.count == 0L -> Onboarding(controller, actions.openLink)
                                        state.route.screen == Screen.History -> HistoryScreen(state, controller, actions.export)
                                        state.route.screen == Screen.Calendar -> CalendarScreen(state, controller, wide)
                                        state.route.screen == Screen.Compare -> CompareScreen(state, controller)
                                        else -> AnalysisScreen(state, controller, wide)
                                    }
                                }
                            }
                        }
                    }
                }
                if (narrow) BottomNavigation(state.route.screen, controller::navigate) { showNavigation = true }
            }
        }
        if (showNavigation) EchoDialog(stringResource(Res.string.navigation), { showNavigation = false }) {
            val groups = listOf("Library" to listOf(Screen.Artists, Screen.Tracks, Screen.Albums),
                "Analytics" to listOf(Screen.Calendar, Screen.Activity, Screen.Patterns, Screen.Discovery, Screen.Sessions, Screen.Devices, Screen.Compare),
                "Report" to listOf(Screen.Wrapped))
            groups.forEach { (title, screens) ->
                Txt(title, 14, muted = true, weight = FontWeight.SemiBold)
                screens.forEach { screen ->
                    EchoButton(screenLabel(screen), Modifier.fillMaxWidth(), icon = screen.icon, selected = screen == state.route.screen) {
                        showNavigation = false
                        controller.navigate(screen)
                    }
                }
            }
        }
        state.restore?.let { RestoreDialog(it, controller) }
        if (state.importing != ImportStage.Closed) ImportWizard(state.importing, controller, actions.import, prefs)
        if (editPeriod) RangeDialog(state.dateRange, { editPeriod = false }) {
            controller.custom(it)
            editPeriod = false
        }
        if (editFilters) FiltersDialog(state.filters, library?.countries.orEmpty(), { editFilters = false }) {
            controller.filters(it)
            editFilters = false
        }
    }
}

@Composable
private fun PeriodTools(state: AppState, controller: AppController, editPeriod: () -> Unit, editFilters: () -> Unit) {
    val compare = state.route.screen == Screen.Compare
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        if (!compare) {
            val labels = Period.entries.associateWith { periodLabel(it) }
            val label = if (state.period == Period.Custom) state.customRange.label() else labels.getValue(state.period)
            EchoMenu(label, Period.entries, labels::getValue, icon = Res.drawable.lucide_calendar_days,
                shape = EchoShape.segment(0, 1)) { if (it == Period.Custom) editPeriod() else controller.period(it) }
        }
        EchoButton(stringResource(Res.string.filters), icon = Res.drawable.lucide_sliders_horizontal,
            selected = state.filters != Filters(), shape = if (compare) EchoShape.pill else EchoShape.segment(1, 1),
            onClick = editFilters)
    }
}

@Composable
private fun Onboarding(controller: AppController, openLink: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val wide = maxWidth >= 740.dp
        Column(Modifier.widthIn(max = 1040.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
            Bento(wide, 1.25f, first = { space ->
                Column(space.clip(EchoShape.hero).background(Echo.current.stage).padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    LucideIcon(Res.drawable.lucide_audio_lines, size = 38.dp, color = Echo.current.signal)
                    Txt(stringResource(Res.string.onboarding_title), if (wide) 48 else 36,
                        weight = FontWeight.Medium, color = Echo.current.onStage)
                    Txt(stringResource(Res.string.onboarding_message), 16, color = Echo.current.onStage)
                    EchoButton(stringResource(Res.string.import_data), icon = Res.drawable.lucide_upload, onClick = controller::showImport)
                }
            }, second = { space ->
                Card(space) {
                    SectionTitle("Get your history", Res.drawable.lucide_folder_open)
                    Txt("In Spotify’s privacy settings, request Extended streaming history. When your export arrives, select the ZIP or the JSON files.", 15)
                    EchoButton(stringResource(Res.string.request_spotify), trailingIcon = Res.drawable.lucide_external_link) {
                        openLink("https://www.spotify.com/account/privacy/")
                    }
                }
            })
        }
    }
}

internal fun stamp(ms: Long, prefs: Preferences): String {
    val locale = java.util.Locale.getDefault()
    return java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM)
        .withLocale(locale).withZone(java.time.ZoneId.of(prefs.timeZone.id))
        .format(java.time.Instant.ofEpochMilli(ms))
}

@Composable
internal fun <T> loadData(vararg keys: Any?, load: suspend () -> T): Load<T> {
    // produceState retains its previous value until the next effect runs.
    // A changed selection must never render with the previous selection's data.
    val result = remember(*keys) { mutableStateOf<Load<T>>(Load.Loading) }
    LaunchedEffect(result) {
        try {
            result.value = Load.Data(load())
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            result.value = Load.Failed("Could not load this selection from the local database.")
        }
    }
    return result.value
}
