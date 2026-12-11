package echostats

import kotlin.test.*

class SpotifyDestinationTest {
    private val id = "4cOdK2wGLETKBW3PvgPWqT"

    @Test fun supportedUrisHaveCanonicalNativeAndWebDestinations() {
        for ((kind, type) in listOf("track" to ContentType.Music, "episode" to ContentType.Podcast,
            "chapter" to ContentType.Audiobook)) {
            val destination = assertNotNull(SpotifyDestination.parse("spotify:$kind:$id"))
            assertEquals(type, destination.type)
            assertEquals("spotify:$kind:$id", destination.nativeUri)
            assertEquals("https://open.spotify.com/$kind/$id", destination.webUrl)
        }
    }

    @Test fun rejectsMissingUnsafeAndUnsupportedUris() {
        for (invalid in listOf(null, "", "a".repeat(64), id, "spotify:artist:$id", "spotify:album:$id",
            "spotify:audiobook:$id", "https://open.spotify.com/track/$id", "spotify:track:short",
            "spotify:track:$id?si=1", "spotify:track:$id/path", "spotify:track:$id\n",
            "spotify:track:4cOdK2wGLETKBW3PvgPWq-", "SPOTIFY:track:$id")) {
            assertNull(SpotifyDestination.parse(invalid), invalid)
        }
    }

    @Test fun webIsTriedOnlyWhenNativeFails() {
        val destination = assertNotNull(SpotifyDestination.parse("spotify:track:$id"))
        assertTrue(destination.open({ true }, { fail("Web fallback after successful native launch") }))
        for (browserOpens in listOf(true, false)) {
            val attempts = mutableListOf<String>()
            val opened = destination.open({ attempts += it; false }, { attempts += it; browserOpens })
            assertEquals(browserOpens, opened)
            assertEquals(listOf(destination.nativeUri, destination.webUrl), attempts)
        }
    }
}
