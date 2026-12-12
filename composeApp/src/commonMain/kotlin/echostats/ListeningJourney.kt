package echostats

import kotlin.math.exp
import kotlin.math.ln
import kotlinx.datetime.LocalDate

/** Effective number of equally weighted categories (Hill number of order one). */
internal fun effectiveSize(weights: Collection<Long>): Double? {
    val total = weights.sum().toDouble()
    if (total == 0.0) return null
    return exp(-weights.sumOf {
        val p = it / total
        if (p > 0) p * ln(p) else 0.0
    })
}

/** Fraction of probability mass that would have to move to turn A into B. */
internal fun turnover(a: Map<String, Long>, b: Map<String, Long>): Double? {
    val left = a.values.sum().toDouble()
    val right = b.values.sum().toDouble()
    if (left == 0.0 || right == 0.0) return null
    val overlap = a.entries.sumOf { (key, w) -> minOf(w / left, (b[key] ?: 0L) / right) }
    return (1.0 - overlap).coerceIn(0.0, 1.0)
}

data class ArtistShift(val name: String, val shareChange: Double, val id: String? = null, val a: Long = 0, val b: Long = 0)

data class MixPath(val start: LocalDate, val endpointChange: Double, val totalMovement: Double)

data class ListeningMonth(
    val firstDay: LocalDate, val lastDay: LocalDate, val activeDays: Int, val events: Long,
    val identified: Long, val byPlays: Double?, val byTime: Double?,
    val turnover: Double?, val returningPlays: Long, val replicatedShift: Boolean,
    val largestGain: ArtistShift?, val largestLoss: ArtistShift?, val path: MixPath? = null
)

internal class JourneyAccumulator {
    private val months = mutableListOf<ListeningMonth>()
    private val seen = hashSetOf<String>()
    private val supportedHistory = ArrayDeque<Map<String, Long>>()
    private var previous: Map<String, Long> = emptyMap()
    private var previousHalves = listOf<Map<String, Long>>()
    private var halves = List(2) { mutableMapOf<String, Long>() }
    private var supportedDays = 0
    private var lastKnownDay: LocalDate? = null
    private val names = mutableMapOf<String, String>()
    private var counts = mutableMapOf<String, Long>()
    private val time = mutableMapOf<String, Long>()
    private var first: LocalDate? = null
    private var last: LocalDate? = null
    private var days = 0
    private var events = 0L
    private var returning = 0L

    fun add(day: LocalDate, event: ListeningEvent) {
        val start = first
        if (start != null && (start.year != day.year || start.month != day.month)) {
            closeMonth()
        }
        if (first == null) first = day
        if (last != day) days++
        last = day
        events++
        val artist = event.artistId ?: return
        if (artist !in names) names[artist] = event.artist ?: "Unknown"
        if (lastKnownDay != day) {
            supportedDays++
            lastKnownDay = day
        }
        val half = halves[supportedDays % 2]
        half[artist] = (half[artist] ?: 0) + 1
        counts[artist] = (counts[artist] ?: 0) + 1
        time[artist] = (time[artist] ?: 0) + event.playedMs
        if (artist in seen) returning++
    }

    private fun closeMonth() {
        val start = first ?: return
        val prior = months.lastOrNull()?.firstDay
        val adjacent = prior != null && (start.year - prior.year) * 12 + start.month.ordinal - prior.month.ordinal == 1
        val supported = supportedDays >= 8
        val replicated = if (adjacent && supported && previousHalves.size == 2) {
            val variation = maxOf(turnover(halves[0], halves[1])!!, turnover(previousHalves[0], previousHalves[1])!!)
            previousHalves.all { old -> halves.all { new -> turnover(old, new)!! > variation + 1e-10 } }
        } else false
        val identified = counts.values.sum()
        val priorCount = previous.values.sum()
        var gain: ArtistShift? = null
        var loss: ArtistShift? = null
        if (adjacent && priorCount > 0 && identified > 0) {
            for (key in previous.keys + counts.keys) {
                val change = (counts[key] ?: 0L).toDouble() / identified - (previous[key] ?: 0L).toDouble() / priorCount
                if (change > (gain?.shareChange ?: 0.0)) gain = ArtistShift(names.getValue(key), change)
                if (change < (loss?.shareChange ?: 0.0)) loss = ArtistShift(names.getValue(key), change)
            }
        }
        val step = if (adjacent) turnover(previous, counts) else null
        if (!supported || !adjacent) supportedHistory.clear()
        val path = if (supportedHistory.size == 3) {
            val startMonth = months[months.size - 3]
            val movement = months[months.size - 2].turnover!! + months.last().turnover!! + requireNotNull(step)
            MixPath(startMonth.firstDay, requireNotNull(turnover(supportedHistory.removeFirst(), counts)), movement)
        } else null
        if (supported) supportedHistory.addLast(counts)
        months += ListeningMonth(start, requireNotNull(last), days, events, identified,
            effectiveSize(counts.values), effectiveSize(time.values),
            step, returning, replicated, gain, loss, path)
        seen.addAll(counts.keys)
        previousHalves = if (supported) halves else emptyList()
        halves = List(2) { mutableMapOf() }
        supportedDays = 0
        lastKnownDay = null
        previous = counts
        counts = mutableMapOf()
        time.clear()
        first = null
        last = null
        days = 0
        events = 0
        returning = 0
    }

    fun finish(): List<ListeningMonth> {
        closeMonth()
        return months.toList()
    }
}

internal data class ArtistComparison(val turnover: Double?, val playsA: Long, val playsB: Long,
    val shared: Int, val changes: List<Pair<String, Long>>, val shareMovers: List<ArtistShift>)

internal fun compareArtists(a: List<Rank>, b: List<Rank>): ArtistComparison {
    val current = a.associateBy { it.key }
    val prior = b.associateBy { it.key }
    val changes = (current.keys + prior.keys).map { key ->
        val left = current[key]
        val right = prior[key]
        (left ?: requireNotNull(right)).name to ((left?.ms ?: 0L) - (right?.ms ?: 0L))
    }
    val playsA = a.sumOf { it.count }
    val playsB = b.sumOf { it.count }
    val movers = if (playsA == 0L || playsB == 0L) emptyList() else (current.keys + prior.keys).map { key ->
        val left = current[key]
        val right = prior[key]
        ArtistShift((left ?: requireNotNull(right)).name,
            (left?.count ?: 0L).toDouble() / playsA - (right?.count ?: 0L).toDouble() / playsB, key, left?.count ?: 0L, right?.count ?: 0L)
    }.filter { kotlin.math.abs(it.shareChange) > 1e-10 }
        .sortedByDescending { kotlin.math.abs(it.shareChange) }
        .let { sorted -> sorted.filter { it.shareChange > 0 }.take(3) + sorted.filter { it.shareChange < 0 }.take(3) }
    return ArtistComparison(turnover(a.associate { it.key to it.count }, b.associate { it.key to it.count }),
        playsA, playsB, current.keys.count { it in prior },
        changes.filter { it.second > 0 }.sortedByDescending { it.second }.take(4) +
            changes.filter { it.second < 0 }.sortedBy { it.second }.take(4), movers)
}
