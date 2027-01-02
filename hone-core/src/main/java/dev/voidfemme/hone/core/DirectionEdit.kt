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

    /** Directions as whole numbers, a turn being 65536 of them: angles apart come out the short way round by themselves, and counting is quicker than measuring. */
    private fun whole(d: FloatArray) = IntArray(d.size) { Math.round(d[it] / PI * HALF_TURN).toInt() }
    private const val HALF_TURN = 32768
    private const val GAP = (Params.GAP * HALF_TURN).toInt()
    private const val FAR = Int.MAX_VALUE / 4

    /** The two rows [distance] works in, one pair for each thread: reading a word asks for thousands of them. */
    private val rows = object : ThreadLocal<Array<IntArray>>() { override fun initialValue() = Array(2) { IntArray(Params.POINTS + 1) } }

    /**
     * Edit distance per step (0 alike, about 0.5 unrelated). When it can't come in under [abandonAbove] it gives up
     * and returns that, or something above it.
     */
    fun distance(a: FloatArray, b: FloatArray, abandonAbove: Double = Double.POSITIVE_INFINITY): Double = distance(whole(a), whole(b), abandonAbove)

    private fun distance(a: IntArray, b: IntArray, abandonAbove: Double = Double.POSITIVE_INFINITY): Double {
        val n = a.size; val m = b.size
        val bound = (abandonAbove * maxOf(n, m) * HALF_TURN).let { if (it < FAR) it.toInt() + 1 else FAR }
        // being k steps out of line takes k skipped steps: further out than the bound pays for, no way through comes in under it
        val off = minOf(bound / GAP + abs(n - m), n + m)
        val r = rows.get()!!.let { if (it[0].size > m) it else Array(2) { IntArray(m + 1) } }
        var prev = r[0]; var cur = r[1]
        for (j in 0..m) prev[j] = j * GAP
        for (i in 1..n) {
            val lo = maxOf(1, i - off); val hi = minOf(m, i + off)
            var left = if (lo == 1) i * GAP else FAR
            cur[lo - 1] = left
            var rowMin = left
            var diag = prev[lo - 1]
            val x = a[i - 1]
            for (j in lo..hi) {
                val up = prev[j]
                left = min(diag + abs((x - b[j - 1]).toShort().toInt()), min(up, left) + GAP)
                diag = up
                cur[j] = left
                rowMin = min(rowMin, left)
            }
            // the next row looks one further along
            if (hi < m) cur[hi + 1] = FAR
            // a row's cheapest cell never falls later, so past the bound it can't come back under
            if (rowMin > bound) return abandonAbove
            val t = prev; prev = cur; cur = t
        }
        return prev[m].toDouble() / HALF_TURN / maxOf(n, m)
    }

    /** More than the rounding of directions can be out by. */
    private const val ROUNDING = 1e-4

    class Index(private val lib: WordLibrary, private val use: (WordSample) -> Boolean = { true }) : WordRecognizer {
        override val name get() = "direction"
        override val version get() = VERSION
        override val near get() = Params.NEAR
        override val scoreScale get() = Params.SCORE_SCALE

        /** A stored writing: its directions and the coarse version of them. */
        private class Form(val d: IntArray, val c: IntArray) {
            /** How far it is from the first writing of its word ([distance]). */
            var fromFirst = 0.0
        }
        private val prepared = HashMap<String, Pair<Int, List<Form>>>()

        private fun of(text: String): List<Form> {
            val v = lib.version(text)
            prepared[text]?.let { (pv, list) -> if (pv == v) return list }
            val list = lib.samples(text).filter(use).mapNotNull { s -> directions(s.strokes)?.let { Form(whole(it), whole(coarse(it))) } }
            for (k in 1 until list.size) list[k].fromFirst = distance(list[0].d, list[k].d)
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

        private fun score(f: IntArray, fc: IntArray, samples: List<Form>, abandonAbove: Double): Double {
            // the nearest [Params.NEAREST] of them, nearest first
            val near = DoubleArray(Params.NEAREST) { Double.POSITIVE_INFINITY }
            fun keep(d0: Double) { var d = d0; for (k in near.indices) if (d < near[k]) { val t = near[k]; near[k] = d; d = t } }
            val n = samples.size
            val rough = abandonAbove * Params.COARSE_FACTOR + Params.COARSE_SLACK
            val look = if (abandonAbove.isFinite()) samples.filter { s -> distance(fc, s.c, rough) <= rough } else samples
            repeat(n - look.size) { keep(abandonAbove) }
            // from one writing to another is never further than by way of a third (costs are angles, and skipping costs the
            // same both ways). So how far the word's first writing is says how near the others can be at best, and a word
            // that looks nothing like the ink takes one comparison instead of one for each time you wrote it
            var first = Double.NaN
            if (look.size > 1) {
                val most = min(abandonAbove, near[near.size - 1]) + samples.maxOf { it.fromFirst } + ROUNDING
                first = distance(f, samples[0].d, most)
                if (first > most) { repeat(look.size) { keep(abandonAbove) }; first = Double.NaN; if (abandonAbove.isFinite()) return mean(near, n) }
            }
            for (s in look) {
                // one further than those there already changes nothing, so it needn't be worked out to the end
                val limit = min(abandonAbove, near[near.size - 1])
                keep(when {
                    s === samples[0] && !first.isNaN() -> first
                    first - s.fromFirst > limit + ROUNDING -> abandonAbove
                    else -> distance(f, s.d, limit)
                })
            }
            return mean(near, n)
        }

        private fun mean(near: DoubleArray, n: Int): Double {
            return if (n == 0) Double.NaN else { var sum = 0.0; val k = minOf(n, near.size); for (i in 0 until k) sum += near[i]; sum / k }
        }

        override fun nearest(ink: WordInk, max: Int, within: Double): List<Pair<String, Double>> {
            val d0 = inkDirections(ink) ?: return emptyList()
            val f = whole(d0); val fc = whole(coarse(d0))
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
            return score(whole(f), whole(coarse(f)), samples, Double.POSITIVE_INFINITY)
        }
    }
}
