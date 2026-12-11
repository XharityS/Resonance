package echostats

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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.*

internal class Store(private val driver: SqlDriver, private val path: Path? = null) : AutoCloseable {
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val database = EchoDatabase(driver)
    private val history = database.historyQueries
    private val importer = SpotifyImport()
    private data class SummaryKey(val filters: Filters, val zone: TimeZone, val gap: Long, val today: LocalDate,
        val interest: Boolean, val journey: Boolean, val revision: Int)
    private val summaries = linkedMapOf<SummaryKey, Summary>()
    private var discoveries: List<Discovery>? = null

    suspend fun preview(files: ImportSelection, progress: (Long) -> Unit = {}) = withContext(worker) {
        importer.scan(files, coroutineContext, progress)
    }

    suspend fun import(files: ImportSelection, progress: (Long) -> Unit = {}): ImportResult = withContext(worker) {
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
        summaries.clear()
        discoveries = null
        result
    }

    suspend fun summary(filters: Filters, zone: TimeZone, gapMs: Long, asOf: LocalDate, interest: Boolean = false, journey: Boolean = false, revision: Int = 0): Summary = withContext(worker) {
        val context = coroutineContext
        val key = SummaryKey(filters, zone, gapMs, asOf, interest, journey, revision)
        summaries[key]?.let { return@withContext it }
        val firsts = discoveries ?: history.discoveries { dimension, id, name, first ->
            Discovery(Dimension.entries[dimension.toInt()], requireNotNull(id), name ?: "Unknown", requireNotNull(first))
        }.executeAsList().also { discoveries = it }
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
        val analyzer = Analytics(zone, boundaries, asOf, interest, journey)
        stream(filters, context::ensureActive, analyzer::add)
        analyzer.finish(firsts).also {
            context.ensureActive()
            if (summaries.size == 2) summaries.remove(summaries.keys.first())
            summaries[key] = it
        }
    }

    suspend fun page(filters: Filters, ascending: Boolean, offset: Long, size: Long = 80) = withContext(worker) {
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

    suspend fun spotifyDestination(trackId: String): SpotifyDestination? = withContext(worker) {
        SpotifyDestination.parse(trackId)?.takeIf {
            history.hasSpotifySource(trackId, it.type.name).executeAsOne()
        }
    }

    suspend fun count(filters: Filters) = withContext(worker) {
        history.filteredCount(filters.from, filters.until, filters.minimumMs, filters.artist, filters.track,
            filters.album, filters.device, filters.country, filters.type?.name, filters.shuffle.asDb(), filters.skipped.asDb(),
            filters.offline.asDb(), filters.incognito.asDb(), filters.search).executeAsOne()
    }

    suspend fun allCount() = withContext(worker) { history.allCount().executeAsOne() }
    suspend fun batches() = withContext(worker) { history.batches().executeAsList() }
    suspend fun countries() = withContext(worker) { history.countries().executeAsList() }

    suspend fun preferences() = withContext(worker) {
        history.preferences().executeAsList().associate { it.key to it.value_ }
    }

    suspend fun savePreferences(values: Map<String, String>) = withContext(worker) {
        history.transaction { values.forEach(history::savePreference) }
    }

    suspend fun clear() = withContext(worker) {
        history.transaction {
            history.clearEvents()
            history.clearBatches()
        }
        summaries.clear()
        discoveries = null
    }

    suspend fun export(destination: Path, filters: Filters) = withContext(worker) {
        val context = coroutineContext
        verifyDestination(destination)
        val temporary = Files.createTempFile(destination.toAbsolutePath().parent, ".echostats-", ".tmp")
        try {
            Files.newBufferedWriter(temporary).use { writeHistory(it, filters, context::ensureActive) }
            context.ensureActive()
            Files.move(temporary, destination, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
        Unit
    }

    suspend fun export(filters: Filters, destination: () -> OutputStream) = withContext(worker) {
        val context = coroutineContext
        destination().bufferedWriter().use { writeHistory(it, filters, context::ensureActive) }
    }

    private fun writeHistory(writer: Writer, filters: Filters, checkActive: () -> Unit) {
        writer.write("[")
        var comma = false
        stream(filters, checkActive) { event ->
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

    suspend fun backup(destination: Path) = withContext(worker) {
        verifyDestination(destination)
        check(!Files.exists(destination)) { "The backup destination must be a new file." }
        driver.execute(null, "VACUUM INTO ?", 1) { bindString(0, destination.toAbsolutePath().toString()) }
        Unit
    }

    suspend fun backup(cache: Path, destination: () -> OutputStream): Unit = withContext(worker) {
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
        require(databasePath.toAbsolutePath().normalize() != normalized &&
            (!Files.exists(normalized) || !Files.isSameFile(databasePath, normalized))) {
            "The destination cannot be the active database file."
        }
    }

    private fun stream(filters: Filters, checkActive: () -> Unit, consume: (ListeningEvent) -> Unit) {
        val query = history.filtered(filters.from, filters.until, filters.minimumMs, filters.artist, filters.track,
            filters.album, filters.device, filters.country, filters.type?.name, filters.shuffle.asDb(), filters.skipped.asDb(),
            filters.offline.asDb(), filters.incognito.asDb(), filters.search)
        query.execute { cursor ->
            var row = 0
            while (cursor.next().value) {
                if (row++ % 128 == 0) checkActive()
                consume(query.mapper(cursor).event())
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
