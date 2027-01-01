package dev.voidfemme.hone.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Word recognition by elastic matching (MSM, move-split-merge), the best single method in the
 * recognition competition (research thread hone-compete-elastic): 96.2% on 426 writings of 32
 * of your words (DTW 88.0%), and 87.7% on 220 words (DTW 69.0%).
 *
 * A word's body (short strokes dropped, the rest joined in writing order, pen lifts costing no
 * length) is resampled to [Params.POINTS] points evenly along its length. Each point is four
 * numbers: its position (own height, x centred on the word's mean) and the direction the pen
 * travels there (over a window of [Params.SPAN] of the path). Two words are compared with MSM:
 * a point may be matched, moved or split/merged, and every move or split costs [Params.C] plus
 * how far from its neighbours it lands. The ink is also compared in [Params.DISTORTIONS]
 * slightly stretched, sheared and rotated copies, keeping the closest, so your wobble in
 * aspect and slant doesn't count against it.
 *
 * It's the slowest of the three, so only the words that a quick direction edit distance
 * ([DirectionEdit]) puts in its top [Params.SHORTLIST] are compared this way.
 * One stored writing is 48 x 4 numbers (768 bytes as floats), plus 64 for the shortlist.
 */
object ElasticMsm {

    /** Everything worth tuning, in one place. Bump [VERSION] when you change any of it. */
    object Params {
        /** Points a body is resampled to. */
        const val POINTS = 48

        /** Weight of position and of direction in a point. */
        const val POS_W = 0.7
        const val DIR_W = 1.0

        /** Tangent window, as a share of the path. */
        const val SPAN = 0.04

        /** MSM cost of a move, split or merge. */
        const val C = 0.3

        /** Strokes shorter than this share of the longest are marks, not body. */
        const val MARK_SHARE = WordMatch.MARK_SHARE

        /** Samples a word needs before it's recognized at all. */
        const val MIN_SAMPLES = 3

        /** The nearest this many samples of a word are averaged; 1 scored best. */
        const val NEAREST = 1

        /** Words from the direction edit distance's ranking that get the full comparison; 0: all words. */
        const val SHORTLIST = 10

        /** Aspect (x stretch), shear and rotation (radians) of the extra copies of the ink. */
        val DISTORTIONS = listOf(
            doubleArrayOf(0.87, 0.0, 0.0), doubleArrayOf(1.15, 0.0, 0.0),
            doubleArrayOf(1.0, 0.12, 0.0), doubleArrayOf(1.0, -0.12, 0.0),
            doubleArrayOf(1.0, 0.0, 0.06), doubleArrayOf(1.0, 0.0, -0.06),
        )

        /** Distance (per point pair) within which [Index.nearest] offers a word. Tuned on your corrected words. */
        const val NEAR = 0.20

        /** Distance times this is an alignment-like score. Tuned on your corrected words. */
        const val SCORE_SCALE = 14.0
    }

    const val VERSION = 1
    private const val W = 4

    private fun distorted(strokes: List<List<Vec>>, d: DoubleArray): List<List<Vec>> {
        val (sx, sh, rot) = Triple(d[0], d[1], d[2])
        val c = cos(rot); val s = sin(rot)
        return strokes.map { st -> st.map { p ->
            val x = p.x + sh * p.y
            Vec((c * x - s * p.y) * sx, s * x + c * p.y)
        } }
    }

    /** A body's points: [Params.POINTS] rows of position and direction, flat; null when there's no body. */
    fun features(strokes: List<List<Vec>>): FloatArray? {
        val lens = strokes.map { st -> var l = 0.0; for (i in 1 until st.size) l += st[i].dist(st[i - 1]); l }
        val longest = lens.maxOrNull() ?: return null
        if (longest <= 0.0) return null
        val px = ArrayList<Double>(); val py = ArrayList<Double>(); val ps = ArrayList<Double>()
        var off = 0.0
        for ((k, st) in strokes.withIndex()) {
            if (st.size < 2 || lens[k] < Params.MARK_SHARE * longest) continue
            if (ps.isNotEmpty()) off = ps.last() + 1e-6          // a pen lift costs no length
            var a = 0.0
            for (i in st.indices) {
                if (i > 0) a += st[i].dist(st[i - 1])
                px.add(st[i].x); py.add(st[i].y); ps.add(a + off + ps.size * 1e-9)
            }
        }
        val m = ps.size
        if (m < 2 || ps.last() - ps.first() < 1e-9) return null
        val n = Params.POINTS
        val total = ps.last()
        val x = DoubleArray(n); val y = DoubleArray(n)
        var j = 0
        for (i in 0 until n) {
            val t = total * i / (n - 1)
            while (j < m - 2 && ps[j + 1] < t) j++
            val span = ps[j + 1] - ps[j]
            val f = if (span <= 0.0) 0.0 else ((t - ps[j]) / span).coerceIn(0.0, 1.0)
            x[i] = px[j] + f * (px[j + 1] - px[j]); y[i] = py[j] + f * (py[j + 1] - py[j])
        }
        val minY = y.min(); val h = maxOf(0.2, y.max() - minY); val mx = x.average()
        for (i in 0 until n) { x[i] = (x[i] - mx) / h; y[i] = (y[i] - minY) / h }
        val half = maxOf(1, Math.round(Params.SPAN * n / 2).toInt())
        val out = FloatArray(n * W)
        for (i in 0 until n) {
            val a = maxOf(0, i - half); val b = minOf(n - 1, i + half)
            val vx = x[b] - x[a]; val vy = y[b] - y[a]
            val l = hypot(vx, vy).let { if (it == 0.0) 1.0 else it }
            out[i * W] = (x[i] * Params.POS_W).toFloat(); out[i * W + 1] = (y[i] * Params.POS_W).toFloat()
            out[i * W + 2] = (vx / l * Params.DIR_W).toFloat(); out[i * W + 3] = (vy / l * Params.DIR_W).toFloat()
        }
        return out
    }

    private fun pd(a: FloatArray, i: Int, b: FloatArray, j: Int): Float {
        val dx = a[i * W] - b[j * W]; val dy = a[i * W + 1] - b[j * W + 1]
        val ex = a[i * W + 2] - b[j * W + 2]; val ey = a[i * W + 3] - b[j * W + 3]
        return sqrt(dx * dx + dy * dy + ex * ex + ey * ey)
    }

    /** Cost of moving a point that is [dxy] and [dxz] from its two neighbours, which are [dyz] apart: [Params.C], plus the nearer distance unless it lies between them. */
    private fun cost(dxy: Float, dxz: Float, dyz: Float): Float {
        val c = Params.C.toFloat()
        return if (dxy + dxz <= dyz * 1.0000001f) c else c + min(dxy, dxz)
    }

    /** What [distance] works in, for each thread: two rows of costs, two of how far apart the points are, and each word's own steps. */
    private val rows = object : ThreadLocal<Array<FloatArray>>() { override fun initialValue() = Array(5) { FloatArray(Params.POINTS) } }

    /** MSM distance per point pair (median about 0.14 for the same word, 0.32 for different ones, on your data). Returns [abandonAbove] when it can't come in under. */
    fun distance(a: FloatArray, b: FloatArray, abandonAbove: Double = Double.POSITIVE_INFINITY): Double {
        val n = a.size / W; val m = b.size / W
        val bound = abandonAbove * (n + m)
        val r = rows.get()!!.let { if (it[0].size >= m) it else Array(5) { FloatArray(m) } }
        var prev = r[0]; var cur = r[1]
        // how far each point of a is from every one of b: the row before and this one. Every cost is made of these and the words' own steps
        var was = r[2]; var now = r[3]
        val step = r[4]
        for (j in 1 until m) step[j] = pd(b, j, b, j - 1)
        for (j in 0 until m) was[j] = pd(a, 0, b, j)
        prev[0] = was[0]
        for (j in 1 until m) prev[j] = prev[j - 1] + cost(was[j], step[j], was[j - 1])
        for (i in 1 until n) {
            val own = pd(a, i, a, i - 1)
            val d = pd(a, i, b, 0)
            now[0] = d
            var left = prev[0] + cost(own, d, was[0])
            cur[0] = left
            var rowMin = left
            // what doesn't depend on the cell before goes first, in a loop of its own: the processor does several at once
            val ax = a[i * W]; val ay = a[i * W + 1]; val au = a[i * W + 2]; val av = a[i * W + 3]
            for (j in 1 until m) {
                val o = j * W
                val dx = ax - b[o]; val dy = ay - b[o + 1]; val ex = au - b[o + 2]; val ey = av - b[o + 3]
                now[j] = sqrt(dx * dx + dy * dy + ex * ex + ey * ey)
            }
            for (j in 1 until m) { val e = now[j]; cur[j] = min(prev[j - 1] + e, prev[j] + cost(own, e, was[j])) }
            for (j in 1 until m) {
                left = min(cur[j], left + cost(now[j], step[j], now[j - 1]))
                cur[j] = left
                rowMin = min(rowMin, left)
            }
            if (rowMin > bound) return abandonAbove
            var t = prev; prev = cur; cur = t
            t = was; was = now; now = t
        }
        return prev[m - 1].toDouble() / (n + m)
    }

    class Index(private val lib: WordLibrary, private val use: (WordSample) -> Boolean = { true }) : WordRecognizer {
        override val name get() = "elastic"
        override val version get() = VERSION
        override val near get() = Params.NEAR
        override val scoreScale get() = Params.SCORE_SCALE

        private val shortlist = DirectionEdit.Index(lib, use)
        private val prepared = HashMap<String, Pair<Int, List<FloatArray>>>()

        private fun of(text: String): List<FloatArray> {
            val v = lib.version(text)
            prepared[text]?.let { (pv, list) -> if (pv == v) return list }
            val list = lib.samples(text).filter(use).mapNotNull { features(it.strokes) }
            prepared[text] = v to list
            return list
        }

        override fun has(text: String) = of(text).size >= Params.MIN_SAMPLES

        /** The ink in its plain and distorted versions, for the last ink asked about (nearest then distance on the same ink share it). */
        private var lastInk: WordInk? = null
        private var lastVariants: List<FloatArray> = emptyList()
        private val memo = HashMap<String, Double>()

        private fun variants(ink: WordInk): List<FloatArray> {
            if (lastInk === ink) return lastVariants
            val strokes = WordMatch.strokesOf(ink)
            val out = ArrayList<FloatArray>()
            features(strokes)?.let { out.add(it) }
            if (out.isNotEmpty()) for (d in Params.DISTORTIONS) features(distorted(strokes, d))?.let { out.add(it) }
            lastInk = ink; lastVariants = out; memo.clear()
            return out
        }

        /** The closest of [samples] to any version of the ink, or at least [bound] when it can't beat that. */
        private fun best(vs: List<FloatArray>, samples: List<FloatArray>, bound: Double): Double {
            var b = bound
            for (s in samples) for (f in vs) { val d = distance(f, s, b); if (d < b) b = d }
            return b
        }

        private fun score(vs: List<FloatArray>, text: String, samples: List<FloatArray>, bound: Double): Double {
            memo[text]?.let { return it }
            val d = best(vs, samples, bound)
            if (d < bound) memo[text] = d
            return d
        }

        override fun nearest(ink: WordInk, max: Int, within: Double): List<Pair<String, Double>> {
            val vs = variants(ink)
            if (vs.isEmpty()) return emptyList()
            val words = if (Params.SHORTLIST > 0) shortlist.nearest(ink, Params.SHORTLIST, 1e9).map { it.first }
                else lib.words.filter { has(it) && it.none { c -> c.isWhitespace() } }
            val out = ArrayList<Pair<String, Double>>()
            var bound = within * 1.0001
            for (text in words) {
                val samples = of(text)
                if (samples.size < Params.MIN_SAMPLES) continue
                val d = score(vs, text, samples, bound)
                if (d <= within && d <= bound) {
                    out.add(text to d)
                    if (out.size >= max) { out.sortBy { it.second }; while (out.size > max) out.removeAt(out.size - 1); bound = minOf(bound, out.last().second * 1.0001) }
                }
            }
            return out.sortedBy { it.second }
        }

        override fun distance(ink: WordInk, text: String): Double? {
            val core = text.trim { !it.isLetterOrDigit() }
            if (core.isEmpty() || core.any { it.isWhitespace() }) return null
            val key = listOf(core, core.lowercase()).distinct().firstOrNull { of(it).size >= Params.MIN_SAMPLES } ?: return null
            val vs = variants(ink)
            if (vs.isEmpty()) return null
            return score(vs, key, of(key), Double.POSITIVE_INFINITY)
        }
    }
}
