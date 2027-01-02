package dev.voidfemme.hone.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Dynamic time warping: how alike two pen paths are once each is allowed to
 * speed up and slow down along the other. Paths should already be normalized
 * (see [Shape.normalize]); comparing is in x-height units.
 */
object Dtw {

    /** How much direction of travel counts next to position. */
    const val DIRECTION_WEIGHT = 0.35

    /** A path's comparison features, worked out once so it can be compared many times. */
    fun prepare(p: List<Vec>): Array<DoubleArray> = features(p)

    private fun features(p: List<Vec>): Array<DoubleArray> {
        val s = cumulative(p)
        val span = max(1e-6, s.last() * 0.08)
        return Array(p.size) { i ->
            val d = directionAt(p, i, span, s)
            doubleArrayOf(p[i].x, p[i].y, d.x * DIRECTION_WEIGHT, d.y * DIRECTION_WEIGHT)
        }
    }

    private fun cost(a: DoubleArray, b: DoubleArray): Double {
        // features are four numbers (see [features]): spelled out, same sums in the same order
        if (a.size == 4 && b.size == 4) {
            val d0 = a[0] - b[0]; val d1 = a[1] - b[1]; val d2 = a[2] - b[2]; val d3 = a[3] - b[3]
            var c = 0.0
            c += d0 * d0; c += d1 * d1; c += d2 * d2; c += d3 * d3
            return kotlin.math.sqrt(c)
        }
        var c = 0.0
        for (k in a.indices) { val d = a[k] - b[k]; c += d * d }
        return kotlin.math.sqrt(c)
    }

    private class Table(val acc: Array<DoubleArray>, val n: Int, val m: Int)

    private fun table(a: List<Vec>, b: List<Vec>, band: Double): Table {
        val fa = features(a)
        val fb = features(b)
        val n = fa.size
        val m = fb.size
        val w = max((band * max(n, m)).toInt(), abs(n - m)) + 1
        val inf = Double.POSITIVE_INFINITY
        val acc = Array(n + 1) { DoubleArray(m + 1) { inf } }
        acc[0][0] = 0.0
        for (i in 1..n) {
            val center = i.toDouble() * m / n
            val lo = max(1, (center - w).toInt())
            val hi = min(m, (center + w).toInt() + 1)
            for (j in lo..hi) {
                val best = min(acc[i - 1][j - 1], min(acc[i - 1][j], acc[i][j - 1]))
                if (best < inf) acc[i][j] = best + cost(fa[i - 1], fb[j - 1])
            }
        }
        return Table(acc, n, m)
    }

    /** Average per-step cost; 0 for identical paths. Roughly "x-heights apart". */
    fun distance(a: List<Vec>, b: List<Vec>, band: Double = 0.25): Double {
        if (a.isEmpty() || b.isEmpty()) return Double.POSITIVE_INFINITY
        return distance(features(a), features(b), band)
    }

    /** The two rows [distance] works in, one pair for each thread: a page's alignments ask for millions of them. */
    private class Rows { var a = DoubleArray(64); var b = DoubleArray(64) }
    private val rows = object : ThreadLocal<Rows>() { override fun initialValue() = Rows() }

    /**
     * [distance] on prepared paths (see [prepare]), keeping only two rows of the table.
     * Gives up and returns infinity as soon as the result is sure to be above
     * [abandonAbove]: costs only add up, so once a whole row is past it, so is the end, and
     * whatever the way through, the last two points are still to be paid for.
     * Same arithmetic in the same order as the full table, so the same result.
     */
    fun distance(fa: Array<DoubleArray>, fb: Array<DoubleArray>, band: Double = 0.25, abandonAbove: Double = Double.POSITIVE_INFINITY): Double {
        val n = fa.size
        val m = fb.size
        if (n == 0 || m == 0) return Double.POSITIVE_INFINITY
        val w = max((band * max(n, m)).toInt(), abs(n - m)) + 1
        val inf = Double.POSITIVE_INFINITY
        // a hair of room, so that rounding never gives up on what would have come out just within it
        val limit = if (abandonAbove == inf) inf else abandonAbove * (n + m) * (1 + 1e-9)
        // the last pair is on every way through
        val end = if (limit == inf || n == 1) 0.0 else cost(fa[n - 1], fb[m - 1])
        if (end > limit) return inf
        val r = rows.get()!!
        if (r.a.size < m + 1) { r.a = DoubleArray(m + 1); r.b = DoubleArray(m + 1) }
        var prev = r.a
        var cur = r.b
        java.util.Arrays.fill(prev, 0, m + 1, inf)
        prev[0] = 0.0
        for (i in 1..n) {
            val center = i.toDouble() * m / n
            val lo = max(1, (center - w).toInt())
            val hi = min(m, (center + w).toInt() + 1)
            java.util.Arrays.fill(cur, 0, m + 1, inf)
            var rowMin = inf
            val a = fa[i - 1]
            val plain = a.size == 4
            val a0 = a[0]; val a1 = a[1]; val a2 = if (plain) a[2] else 0.0; val a3 = if (plain) a[3] else 0.0
            var diag = prev[lo - 1]
            var left = inf
            for (j in lo..hi) {
                val up = prev[j]
                val best = min(diag, min(up, left))
                diag = up
                if (best < inf) {
                    val b = fb[j - 1]
                    val v = if (plain && b.size == 4) {
                        val d0 = a0 - b[0]; val d1 = a1 - b[1]; val d2 = a2 - b[2]; val d3 = a3 - b[3]
                        best + kotlin.math.sqrt(d0 * d0 + d1 * d1 + d2 * d2 + d3 * d3)
                    } else best + cost(a, b)
                    cur[j] = v
                    left = v
                    if (v < rowMin) rowMin = v
                } else left = inf
            }
            if ((if (i < n) rowMin + end else rowMin) > limit) return inf
            val t = prev; prev = cur; cur = t
        }
        return prev[m] / (n + m)
    }

    /** Matched index pairs (i in a, j in b), start to end. */
    fun path(a: List<Vec>, b: List<Vec>, band: Double = 0.25): List<Pair<Int, Int>> {
        val t = table(a, b, band)
        val out = ArrayList<Pair<Int, Int>>()
        var i = t.n
        var j = t.m
        while (i > 0 && j > 0) {
            out.add(i - 1 to j - 1)
            val diag = t.acc[i - 1][j - 1]
            val up = t.acc[i - 1][j]
            val left = t.acc[i][j - 1]
            when {
                diag <= up && diag <= left -> { i--; j-- }
                up <= left -> i--
                else -> j--
            }
        }
        return out.asReversed()
    }
}

/** Turning ink into comparable letter shapes. */
object Shape {
    /** Points per normalized letter. */
    const val N = 32

    /**
     * Upright, baseline-relative, x-height-scaled copy of a letter's path:
     * x starts at 0 on the left edge, y is 0 on the baseline and -1 at the x-height.
     */
    fun normalize(points: List<Vec>, baseline: Line, xHeight: Double, slantTan: Double, n: Int = N): List<Vec> {
        if (points.isEmpty()) return emptyList()
        val up = points.map { p ->
            val v = p.y - baseline.y(p.x)
            Vec(p.x + v * slantTan, v)
        }
        val minX = up.minOf { it.x }
        return resample(up.map { Vec((it.x - minX) / xHeight, it.y / xHeight) }, n)
    }

    /** Back from normalized letter space to the page. */
    fun place(norm: List<Vec>, originX: Double, baseline: Line, xHeight: Double, slantTan: Double): List<Vec> =
        norm.map { q ->
            val v = q.y * xHeight
            val xUpright = originX + q.x * xHeight
            val x = xUpright - v * slantTan
            Vec(x, baseline.y(x) + v)
        }

    fun width(norm: List<Vec>) = if (norm.isEmpty()) 0.0 else norm.maxOf { it.x } - norm.minOf { it.x }

    /** Height digits are scaled to before their shapes are compared (about your digits' own). */
    const val DIGIT_HEIGHT = 1.2

    /**
     * [pts] scaled to [h] tall, left edge at x = 0, bottom on y = 0. Digits are compared this
     * way: how tall they stand next to the letters changes from word to word (a 4 in "4th" is
     * two or three x-heights, one written alone is about one), and that alone
     * made your own 4s look unlike your 4s.
     */
    fun toHeight(pts: List<Vec>, h: Double = DIGIT_HEIGHT): List<Vec> {
        if (pts.isEmpty()) return pts
        val minX = pts.minOf { it.x }
        val minY = pts.minOf { it.y }
        val maxY = pts.maxOf { it.y }
        val k = h / kotlin.math.max(maxY - minY, 0.05)
        return pts.map { Vec((it.x - minX) * k, (it.y - maxY) * k) }
    }

    /**
     * The pieces of a path split at [breaks] (indices where a new pen stroke starts), put
     * left to right by where each starts, and joined again; null when there's only one
     * piece or they're already in that order. A 4 written line first and then its L, or the
     * L first and then the line, is the same 4 once its pieces are put in this order.
     */
    fun leftToRight(pts: List<Vec>, breaks: IntArray): List<Vec>? {
        if (breaks.isEmpty()) return null
        val cuts = (listOf(0) + breaks.filter { it in 1 until pts.size } + pts.size).distinct()
        if (cuts.size < 3) return null
        val pieces = cuts.zipWithNext().map { (a, b) -> pts.subList(a, b) }.filter { it.isNotEmpty() }
        val sorted = pieces.sortedBy { piece -> piece.minOf { it.x } }
        if (sorted == pieces) return null
        return sorted.flatten()
    }
}
