package echostats

import kotlin.time.Instant
import kotlinx.datetime.*

internal val ListeningEvent.qualifiedStream get() = playedMs >= 30_000

internal data class DailyRecord(
    val first: Long, val last: Long, val ms: Long, val events: Long,
    val streams: Long, val artists: Int, val tracks: Int
) {
    fun metric(index: Int): Long? = when (index) {
        0 -> ms
        1 -> events
        2 -> streams
        3 -> artists.toLong().takeIf { it > 0 }
        else -> tracks.toLong().takeIf { it > 0 }
    }
}

// Ordered cursor. Distinct identifiers are retained for only the open local day.
internal class CalendarAccumulator(private val zone: TimeZone) {
    private val result = linkedMapOf<LocalDate, DailyRecord>()
    private val artists = hashSetOf<String>()
    private val tracks = hashSetOf<String>()
    private var day: LocalDate? = null
    private var first = 0L
    private var last = 0L
    private var ms = 0L
    private var events = 0L
    private var streams = 0L

    private fun flush() {
        day?.let { result[it] = DailyRecord(first, last, ms, events, streams, artists.size, tracks.size) }
    }

    fun add(event: ListeningEvent) {
        val date = Instant.fromEpochMilliseconds(event.timestamp).toLocalDateTime(zone).date
        if (date != day) {
            flush()
            day = date
            first = event.timestamp
            ms = 0
            events = 0
            streams = 0
            artists.clear()
            tracks.clear()
        }
        last = event.timestamp
        ms += event.playedMs
        events++
        if (event.qualifiedStream) streams++
        event.artistId?.let(artists::add)
        event.trackId?.let(tracks::add)
    }

    fun finish(): Map<LocalDate, DailyRecord> {
        flush()
        return result
    }
}

internal fun calendarWeeks(first: LocalDate, until: LocalDate): List<List<LocalDate?>> {
    val offset = first.dayOfWeek.ordinal
    val days = first.daysUntil(until)
    return List((offset + days + 6) / 7) { week ->
        List(7) { row ->
            val index = week * 7 + row - offset
            if (index in 0 until days) first.plus(index, DateTimeUnit.DAY) else null
        }
    }
}

// Sum numerators and denominators before division. SeriesChart must not sum percentages.
internal fun entitySeries(entity: List<Point>, scope: List<Point>, share: Boolean): List<Point> {
    val observed = entity.associateBy { it.label }
    val step = (scope.size + 119) / 120
    return scope.chunked(step.coerceAtLeast(1)).mapNotNull { group ->
        val label = if (group.size == 1) group.first().label else "${group.first().label} – ${group.last().label}"
        val ms = group.sumOf { observed[it.label]?.ms ?: 0L }
        val count = group.sumOf { observed[it.label]?.count ?: 0L }
        if (!share) Point(label, ms, count) else {
            val fraction = ratio(ms, group.sumOf { it.ms }) ?: return@mapNotNull null
            Point(label, kotlin.math.round(fraction * 10_000).toLong(), count)
        }
    }
}

internal fun artistSlots(ids: List<String>, size: Int): Map<String, Int> {
    require(ids.size <= size)
    val result = mutableMapOf<String, Int>()
    for (id in ids.sorted()) {
        var slot = id.hashCode().mod(size)
        while (slot in result.values) slot = (slot + 1) % size
        result[id] = slot
    }
    return result
}
