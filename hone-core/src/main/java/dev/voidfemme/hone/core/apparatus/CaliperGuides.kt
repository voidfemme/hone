package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * One selected curve, read for measuring (voidfemme, 12/22): where its centre is and where it is
 * widest, so nobody has to judge that by eye. [xy]: its points, x and y interleaved.
 */
class CurveGuide(private val xy: FloatArray, val centre: Vec2?, val kind: Kind, val longest: Pair<Vec2, Vec2>?) {

    /**
     * [CIRCLE]: a circle or a part of one, so the centre is the circle's, even when it lies off the
     * ink. [CLOSED]: any other closed shape; its centre of area. [STRAIGHT]: its middle.
     * [OPEN]: a curve with no centre worth naming.
     */
    enum class Kind { CIRCLE, CLOSED, STRAIGHT, OPEN }

    /** The first and last points of the curve along [dir]: where a caliper's two legs would touch it. */
    fun touches(dir: Vec2): Pair<Vec2, Vec2> {
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE; var a = 0; var b = 0
        for (i in 0 until xy.size / 2) {
            val s = xy[2 * i] * dir.x + xy[2 * i + 1] * dir.y
            if (s < lo) { lo = s; a = i }
            if (s > hi) { hi = s; b = i }
        }
        return Vec2(xy[2 * a], xy[2 * a + 1]) to Vec2(xy[2 * b], xy[2 * b + 1])
    }

    companion object {
        /** A curve this near a circle (the average miss, against the radius) counts as one: about how round a hand draws. */
        private const val ROUND = 0.07f
        /** Less than a quarter turn has to follow its circle much more closely before its centre is believed. */
        private const val SHORT_ARC = 1.5f
        private const val SHORT_ARC_ROUND = 0.01f
        /** The least turn that says anything about a centre: about 40 degrees. */
        private const val LEAST_ARC = 0.7f
        /** A line that strays less than this from its chord (against its length) is straight. */
        private const val STRAIGHT = 0.025f
        /** Ends this near each other, against the length drawn, close the shape. */
        private const val CLOSED_GAP = 0.12f
        /** More strokes than this selected at once are read as one shape, not one by one. */
        private const val MOST_CURVES = 6

        /**
         * The guides for the selected [lines] (each a polyline). Lines that make one circle
         * between them are one curve; otherwise each has its own guide, up to [MOST_CURVES].
         */
        fun of(lines: List<FloatArray>): List<CurveGuide> {
            val real = lines.filter { it.size >= 4 }
            if (real.isEmpty()) return emptyList()
            if (real.size == 1) return listOf(read(real[0]))
            val all = FloatArray(real.sumOf { it.size })
            var k = 0
            for (l in real) { l.copyInto(all, k); k += l.size }
            circle(real)?.let { return listOf(CurveGuide(all, it, Kind.CIRCLE, null)) }
            if (real.size <= MOST_CURVES) return real.map { read(it) }
            return listOf(CurveGuide(all, null, Kind.OPEN, longest(all)))
        }

        private fun read(l: FloatArray): CurveGuide {
            val n = l.size / 2
            val a = Vec2(l[0], l[1]); val b = Vec2(l[2 * n - 2], l[2 * n - 1])
            var length = 0f
            for (i in 1 until n) length += hypot(l[2 * i] - l[2 * i - 2], l[2 * i + 1] - l[2 * i - 1])
            val chord = a.distanceTo(b)
            if (chord > 0.9f * length) {
                val u = (b - a).normalized()
                var stray = 0f
                for (i in 0 until n) stray = max(stray, abs((l[2 * i] - a.x) * u.y - (l[2 * i + 1] - a.y) * u.x))
                if (stray <= STRAIGHT * chord) return CurveGuide(l, (a + b) * 0.5f, Kind.STRAIGHT, null)
            }
            circle(listOf(l))?.let { return CurveGuide(l, it, Kind.CIRCLE, null) }
            val far = longest(l)
            if (chord <= CLOSED_GAP * length) area(l)?.let { return CurveGuide(l, it, Kind.CLOSED, far) }
            return CurveGuide(l, null, Kind.OPEN, far)
        }

        /**
         * The centre of the circle these lines follow, or null when they don't follow one. Fitted
         * by least squares on the distance to the circle, every stretch of line weighing by its
         * length (a slow pen leaves more points, not more circle).
         */
        private fun circle(lines: List<FloatArray>): Vec2? {
            val n = lines.sumOf { it.size / 2 - 1 }
            val px = DoubleArray(n); val py = DoubleArray(n); val w = DoubleArray(n)
            var k = 0
            for (l in lines) for (i in 1 until l.size / 2) {
                px[k] = (l[2 * i] + l[2 * i - 2]) / 2.0; py[k] = (l[2 * i + 1] + l[2 * i - 1]) / 2.0
                w[k] = hypot((l[2 * i] - l[2 * i - 2]).toDouble(), (l[2 * i + 1] - l[2 * i - 1]).toDouble())
                k++
            }
            val total = w.sum()
            if (n < 5 || total < 1e-6) return null
            val mx = (0 until n).sumOf { px[it] * w[it] } / total
            val my = (0 until n).sumOf { py[it] * w[it] } / total
            // a first answer straight from the equations (Kasa), about the middle of the points
            var suu = 0.0; var svv = 0.0; var suv = 0.0; var suz = 0.0; var svz = 0.0
            for (i in 0 until n) {
                val u = px[i] - mx; val v = py[i] - my; val z = u * u + v * v
                suu += w[i] * u * u; svv += w[i] * v * v; suv += w[i] * u * v; suz += w[i] * u * z; svz += w[i] * v * z
            }
            val det = suu * svv - suv * suv
            if (det <= 1e-6 * (suu + svv) * (suu + svv)) return null       // all on one line
            var cx = mx + (suz * svv - svz * suv) / (2 * det)
            var cy = my + (svz * suu - suz * suv) / (2 * det)
            // then the true distances: Kasa alone pulls a wobbly part of a circle too small
            repeat(20) {
                var r = 0.0; var ax = 0.0; var ay = 0.0
                for (i in 0 until n) {
                    val d = hypot(px[i] - cx, py[i] - cy).coerceAtLeast(1e-9)
                    r += w[i] * d; ax += w[i] * (cx - px[i]) / d; ay += w[i] * (cy - py[i]) / d
                }
                r /= total
                val nx = mx + r * ax / total; val ny = my + r * ay / total
                val moved = hypot(nx - cx, ny - cy)
                cx = nx; cy = ny
                if (moved < 1e-4) return@repeat
            }
            val r = (0 until n).sumOf { w[it] * hypot(px[it] - cx, py[it] - cy) } / total
            if (!r.isFinite() || r < 1e-6) return null
            val miss = sqrt((0 until n).sumOf { w[it] * (hypot(px[it] - cx, py[it] - cy) - r).let { d -> d * d } } / total) / r
            if (miss > ROUND) return null
            // how much of the circle there is: a turn less its biggest hole
            val at = DoubleArray(n) { atan2(py[it] - cy, px[it] - cx) }.also { it.sort() }
            var hole = at[0] + 2 * Math.PI - at[n - 1]
            for (i in 1 until n) hole = max(hole, at[i] - at[i - 1])
            val turn = 2 * Math.PI - hole
            if (turn < LEAST_ARC || (turn < SHORT_ARC && miss > SHORT_ARC_ROUND)) return null
            return Vec2(cx.toFloat(), cy.toFloat())
        }

        /** The centre of the area a closed line goes round, or null when it goes round next to nothing (a figure eight). */
        private fun area(l: FloatArray): Vec2? {
            val n = l.size / 2
            val ox = l[0].toDouble(); val oy = l[1].toDouble()
            var a = 0.0; var x = 0.0; var y = 0.0
            var x0 = l[0]; var x1 = l[0]; var y0 = l[1]; var y1 = l[1]
            for (i in 0 until n) {
                val j = (i + 1) % n
                val ax = l[2 * i] - ox; val ay = l[2 * i + 1] - oy; val bx = l[2 * j] - ox; val by = l[2 * j + 1] - oy
                val c = ax * by - bx * ay
                a += c; x += (ax + bx) * c; y += (ay + by) * c
                x0 = min(x0, l[2 * i]); x1 = max(x1, l[2 * i]); y0 = min(y0, l[2 * i + 1]); y1 = max(y1, l[2 * i + 1])
            }
            if (abs(a) / 2 < 0.1 * (x1 - x0) * (y1 - y0) || a == 0.0) return null
            return Vec2((ox + x / (3 * a)).toFloat(), (oy + y / (3 * a)).toFloat())
        }

        /** The two points farthest apart: the longest way across, at whatever angle it lies. */
        private fun longest(l: FloatArray): Pair<Vec2, Vec2> {
            // the two are always corners of the hull, and each is the farthest point some way round
            val g = CurveGuide(l, null, Kind.OPEN, null)
            var best = g.touches(Vec2(1f, 0f)); var most = -1f
            for (k in 0 until 180) {
                val t = g.touches(Vec2.fromAngle((k * Math.PI / 180).toFloat()))
                val d = t.first.distanceTo(t.second)
                if (d > most) { most = d; best = t }
            }
            return best
        }
    }
}

/**
 * What the calipers can settle on: the page's [lines] and the guides of whatever is selected
 * ([curves]). Both are in the page's own px; a point of theirs, plus ([dx], [dy]), over [scale]
 * is where it is in the workspace (dp).
 */
class CaliperTargets(
    private val lines: LineSnapper, private val curves: List<CurveGuide>,
    private val dx: Float = 0f, private val dy: Float = 0f, private val scale: Float = 1f,
) {
    private fun toPage(p: Vec2) = Vec2(p.x * scale - dx, p.y * scale - dy)
    private fun toWork(p: Vec2) = Vec2((p.x + dx) / scale, (p.y + dy) / scale)

    /** One curve's guides in the workspace, for calipers lying along an axis. */
    class Marks(
        val kind: CurveGuide.Kind, val centre: Vec2?,
        /** Where the legs would touch it: its widest along the axis. */ val along: Pair<Vec2, Vec2>,
        /** The same across the axis. */ val across: Pair<Vec2, Vec2>,
        val longest: Pair<Vec2, Vec2>?,
    )

    fun marks(axis: Vec2): List<Marks> = curves.map { c ->
        fun Pair<Vec2, Vec2>.work() = toWork(first) to toWork(second)
        Marks(c.kind, c.centre?.let { toWork(it) }, c.touches(axis).work(), c.touches(axis.perpendicular()).work(), c.longest?.work())
    }

    /** The selected circle's or closed shape's centre within [r] of [at], if any. */
    fun centreNear(at: Vec2, r: Float): Vec2? = curves
        .filter { it.kind == CurveGuide.Kind.CIRCLE || it.kind == CurveGuide.Kind.CLOSED }
        .mapNotNull { c -> c.centre?.let { toWork(it) } }
        .filter { it.distanceTo(at) <= r }.minByOrNull { it.distanceTo(at) }

    /** The drawn line, line's end or crossing within [r] of [at], if any. */
    fun near(at: Vec2, r: Float): LineSnapper.Snap? {
        val p = toPage(at)
        val s = lines.snap(p.x, p.y, r * scale) ?: return null
        return toWork(Vec2(s.x, s.y)).let { LineSnapper.Snap(it.x, it.y, s.kind) }
    }

    /** Where a drawn line crosses the short way from [a] to [b], the crossing nearest [near]. */
    fun across(a: Vec2, b: Vec2, near: Vec2): Vec2? = lines.across(toPage(a), toPage(b), toPage(near))?.let { toWork(it) }
}

/**
 * What a leg's red tip has settled on. [tip]: where the tip is; [on]: the point it measures to,
 * which for a guide can lie off to the side, straight out along the leg.
 */
data class TipSnap(val tip: Vec2, val on: Vec2, val guide: Boolean)
