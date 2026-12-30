package dev.voidfemme.hone.core.apparatus.tutorial

import dev.voidfemme.hone.core.apparatus.LineSnapper
import dev.voidfemme.hone.core.apparatus.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The circles and straight lines drawn on the page, for the construction chapters.
 * A construction takes many lines, so its goals read what is on the page now rather than remember
 * what was drawn: a line that is undone or erased is gone here too, and a chapter left half way
 * picks up where its page is.
 *
 * Coordinates are the ones the lines came in; [moved] turns page pixels into workspace units.
 */
class Drawing(val circles: List<Circle>, val lines: List<Line>, val count: Int, /** The places marked with the calipers' red tips, where the host reads them. */ val marks: List<Vec2> = emptyList()) {
    /** With [at] marked on it: each counts as something drawn. */
    fun marked(at: List<Vec2>) = if (at.isEmpty()) this else Drawing(circles, lines, count + at.size, at)


    /** A circle, or as much of one as was drawn: [turn] is how far round the ink goes, 0 to 1. */
    class Circle(val c: Vec2, val r: Float, val turn: Float) {
        val whole get() = turn >= WHOLE
    }

    class Line(val a: Vec2, val b: Vec2) {
        val length get() = a.distanceTo(b)
        /** How far [p] is from the line, run on past its ends. */
        fun off(p: Vec2): Float = offLine(p, a, b)
        /** How far [p] is from the drawn part. */
        fun away(p: Vec2): Float {
            val v = b - a
            val t = ((p - a).dot(v) / v.dot(v)).coerceIn(0f, 1f)
            return p.distanceTo(a + v * t)
        }
    }

    /** The middles of the circles, which a compass and a ruler both aim at. */
    val middles: List<Vec2> get() = circles.filter { it.turn >= 0.5f }.map { it.c }

    /**
     * What the red ring at [at] settles on within [r]: [on] when it is a crossing or an end, else a circle's middle, else [on].
     * Lines aimed at a middle by hand cross each other close by it, not on it: there the middle wins.
     */
    fun settle(at: Vec2, r: Float, on: LineSnapper.Snap?): LineSnapper.Snap? {
        if (on != null && on.kind != LineSnapper.SnapKind.LINE) {
            val m = middles.minByOrNull { it.distanceTo(Vec2(on.x, on.y)) }?.takeIf { it.distanceTo(Vec2(on.x, on.y)) <= BY_MIDDLE * r } ?: return on
            return LineSnapper.Snap(m.x, m.y, LineSnapper.SnapKind.CROSSING)
        }
        val m = middles.minByOrNull { it.distanceTo(at) }?.takeIf { it.distanceTo(at) <= r } ?: return on
        return LineSnapper.Snap(m.x, m.y, LineSnapper.SnapKind.CROSSING)
    }

    fun moved(dx: Float, dy: Float, scale: Float): Drawing {
        fun m(p: Vec2) = Vec2((p.x + dx) * scale, (p.y + dy) * scale)
        return Drawing(circles.map { Circle(m(it.c), it.r * scale, it.turn) }, lines.map { Line(m(it.a), m(it.b)) }, count)
    }

    companion object {
        val NONE = Drawing(emptyList(), emptyList(), 0)

        /** This much of a turn counts as all the way round. */
        private const val WHOLE = 0.93f
        /** Pieces of a circle are told apart from straight lines and scribbles by how well they fit one. */
        private const val ROUND = 0.02f
        private const val STRAIGHT = 0.02f
        private const val LEAST_TURN = 0.06f
        private const val BINS = 72
        /** A crossing this near a circle's middle, as a share of the ring's reach, is that middle. */
        private const val BY_MIDDLE = 0.45f

        fun offLine(p: Vec2, a: Vec2, b: Vec2): Float {
            val u = (b - a).normalized()
            return abs((p - a).x * u.y - (p - a).y * u.x)
        }

        private class Arc(val c: Vec2, val r: Float, val seen: BooleanArray)

        /** Reads [drawn]: each line a polyline, x and y interleaved. Anything else on the page is passed over. */
        fun read(drawn: List<FloatArray>): Drawing {
            val straight = ArrayList<Line>()
            val arcs = ArrayList<Arc>()
            for (l in drawn) {
                val n = l.size / 2
                if (n < 2) continue
                line(l, n)?.let { straight += it; continue }
                val arc = arc(l, n) ?: continue
                // a circle drawn in two goes is one circle
                val same = arcs.firstOrNull { it.c.distanceTo(arc.c) <= 0.03f * it.r && abs(it.r - arc.r) <= 0.03f * it.r }
                if (same != null) for (i in 0 until BINS) same.seen[i] = same.seen[i] || arc.seen[i] else arcs += arc
            }
            return Drawing(arcs.map { Circle(it.c, it.r, it.seen.count { s -> s } / BINS.toFloat()) }, straight, drawn.size)
        }

        private fun line(l: FloatArray, n: Int): Line? {
            val a = Vec2(l[0], l[1]); val b = Vec2(l[2 * n - 2], l[2 * n - 1])
            val chord = a.distanceTo(b)
            var length = 0f
            for (i in 1 until n) length += hypot(l[2 * i] - l[2 * i - 2], l[2 * i + 1] - l[2 * i - 1])
            if (chord < 1f) return null
            if (chord < 0.8f * length) {
                // gone over twice (there and back along the same track): the stretch it covers
                return doubled(l, n)
            }
            for (i in 0 until n) if (offLine(Vec2(l[2 * i], l[2 * i + 1]), a, b) > STRAIGHT * chord) return null
            return stretch(l, n, a, b)
        }

        private fun doubled(l: FloatArray, n: Int): Line? {
            val a = Vec2(l[0], l[1])
            val b = (0 until n).map { Vec2(l[2 * it], l[2 * it + 1]) }.maxBy { it.distanceTo(a) }
            val d = a.distanceTo(b)
            if (d < 1f) return null
            for (i in 0 until n) if (offLine(Vec2(l[2 * i], l[2 * i + 1]), a, b) > STRAIGHT * d) return null
            return stretch(l, n, a, b)
        }

        /** The part of the line a-b the points cover. */
        private fun stretch(l: FloatArray, n: Int, a: Vec2, b: Vec2): Line {
            val u = (b - a).normalized()
            var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
            for (i in 0 until n) { val t = (Vec2(l[2 * i], l[2 * i + 1]) - a).dot(u); lo = min(lo, t); hi = max(hi, t) }
            return Line(a + u * lo, a + u * hi)
        }

        /** The circle the points follow (least squares, about their middle), or null when they don't follow one. */
        private fun arc(l: FloatArray, n: Int): Arc? {
            if (n < 8) return null
            // evenly spaced along the line, so a slow stretch with many points doesn't count for more
            val at = FloatArray(n)
            for (i in 1 until n) at[i] = at[i - 1] + hypot(l[2 * i] - l[2 * i - 2], l[2 * i + 1] - l[2 * i - 1])
            val m = 96
            val xs = DoubleArray(m); val ys = DoubleArray(m)
            var k = 0
            for (j in 0 until m) {
                val want = at[n - 1] * j / (m - 1)
                while (k < n - 2 && at[k + 1] < want) k++
                val span = at[k + 1] - at[k]
                val t = if (span <= 0f) 0f else ((want - at[k]) / span).coerceIn(0f, 1f)
                xs[j] = (l[2 * k] + (l[2 * k + 2] - l[2 * k]) * t).toDouble()
                ys[j] = (l[2 * k + 1] + (l[2 * k + 3] - l[2 * k + 1]) * t).toDouble()
            }
            val mx = xs.average(); val my = ys.average()
            var suu = 0.0; var svv = 0.0; var suv = 0.0; var suz = 0.0; var svz = 0.0; var sz = 0.0
            for (j in 0 until m) {
                val u = xs[j] - mx; val v = ys[j] - my; val z = u * u + v * v
                suu += u * u; svv += v * v; suv += u * v; suz += u * z; svz += v * z; sz += z
            }
            val det = suu * svv - suv * suv
            if (det < 1e-6 * (suu + svv) * (suu + svv)) return null
            val cu = (suz * svv - svz * suv) / det / 2; val cv = (svz * suu - suz * suv) / det / 2
            val r = sqrt(cu * cu + cv * cv + sz / m)
            if (r < 1.0) return null
            val c = Vec2((mx + cu).toFloat(), (my + cv).toFloat())
            val seen = BooleanArray(BINS)
            var last: Double? = null
            for (j in 0 until m) {
                val dx = xs[j] - c.x; val dy = ys[j] - c.y
                if (abs(hypot(dx, dy) - r) > max(ROUND * r, 0.0)) return null
                val a = kotlin.math.atan2(dy, dx)
                // every bin between this sample and the last
                val from = last ?: a
                var d = a - from
                while (d > PI) d -= 2 * PI
                while (d < -PI) d += 2 * PI
                val steps = (abs(d) / (PI / BINS)).toInt() + 1
                for (s in 0..steps) {
                    val b = ((from + d * s / steps) / (2 * PI) * BINS)
                    seen[Math.floorMod(kotlin.math.floor(b).toInt(), BINS)] = true
                }
                last = a
            }
            if (seen.count { it } < LEAST_TURN * BINS) return null
            return Arc(c, r.toFloat(), seen)
        }
    }
}
