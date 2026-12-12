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
    fun spotifyLinksUsePersistedOriginalIdentifiersAndMatchingContentTypes() = runBlocking {
        temp { root ->
            val track = "spotify:track:4cOdK2wGLETKBW3PvgPWqT"
            val episode = "spotify:episode:4cOdK2wGLETKBW3PvgPWqT"
            val chapter = "spotify:chapter:4cOdK2wGLETKBW3PvgPWqT"
            val wrong = "spotify:episode:4cOdK2wGLETKBW3PvgPWqU"
            val file = root.resolve("spotify.json").apply {
                writeText("""
                    [
                      {"ts":"2026-01-14T01:00:00Z","ms_played":30000,"spotify_track_uri":"$track"},
                      {"ts":"2026-01-14T02:00:00Z","ms_played":30000,"spotify_episode_uri":"$episode"},
                      {"ts":"2026-01-14T03:00:00Z","ms_played":30000,"audiobook_chapter_uri":"$chapter"},
                      {"ts":"2026-01-14T04:00:00Z","ms_played":30000,"spotify_track_uri":"$wrong"},
                      {"endTime":"2026-01-14 05:00","msPlayed":30000,"trackName":"No URI"}
                    ]
                """.trimIndent())
            }
            val database = root.resolve("history.db")
            openDesktopStore(database).use { store ->
                assertEquals(5L, store.import(desktopImport(listOf(file))).added)
            }
            openDesktopStore(database).use { store ->
                val rows = store.page(Filters(), true, 0)
                for ((event, uri) in rows.zip(listOf(track, episode, chapter))) {
                    assertEquals(uri, event.spotifyDestination()?.nativeUri)
                    assertEquals(uri, store.spotifyDestination(requireNotNull(event.trackId))?.nativeUri)
                }
                for (event in rows.drop(3)) {
                    assertNull(event.spotifyDestination())
                    assertNull(store.spotifyDestination(requireNotNull(event.trackId)))
                }
                assertNull(store.spotifyDestination("spotify:track:4cOdK2wGLETKBW3PvgPWqU"))
            }
        }
    }

    @Test fun filteringOutAnOverlappingPlaybackRestoresTheSessionBreak() = runBlocking {
        temp { root ->
            val rows = listOf(
                Triple("10:10", 60_000, "phone"),
                Triple("10:40", 60_000, "phone"),
                Triple("10:45", 35 * 60_000, "desktop")
            ).map { (end, ms, device) ->
                buildJsonObject {
                    put("ts", "2026-01-01T${end}:00Z")
                    put("ms_played", ms)
                    put("platform", device)
                    put("master_metadata_track_name", "Synthetic track")
                }
            }
            val file = root.resolve("sessions.json").apply { writeText(JsonArray(rows).toString()) }
            openDesktopStore(root.resolve("history.db")).use { store ->
                assertEquals(3L, store.import(desktopImport(listOf(file))).added)
                val gap = 5 * 60_000L
                val all = store.summary(Filters(), TimeZone.UTC, gap, today)
                assertEquals(1L, all.sessionCount)
                assertEquals(36 * 60_000L, all.longestSession?.span)
                val phone = store.summary(Filters(device = "phone"), TimeZone.UTC, gap, today)
                assertEquals(2L, phone.sessionCount)
            }
        }
    }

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
                val journey = store.summary(all, TimeZone.UTC, 30 * 60_000L, today, journey = true,
                    discovery = DiscoveryScope.None)
                assertTrue(journey.journey.isNotEmpty())
                assertEquals(full.count, journey.count)
                assertTrue(summary(DiscoveryScope.None).journey.isEmpty())
                val fullRows = store.page(filtered, ascending = true, offset = 0)
                val boundaries = SessionBoundaries(30 * 60_000L)
                fullRows.forEach { boundaries.add(it.timestamp, it.playedMs) }
                val fullRowAnalytics = Analytics(TimeZone.UTC, boundaries, today)
                fullRows.forEach(fullRowAnalytics::add)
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
                assertEquals(1L, summary.ranks(Dimension.Track).sumOf { it.qualified })
                assertEquals(.5, summary.skipRate)
                assertEquals(2L, summary.sessionCount)
                val calendar = store.calendar(Filters(), TimeZone.UTC, 0)
                val quality = store.coverage()
                assertEquals(3L, quality.count)
                assertEquals(1L, quality.qualified)
                assertEquals(summary.ms, calendar.values.sumOf { it.ms })
                assertEquals(summary.qualified, calendar.values.sumOf { it.streams })
                assertSame(calendar, store.calendar(Filters(), TimeZone.UTC, 0))
                val csv = root.resolve("selected.csv")
                store.export(csv, Filters(type = ContentType.Podcast), csv = true)
                assertTrue(csv.readText().startsWith("timestamp_utc,played_ms,"))
                assertEquals(2, csv.readLines().size)
                assertTrue(csv.readText().contains("Podcast"))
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

    @Test
    fun summaryCacheTracksImportsClearsAndAnalysisMode() = runBlocking {
        temp { root ->
            val file = root.resolve("selection.json").apply { writeText(fixture("extended.json")) }
            openDesktopStore(root.resolve("db")).use { store ->
                suspend fun read(journey: Boolean = false) =
                    store.summary(Filters(), TimeZone.UTC, 1800000, today, journey = journey)
                assertEquals(0L, read().count)
                store.import(desktopImport(listOf(file)))
                val base = read()
                assertEquals(3L, base.count)
                assertSame(base, read())
                val detail = read(true)
                assertEquals(base.ms, detail.ms)
                assertEquals(base.rankings, detail.rankings)
                assertEquals(base.count, detail.journey.sumOf { it.events })
                assertTrue(base.journey.isEmpty())
                store.clear()
                assertTrue(read(true).journey.isEmpty())
            }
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

    @Test fun calendarInvalidatesOnImportClearAndScopeChange() = runBlocking {
        temp { root ->
            val file = root.resolve("extended.json").apply { writeText(fixture("extended.json")) }
            openDesktopStore(root.resolve("history.db")).use { store ->
                suspend fun read(zone: TimeZone = TimeZone.UTC, filters: Filters = Filters(), revision: Int = 0) =
                    store.calendar(filters, zone, revision)
                assertTrue(read().isEmpty())
                store.import(desktopImport(listOf(file)))
                val days = read()
                assertEquals(3L, days.values.sumOf { it.events })
                assertSame(days, read())
                assertNotSame(days, read(revision = 1))
                val utc = read()
                assertNotSame(utc, read(TimeZone.of("America/New_York")))
                assertEquals(1L, read(filters = Filters(type = ContentType.Podcast)).values.sumOf { it.events })
                assertEquals(days, read())
                store.clear()
                assertTrue(read().isEmpty())
            }
        }
    }

    @Test fun csvEscapesTextAndGuardsSpreadsheetFormulas() {
        assertEquals("", csvField(null))
        assertEquals("\"a,\"\"b\"\"\nc\"", csvField("a,\"b\"\nc"))
        assertEquals("\"'  =1+1\"", csvField("  =1+1"))
        assertEquals("\"'@x\"", csvField("@x"))
        assertEquals("\"Море\"", csvField("Море"))
    }

    @Test fun restoreRollsBackInterruptedCopyAndReopens() = runBlocking {
        temp { root ->
            val file = root.resolve("extended.json").apply { writeText(fixture("extended.json")) }
            val live = root.resolve("live.db")
            val backup = root.resolve("backup.db")
            openDesktopStore(live).use { store ->
                store.import(desktopImport(listOf(file)))
                store.savePreferences(mapOf("theme" to "Dark"))
                store.backup(backup)
                store.clear()
                store.savePreferences(mapOf("theme" to "Light"))
                assertTrue(store.calendar(Filters(), TimeZone.UTC, 0).isEmpty())
                assertEquals(0L, store.count(Filters()))
                val changed = store.stageBackup { backup.inputStream() }
                changed.file.writeBytes(ByteArray(128))
                assertFails { store.restore(changed) }
                store.discardBackup(changed)
                val candidate = store.stageBackup { backup.inputStream() }
                assertEquals(3L, candidate.events)
                assertFailsWith<IllegalStateException> { store.restore(candidate) { error("interrupted") } }
                assertEquals(0L, store.allCount())
                assertEquals("Light", store.preferences()["theme"])
                val recovery = store.restore(store.stageBackup { backup.inputStream() })
                assertEquals(3L, store.count(Filters()))
                assertEquals(3L, store.calendar(Filters(), TimeZone.UTC, 0).values.sumOf { it.events })
                openDesktopStore(recovery).use { assertEquals("Light", it.preferences()["theme"]) }
            }
            openDesktopStore(live).use {
                assertEquals(3L, it.allCount())
                assertEquals("Dark", it.preferences()["theme"])
            }
        }
    }

    @Test fun stagedMigrationAndRejectedBackupsLeaveOriginalIntact() = runBlocking {
        temp { root ->
            val old = root.resolve("old.db")
            openDesktopStore(old).use {
                val file = root.resolve("extended.json").apply { writeText(fixture("extended.json")) }
                it.import(desktopImport(listOf(file)))
                it.driver.execute(null, "DROP TABLE preference", 0)
                it.driver.execute(null, "PRAGMA user_version=1", 0)
            }
            val original = old.readBytes()
            openDesktopStore(root.resolve("live.db")).use { store ->
                val candidate = store.stageBackup { old.inputStream() }
                assertEquals(1, candidate.version)
                store.restore(candidate)
                assertContentEquals(original, old.readBytes())
                for (bytes in listOf(original.copyOf(100), ByteArray(100), original.copyOf().apply { this[63] = 100 })) {
                    assertFails { store.stageBackup { bytes.inputStream() } }
                }
                JdbcSqliteDriver("jdbc:sqlite:" + old).use {
                    it.execute(null, "DROP TABLE listening_event", 0)
                }
                assertFails { store.stageBackup { old.inputStream() } }
                assertEquals(3L, store.allCount())
            }
        }
    }
}
