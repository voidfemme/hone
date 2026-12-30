package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import kotlin.math.hypot

/**
 * Rubbing out just the ink under the eraser. A stretch of a stroke is kept as a range of its
 * points, counted from 0 with fractions between them, so what was rubbed on the ink as shown
 * (tidied, scaled, moved) is the same stretch of the ink as written: showing it moves points
 * and never adds or drops any.
 */
object Rubbing {
    /** On ink some of which was rubbed out: it isn't the whole of its letters, so it teaches none. */
    const val CUT = "cut"

    /** A line's points as plain numbers: the eraser asks for them again at every sample of the pen, and points moved into place are made anew each time they are asked for. */
    class Line(points: List<InkPoint>) {
        val size = points.size
        val x = FloatArray(size); val y = FloatArray(size)
        init { for (i in 0 until size) { val p = points[i]; x[i] = p.x; y[i] = p.y } }
    }

    fun under(points: List<InkPoint>, ax: Float, ay: Float, bx: Float, by: Float, r: Float) = under(Line(points), ax, ay, bx, by, r)

    /** The stretches of [l] within [r] of the eraser as it went straight from ([ax], [ay]) to ([bx], [by]). */
    fun under(l: Line, ax: Float, ay: Float, bx: Float, by: Float, r: Float): List<ClosedRange<Double>> {
        if (l.size == 0) return emptyList()
        val dx = bx - ax; val dy = by - ay; val n = dx * dx + dy * dy
        fun hit(x: Float, y: Float): Boolean {
            val t = if (n < 1e-9f) 0f else (((x - ax) * dx + (y - ay) * dy) / n).coerceIn(0f, 1f)
            val u = x - ax - dx * t; val v = y - ay - dy * t
            return u * u + v * v <= r * r
        }
        // a piece wholly to one side of all this can't be under it
        val x0 = minOf(ax, bx) - r; val x1 = maxOf(ax, bx) + r; val y0 = minOf(ay, by) - r; val y1 = maxOf(ay, by) + r
        val out = ArrayList<ClosedRange<Double>>()
        var from = if (hit(l.x[0], l.y[0])) 0.0 else -1.0
        var last = 0.0
        for (i in 1 until l.size) {
            val px = l.x[i - 1]; val py = l.y[i - 1]; val qx = l.x[i]; val qy = l.y[i]
            if (px < x0 && qx < x0 || px > x1 && qx > x1 || py < y0 && qy < y0 || py > y1 && qy > y1) {
                if (from >= 0) { out.add(from..last); from = -1.0 }
                continue
            }
            val steps = (hypot(qx - px, qy - py) / (0.15f * r)).toInt().coerceIn(1, 400)
            for (k in 1..steps) {
                val f = k.toFloat() / steps
                val at = i - 1 + f.toDouble()
                if (hit(px + (qx - px) * f, py + (qy - py) * f)) { if (from < 0) from = at; last = at }
                else if (from >= 0) { out.add(from..last); from = -1.0 }
            }
        }
        if (from >= 0) out.add(from..last)
        return out
    }

    /**
     * [gone] in order, with none overlapping, and with the crumbs between them (shorter than [crumb]) gone too:
     * just what [left] leaves out. Rubbing over the same spot again adds nothing to it.
     */
    fun joined(s: InkStroke, gone: List<ClosedRange<Double>>, crumb: Float = 0.6f * s.width): List<ClosedRange<Double>> {
        if (gone.isEmpty()) return gone
        val end = (s.points.size - 1).toDouble()
        val out = ArrayList<ClosedRange<Double>>()
        var a = -1.0; var b = 0.0   // the stretch being put together; before the first, the start of the line
        for (g in gone.sortedBy { it.start }) {
            val start = g.start.coerceIn(0.0, end); val stop = g.endInclusive.coerceIn(0.0, end)
            if (start <= b || isCrumb(s.points, b, start, crumb)) { if (a < 0) a = 0.0; b = maxOf(b, stop) }
            else { if (a >= 0) out.add(a..b); a = start; b = stop }
        }
        out.add(a..if (isCrumb(s.points, b, end, crumb)) end else b)
        return out
    }

    /** Whether the stretch from [a] to [b] is shorter than [crumb]. */
    private fun isCrumb(p: List<InkPoint>, a: Double, b: Double, crumb: Float): Boolean {
        if (b - a < 1e-6) return true
        var len = 0f; var from = at(p, a); var i = kotlin.math.floor(a).toInt() + 1
        while (len < crumb) {
            val to = if (i < b) p[i] else at(p, b)
            len += hypot(to.x - from.x, to.y - from.y)
            if (i >= b) break
            from = to; i++
        }
        return len < crumb
    }

    /** What of [a] is not in [b]; both as [joined] gives them. */
    fun without(a: List<ClosedRange<Double>>, b: List<ClosedRange<Double>>): List<ClosedRange<Double>> {
        if (b.isEmpty()) return a
        val out = ArrayList<ClosedRange<Double>>()
        for (r in a) {
            var from = r.start
            for (g in b) {
                if (g.endInclusive <= from) continue
                if (g.start >= r.endInclusive) break
                if (g.start > from) out.add(from..g.start)
                from = g.endInclusive
            }
            if (from < r.endInclusive || r.start == r.endInclusive && b.none { r.start in it }) out.add(from..r.endInclusive)
        }
        return out
    }

    /** What [gone] (as [joined] gives it) leaves of a line of [size] points, as stretches of it. */
    fun kept(size: Int, gone: List<ClosedRange<Double>>): List<ClosedRange<Double>> = without(listOf(0.0..(size - 1).toDouble()), gone)

    /** The points of [p] [from] one place [to] another, with one made at either end where it falls between two. */
    fun stretch(p: List<InkPoint>, from: Double, to: Double): List<InkPoint> {
        // a letter that goes whole is said to be gone to further than it has points
        val end = (p.size - 1).toDouble(); val a = from.coerceIn(0.0, end); val b = to.coerceIn(0.0, end)
        val pts = ArrayList<InkPoint>()
        pts.add(at(p, a))
        for (i in (kotlin.math.floor(a).toInt() + 1)..(kotlin.math.ceil(b).toInt() - 1)) pts.add(p[i])
        pts.add(at(p, b))
        return pts
    }

    /** What is left of [s] without [gone], as strokes of their own; a crumb shorter than [crumb] goes too. */
    fun left(s: InkStroke, gone: List<ClosedRange<Double>>, crumb: Float = 0.6f * s.width): List<InkStroke> {
        if (gone.isEmpty()) return listOf(s)
        val end = (s.points.size - 1).toDouble()
        val out = ArrayList<InkStroke>()
        fun keep(a: Double, b: Double) {
            if (!isCrumb(s.points, a, b, crumb)) out.add(InkStroke(stretch(s.points, a, b), s.color, s.width, tags = s.tags + (CUT to "1")))
        }
        var a = 0.0
        for (g in gone.sortedBy { it.start }) { if (g.start > a) keep(a, g.start); a = maxOf(a, g.endInclusive) }
        keep(a, end)
        return out
    }

    private fun at(p: List<InkPoint>, t: Double): InkPoint {
        val i = t.toInt().coerceIn(0, p.size - 1); val f = (t - i).toFloat()
        if (f <= 0f || i == p.size - 1) return p[i]
        val a = p[i]; val b = p[i + 1]
        fun mix(u: Float, v: Float) = u + (v - u) * f
        return InkPoint(mix(a.x, b.x), mix(a.y, b.y), mix(a.pressure, b.pressure), mix(a.tilt, b.tilt), a.orientation, a.timeMs + ((b.timeMs - a.timeMs) * f).toLong())
    }
}

/**
 * Without the stretches in [gone] (by stroke id). What is left of a word's ink stays in the word,
 * which is read again; a word, drawing or table with nothing left goes. A repaired word is cut as
 * it shows; the ink under the repair is still all there.
 *
 * A drawing lies by its ink's lower left corner. With that corner rubbed out, the rest would slide into its
 * place, so its block moves as far the other way. [xh]: a letter's height on the page now, px; 0: blocks stay.
 * [cut]: what is left of the filled shapes it went over, by their ids; null when that is nothing.
 */
fun Doc.rubbed(gone: Map<Long, List<ClosedRange<Double>>>, xh: Double = 0.0, cut: Map<Long, InkStroke?> = emptyMap()): Doc {
    if (gone.isEmpty() && cut.isEmpty()) return this
    fun cut(l: List<InkStroke>): List<InkStroke> = if (l.none { it.id in gone || it.id in cut }) l else l.flatMap { s -> if (s.id in cut) listOfNotNull(cut[s.id]) else gone[s.id]?.let { Rubbing.left(s, it) } ?: listOf(s) }
    val empty = HashSet<Long>()
    val now = HashMap<Long, DocItem>()
    for (item in items) when (item) {
        is DocWord -> if (item.group.strokes.any { it.id in gone }) {
            val fixed = item.repaired?.let { cut(it) }
            var main = if (fixed == null) cut(item.main) else item.main
            var minor = cut(item.minor)
            val shown = if (fixed == null) main + minor else if (item.repairKeepsMarks) fixed + minor else fixed
            if (shown.isEmpty()) { empty.add(item.id); continue }
            // only a dot is left: it is the word's ink now
            if (main.isEmpty()) { main = minor; minor = emptyList() }
            now[item.id] = item.copy(main = main, minor = minor, repaired = fixed?.takeIf { it.isNotEmpty() }, text = null, firstRead = null)
        }
        is DocFigure -> if (item.imageFile == null && item.strokes.any { it.id in gone || it.id in cut }) {
            val left = cut(item.strokes)
            if (left.isEmpty()) empty.add(item.id) else now[item.id] = item.copy(strokes = left, live = item.live.filter { l -> left.any(l::governs) })
        }
        is DocTable -> if (item.lines.any { it.id in gone }) {
            val left = cut(item.lines)
            now[item.id] = item.copy(lines = left)
            if (left.isEmpty()) empty.add(item.id)
        }
        is DocBox -> Unit
    }
    // all at once: a drawing in many pieces would have the whole document made again for each
    var d = updateAll(now)
    if (xh > 0) d = d.copy(boxes = d.boxes.mapIndexed { i, b ->
        val was = boxes[i].items.singleOrNull() as? DocFigure; val fig = b.items.singleOrNull() as? DocFigure
        val from = if (was == null || fig == null || was === fig) null else inkBox(was.strokes)
        val to = if (from == null) null else inkBox(fig!!.strokes)
        if (from == null || to == null) b else b.copy(x = b.x + (to.minX - from.minX) * fig!!.scale / xh, y = b.y + (to.maxY - from.maxY) * fig.scale / xh)
    })
    // a table whose lines are all gone is not a table: what was written in it stays, as writing
    for (t in d.tables) if (t.id in empty && t.contents.isNotEmpty()) { d = d.sinkTable(t.id).unmakeTable(t.id, keepLines = false); empty.remove(t.id) }
    return if (empty.isEmpty()) d else d.remove(empty)
}
