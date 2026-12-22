package dev.voidfemme.hone.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.min

/**
 * Word recognition by direction edit distance (an elastic chain code). A word's body (short
 * strokes such as dots and crosses dropped, the rest joined in writing order, pen-lift jumps
 * not counted) is resampled to [Params.POINTS] points evenly along its length, and what's kept
 * is the direction the pen travels at each step. Position and size don't matter, only the
 * sequence of directions. Two words are compared with an edit distance: swapping one step
 * for another costs their angle apart over pi (0 same, 1 opposite), and skipping a step in
 * either word costs [Params.GAP], so a longer loop or tail can be skipped cheaply.
 *
 * On 426 writings of 32 of your words (leave one out, other documents only) it was right
 * 95.5% of the time, against 88.0% for whole-word DTW (research thread hone-compete-fourier).
 * One stored writing is 64 numbers.
 */
object DirectionEdit {

    /** Everything worth tuning, in one place. Bump [VERSION] when you change any of it. */
    object Params {
        /** Points a body is resampled to; there are one fewer steps. */
        const val POINTS = 65

        /** Cost of skipping one step. 0.25 to 0.35 all score alike; at 1.0 it falls to about 91%. */
        const val GAP = 0.3f

        /** Strokes shorter than this share of the longest are marks, not body (same rule as [WordMatch]). */
        const val MARK_SHARE = WordMatch.MARK_SHARE

        /** Samples a word needs before it's recognized at all. */
        const val MIN_SAMPLES = 3

        /** The nearest this many samples of a word are averaged; 1 scored best (2 or 3 slightly worse). */
        const val NEAREST = 1

        /** Steps merged into one for the quick first look that skips samples that are plainly not close. */
        const val COARSE = 4

        /** A sample whose quick look is further than this times the bound (plus [COARSE_SLACK]) isn't compared fully. */
        const val COARSE_FACTOR = 1.3
        const val COARSE_SLACK = 0.03

        /** Distance (per step) within which [Index.nearest] offers a word. Tuned on your corrected words. */
        const val NEAR = 0.13

        /** Distance times this is an alignment-like score. Tuned on your corrected words. */
        const val SCORE_SCALE = 24.0
    }

    const val VERSION = 1

    /** A body's travel directions (radians), or null when there's no body. */
    fun directions(strokes: List<List<Vec>>): FloatArray? {
        val lens = strokes.map { s -> var l = 0.0; for (i in 1 until s.size) l += s[i].dist(s[i - 1]); l }
        val longest = lens.maxOrNull() ?: return null
        if (longest <= 0.0) return null
        // kept strokes in writing order, each moved to start where the last ended: the jump between them isn't path
        val path = ArrayList<Vec>()
        for ((i, s) in strokes.withIndex()) {
            if (s.size < 2 || lens[i] < Params.MARK_SHARE * longest) continue
            val shift = if (path.isEmpty()) Vec(0.0, 0.0) else Vec(path.last().x - s[0].x, path.last().y - s[0].y)
            for (p in s) path.add(Vec(p.x + shift.x, p.y + shift.y))
        }
        if (path.size < 2) return null
        val r = resample(path, Params.POINTS)
        return FloatArray(r.size - 1) { atan2(r[it + 1].y - r[it].y, r[it + 1].x - r[it].x).toFloat() }
    }

    /** [d] with every [Params.COARSE] steps averaged into one: a sixteenth of the work to compare. */
    fun coarse(d: FloatArray): FloatArray {
        val k = Params.COARSE
        return FloatArray(d.size / k) { i ->
            var sx = 0.0; var sy = 0.0
            for (j in i * k until (i + 1) * k) { sx += kotlin.math.cos(d[j].toDouble()); sy += kotlin.math.sin(d[j].toDouble()) }
            atan2(sy, sx).toFloat()
        }
    }

    private fun angleCost(a: Float, b: Float): Float {
        var d = abs(a - b)
        if (d > PI.toFloat()) d = (2 * PI).toFloat() - d
        return d / PI.toFloat()
    }

    /** Edit distance per step (0 alike, about 0.5 unrelated). Gives up and returns [abandonAbove] when it can't come in under it. */
    fun distance(a: FloatArray, b: FloatArray, abandonAbove: Double = Double.POSITIVE_INFINITY): Double {
        val gap = Params.GAP
        val n = a.size; val m = b.size
        val bound = abandonAbove * maxOf(n, m)
        var prev = FloatArray(m + 1) { it * gap }
        var cur = FloatArray(m + 1)
        for (i in 1..n) {
            cur[0] = i * gap
            var rowMin = cur[0]
            for (j in 1..m) {
                val v = min(prev[j - 1] + angleCost(a[i - 1], b[j - 1]), min(prev[j], cur[j - 1]) + gap)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            // a row's cheapest cell never falls later, so past the bound it can't come back under
            if (rowMin > bound) return abandonAbove
            val t = prev; prev = cur; cur = t
        }
        return prev[m].toDouble() / maxOf(n, m)
    }

    class Index(private val lib: WordLibrary, private val use: (WordSample) -> Boolean = { true }) : WordRecognizer {
        override val name get() = "direction"
        override val version get() = VERSION
        override val near get() = Params.NEAR
        override val scoreScale get() = Params.SCORE_SCALE

        /** A stored writing: its directions and the coarse version of them. */
        private class Form(val d: FloatArray, val c: FloatArray)
        private val prepared = HashMap<String, Pair<Int, List<Form>>>()

        private fun of(text: String): List<Form> {
            val v = lib.version(text)
            prepared[text]?.let { (pv, list) -> if (pv == v) return list }
            val list = lib.samples(text).filter(use).mapNotNull { s -> directions(s.strokes)?.let { Form(it, coarse(it)) } }
            prepared[text] = v to list
            return list
        }

        private var allOf = -1
        private var allVal: List<String> = emptyList()
        private val all: List<String>
            get() {
                if (allOf != lib.version) { allVal = lib.words.filter { has(it) && it.none { c -> c.isWhitespace() } }; allOf = lib.version }
                return allVal
            }

        override fun has(text: String) = of(text).size >= Params.MIN_SAMPLES

        private fun inkDirections(ink: WordInk) = directions(WordMatch.strokesOf(ink))

        private fun score(f: FloatArray, fc: FloatArray, samples: List<Form>, abandonAbove: Double): Double =
            samples.map { s ->
                if (abandonAbove.isFinite() && distance(fc, s.c) > abandonAbove * Params.COARSE_FACTOR + Params.COARSE_SLACK) abandonAbove
                else distance(f, s.d, abandonAbove)
            }.sorted().take(Params.NEAREST).average()

        override fun nearest(ink: WordInk, max: Int, within: Double): List<Pair<String, Double>> {
            val f = inkDirections(ink) ?: return emptyList()
            val fc = coarse(f)
            val out = ArrayList<Pair<String, Double>>()
            var bound = within
            for (text in all) {
                // a word further than the current [max]th best can't make the list, so comparisons give up there
                val d = score(f, fc, of(text), bound * 1.0001)
                if (d <= within && d <= bound) {
                    out.add(text to d)
                    if (out.size >= max) { out.sortBy { it.second }; while (out.size > max) out.removeAt(out.size - 1); bound = minOf(within, out.last().second) }
                }
            }
            return out.sortedBy { it.second }
        }

        override fun distance(ink: WordInk, text: String): Double? {
            val core = text.trim { !it.isLetterOrDigit() }
            if (core.isEmpty() || core.any { it.isWhitespace() }) return null
            val samples = listOf(core, core.lowercase()).distinct().map { of(it) }.firstOrNull { it.size >= Params.MIN_SAMPLES } ?: return null
            val f = inkDirections(ink) ?: return null
            return score(f, coarse(f), samples, Double.POSITIVE_INFINITY)
        }
    }
}
