package echostats

/** A directed pair within the recent eligible transitions of the filtered stream. */
data class ArtistLink(
    val from: String, val to: String, val count: Int, val sessions: Int,
    val outgoing: Int, val incoming: Int, val fromId: String = from, val toId: String = to
)

data class ArtistSequence(val eligible: Long, val sampled: Int, val links: List<ArtistLink>)

internal class ArtistTransitions(private val capacity: Int = 4096) {
    private data class Artist(val id: String, val name: String)
    private data class Edge(val from: Artist, val to: Artist, val session: Long)
    private class Support(var count: Int = 0, var sessions: Int = 0, var lastSession: Long = -1)
    private val edges = ArrayDeque<Edge>()
    private var last: Artist? = null
    private var lastEnd = 0L
    private var session = 0L
    private var eligible = 0L

    init { require(capacity > 0) }

    fun add(event: ListeningEvent, newSession: Boolean) {
        if (newSession) session++
        val current = event.artistId?.takeIf { event.type == ContentType.Music }?.let {
            Artist(it, event.artist ?: "Unknown")
        }
        val prior = last
        if (!newSession && prior != null && current != null && event.timestamp > lastEnd &&
            event.timestamp - event.playedMs >= lastEnd) {
            if (edges.size == capacity) edges.removeFirst()
            edges.addLast(Edge(prior, current, session))
            eligible++
        }
        last = current
        lastEnd = event.timestamp
    }

    fun finish(): ArtistSequence {
        val pairs = mutableMapOf<Pair<String, String>, Support>()
        val incoming = mutableMapOf<String, Int>()
        val outgoing = mutableMapOf<String, Int>()
        val names = mutableMapOf<String, String>()
        for ((from, to, session) in edges) {
            names[from.id] = from.name
            names[to.id] = to.name
            outgoing[from.id] = (outgoing[from.id] ?: 0) + 1
            incoming[to.id] = (incoming[to.id] ?: 0) + 1
            if (from.id == to.id) continue
            val support = pairs.getOrPut(from.id to to.id) { Support() }
            support.count++
            if (session != support.lastSession) {
                support.sessions++
                support.lastSession = session
            }
        }
        // N times the excess above the independent-endpoints expectation.
        fun excess(pair: Map.Entry<Pair<String, String>, Support>): Long {
            val (from, to) = pair.key
            return edges.size.toLong() * pair.value.count - outgoing.getValue(from).toLong() * incoming.getValue(to)
        }
        val links = pairs.entries.filter { it.value.sessions >= 2 && excess(it) > 0 }
            .sortedWith(compareByDescending<Map.Entry<Pair<String, String>, Support>> { excess(it) }
                .thenBy { it.key.first }.thenBy { it.key.second })
            .take(6).map { (pair, support) ->
                val (from, to) = pair
                ArtistLink(names.getValue(from), names.getValue(to), support.count, support.sessions,
                    outgoing.getValue(from), incoming.getValue(to), from, to)
            }
        return ArtistSequence(eligible, edges.size, links)
    }
}
