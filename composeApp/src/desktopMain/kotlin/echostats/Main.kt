package echostats

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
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
import org.jetbrains.compose.resources.stringResource

private fun databasePath(): Path {
    (System.getProperty("resonance.database") ?: System.getProperty("echostats.database"))?.let { return Path.of(it).toAbsolutePath() }
    val user = Path.of(System.getProperty("user.home"))
    val os = System.getProperty("os.name").lowercase()
    val base = when {
        "win" in os -> System.getenv("LOCALAPPDATA")?.let(Path::of) ?: user.resolve("AppData/Local")
        "mac" in os -> user.resolve("Library/Application Support")
        else -> System.getenv("XDG_DATA_HOME")?.takeIf { Path.of(it).isAbsolute }?.let(Path::of)
            ?: user.resolve(".local/share")
    }
    val current = base.resolve("Resonance/history.db")
    val legacy = base.resolve("EchoStats/history.db") // Compatibility with pre-rename installs.
    return if (java.nio.file.Files.exists(legacy) && java.nio.file.Files.notExists(current)) legacy else current
}

fun main() {
    configureDesktopRuntime()
    languagePrefs.get("language", "").takeIf { it == "en" || it == "ru" }?.let { java.util.Locale.setDefault(java.util.Locale.forLanguageTag(it)) }
    runDesktop()
}

private val languagePrefs by lazy { java.util.prefs.Preferences.userRoot().node("app/resonance") }

private fun runDesktop() = application {
    var controller by remember { mutableStateOf<AppController?>(null) }
    var failure by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        try {
            val store = withContext(Dispatchers.IO) {
                val path = databasePath()
                Files.createDirectories(path.parent)
                openDesktopStore(path)
            }
            controller = AppController(store, scope)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            failure = true
        }
    }
    Window(onCloseRequest = ::exitApplication, title = "Resonance",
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
        EchoTypography {
            val current = controller
            if (current == null) {
                val palette = palette(isSystemInDarkTheme(), Accent.Iris)
                CompositionLocalProvider(Echo provides palette) {
                    Box(Modifier.fillMaxSize().background(palette.background), contentAlignment = Alignment.Center) {
                        Txt(if (failure) "Resonance could not open the local database." else stringResource(Res.string.loading))
                    }
                }
            } else {
                val actions = DocumentActions(
                    language = languagePrefs.get("language", ""),
                    setLanguage = { languagePrefs.put("language", it) },
                    import = { directory ->
                        val files = chooseImport(window, directory)
                        if (files.isNotEmpty()) current.preview(desktopImport(files))
                    },
                    export = { filters, csv ->
                        chooseDestination(window, if (csv) "resonance-history.csv" else "resonance-history.json")?.let { current.export(it, filters, csv) }
                    },
                    restore = {
                        val picker = JFileChooser()
                        if (picker.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) {
                            val file = picker.selectedFile.toPath()
                            current.inspectBackup { Files.newInputStream(file) }
                        }
                    },
                    backup = { chooseDestination(window, "resonance-backup.db")?.let(current::backup) },
                    openLink = { openLink(it, current) }
                )
                EchoApp(current, actions)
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
