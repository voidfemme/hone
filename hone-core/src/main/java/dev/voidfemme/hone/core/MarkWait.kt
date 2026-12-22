package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.abs
import kotlin.math.max

/**
 * Whether writing that's waiting to join the document looks like it still owes a dot
 * or a cross: an i or j with no dot yet, a t with no bar. Then the app waits a little
 * longer before taking the ink in, so the dot lands with its word and is read with it.
 *
 * What it looks for is a spike: the pen goes up to a point and comes straight back
 * down the same way (a retrace), not round a loop. Loops are told apart by which
 * side the pen comes down on, so this assumes writing that runs left to right. An i's spike reaches about one
 * x-height above the baseline, a t's about one and a half to two. Each spike with no
 * small mark near it (a dot above it, a bar across it) counts as owing one.
 *
 * Without reading the word this can't tell an i from the second half of a u, or a t
 * from the stem of a d, so it errs towards waiting: a wrong guess only costs a short
 * extra pause.
 */
object MarkWait {

    /** A spike found in the ink: where its top is, and its height above the baseline in x-heights. */
    data class Spike(val top: Vec, val height: Double)

    fun owesMark(strokes: List<InkStroke>, xHeight: Double): Boolean = unmarked(strokes, xHeight).isNotEmpty()

    /** The spikes in [strokes] with no dot or cross near them yet. */
    fun unmarked(strokes: List<InkStroke>, xHeight: Double): List<Spike> {
        val usable = strokes.filter { it.points.size >= 2 && !it.isDoodle() }
        if (usable.isEmpty() || xHeight <= 0) return emptyList()
        val (marks, main) = usable.partition { isSmallMark(it, xHeight) }
        if (main.isEmpty()) return emptyList()
        val m = Metrics.estimate(main.map { it.points.vecs() }, xHeight)
        val spikes = main.flatMap { spikes(it.points.vecs(), m, xHeight) }
        if (spikes.isEmpty()) return emptyList()
        val markBoxes = marks.mapNotNull { s -> Box.of(s.points.vecs()) }
        return spikes.filter { sp ->
            markBoxes.none { b ->
                val above = m.baseline.y(b.centerX) - b.centerY   // height of the mark above the baseline
                // a dot drifts with the slant and lands a little off; a bar may reach well to one side
                val near = sp.top.x in (b.minX - 0.6 * xHeight)..(b.maxX + 0.6 * xHeight)
                near && above > 0.4 * xHeight
            }
        }
    }

    /** A dot, a short dash or a level bar: small, or flat and not too long. */
    fun isSmallMark(s: InkStroke, xh: Double): Boolean {
        val b = Box.of(s.points.vecs()) ?: return false
        return max(b.width, b.height) < 0.45 * xh || (b.height < 0.35 * xh && b.width < 3.2 * xh)
    }

    /**
     * Tops along [pts] where the pen comes back down the way it went up. Measured
     * [probe] x-heights below the top: the way up and the way down there are close
     * together, and the path between is hardly longer than straight up and back.
     */
    fun spikes(pts: List<Vec>, m: LineMetrics, xh: Double, probe: Double = 0.35): List<Spike> {
        if (pts.size < 3) return emptyList()
        val out = ArrayList<Spike>()
        val s = cumulative(pts)
        val drop = probe * xh
        for (i in 1 until pts.lastIndex) {
            val p = pts[i]
            // a local top (smallest y), ties going to the first point
            if (!(p.y < pts[i - 1].y && p.y <= pts[i + 1].y)) continue
            val h = (m.baseline.y(p.x) - p.y) / xh
            if (h < 0.6 || h > 2.4) continue
            // walk each way until the path is [drop] below the top
            var a = i
            while (a > 0 && pts[a].y < p.y + drop) a--
            var b = i
            while (b < pts.lastIndex && pts[b].y < p.y + drop) b++
            if (pts[a].y < p.y + drop || pts[b].y < p.y + drop) continue   // doesn't come down far enough on one side
            val ca = cross(pts[a], pts[a + 1], p.y + drop)
            val cb = cross(pts[b - 1], pts[b], p.y + drop)
            val apart = abs(ca.x - cb.x)
            // path length between the two crossings
            val length = (s[b - 1] + cb.dist(pts[b - 1])) - (s[a] + ca.dist(pts[a]))
            // a loop (l, e, a cursive t's loop) comes down on the far side of the way up: in
            // writing that runs left to right, to the left of it. A spike comes back down on
            // the way up, or just right of it.
            val loop = cb.x < ca.x - 0.08 * xh
            if (!loop && apart < 0.25 * xh && length < 1.25 * 2 * drop + 0.15 * xh) out.add(Spike(p, h))
        }
        return out
    }

    private fun cross(a: Vec, b: Vec, y: Double): Vec {
        if (abs(b.y - a.y) < 1e-9) return a
        return lerp(a, b, ((y - a.y) / (b.y - a.y)).coerceIn(0.0, 1.0))
    }
}
