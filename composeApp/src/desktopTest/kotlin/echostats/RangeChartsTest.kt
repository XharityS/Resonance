package echostats

import kotlin.test.*
import kotlinx.datetime.LocalDate

class RangeChartsTest {
    @Test fun inclusiveDatesAndGaps() {
        fun day(d: Int) = LocalDate(2025, 1, d)
        assertEquals(Span(.25f, .5f), dateSpan(day(1), day(4), day(2), day(2)))
        assertEquals(Span(0f, 1f), dateSpan(day(1), day(1), day(1), day(1)))
    }

    @Test fun symmetricScale() {
        assertEquals(Span(.25f, .5f), diverging(-.2, .4))
        assertEquals(Span(.5f, 1f), diverging(.4, .4))
        assertEquals(Span(.5f, .5f), diverging(0.0, 0.0))
    }

    @Test fun compareKeepsIdentityAndCounts() {
        fun artist(id: String) = Rank(id, "Same", null, 0, 2, 0, 0, 1, null, 1, null, null)
        val a = listOf(artist("a"))
        assertTrue(compareArtists(a, emptyList()).shareMovers.isEmpty())
        val changes = compareArtists(a, listOf(artist("b"))).shareMovers
        assertEquals(listOf("a", "b"), changes.map { it.id })
        assertEquals(listOf(2L, 0L), changes.map { it.a })
        assertEquals(listOf(0L, 2L), changes.map { it.b })
    }
}
