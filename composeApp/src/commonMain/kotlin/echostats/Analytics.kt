package echostats

import kotlin.math.ln
import kotlin.time.Instant
import kotlinx.datetime.*
import kotlinx.datetime.DateTimeUnit.Companion.DAY
import kotlinx.datetime.DateTimeUnit.Companion.MONTH
import kotlinx.datetime.DateTimeUnit.Companion.YEAR

data class DateRange(val first: LocalDate?, val last: LocalDate?) {
    fun filter(base: Filters, zone: TimeZone): Filters {
        require(first == null || last == null || first <= last)
        return base.copy(
            from = first?.atStartOfDayIn(zone)?.toEpochMilliseconds() ?: Long.MIN_VALUE,
            until = last?.plus(1, DAY)?.atStartOfDayIn(zone)?.toEpochMilliseconds() ?: Long.MAX_VALUE
        )
    }

    fun previous(): DateRange? {
        val start = first ?: return null
        val end = last ?: return null
        val days = start.daysUntil(end) + 1
        return DateRange(start.minus(days, DAY), start.minus(1, DAY))
    }
}

fun Period.range(today: LocalDate): DateRange {
    val month = LocalDate(today.year, today.month, 1)
    val year = LocalDate(today.year, 1, 1)
    return when (this) {
        Period.AllTime, Period.Custom -> DateRange(null, null)
        Period.Today -> DateRange(today, today)
        Period.Yesterday -> today.minus(1, DAY).let { DateRange(it, it) }
        Period.Last7 -> DateRange(today.minus(6, DAY), today)
        Period.Last30 -> DateRange(today.minus(29, DAY), today)
        Period.Last90 -> DateRange(today.minus(89, DAY), today)
        Period.ThisMonth -> DateRange(month, today)
        Period.LastMonth -> DateRange(month.minus(1, MONTH), month.minus(1, DAY))
        Period.ThisYear -> DateRange(year, today)
        Period.LastYear -> DateRange(year.minus(1, YEAR), year.minus(1, DAY))
    }
}

data class Point(val label: String, val ms: Long, val count: Long)
data class Discovery(val dimension: Dimension, val key: String, val name: String, val first: Long)
data class Rank(
    val key: String, val name: String, val subtitle: String?, val ms: Long, val count: Long,
    val first: Long, val last: Long, val tracks: Int, val skipRate: Double?,
    val activeDays: Int, val shuffleRate: Double?, val offlineRate: Double?
)

data class Session(
    val start: Long, val end: Long, val ms: Long, val count: Long, val artists: Int,
    val tracks: Int, val mainArtist: String?, val devices: List<String>, val coveredMs: Long = 0
) {
    val span get() = end - start
}

data class Interest(
    val key: String, val name: String, val first: LocalDate, val last: LocalDate,
    val events: Long, val share: Double, val score: Double
)

data class Summary(
    val ms: Long,
    val count: Long,
    val qualified: Long,
    val rankings: Map<Dimension, List<Rank>>,
    val timeline: List<Point>,
    val hours: List<Point>,
    val weekdays: List<Point>,
    val heat: List<Long>,
    val skipRate: Double?,
    val shuffleRate: Double?,
    val offlineRate: Double?,
    val artistDiversity: Double?,
    val trackDiversity: Double?,
    val repeatRate: Double?,
    val longestRepeat: Int,
    val streak: Int,
    val currentStreak: Int,
    val recentSessions: List<Session>,
    val sessionCount: Long,
    val averageSession: Long?,
    val longestSession: Session?,
    val discoveries: List<Discovery>,
    val startReasons: List<Point>,
    val endReasons: List<Point>,
    val phases: List<Interest>,
    val obsessions: List<Interest>,
    val journey: List<ListeningMonth> = emptyList(),
    val sequence: ArtistSequence? = null
) {
    fun ranks(dimension: Dimension) = rankings[dimension].orEmpty()
}

private class Counter {
    var count = 0L
    var ms = 0L
    private var knownSkip = 0L
    private var skipped = 0L
    private var knownShuffle = 0L
    private var shuffled = 0L
    private var knownOffline = 0L
    private var offline = 0L

    fun add(event: ListeningEvent) {
        count++
        ms += event.playedMs
        if (event.skipped != null) knownSkip++
        if (event.skipped == true) skipped++
        if (event.shuffle != null) knownShuffle++
        if (event.shuffle == true) shuffled++
        if (event.offline != null) knownOffline++
        if (event.offline == true) offline++
    }

    val skipRate get() = ratio(skipped, knownSkip)
    val shuffleRate get() = ratio(shuffled, knownShuffle)
    val offlineRate get() = ratio(offline, knownOffline)

    fun point(label: String) = Point(label, ms, count)
}

fun ratio(numerator: Long, denominator: Long): Double? =
    if (denominator > 0) numerator.toDouble() / denominator else null

fun diversity(counts: List<Long>): Double? {
    val frequencies = counts.filter { it > 0 }
    if (frequencies.isEmpty()) return null
    if (frequencies.size == 1) return 0.0
    val total = frequencies.sum().toDouble()
    return -frequencies.sumOf { val p = it / total; p * ln(p) } / ln(frequencies.size.toDouble())
}

private class RankCounter(val name: String, val subtitle: String?, val first: Long, val trackWindows: Boolean) {
    val counter = Counter()
    val tracks = hashSetOf<String>()
    var activeDays = 0
    private var lastDay: LocalDate? = null
    val daily = mutableListOf<DayTally>()
    var last = first

    fun add(event: ListeningEvent, day: LocalDate, trackSet: Boolean) {
        counter.add(event)
        last = event.timestamp
        if (trackSet) event.trackId?.let(tracks::add)
        if (trackWindows) {
            if (daily.lastOrNull()?.day != day) daily.add(DayTally(day))
            daily.last().apply { count++; ms += event.playedMs }
        }
        if (lastDay != day) {
            activeDays++
            lastDay = day
        }
    }

    fun rank(key: String) = Rank(key, name, subtitle, counter.ms, counter.count, first, last,
        tracks.size, counter.skipRate, activeDays, counter.shuffleRate, counter.offlineRate)
}

private class SessionCounter(event: ListeningEvent) {
    var start = event.timestamp - event.playedMs
    var end = event.timestamp
    var ms = 0L
    var count = 0L
    val artists = mutableMapOf<String, Long>()
    val tracks = hashSetOf<String>()
    val devices = linkedSetOf<String>()

    private data class Interval(val start: Long, val end: Long)
    private val intervals = ArrayDeque<Interval>()
    private var covered = 0L

    fun add(event: ListeningEvent) {
        var left = event.timestamp - event.playedMs
        while (intervals.isNotEmpty() && intervals.last().end >= left) {
            val previous = intervals.removeLast()
            covered -= previous.end - previous.start
            left = minOf(left, previous.start)
        }
        intervals.addLast(Interval(left, event.timestamp))
        covered += event.timestamp - left
        start = minOf(start, left)
        end = event.timestamp
        count++
        ms += event.playedMs
        event.artist?.let { artists[it] = (artists[it] ?: 0) + event.playedMs }
        event.trackId?.let(tracks::add)
        event.platform?.let(devices::add)
    }

    fun result() = Session(start, end, ms, count, artists.size, tracks.size,
        artists.maxByOrNull { it.value }?.key, devices.toList(), covered)
}

/** Feed selected intervals in end-time order before aggregating the same selection. */
internal class SessionBoundaries(private val gapMs: Long) {
    private val ends = ArrayDeque<Long>()

    fun add(end: Long, duration: Long) {
        val start = end - duration
        // This interval connects every trailing component it reaches, even across earlier gaps.
        while (ends.isNotEmpty() && start - ends.last() <= gapMs) ends.removeLast()
        ends.addLast(end)
    }

    fun startsSession(end: Long): Boolean {
        if (ends.isEmpty() || end <= ends.first()) return false
        ends.removeFirst()
        return true
    }
}

/** Accepts events ordered by playback end time. Retains aggregates and the most recent sessions. */
internal class Analytics(
    private val zone: TimeZone,
    private val boundaries: SessionBoundaries,
    private val asOf: LocalDate,
    private val includeInterest: Boolean = false,
    includeJourney: Boolean = false
) {
    private val transitions = if (includeInterest) ArtistTransitions() else null
    private val journey = if (includeJourney) JourneyAccumulator() else null
    private val totals = Counter()
    private val ranks = Dimension.entries.associateWith { linkedMapOf<String, RankCounter>() }
    private val days = linkedMapOf<LocalDate, Counter>()
    private val hours = List(24) { Counter() }
    private val weekdays = List(7) { Counter() }
    private val heat = LongArray(168)
    private val startReasons = linkedMapOf<String, Counter>()
    private val endReasons = linkedMapOf<String, Counter>()
    private val recent = ArrayDeque<Session>()
    private var session: SessionCounter? = null
    private var longest: Session? = null
    private var sessionSpan = 0L
    private var sessionCount = 0L
    private var qualified = 0L
    private var consecutive = 0
    private var longestRepeat = 0
    private var lastTrack: String? = null

    fun add(event: ListeningEvent) {
        val local = Instant.fromEpochMilliseconds(event.timestamp).toLocalDateTime(zone)
        val day = local.date
        val weekday = day.dayOfWeek.ordinal
        journey?.add(day, event)
        totals.add(event)
        if (event.playedMs >= 30_000) qualified++
        days.getOrPut(day, ::Counter).add(event)
        hours[local.hour].add(event)
        weekdays[weekday].add(event)
        heat[weekday * 24 + local.hour] += event.playedMs
        event.startReason?.let { startReasons.getOrPut(it, ::Counter).add(event) }
        event.endReason?.let { endReasons.getOrPut(it, ::Counter).add(event) }

        rank(Dimension.Artist, event.artistId, event.artist, null, event, day)
        rank(Dimension.Track, event.trackId, event.title, listOfNotNull(event.artist, event.album)
            .joinToString(" · ").ifBlank { null }, event, day)
        rank(Dimension.Album, event.albumId, event.album, event.artist, event, day)
        rank(Dimension.Device, event.platform, event.platform, null, event, day)

        consecutive = when {
            event.trackId == null -> 0
            event.trackId == lastTrack -> consecutive + 1
            else -> 1
        }
        lastTrack = event.trackId
        longestRepeat = maxOf(longestRepeat, consecutive)

        val newSession = session == null || boundaries.startsSession(event.timestamp)
        transitions?.add(event, newSession)
        if (newSession) {
            closeSession()
            session = SessionCounter(event)
        }
        session?.add(event)
    }

    private fun rank(dimension: Dimension, key: String?, name: String?, subtitle: String?, event: ListeningEvent, day: LocalDate) {
        if (key == null) return
        ranks.getValue(dimension).getOrPut(key) { RankCounter(name ?: "Unknown", subtitle, event.timestamp,
            includeInterest && (dimension == Dimension.Artist || dimension == Dimension.Track)) }
            .add(event, day, dimension != Dimension.Track)
    }

    private fun closeSession() {
        val completed = session?.result() ?: return
        session = null
        sessionCount++
        sessionSpan += completed.span
        if (completed.span > (longest?.span ?: -1)) longest = completed
        recent.addFirst(completed)
        if (recent.size > 200) recent.removeLast()
    }

    private fun interest(dimension: Dimension, ordered: List<LocalDate>): List<Interest> {
        val window = if (dimension == Dimension.Artist) 14 else 7
        val totals = DailyTotals(ordered.map { day -> days.getValue(day).let { DayTally(day, it.count, it.ms) } })
        return ranks.getValue(dimension).mapNotNull { (key, rank) ->
            val series = rank.daily
            var startIndex = 0
            var time = 0L
            var count = 0L
            var best: Interest? = null
            for ((index, day) in series.withIndex()) {
                time += day.ms
                count += day.count
                val start = day.day.minus(window - 1, DAY)
                while (series[startIndex].day < start) {
                    count -= series[startIndex].count
                    time -= series[startIndex++].ms
                }
                val allTime = totals.between(start, day.day)
                val share = ratio(time, allTime) ?: continue
                val score = if (dimension == Dimension.Artist) {
                    if (count < 5 || share < 0.35 || index - startIndex < 1) continue
                    share * ln(1.0 + count)
                } else {
                    if (count < 3) continue
                    val concentration = count.toDouble() / rank.counter.count
                    val span = 1 + series[startIndex].day.daysUntil(day.day)
                    ln(count.toDouble()) * share * concentration / kotlin.math.sqrt(span.toDouble())
                }
                if (score > (best?.score ?: 0.0)) {
                    best = Interest(key, rank.name, series[startIndex].day, day.day, count, share, score)
                }
            }
            best
        }.sortedByDescending { it.score }.take(12)
    }

    fun finish(discoveries: List<Discovery> = emptyList()): Summary {
        closeSession()
        val ranking = ranks.mapValues { (_, entries) ->
            entries.map { (id, value) -> value.rank(id) }.sortedByDescending { it.ms }
        }
        val tracks = ranking.getValue(Dimension.Track).map { it.count }
        val ordered = days.keys.sorted()
        var streak = 0
        var longestStreak = 0
        var previous: LocalDate? = null
        for (day in ordered) {
            streak = if (previous?.plus(1, DAY) == day) streak + 1 else 1
            longestStreak = maxOf(longestStreak, streak)
            previous = day
        }
        return Summary(
            totals.ms, totals.count, qualified, ranking,
            ordered.map { days.getValue(it).point(it.toString()) },
            hours.mapIndexed { hour, counter -> counter.point(hour.toString().padStart(2, '0') + ":00") },
            weekdays.mapIndexed { day, counter -> counter.point(DayOfWeek.entries[day].name.lowercase().take(3)) },
            heat.toList(), totals.skipRate, totals.shuffleRate, totals.offlineRate,
            diversity(ranking.getValue(Dimension.Artist).map { it.count }), diversity(tracks),
            ratio(tracks.sum() - tracks.size, tracks.sum()), longestRepeat,
            longestStreak, if (previous == asOf || previous == asOf.minus(1, DAY)) streak else 0,
            recent.toList(), sessionCount, sessionCount.takeIf { it > 0 }?.let { sessionSpan / it },
            longest,
            discoveries.filter { discovery -> ranks.getValue(discovery.dimension)[discovery.key]?.first == discovery.first },
            startReasons.map { (reason, count) -> count.point(reason) },
            endReasons.map { (reason, count) -> count.point(reason) },
            if (includeInterest) interest(Dimension.Artist, ordered) else emptyList(),
            if (includeInterest) interest(Dimension.Track, ordered) else emptyList(),
            journey?.finish().orEmpty(), transitions?.finish()
        )
    }
}

private data class DayTally(val day: LocalDate, var count: Long = 0, var ms: Long = 0)

private class DailyTotals(private val daily: List<DayTally>) {
    private val sums = LongArray(daily.size + 1).apply {
        daily.forEachIndexed { index, tally -> this[index + 1] = this[index] + tally.ms }
    }

    fun between(start: LocalDate, end: LocalDate): Long = sums[index(end.plus(1, DAY))] - sums[index(start)]

    private fun index(day: LocalDate): Int {
        val index = daily.binarySearchBy(day, selector = DayTally::day)
        return if (index >= 0) index else -index - 1
    }
}
