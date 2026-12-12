package echostats

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import echostats.db.EchoDatabase

class EchoApplication : Application() {
    internal val store by lazy { openAndroidStore(this, "history.db") }
}

internal fun openAndroidStore(context: Context, name: String): Store {
    val schema = EchoDatabase.Schema
    val callback = object : AndroidSqliteDriver.Callback(schema) {
        override fun onConfigure(db: SupportSQLiteDatabase) {
            db.setForeignKeyConstraintsEnabled(true)
        }
    }
    return Store(AndroidSqliteDriver(schema, context, name, callback = callback), context.getDatabasePath(name).toPath()) {
        openAndroidStore(context, it.fileName.toString())
    }
}

internal class EchoViewModel(application: Application) : AndroidViewModel(application) {
    val controller = AppController((application as EchoApplication).store, viewModelScope)
    var pendingExport: Filters? = null
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<EchoViewModel>()
    private val controller get() = model.controller

    private val pickDocuments = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) controller.preview(documentSelection(contentResolver, uris))
    }
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) controller.preview(folderSelection(uri))
    }
    private val saveHistory = historyPicker("application/json", false)
    private val saveCsv = historyPicker("text/csv", true)

    private fun historyPicker(mime: String, csv: Boolean) = registerForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        val filters = model.pendingExport
        model.pendingExport = null
        if (uri != null && filters != null) controller.export(filters, csv) {
            requireNotNull(contentResolver.openOutputStream(uri, "wt"))
        }
    }
    private val restoreBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) controller.inspectBackup { requireNotNull(contentResolver.openInputStream(uri)) }
    }
    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.sqlite3")) { uri ->
        if (uri != null) controller.backup(cacheDir.toPath()) {
            requireNotNull(contentResolver.openOutputStream(uri, "wt"))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val openBackupPicker: (() -> Unit)? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            { saveBackup.launch("resonance-backup.db") }
        } else null
        val actions = DocumentActions(
            language = if (Build.VERSION.SDK_INT >= 33) getSystemService(android.app.LocaleManager::class.java).applicationLocales.toLanguageTags() else null,
            setLanguage = { tag ->
                if (Build.VERSION.SDK_INT >= 33) getSystemService(android.app.LocaleManager::class.java).applicationLocales = android.os.LocaleList.forLanguageTags(tag)
            },
            import = { directory ->
                if (directory) pickFolder.launch(null) else pickDocuments.launch(arrayOf("*/*"))
            },
            export = { filters, csv ->
                model.pendingExport = filters
                if (csv) saveCsv.launch("resonance-history.csv") else saveHistory.launch("resonance-history.json")
            },
            backup = openBackupPicker,
            restore = { restoreBackup.launch(arrayOf("*/*")) },
            openLink = { url ->
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { controller.message(url) }
            }
        )
        setContent {
            val state by controller.state.collectAsState()
            val dark = state.preferences.theme == ThemeMode.Dark ||
                state.preferences.theme == ThemeMode.System && isSystemInDarkTheme()
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }
            BackHandler(enabled = state.routes.size > 1, onBack = controller::back)
            EchoTypography {
                EchoApp(controller, actions, mobile = true, modifier = Modifier.safeDrawingPadding())
            }
        }
    }

    private fun folderSelection(uri: Uri): ImportSelection {
        val app = applicationContext
        return ImportSelection { checkActive, consume ->
            val root = requireNotNull(DocumentFile.fromTreeUri(app, uri))
            val directories = ArrayDeque<DocumentFile>().apply { add(root) }
            val seen = hashSetOf(root.uri)
            while (directories.isNotEmpty()) {
                for (file in directories.removeLast().listFiles()) {
                    checkActive()
                    if (!seen.add(file.uri)) continue
                    check(seen.size <= 10_000) { "Too many documents in the selected folder." }
                    if (file.isDirectory) {
                        directories.add(file)
                    } else if (file.name?.let(::isImportFile) == true) {
                        consume { requireNotNull(app.contentResolver.openInputStream(file.uri)) }
                    }
                }
            }
        }
    }
}

internal fun documentSelection(resolver: ContentResolver, uris: List<Uri>) = ImportSelection { checkActive, consume ->
    for (uri in uris.distinct()) {
        checkActive()
        consume { requireNotNull(resolver.openInputStream(uri)) }
    }
}
