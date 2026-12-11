package echostats

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import echostats.db.EchoDatabase
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.*
import kotlin.test.*
import kotlin.time.Instant
import kotlinx.coroutines.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.*

class ImportStoreTest {
    private val today = LocalDate(2026, 1, 16)

    @Test
    fun summaryAndCountCachesRespectScopeFiltersRevisionAndWrites() = runBlocking {
        temp { root ->
            val file = root.resolve("extended.json").apply { writeText(fixture("extended.json")) }
            openDesktopStore(root.resolve("history.db")).use { store ->
                val all = Filters()
                val filtered = Filters(type = ContentType.Music, from = Instant.parse("2026-01-15T00:00:00Z").toEpochMilliseconds())
                suspend fun summary(scope: DiscoveryScope, filters: Filters = all, revision: Int = 0) =
                    store.summary(filters, TimeZone.UTC, 30 * 60_000L, today, discovery = scope, revision = revision)

                assertEquals(0L, store.count(filtered))
                assertEquals(0L, summary(DiscoveryScope.Artists).count)
                assertEquals(3L, store.import(desktopImport(listOf(file))).added)
                assertEquals(2L, store.count(filtered))
                assertEquals(3L, store.count(all))

                val artists = summary(DiscoveryScope.Artists)
                assertEquals(3L, artists.count)
                assertTrue(artists.discoveries.isNotEmpty())
                assertSame(artists, summary(DiscoveryScope.Artists))
                assertNotSame(artists, summary(DiscoveryScope.Artists, revision = 1))
                val full = summary(DiscoveryScope.All)
                assertTrue(full.discoveries.any { it.dimension == Dimension.Track })
                assertEquals(full.discoveries.filter { it.dimension == Dimension.Artist }, artists.discoveries)
                assertEquals(full.copy(discoveries = emptyList()), summary(DiscoveryScope.None))
                val fullRowAnalytics = Analytics(TimeZone.UTC, 30 * 60_000L, today)
                store.page(filtered, ascending = true, offset = 0).forEach(fullRowAnalytics::add)
                assertEquals(fullRowAnalytics.finish(), summary(DiscoveryScope.None, filtered))
                store.clear()
                assertEquals(0L, store.count(all))
                assertTrue(summary(DiscoveryScope.All).discoveries.isEmpty())
            }
        }
    }

    @Test
    fun streamSelectionCanBeReopenedForPreviewAndImport() = runBlocking {
        temp { root ->
            val bytes = fixture("extended.json").encodeToByteArray()
            var opens = 0
            val documents = ImportSelection { _, consume ->
                consume {
                    opens++
                    bytes.inputStream()
                }
            }
            openDesktopStore(root.resolve("history.db")).use { store ->
                assertEquals(3L, store.preview(documents).valid)
                assertEquals(3L, store.import(documents).added)
                assertEquals(0L, store.import(documents).added)
                assertEquals(3L, store.allCount())
                assertEquals(3, opens)
            }
        }
    }

    @Test
    fun extendedZipDeduplicatesAndSurvivesReopening() = runBlocking {
        temp { root ->
            val archive = root.resolve("spotify.zip")
            zip(archive, "../outside.json", fixture("extended.json"))
            val db = root.resolve("history.db")
            openDesktopStore(db).use { store ->
                val scan = store.preview(desktopImport(listOf(archive)))
                assertEquals(1, scan.files)
                assertEquals(3L, scan.valid)
                assertEquals(3L, store.import(desktopImport(listOf(archive))).added)
                val repeat = store.import(desktopImport(listOf(archive)))
                assertEquals(0L, repeat.added)
                assertEquals(3L, repeat.duplicates)
                assertEquals(2, store.batches().size)
            }
            assertFalse(root.parent.resolve("outside.json").exists())
            openDesktopStore(db).use { store ->
                val events = store.page(Filters(), true, 0)
                assertEquals(3, events.size)
                assertEquals("Android", events[0].platform)
                assertEquals(false, events[0].skipped)
                assertNull(events[1].skipped)
                assertEquals(0L, events[1].playedMs)
                assertEquals(ContentType.Podcast, events[2].type)
                assertEquals(1L, store.count(Filters(type = ContentType.Podcast)))
                assertEquals(1L, store.count(Filters(skipped = false)))
                val summary = store.summary(Filters(), TimeZone.UTC, 30 * 60_000L, today)
                assertEquals(233_000L, summary.ms)
                assertEquals(3L, summary.count)
                assertEquals(1L, summary.qualified)
                assertEquals(.5, summary.skipRate)
                assertEquals(2L, summary.sessionCount)
                val exported = root.resolve("export.json")
                store.export(exported, Filters(type = ContentType.Music))
                assertEquals(2, Json.parseToJsonElement(exported.readText()).jsonArray.size)
                assertFalse(exported.readText().contains("192.0.2.1"))
                val backup = root.resolve("backup.db")
                store.backup(backup)
                openDesktopStore(backup).use { assertEquals(3L, it.allCount()) }
            }
        }
    }

    @Test
    fun standardMalformedAndPartiallyOverlappingExports() = runBlocking {
        temp { root ->
            val standard = root.resolve("renamed.json").apply { writeText(fixture("standard.json")) }
            val single = Json.parseToJsonElement(fixture("extended.json")).jsonArray
            val archive = root.resolve("overlap.zip")
            zip(archive, "any_name.json", JsonArray(listOf(single[0], single[0], single[2])).toString())
            val base = root.resolve("extended.json").apply { writeText(single.toString()) }
            val broken = root.resolve("broken.json").apply { writeText("[${single[2]},") }
            openDesktopStore(root.resolve("db")).use { store ->
                val short = store.import(desktopImport(listOf(standard)))
                assertEquals(2L, short.added)
                assertEquals(2L, short.scan.invalid)
                val original = store.import(desktopImport(listOf(base)))
                assertEquals(3L, original.added)
                val overlap = store.import(desktopImport(listOf(archive)))
                assertEquals(1L, overlap.added)
                assertEquals(2L, overlap.duplicates)
                assertEquals(6L, store.allCount())
                assertEquals(1, store.preview(desktopImport(listOf(broken))).malformedFiles)
                val shortEvents = store.page(Filters(), true, 0).take(2)
                assertNotEquals(shortEvents[0].trackId, shortEvents[1].trackId)
                assertEquals(Instant.parse("2026-01-14T08:15:00Z").toEpochMilliseconds(), shortEvents[0].timestamp)
            }
        }
    }

    @Test
    fun cancelledImportRollsBackRowsAndBatch() = runBlocking {
        temp { root ->
            val row = Json.parseToJsonElement(fixture("extended.json")).jsonArray.first()
            val sample = root.resolve("many.json").apply { writeText(JsonArray(List(1024) { row }).toString()) }
            openDesktopStore(root.resolve("db")).use { store ->
                val importing = launch(start = CoroutineStart.LAZY) {
                    store.import(desktopImport(listOf(sample))) { if (it >= 512) throw CancellationException("Test cancellation") }
                }
                importing.start()
                importing.join()
                assertTrue(importing.isCancelled)
                assertEquals(0L, store.allCount())
                assertTrue(store.batches().isEmpty())
            }
        }
    }

    @Test
    fun migratesVersionOneDatabase() = runBlocking {
        temp { root ->
            val database = root.resolve("database.db")
            JdbcSqliteDriver("jdbc:sqlite:" + database).use { driver ->
                EchoDatabase.Schema.create(driver)
                driver.execute(null, "DROP TABLE preference", 0)
                driver.execute(null, "PRAGMA user_version=1", 0)
            }
            openDesktopStore(database).use { store ->
                store.savePreferences(mapOf("theme" to "Dark"))
                assertEquals("Dark", store.preferences()["theme"])
            }
            openDesktopStore(database).use { store -> assertEquals("Dark", store.preferences()["theme"]) }
        }
    }

    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/spotify/$name")).readText()

    private fun zip(path: Path, entry: String, data: String) {
        ZipOutputStream(path.outputStream()).use {
            it.putNextEntry(ZipEntry(entry))
            it.write(data.encodeToByteArray())
            it.closeEntry()
        }
    }

    private suspend fun temp(action: suspend (Path) -> Unit) {
        val root = Files.createTempDirectory("echostats-test")
        try {
            action(root)
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
