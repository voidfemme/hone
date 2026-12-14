package dev.voidfemme.hand

import dev.voidfemme.ink.InkStroke
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Marks you draw that do something instead of being kept as ink.
 *
 * The return mark ↵ starts a new paragraph: a stroke straight down, then straight left,
 * with an arrowhead at the left end. The arrowhead can be part of the same stroke or a
 * separate little "<". Without the arrowhead it isn't a return (so letters that go down
 * and left, like j, stay letters).
 */
object Gestures {

    /** Whether [strokes] (one to three of them) are a return mark, at letter size [xh] px. */
    fun isReturn(strokes: List<InkStroke>, xh: Double): Boolean {
        if (strokes.isEmpty() || strokes.size > 3) return false
        val paths = strokes.map { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }
        val main = paths.maxBy { length(it) }
        if (main.size < 4) return false

        // the stroke as straight runs, dropping wobble smaller than a fifth of a letter
        val runs = runs(simplify(smoothPath(main, sigma = 0.12 * xh, cornerSpan = 0.12 * xh, cornerRad = Math.PI), 0.2 * xh))
        if (runs.size < 2) return false
        // the down stroke: the first long run (a little hook at the start is allowed)
        val di = runs.indexOfFirst { it.length >= 0.6 * xh }
        if (di < 0) return false
        val down = runs[di]
        if (runs.take(di).sumOf { it.length } > 0.3 * down.length) return false
        // the left stroke: the next real run (a shaky corner can leave a tiny blip between)
        val li = (di + 1 until runs.size).firstOrNull { runs[it].length >= 0.5 * xh } ?: return false
        if ((di + 1 until li).sumOf { runs[it].length } > 0.4 * xh) return false
        val left = runs[li]
        if (!near(down.angle, Math.PI / 2, 25.0)) return false   // screen y grows downward
        if (!near(left.angle, Math.PI, 22.0)) return false
        if (left.length < 0.6 * xh || left.length < 0.45 * down.length || left.length > 4 * down.length) return false

        // the arrowhead: whatever this stroke does after the left run, or another small
        // stroke near the left end; short, but there
        val tail = runs.drop(li + 1).sumOf { it.length }
        val end = left.to
        val others = paths.filter { it !== main }
        // an arrowhead in one stroke goes up a barb, back, and down the other: about three barbs
        if (tail > 2.0 * left.length) return false
        val otherOk = others.all { p ->
            val b = Box.of(p) ?: return@all false
            length(p) <= 1.2 * left.length &&
                hypot(b.centerX - end.x, b.centerY - end.y) <= 0.6 * left.length + 0.5 * xh
        }
        if (!otherOk) return false
        val head = tail + others.sumOf { length(it) }
        return head >= 0.25 * minOf(left.length, 1.5 * xh)
    }

    private class Run(val from: Vec, val to: Vec) {
        val length = hypot(to.x - from.x, to.y - from.y)
        val angle = atan2(to.y - from.y, to.x - from.x)
    }

    private fun runs(pts: List<Vec>): List<Run> {
        // merge consecutive pieces that go the same way, so a slightly bent line is one run
        val out = ArrayList<Run>()
        for (i in 1 until pts.size) {
            val r = Run(pts[i - 1], pts[i])
            if (r.length == 0.0) continue
            val last = out.lastOrNull()
            if (last != null && near(last.angle, r.angle, 20.0)) out[out.size - 1] = Run(last.from, r.to) else out.add(r)
        }
        return out
    }

    private fun near(a: Double, b: Double, deg: Double): Boolean {
        var d = abs(a - b) % (2 * Math.PI)
        if (d > Math.PI) d = 2 * Math.PI - d
        return d <= Math.toRadians(deg)
    }

    private fun length(p: List<Vec>) = (1 until p.size).sumOf { hypot(p[it].x - p[it - 1].x, p[it].y - p[it - 1].y) }

    /** Ramer–Douglas–Peucker: the polyline's corners, within [tol] px. */
    private fun simplify(p: List<Vec>, tol: Double): List<Vec> {
        if (p.size < 3) return p
        val keep = BooleanArray(p.size)
        keep[0] = true; keep[p.size - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to p.size - 1)
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            var best = -1
            var far = tol
            val dx = p[b].x - p[a].x
            val dy = p[b].y - p[a].y
            val len = hypot(dx, dy)
            for (i in a + 1 until b) {
                val d = if (len == 0.0) hypot(p[i].x - p[a].x, p[i].y - p[a].y)
                else abs(dy * p[i].x - dx * p[i].y + p[b].x * p[a].y - p[b].y * p[a].x) / len
                if (d > far) { far = d; best = i }
            }
            if (best >= 0) { keep[best] = true; stack.addLast(a to best); stack.addLast(best to b) }
        }
        return p.filterIndexed { i, _ -> keep[i] }
    }
}
