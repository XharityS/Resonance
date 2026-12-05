package echostats

import kotlin.test.*
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class AnalyticsTest {
    @Test
    fun dstBoundariesUseLocalCalendarDates() {
        val date = LocalDate(2025, 3, 9)
        val filter = DateRange(date, date).filter(Filters(), TimeZone.of("America/New_York"))
        assertEquals(Instant.parse("2025-03-09T05:00:00Z").toEpochMilliseconds(), filter.from)
        assertEquals(23 * 3_600_000L, filter.until - filter.from)
        assertEquals(DateRange(LocalDate(2025, 3, 3), date), Period.Last7.range(date))
        assertEquals(DateRange(LocalDate(2025, 2, 24), LocalDate(2025, 3, 2)), Period.Last7.range(date).previous())
    }

    @Test
    fun nullableFlagsEntropyAndSessionThreshold() {
        val analytics = Analytics(TimeZone.UTC, 30 * 60_000L, LocalDate(2026, 1, 2))
        val first = event("2026-01-01T22:00:00Z", "one", true)
        val second = event("2026-01-01T22:30:30Z", "one", null)
        val third = event("2026-01-02T00:00:30Z", "two", false)
        val discovery = Discovery(Dimension.Track, requireNotNull(third.trackId), "Track two", third.timestamp)
        val alreadyKnown = Discovery(Dimension.Track, requireNotNull(first.trackId), "Track one", first.timestamp - 1)
        listOf(first, second, third).forEach(analytics::add)
        val result = analytics.finish(listOf(discovery, alreadyKnown))
        assertEquals(90_000L, result.ms)
        assertEquals(2L, result.sessionCount)
        assertEquals(1_860_000L, result.longestSession?.span)
        assertEquals(2, result.longestRepeat)
        assertEquals(2, result.streak)
        assertEquals(.5, result.skipRate)
        assertEquals(1.0 / 3, result.repeatRate)
        assertEquals(listOf(discovery), result.discoveries)
        assertEquals(1.0, diversity(listOf(1, 1)))
        assertNull(diversity(emptyList()))
        assertNull(ratio(0, 0))
    }

    private fun event(time: String, track: String, skipped: Boolean?) = requireNotNull(parseSpotify(
        Json.parseToJsonElement("""
            {"ts":"$time","ms_played":30000,"spotify_track_uri":"spotify:track:$track",
             "master_metadata_track_name":"Track $track","skipped":$skipped}
        """.trimIndent()).jsonObject
    ))
}
