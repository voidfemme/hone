package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Filled shapes in drawings. A fill is one of its drawing's strokes ([Tags.KIND] is [Tags.FILL]), so it
 * keeps its place in the pile, and moves, turns, grows, is saved and is undone with the rest. Its points are the shape's
 * edges, one closed ring after another, painted even-odd: a ring in a ring is a hole. A ring begins at a
 * point of no pressure, as if the pen had come over without touching.
 */
object Fills {
    fun isFill(s: InkStroke) = s.filled

    /** A fill with these [rings] as its edges, in [ink] (null: the theme's colour for drawings). */
    fun stroke(rings: List<List<Vec>>, ink: Int?, color: Int, tags: Map<String, String> = emptyMap()): InkStroke {
        val t = System.currentTimeMillis()
        val pts = rings.filter { it.size >= 3 }.flatMap { r -> r.mapIndexed { i, v -> InkPoint(v.x.toFloat(), v.y.toFloat(), if (i == 0) 0f else 1f, 0f, 0f, t) } }
        return InkStroke(PackedPoints.of(pts), color, 1f, tags = tags + (Tags.KIND to Tags.FILL) + (if (ink != null) mapOf(Tags.INK to ink.toString()) else emptyMap()))
    }

    /** Whether a ring begins at point [i] of a fill's [points]. */
    fun begins(points: List<InkPoint>, i: Int) = i == 0 || points[i].pressure <= 0f

    /** Where each ring of [s] begins, and past the last one its end. */
    private fun starts(s: InkStroke): List<Int> = s.points.indices.filter { begins(s.points, it) } + s.points.size

    fun rings(s: InkStroke): List<List<Vec>> = starts(s).zipWithNext { a, b -> (a until b).map { Vec(s.points[it].x.toDouble(), s.points[it].y.toDouble()) } }

    /** Each edge of [s], ring by ring, the closing ones too. */
    private inline fun edges(s: InkStroke, f: (InkPoint, InkPoint) -> Unit) {
        val p = s.points; if (p.isEmpty()) return
        var first = p[0]; var was = p[0]
        for (i in 1 until p.size) { val q = p[i]; if (q.pressure <= 0f) { f(was, first); first = q } else f(was, q); was = q }
        f(was, first)
    }

    /** Whether ([x], [y]) is in the filled part. */
    fun holds(s: InkStroke, x: Double, y: Double): Boolean {
        val e = s.extent
        if (x < e[0] || x > e[2] || y < e[1] || y > e[3]) return false
        var inside = false
        edges(s) { a, b -> if ((a.y > y) != (b.y > y) && x < a.x + (y - a.y) / (b.y - a.y) * (b.x - a.x)) inside = !inside }
        return inside
    }

    /** Whether anything of the fill is within [r] of the way from ([ax], [ay]) to ([bx], [by]). */
    fun meets(s: InkStroke, ax: Float, ay: Float, bx: Float, by: Float, r: Float): Boolean {
        val e = s.extent
        if (maxOf(ax, bx) + r < e[0] || minOf(ax, bx) - r > e[2] || maxOf(ay, by) + r < e[1] || minOf(ay, by) - r > e[3]) return false
        val a = Vec(ax.toDouble(), ay.toDouble()); val b = Vec(bx.toDouble(), by.toDouble())
        if (holds(s, a.x, a.y) || holds(s, b.x, b.y)) return true
        edges(s) { p, q -> if (apart(a, b, Vec(p.x.toDouble(), p.y.toDouble()), Vec(q.x.toDouble(), q.y.toDouble())) <= r) return true }
        return false
    }

    /** How far two straight pieces are from each other. */
    private fun apart(a: Vec, b: Vec, c: Vec, d: Vec): Double {
        fun side(p: Vec, q: Vec, o: Vec) = (q.x - p.x) * (o.y - p.y) - (q.y - p.y) * (o.x - p.x)
        if (side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0) return 0.0
        fun to(p: Vec, u: Vec, v: Vec): Double {
            val dx = v.x - u.x; val dy = v.y - u.y; val l = dx * dx + dy * dy
            val t = if (l < 1e-12) 0.0 else (((p.x - u.x) * dx + (p.y - u.y) * dy) / l).coerceIn(0.0, 1.0)
            return hypot(p.x - u.x - t * dx, p.y - u.y - t * dy)
        }
        return minOf(minOf(to(a, c, d), to(b, c, d)), minOf(to(c, a, b), to(d, a, b)))
    }

    /** The size of the filled part. */
    fun area(rings: List<List<Vec>>): Double = abs(rings.sumOf { turn(it) })
    /** The size of [ring], less than 0 when it goes against the clock. */
    fun turn(ring: List<Vec>): Double = ring.indices.sumOf { i -> val a = ring[i]; val b = ring[(i + 1) % ring.size]; a.x * b.y - b.x * a.y } / 2

    /** What changes when drawing [f] is given another colour: its lines, and what is filled only when that is all there is. */
    fun recoloured(f: DocFigure): List<InkStroke> = f.strokes.filter { it.tags[Tags.KIND] != Tags.PICTURE }.let { all -> all.filterNot { isFill(it) }.ifEmpty { all } }

    /**
     * [d]'s drawing with [fill] (page px) as its stroke number [at]. It is of the same part of the drawing
     * as the line it lies by, so taking the drawing apart keeps the two together.
     */
    fun into(d: Detailing.Lying, fill: InkStroke, at: Int): DocFigure {
        val own = d.ink ?: return d.fig
        val by = d.fig.strokes[at.coerceAtMost(d.fig.strokes.lastIndex)]
        val part = by.tags.filterKeys { it == JoinDrawings.PART || it == Detailing.DETAIL }
        val s = fill.withPoints(PackedPoints.of(fill.points.map { p -> d.own(p.x.toDouble(), p.y.toDouble(), own).let { v -> p.copy(x = v.x.toFloat(), y = v.y.toFloat()) } }), fill.tags + part)
        return d.fig.copy(strokes = d.fig.strokes.toMutableList().apply { add(at, s) })
    }

    /**
     * The strokes of [strokes] that are writing ([drawn] are the drawings') and lie where something is
     * filled. They show on top of it, or a shape filled round its label would hide the label.
     */
    fun written(strokes: List<InkStroke>, drawn: Set<Long>): Set<Long> {
        val fills = strokes.filter { isFill(it) }
        if (fills.isEmpty()) return emptySet()
        return strokes.filter { s -> s.id !in drawn && s.points.isNotEmpty() && fills.any { f -> val a = f.extent; val b = s.extent; a[0] <= b[2] && b[0] <= a[2] && a[1] <= b[3] && b[1] <= a[3] } }
            .mapTo(HashSet()) { it.id }
    }
}
