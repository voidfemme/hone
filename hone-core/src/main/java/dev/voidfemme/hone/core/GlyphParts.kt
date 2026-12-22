package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.max
import kotlin.math.min

/**
 * Small strokes that are part of a glyph's body, not a dot or a cross on it.
 *
 * The layout calls every small stroke "minor" (a dot, a t-cross, a 7's bar), and alignment
 * leaves minor strokes out of the letters' ink. That's wrong for a glyph built from two pen
 * strokes where one of them is small: a 4 written as a tall line plus a small L that runs into
 * it. Left out, the 4 is only its line, so checking a practice line saw a 1-like stroke and the library
 * learned a 4 that is only its ascender.
 *
 * A minor stroke counts as part of the body when all of these hold:
 *  - it is bent (an L or a hook), not a straight bar like a t-cross, a 7's bar or a dash;
 *  - it touches or crosses the word's main ink;
 *  - it is big enough not to be a dot;
 *  - it reaches down past the top of the stroke it touches, so a breve or an accent
 *    resting on a letter's top (й, ё) stays a mark.
 */
object GlyphParts {
    /** Smallest size (x-heights) of a body part; dots are smaller. */
    const val MIN_SIZE = 0.3
    /** How close (x-heights) it must come to the main ink to count as touching it. */
    const val TOUCH = 0.12
    /** How far the stroke bows away from the line between its ends, over that line's length. */
    const val MIN_BEND = 0.3
    /** How far (x-heights) below the top of the stroke it touches it must reach. */
    const val BELOW_TOP = 0.3

    /**
     * [main] with the body parts found among [minor] put in, in the order they were written,
     * and the minor strokes that are still marks.
     */
    fun split(main: List<InkStroke>, minor: List<InkStroke>, metrics: LineMetrics): Pair<List<InkStroke>, List<InkStroke>> {
        if (minor.isEmpty() || main.isEmpty()) return main to minor
        val parts = minor.filter { isPart(it, main, metrics) }
        if (parts.isEmpty()) return main to minor
        val merged = (main + parts).sortedBy { s -> s.points.firstOrNull()?.timeMs ?: 0L }
        return merged to minor.filter { it !in parts }
    }

    fun isPart(s: InkStroke, main: List<InkStroke>, metrics: LineMetrics): Boolean {
        val xh = metrics.xHeight
        if (xh <= 0.0 || s.points.size < 3) return false
        val pts = s.points.vecs()
        val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
        if (max(maxX - minX, maxY - minY) < MIN_SIZE * xh) return false
        if (bend(pts) < MIN_BEND) return false
        val reach = TOUCH * xh
        // y grows down: maxY is the stroke's lowest point
        return main.any { m ->
            val mp = m.points.vecs()
            mp.isNotEmpty() && maxY > mp.minOf { it.y } + BELOW_TOP * xh && touches(pts, mp, reach)
        }
    }

    /** Farthest distance of the path from the line through its ends, over that line's length. */
    fun bend(pts: List<Vec>): Double {
        val a = pts.first(); val b = pts.last()
        val chord = a.dist(b)
        val len = pathLength(pts)
        // a closed or nearly closed loop: as bent as can be
        if (chord < 0.2 * len) return 1.0
        val d = b - a
        val far = pts.maxOf { p -> kotlin.math.abs(d.x * (a.y - p.y) - (a.x - p.x) * d.y) / chord }
        return far / chord
    }

    private fun touches(a: List<Vec>, b: List<Vec>, reach: Double): Boolean {
        if (b.isEmpty()) return false
        // quick box check
        val ax0 = a.minOf { it.x } - reach; val ax1 = a.maxOf { it.x } + reach
        val ay0 = a.minOf { it.y } - reach; val ay1 = a.maxOf { it.y } + reach
        if (b.none { it.x in ax0..ax1 && it.y in ay0..ay1 }) {
            // the main stroke's points may be sparse: check its segments too
            if (b.size < 2 || b.zipWithNext().none { (p, q) -> min(p.x, q.x) <= ax1 && max(p.x, q.x) >= ax0 && min(p.y, q.y) <= ay1 && max(p.y, q.y) >= ay0 }) return false
        }
        if (a.size == 1 || b.size == 1) {
            val pa = if (a.size == 1) listOf(a[0], a[0]) else a
            val pb = if (b.size == 1) listOf(b[0], b[0]) else b
            return touches(pa, pb, reach)
        }
        for (i in 0 until a.size - 1) for (j in 0 until b.size - 1) {
            if (segmentDistance(a[i], a[i + 1], b[j], b[j + 1]) <= reach) return true
        }
        return false
    }

    private fun cross(o: Vec, a: Vec, b: Vec) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

    private fun pointSegment(p: Vec, a: Vec, b: Vec): Double {
        val d = b - a
        val l2 = d.dot(d)
        if (l2 < 1e-12) return p.dist(a)
        val t = ((p - a).dot(d) / l2).coerceIn(0.0, 1.0)
        return p.dist(a + d * t)
    }

    /** Distance between segments ab and cd: 0 when they cross. */
    fun segmentDistance(a: Vec, b: Vec, c: Vec, d: Vec): Double {
        val d1 = cross(c, d, a); val d2 = cross(c, d, b)
        val d3 = cross(a, b, c); val d4 = cross(a, b, d)
        if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) return 0.0
        return minOf(pointSegment(a, c, d), pointSegment(b, c, d), pointSegment(c, a, b), pointSegment(d, a, b))
    }
}
