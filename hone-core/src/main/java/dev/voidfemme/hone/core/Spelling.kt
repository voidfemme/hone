package dev.voidfemme.hone.core

/**
 * Spelling-aware guessing: words from your own vocabulary that the recognizer may have
 * meant when what it read isn't a word you use. "ammon" is "common" with the c's
 * opening loop and the o read as one "a"; "urapping" is "wrapping" with the w read as
 * "ur". Guesses are only offered: each is aligned to the ink like any other reading,
 * so one wins only when your letters fit it better.
 */
object Spelling {

    /**
     * How your writing gets misread, as (what you wrote, what it was read as, cost). A
     * plain letter added, dropped or swapped costs 1; these cost less because they're
     * what your cursive actually does. Most come from your change spec (Dec 2026).
     */
    val CONFUSIONS: List<Triple<String, String, Double>> = listOf(
        // an opening c's loop and the next letter read as one
        Triple("co", "a", 0.4), Triple("c", "", 0.5), Triple("ch", "d", 0.5), Triple("cl", "d", 0.5), Triple("cl", "ch", 0.5),
        // a w's hook read as u, "ur", "in" or lost
        Triple("w", "u", 0.4), Triple("w", "ur", 0.5), Triple("w", "un", 0.5), Triple("w", "in", 0.5), Triple("w", "", 0.6),
        Triple("wh", "i", 0.5), Triple("wo", "n", 0.6), Triple("we", "u", 0.6), Triple("wr", "w", 0.5),
        // an n's entry stroke read as r, m and n swapped
        Triple("n", "r", 0.5), Triple("n", "m", 0.5), Triple("m", "n", 0.5), Triple("nu", "me", 0.6),
        // loops and humps
        Triple("e", "i", 0.5), Triple("i", "e", 0.5), Triple("a", "o", 0.5), Triple("o", "a", 0.5), Triple("u", "n", 0.5),
        Triple("e", "l", 0.6), Triple("l", "e", 0.6), Triple("n", "u", 0.5), Triple("l", "t", 0.6), Triple("t", "l", 0.6),
        Triple("ee", "u", 0.6), Triple("in", "m", 0.6), Triple("ui", "m", 0.6), Triple("ss", "nn", 0.6), Triple("ing", "my", 0.6),
        // capitals: looped T, P and the like
        Triple("t", "j", 0.5), Triple("t", "h", 0.6), Triple("p", "r", 0.5), Triple("s", "h", 0.6),
    )

    /** How much a word you added to the dictionary counts, when ties between guesses go to the likelier word. */
    const val CUSTOM_COUNT = 5.0

    /** A cut-off, in edits per letter of the guessed word: past it, a guess is too far-fetched. */
    const val MAX_PER_LETTER = 0.36

    /** Weighted edit distance from [written] (what you'd have written) to [read] (what was read). */
    fun distance(written: String, read: String): Double {
        val a = written; val b = read
        val inf = Double.POSITIVE_INFINITY
        val d = Array(a.length + 1) { DoubleArray(b.length + 1) { inf } }
        d[0][0] = 0.0
        for (i in 0..a.length) for (j in 0..b.length) {
            val here = d[i][j]
            if (here == inf) continue
            // the first letter is the one lead-in strokes most often hide or add to
            val edge = if (i == 0) 0.7 else 1.0
            if (i < a.length) d[i + 1][j] = minOf(d[i + 1][j], here + edge)                       // dropped
            if (j < b.length) d[i][j + 1] = minOf(d[i][j + 1], here + edge)                       // added
            if (i < a.length && j < b.length) d[i + 1][j + 1] = minOf(d[i + 1][j + 1], here + if (a[i] == b[j]) 0.0 else 1.0)
            for ((w, r, c) in CONFUSIONS) {
                if (a.startsWith(w, i) && b.startsWith(r, j)) d[i + w.length][j + r.length] = minOf(d[i + w.length][j + r.length], here + c)
            }
        }
        return d[a.length][b.length]
    }

    private fun core(t: String) = t.trim { !it.isLetter() }.lowercase()

    /**
     * Up to [max] words from [vocabulary] the [readings] may have meant. Offered only for
     * Latin readings of 3 letters or more that aren't words you use; short words are
     * too easily mistaken for each other. Guesses keep the reading's capital and the
     * punctuation around it, and come in at [rank] so the recognizer's own reading
     * wins a close call.
     */
    fun guesses(readings: List<Reading>, vocabulary: Vocabulary?, max: Int = 3, rank: Int = 2, dictionary: WordDictionary? = null): List<Reading> {
        val v = vocabulary ?: return emptyList()
        val sources = readings.filter { it.rank <= 1 && Script.of(it.text) == Script.LATIN && !it.text.trim().contains(' ') }
        if (sources.isEmpty()) return emptyList()
        // the recognizer already has a word you use among its first guesses: nothing to fix
        if (sources.any { core(it.text).length >= 2 && (v.count(it.text) >= 1.0 || dictionary?.accepts(it.text) == true) }) return emptyList()
        val have = readings.mapTo(HashSet()) { core(it.text) }
        val best = HashMap<String, Pair<Double, Reading>>()
        for (src in sources) {
            val read = core(src.text)
            if (read.length < 3 || read.any { !it.isLetter() && it != '\'' && it != '-' }) continue
            // words you use, then (spell check) your own added words, then the bundled word list
            val pool = if (dictionary == null) v.entries().asSequence().map { it.key to it.value }
                else v.entries().asSequence().map { it.key to it.value } +
                    dictionary.customEntries.asSequence().map { it to CUSTOM_COUNT } + dictionary.baseWords().asSequence().map { it to 0.0 }
            for ((word, count) in pool) {
                if (word in have || word.length < 3 || word.any { it.isDigit() } || kotlin.math.abs(word.length - read.length) > 4) continue
                val dist = distance(word, read)
                if (dist > MAX_PER_LETTER * word.length) continue
                // ties go to the word you write more
                val key = dist - 0.01 * kotlin.math.ln(1.0 + count)
                val text = shaped(word, src.text)
                if ((best[word]?.first ?: Double.POSITIVE_INFINITY) > key) best[word] = key to Reading(text, src.language, rank)
            }
        }
        return best.values.sortedBy { it.first }.take(max).map { it.second }
    }

    /**
     * How much better your ink has to fit a guess than the recognizer's own reading for
     * the guess to replace it. Your vocabulary alone mustn't decide: on your pages, with
     * nothing more than that, "out." became "put." and "bit" became "list".
     */
    const val CLEAR_WIN = 0.1

    /**
     * [Reader.pick], with [guesses] (texts from [guesses]) among [scored]. A guess that
     * wins only takes over when the ink itself fits it at least [CLEAR_WIN] better than
     * the reading it beat; a close call ([CLOSE_CALL]) keeps the reading, marks it unsure
     * and offers the guess ([ReadingChoice.suggestion]).
     */
    fun pick(scored: List<Reader.Scored>, guesses: Set<String>, context: ReadContext? = null, maxScore: Double? = null): ReadingChoice? {
        val all = Reader.pick(scored, context, maxScore) ?: return null
        if (guesses.isEmpty() || all.reading.text !in guesses) return all
        val theirs = scored.filter { it.reading.text !in guesses }
        val base = Reader.pick(theirs, context, maxScore) ?: return all
        val inkGuess = scored.first { it.reading.text == all.reading.text }.score
        val inkBase = theirs.first { it.reading.text == base.reading.text }.score
        return when {
            inkGuess <= inkBase - CLEAR_WIN -> all
            // worth a look only when the ink fits the guess about as well; a guess that only
            // your vocabulary favours ("list" for "bit") isn't
            inkGuess <= inkBase + CLOSE_CALL -> base.copy(sure = false, suggestion = all.reading)
            else -> base
        }
    }

    /** How much worse the ink may fit a guess and still have it offered (see [pick]). */
    const val CLOSE_CALL = 0.05

    /** [word] with the capital and the punctuation around it that [like] has ("Ammon." → "Common."). */
    fun shaped(word: String, like: String): String {
        val start = like.indexOfFirst { it.isLetter() }.coerceAtLeast(0)
        val end = like.indexOfLast { it.isLetter() } + 1
        val before = like.substring(0, start)
        val after = if (end in 1..like.length) like.substring(end) else ""
        val core = like.substring(start, maxOf(start, end))
        val w = when {
            core.length > 1 && core.all { !it.isLetter() || it.isUpperCase() } -> word.uppercase()
            core.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.uppercase() }
            else -> word
        }
        return before + w + after
    }
}
