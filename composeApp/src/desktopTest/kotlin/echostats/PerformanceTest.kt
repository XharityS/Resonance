package echostats

import java.nio.file.Files
import java.time.Instant
import kotlin.io.path.bufferedWriter
import kotlin.system.measureTimeMillis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class PerformanceTest {
    @Test
    fun syntheticImportAggregateAndPage() = runBlocking {
        val count = System.getenv("ECHOSTATS_BENCHMARK_ROWS")?.toInt() ?: 10_000
        require(count in setOf(10_000, 100_000, 500_000, 1_000_000))
        val root = Files.createTempDirectory("echostats-benchmark")
        try {
            val file = root.resolve("streaming.json")
            var expectedMs = 0L
            file.bufferedWriter().use { writer ->
                writer.write("[")
                val start = Instant.parse("2024-01-01T00:00:00Z")
                val eventsPerDay = maxOf(18, (count + 5_474) / 5_475)
                repeat(count) { index ->
                    if (index > 0) writer.write(",")
                    val time = start.plusSeconds(index / eventsPerDay * 86_400L + index % eventsPerDay * 180L)
                    val track = if (index % 4 == 0) index % 800 else index % (count / 8)
                    val artist = track / 23
                    val album = track / 9
                    val duration = if (index % 13 == 0) 3_000L else 95_000L + track % 130_000
                    expectedMs += duration
                    val identity = if (index % 31 == 0) "" else
                        ""","spotify_track_uri":"spotify:track:synthetic$track","master_metadata_album_album_name":"Album $album""""
                    val title = if (index % 97 == 0) "" else
                        ""","master_metadata_track_name":"Synthetic $track","master_metadata_album_artist_name":"Artist $artist""""
                    writer.write("""{"ts":"$time","ms_played":$duration$identity$title}""")
                }
                writer.write("]")
            }
            val database = root.resolve("bench.db")
            val importing = measureTimeMillis {
                openDesktopStore(database).use { store ->
                    assertEquals(count.toLong(), store.import(desktopImport(listOf(file))).added)
                }
            }
            val filters = Filters()
            val today = LocalDate(2030, 1, 1)
            lateinit var store: Store
            val reopening = measureTimeMillis { store = openDesktopStore(database) }
            store.use {
                val cold = measureTimeMillis {
                    val summary = store.summary(filters, TimeZone.UTC, 30 * 60_000L, today, discovery = DiscoveryScope.Artists)
                    assertEquals(count.toLong(), summary.count)
                    assertEquals(expectedMs, summary.ms)
                }
                val warm = medianMillis {
                    assertEquals(count.toLong(), store.summary(filters, TimeZone.UTC, 30 * 60_000L, today, discovery = DiscoveryScope.Artists).count)
                }
                val calendar = measureTimeMillis {
                    val days = store.calendar(filters, TimeZone.UTC, 0)
                    assertEquals(count.toLong(), days.values.sumOf { it.events })
                    assertEquals(expectedMs, days.values.sumOf { it.ms })
                }
                val cached = medianMillis { check(store.calendar(filters, TimeZone.UTC, 0).isNotEmpty()) }
                println("Calendar rows=$count cold=${calendar}ms cached=${cached}ms")
                val search = Filters(search = "Synthetic 1")
                val firstSearch = measureTimeMillis {
                    store.page(search, false, 0).also { assertEquals(80, it.size) }
                    check(store.count(search) >= 80)
                }
                val nextSearch = medianMillis {
                    store.page(search, false, 80).also { assertEquals(80, it.size) }
                    check(store.count(search) >= 160)
                }
                val lastPage = medianMillis {
                    assertEquals(80, store.page(filters, false, count.toLong() - 80).size)
                }
                val peakRss = java.io.File("/proc/self/status").takeIf { it.isFile }?.useLines { lines ->
                    lines.firstOrNull { it.startsWith("VmHWM") }?.substringAfter(':')?.trim()
                }
                println("Performance rows=$count import=${importing}ms databaseReopen=${reopening}ms " +
                    "coldSummary=${cold}ms warmSummary=${warm}ms firstSearch=${firstSearch}ms " +
                    "nextSearch=${nextSearch}ms lastPage=${lastPage}ms peakRSS=$peakRss")
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    private suspend fun medianMillis(block: suspend () -> Unit): Double {
        val samples = List(3) {
            val start = System.nanoTime()
            block()
            (System.nanoTime() - start) / 1_000_000.0
        }
        return samples.sorted()[1]
    }
}
