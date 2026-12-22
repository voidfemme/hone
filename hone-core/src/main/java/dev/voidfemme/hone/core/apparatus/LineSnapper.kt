package dev.voidfemme.hone.core.apparatus

import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Compass mode's snapping (voidfemme, 12/20): the red ring settles on the drawn lines under it, and
 * where lines cross it settles on the crossing first.
 *
 * Built once from the page's lines ([lines]: each a polyline, x and y interleaved, in any one
 * unit), then asked many times ([snap]) while the ring is carried. Segments sit in a grid of
 * square cells so a question only looks at the few segments near it.
 *
 * What it prefers, nearest first within each kind:
 *  1. [SnapKind.CROSSING]: two lines (or one line with itself) crossing;
 *  2. [SnapKind.END]: the end of a line;
 *  3. [SnapKind.LINE]: the nearest point on a line.
 */
class LineSnapper(lines: List<FloatArray>, private val cell: Float = 48f) {

    enum class SnapKind { CROSSING, END, LINE }

    data class Snap(val x: Float, val y: Float, val kind: SnapKind)

    // segment k: (ax, ay, bx, by) at 4k, its line at line[k], its index along that line at seq[k]
    private val seg: FloatArray
    private val line: IntArray
    private val seq: IntArray
    private val ends: FloatArray
    /** The line each end belongs to, and where each line's segments start (one more at the end). */
    private val endLine: IntArray
    private val firstSeg: IntArray
    private val grid = HashMap<Long, IntArray>()
    private val endGrid = HashMap<Long, MutableList<Int>>()

    init {
        var n = 0
        for (l in lines) n += max(0, l.size / 2 - 1)
        seg = FloatArray(n * 4); line = IntArray(n); seq = IntArray(n)
        val e = ArrayList<Float>()
        val el = ArrayList<Int>()
        firstSeg = IntArray(lines.size + 1)
        val cells = HashMap<Long, MutableList<Int>>()
        var k = 0
        for ((li, l) in lines.withIndex()) {
            val m = l.size / 2
            firstSeg[li] = k
            if (m == 0) continue
            e += l[0]; e += l[1]; el += li
            if (m > 1) { e += l[2 * m - 2]; e += l[2 * m - 1]; el += li }
            for (j in 0 until m - 1) {
                val ax = l[2 * j]; val ay = l[2 * j + 1]; val bx = l[2 * j + 2]; val by = l[2 * j + 3]
                seg[4 * k] = ax; seg[4 * k + 1] = ay; seg[4 * k + 2] = bx; seg[4 * k + 3] = by
                line[k] = li; seq[k] = j
                val c0 = cellOf(min(ax, bx)); val c1 = cellOf(max(ax, bx))
                val r0 = cellOf(min(ay, by)); val r1 = cellOf(max(ay, by))
                for (cx in c0..c1) for (cy in r0..r1) cells.getOrPut(key(cx, cy)) { ArrayList(4) } += k
                k++
            }
        }
        for ((kk, v) in cells) grid[kk] = v.toIntArray()
        firstSeg[lines.size] = k
        ends = e.toFloatArray()
        endLine = el.toIntArray()
        for (i in 0 until ends.size / 2) endGrid.getOrPut(key(cellOf(ends[2 * i]), cellOf(ends[2 * i + 1]))) { ArrayList(2) } += i
    }

    val isEmpty: Boolean get() = seg.isEmpty() && ends.isEmpty()

    private fun cellOf(v: Float) = floor(v / cell).toInt()
    private fun key(cx: Int, cy: Int) = (cx.toLong() shl 32) or (cy.toLong() and 0xffffffffL)

    /** The segments whose cells come within [r] of (x, y). */
    private fun near(x: Float, y: Float, r: Float): IntArray {
        val out = LinkedHashSet<Int>()
        for (cx in cellOf(x - r)..cellOf(x + r)) for (cy in cellOf(y - r)..cellOf(y + r)) grid[key(cx, cy)]?.let { for (s in it) out += s }
        return out.toIntArray()
    }

    /**
     * Where the ring at (x, y) settles, if any line comes within [r]; a crossing or a line's end
     * within [r] wins over a nearer plain line.
     */
    fun snap(x: Float, y: Float, r: Float): Snap? {
        if (r <= 0f) return null
        val cand = near(x, y, r)
        // the segments that really pass within r
        val close = ArrayList<Int>()
        var bestLine: Snap? = null; var bestLineD = Float.MAX_VALUE
        for (s in cand) {
            val ax = seg[4 * s]; val ay = seg[4 * s + 1]; val bx = seg[4 * s + 2]; val by = seg[4 * s + 3]
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 < 1e-9f) 0f else (((x - ax) * dx + (y - ay) * dy) / len2).coerceIn(0f, 1f)
            val px = ax + dx * t; val py = ay + dy * t
            val d = hypot(px - x, py - y)
            if (d <= r) {
                close += s
                if (d < bestLineD) { bestLineD = d; bestLine = Snap(px, py, SnapKind.LINE) }
            }
        }
        if (close.isEmpty()) return null

        // crossings: every pair of nearby segments (not neighbours along the same line, which only share a point)
        var bestCross: Snap? = null; var bestCrossD = Float.MAX_VALUE
        val m = min(close.size, MAX_PAIRS)
        for (i in 0 until m) for (j in i + 1 until m) {
            val a = close[i]; val b = close[j]
            // (a hand-drawn line wobbles back on itself over a few points: only a real loop counts)
            if (line[a] == line[b] && kotlin.math.abs(seq[a] - seq[b]) <= SELF_GAP) continue
            val hit = cross(a, b) ?: continue
            val d = hypot(hit.first - x, hit.second - y)
            if (d <= r && d < bestCrossD) { bestCrossD = d; bestCross = Snap(hit.first, hit.second, SnapKind.CROSSING) }
        }
        if (bestCross != null) return bestCross

        var bestEnd: Snap? = null; var bestEndD = Float.MAX_VALUE
        for (cx in cellOf(x - r)..cellOf(x + r)) for (cy in cellOf(y - r)..cellOf(y + r)) endGrid[key(cx, cy)]?.let {
            for (i in it) {
                val ex = ends[2 * i]; val ey = ends[2 * i + 1]
                val d = hypot(ex - x, ey - y)
                if (d <= r && d < bestEndD) { bestEndD = d; bestEnd = Snap(ex, ey, SnapKind.END) }
            }
        }
        return bestEnd ?: bestLine
    }

    /**
     * Every crossing and every loose end on the page, for lining up with from afar (voidfemme, 12/22).
     * Where a closed line meets itself isn't a place, nor is one line grazing along another.
     * Worked out the first time it's asked for; a page too dense to pair up gives what was found
     * within [PAIR_BUDGET], and near the ring [snap] still finds the rest.
     */
    val places: List<Vec2> by lazy {
        val out = ArrayList<Vec2>()
        val taken = HashMap<Long, MutableList<Vec2>>()
        fun add(p: Vec2) {
            val cx = floor(p.x / SAME_PLACE).toInt(); val cy = floor(p.y / SAME_PLACE).toInt()
            for (x in cx - 1..cx + 1) for (y in cy - 1..cy + 1) taken[key(x, y)]?.let { if (it.any { q -> q.distanceTo(p) < SAME_PLACE }) return }
            taken.getOrPut(key(cx, cy)) { ArrayList(1) } += p
            out += p
        }
        var budget = PAIR_BUDGET
        cells@ for (segs in grid.values) for (i in segs.indices) for (j in i + 1 until segs.size) {
            if (--budget < 0) break@cells
            val a = segs[i]; val b = segs[j]
            if (line[a] == line[b] && kotlin.math.abs(seq[a] - seq[b]) <= SELF_GAP) continue
            val ux = seg[4 * a + 2] - seg[4 * a]; val uy = seg[4 * a + 3] - seg[4 * a + 1]
            val vx = seg[4 * b + 2] - seg[4 * b]; val vy = seg[4 * b + 3] - seg[4 * b + 1]
            if (kotlin.math.abs(ux * vy - uy * vx) < GRAZING * hypot(ux, uy) * hypot(vx, vy)) continue
            cross(a, b)?.let { add(Vec2(it.first, it.second)) }
        }
        for (i in 0 until ends.size / 2) {
            if (!meetsItself(i)) add(Vec2(ends[2 * i], ends[2 * i + 1]))
        }
        out
    }

    /**
     * Whether end [i] runs into its own line somewhere else along it: a circle closed up has no
     * loose ends. (A line that stops at another line does have one, and it is worth aiming at.)
     */
    private fun meetsItself(i: Int): Boolean {
        val x = ends[2 * i]; val y = ends[2 * i + 1]
        val l = endLine[i]
        var run = 0f
        val from = firstSeg[l]; val to = firstSeg[l + 1]
        val fromStart = i == 0 || endLine[i - 1] != l
        for (k in from until to) {
            val s = if (fromStart) k else to - 1 - (k - from)
            val ax = seg[4 * s]; val ay = seg[4 * s + 1]; val dx = seg[4 * s + 2] - ax; val dy = seg[4 * s + 3] - ay
            val len2 = dx * dx + dy * dy
            val before = run
            run += kotlin.math.sqrt(len2)
            if (before < ITS_OWN_END) continue
            val t = if (len2 < 1e-9f) 0f else (((x - ax) * dx + (y - ay) * dy) / len2).coerceIn(0f, 1f)
            if (hypot(ax + dx * t - x, ay + dy * t - y) <= CLOSED_UP) return true
        }
        return false
    }

    /** Where a line crosses the straight way from [a] to [b]; of several crossings, the one nearest [near]. */
    fun across(a: Vec2, b: Vec2, near: Vec2): Vec2? {
        val mid = (a + b) * 0.5f
        var best: Vec2? = null; var bestD = Float.MAX_VALUE
        for (s in near(mid.x, mid.y, a.distanceTo(b) / 2f)) {
            val hit = cross(a.x, a.y, b.x - a.x, b.y - a.y, s) ?: continue
            val p = Vec2(hit.first, hit.second)
            val d = p.distanceTo(near)
            if (d < bestD) { bestD = d; best = p }
        }
        return best
    }

    /** Where segments [a] and [b] cross, or null. */
    private fun cross(a: Int, b: Int): Pair<Float, Float>? =
        cross(seg[4 * a], seg[4 * a + 1], seg[4 * a + 2] - seg[4 * a], seg[4 * a + 3] - seg[4 * a + 1], b)

    /** Where the segment from (ax, ay) along (rx, ry) crosses segment [b], or null. */
    private fun cross(ax: Float, ay: Float, rx: Float, ry: Float, b: Int): Pair<Float, Float>? {
        val bx = seg[4 * b]; val by = seg[4 * b + 1]; val sx = seg[4 * b + 2] - bx; val sy = seg[4 * b + 3] - by
        val den = rx * sy - ry * sx
        if (kotlin.math.abs(den) < 1e-9f) return null       // parallel (or overlapping): no single crossing
        val qx = bx - ax; val qy = by - ay
        val t = (qx * sy - qy * sx) / den
        val u = (qx * ry - qy * rx) / den
        if (t < 0f || t > 1f || u < 0f || u > 1f) return null
        return (ax + rx * t) to (ay + ry * t)
    }

    private companion object {
        /** At most this many nearby segments are paired up for crossings (a dense scribble under the ring). */
        const val MAX_PAIRS = 160
        /** Segments of one line this close along it never count as crossing each other. */
        const val SELF_GAP = 3
        /** Places nearer each other than this are one place. */
        const val SAME_PLACE = 3f
        /** Lines meeting at less than about 8 degrees graze rather than cross (a circle gone over twice). */
        const val GRAZING = 0.14f
        /** Pairs of segments looked at for [places] before giving up. */
        const val PAIR_BUDGET = 600_000
        /** An end this near another part of its own line closes it up... */
        const val CLOSED_UP = 2.5f
        /** ...but not the first stretch, which is always near. */
        const val ITS_OWN_END = 14f
    }
}
