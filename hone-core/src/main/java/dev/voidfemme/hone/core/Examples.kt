package dev.voidfemme.hone.core

/** Finding your way among the letters and words collected: by what each is, by the word a letter was cut from, and by the page it was written on. */
object Examples {
    /** A letter or a word, and for each example of it the word it came from and its page's title ("" when there is none). */
    class Of(val name: String, val words: List<String>, val pages: List<String>)

    /** What a letter or a word was found by, the surest first. */
    enum class By { NAME, WORD, PAGE }

    /** The one [at] this place in the list; [which] of its examples, or null for all of them. */
    class Found(val at: Int, val by: By, val which: Set<Int>?)

    /**
     * Those that [asked] finds, the nearest first; all of them, in their own order, when nothing is asked.
     * One found by its name shows every example; otherwise only the examples that fit do. A single
     * letter is looked for in names alone, since nearly every word and title has it.
     */
    fun find(all: List<Of>, asked: String): List<Found> {
        val q = asked.trim().lowercase()
        if (q.isEmpty()) return all.indices.map { Found(it, By.NAME, null) }
        fun among(of: List<String>) = of.indices.filterTo(LinkedHashSet()) { q in of[it].lowercase() }
        return all.mapIndexedNotNull { i, o ->
            val n = o.name.lowercase()
            if (q in n) return@mapIndexedNotNull (if (n == q) 0 else if (n.startsWith(q)) 1 else 2) to Found(i, By.NAME, null)
            if (q.length < 2) return@mapIndexedNotNull null
            val w = among(o.words); if (w.isNotEmpty()) return@mapIndexedNotNull 3 to Found(i, By.WORD, w)
            val p = among(o.pages); if (p.isNotEmpty()) 4 to Found(i, By.PAGE, p) else null
        }.sortedBy { it.first }.map { it.second }
    }

    /** Which of [names] are the word [text], as it stands in a line: marks round it and capitals don't count, but the same capitals come first. */
    fun wordsLike(names: Collection<String>, text: String): List<String> {
        val t = text.trim { !it.isLetterOrDigit() }.ifEmpty { text.trim() }   // a sign by itself is what it is
        return if (t.isEmpty()) emptyList() else names.filter { it.equals(t, true) }.sortedBy { it != t }
    }

    /** The letters and marks of [text] that are among [names], each once, in the order they are written. */
    fun lettersIn(names: Collection<String>, text: String): List<String> = text.map { it.toString() }.distinct().filter { it in names }
}
