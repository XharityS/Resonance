package echostats

import kotlin.test.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.system.measureTimeMillis

class PhaseTwoTest {
    private fun event(day: Int, artist: String?, ms: Long = 1000) =
        ListeningEvent("", day * 86_400_000L, ms, artist, artist, null, artist, artist, null, null,
            ContentType.Music, if (day % 2 == 0) "Phone" else "Desktop", null, null, null, null, null, null, null, "")

    private fun analyze(rows: List<ListeningEvent>): Summary {
        val boundaries = SessionBoundaries(1800000)
        rows.forEach { boundaries.add(it.timestamp, it.playedMs) }
        val model = Analytics(TimeZone.UTC, boundaries, LocalDate(2025, 1, 1), includeInterest = true, includeJourney = true)
        rows.forEach(model::add)
        return model.finish()
    }

    @Test fun diversityProfileIsScaleInvariant() {
        assertNull(inverseSimpson(emptyList()))
        assertNull(inverseSimpson(listOf(0L)))
        assertEquals(2.0, inverseSimpson(listOf(1L, 1L)))
        assertEquals(inverseSimpson(listOf(1L, 3L)), inverseSimpson(listOf(4L, 12L)))
        assertTrue(inverseSimpson(listOf(1L, 3L))!! < effectiveSize(listOf(1L, 3L))!!)
    }

    @Test fun changingMixAndRecurringElevation() {
        val result = analyze(List(12) { event(12 + it, if (it in 4..7) "B" else "A") })
        assertEquals(listOf(4,4,4), result.periods.map { it.days })
        assertEquals(listOf(null,1.0,1.0), result.periods.map { it.shift })
        assertTrue(result.periods.last().artists.single().seenBefore)
        assertEquals(0.0, result.periods.last().artists.single().previousShare)
        val a = result.phases.single { it.name == "A" }
        assertEquals(4, a.activeDays)
        assertEquals(LocalDate(1970,1,16), a.previousEnd)
        assertEquals(LocalDate(1970,1,21), a.returnStart)
    }

    @Test fun sparseSpikeGapsAndStableMix() {
        assertTrue(analyze(emptyList()).periods.isEmpty())
        assertTrue(analyze(List(4) { event(it, if (it == 2) null else "A") }).periods.isEmpty())
        val stable = analyze(List(12) { event(it, "A") })
        assertEquals(1, stable.periods.size)
        assertTrue(stable.phases.isEmpty())
        val spike = analyze((0..11).flatMap { day ->
            List(if (day == 7) 100 else 1) { event(day, if (day == 7) "B" else "A") }
        })
        assertEquals(1, spike.periods.size)
        assertFalse(spike.phases.any { it.name == "B" })
        val gap = analyze(List(8) { event(if (it < 4) it else 50 + it, "A", 0) })
        assertEquals(2, gap.periods.size)
        assertNull(gap.periods.last().shift)
        assertNull(gap.periods.last().effectiveByTime)
    }

    @Test fun gradualChangePreservesVolumeAndShowsDirection() {
        val result = analyze((0 until 16).flatMap { day ->
            List(8) { i -> event(day, if (i < day / 2) "B" else "A") }
        })
        assertEquals(128L, result.periods.sumOf { it.plays })
        assertEquals("A", result.periods.first().artists.first().id)
        assertEquals("B", result.periods.last().artists.first().id)
    }

    @Test fun periodBenchmark() {
        val sizes = if (System.getenv("ECHOSTATS_ENGINE_BENCH") == "1")
            listOf(10_000,100_000,500_000,1_000_000) else listOf(10_000)
        for (size in sizes) {
            val model = PeriodDetector()
            val templates = List(4096) { event(0, "artist-$it") }
            val elapsed = measureTimeMillis {
                repeat(size) { i -> model.add(LocalDate.fromEpochDays(i / 64), templates[i % templates.size]) }
                assertEquals(size.toLong(), model.finish().sumOf { it.plays })
            }
            val peak = java.io.File("/proc/self/status").takeIf { it.isFile }?.useLines { lines ->
                lines.firstOrNull { it.startsWith("VmHWM") }
            }
            println("PeriodBench $size $elapsed ms $peak")
        }
    }
}
