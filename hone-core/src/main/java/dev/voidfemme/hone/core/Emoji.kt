package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke

/**
 * Emoji drawn by hand, kept among the whole words ([WordLibrary]) under the emoji itself.
 * They only get there by being put there: nothing is an emoji until you say that a drawing of
 * yours is one. From then on the same drawing is read as it, and typing it draws yours.
 *
 * An emoji doesn't stand on the line as letters do, so its shape is kept by its own box and
 * not by a baseline or a slant measured from it (an arrow has neither).
 */
object Emoji {
    /** How far apart two drawings may be, of a box one across, and still be the same emoji. */
    const val NEAR = 0.095
    /** The next best emoji has to be this many times further off, or it could be either. */
    const val CLEAR = 1.25
    /** Nearer than this it is the very same ink: kept, its points are spaced anew, which moves it up to 0.021. Drawn again by hand it is 0.029 off or more. */
    private const val SAME = 0.025
    /** Points a drawing is compared by. */
    private const val N = 48

    private val one = Regex("\\X")

    /** Whether [text] is one emoji (or a pictured sign, such as an arrow) and nothing else. */
    fun isEmoji(text: String): Boolean {
        if (text.isEmpty() || text.length > 40) return false
        val points = text.codePoints().toArray()
        val pictured = points.any { it == 0xFE0F || it == 0x20E3 || it in 0x1F000..0x1FAFF } ||
            points.size == 1 && points[0] in 0x2190..0x2BFF && Letters.symbol(text[0]) == null
        return pictured && one.findAll(text).count() == 1
    }

    /** [text] without the sign that only says whether to show it in colour: ⬇ and ⬇️ are one emoji. */
    private fun bare(text: String) = text.filter { it != '\uFE0F' && it != '\uFE0E' }

    /** What [text] is kept under in [words], or null when you haven't defined it. */
    fun known(text: String, words: WordLibrary): String? =
        if (!isEmoji(text)) null else words.words.firstOrNull { it == text } ?: bare(text).let { b -> words.words.firstOrNull { isEmoji(it) && bare(it) == b } }

    /**
     * [strokes] as a sample of [text], as large as they were drawn beside letters [xHeight]
     * tall. One smaller than a letter sits at its middle, a larger one stands on the line.
     * Null when there is nothing to keep.
     */
    fun sample(strokes: List<InkStroke>, text: String, xHeight: Double, source: String): WordSample? {
        val paths = strokes.sortedBy { it.points.firstOrNull()?.timeMs ?: 0L }.map { it.points.vecs() }.filter { it.isNotEmpty() }
        val b = Box.of(paths.flatten()) ?: return null
        val size = maxOf(b.width, b.height)
        if (size <= 0.0 || xHeight <= 0.0) return null
        val k = (size / xHeight).coerceIn(0.6, 4.0) / size
        val foot = -maxOf(0.0, 0.5 - b.height * k / 2)
        return WordSample(text, paths.map { p ->
            val q = p.map { Vec((it.x - b.minX) * k, (it.y - b.maxY) * k + foot) }
            if (q.size == 1) listOf(q[0], q[0] + Vec(0.03, 0.02)) else q
        }, source)
    }

    /** [text] as you draw it: one of your drawings, any of them with [vary], else the first. Null when it isn't defined. */
    fun drawn(text: String, words: WordLibrary, vary: kotlin.random.Random? = null): List<List<Vec>>? {
        val all = words.samples(known(text, words) ?: return null)
        return (if (vary != null) all[vary.nextInt(all.size)] else all.first()).strokes
    }

    /** A drawing to compare: one path through its strokes, in a box one across. */
    private fun shape(paths: List<List<Vec>>): Array<DoubleArray>? {
        val all = paths.filter { it.isNotEmpty() }.flatten()
        if (all.size < 2) return null
        val b = Box.of(all)!!
        val size = maxOf(b.width, b.height)
        if (size <= 0.0) return null
        return Dtw.prepare(resample(all.map { Vec((it.x - b.centerX) / size, (it.y - b.centerY) / size) }, N))
    }

    /** Whether [a] and [b] are the same ink, kept twice. */
    fun same(a: WordSample, b: WordSample): Boolean {
        val f = shape(a.strokes) ?: return false
        return Dtw.distance(f, shape(b.strokes) ?: return false) < SAME
    }

    /** Your own emoji, ready to be recognized. */
    class Index(private val words: WordLibrary) {
        private var version = -1
        private var mine: List<Triple<String, Int, Array<DoubleArray>>> = emptyList()

        private fun ready(): List<Triple<String, Int, Array<DoubleArray>>> {
            if (version != words.version) {
                mine = words.words.filter { isEmoji(it) }.flatMap { t -> words.samples(t).mapNotNull { s -> shape(s.strokes)?.let { Triple(t, s.strokes.size, it) } } }
                version = words.version
            }
            return mine
        }

        /** The emoji of yours that [strokes] draw, with how far off they are, or null when they're none of them for sure. */
        fun read(strokes: List<InkStroke>): Pair<String, Double>? {
            val all = ready()
            if (all.isEmpty()) return null
            val paths = strokes.sortedBy { it.points.firstOrNull()?.timeMs ?: 0L }.map { it.points.vecs() }
            val f = shape(paths) ?: return null
            val best = HashMap<String, Double>()
            for ((t, n, s) in all) {
                if (n != paths.size) continue   // drawn with other strokes, it's compared with those drawn so
                val d = Dtw.distance(f, s, abandonAbove = NEAR * CLEAR)
                if (d < (best[t] ?: Double.POSITIVE_INFINITY)) best[t] = d
            }
            val (text, d) = best.minByOrNull { it.value } ?: return null
            if (d > NEAR || best.any { it.key != text && it.value < d * CLEAR }) return null
            return text to d
        }
    }
}
