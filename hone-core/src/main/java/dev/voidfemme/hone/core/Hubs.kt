package dev.voidfemme.hone.core

/**
 * The documents that lead to many others. One is a hub when it is among the tenth of all documents
 * with the most links out of them, and leads to [LEAST] others or more.
 */
object Hubs {
    const val LEAST = 3
    private const val SHARE = 0.1

    /** The hubs among the keys of [links] (what each leads to). Those level with the last one that counts, count too. */
    fun of(links: Map<String, Collection<String>>): Set<String> {
        if (links.isEmpty()) return emptySet()
        val many = out(links).mapValues { it.value.size }
        val last = many.values.sortedDescending()[(Math.ceil(links.size * SHARE).toInt() - 1).coerceAtLeast(0)]
        return many.filterValues { it >= maxOf(LEAST, last) }.keys
    }

    /**
     * The hub the fewest links away from [from], followed either way; never [from] itself nor one
     * of [except]. Of several as near, one that leads to [from], then the one with the most links.
     */
    fun nearest(from: String, links: Map<String, Collection<String>>, except: Set<String> = emptySet()): String? {
        val out = out(links); val hubs = of(links) - except - from
        if (hubs.isEmpty()) return null
        val into = HashMap<String, MutableList<String>>()
        for ((id, l) in out) for (t in l) into.getOrPut(t) { ArrayList() }.add(id)
        val seen = hashSetOf(from); var ring = listOf(from)
        while (ring.isNotEmpty()) {
            ring = ring.flatMap { out[it].orEmpty() + into[it].orEmpty() }.filter { seen.add(it) }
            val found = ring.filter { it in hubs }
            if (found.isNotEmpty()) return found.minWithOrNull(compareBy<String>({ from !in out.getValue(it) }, { -out.getValue(it).size }, { it }))
        }
        return null
    }

    /** Each link once, only to documents that are there, and none to itself. */
    private fun out(links: Map<String, Collection<String>>) = links.mapValues { (id, l) -> l.filterTo(LinkedHashSet<String>()) { it in links && it != id } }
}
