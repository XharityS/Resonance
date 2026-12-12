package echostats

import kotlinx.datetime.*

data class PeriodArtist(val id: String, val name: String, val plays: Long, val previousShare: Double?, val seenBefore: Boolean)
data class ListeningPeriod(val first: LocalDate, val last: LocalDate, val days: Int, val plays: Long,
    val artists: List<PeriodArtist>, val track: String?, val effective: Double, val effectiveByTime: Double?, val richness: Int, val commonByPlays: Double, val commonByTime: Double?, val shift: Double?, val trackId: String? = null)

internal fun inverseSimpson(weights: Collection<Long>): Double? {
    val total = weights.sum().toDouble()
    if (total == 0.0) return null
    return 1.0 / weights.sumOf { weight ->
        val share = weight / total
        share * share
    }
}

private class PeriodSample(val first: LocalDate) {
    var last = first
    var days = 0
    var plays = 0L
    val artists = mutableMapOf<String, Long>()
    val time = mutableMapOf<String, Long>()
    val tracks = mutableMapOf<String, Long>()
    val halves = List(2) { mutableMapOf<String, Long>() }

    fun add(day: LocalDate, artist: String, track: String?, ms: Long) {
        if (plays == 0L || last != day) days++
        last = day
        plays++
        time.increment(artist, ms)
        artists.increment(artist)
        halves[days % 2].increment(artist)
        track?.let { tracks.increment(it) }
    }

    fun absorb(block: PeriodSample) {
        days += block.days
        plays += block.plays
        last = block.last
        block.artists.forEach { (id, count) -> artists.increment(id, count) }
        block.time.forEach { (id, ms) -> time.increment(id, ms) }
        block.tracks.forEach { (id, count) -> tracks.increment(id, count) }
    }
}

private fun MutableMap<String, Long>.increment(id: String, count: Long = 1) {
    this[id] = (this[id] ?: 0) + count
}

/** Four identified active days per evidence block, independent of month boundaries. */
internal class PeriodDetector {
    private val periods = mutableListOf<ListeningPeriod>()
    private val names = mutableMapOf<String, String>()
    private val titles = mutableMapOf<String, String>()
    private var block: PeriodSample? = null
    private var current: PeriodSample? = null
    private var previous: PeriodSample? = null
    private val seen = hashSetOf<String>()
    private var priorMix: Map<String, Long>? = null
    private var priorTotal = 0L
    private var change: Double? = null

    fun add(day: LocalDate, event: ListeningEvent) {
        val artist = event.artistId ?: return
        val open = block
        if (open != null && open.last != day) {
            val gap = open.last.daysUntil(day) > 30
            if (gap || open.days == 4) consume()
            if (gap) {
                close()
                previous = null
                priorMix = null
            }
        }
        names[artist] = event.artist ?: "Unknown"
        event.trackId?.let { titles[it] = event.title ?: "Unknown" }
        val sample = block ?: PeriodSample(day).also { block = it }
        sample.add(day, artist, event.trackId, event.playedMs)
    }

    private fun consume() {
        val next = block ?: return
        block = null
        val old = previous
        if (next.days == 4 && old != null) {
            val noise = maxOf(turnover(old.halves[0], old.halves[1])!!,
                turnover(next.halves[0], next.halves[1])!!)
            val split = old.halves.all { a -> next.halves.all { b -> turnover(a, b)!! > noise + 1e-10 } }
            if (split) {
                close()
                change = turnover(old.artists, next.artists)
            }
        }
        val period = current ?: PeriodSample(next.first).also { current = it }
        period.absorb(next)
        if (next.days == 4) previous = next
    }

    private fun close() {
        val period = current ?: return
        if (period.days >= 4) {
            val leaders = period.artists.entries.sortedByDescending { it.value }.take(4)
                .map { PeriodArtist(it.key, names.getValue(it.key), it.value,
                    priorMix?.let { prior -> (prior[it.key] ?: 0L).toDouble() / priorTotal }, it.key in seen) }
            val trackId = period.tracks.maxByOrNull { it.value }?.key
            periods += ListeningPeriod(period.first, period.last, period.days, period.plays, leaders,
                trackId?.let(titles::getValue),
                effectiveSize(period.artists.values)!!, effectiveSize(period.time.values), period.artists.size,
                inverseSimpson(period.artists.values)!!, inverseSimpson(period.time.values), change, trackId)
            priorMix = period.artists
            priorTotal = period.plays
        }
        seen.addAll(period.artists.keys)
        current = null
        change = null
    }

    fun finish(): List<ListeningPeriod> {
        consume()
        close()
        return periods.toList()
    }
}
