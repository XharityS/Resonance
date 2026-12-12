package echostats

import app.cash.sqldelight.Query
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import echostats.db.EchoDatabase
import echostats.db.Listening_event
import java.io.OutputStream
import java.io.Writer
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.coroutineContext
import kotlin.time.Clock
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.*

internal enum class DiscoveryScope { None, Artists, All }

internal class Store(internal val driver: SqlDriver, private val path: Path? = null,
    private val open: ((Path) -> Store)? = null, val restoreEnabled: Boolean = false) : AutoCloseable {
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val restoreFiles by lazy { RestoreFiles(requireNotNull(path).toAbsolutePath(), requireNotNull(open)) }

    internal var restoreHook: (RestoreStep) -> Unit = {}
    @Volatile private var generation = 0L
    @Volatile private var replacing = false
    private var needsRestart = false

    // A failed END TRANSACTION can leave the connection in an open transaction.
    // Do not show or export its potentially uncommitted view.
    private suspend fun <T> readStore(block: suspend () -> T) = withContext(worker) {
        check(!needsRestart)
        block()
    }

    // Reject work submitted during a replacement or queued across a commit.
    private suspend fun <T> mutate(block: suspend () -> T): T {
        val expected = generation
        check(!replacing)
        return withContext(worker) {
            check(!needsRestart && expected == generation)
            block()
        }
    }

    suspend fun recoveryInventory() = withContext(worker) {
        if (path == null || open == null) RecoveryInventory(emptyList(), false)
        else restoreFiles.inventory(driver, coroutineContext::ensureActive)
    }

    suspend fun deleteRecovery(item: Recovery) = mutate {
        restoreFiles.delete(driver, item, coroutineContext::ensureActive)
    }

    suspend fun stageBackup(selected: Recovery? = null, source: () -> java.io.InputStream): RestoreCandidate {
        check(restoreEnabled)
        var staged: RestoreCandidate? = null
        try {
            return readStore {
                val context = coroutineContext
                restoreFiles.stage(driver, source, selected) { restoreHook(it); context.ensureActive() }.also { staged = it }
            }
        } catch (e: Exception) {
            staged?.let { discardBackup(it) }
            throw e
        }
    }

    suspend fun discardBackup(candidate: RestoreCandidate) = withContext(NonCancellable + worker) {
        candidate.workspace.close()
    }

    suspend fun restore(candidate: RestoreCandidate, attempt: RestoreAttempt = RestoreAttempt(),
        beforeCommit: () -> Unit = {}): Path {
        check(restoreEnabled)
        return mutate {
            val context = coroutineContext
            replacing = true
            try {
                restoreFiles.activate(driver, candidate, attempt) { step ->
                    restoreHook(step)
                    if (step == RestoreStep.BeforeCommit) beforeCommit()
                    context.ensureActive()
                }
                checkNotNull(attempt.published)
            } finally {
                if (attempt.status == CommitStatus.Committed || attempt.status == CommitStatus.Uncertain) {
                    needsRestart = attempt.status == CommitStatus.Uncertain
                    generation++
                    invalidateHistory()
                }
                replacing = false
                try {
                    candidate.workspace.close()
                } finally {
                    restoreHook(RestoreStep.Cleanup)
                }
            }
        }
    }

    private val database = EchoDatabase(driver)
    private val history = database.historyQueries
    private val importer = SpotifyImport()
    private data class SummaryKey(val filters: Filters, val zone: TimeZone, val gap: Long,
        val today: LocalDate, val interest: Boolean, val journey: Boolean, val revision: Int)
    private data class CachedSummary(val scope: DiscoveryScope, val summary: Summary)
    private val summaries = linkedMapOf<SummaryKey, CachedSummary>()
    private val discoveries = mutableMapOf<DiscoveryScope, List<Discovery>>()
    private var filteredCount: Pair<Filters, Long>? = null

    private var calendarKey: Triple<Filters, TimeZone, Int>? = null
    private var daily = emptyMap<LocalDate, DailyRecord>()

    suspend fun calendar(filters: Filters, zone: TimeZone, revision: Int) = readStore {
        val key = Triple(filters, zone, revision)
        if (key != calendarKey) {
            val accumulator = CalendarAccumulator(zone)
            val context = coroutineContext
            stream(analyticsRows(filters), context::ensureActive, accumulator::add)
            context.ensureActive()
            daily = accumulator.finish()
            calendarKey = key
        }
        daily
    }

    private fun invalidateHistory() {
        calendarKey = null
        daily = emptyMap()
        discoveries.clear()
        summaries.clear()
        filteredCount = null
    }

    suspend fun preview(files: ImportSelection, progress: (Long) -> Unit = {}) = readStore {
        importer.scan(files, coroutineContext, progress)
    }

    suspend fun import(files: ImportSelection, progress: (Long) -> Unit = {}): ImportResult = mutate {
        val context = coroutineContext
        val started = TimeSource.Monotonic.markNow()
        val seen = hashMapOf<String, Long>()
        val result = history.transactionWithResult {
            history.beginBatch(Clock.System.now().toEpochMilliseconds())
            val batch = history.lastBatch().executeAsOne()
            var added = 0L
            val scan = importer.scan(files, context, progress) { event ->
                val occurrence = (seen[event.id] ?: 0L) + 1
                seen[event.id] = occurrence
                added += history.insertEvent(
                    event.id, occurrence, event.timestamp, event.playedMs, event.title, event.artist, event.album,
                    event.trackId, event.artistId, event.albumId, event.sourceTrackId, event.type.name,
                    event.platform, event.country, event.startReason, event.endReason, event.shuffle.asDb(),
                    event.skipped.asDb(), event.offline.asDb(), event.incognito.asDb(), event.source, batch
                ).value
            }
            check(scan.valid > 0) { "No Spotify playback records were found." }
            context.ensureActive()
            val elapsed = started.elapsedNow().inWholeMilliseconds
            history.finishBatch(scan.files.toLong(), scan.records, added, scan.invalid,
                scan.malformedFiles.toLong(), scan.first, scan.last, elapsed, batch)
            ImportResult(scan, added, elapsed)
        }
        invalidateHistory()
        result
    }

    suspend fun summary(
        filters: Filters, zone: TimeZone, gapMs: Long, asOf: LocalDate, interest: Boolean = false, journey: Boolean = false,
        discovery: DiscoveryScope = DiscoveryScope.All, revision: Int = 0
    ): Summary = readStore {
        val context = coroutineContext
        val key = SummaryKey(filters, zone, gapMs, asOf, interest, journey, revision)
        val cached = summaries[key]
        if (cached != null && cached.scope >= discovery) {
            summaries.remove(key)
            summaries[key] = cached
            return@readStore when {
                cached.scope == discovery -> cached.summary
                discovery == DiscoveryScope.None -> cached.summary.copy(discoveries = emptyList())
                else -> cached.summary.copy(discoveries = cached.summary.discoveries.filter { it.dimension == Dimension.Artist })
            }
        }
        val firsts = if (discovery == DiscoveryScope.None) emptyList() else firstDiscoveries(discovery)
        val boundaries = SessionBoundaries(gapMs)
        val intervals = history.filteredIntervals(filters.from, filters.until, filters.minimumMs, filters.artist, filters.track,
            filters.album, filters.device, filters.country, filters.type?.name, filters.shuffle.asDb(), filters.skipped.asDb(),
            filters.offline.asDb(), filters.incognito.asDb(), filters.search)
        intervals.execute { cursor ->
            var row = 0
            while (cursor.next().value) {
                if (row++ % 128 == 0) context.ensureActive()
                val interval = intervals.mapper(cursor)
                boundaries.add(interval.played_at, interval.duration_ms)
            }
            QueryResult.Unit
        }.value
        val analyzer = Analytics(zone, boundaries, asOf, interest, journey, context::ensureActive)
        stream(analyticsRows(filters), context::ensureActive, analyzer::add)
        analyzer.finish(firsts).also { result ->
            context.ensureActive()
            summaries.remove(key)
            if (summaries.size == 2) summaries.remove(summaries.keys.first())
            summaries[key] = CachedSummary(discovery, result)
        }
    }

    private fun firstDiscoveries(scope: DiscoveryScope): List<Discovery> = discoveries.getOrPut(scope) {
        val all = discoveries[DiscoveryScope.All]
        if (scope == DiscoveryScope.Artists && all != null) {
            all.filter { it.dimension == Dimension.Artist }
        } else {
            history.discoveries(if (scope == DiscoveryScope.Artists) 1L else 0L) { dimension, id, name, first ->
                Discovery(Dimension.entries[dimension.toInt()], requireNotNull(id), name ?: "Unknown", requireNotNull(first))
            }.executeAsList()
        }
    }

    suspend fun page(filters: Filters, ascending: Boolean, offset: Long, size: Long = 80) = readStore {
        val query = if (ascending) {
            history.historyPage(filters.from, filters.until, filters.minimumMs, filters.artist, filters.track,
                filters.album, filters.device, filters.country, filters.type?.name, filters.shuffle.asDb(),
                filters.skipped.asDb(), filters.offline.asDb(), filters.incognito.asDb(), filters.search, size, offset)
        } else {
            history.historyPageNewest(filters.from, filters.until, filters.minimumMs, filters.artist, filters.track,
                filters.album, filters.device, filters.country, filters.type?.name, filters.shuffle.asDb(),
                filters.skipped.asDb(), filters.offline.asDb(), filters.incognito.asDb(), filters.search, size, offset)
        }
        query.executeAsList().map(Listening_event::event)
    }

    suspend fun spotifyDestination(trackId: String): SpotifyDestination? = readStore {
        SpotifyDestination.parse(trackId)?.takeIf {
            history.hasSpotifySource(trackId, it.type.name).executeAsOne()
        }
    }

    suspend fun count(filters: Filters) = readStore {
        filteredCount?.takeIf { it.first == filters }?.let { return@readStore it.second }
        history.filteredCount(filters.from, filters.until, filters.minimumMs, filters.artist, filters.track,
            filters.album, filters.device, filters.country, filters.type?.name, filters.shuffle.asDb(), filters.skipped.asDb(),
            filters.offline.asDb(), filters.incognito.asDb(), filters.search).executeAsOne().also { filteredCount = filters to it }
    }

    suspend fun coverage() = readStore {
        val result = LibraryCoverage()
        val context = coroutineContext
        stream(exportRows(Filters()), context::ensureActive) { result.add(it.event()) }
        result
    }

    suspend fun allCount() = readStore { history.allCount().executeAsOne() }
    suspend fun batches() = readStore { history.batches().executeAsList() }
    suspend fun countries() = readStore { history.countries().executeAsList() }

    suspend fun preferences() = readStore {
        history.preferences().executeAsList().associate { it.key to it.value_ }
    }

    suspend fun savePreferences(values: Map<String, String>) = mutate {
        history.transaction { values.forEach(history::savePreference) }
    }

    suspend fun clear() = mutate {
        history.transaction {
            history.clearEvents()
            history.clearBatches()
        }
        invalidateHistory()
    }

    suspend fun export(destination: Path, filters: Filters, csv: Boolean = false) = readStore {
        val context = coroutineContext
        verifyDestination(destination)
        val temporary = Files.createTempFile(destination.toAbsolutePath().parent, ".echostats-", ".tmp")
        try {
            Files.newBufferedWriter(temporary).use { writeHistory(it, filters, csv, context::ensureActive) }
            context.ensureActive()
            Files.move(temporary, destination, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
        Unit
    }

    suspend fun export(filters: Filters, csv: Boolean = false, destination: () -> OutputStream) = readStore {
        val context = coroutineContext
        destination().bufferedWriter().use { writeHistory(it, filters, csv, context::ensureActive) }
    }

    private fun writeHistory(writer: Writer, filters: Filters, csv: Boolean, checkActive: () -> Unit) {
        if (csv) {
            writer.write("timestamp_utc,played_ms,track,artist,album,type,platform,country,reason_start,reason_end,skipped,offline,shuffle,incognito\r\n")
            stream(exportRows(filters), checkActive) { row ->
                val event = row.event()
                writer.write(listOf(kotlin.time.Instant.fromEpochMilliseconds(event.timestamp).toString(),
                    event.playedMs.toString(), event.title, event.artist, event.album, event.type.name,
                    event.platform, event.country, event.startReason, event.endReason, event.skipped?.toString(),
                    event.offline?.toString(), event.shuffle?.toString(), event.incognito?.toString())
                    .joinToString(",", postfix = "\r\n", transform = ::csvField))
            }
            return
        }
        writer.write("[")
        var comma = false
        stream(exportRows(filters), checkActive) { row ->
            val event = row.event()
            if (comma) writer.write(",")
            comma = true
            writer.write("\n")
            writer.write(buildJsonObject {
                put("timestamp", kotlin.time.Instant.fromEpochMilliseconds(event.timestamp).toString())
                put("playedMs", event.playedMs)
                put("track", event.title)
                put("artist", event.artist)
                put("album", event.album)
                put("type", event.type.name)
                put("platform", event.platform)
                put("country", event.country)
                put("reasonStart", event.startReason)
                put("reasonEnd", event.endReason)
                event.skipped?.let { put("skipped", it) }
                event.offline?.let { put("offline", it) }
                event.shuffle?.let { put("shuffle", it) }
                event.incognito?.let { put("incognito", it) }
            }.toString())
        }
        writer.write("\n]\n")
    }

    suspend fun backup(destination: Path) = readStore {
        verifyDestination(destination)
        check(!Files.exists(destination)) { "The backup destination must be a new file." }
        driver.execute(null, "VACUUM INTO ?", 1) { bindString(0, destination.toAbsolutePath().toString()) }
        Unit
    }

    suspend fun backup(cache: Path, destination: () -> OutputStream): Unit = readStore {
        val folder = Files.createTempDirectory(cache, "echostats-backup-")
        val temporary = folder.resolve("history.db")
        try {
            backup(temporary)
            Files.newInputStream(temporary).use { input ->
                destination().use { input.copyTo(it) }
            }
        } finally {
            Files.deleteIfExists(temporary)
            Files.deleteIfExists(folder)
        }
    }

    private fun verifyDestination(destination: Path) {
        val databasePath = path ?: return
        val normalized = destination.toAbsolutePath().normalize()
        require(open == null || !restoreFiles.reserved(normalized)) { "Choose a destination outside recovery storage." }
        require(databasePath.toAbsolutePath().normalize() != normalized &&
            (!Files.exists(normalized) || !Files.isSameFile(databasePath, normalized))) {
            "The destination cannot be the active database file."
        }
    }

    private fun analyticsRows(filters: Filters) =
        history.analyticsRows(filters.from, filters.until, filters.minimumMs, filters.artist, filters.track,
            filters.album, filters.device, filters.country, filters.type?.name, filters.shuffle.asDb(), filters.skipped.asDb(),
            filters.offline.asDb(), filters.incognito.asDb(), filters.search
        ) { time, duration, title, artist, album, track, artistId, albumId, kind, device, start, end, shuffle, skipped, offline ->
            // Analytics needs playback attributes. Export and History retain the full original row.
            ListeningEvent("", time, duration, title, artist, album, track, artistId, albumId, null,
                ContentType.valueOf(kind), device, null, start, end, shuffle?.let { it != 0L },
                skipped?.let { it != 0L }, offline?.let { it != 0L }, null, "")
        }

    private fun exportRows(filters: Filters) =
        history.filtered(filters.from, filters.until, filters.minimumMs, filters.artist, filters.track,
            filters.album, filters.device, filters.country, filters.type?.name, filters.shuffle.asDb(), filters.skipped.asDb(),
            filters.offline.asDb(), filters.incognito.asDb(), filters.search)

    private fun <T : Any> stream(query: Query<T>, checkActive: () -> Unit, consume: (T) -> Unit) {
        query.execute { cursor ->
            var row = 0
            while (cursor.next().value) {
                if (row++ % 128 == 0) checkActive()
                consume(query.mapper(cursor))
            }
            QueryResult.Unit
        }.value
    }

    override fun close() = driver.close()
}

private fun Listening_event.event() = ListeningEvent(
    fingerprint + ":" + occurrence, played_at, duration_ms, title, artist, album, track_id, artist_id,
    album_id, uri, ContentType.valueOf(kind), device, country, start_reason, end_reason, shuffle?.let { it != 0L },
    skipped?.let { it != 0L }, offline?.let { it != 0L }, incognito?.let { it != 0L }, source
)

private fun Boolean?.asDb(): Long? = this?.let { if (it) 1L else 0L }

internal fun csvField(raw: String?): String {
    if (raw == null) return ""
    val first = raw.trimStart { it.isWhitespace() || it == '\uFEFF' }.firstOrNull()
    val text = if (first != null && first in "=+-@" || raw.firstOrNull() in listOf('\t', '\r', '\n')) "'$raw" else raw
    return "\"" + text.replace("\"", "\"\"") + "\""
}

internal class LibraryCoverage {
    var count = 0L
    var first = 0L
    var last = 0L
    var qualified = 0L
    var titles = 0L
    var artists = 0L
    var albums = 0L
    var links = 0L
    var skip = 0L
    var shuffle = 0L
    fun add(event: ListeningEvent) {
        if (count++ == 0L) first = event.timestamp
        last = event.timestamp
        if (event.qualifiedStream) qualified++
        if (!event.title.isNullOrBlank()) titles++
        if (!event.artist.isNullOrBlank()) artists++
        if (!event.album.isNullOrBlank()) albums++
        if (event.spotifyDestination() != null) links++
        if (event.skipped != null) skip++
        if (event.shuffle != null) shuffle++
    }
}
