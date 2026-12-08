package echostats

import kotlin.test.*

class ArtistTransitionsTest {
    private fun event(i: Int, artist: String?, ms: Long = 1000) =
        ListeningEvent("", i * 1000L, ms, artist, artist, null, artist, artist, null, null,
            ContentType.Music, null, null, null, null, null, null, null, null, "")

    @Test fun recurrentDirectedLinksUseDestinationBaseline() {
        val model = ArtistTransitions()
        repeat(3) { session ->
            listOf("A", "B", "B", "C").forEachIndexed { i, artist ->
                model.add(event(session * 4 + i, artist), i == 0)
            }
        }
        val result = model.finish()
        assertEquals(9, result.sampled)
        assertEquals(ArtistLink("A", "B", 3, 3, 3, 6), result.links.first { it.from == "A" })
        assertFalse(result.links.any { it.from == it.to })
    }

    @Test fun noBridgingAndNoOrderingOfOverlaps() {
        val model = ArtistTransitions()
        listOf(event(1,"A"), event(2,null), event(3,"B"), event(3,"C"),
            event(5,"D",3000), event(6,"E").copy(type = ContentType.Podcast), event(7,"F")).forEach {
            model.add(it, false)
        }
        model.add(event(100,"B"), true)
        assertEquals(0, model.finish().sampled)
    }

    @Test fun boundedTailAndCommonDestination() {
        val model = ArtistTransitions(2)
        repeat(5) {
            model.add(event(it * 2, if (it < 3) "C" else "A"), true)
            model.add(event(it * 2 + 1,"B"), false)
        }
        val result = model.finish()
        assertEquals(5L, result.eligible)
        assertEquals(2, result.sampled)
        assertTrue(result.links.isEmpty())
    }
}
