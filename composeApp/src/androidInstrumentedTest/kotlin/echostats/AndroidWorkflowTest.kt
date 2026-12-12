package echostats

import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidWorkflowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun activityStartsAndRecreates() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            scenario.recreate()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test
    fun selectedDocumentsImportOnceAndSurviveReopening() = runBlocking {
        withFixture { folder, database ->
            val selection = selection(folder)
            openAndroidStore(context, database).use { store ->
                val scan = store.preview(selection)
                assertEquals(2, scan.files)
                assertEquals(5L, scan.valid)
                assertEquals(2L, scan.invalid)
                assertEquals(5L, store.import(selection).added)
                val repeat = store.import(selection)
                assertEquals(0L, repeat.added)
                assertEquals(5L, repeat.duplicates)
            }
            openAndroidStore(context, database).use { store ->
                assertEquals(5L, store.allCount())
                assertEquals(2, store.batches().size)
                val output = ByteArrayOutputStream()
                store.export(Filters(type = ContentType.Podcast)) { output }
                assertEquals(1, Json.parseToJsonElement(output.toString(Charsets.UTF_8.name())).jsonArray.size)
            }
        }
    }

    @Test
    fun restoreDisabledBeforeOpeningAnyDocument() = runBlocking {
        withFixture { _, database ->
            openAndroidStore(context, database).use { store ->
                check(!store.restoreEnabled)
                var opened = false
                val result = runCatching { store.stageBackup { opened = true; error("unexpected stream") } }
                check(!opened)
                check(result.exceptionOrNull() is IllegalStateException)
                check(store.allCount() == 0L)
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.R)
    fun sqliteBackupContainsImportedRecords() = runBlocking {
        withFixture { folder, database ->
            val backup = folder.resolve("backup.db")
            openAndroidStore(context, database).use { store ->
                assertEquals(5L, store.import(selection(folder)).added)
                store.backup(folder.toPath(), backup::outputStream)
                store.clear()
                assertEquals(0L, store.allCount())
            }
            SQLiteDatabase.openDatabase(backup.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT count(*) FROM listening_event", null).use { cursor ->
                    cursor.moveToFirst()
                    assertEquals(5L, cursor.getLong(0))
                }
            }
        }
    }

    private fun selection(folder: File): ImportSelection {
        val assets = instrumentation.context.assets
        val archive = folder.resolve("export.zip")
        ZipOutputStream(archive.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("Streaming_History_Audio.json"))
            assets.open("spotify/extended.json").use { it.copyTo(zip) }
            zip.closeEntry()
        }
        val standard = folder.resolve("standard.json")
        assets.open("spotify/standard.json").use { input ->
            standard.outputStream().use { input.copyTo(it) }
        }
        return documentSelection(context.contentResolver, listOf(Uri.fromFile(archive), Uri.fromFile(standard)))
    }

    private suspend fun withFixture(action: suspend (File, String) -> Unit) {
        val folder = Files.createTempDirectory(context.cacheDir.toPath(), "android-test-").toFile()
        val database = "${folder.name}.db"
        try {
            action(folder, database)
        } finally {
            context.deleteDatabase(database)
            folder.deleteRecursively()
        }
    }
}
