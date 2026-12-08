package echostats

/** Shortest circular window containing at least half the supplied end-hour mass. */
internal data class HourBand(val width: Int, val starts: List<Int>)

internal fun halfMassBand(hours: List<Long>): HourBand? {
    require(hours.size == 24 && hours.all { it >= 0 })
    val total = hours.sum()
    if (total == 0L) return null
    val target = total / 2 + total % 2
    val starts = mutableListOf<Int>()
    var shortest = 24
    for (start in hours.indices) {
        var mass = 0L
        for (width in 1..shortest) {
            mass += hours[(start + width - 1) % 24]
            if (mass >= target) {
                if (width < shortest) starts.clear()
                shortest = width
                starts += start
                break
            }
        }
    }
    return HourBand(shortest, starts)
}
