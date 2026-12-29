package dev.voidfemme.hone.core.apparatus

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * What the text cursor looks like (voidfemme picked the shapes from the cursor studies, 12/22):
 *
 *   handwriting: UNDER
 *   typed text:  PLUMB
 *
 * It moves like any plain caret (voidfemme, 12/29). It is there, or it isn't: no part ever folds, turns
 * or grows into another shape, which looked like the apparatus changing into it. A short step along
 * the line is a quick glide, all in one piece.
 *
 * Next to something tall only the bars lengthen; nothing gets fatter.
 */

/**
 * One drawn shape. A bar: ([x], [y]) its middle, [w] thick, [h] long, turned [r]. A triangle:
 * ([x], [y]) the middle of its base, [w] wide, its point [h] away, straight down at [r] = 0.
 * A circle: ([x], [y]) its centre, [w] its radius.
 */
data class Shape(val x: Float, val y: Float, val w: Float, val h: Float, val r: Float = 0f) {
    fun moved(dx: Float, dy: Float) = copy(x = x + dx, y = y + dy)
}

/**
 * The shapes on screen. The circle and the triangle each have a twin exactly behind them, which
 * only shows when a selection needs one at both ends: "0" belongs to the start, "1" to the end.
 */
data class Shapes(val bar0: Shape, val bar1: Shape, val tri0: Shape, val tri1: Shape, val dot0: Shape, val dot1: Shape) {
    constructor(bar0: Shape, bar1: Shape, tri: Shape, dot: Shape) : this(bar0, bar1, tri, tri, dot, dot)

    inline fun map(f: (Shape) -> Shape) = Shapes(f(bar0), f(bar1), f(tri0), f(tri1), f(dot0), f(dot1))
    fun moved(dx: Float, dy: Float) = map { it.moved(dx, dy) }

    /** The end's half upside down, about ([x], [y]). */
    fun turnedOver(x: Float, y: Float): Shapes {
        fun over(q: Shape) = Shape(2 * x - q.x, 2 * y - q.y, q.w, q.h, q.r + PI.toFloat())
        return copy(bar1 = over(bar1), tri1 = over(tri1), dot1 = over(dot1))
    }

    /** How far [p] is from the nearest shape: 0 on one. */
    fun distanceTo(p: Vec2): Float {
        var d = min(p.distanceTo(Vec2(dot0.x, dot0.y)) - dot0.w, p.distanceTo(Vec2(dot1.x, dot1.y)) - dot1.w)
        for (b in listOf(bar0, bar1)) if (b.w > 0f) d = min(d, distanceToPolygon(barCorners(b), p))
        for (t in listOf(tri0, tri1)) if (t.w > 0f) d = min(d, distanceToPolygon(triangleCorners(t), p))
        return max(0f, d)
    }

    companion object {
        private fun corners(q: Shape, local: List<Vec2>) = local.map { Vec2(q.x, q.y) + it.rotate(q.r) }
        fun barCorners(b: Shape) = corners(b, listOf(Vec2(-b.w / 2, -b.h / 2), Vec2(b.w / 2, -b.h / 2), Vec2(b.w / 2, b.h / 2), Vec2(-b.w / 2, b.h / 2)))
        fun triangleCorners(t: Shape) = corners(t, listOf(Vec2(-t.w / 2, 0f), Vec2(t.w / 2, 0f), Vec2(0f, t.h)))
    }
}

/** The cursor's height at text size, in the apparatus's own units: bars, gap and triangle. Looks are drawn in these. */
private const val UNITS = 102f
private const val QUARTER = HALF_PI_F

/** Where the cursor stands: the [foot] of its line (dp), its height at [text] size, and how [tall] its line is (more beside a drawing). */
data class CursorSpot(val foot: Vec2, val text: Float, val tall: Float = text) {
    /** One unit of the looks' drawings. */
    val unit: Float get() = text / UNITS
}

enum class CursorLook {
    /** Stays below the line: the bars lie either side of a triangle pointing up, the circle under it. Never covers a letter; one size everywhere. */
    UNDER {
        override fun at(s: CursorSpot): Shapes {
            val k = s.unit
            return Shapes(Shape(-22 * k, 3 * k, 5 * k, 22 * k, QUARTER), Shape(22 * k, 3 * k, 5 * k, 22 * k, QUARTER),
                Shape(0f, 17 * k, 16 * k, 20 * k, PI.toFloat()), Shape(0f, 27 * k, 7 * k, 0f))
        }
        override fun carried(s: CursorSpot): Shapes {
            val k = s.unit; val d = Shape(0f, 34 * k, 15 * k, 0f)
            return at(s).copy(dot0 = d, dot1 = d)
        }
        // the bars run along under the words, from one end to the other (on different lines, a stretch at each end)
        override fun half(s: CursorSpot, start: Boolean, reach: Float?, grip: Float): Half {
            val k = s.unit; val gap = 11 * k
            val long = if (reach != null) max(0f, reach / 2f - gap) else 40 * k
            val r = max(9 * k, grip)
            return Half(Shape((if (start) 1 else -1) * (gap + long / 2f), 3 * k, 5 * k, long, QUARTER),
                Shape(0f, 17 * k, 16 * k, 20 * k, PI.toFloat()), Shape(0f, 19 * k + r, r, 0f))
        }
        override val turnsOver get() = false
    },

    /** The triangle on top pointing in, a hairline, and the circle as the weight at the foot. */
    PLUMB {
        override fun at(s: CursorSpot): Shapes {
            val k = s.unit; val long = max(0f, s.tall - 40 * k)
            val line = Shape(0f, -s.tall + 20 * k + long / 2f, 3 * k, long)
            return Shapes(line, line, Shape(0f, -s.tall, 18 * k, 17 * k), Shape(0f, -8 * k, 8 * k, 0f))
        }
        override fun carried(s: CursorSpot): Shapes {
            val k = s.unit; val d = Shape(0f, -k, 15 * k, 0f)
            return at(s).copy(dot0 = d, dot1 = d)
        }
        override fun half(s: CursorSpot, start: Boolean, reach: Float?, grip: Float): Half {
            val k = s.unit; val r = max(9 * k, grip)
            return Half(Shape(0f, -s.tall / 2f + 10 * k, 3 * k, max(0f, s.tall - 20 * k)), Shape(0f, -s.tall, 18 * k, 17 * k), Shape(0f, -s.tall - r - 2 * k, r, 0f))
        }
        override val turnsOver get() = true
    };

    class Half(val bar: Shape, val tri: Shape, val dot: Shape)

    /** At rest, round the foot of its line. */
    abstract fun at(s: CursorSpot): Shapes
    /** In hand: the circle grows, to show past the finger. */
    abstract fun carried(s: CursorSpot): Shapes
    /** One end of a selection, upright, round the foot of that end's line. [reach]: how far off the other end is, on the same line. [grip]: the least radius of the circle you drag. */
    abstract fun half(s: CursorSpot, start: Boolean, reach: Float?, grip: Float): Half
    /** The end's half is the start's turned upside down. */
    abstract val turnsOver: Boolean
    /** The middle of the red circle at one end of a selection, and its radius. */
    fun grip(s: CursorSpot, start: Boolean, least: Float): Pair<Vec2, Float> {
        val d = half(s, start, null, least).dot
        val y = if (turnsOver && !start) -s.tall - d.y else d.y
        return Vec2(s.foot.x, s.foot.y + y) to d.w
    }
}

/** The drawn cursor: told where it should be ([toward]), it is there, or a short glide away. */
class CursorFigure {
    enum class State { REST, CARRIED, SELECTION }

    /** Where it should be: [shapes] round [at]; [turnAt]: the end's half is upside down about there. */
    class Goal(val state: State, val at: Vec2, val shapes: Shapes, val look: CursorLook, val spot: CursorSpot, val turnAt: Vec2? = null)

    private var goal: Goal? = null
    /** Where it set off from, while it glides. */
    private var from: Vec2? = null
    private var ms = 0f

    val state: State? get() = goal?.state
    /** Still on its way somewhere. */
    val moving: Boolean get() = from != null

    /** It isn't there any more. */
    fun clear() { goal = null; from = null }

    /**
     * [to] is where it should be now. A letter or a word along the same line it glides; anything else
     * it does at once. With [along] (the page scrolled, or it's in the hand) it goes along.
     */
    fun toward(to: Goal, along: Boolean = false) {
        val was = goal; val here = place()
        goal = to
        if (was == null || here == null || was.state != State.REST || to.state != State.REST || was.look != to.look) { from = null; return }
        val d = to.at - was.at
        if (along) { from = from?.plus(d); return }
        if (d.length() < .3f) return
        if (abs(d.y) > to.spot.text * .5f || abs(to.at.x - here.x) > to.spot.text * 2.5f) { from = null; return }
        from = here; ms = 0f
    }

    fun step(ms: Float) {
        if (from == null) return
        this.ms += ms
        if (this.ms >= GLIDE_MS) from = null
    }

    private fun place(): Vec2? {
        val g = goal ?: return null
        val left = 1f - (ms / GLIDE_MS).coerceIn(0f, 1f)
        return from?.lerp(g.at, 1f - left * left * left) ?: g.at
    }

    /** What to draw now, or null. */
    fun shown(): Shapes? {
        val g = goal ?: return null
        val s = place()!!.let { g.shapes.moved(it.x, it.y) }
        return g.turnAt?.let { s.turnedOver(it.x, it.y) } ?: s
    }

    companion object {
        /** A step along the line, and each half of a blink. */
        const val GLIDE_MS = 90f
        const val BLINK_MS = 530L

        fun resting(look: CursorLook, s: CursorSpot) = Goal(State.REST, s.foot, look.at(s), look, s)
        fun carried(look: CursorLook, s: CursorSpot) = s.copy(tall = s.text).let { Goal(State.CARRIED, it.foot, look.carried(it), look, it) }

        /** Round a selection from [start] to [end] (either null when it's out of sight). Null when both are. */
        fun selection(look: CursorLook, start: CursorSpot?, end: CursorSpot?, grip: Float): Goal? {
            val at = end ?: start ?: return null
            val reach = if (start != null && end != null && abs(start.foot.y - end.foot.y) < end.text / 2f) end.foot.x - start.foot.x else null
            fun none() = Shape(0f, 0f, 0f, 0f).let { CursorLook.Half(it, it, it) }
            val a = start?.let { look.half(it, true, reach, grip) } ?: none()
            val b = end?.let { look.half(it, false, reach, grip) } ?: none()
            val dx = if (start != null) start.foot.x - at.foot.x else 0f
            val dy = if (start != null) start.foot.y - at.foot.y else 0f
            return Goal(State.SELECTION, at.foot, Shapes(a.bar.moved(dx, dy), b.bar, a.tri.moved(dx, dy), b.tri, a.dot.moved(dx, dy), b.dot), look, at,
                if (look.turnsOver && end != null) Vec2(end.foot.x, end.foot.y - end.tall / 2f) else null)
        }
    }
}
