package dev.voidfemme.hone.core

/**
 * Which old copies to drop: everything from the last 7 days stays, then the newest of each
 * week up to 2 months old, then the newest of each 30 days. Times are in ms.
 */
object Thinning {
    private const val DAY = 86_400_000L

    fun drop(times: List<Long>, now: Long): Set<Long> {
        val seen = HashSet<Pair<Long, Long>>()
        return times.sortedDescending().filterTo(HashSet()) { t ->
            val age = now - t
            if (age <= 7 * DAY) return@filterTo false
            val size = if (age <= 60 * DAY) 7 * DAY else 30 * DAY
            !seen.add(size to t / size)
        }
    }
}
