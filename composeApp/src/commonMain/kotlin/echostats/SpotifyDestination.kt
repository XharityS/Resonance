package echostats

internal class SpotifyDestination private constructor(
    val type: ContentType,
    private val kind: String,
    private val id: String
) {
    val nativeUri get() = "spotify:$kind:$id"
    val webUrl get() = "https://open.spotify.com/$kind/$id"

    companion object {
        private val uri = Regex("spotify:(track|episode|chapter):([A-Za-z0-9]{22})")

        fun parse(source: String?): SpotifyDestination? {
            val (kind, id) = source?.let(uri::matchEntire)?.destructured ?: return null
            val type = when (kind) {
                "track" -> ContentType.Music
                "episode" -> ContentType.Podcast
                "chapter" -> ContentType.Audiobook
                else -> return null
            }
            return SpotifyDestination(type, kind, id)
        }
    }
}

internal fun ListeningEvent.spotifyDestination() =
    SpotifyDestination.parse(sourceTrackId)?.takeIf { it.type == type }

internal fun SpotifyDestination.open(
    native: (String) -> Boolean,
    web: (String) -> Boolean
): Boolean = native(nativeUri) || web(webUrl)
