package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.StringLoop
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.Way
import dev.voidfemme.hone.core.apparatus.angleDelta
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A path an instrument holds the pen to, as what it is (a circle has a middle and a radius) and
 * not as a trail of points: so it can be measured, kept and drawn later, and stays exact. In any
 * one unit; y runs down.
 */
sealed class Locus {
    /** Along the line, no two further apart than [gap], and nowhere further than [stray] from it. A closed one ends where it began. */
    abstract fun points(gap: Float = 3f, stray: Double = 0.05): List<Vec2>
    /** Moved by [by], then everything [k] times as large. */
    abstract fun placed(by: Vec2, k: Float): Locus
    /** The place it is kept by, on whichever sheet that is. */
    abstract val anchor: Vec2
    abstract val closed: Boolean

    /** The points everything but the circle and the line is measured by. */
    protected val traced: List<Vec2> by lazy { points() }
    open val length: Double get() = traced.zipWithNext().sumOf { (a, b) -> a.distanceTo(b).toDouble() }
    /** How far [p] is from it. */
    open fun distance(p: Vec2): Float = traced.zipWithNext().minOf { (a, b) -> toSegment(p, a, b) }

    data class Circle(val c: Vec2, val r: Float) : Locus() {
        override fun points(gap: Float, stray: Double): List<Vec2> {
            val step = min(gap / max(r, 1e-3f).toDouble(), sqrt(8 * stray / max(r, 1e-3f)))
            val n = ceil(2 * PI / step).toInt().coerceIn(24, MOST)
            return (0..n).map { k -> (2 * PI * (k % n) / n).let { Vec2(c.x + r * cos(it).toFloat(), c.y + r * sin(it).toFloat()) } }
        }
        override fun placed(by: Vec2, k: Float) = Circle((c + by) * k, r * k)
        override val anchor get() = c
        override val closed get() = true
        override val length get() = 2 * PI * r
        override fun distance(p: Vec2) = abs(p.distanceTo(c) - r)
    }

    data class Line(val a: Vec2, val b: Vec2) : Locus() {
        override fun points(gap: Float, stray: Double): List<Vec2> {
            val n = ceil(a.distanceTo(b) / gap).toInt().coerceIn(1, MOST)
            return (0..n).map { a.lerp(b, it / n.toFloat()) }
        }
        override fun placed(by: Vec2, k: Float) = Line((a + by) * k, (b + by) * k)
        override val anchor get() = a
        override val closed get() = false
        override val length get() = a.distanceTo(b).toDouble()
        override fun distance(p: Vec2) = toSegment(p, a, b)
        /** How far it leans from level, degrees: above 0 it rises to the right, 90 is upright. */
        val slope: Double get() {
            var d = Math.toDegrees(atan2(-(b.y - a.y).toDouble(), (b.x - a.x).toDouble()))
            if (d <= -90) d += 180.0
            if (d > 90) d -= 180.0
            return d
        }
    }

    /** One arrow of a chain: how long, which way it points at the start, and its turns for each turn of the first. */
    data class Arm(val reach: Float, val angle: Float, val turn: Double)

    /** Arrows end to end, each turning at its own speed: what the last tip draws in [turns] turns of the first. [closed]: it is then back where it began. */
    data class Chain(val c: Vec2, val arms: List<Arm>, val turns: Int, override val closed: Boolean) : Locus() {
        fun at(t: Double): Vec2 {
            var x = c.x.toDouble(); var y = c.y.toDouble()
            for (a in arms) { val g = a.angle + a.turn * t; x += a.reach * cos(g); y += a.reach * sin(g) }
            return Vec2(x.toFloat(), y.toFloat())
        }
        /** Two arrows of one length turning against each other at one speed go nowhere but to and fro: the ends of that straight line, or null. */
        val ends: Pair<Vec2, Vec2>? get() {
            val (a, b) = arms.takeIf { it.size == 2 } ?: return null
            if (abs(a.reach - b.reach) > FLAT || abs(a.turn + b.turn) > 1e-9) return null
            // half way between the two arrows
            val u = Vec2.fromAngle(a.angle + angleDelta(a.angle, b.angle) / 2) * (a.reach + b.reach)
            return (c - u) to (c + u)
        }
        /** As a rail: a flat one is one line there, not one there and one back on top of it. */
        fun way(): Way = Way(ends?.toList() ?: points(Way.GAP))
        override fun points(gap: Float, stray: Double): List<Vec2> {
            // no faster than every arm turning the same way, and no more bent than all of them bending together
            val fast = arms.sumOf { it.reach * abs(it.turn) }.coerceAtLeast(1e-6); val bend = arms.sumOf { it.reach * it.turn * it.turn }.coerceAtLeast(1e-6)
            val all = 2 * PI * turns
            val n = ceil(all / min(gap / fast, sqrt(8 * stray / bend))).toInt().coerceIn(48, MOST)
            return (0..n).map { at(if (closed && it == n) 0.0 else all * it / n) }
        }
        override fun placed(by: Vec2, k: Float) = Chain((c + by) * k, arms.map { it.copy(reach = it.reach * k) }, turns, closed)
        override val anchor get() = c
        private companion object { /** So nearly one length that nobody could see it is not, dp. */ const val FLAT = 0.15f }
    }

    /** A loop of string this [long] round [pins] and the pen. */
    data class Loop(val pins: List<Vec2>, val long: Double) : Locus() {
        private val string by lazy { StringLoop(pins, long) }
        override fun points(gap: Float, stray: Double): List<Vec2> = string.at(0.0).let { first -> string.arc(0.0, 2 * PI, gap, arrayListOf(first)).also { it[it.lastIndex] = first } }
        override fun placed(by: Vec2, k: Float) = Loop(pins.map { (it + by) * k }, long * k)
        override val anchor get() = pins[0]
        override val closed get() = true
        /** Half the long way and half the short way across, when there are two pins: then it is an ellipse. */
        val halves: Pair<Double, Double>? get() = if (pins.size == 2) StringLoop.halfAxes(pins[0].distanceTo(pins[1]).toDouble(), long) else null
    }

    /** Whether [o] lies all along this, near enough to be the same line (a kept line and the part it was kept from). */
    private fun along(o: Locus): Boolean = o.traced.let { p -> (0..24).all { distance(p[it * (p.size - 1) / 24]) < SAME } }

    /** Where this and [o] cross or touch, each place once. Lines that lie along each other don't meet anywhere in particular. */
    fun meets(o: Locus): List<Vec2> {
        if (along(o) && o.along(this)) return emptyList()
        val found = when {
            this is Circle && o is Circle -> circles(this, o)
            this is Line && o is Line -> listOfNotNull(cross(a, b, o.a, o.b))
            this is Circle && o is Line -> lineCircle(o, this)
            this is Line && o is Circle -> lineCircle(this, o)
            else -> traces(points(), o.points())
        }
        val out = ArrayList<Vec2>()
        for (p in found) if (out.none { it.distanceTo(p) < SAME }) out += p
        return out
    }

    /** The two directions pieces of dash run in are its own: [on] drawn, [off] left out, as x, y, x, y for each piece. */
    fun dashes(on: Float, off: Float): FloatArray {
        val out = ArrayList<Float>()
        var ink = true; var left = on
        val pts = points(min(on, off))
        for (i in 1 until pts.size) {
            var a = pts[i - 1]; val b = pts[i]
            var d = a.distanceTo(b)
            while (d > 0f) {
                val s = min(d, left); val m = if (s >= d) b else a.lerp(b, s / d)
                if (ink) { out += a.x; out += a.y; out += m.x; out += m.y }
                left -= s; d = if (s >= d) 0f else d - s; a = m
                if (left <= 1e-4f) { ink = !ink; left = if (ink) on else off }
            }
        }
        return out.toFloatArray()
    }

    companion object {
        /** The most points one is ever drawn with. */
        const val MOST = 20_000
        /** Two crossings nearer than this are one. */
        private const val SAME = 0.6f
        /** Circles this near to just touching do. */
        private const val TOUCH = 0.05

        private fun toSegment(p: Vec2, a: Vec2, b: Vec2): Float {
            val v = b - a; val l = v.dot(v)
            return if (l < 1e-9f) p.distanceTo(a) else p.distanceTo(a + v * ((p - a).dot(v) / l).coerceIn(0f, 1f))
        }

        private fun circles(p: Circle, q: Circle): List<Vec2> {
            val dx = (q.c.x - p.c.x).toDouble(); val dy = (q.c.y - p.c.y).toDouble(); val d = hypot(dx, dy)
            if (d < 1e-6) return emptyList()
            val out = p.r.toDouble() + q.r; val within = abs(p.r.toDouble() - q.r)
            if (d > out + TOUCH || d < within - TOUCH) return emptyList()
            val a = (d * d + p.r.toDouble() * p.r - q.r.toDouble() * q.r) / (2 * d)
            val touch = abs(d - out) <= TOUCH || abs(d - within) <= TOUCH
            val h = if (touch) 0.0 else sqrt(max(0.0, p.r.toDouble() * p.r - a * a))
            fun at(s: Double) = Vec2((p.c.x + (a * dx - s * h * dy) / d).toFloat(), (p.c.y + (a * dy + s * h * dx) / d).toFloat())
            return if (h == 0.0) listOf(at(0.0)) else listOf(at(1.0), at(-1.0))
        }

        private fun lineCircle(l: Line, q: Circle): List<Vec2> {
            val n = l.length; if (n < 1e-6) return emptyList()
            val ux = (l.b.x - l.a.x) / n; val uy = (l.b.y - l.a.y) / n
            val along = (q.c.x - l.a.x) * ux + (q.c.y - l.a.y) * uy
            val off = abs((q.c.x - l.a.x) * uy - (q.c.y - l.a.y) * ux)
            if (off > q.r + TOUCH) return emptyList()
            val h = if (abs(off - q.r) <= TOUCH) 0.0 else sqrt(max(0.0, q.r.toDouble() * q.r - off * off))
            return listOf(along - h, along + h).filter { it >= -TOUCH && it <= n + TOUCH }.map { Vec2((l.a.x + ux * it).toFloat(), (l.a.y + uy * it).toFloat()) }
        }

        private fun cross(a: Vec2, b: Vec2, c: Vec2, d: Vec2): Vec2? {
            val rx = (b.x - a.x).toDouble(); val ry = (b.y - a.y).toDouble(); val sx = (d.x - c.x).toDouble(); val sy = (d.y - c.y).toDouble()
            val den = rx * sy - ry * sx
            if (abs(den) < 1e-9) return null
            val t = ((c.x - a.x) * sy - (c.y - a.y) * sx) / den; val u = ((c.x - a.x) * ry - (c.y - a.y) * rx) / den
            return if (t < 0 || t > 1 || u < 0 || u > 1) null else Vec2((a.x + rx * t).toFloat(), (a.y + ry * t).toFloat())
        }

        private class Run(val from: Int, val to: Int, val l: Float, val t: Float, val r: Float, val b: Float)
        /** Stretches of a line with the box round each, so far-apart stretches are passed over at once. */
        private fun runs(p: List<Vec2>): List<Run> = (0 until p.size - 1 step 16).map { i ->
            val to = min(i + 16, p.size - 1); val s = p.subList(i, to + 1)
            Run(i, to, s.minOf { it.x }, s.minOf { it.y }, s.maxOf { it.x }, s.maxOf { it.y })
        }
        private fun traces(p: List<Vec2>, q: List<Vec2>): List<Vec2> {
            val out = ArrayList<Vec2>(); val qs = runs(q)
            for (a in runs(p)) for (b in qs) {
                if (a.r < b.l || b.r < a.l || a.b < b.t || b.b < a.t) continue
                for (i in a.from until a.to) for (j in b.from until b.to) cross(p[i], p[i + 1], q[j], q[j + 1])?.let { out += it }
            }
            return out
        }
    }
}

/** A line of construction kept with a page: where it is in letter heights, from the corner writing starts at, or from its sheet's own corner. */
data class KeptLine(val id: Long, val page: Int, val locus: Locus)

/** Kept lines as text, one to a line: what it is, its id and sheet, then its numbers. */
object KeptLines {
    fun encode(ls: List<KeptLine>): String = ls.joinToString("\n") { k ->
        val (kind, n) = when (val l = k.locus) {
            is Locus.Circle -> "circle" to listOf(l.c.x, l.c.y, l.r)
            is Locus.Line -> "line" to listOf(l.a.x, l.a.y, l.b.x, l.b.y)
            is Locus.Chain -> "chain" to listOf<Number>(l.c.x, l.c.y, l.turns, if (l.closed) 1 else 0) + l.arms.flatMap { listOf<Number>(it.reach, it.angle, it.turn) }
            is Locus.Loop -> "loop" to listOf<Number>(l.long) + l.pins.flatMap { listOf(it.x, it.y) }
        }
        (listOf(kind, k.id, k.page) + n).joinToString(" ")
    }

    /** What [text] holds; a line that can't be read is passed over. */
    fun decode(text: String?): List<KeptLine> = text.orEmpty().lines().mapNotNull { s ->
        runCatching {
            val w = s.trim().split(' '); val n = w.drop(3).map { it.toDouble().also { v -> require(v.isFinite()) } }
            fun at(i: Int) = Vec2(n[i].toFloat(), n[i + 1].toFloat())
            KeptLine(w[1].toLong(), w[2].toInt(), when (w[0]) {
                "circle" -> Locus.Circle(at(0), n[2].toFloat().also { require(it > 0) })
                "line" -> Locus.Line(at(0), at(2))
                "chain" -> Locus.Chain(at(0), n.drop(4).chunked(3).map { Locus.Arm(it[0].toFloat(), it[1].toFloat(), it[2]) }.also { require(it.isNotEmpty()) }, n[2].toInt().coerceIn(1, 1000), n[3] == 1.0)
                "loop" -> Locus.Loop(n.drop(1).chunked(2).map { Vec2(it[0].toFloat(), it[1].toFloat()) }.also { require(it.size >= 2) }, n[0])
                else -> return@mapNotNull null
            })
        }.getOrNull()
    }
}
