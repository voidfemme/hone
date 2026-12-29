package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The gardener's string: a loop of fixed [length] round some pins and the pen. Held taut, the pen
 * draws an ellipse round two pins, and a smooth oval of ellipse arcs round more.
 *
 * The loop's length is kept (not the sum of the distances to the pins), so it means the same
 * thing for any number of pins, and moving a pin acts as real string would.
 *
 * Every point of the curve is found along a ray from the pins' middle: the loop's length only
 * grows outward along it, so each direction has exactly one point.
 */
class StringLoop private constructor(val pins: List<Vec2>, val length: Double, base: StringLoop?) {
    constructor(pins: List<Vec2>, length: Double) : this(pins, length, null)
    /** The same string where its outline was worked out, and how far this one is from there. */
    val base: StringLoop = base ?: this
    val shift: Vec2 = if (base == null) Vec2.Zero else pins[0] - base.pins[0]
    /** This string round [to], when they are the same pins carried along together; null: they are not. */
    internal fun carried(to: List<Vec2>): StringLoop? {
        val d = to[0] - base.pins[0]
        return StringLoop(to, length, base).takeIf { to.size == pins.size && to.indices.all { i -> to[i].distanceTo(base.pins[i] + d) < 2e-3f } }
    }
    private val cx = pins.sumOf { it.x.toDouble() } / pins.size
    private val cy = pins.sumOf { it.y.toDouble() } / pins.size
    val middle = Vec2(cx.toFloat(), cy.toFloat())

    /** The curve's point in direction [a] (radians) from the pins' middle. */
    fun at(a: Double): Vec2 {
        val ux = cos(a); val uy = sin(a)
        val r = if (pins.size == 2) ellipse(ux, uy) else search(ux, uy)
        return Vec2((cx + ux * r).toFloat(), (cy + uy * r).toFloat())
    }

    /** Two pins: the ellipse with the pins at its foci, exactly. */
    private fun ellipse(ux: Double, uy: Double): Double {
        val dx = (pins[1].x - pins[0].x).toDouble(); val dy = (pins[1].y - pins[0].y).toDouble()
        val d = hypot(dx, dy)
        val (a, b) = halfAxes(d, length) ?: return d / 2
        if (d < 1e-6) return a
        val x = (ux * dx + uy * dy) / d; val y = (uy * dx - ux * dy) / d
        return 1.0 / sqrt((x / a) * (x / a) + (y / b) * (y / b))
    }

    private fun search(ux: Double, uy: Double): Double {
        var lo = 0.0; var hi = length
        repeat(40) {
            val m = (lo + hi) / 2
            if (around(pins, cx + ux * m, cy + uy * m) < length) lo = m else hi = m
        }
        return (lo + hi) / 2
    }

    /** The point the pen at [pen] is held to. */
    fun hold(pen: Vec2): Vec2 = at(angleOf(pen))

    fun angleOf(p: Vec2): Double = kotlin.math.atan2(p.y - cy, p.x - cx)

    /**
     * The points from [a0] to [a1] (radians, either way round), [a0]'s left out, no two more than
     * [gap] apart: a flat ellipse needs far more of them at its ends than along its sides.
     */
    fun arc(a0: Double, a1: Double, gap: Float = PivotChain.ARC_STEP, out: MutableList<Vec2> = ArrayList()): MutableList<Vec2> {
        val parts = max(1, kotlin.math.ceil(abs(a1 - a0) / (Math.PI / 8)).toInt())
        var a = a0; var p = at(a0)
        for (k in 1..parts) {
            val b = a0 + (a1 - a0) * k / parts
            val q = at(b)
            fill(a, p, b, q, gap, 14, out)
            a = b; p = q
        }
        return out
    }

    private fun fill(a: Double, p: Vec2, b: Double, q: Vec2, gap: Float, depth: Int, out: MutableList<Vec2>) {
        if (depth == 0 || p.distanceTo(q) <= gap) { out += q; return }
        val m = (a + b) / 2; val r = at(m)
        fill(a, p, m, r, gap, depth - 1, out)
        fill(m, r, b, q, gap, depth - 1, out)
    }

    /** The whole curve, closed (its first point again at the end). */
    val outline: List<Vec2> by lazy { if (this.base !== this) this.base.outline.map { it + shift } else arc(0.0, 2 * Math.PI, 4f, arrayListOf(at(0.0))) }

    fun distance(p: Vec2): Float = outline.zipWithNext().minOf { (a, b) -> distanceToSegment(p, a, b) }

    /** Whether the string is long enough to leave room to draw round the pins. */
    val taut: Boolean get() = fits(pins, length)

    companion object {
        /** The least half width of an ellipse, dp: a first touch closer to the line between the pins doesn't set the string. */
        const val MIN_HALF = 8.0
        /** With three pins or more: how much longer than the way round the pins alone the loop must be, dp. */
        const val MIN_SLACK = 4.0

        /** Half the long and short axes for pins [d] apart in a loop [length] long, or null when it doesn't reach. */
        fun halfAxes(d: Double, length: Double): Pair<Double, Double>? {
            val s = length - d
            return if (s <= d) null else s / 2 to sqrt(s * s - d * d) / 2
        }

        fun fits(pins: List<Vec2>, length: Double): Boolean =
            if (pins.size == 2) halfAxes(pins[0].distanceTo(pins[1]).toDouble(), length).let { it != null && it.second >= MIN_HALF }
            else length - around(pins) >= MIN_SLACK

        /** The string a first touch at [pen] sets round [pins], or null when it is too close to the line between them (or inside them). */
        fun through(pins: List<Vec2>, pen: Vec2): StringLoop? =
            if (pins.size < 2) null
            else StringLoop(pins, around(pins, pen.x.toDouble(), pen.y.toDouble())).takeIf { it.taut }

        /** The way round [pins] and the point ([x], [y]): what a taut loop round them all measures. */
        fun around(pins: List<Vec2>, x: Double, y: Double): Double = perimeter(pins + null, x, y)
        fun around(pins: List<Vec2>): Double = perimeter(pins, 0.0, 0.0)

        /** The points a taut loop round [pts] touches, in order round them. */
        fun hull(pts: List<Vec2>): List<Vec2> {
            val s = pts.distinct().sortedWith(compareBy({ it.x }, { it.y }))
            if (s.size < 3) return s
            fun half(of: List<Vec2>): List<Vec2> {
                val h = ArrayList<Vec2>()
                for (p in of) {
                    while (h.size >= 2 && cross(h[h.size - 2], h[h.size - 1], p) <= 0) h.removeAt(h.size - 1)
                    h += p
                }
                return h.dropLast(1)
            }
            return half(s) + half(s.reversed())
        }

        private fun cross(o: Vec2, a: Vec2, b: Vec2): Double =
            (a.x - o.x).toDouble() * (b.y - o.y) - (a.y - o.y).toDouble() * (b.x - o.x)

        /** Two pins and the pen are always a triangle; more go through the hull. */
        private fun perimeter(pts: List<Vec2?>, x: Double, y: Double): Double {
            if (pts.size == 3 && pts[2] == null) {
                val a = pts[0]!!; val b = pts[1]!!
                return a.distanceTo(b) + hypot(x - a.x, y - a.y) + hypot(x - b.x, y - b.y)
            }
            val h = hull(pts.map { it ?: Vec2(x.toFloat(), y.toFloat()) })
            return h.indices.sumOf { h[it].distanceTo(h[(it + 1) % h.size]).toDouble() }
        }
    }
}
