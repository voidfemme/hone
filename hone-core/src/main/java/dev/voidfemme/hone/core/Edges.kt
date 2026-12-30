package dev.voidfemme.hone.core

import kotlin.math.abs
import kotlin.math.hypot

/** The edges of a shape made of pixels, as rings of points. */
object Edges {
    /** The rings of [m], [w] by [h] pixels, smoothed from the pixels' steps. One round a hole goes the other way about: [Fills.turn] is negative. */
    fun of(m: BooleanArray, w: Int, h: Int): List<List<Vec>> {
        fun on(x: Int, y: Int) = x in 0 until w && y in 0 until h && m[x + y * w]
        // each side of a pixel that has the shape on one side only is walked once, the shape on the right
        val been = BooleanArray((w + 1) * (h + 1))   // the level sides, by their left end
        val rings = ArrayList<List<Vec>>()
        for (y0 in 0..h) for (x0 in 0 until w) {
            if (been[x0 + y0 * (w + 1)] || on(x0, y0) == on(x0, y0 - 1)) continue
            val ring = ArrayList<Vec>()
            var x = x0; var y = y0
            var d = if (on(x0, y0)) 0 else 2   // 0 right, 1 down, 2 left, 3 up
            if (d == 2) x = x0 + 1
            val sx = x; val sy = y; val sd = d
            do {
                if (d == 0) been[x + y * (w + 1)] = true else if (d == 2) been[x - 1 + y * (w + 1)] = true
                val nx = x + DX[d]; val ny = y + DY[d]
                // the middle of each side: a slope comes out as a slope
                ring.add(Vec((x + nx) / 2.0, (y + ny) / 2.0))
                x = nx; y = ny
                // the pixels ahead, to the right and to the left; the shape's pixels touch by their sides only
                val right = when (d) { 0 -> on(x, y); 1 -> on(x - 1, y); 2 -> on(x - 1, y - 1); else -> on(x, y - 1) }
                val left = when (d) { 0 -> on(x, y - 1); 1 -> on(x, y); 2 -> on(x - 1, y); else -> on(x - 1, y - 1) }
                d = if (!right) (d + 1) % 4 else if (left) (d + 3) % 4 else d
            } while (x != sx || y != sy || d != sd)
            if (Fills.area(listOf(ring)) >= SPECK) rings.add(simple(ring))
        }
        return rings
    }

    /** [ring] with no more points than it takes to stay within a pixel of it. */
    private fun simple(ring: List<Vec>): List<Vec> {
        if (ring.size < 8) return ring
        val far = ring.indices.maxBy { (ring[it].x - ring[0].x).let { d -> d * d } + (ring[it].y - ring[0].y).let { d -> d * d } }
        val pts = ring + ring[0]
        val keep = BooleanArray(pts.size); keep[0] = true; keep[far] = true; keep[pts.lastIndex] = true
        val todo = ArrayDeque<IntArray>().apply { add(intArrayOf(0, far)); add(intArrayOf(far, pts.lastIndex)) }
        while (todo.isNotEmpty()) {
            val (a, b) = todo.removeLast(); if (b - a < 2) continue
            val p = pts[a]; val dx = pts[b].x - p.x; val dy = pts[b].y - p.y; val l = hypot(dx, dy)
            var worst = 0.0; var at = -1
            for (i in a + 1 until b) { val q = pts[i]; val o = if (l < 1e-9) hypot(q.x - p.x, q.y - p.y) else abs((q.x - p.x) * dy - (q.y - p.y) * dx) / l; if (o > worst) { worst = o; at = i } }
            if (worst > SLACK) { keep[at] = true; todo.add(intArrayOf(a, at)); todo.add(intArrayOf(at, b)) }
        }
        return (0 until pts.lastIndex).filter { keep[it] }.map { pts[it] }.takeIf { it.size >= 3 } ?: ring
    }

    /** In pixels. Half of one is what the steps themselves are off a slope, and would keep far more points. */
    private const val SLACK = 0.8
    /** Rings round less than this many pixels aren't worth an edge. */
    private const val SPECK = 2.0
    private val DX = intArrayOf(1, 0, -1, 0)
    private val DY = intArrayOf(0, 1, 0, -1)
}
