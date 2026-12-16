package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Marks you draw that do something instead of being kept as ink.
 *
 * The return mark ↵ starts a new paragraph: a stroke down, then left, with an arrowhead at
 * the left end. The turn can be a sharp corner or a rounded bend. The arrowhead can be
 * part of the same stroke or a separate little "<". Without the arrowhead it isn't a
 * return (so letters that go down and left, like j, stay letters).
 */
object Gestures {

    /**
     * Whether [strokes] (one to three of them) are a return mark, at letter size [xh] px:
     * by the built-in rules, or like one of the [learned] return marks you drew on the
     * Samples page ([shape] of each).
     */
    fun isReturn(strokes: List<InkStroke>, xh: Double, learned: List<List<Vec>> = emptyList()): Boolean =
        strokes.isNotEmpty() && strokes.size <= 3 && (cornered(strokes, xh) || bent(strokes, xh) || likeLearned(strokes, xh, learned))

    /**
     * A return mark as a shape to compare: every stroke in the order drawn, moved so its
     * box starts at 0 and scaled so the box's longer side is 1, then evened out to
     * [Shape.N] points. Null when there's next to nothing to go on.
     */
    fun shape(strokes: List<InkStroke>): List<Vec>? {
        val pts = strokes.sortedBy { it.points.firstOrNull()?.timeMs ?: 0 }.flatMap { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }
        val b = Box.of(pts) ?: return null
        val size = maxOf(b.width, b.height)
        if (pts.size < 4 || size <= 0) return null
        return resample(pts.map { Vec((it.x - b.minX) / size, (it.y - b.minY) / size) }, Shape.N)
    }

    /** How far apart (DTW, box-size units) a return can be from the nearest one you drew. */
    fun learnedLimit(learned: List<List<Vec>>): Double {
        if (learned.size < 2) return 0.1
        val f = learned.map { Dtw.prepare(it) }
        val nearest = f.indices.map { i -> f.indices.filter { it != i }.minOf { j -> Dtw.distance(f[i], f[j]) } }.sorted()
        return (1.8 * nearest[nearest.size / 2]).coerceIn(0.06, 0.16)
    }

    /**
     * Like a return you drew: close to one of [learned] in shape, and return-sized
     * (at least most of a letter tall and half a letter wide), so a j or a 7 doesn't pass.
     */
    fun likeLearned(strokes: List<InkStroke>, xh: Double, learned: List<List<Vec>>): Boolean {
        if (learned.isEmpty()) return false
        val b = Box.of(strokes.flatMap { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return false
        if (b.height < 0.7 * xh || b.width < 0.5 * xh || b.width > 6 * xh) return false
        val s = Dtw.prepare(shape(strokes) ?: return false)
        val limit = learnedLimit(learned)
        return learned.any { Dtw.distance(s, Dtw.prepare(it)) <= limit }
    }

    /** Down and left as two straight runs, turning at a corner. */
    private fun cornered(strokes: List<InkStroke>, xh: Double): Boolean {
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

    /**
     * Down and left as one curve: the hook is everything up to the stroke's leftmost point
     * (the arrow's tip), and is judged by where it heads at the start and at the end, how
     * far it goes each way, and that it doesn't double back, rather than by a corner.
     */
    private fun bent(strokes: List<InkStroke>, xh: Double): Boolean {
        val paths = strokes.map { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }
        val main = paths.maxBy { length(it) }
        if (main.size < 4) return false
        val p = smoothPath(main, sigma = 0.08 * xh, cornerSpan = 0.12 * xh, cornerRad = Math.PI)
        // the tip: where the pen first gets to its far left (an arrowhead drawn in one go
        // passes the tip twice, and the second pass can be the leftmost by a hair)
        val far = p.minOf { it.x }
        var tip = p.indexOfFirst { it.x <= far + 0.15 * xh }
        while (tip + 1 < p.size && p[tip + 1].x <= p[tip].x) tip++
        if (tip < 3) return false
        val hook = p.subList(0, tip + 1)
        val start = hook.first()
        val end = hook.last()
        val bottom = hook.maxOf { it.y }
        val drop = bottom - start.y
        val left = start.x - end.x
        if (drop < 0.5 * xh || left < 0.6 * xh || left < 0.45 * drop || left > 4 * drop) return false
        // the left part happens at the bottom, not halfway up
        if (bottom - end.y > 0.4 * drop) return false
        // no loops or wandering: about as long as its two legs
        val hookLen = length(hook)
        if (hookLen > 1.35 * (drop + left)) return false
        // it doesn't double back: down never goes up again, left never goes right again
        // (much: a turned mark climbs a little along its left leg, and drifts along its down one)
        var maxY = start.y
        var xAtMaxY = start.x
        var minX = start.x
        var yAtMinX = start.y
        for (v in hook) {
            if (maxY - v.y > 0.3 * xh + 0.36 * maxOf(0.0, xAtMaxY - v.x)) return false
            if (v.x - minX > 0.3 * xh + 0.36 * maxOf(0.0, v.y - yAtMinX)) return false
            if (v.y > maxY) { maxY = v.y; xAtMaxY = v.x }
            if (v.x < minX) { minX = v.x; yAtMinX = v.y }
        }
        // heading down at the start, and left at the end
        val a = at(hook, 0.25 * hookLen)
        val b = at(hook, 0.75 * hookLen)
        if (!near(atan2(a.y - start.y, a.x - start.x), Math.PI / 2, 35.0)) return false
        if (!near(atan2(end.y - b.y, end.x - b.x), Math.PI, 30.0)) return false

        // the arrowhead, as for a cornered one: after the tip in this stroke, or small strokes by it
        val tail = p.subList(tip, p.size)
        val tailLen = length(tail)
        if (tailLen > 2.0 * left) return false
        if (tailLen > 0 && tail.maxOf { it.x } - end.x < 0.12 * xh && tailLen > 0.2 * xh) return false   // barbs go right of the tip
        val others = paths.filter { it !== main }
        val otherOk = others.all { o ->
            val bx = Box.of(o) ?: return@all false
            length(o) <= 1.2 * left && hypot(bx.centerX - end.x, bx.centerY - end.y) <= 0.6 * left + 0.5 * xh
        }
        if (!otherOk) return false
        val head = tailLen + others.sumOf { length(it) }
        return head >= 0.25 * minOf(left, 1.5 * xh)
    }

    /**
     * A short vertical arrow, ↑ (+1) or ↓ (-1), else 0: a shaft up or down, and an
     * arrowhead at one end whose two barbs slant back toward the shaft's middle (so a t's
     * flat crossbar isn't one). The head can be part of the shaft's stroke or its own.
     * Meant for the margin, where nothing else is written.
     */
    fun lineArrow(strokes: List<InkStroke>, xh: Double): Int {
        if (strokes.isEmpty() || strokes.size > 3) return 0
        val paths = strokes.map { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }.filter { it.isNotEmpty() }
        if (paths.isEmpty()) return 0
        val main = paths.maxBy { length(it) }
        if (main.size < 3) return 0
        val runs = runs(simplify(smoothPath(main, sigma = 0.1 * xh, cornerSpan = 0.12 * xh, cornerRad = Math.PI), 0.15 * xh))
        // the shaft: the longest run, near vertical
        val shaft = runs.maxByOrNull { it.length } ?: return 0
        if (shaft.length < 1.0 * xh) return 0
        if (!near(shaft.angle, Math.PI / 2, 25.0) && !near(shaft.angle, -Math.PI / 2, 25.0)) return 0
        val top = if (shaft.from.y < shaft.to.y) shaft.from else shaft.to
        val bottom = if (shaft.from.y < shaft.to.y) shaft.to else shaft.from
        val midY = (top.y + bottom.y) / 2
        // the head: everything that isn't the shaft
        val headPts = ArrayList<Vec>()
        for (r in runs) if (r !== shaft) { headPts.add(r.from); headPts.add(r.to) }
        for (o in paths) if (o !== main) headPts.addAll(o)
        val headLen = runs.filter { it !== shaft }.sumOf { it.length } + paths.filter { it !== main }.sumOf { length(it) }
        if (headLen < 0.3 * minOf(shaft.length, 1.5 * xh) || headLen > 2.5 * maxOf(shaft.length, xh)) return 0
        // which end it's at
        val nearTop = headPts.count { it.y < midY }
        val up = nearTop * 2 > headPts.size
        // the tip from the ink itself (smoothing rounds it off): its furthest point that way
        val allPts = paths.flatten()
        val tip = if (up) allPts.minBy { it.y } else allPts.maxBy { it.y }
        val headed = headPts.filter { hypot(it.x - tip.x, it.y - tip.y) <= 0.6 * shaft.length + 0.4 * xh }
        if (headed.size * 4 < headPts.size * 3) return 0
        // barbs on both sides of the shaft, each slanting back toward the middle
        val left = headed.minBy { it.x }
        val right = headed.maxBy { it.x }
        val reach = 0.15 * xh
        if (left.x > tip.x - reach || right.x < tip.x + reach) return 0
        // barbs about as long one side as the other (a p's bowl, a d's, sit to one side)
        val wl = hypot(left.x - tip.x, left.y - tip.y)
        val wr = hypot(right.x - tip.x, right.y - tip.y)
        if (minOf(wl, wr) < 0.45 * maxOf(wl, wr)) return 0
        // barbs, not a bowl: short next to the shaft
        if (maxOf(hypot(left.x - tip.x, left.y - tip.y), hypot(right.x - tip.x, right.y - tip.y)) > 0.5 * shaft.length) return 0
        // each side's ink as a line (back from the tip, against out from the shaft): a barb
        // starts at the tip and slants back; a crossbar starts well down and runs flat
        fun along(v: Vec) = if (up) v.y - tip.y else tip.y - v.y
        val reachH = shaft.length
        // the head's own ink: the other runs, sampled along their length, and any other strokes
        val headInk = runs.filter { it !== shaft }.flatMap { r -> (0..6).map { k -> Vec(r.from.x + (r.to.x - r.from.x) * k / 6, r.from.y + (r.to.y - r.from.y) * k / 6) } } +
            paths.filter { it !== main }.flatten()
        for (side in listOf(-1, 1)) {
            val pts = headInk.filter { v ->
                val dx = (v.x - tip.x) * side
                dx >= 0.05 * xh && hypot(v.x - tip.x, v.y - tip.y) <= 0.6 * reachH + 0.4 * xh && along(v) < 0.6 * reachH
            }
            if (pts.size < 2) return 0
            val xs = pts.map { (it.x - tip.x) * side }
            val ys = pts.map { along(it) }
            val mx = xs.average()
            val my = ys.average()
            val sxx = xs.sumOf { (it - mx) * (it - mx) }
            if (sxx <= 1e-9) return 0
            val slope = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / sxx
            val start = my - slope * mx
            if (slope < 0.35 || start > 0.12 * reachH + 0.12 * xh) return 0
        }
        return if (up) 1 else -1
    }

    /** The point [d] along [p]. */
    private fun at(p: List<Vec>, d: Double): Vec {
        var acc = 0.0
        for (i in 1 until p.size) {
            val l = hypot(p[i].x - p[i - 1].x, p[i].y - p[i - 1].y)
            if (acc + l >= d && l > 0) { val f = (d - acc) / l; return Vec(p[i - 1].x + (p[i].x - p[i - 1].x) * f, p[i - 1].y + (p[i].y - p[i - 1].y) * f) }
            acc += l
        }
        return p.last()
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
