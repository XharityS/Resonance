package echostats

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.foundation.shape.RoundedCornerShape
import echostats.resources.*
import java.awt.Desktop
import java.awt.Window as AwtWindow
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

private fun databasePath(): Path {
    System.getProperty("echostats.database")?.let { return Path.of(it).toAbsolutePath() }
    val user = Path.of(System.getProperty("user.home"))
    val os = System.getProperty("os.name").lowercase()
    val base = when {
        "win" in os -> System.getenv("LOCALAPPDATA")?.let(Path::of) ?: user.resolve("AppData/Local")
        "mac" in os -> user.resolve("Library/Application Support")
        else -> System.getenv("XDG_DATA_HOME")?.takeIf { Path.of(it).isAbsolute }?.let(Path::of)
            ?: user.resolve(".local/share")
    }
    return base.resolve("EchoStats/history.db")
}

fun main() {
    configureDesktopRenderer()
    runDesktop()
}

private fun runDesktop() = application {
    var controller by remember { mutableStateOf<AppController?>(null) }
    var failure by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        try {
            val store = withContext(Dispatchers.IO) {
                val path = databasePath()
                Files.createDirectories(path.parent)
                Store(path)
            }
            controller = AppController(store, scope)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            failure = true
        }
    }
    Window(onCloseRequest = ::exitApplication, title = "EchoStats",
        state = rememberWindowState(width = 1320.dp, height = 870.dp),
        onPreviewKeyEvent = { event ->
            val current = controller
            if (event.type == KeyEventType.KeyDown && current != null) {
                when {
                    (event.isCtrlPressed || event.isMetaPressed) && event.key == Key.O -> {
                        if (current.state.value.importing == ImportStage.Closed) current.showImport()
                        true
                    }
                    event.isAltPressed && event.key == Key.DirectionLeft -> { current.back(); true }
                    else -> false
                }
            } else false
        }) {
        RedrawOnWaylandResize(window)
        EchoTypography {
            val current = controller
            if (current == null) {
                val palette = palette(isSystemInDarkTheme(), Accent.Iris)
                CompositionLocalProvider(Echo provides palette) {
                    Box(Modifier.fillMaxSize().background(palette.background), contentAlignment = Alignment.Center) {
                        Txt(if (failure) "EchoStats could not open the local database." else stringResource(Res.string.loading))
                    }
                }
            } else EchoApp(current, window)
        }
    }
}

@Composable
internal fun screenLabel(screen: Screen): String = stringResource(when (screen) {
    Screen.Overview -> Res.string.overview
    Screen.Artists -> Res.string.artists
    Screen.Tracks -> Res.string.tracks
    Screen.Albums -> Res.string.albums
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

private val Screen.icon get() = when (this) {
    Screen.Overview -> Res.drawable.lucide_layout_dashboard
    Screen.Artists -> Res.drawable.lucide_users_round
    Screen.Tracks -> Res.drawable.lucide_music
    Screen.Albums -> Res.drawable.lucide_album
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
private fun EchoApp(controller: AppController, window: AwtWindow) {
    val state by controller.state.collectAsState()
    val prefs = state.preferences
    val isDark = prefs.theme == ThemeMode.Dark || prefs.theme == ThemeMode.System && isSystemInDarkTheme()
    val colors = palette(isDark, prefs.accent)
    var editPeriod by remember { mutableStateOf(false) }
    var editFilters by remember { mutableStateOf(false) }
    val library = (state.library as? Load.Data)?.value
    CompositionLocalProvider(Echo provides colors, Motion provides prefs.animate) {
        BoxWithConstraints(Modifier.fillMaxSize().background(colors.background)) {
            val narrow = maxWidth < 690.dp
            val automaticRail = maxWidth < 990.dp
            Row(Modifier.fillMaxSize()) {
                if (!narrow) Sidebar(
                    state, controller, collapsed = automaticRail || prefs.collapsed,
                    showCollapse = !automaticRail
                )
                Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = if (narrow) 16.dp else 30.dp)) {
                    Column(Modifier.fillMaxWidth().padding(top = if (prefs.compact) 12.dp else 22.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (narrow) {
                            val labels = Screen.entries.associateWith { screenLabel(it) }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EchoLogo(Modifier.size(32.dp))
                                Txt("EchoStats", 16, Modifier.weight(1f), weight = FontWeight.SemiBold)
                                EchoMenu(stringResource(Res.string.navigation), Screen.entries, labels::getValue,
                                    icon = Res.drawable.lucide_menu, onPick = controller::navigate)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.routes.size > 1) EchoButton(
                                stringResource(Res.string.back), icon = Res.drawable.lucide_arrow_left,
                                iconOnly = narrow, onClick = controller::back
                            )
                            Txt(state.route.entity?.name ?: screenLabel(state.route.screen), if (narrow) 26 else 34,
                                Modifier.weight(1f), weight = FontWeight.SemiBold, lines = 1)
                            EchoButton(stringResource(Res.string.import_data), primary = true,
                                icon = Res.drawable.lucide_upload, iconOnly = narrow,
                                enabled = state.importing == ImportStage.Closed, onClick = controller::showImport)
                        }
                        if (library != null && library.count > 0 && state.route.screen != Screen.Settings) {
                            val labels = Period.entries.associateWith { periodLabel(it) }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.route.screen != Screen.Compare) {
                                    val period = if (state.period == Period.Custom) state.customRange.label() else labels.getValue(state.period)
                                    EchoMenu(period, Period.entries, labels::getValue, icon = Res.drawable.lucide_calendar_days) {
                                        if (it == Period.Custom) editPeriod = true else controller.period(it)
                                    }
                                }
                                EchoButton(stringResource(Res.string.filters), icon = Res.drawable.lucide_sliders_horizontal,
                                    selected = state.filters != Filters()) { editFilters = true }
                            }
                        }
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
                        EchoEntrance(state.route, Modifier.fillMaxSize()) {
                            when {
                                state.route.screen == Screen.Settings -> SettingsPage(state, controller, window)
                                state.library is Load.Failed -> Failure((state.library as Load.Failed).message)
                                library == null -> Loading()
                                library.count == 0L -> Onboarding(controller)
                                state.route.screen == Screen.History -> HistoryScreen(state, controller, window)
                                state.route.screen == Screen.Compare -> CompareScreen(state, controller)
                                else -> AnalysisScreen(state, controller, wide)
                            }
                        }
                    }
                }
            }
        }
        if (state.importing != ImportStage.Closed) ImportWizard(state.importing, controller, window, prefs)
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
private fun Sidebar(state: AppState, controller: AppController, collapsed: Boolean, showCollapse: Boolean) {
    var libraryOpen by remember { mutableStateOf(true) }
    var analyticsOpen by remember { mutableStateOf(true) }
    Column(
        Modifier.width(if (collapsed) 72.dp else 222.dp).fillMaxHeight().background(Echo.current.surface)
            .verticalScroll(rememberScrollState()).padding(horizontal = if (collapsed) 10.dp else 14.dp, vertical = 23.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 19.dp, start = if (collapsed) 0.dp else 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp, if (collapsed) Alignment.CenterHorizontally else Alignment.Start)) {
            EchoLogo()
            if (!collapsed) Txt("EchoStats", 22, weight = FontWeight.SemiBold)
        }
        NavItem(Screen.Overview, state, collapsed, controller)
        if (!collapsed) NavGroup(stringResource(Res.string.library_group), libraryOpen) { libraryOpen = !libraryOpen }
        if (libraryOpen || collapsed) {
            for (screen in listOf(Screen.Artists, Screen.Tracks, Screen.Albums)) {
                NavItem(screen, state, collapsed, controller)
            }
        }
        if (!collapsed) NavGroup(stringResource(Res.string.analytics_group), analyticsOpen) { analyticsOpen = !analyticsOpen }
        if (analyticsOpen || collapsed) {
            for (screen in listOf(Screen.Activity, Screen.Patterns, Screen.Discovery, Screen.Sessions, Screen.Devices, Screen.Compare)) {
                NavItem(screen, state, collapsed, controller)
            }
        }
        Spacer(Modifier.height(9.dp))
        for (screen in listOf(Screen.History, Screen.Wrapped, Screen.Settings)) {
            NavItem(screen, state, collapsed, controller)
        }
        if (showCollapse) {
            Spacer(Modifier.height(12.dp))
            EchoButton(
                stringResource(if (collapsed) Res.string.expand_sidebar else Res.string.collapse_sidebar),
                Modifier.fillMaxWidth(),
                icon = if (collapsed) Res.drawable.lucide_panel_left_open else Res.drawable.lucide_panel_left_close,
                iconOnly = collapsed
            ) { controller.preferences(state.preferences.copy(collapsed = !collapsed)) }
        }
    }
}

@Composable
private fun NavGroup(title: String, open: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(10.dp))
        .clickable(role = Role.Button, onClick = toggle).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Txt(title, 11, muted = true, weight = FontWeight.SemiBold)
        LucideIcon(if (open) Res.drawable.lucide_chevron_up else Res.drawable.lucide_chevron_down, size = 14.dp)
    }
}

@Composable
private fun NavItem(screen: Screen, state: AppState, collapsed: Boolean, controller: AppController) {
    val selected = state.route.screen == screen
    val colors = Echo.current
    val label = screenLabel(screen)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val background by animateColorAsState(
        when {
            selected -> colors.accentSurface
            hovered -> colors.secondary
            else -> Color.Transparent
        }, animationSpec = if (Motion.current) tween(170) else snap(), label = "navigation highlight"
    )
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().height(40.dp).clip(shape).background(background)
        .then(if (focused) Modifier.border(2.dp, colors.accent, shape) else Modifier)
        .then(if (collapsed) Modifier.semantics { contentDescription = label } else Modifier)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button) { controller.navigate(screen) }
        .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, if (collapsed) Alignment.CenterHorizontally else Alignment.Start)) {
        LucideIcon(screen.icon, color = if (selected) colors.accent else colors.muted)
        if (!collapsed) Txt(label, 14, color = if (selected) colors.accent else colors.text,
            weight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun Onboarding(controller: AppController) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Card(Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(rememberScrollState()), hero = true) {
            EchoLogo(Modifier.size(58.dp))
            Spacer(Modifier.height(4.dp))
            Txt(stringResource(Res.string.onboarding_title), 38, weight = FontWeight.SemiBold)
            Txt(stringResource(Res.string.onboarding_message), 16, muted = true)
            Spacer(Modifier.height(9.dp))
            Txt("In Spotify’s privacy settings, request Extended streaming history. When your export arrives, select the ZIP or the JSON files.", 14)
            Spacer(Modifier.height(5.dp))
            EchoButton(stringResource(Res.string.import_data), primary = true, icon = Res.drawable.lucide_upload,
                onClick = controller::showImport)
            EchoButton(stringResource(Res.string.request_spotify), trailingIcon = Res.drawable.lucide_external_link) {
                openLink("https://www.spotify.com/account/privacy/", controller)
            }
        }
    }
}

internal fun openLink(url: String, controller: AppController) {
    runCatching { Desktop.getDesktop().browse(URI(url)) }.onFailure { controller.message(url) }
}

internal fun chooseImport(window: AwtWindow, directory: Boolean): List<Path> {
    val picker = JFileChooser().apply {
        dialogTitle = if (directory) "Select a folder with Spotify history" else "Select Spotify ZIP or JSON files"
        fileSelectionMode = if (directory) JFileChooser.DIRECTORIES_ONLY else JFileChooser.FILES_ONLY
        isMultiSelectionEnabled = !directory
        if (!directory) fileFilter = FileNameExtensionFilter("Spotify export (ZIP, JSON)", "zip", "json")
    }
    if (picker.showOpenDialog(window) != JFileChooser.APPROVE_OPTION) return emptyList()
    return if (directory) listOf(picker.selectedFile.toPath()) else picker.selectedFiles.map { it.toPath() }
}

internal fun chooseDestination(window: AwtWindow, filename: String): Path? {
    val picker = JFileChooser().apply { selectedFile = java.io.File(filename) }
    if (picker.showSaveDialog(window) != JFileChooser.APPROVE_OPTION) return null
    if (picker.selectedFile.exists()) {
        val response = javax.swing.JOptionPane.showConfirmDialog(window, "Replace this file?", "Confirm export",
            javax.swing.JOptionPane.YES_NO_OPTION)
        if (response != javax.swing.JOptionPane.YES_OPTION) return null
    }
    return picker.selectedFile.toPath()
}

internal fun stamp(ms: Long, prefs: Preferences): String {
    val locale = java.util.Locale.getDefault()
    return java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM)
        .withLocale(locale).withZone(java.time.ZoneId.of(prefs.timeZone.id))
        .format(java.time.Instant.ofEpochMilli(ms))
}

@Composable
internal fun Loading() = Card(Modifier.fillMaxWidth()) {
    Txt(stringResource(Res.string.loading), muted = true)
}

@Composable
internal fun Failure(message: String) = Card(Modifier.fillMaxWidth()) {
    Txt(message, color = Echo.current.error)
}

@Composable
internal fun Empty() = Card(Modifier.fillMaxWidth()) {
    Txt(stringResource(Res.string.empty), muted = true)
}

@Composable
internal fun <T> loadData(vararg keys: Any?, load: suspend () -> T): Load<T> {
    val result = produceState<Load<T>>(Load.Loading, *keys) {
        value = Load.Loading
        try {
            value = Load.Data(load())
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            value = Load.Failed("Could not load this selection from the local database.")
        }
    }
    return result.value
}
