package echostats

internal data class JourneyIdentity(val pages: List<List<PeriodArtist>>, val colors: Map<String, Int>)

internal fun journeyIdentity(periods: List<ListeningPeriod>): JourneyIdentity {
    val pages = periods.chunked(8).map { page ->
        val dominant = page.map { it.artists.first().id }.toSet()
        page.flatMap { it.artists }.groupBy { it.id }.values.sortedByDescending { group -> group.sumOf { it.plays } }
            .sortedByDescending { it.first().id in dominant }.take(3).map { it.first() }
    }
    return JourneyIdentity(pages, artistSlots(pages.map { page -> page.map { it.id } }, 7))
}

// Assign once for the selection. Resolve conflicts among co-visible artists
// before reusing a color. Never reassign an ID when the user changes page.
internal fun artistSlots(pages: List<List<String>>, size: Int): Map<String, Int> {
    require(size > 0)
    val neighbors = mutableMapOf<String, MutableSet<String>>()
    for (page in pages) for (id in page) neighbors.getOrPut(id) { mutableSetOf() }.addAll(page - id)
    val result = mutableMapOf<String, Int>()
    for (id in neighbors.keys.sortedWith(compareByDescending<String> { neighbors.getValue(it).size }.thenBy { it })) {
        val used = IntArray(size)
        neighbors.getValue(id).forEach { other -> result[other]?.let { used[it]++ } }
        val start = id.hashCode().mod(size)
        val offset = used.indices.minBy { used[(start + it) % size] }
        result[id] = (start + offset) % size
    }
    return result
}
