package dev.voidfemme.hone.core

/**
 * Whole-word matching against your own writings of a word ([WordLibrary]). Letter by
 * letter, your short words are hard: your capital I has no letter samples at all and
 * looks like a "d", and the t-cross of your "the" sweeps over the h. As whole shapes
 * they're your most practised words, with dozens of samples each, so a word that looks
 * like your "the" is very likely "the".
 *
 * Only the body of a word is compared: its strokes without the short ones (t-crosses,
 * dots, accents), joined in writing order, resampled, from x = 0. Pen lifts and
 * separate crosses come and go between writings of the same word, the body doesn't.
 */
object WordMatch {
    /** Points a body is resampled to. */
    const val N = 32

    /** Strokes shorter than this share of the longest are marks, not body. */
    const val MARK_SHARE = 0.25

    /** Samples a word needs before it's matched at all. */
    const val MIN_SAMPLES = 3

    /** The nearest this many samples are averaged, so one odd sample can't decide. */
    const val NEAREST = 3

    /** How close a word has to look to one of yours for [Index.nearest] to offer it. */
    const val NEAR = 0.12

    /** A word whose most typical writing is further than this many times [NEAR] isn't compared further. */
    const val SCREEN = 2.0

    fun body(strokes: List<List<Vec>>): List<Vec>? {
        val lens = strokes.map { arc(it) }
        val longest = lens.maxOrNull() ?: return null
        if (longest <= 0.0) return null
        val kept = strokes.filterIndexed { i, s -> s.size >= 2 && lens[i] >= MARK_SHARE * longest }.flatten()
        if (kept.size < 2) return null
        val r = resample(kept, N)
        val minX = r.minOf { it.x }
        // scaled to its own height: a word's measured x-height wobbles from line to line,
        // and a "to" measured too tall otherwise looks like your "in"
        val minY = r.minOf { it.y }
        val h = maxOf(0.2, r.maxOf { it.y } - minY)
        return r.map { Vec((it.x - minX) / h, (it.y - minY) / h) }
    }

    /** A word's ink as strokes in the same space as [WordSample]s (x-heights, baseline at 0). */
    fun strokesOf(ink: WordInk): List<List<Vec>> {
        val out = ArrayList<MutableList<Vec>>()
        ink.norm.forEachIndexed { i, v ->
            if (ink.strokeStart[i] || out.isEmpty()) out.add(ArrayList())
            out.last().add(v)
        }
        return out
    }

    private fun arc(p: List<Vec>): Double {
        var s = 0.0
        for (i in 1 until p.size) s += p[i].dist(p[i - 1])
        return s
    }

    /**
     * Your word samples, ready to compare against. [use] picks which samples count (the
     * replay leaves out a document's own words, so a word isn't matched against itself).
     */
    class Index(private val lib: WordLibrary, private val use: (WordSample) -> Boolean = { true }) : WordRecognizer {
        override val name get() = "dtw"
        override val version get() = 1
        override val near get() = NEAR
        override val scoreScale get() = Reader.WORD_SCALE

        /** Per word: its samples' bodies ready for DTW, and the library's version of that word they're from. */
        private val prepared = HashMap<String, Pair<Int, List<Array<DoubleArray>>>>()

        private fun of(text: String): List<Array<DoubleArray>> {
            val v = lib.version(text)
            prepared[text]?.let { (pv, list) -> if (pv == v) return list }
            centers.remove(text); widths.remove(text)
            val list = lib.samples(text).filter(use).mapNotNull { s -> body(s.strokes)?.let { Dtw.prepare(it) } }
            prepared[text] = v to list
            return list
        }

        private var allOf = -1
        private var allVal: List<String> = emptyList()
        /** The words with enough samples, worked out again when the library changes. */
        private val all: List<String>
            get() {
                if (allOf != lib.version) { allVal = lib.words.filter { has(it) && it.none { c -> c.isWhitespace() } }; allOf = lib.version }
                return allVal
            }

        /**
         * Your words whose writings [ink] looks most like: up to [max], each no further than
         * [within], nearest first. Width is checked first (a body far wider or narrower
         * isn't the word), so most words are never compared point by point.
         */
        override fun nearest(ink: WordInk, max: Int, within: Double): List<Pair<String, Double>> {
            val b = body(strokesOf(ink)) ?: return emptyList()
            val w = b.maxOf { it.x }
            val f = Dtw.prepare(b)
            val out = ArrayList<Pair<String, Double>>()
            for (text in all) {
                val mine = of(text)
                val bw = widths.getOrPut(text) { lib.samples(text).filter(use).mapNotNull { s -> body(s.strokes)?.maxOf { it.x } }.sorted().let { it[it.size / 2] } }
                if (w > bw * 1.6 + 0.3 || w < bw / 1.6 - 0.3) continue
                // the word's most typical writing first: far from that, it isn't the word
                val c = centers.getOrPut(text) { mine.indices.minBy { i -> mine.sumOf { o -> Dtw.distance(mine[i], o) } } }
                if (Dtw.distance(f, mine[c], abandonAbove = within * SCREEN) > within * SCREEN) continue
                val ds = mine.map { Dtw.distance(f, it, abandonAbove = within * 3) }.sorted()
                val d = ds.take(NEAREST).average()
                if (d <= within) out.add(text to d)
            }
            return out.sortedBy { it.second }.take(max)
        }

        private val widths = HashMap<String, Double>()
        private val centers = HashMap<String, Int>()

        /** Words with enough samples to be matched; [text] as stored (case kept). */
        override fun has(text: String): Boolean = of(text).size >= MIN_SAMPLES

        /**
         * How far [ink] is from your writings of [text] (mean of the nearest few; roughly
         * x-heights apart), or null when [text] has too few samples. Looks the word up as
         * read, then in lower case ("The" matches your "the").
         */
        override fun distance(ink: WordInk, text: String): Double? {
            val core = text.trim { !it.isLetterOrDigit() }
            if (core.isEmpty() || core.any { it.isWhitespace() }) return null
            val samples = listOf(core, core.lowercase()).distinct().map { of(it) }.firstOrNull { it.size >= MIN_SAMPLES } ?: return null
            val b = body(strokesOf(ink)) ?: return null
            val f = Dtw.prepare(b)
            val ds = samples.map { Dtw.distance(f, it) }.sorted()
            return ds.take(NEAREST).average()
        }
    }
}
