package echostats

import kotlin.test.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

class CalendarTest {
    @Test fun weeksKeepLeapDaysAndYearEdges() {
        for (year in 1999..2030) {
            val first = LocalDate(year, 1, 1)
            val weeks = calendarWeeks(first, LocalDate(year + 1, 1, 1))
            val dates = weeks.flatten().filterNotNull()
            assertEquals(first, dates.first())
            assertEquals(LocalDate(year, 12, 31), dates.last())
            assertEquals(if (year % 4 == 0) 366 else 365, dates.distinct().size)
            weeks.forEach { week -> week.forEachIndexed { i, day -> if (day != null) assertEquals(i, day.dayOfWeek.ordinal) } }
        }
        assertEquals(54, calendarWeeks(LocalDate(2012,1,1), LocalDate(2013,1,1)).size)
    }

    @Test fun localMidnightMissingIdsAndThreshold() {
        val calendar = CalendarAccumulator(TimeZone.of("America/New_York"))
        val time = Instant.parse("2024-03-10T05:00:00Z").toEpochMilliseconds()
        val event = ListeningEvent("", time, 30_000, "t", "a", null, "t", "a", null, null,
            ContentType.Music, "Phone", null, null, null, null, null, null, null, "")
        calendar.add(event.copy(timestamp = time - 1, playedMs = 29_999, trackId = null, artistId = null))
        calendar.add(event)
        calendar.add(event.copy(timestamp = time + 22 * 3600000L))
        calendar.add(event.copy(timestamp = time + 23 * 3600000L))
        val days = calendar.finish().values.toList()
        assertEquals(listOf(0L, 2L, 1L), days.map { it.streams })
        assertNull(days.first().metric(3))
        assertEquals(1, days[1].tracks)
        assertEquals(60000L, days[1].ms)
    }
}
