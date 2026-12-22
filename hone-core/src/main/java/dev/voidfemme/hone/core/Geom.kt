package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A plain 2D point for the math. InkPoint carries the extra pen data. */
data class Vec(val x: Double, val y: Double) {
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y)
    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y)
    operator fun times(k: Double) = Vec(x * k, y * k)
    fun dot(o: Vec) = x * o.x + y * o.y
    val length: Double get() = hypot(x, y)
    fun dist(o: Vec) = hypot(x - o.x, y - o.y)
    fun normalized(): Vec {
        val l = length
        return if (l < 1e-12) ZERO else Vec(x / l, y / l)
    }

    companion object {
        val ZERO = Vec(0.0, 0.0)
    }
}

fun InkPoint.vec() = Vec(x.toDouble(), y.toDouble())
fun List<InkPoint>.vecs(): List<Vec> = map { it.vec() }
fun InkPoint.at(v: Vec) = copy(x = v.x.toFloat(), y = v.y.toFloat())

/** The box around every point of [strokes], without building a list of them; null with no points. */
fun inkBox(strokes: List<InkStroke>): Box? {
    var minX = Double.POSITIVE_INFINITY; var minY = Double.POSITIVE_INFINITY
    var maxX = Double.NEGATIVE_INFINITY; var maxY = Double.NEGATIVE_INFINITY
    var any = false
    for (st in strokes) {
        if (st.points.isEmpty()) continue
        val e = st.extent
        if (e[0] < minX) minX = e[0].toDouble(); if (e[2] > maxX) maxX = e[2].toDouble()
        if (e[1] < minY) minY = e[1].toDouble(); if (e[3] > maxY) maxY = e[3].toDouble()
        any = true
    }
    return if (any) Box(minX, minY, maxX, maxY) else null
}

fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t
fun lerp(a: Vec, b: Vec, t: Double) = Vec(lerp(a.x, b.x, t), lerp(a.y, b.y, t))

/** Axis-aligned box. y grows downward, like the screen. */
data class Box(val minX: Double, val minY: Double, val maxX: Double, val maxY: Double) {
    val width get() = maxX - minX
    val height get() = maxY - minY
    val centerX get() = (minX + maxX) / 2
    val centerY get() = (minY + maxY) / 2

    fun union(o: Box) = Box(min(minX, o.minX), min(minY, o.minY), max(maxX, o.maxX), max(maxY, o.maxY))
    fun expand(d: Double) = Box(minX - d, minY - d, maxX + d, maxY + d)
    fun contains(p: Vec) = p.x in minX..maxX && p.y in minY..maxY

    /** Distance from a point to the box; 0 inside. */
    fun distanceTo(p: Vec): Double {
        val dx = max(0.0, max(minX - p.x, p.x - maxX))
        val dy = max(0.0, max(minY - p.y, p.y - maxY))
        return hypot(dx, dy)
    }

    companion object {
        fun of(points: Iterable<Vec>): Box? {
            var b: Box? = null
            for (p in points) {
                b = if (b == null) Box(p.x, p.y, p.x, p.y)
                else Box(min(b.minX, p.x), min(b.minY, p.y), max(b.maxX, p.x), max(b.maxY, p.y))
            }
            return b
        }
    }
}

/** Distance travelled up to each point. */
fun cumulative(pts: List<Vec>): DoubleArray {
    val s = DoubleArray(pts.size)
    for (i in 1 until pts.size) s[i] = s[i - 1] + pts[i].dist(pts[i - 1])
    return s
}

fun pathLength(pts: List<Vec>): Double = if (pts.isEmpty()) 0.0 else cumulative(pts).last()

/** [n] points spaced evenly along the path. Works for single points and zero-length paths. */
fun resample(pts: List<Vec>, n: Int): List<Vec> {
    require(n >= 1)
    if (pts.isEmpty()) return emptyList()
    if (pts.size == 1 || n == 1) return List(n) { pts[0] }
    val s = cumulative(pts)
    val total = s.last()
    if (total < 1e-9) return List(n) { pts[0] }
    val out = ArrayList<Vec>(n)
    var j = 1
    for (k in 0 until n) {
        val target = total * k / (n - 1)
        while (j < pts.lastIndex && s[j] < target) j++
        val seg = s[j] - s[j - 1]
        val t = if (seg < 1e-12) 0.0 else ((target - s[j - 1]) / seg).coerceIn(0.0, 1.0)
        out.add(lerp(pts[j - 1], pts[j], t))
    }
    return out
}

/**
 * Like [resample], but every sharp turn of [pts] stays an exact point: each stretch
 * between turns is resampled on its own, with points shared out by length. Plain
 * [resample] spaces points evenly along the whole path and can cut a pivot's tip off.
 */
fun resampleKeepingCorners(pts: List<Vec>, n: Int, span: Double = 0.1, thresholdRad: Double = Math.toRadians(55.0)): List<Vec> {
    if (pts.size < 3 || n < 4) return resample(pts, n)
    val cs = corners(pts, span, thresholdRad)
    if (cs.isEmpty() || n - 1 < cs.size + 1) return resample(pts, n)
    val cuts = listOf(0) + cs + (pts.size - 1)
    val s = cumulative(pts)
    val lens = cuts.zipWithNext { a, b -> s[b] - s[a] }
    val total = lens.sum()
    if (total < 1e-9) return resample(pts, n)
    // n - 1 gaps between points, at least one per stretch, the rest by length (largest remainder)
    val spare = n - 1 - lens.size
    val exact = lens.map { it / total * spare }
    val gaps = exact.map { 1 + it.toInt() }.toMutableList()
    var left = n - 1 - gaps.sum()
    for (i in exact.indices.sortedByDescending { exact[it] - exact[it].toInt() }) { if (left <= 0) break; gaps[i]++; left-- }
    val out = ArrayList<Vec>(n)
    out.add(pts[0])
    for ((k, ab) in cuts.zipWithNext().withIndex()) {
        val piece = resample(pts.subList(ab.first, ab.second + 1), gaps[k] + 1)
        out.addAll(piece.drop(1))
    }
    return out
}

/** Points about [spacing] apart along the path (at least 2). */
fun resampleSpacing(pts: List<Vec>, spacing: Double): List<Vec> {
    val n = (pathLength(pts) / spacing).toInt().coerceIn(1, 4000) + 1
    return resample(pts, max(2, n))
}

/**
 * Direction of travel at point [i], measured across [span] of path length
 * rather than between neighbours, so sensor jitter doesn't flip it around.
 */
fun directionAt(pts: List<Vec>, i: Int, span: Double, s: DoubleArray = cumulative(pts)): Vec {
    if (pts.size < 2) return Vec.ZERO
    var a = i
    while (a > 0 && s[i] - s[a] < span / 2) a--
    var b = i
    while (b < pts.lastIndex && s[b] - s[i] < span / 2) b++
    if (a == b) return Vec.ZERO
    return (pts[b] - pts[a]).normalized()
}

/** Angle in radians between two directions, 0..π. */
fun angleBetween(a: Vec, b: Vec): Double {
    val la = a.length
    val lb = b.length
    if (la < 1e-12 || lb < 1e-12) return 0.0
    return acos((a.dot(b) / (la * lb)).coerceIn(-1.0, 1.0))
}

// ---------- statistics ----------

fun median(values: List<Double>): Double {
    require(values.isNotEmpty()) { "median of nothing" }
    val v = values.sorted()
    val m = v.size / 2
    return if (v.size % 2 == 1) v[m] else (v[m - 1] + v[m]) / 2
}

fun percentile(values: List<Double>, p: Double): Double {
    require(values.isNotEmpty())
    val v = values.sorted()
    val pos = (p / 100.0).coerceIn(0.0, 1.0) * (v.size - 1)
    val lo = pos.toInt()
    val hi = min(lo + 1, v.lastIndex)
    return lerp(v[lo], v[hi], pos - lo)
}

fun weightedMedian(values: List<Double>, weights: List<Double>): Double {
    require(values.isNotEmpty() && values.size == weights.size)
    val order = values.indices.sortedBy { values[it] }
    val total = weights.sum()
    if (total <= 0) return median(values)
    var acc = 0.0
    for (i in order) {
        acc += weights[i]
        if (acc >= total / 2) return values[i]
    }
    return values[order.last()]
}

/** y = slope·x + intercept. */
data class Line(val slope: Double, val intercept: Double) {
    fun y(x: Double) = slope * x + intercept
}

/**
 * Theil–Sen fit: the median of all pairwise slopes. Shrugs off up to ~29% outliers,
 * which matters because descenders and loops land among the baseline points.
 */
fun robustLine(points: List<Vec>): Line? {
    if (points.isEmpty()) return null
    if (points.size == 1) return Line(0.0, points[0].y)
    val slopes = ArrayList<Double>()
    // Cap the pair count on very long lines; a stride keeps it deterministic.
    val stride = max(1, points.size / 60)
    for (i in points.indices step stride) for (j in i + 1 until points.size step stride) {
        val dx = points[j].x - points[i].x
        if (abs(dx) > 1e-9) slopes.add((points[j].y - points[i].y) / dx)
    }
    val slope = if (slopes.isEmpty()) 0.0 else median(slopes)
    val intercept = median(points.map { it.y - slope * it.x })
    return Line(slope, intercept)
}

/** Least-squares x = a·y + b; returns a (how x changes as y grows). */
fun fitXonY(points: List<Vec>): Double? {
    if (points.size < 2) return null
    val my = points.sumOf { it.y } / points.size
    val mx = points.sumOf { it.x } / points.size
    var num = 0.0
    var den = 0.0
    for (p in points) {
        num += (p.y - my) * (p.x - mx)
        den += (p.y - my) * (p.y - my)
    }
    return if (den < 1e-12) null else num / den
}

// ---------- smoothing ----------

/**
 * Indices where the path turns sharply (cusps, the tip of an i, the point of a v).
 * Smoothing stops at these, so corners stay sharp while wobble between them goes.
 */
fun corners(pts: List<Vec>, span: Double, thresholdRad: Double): List<Int> {
    if (pts.size < 3) return emptyList()
    val s = cumulative(pts)
    val turn = DoubleArray(pts.size)
    for (i in 1 until pts.lastIndex) {
        var a = i
        while (a > 0 && s[i] - s[a] < span) a--
        var b = i
        while (b < pts.lastIndex && s[b] - s[i] < span) b++
        turn[i] = angleBetween(pts[i] - pts[a], pts[b] - pts[i])
    }
    val out = ArrayList<Int>()
    for (i in 1 until pts.lastIndex) {
        if (turn[i] < thresholdRad) continue
        // keep only the sharpest point of each corner
        var isMax = true
        var j = i - 1
        while (j > 0 && s[i] - s[j] < span) { if (turn[j] > turn[i]) { isMax = false; break }; j-- }
        j = i + 1
        while (isMax && j < pts.lastIndex && s[j] - s[i] < span) { if (turn[j] >= turn[i]) { isMax = false; break }; j++ }
        if (isMax) out.add(i)
    }
    return out
}

/**
 * Gaussian smoothing along the path with corners held fixed.
 * [sigma] is in the same units as the points (path length).
 */
fun smoothPath(pts: List<Vec>, sigma: Double, cornerSpan: Double, cornerRad: Double = Math.toRadians(70.0)): List<Vec> {
    if (pts.size < 3 || sigma <= 1e-9) return pts
    val s = cumulative(pts)
    val fixed = HashSet<Int>().apply { add(0); add(pts.lastIndex); addAll(corners(pts, cornerSpan, cornerRad)) }
    val breaks = fixed.sorted()
    val out = pts.toMutableList()
    for (k in 0 until breaks.lastIndex) {
        val from = breaks[k]
        val to = breaks[k + 1]
        for (i in from + 1 until to) {
            var wx = 0.0
            var wy = 0.0
            var w = 0.0
            var j = i
            while (j > from && s[i] - s[j] < 3 * sigma) j--
            while (j <= to && s[j] - s[i] < 3 * sigma) {
                val d = s[j] - s[i]
                val g = exp(-d * d / (2 * sigma * sigma))
                wx += pts[j].x * g; wy += pts[j].y * g; w += g
                j++
            }
            out[i] = Vec(wx / w, wy / w)
        }
    }
    return out
}
