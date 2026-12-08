package echostats

import kotlin.test.*

class DailyRhythmTest {
    @Test fun wrapsMidnightWithoutRoundingAnOddTotalDown() {
        val hours = MutableList(24) { 0L }
        hours[23] = 2
        hours[0] = 2
        hours[12] = 1
        assertEquals(HourBand(2, listOf(23)), halfMassBand(hours))
    }

    @Test fun zeroTiedAndConcentratedDistributions() {
        assertNull(halfMassBand(List(24) { 0L }))
        assertEquals(HourBand(12, (0..23).toList()), halfMassBand(List(24) { 1L }))
        assertEquals(HourBand(1, listOf(6, 18)), halfMassBand(List(24) { if (it == 6 || it == 18) 3L else 0L }))
        assertEquals(HourBand(1, listOf(3)), halfMassBand(List(24) { if (it == 3) 1L else 0L }))
    }
}
