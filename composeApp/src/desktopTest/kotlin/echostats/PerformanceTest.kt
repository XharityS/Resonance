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
            file.bufferedWriter().use { writer ->
                writer.write("[")
                val start = Instant.parse("2024-01-01T00:00:00Z")
                repeat(count) { index ->
                    if (index > 0) writer.write(",")
                    val time = start.plusSeconds(index * 180L)
                    val track = index % 1223
                    val artist = index % 73
                    writer.write("""
                        {"ts":"$time","ms_played":180000,"spotify_track_uri":"spotify:track:synthetic$track",
                         "master_metadata_track_name":"Synthetic $track","master_metadata_album_artist_name":"Artist $artist"}
                    """.trimIndent())
                }
                writer.write("]")
            }
            openDesktopStore(root.resolve("bench.db")).use { store ->
                val importing = measureTimeMillis {
                    assertEquals(count.toLong(), store.import(desktopImport(listOf(file))).added)
                }
                val analytics = measureTimeMillis {
                    val summary = store.summary(Filters(), TimeZone.UTC, 30 * 60_000L, LocalDate(2030, 1, 1))
                    assertEquals(count.toLong(), summary.count)
                    assertEquals(count * 180_000L, summary.ms)
                }
                val page = measureTimeMillis {
                    assertEquals(80, store.page(Filters(), false, count.toLong() - 80).size)
                }
                println("Synthetic events: $count, import: ${importing}ms, analytics: ${analytics}ms, last page: ${page}ms")
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
