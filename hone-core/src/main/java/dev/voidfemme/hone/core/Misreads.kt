package dev.voidfemme.hone.core

/**
 * How the recognizer misreads *your* hand, learned from your corrections: each time you
 * change what it read ("d") to what you wrote ("I"), that pair is counted. Next time it
 * reads "d", "I" is put up beside it as a reading of its own, and your ink and the words
 * around it decide between them.
 *
 * Measured on your own documents (Dec 2026): your cursive capital I reads as "d" or "a",
 * "to" as "o" or "t", "the" as "t" or "te". No general rule covers those; your
 * corrections do.
 */
class Misreads {
    /** what was read (lower case, letters and digits only) → what you meant (as you typed it, without punctuation round it) → count */
    private val pairs = HashMap<String, HashMap<String, Double>>()

    val size: Int get() = pairs.values.sumOf { it.size }

    /** Counts one correction. Several words on either side, or no change, count nothing. */
    fun add(read: String, meant: String, weight: Double = 1.0): Boolean {
        val r = key(read)
        val m = meant.trim { !it.isLetterOrDigit() }
        if (r.isEmpty() || m.isEmpty() || read.trim().contains(' ') || m.contains(' ')) return false
        if (r == key(m)) return false
        val row = pairs.getOrPut(r) { HashMap() }
        row[m] = (row[m] ?: 0.0) + weight
        return true
    }

    /** What you meant the times it read [read], most often first. */
    fun meant(read: String): List<Pair<String, Double>> =
        pairs[key(read)]?.entries?.sortedByDescending { it.value }?.map { it.key to it.value }.orEmpty()

    /** How often you corrected [read] to [meant]. */
    fun count(read: String, meant: String): Double = pairs[key(read)]?.get(meant.trim { !it.isLetterOrDigit() }) ?: 0.0

    /**
     * Readings to add for [readings]: for each of the recognizer's first two guesses you've
     * corrected before, what you meant then (seen at least [minCount] times), shaped like the
     * reading (its punctuation and capital), at the reading's own rank.
     */
    fun readings(readings: List<Reading>, minCount: Double = 1.0, max: Int = 3): List<Reading> {
        val have = readings.mapTo(HashSet()) { it.text.trim() }
        val out = LinkedHashMap<String, Reading>()
        for (r in readings.filter { it.rank <= 1 }.sortedBy { it.rank }) {
            for ((m, c) in meant(r.text)) {
                if (c < minCount) continue
                val text = shape(m, r.text)
                if (text in have || text in out) continue
                out[text] = Reading(text, languageOf(m) ?: r.language, r.rank)
            }
        }
        return out.values.take(max)
    }

    fun toTsv(): String = buildString {
        for ((r, row) in pairs) for ((m, c) in row) append(r).append('\t').append(m).append('\t').append(c).append('\n')
    }

    companion object {
        /**
         * The (read, meant) pair a confirmed word teaches: what was shown before you
         * confirmed it ([firstRead], or else the recognizer's first English-or-other guess
         * among [alts]) and what you confirmed ([text]). Null when nothing was misread.
         */
        fun learnFrom(firstRead: String?, alts: List<Reading>, text: String): Pair<String, String>? {
            val read = firstRead?.takeIf { it.isNotBlank() && it != "?" }
                ?: alts.filter { it.rank == 0 }.sortedBy { if (Script.of(it.text) == Script.of(text)) 0 else 1 }.firstOrNull()?.text
                ?: return null
            if (read.trim().contains(' ') || text.trim().contains(' ')) return null
            if (key(read) == key(text) || key(read).isEmpty()) return null
            // a list number read as letters ("t." for "22.") is the list's business, not a misread
            if (text.any { it.isDigit() } && read.none { it.isDigit() }) return null
            return read to text
        }

        fun key(t: String) = t.filter { it.isLetterOrDigit() }.lowercase()

        fun fromTsv(text: String): Misreads = Misreads().also { m ->
            for (line in text.lineSequence()) {
                val f = line.split('\t')
                if (f.size == 3) f[2].toDoubleOrNull()?.let { m.add(f[0], f[1], it) }
            }
        }

        private fun languageOf(t: String) = when (Script.of(t)) { Script.CYRILLIC -> "ru"; Script.LATIN -> "en-US"; else -> null }

        /**
         * [meant] with the punctuation round [like]; capitalised when [like] is and [meant]
         * isn't already ("D." → "I.", "Te" → "The").
         */
        fun shape(meant: String, like: String): String {
            val start = like.indexOfFirst { it.isLetterOrDigit() }.coerceAtLeast(0)
            val end = like.indexOfLast { it.isLetterOrDigit() } + 1
            val before = like.substring(0, start)
            val after = if (end in 1..like.length) like.substring(end) else ""
            val capital = like.getOrNull(start)?.isUpperCase() == true
            val w = if (capital && meant.none { it.isUpperCase() }) meant.replaceFirstChar { it.uppercase() } else meant
            return before + w + after
        }
    }
}
