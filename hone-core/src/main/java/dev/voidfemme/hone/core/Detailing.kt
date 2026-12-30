package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import java.util.Collections
import java.util.WeakHashMap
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
     *
     * What is drawn last is on top. So when ink of a drawing further forward would then lie over the
     * new ink, it isn't part of the one behind, but of the front one of those it lies on (or of none).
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
        fun fits(d: Lying) = d.box!!.let { b -> maxOf(at.width, at.height) <= maxOf(GROWS * maxOf(b.width, b.height), SMALL * xh) }
        fun mayBeTable(d: Lying) = straight && d.fig.strokes.all { Tables.lineLike(it, xh / d.k) }
        for (d in drawings) {
            val own = d.ink ?: continue; val box = d.box ?: continue
            if (d.k <= 0 || !takes(d.fig)) continue
            if (at.minX > box.maxX + touch || at.maxX < box.minX - touch || at.minY > box.maxY + touch || at.maxY < box.minY - touch) continue
            // lines on lines may be a table on its way
            if (mayBeTable(d)) continue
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
        val part = into ?: touched.singleOrNull()?.takeIf(::fits) ?: return null
        val front = drawings.subList(drawings.indexOfFirst { it === part } + 1, drawings.size).lastOrNull { liesOn(ink, at, it) } ?: return part
        return front.takeIf { takes(it.fig) && !mayBeTable(it) && fits(it) }
    }

    /** Whether any of [ink] (page px, [at] the box round it) lies on ink of [d], as wide as both are painted. For a picture: in its frame. */
    private fun liesOn(ink: List<InkStroke>, at: Box, d: Lying): Boolean {
        val own = d.ink ?: return false; val box = d.box ?: return false
        if (d.k <= 0) return false
        fun apart(b: Box, room: Double) = at.minX > b.maxX + room || at.maxX < b.minX - room || at.minY > b.maxY + room || at.maxY < b.minY - room
        if (d.fig.imageFile != null) return !apart(box, 0.0)
        val widest = ink.maxOf { it.width }
        if (apart(box, HEAVY * (widest + d.fig.strokes.maxOf { it.width } * d.k))) return false
        for (n in ink) {
            var last: Vec? = null
            for (p in n.points) {
                val q = d.own(p.x.toDouble(), p.y.toDouble(), own)
                // half the way from the last point too, so a crossing between two points counts
                val step = last?.let { hypot(q.x - it.x, q.y - it.y) / 2 } ?: 0.0; last = q
                if (d.fig.strokes.any { s -> (HEAVY * (n.width / d.k + s.width) + step).let { r -> nearest(q, s, r, r) <= r } }) return true
            }
        }
        return false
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
        for (s in strokes) best = minOf(best, nearest(p, s, minOf(best, most)))
        return best
    }

    /** The same for one line, [s]. Nearer than [enough] is near enough to stop looking. Only the runs of it that could be nearest are looked at. */
    private fun nearest(p: Vec, s: InkStroke, most: Double, enough: Double = 0.0): Double {
        fun past(e: FloatArray, i: Int, limit: Double) = e[i] - p.x > limit || p.x - e[i + 2] > limit || e[i + 1] - p.y > limit || p.y - e[i + 3] > limit
        if (s.points.isEmpty() || past(s.extent, 0, most)) return Double.MAX_VALUE
        // on what is filled is on the drawing
        if (Fills.isFill(s) && Fills.holds(s, p.x, p.y)) return 0.0
        if (s.points.size == 1) return hypot(p.x - s.points[0].x, p.y - s.points[0].y)
        var best = Double.MAX_VALUE
        for (r in 0 until s.runs.size / 4) {
            if (past(s.runs, 4 * r, minOf(best, most))) continue
            var a = s.points[r * InkStroke.RUN]
            for (i in r * InkStroke.RUN + 1..minOf((r + 1) * InkStroke.RUN, s.points.size - 1)) {
                val b = s.points[i]
                val dx = b.x.toDouble() - a.x; val dy = b.y.toDouble() - a.y; val l = dx * dx + dy * dy
                val t = if (l < 1e-12) 0.0 else (((p.x - a.x) * dx + (p.y - a.y) * dy) / l).coerceIn(0.0, 1.0)
                best = minOf(best, hypot(p.x - a.x - t * dx, p.y - a.y - t * dy))
                if (best <= enough) return best
                a = b
            }
        }
        return best
    }

    /** The outline a string round [strokes] would make. */
    private fun hull(strokes: List<InkStroke>): List<Vec> =
        // round the outlines of its lines: the same as round all their points
        round(strokes.flatMap { s -> outlines.getOrPut(s) { round(s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) }) } })
    /** Each line's own outline. Lines don't change, and a drawing is asked about again at every stroke near it. */
    private val outlines = Collections.synchronizedMap(WeakHashMap<InkStroke, List<Vec>>())
    private fun round(of: List<Vec>): List<Vec> {
        val pts = of.distinct().sortedWith(compareBy({ it.x }, { it.y }))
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
    /** Half of how wide a line is painted where the pen pressed hardest, in its widths. */
    private const val HEAVY = 0.75
}
