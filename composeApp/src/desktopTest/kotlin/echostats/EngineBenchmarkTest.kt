package echostats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import java.io.File
import kotlin.system.measureTimeMillis

class EngineBenchmarkTest {
    @Test fun streamAcrossYears() {
        val sizes = if (System.getenv("ECHOSTATS_ENGINE_BENCH") == "1")
            listOf(10_000, 100_000, 500_000, 1_000_000) else listOf(10_000)
        val templates = List(480) { i ->
            val artist = "artist-${i % 40}"
            ListeningEvent("$i", 0, 60_000, "track-$i", artist, null, "$i", artist, null, null,
                ContentType.Music, null, null, null, null, null, null, null, null, "synthetic")
        }
        for (size in sizes) {
            val elapsed = measureTimeMillis {
                val boundaries = SessionBoundaries(1800000)
                repeat(size) { boundaries.add(it * 120000L, 60000L) }
                val engine = Analytics(TimeZone.UTC, boundaries, LocalDate(2030, 1, 1), includeInterest = true, includeJourney = true)
                repeat(size) { engine.add(templates[it % templates.size].copy(timestamp = it * 120000L)) }
                val result = engine.finish()
                assertEquals(size.toLong(), result.count)
                assertEquals(size * 60000L, result.ms)
            }
            if (sizes.size > 1) {
                val peak = File("/proc/self/status").useLines { lines -> lines.firstOrNull { it.startsWith("VmHWM") } }
                println("EngineBench $size $elapsed ms $peak")
            }
        }
    }
}
