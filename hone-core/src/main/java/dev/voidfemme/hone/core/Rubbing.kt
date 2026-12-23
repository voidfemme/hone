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

    /** The stretches of [points] within [r] of the eraser as it went straight from ([ax], [ay]) to ([bx], [by]). */
    fun under(points: List<InkPoint>, ax: Float, ay: Float, bx: Float, by: Float, r: Float): List<ClosedRange<Double>> {
        if (points.isEmpty()) return emptyList()
        fun hit(x: Float, y: Float): Boolean {
            val dx = bx - ax; val dy = by - ay; val n = dx * dx + dy * dy
            val t = if (n < 1e-9f) 0f else (((x - ax) * dx + (y - ay) * dy) / n).coerceIn(0f, 1f)
            return hypot(x - ax - dx * t, y - ay - dy * t) <= r
        }
        val out = ArrayList<ClosedRange<Double>>()
        var from = if (hit(points[0].x, points[0].y)) 0.0 else -1.0
        var last = 0.0
        for (i in 1 until points.size) {
            val p = points[i - 1]; val q = points[i]
            val steps = (hypot(q.x - p.x, q.y - p.y) / (0.15f * r)).toInt().coerceIn(1, 400)
            for (k in 1..steps) {
                val f = k.toFloat() / steps
                val at = i - 1 + f.toDouble()
                if (hit(p.x + (q.x - p.x) * f, p.y + (q.y - p.y) * f)) { if (from < 0) from = at; last = at }
                else if (from >= 0) { out.add(from..last); from = -1.0 }
                if (from >= 0) last = at
            }
        }
        if (from >= 0) out.add(from..last)
        return out
    }

    /** What is left of [s] without [gone], as strokes of their own; a crumb shorter than [crumb] goes too. */
    fun left(s: InkStroke, gone: List<ClosedRange<Double>>, crumb: Float = 0.6f * s.width): List<InkStroke> {
        if (gone.isEmpty()) return listOf(s)
        val end = (s.points.size - 1).toDouble()
        val out = ArrayList<InkStroke>()
        fun keep(a: Double, b: Double) {
            if (b - a < 1e-6) return
            val pts = ArrayList<InkPoint>()
            pts.add(at(s.points, a))
            for (i in (kotlin.math.floor(a).toInt() + 1)..(kotlin.math.ceil(b).toInt() - 1)) pts.add(s.points[i])
            pts.add(at(s.points, b))
            var len = 0f
            for (i in 1 until pts.size) len += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
            if (len >= crumb) out.add(InkStroke(pts, s.color, s.width, tags = s.tags + (CUT to "1")))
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
 */
fun Doc.rubbed(gone: Map<Long, List<ClosedRange<Double>>>): Doc {
    if (gone.isEmpty()) return this
    fun cut(l: List<InkStroke>): List<InkStroke> = if (l.none { it.id in gone }) l else l.flatMap { s -> gone[s.id]?.let { Rubbing.left(s, it) } ?: listOf(s) }
    val empty = HashSet<Long>()
    var d = this
    for (item in items) when (item) {
        is DocWord -> if (item.group.strokes.any { it.id in gone }) {
            val fixed = item.repaired?.let { cut(it) }
            var main = if (fixed == null) cut(item.main) else item.main
            var minor = cut(item.minor)
            val shown = if (fixed == null) main + minor else if (item.repairKeepsMarks) fixed + minor else fixed
            if (shown.isEmpty()) { empty.add(item.id); continue }
            // only a dot is left: it is the word's ink now
            if (main.isEmpty()) { main = minor; minor = emptyList() }
            d = d.update(item.id) { item.copy(main = main, minor = minor, repaired = fixed?.takeIf { it.isNotEmpty() }, text = null, firstRead = null) }
        }
        is DocFigure -> if (item.imageFile == null && item.strokes.any { it.id in gone }) {
            val left = cut(item.strokes)
            if (left.isEmpty()) empty.add(item.id) else d = d.update(item.id) { item.copy(strokes = left) }
        }
        is DocTable -> if (item.lines.any { it.id in gone }) {
            val left = cut(item.lines)
            d = d.update(item.id) { (it as DocTable).copy(lines = left) }
            if (left.isEmpty()) empty.add(item.id)
        }
        is DocBox -> Unit
    }
    // a table whose lines are all gone is not a table: what was written in it stays, as writing
    for (t in d.tables) if (t.id in empty && t.contents.isNotEmpty()) { d = d.sinkTable(t.id).unmakeTable(t.id, keepLines = false); empty.remove(t.id) }
    return if (empty.isEmpty()) d else d.remove(empty)
}
