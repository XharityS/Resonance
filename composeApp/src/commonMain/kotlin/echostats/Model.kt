package echostats

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

enum class ContentType { Music, Podcast, Audiobook }
enum class Dimension { Artist, Track, Album, Device }
enum class Period {
    AllTime, Today, Yesterday, Last7, Last30, Last90, ThisMonth, LastMonth, ThisYear, LastYear, Custom
}

data class ListeningEvent(
    val id: String,
    val timestamp: Long,
    val playedMs: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val trackId: String?,
    val artistId: String?,
    val albumId: String?,
    val sourceTrackId: String?,
    val type: ContentType,
    val platform: String?,
    val country: String?,
    val startReason: String?,
    val endReason: String?,
    val shuffle: Boolean?,
    val skipped: Boolean?,
    val offline: Boolean?,
    val incognito: Boolean?,
    val source: String
) {
    fun date(zone: TimeZone): LocalDate = Instant.fromEpochMilliseconds(timestamp).toLocalDateTime(zone).date
}

data class Filters(
    val from: Long = Long.MIN_VALUE,
    val until: Long = Long.MAX_VALUE,
    val minimumMs: Long = 0,
    val artist: String? = null,
    val track: String? = null,
    val album: String? = null,
    val device: String? = null,
    val country: String? = null,
    val type: ContentType? = null,
    val shuffle: Boolean? = null,
    val skipped: Boolean? = null,
    val offline: Boolean? = null,
    val incognito: Boolean? = null,
    val search: String = ""
) {
    fun withEntity(dimension: Dimension, key: String) = when (dimension) {
        Dimension.Artist -> copy(artist = key)
        Dimension.Track -> copy(track = key)
        Dimension.Album -> copy(album = key)
        Dimension.Device -> copy(device = key)
    }
}

data class ImportScan(
    val files: Int = 0,
    val records: Long = 0,
    val invalid: Long = 0,
    val malformedFiles: Int = 0,
    val first: Long? = null,
    val last: Long? = null
) {
    val valid get() = records - invalid
}

data class ImportResult(
    val scan: ImportScan,
    val added: Long,
    val elapsedMs: Long
) {
    val duplicates get() = scan.valid - added
}

interface MetadataProvider {
    suspend fun artworkUrl(dimension: Dimension, identifier: String): String?
}
