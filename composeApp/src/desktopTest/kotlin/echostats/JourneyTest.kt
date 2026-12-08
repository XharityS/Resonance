package echostats

import kotlin.test.*
import kotlinx.datetime.LocalDate

class JourneyTest {
    private fun sample(months: List<List<String?>>, gap: Int = 0): List<ListeningMonth> {
        val accumulator = JourneyAccumulator()
        months.forEachIndexed { m, artists ->
            artists.forEachIndexed { i, artist ->
                val event = ListeningEvent("", 0, if (i % 2 == 0) 10 else 0, null, artist, null,
                    null, artist, null, null, ContentType.Music, null, null, null, null, null, null, null, null, "")
                accumulator.add(LocalDate(2025, 1 + m * (1 + gap), 1 + i), event)
            }
        }
        return accumulator.finish()
    }

    @Test fun overlapAndEffectiveCounts() {
        assertNull(effectiveSize(listOf(0)))
        assertEquals(2.0, effectiveSize(listOf(3, 3))!!, 1e-10)
        assertEquals(0.5, turnover(mapOf("a" to 10), mapOf("a" to 1, "b" to 1))!!)
        assertEquals(0.0, turnover(mapOf("a" to 10), mapOf("a" to 1))!!)
    }

    @Test fun stableChangeAndReturn() {
        val a = List(16) { if (it % 4 < 2) "a" else "b" }
        val b = a.map { "other-$it" }
        val result = sample(listOf(a, a, b, a))
        assertEquals(listOf(false, false, true, true), result.map { it.replicatedShift })
        assertEquals(listOf(0L, 16L, 0L, 16L), result.map { it.returningPlays })
        assertEquals(1.0, result.last().turnover)
        assertEquals(0.5, result.last().largestGain?.shareChange)
        assertEquals(-0.5, result.last().largestLoss?.shareChange)
        assertFalse(sample(listOf(a, a.dropLast(1) + "rare")).last().replicatedShift)
    }

    @Test fun gradualDriftAndReversals() {
        fun mix(b: Int) = List(16) { if (it < b) "b" else "a" }
        val drift = sample(listOf(0, 2, 4, 6).map(::mix))
        assertTrue(drift.take(3).all { it.path == null })
        assertEquals(0.125, drift.last().turnover)
        assertEquals(0.375, drift.last().path!!.endpointChange)
        assertEquals(0.375, drift.last().path!!.totalMovement)
        val reversal = sample(listOf(0, 16, 16, 0).map(::mix)).last().path!!
        assertEquals(0.0, reversal.endpointChange)
        assertEquals(2.0, reversal.totalMovement)
    }

    @Test fun slowShiftCanAccumulateBelowAlternatingDayVariation() {
        val noisyMonths = (0..3).map { month ->
            List(16) { day ->
                val bDays = month + if (day % 2 == 0) 2 else 0
                if (day / 2 < bDays) "b" else "a"
            }
        }
        val result = sample(noisyMonths)
        assertTrue(result.none { it.replicatedShift })
        assertEquals(0.375, result.last().path!!.endpointChange)
        assertEquals(0.375, result.last().path!!.totalMovement)
    }

    @Test fun pathRequiresFourSupportedConsecutiveMonths() {
        val full = List(16) { "a" }
        val records = sample(listOf(full, full, full, listOf("a"), full, full, full, full, full))
        assertTrue(records.take(7).all { it.path == null })
        assertEquals(LocalDate(2025, 5, 1), records[7].path!!.start)
        assertEquals(LocalDate(2025, 6, 1), records[8].path!!.start)
        assertTrue(sample(List(4) { full }, gap = 1).all { it.path == null })
    }

    @Test fun gapsUnknownsAndDifferentWeights() {
        assertTrue(sample(emptyList()).isEmpty())
        val month = sample(listOf(listOf("a", "b", null))).single()
        assertEquals(2L, month.identified)
        assertEquals(3L, month.events)
        assertEquals(2.0, month.byPlays)
        assertEquals(1.0, month.byTime)
        assertNull(sample(listOf(listOf(null))).single().byPlays)
        assertNull(sample(listOf(listOf("a"), listOf("b")), gap = 1).last().turnover)
        assertFalse(sample(listOf(listOf("a"), listOf("b"))).last().replicatedShift)
    }
}
