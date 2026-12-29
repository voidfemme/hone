package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Ink drawn on a drawing becomes part of it: petals' veins go with their flower, on top of what
 * was there, so the two move, turn and grow together. The added strokes are one part of their own
 * ([JoinDrawings.PART]), so Split gives back the drawing as it was and all that was added, in two.
 */
object Detailing {
    /** On strokes added to a drawing afterwards. */
    const val DETAIL = "detail"

    /**
     * A drawing and where it lies: its ink's lower left corner is at ([left], [bottom]) on the
     * page, [k] times as large as it was drawn.
     */
    class Lying(val fig: DocFigure, val left: Double, val bottom: Double, val k: Double) {
        internal val ink: Box? = inkBox(fig.strokes)
        /** Where it is on the page. */
        val box: Box? = ink?.let { Box(left, bottom - it.height * k, left + it.width * k, bottom) }
        /** A point of the page in the drawing's own ink. */
        internal fun own(x: Double, y: Double, i: Box) = Vec(i.minX + (x - left) / k, i.maxY + (y - bottom) / k)
    }

    /** Whether ink can be added to [f]: a drawing by hand, not a picture and not a table being drawn. */
    fun takes(f: DocFigure): Boolean = f.imageFile == null && f.strokes.isNotEmpty() && f.strokes.none { it.tags[Tags.KIND] == Tags.TABLE }

    /**
     * Which of [drawings] (back to front) the new [ink] (page px) is part of, or null when it stands
     * by itself. [xh]: the height of a letter there.
     *
     * It is part of the one it lies in, most of it, with some of that one's own lines not far off;
     * of several, the smallest. Else of the one drawing it touches, unless it is much larger than
     * that. A line from one drawing to another belongs to neither.
     */
    fun target(ink: List<InkStroke>, drawings: List<Lying>, xh: Double): Lying? {
        val all = ink.flatMap { it.points }
        val at = inkBox(ink) ?: return null
        if (all.isEmpty() || xh <= 0) return null
        val step = maxOf(1, all.size / LOOKS)
        val some = all.indices.step(step).map { all[it] } + all.last()
        val straight = ink.all { Tables.lineLike(it, xh) }
        val touch = TOUCH * xh
        var into: Lying? = null; var least = Double.MAX_VALUE
        val touched = ArrayList<Lying>()
        for (d in drawings) {
            val own = d.ink ?: continue; val box = d.box ?: continue
            if (d.k <= 0 || !takes(d.fig)) continue
            if (at.minX > box.maxX + touch || at.maxX < box.minX - touch || at.minY > box.maxY + touch || at.maxY < box.minY - touch) continue
            // lines on lines may be a table on its way
            if (straight && d.fig.strokes.all { Tables.lineLike(it, xh / d.k) }) continue
            val pts = some.map { d.own(it.x.toDouble(), it.y.toDouble(), own) }
            val near = pts.map { p -> nearest(p, d.fig.strokes, FAR * xh / d.k) * d.k }
            val closest = near.min()
            if (closest > FAR * xh) continue
            val hull = hull(d.fig.strokes)
            val inside = pts.indices.count { near[it] <= touch || inside(pts[it], hull) }
            if (inside >= MOSTLY * pts.size) {
                val size = area(hull) * d.k * d.k
                if (size <= least) { least = size; into = d }
            }
            if (closest <= touch) touched += d
        }
        into?.let { return it }
        val one = touched.singleOrNull() ?: return null
        val b = one.box!!
        return one.takeIf { maxOf(at.width, at.height) <= maxOf(GROWS * maxOf(b.width, b.height), SMALL * xh) }
    }

    /** [d]'s drawing with [ink] (page px) added on top, exactly where it was drawn. It keeps its id, size, wrap and link. */
    fun added(d: Lying, ink: List<InkStroke>): DocFigure {
        val own = d.ink ?: return d.fig
        val base = if (detailed(d.fig)) d.fig.strokes else d.fig.strokes.map { s ->
            s.withPoints(s.points, s.tags + (JoinDrawings.PART to (s.tags[JoinDrawings.PART]?.let { "0.$it" } ?: "0")))
        }
        return d.fig.copy(live = if (detailed(d.fig)) d.fig.live else d.fig.live.map { if (it.part == null) it else it.inside("0") }, strokes = base + ink.map { s ->
            InkStroke(s.points.map { p -> d.own(p.x.toDouble(), p.y.toDouble(), own).let { v -> p.copy(x = v.x.toFloat(), y = v.y.toFloat()) } },
                s.color, (s.width / d.k).toFloat(), s.id, s.tags + mapOf(JoinDrawings.PART to "1", DETAIL to "1"))
        })
    }

    /** Whether [f] is already a drawing and what was added to it. */
    private fun detailed(f: DocFigure) = f.strokes.all { s ->
        val part = s.tags[JoinDrawings.PART] ?: return@all false
        part.substringBefore('.') == "0" || part == "1" && s.tags[DETAIL] == "1"
    }

    /** Whether lines that cross in [f] are shading: it was detailed, and what it was drawn on isn't only straight lines. */
    fun shaded(f: DocFigure, xh: Double): Boolean =
        f.strokes.any { it.tags[DETAIL] == "1" } && f.strokes.any { it.tags[DETAIL] != "1" && !Tables.lineLike(it, xh) }

    /** How far [p] is from the lines of [strokes]; anything past [most] is only "past it". */
    fun nearest(p: Vec, strokes: List<InkStroke>, most: Double = Double.MAX_VALUE): Double {
        var best = Double.MAX_VALUE
        for (s in strokes) {
            val e = s.extent; val limit = minOf(best, most)
            if (e[0] - p.x > limit || p.x - e[2] > limit || e[1] - p.y > limit || p.y - e[3] > limit) continue
            var ax = 0.0; var ay = 0.0; var first = true
            for (q in s.points) {
                val bx = q.x.toDouble(); val by = q.y.toDouble()
                if (first) { best = minOf(best, hypot(p.x - bx, p.y - by)); first = false }
                else {
                    val dx = bx - ax; val dy = by - ay; val l = dx * dx + dy * dy
                    val t = if (l < 1e-12) 0.0 else (((p.x - ax) * dx + (p.y - ay) * dy) / l).coerceIn(0.0, 1.0)
                    best = minOf(best, hypot(p.x - ax - t * dx, p.y - ay - t * dy))
                }
                ax = bx; ay = by
            }
        }
        return best
    }

    /** The outline a string round [strokes] would make. */
    private fun hull(strokes: List<InkStroke>): List<Vec> {
        val pts = strokes.flatMap { it.points }.map { Vec(it.x.toDouble(), it.y.toDouble()) }.distinct().sortedWith(compareBy({ it.x }, { it.y }))
        if (pts.size < 3) return pts
        fun half(ps: List<Vec>): List<Vec> {
            val h = ArrayList<Vec>()
            for (p in ps) { while (h.size >= 2 && cross(h[h.size - 2], h.last(), p) <= 0) h.removeAt(h.lastIndex); h += p }
            return h.dropLast(1)
        }
        return half(pts) + half(pts.reversed())
    }
    private fun cross(a: Vec, b: Vec, c: Vec) = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
    private fun inside(p: Vec, hull: List<Vec>) = hull.size >= 3 && hull.indices.all { cross(hull[it], hull[(it + 1) % hull.size], p) >= 0 }
    private fun area(hull: List<Vec>) = abs(hull.indices.sumOf { i -> val a = hull[i]; val b = hull[(i + 1) % hull.size]; a.x * b.y - b.x * a.y }) / 2

    /** At most about this many points of the new ink are looked at. */
    private const val LOOKS = 64
    /** Nearer than this to a line, in letter heights, is touching it. */
    private const val TOUCH = 0.4
    /** Further than this from every line of a drawing, in letter heights, is beside it even when inside: a frame round a page doesn't take in the page. */
    private const val FAR = 8.0
    private const val MOSTLY = 0.6
    /** Ink that only touches a drawing is part of it up to this many times its size, or up to [SMALL] letter heights. */
    private const val GROWS = 2.0
    private const val SMALL = 12.0
}
