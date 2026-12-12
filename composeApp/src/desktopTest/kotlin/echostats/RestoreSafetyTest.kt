package echostats

import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.io.path.*
import kotlin.test.*
import kotlinx.coroutines.*

internal fun sql(path: Path) = DriverManager.getConnection("jdbc:sqlite:" + path.toAbsolutePath())

// Include NULLs, storage classes, every column and stable primary-key ordering.
internal fun snapshot(path: Path) = sql(path).use { db ->
    db.createStatement().use { st ->
        st.executeQuery("PRAGMA integrity_check").use { check(it.next() && it.getString(1) == "ok") }
        st.executeQuery("PRAGMA foreign_key_check").use { check(!it.next()) }
        listOf("import_batch", "listening_event", "preference").associateWith { table ->
            st.executeQuery("SELECT * FROM $table ORDER BY 1,2").use { rows ->
                buildList {
                    while (rows.next()) add((1..rows.metaData.columnCount).map { rows.getObject(it) })
                }
            }
        }
    }
}

internal class Libraries(val root: Path) {
    val live = root.resolve("live.db")
    val backup = root.resolve("source.db")
    val inputB = root.resolve("B.json")
    suspend fun seed() {
        for ((path, name) in listOf(live to "A", backup to "B")) {
            val file = root.resolve("$name.json")
            file.writeText("""[
                {"ts":"2023-01-01T10:00:00Z","ms_played":0},
                {"ts":"2023-02-01T10:00:00Z","ms_played":30500,"master_metadata_track_name":"$name","offline":false,"shuffle":true}
                ]""")
            openDesktopStore(path).use { store ->
                store.import(desktopImport(listOf(file)))
                if (name == "B") store.import(desktopImport(listOf(file)))
                store.savePreferences(mapOf("theme" to if (name == "B") "Light" else "Dark", name to "Пример"))
                store.driver.execute(null, "UPDATE import_batch SET imported_at=1700000000000,elapsed_ms=1", 0)
            }
        }
    }
}

internal fun libraries(block: suspend Libraries.() -> Unit) = runBlocking {
    val root = Files.createTempDirectory("restore-test")
    try {
        Libraries(root).apply { seed() }.block()
    } finally {
        root.toFile().deleteRecursively()
    }
}

class RestoreSafetyTest {
    @Test fun invalidValuesNeverReachConfirmation() = libraries {
        val original = snapshot(live)
        val bad = root.resolve("bad.db")
        openDesktopStore(live).use { store ->
            for (mutation in listOf(
                "listening_event SET played_at='bad-time'", "listening_event SET duration_ms='bad-duration'",
                "listening_event SET duration_ms=0.25", "listening_event SET played_at=x'01'",
                "listening_event SET duration_ms=31536000001", "listening_event SET played_at=9223372036854775807",
                "listening_event SET offline=2", "listening_event SET shuffle=-1", "listening_event SET skipped='no'",
                "listening_event SET incognito=0.5", "listening_event SET occurrence=-1", "listening_event SET batch_id=777",
                "listening_event SET kind='unknown'", "listening_event SET title=x'01'", "listening_event SET source=''",
                "import_batch SET invalid=-1", "import_batch SET files=2.5", "import_batch SET first_at='bad'",
                "import_batch SET last_at=0", "preference SET value=x'01'"
            )) {
                backup.copyTo(bad, overwrite = true)
                sql(bad).use { db -> db.createStatement().use { it.execute("UPDATE $mutation") } }
                val bytes = bad.readBytes()
                assertFails(mutation) { store.stageBackup { bad.inputStream() } }
                assertContentEquals(bytes, bad.readBytes())
                assertEquals(original, snapshot(live))
            }
            backup.copyTo(bad, overwrite = true)
            sql(bad).use { db -> db.createStatement().use {
                it.execute("ALTER TABLE preference RENAME TO old_pref")
                it.execute("CREATE TABLE preference(key TEXT PRIMARY KEY, value TEXT)")
            } }
            assertFails { store.stageBackup { bad.inputStream() } }
            assertEquals(original, snapshot(live))
        }
    }

    @Test fun importerBoundariesAndNullsSurviveMigration() = libraries {
        sql(backup).use { db -> db.createStatement().use {
            it.execute("DROP TABLE preference")
            it.execute("PRAGMA user_version=1")
            it.execute("UPDATE listening_event SET played_at=CASE WHEN title IS NULL THEN -2208988800000 ELSE 253370764799999 END, duration_ms=31536000000")
        } }
        val bytes = backup.readBytes()
        val expected = root.resolve("migrated.db")
        backup.copyTo(expected)
        openDesktopStore(expected).close()
        openDesktopStore(live).use { store ->
            store.restore(store.stageBackup { backup.inputStream() })
        }
        assertEquals(snapshot(expected), snapshot(live))
        assertContentEquals(bytes, backup.readBytes())
    }
}
