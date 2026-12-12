package echostats

import java.io.FilterInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*
import kotlin.coroutines.CoroutineContext
import kotlin.time.Instant

private const val MaxBytes = 2L * 1024 * 1024 * 1024
private const val MaxFiles = 10_000

private class ImportBudget {
    var bytes = 0L
    var entries = 0

    fun entry() {
        check(++entries <= MaxFiles) { "Too many import files or ZIP entries." }
    }

    fun wrap(input: InputStream, closeUnderlying: Boolean, context: CoroutineContext) =
        object : FilterInputStream(input) {
            private fun count(size: Int) {
                context.ensureActive()
                if (size > 0) bytes += size
                check(bytes <= MaxBytes) { "Import exceeds the 2 GiB uncompressed limit." }
            }

            override fun read(): Int = super.read().also { count(if (it < 0) 0 else 1) }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                super.read(buffer, offset, length).also(::count)

            override fun close() {
                if (closeUnderlying) super.close()
            }
        }
}

// A selection can be reopened for preview and the subsequent transaction.
internal fun interface ImportSelection {
    fun forEachFile(checkActive: () -> Unit, consume: (openStream: () -> InputStream) -> Unit)
}

internal fun isImportFile(name: String): Boolean =
    name.endsWith(".json", ignoreCase = true) || name.endsWith(".zip", ignoreCase = true)

@OptIn(ExperimentalSerializationApi::class)
internal class SpotifyImport {
    fun scan(
        selected: ImportSelection,
        context: CoroutineContext,
        progress: (Long) -> Unit = {},
        consume: (ListeningEvent) -> Unit = {}
    ): ImportScan {
        val budget = ImportBudget()
        var files = 0
        var rows = 0L
        var invalid = 0L
        var malformed = 0
        var first: Long? = null
        var last: Long? = null

        fun parse(input: InputStream) {
            files++
            try {
                for (element in Json.decodeToSequence<JsonElement>(input, DecodeSequenceMode.ARRAY_WRAPPED)) {
                    context.ensureActive()
                    rows++
                    val event = (element as? JsonObject)?.let(::parseSpotify)
                    if (event == null) {
                        invalid++
                    } else {
                        first = minOf(first ?: event.timestamp, event.timestamp)
                        last = maxOf(last ?: event.timestamp, event.timestamp)
                        consume(event)
                    }
                    if (rows % 512 == 0L) progress(rows)
                }
            } catch (_: SerializationException) {
                // A broken JSON stream cannot safely be resumed. Report its readable prefix.
                malformed++
            }
        }

        selected.forEachFile(context::ensureActive) { openStream ->
            context.ensureActive()
            budget.entry()
            openStream().buffered().use { input ->
                input.mark(4)
                val header = ByteArray(4)
                for (i in header.indices) {
                    val byte = input.read()
                    if (byte < 0) break
                    header[i] = byte.toByte()
                }
                input.reset()
                val isZip = header.contentEquals(byteArrayOf(80, 75, 3, 4)) ||
                    header.contentEquals(byteArrayOf(80, 75, 5, 6))
                if (isZip) {
                    ZipInputStream(input).use { zip ->
                        while (true) {
                            context.ensureActive()
                            val entry = zip.nextEntry ?: break
                            budget.entry()
                            budget.wrap(zip, false, context).use { bounded ->
                                if (!entry.isDirectory && entry.name.endsWith(".json", ignoreCase = true)) {
                                    parse(bounded)
                                }
                                // Count discarded entries too. ZIP paths are never used as filesystem paths.
                                val buffer = ByteArray(16 * 1024)
                                while (bounded.read(buffer) != -1) Unit
                            }
                            zip.closeEntry()
                        }
                    }
                } else {
                    parse(budget.wrap(input, false, context))
                }
            }
        }

        progress(rows)
        return ImportScan(files, rows, invalid, malformed, first, last)
    }
}

internal fun parseSpotify(row: JsonObject): ListeningEvent? {
    fun primitive(name: String) = (row[name] as? JsonPrimitive)?.takeUnless { it is JsonNull }
    fun string(name: String) = primitive(name)?.takeIf { it.isString }?.content?.trim()?.ifEmpty { null }
    fun flag(name: String) = primitive(name)?.booleanOrNull

    val instant = runCatching {
        string("ts")?.let(Instant::parse) ?: string("endTime")?.let {
            Instant.parse(it.replace(' ', 'T') + if (it.length == 16) ":00Z" else "Z")
        }
    }.getOrNull() ?: return null
    val time = instant.toEpochMilliseconds().takeIf { it in importTimeRange } ?: return null
    val duration = (primitive("ms_played") ?: primitive("msPlayed"))?.longOrNull
        ?.takeIf { it in 0..maxPlaybackMs } ?: return null

    val episode = string("episode_name")
    val book = string("audiobook_title")
    val type = when {
        book != null || string("audiobook_uri") != null || string("audiobook_chapter_uri") != null ||
            string("audiobook_chapter_title") != null -> ContentType.Audiobook
        episode != null || string("spotify_episode_uri") != null -> ContentType.Podcast
        else -> ContentType.Music
    }
    val title = when (type) {
        ContentType.Music -> string("master_metadata_track_name") ?: string("trackName")
        ContentType.Podcast -> episode
        ContentType.Audiobook -> string("audiobook_chapter_title") ?: book
    }
    val artist = when (type) {
        ContentType.Music -> string("master_metadata_album_artist_name") ?: string("artistName")
        ContentType.Podcast -> string("episode_show_name")
        ContentType.Audiobook -> null
    }
    val album = when (type) {
        ContentType.Music -> string("master_metadata_album_album_name")
        ContentType.Podcast -> string("episode_show_name")
        ContentType.Audiobook -> book
    }
    val uri = when (type) {
        ContentType.Music -> string("spotify_track_uri")
        ContentType.Podcast -> string("spotify_episode_uri")
        ContentType.Audiobook -> string("audiobook_chapter_uri")
    }
    val artistId = artist?.let { digest(type, it.lowercase()) }
    val albumId = album?.let { digest(type, artistId, it.lowercase()) }
    val trackId = uri ?: title?.let { digest(type, artistId, albumId, it.lowercase()) }
    val platform = normalizePlatform(string("platform"))
    val country = string("conn_country")?.uppercase()
    val start = string("reason_start")
    val end = string("reason_end")
    val shuffle = flag("shuffle")
    val skipped = flag("skipped")
    val offline = flag("offline")
    val incognito = flag("incognito_mode")
    val source = if (primitive("ts") == null) "spotify-standard" else "spotify-extended"
    val id = digest(source, time, duration, trackId, type, platform, country, start, end,
        shuffle, skipped, offline, incognito)
    return ListeningEvent(id, time, duration, title, artist, album, trackId, artistId, albumId,
        uri, type, platform, country, start, end, shuffle, skipped, offline, incognito, source)
}

private fun normalizePlatform(platform: String?): String? {
    val lower = platform?.lowercase() ?: return null
    return when {
        "web" in lower -> "Web"
        "android" in lower -> "Android"
        "iphone" in lower || "ipad" in lower || "ios" in lower -> "iOS"
        "windows" in lower -> "Windows"
        "osx" in lower || "macos" in lower || "mac os" in lower -> "macOS"
        "linux" in lower -> "Linux"
        else -> platform
    }
}

private fun digest(vararg parts: Any?): String {
    val encoded = buildString {
        for (part in parts) {
            val text = part?.toString()
            if (text == null) append("-1:") else append(text.length).append(':').append(text)
        }
    }
    return MessageDigest.getInstance("SHA-256").digest(encoded.encodeToByteArray()).toHexString()
}

internal val importTimeRange = -2208988800000L..253370764799999L
internal const val maxPlaybackMs = 31_536_000_000L
