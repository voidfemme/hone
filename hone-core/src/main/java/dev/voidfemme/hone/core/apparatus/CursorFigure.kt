package dev.voidfemme.hone.core.apparatus

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * What the text cursor looks like and how it moves (voidfemme picked these from the cursor studies,
 * 12/22). The engine still decides where the cursor is and when it comes and goes; this only
 * says where its bars, circle and triangle are drawn.
 *
 *   handwriting: UNDER, moving as "circle leads"
 *   typed text:  PLUMB, moving as "one stroke"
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
    /** Shrunk to [f] of its size and drawn in toward [to]. */
    fun drawnInto(to: Shape, f: Float) = Shape(lerp(to.x, x, f), lerp(to.y, y, f), w * f, h * f, r)
}

/**
 * The shapes on screen. The circle and the triangle each have a twin exactly behind them, which
 * only shows when a selection needs one at both ends: "0" belongs to the start, "1" to the end.
 */
data class Shapes(val bar0: Shape, val bar1: Shape, val tri0: Shape, val tri1: Shape, val dot0: Shape, val dot1: Shape) {
    constructor(bar0: Shape, bar1: Shape, tri: Shape, dot: Shape) : this(bar0, bar1, tri, tri, dot, dot)

    inline fun map(f: (Shape) -> Shape) = Shapes(f(bar0), f(bar1), f(tri0), f(tri1), f(dot0), f(dot1))
    fun moved(dx: Float, dy: Float) = map { it.moved(dx, dy) }

    /** Everything but the circles drawn into its end's circle, [f] of it still out. */
    fun folded(f: Float) = copy(bar0 = bar0.drawnInto(dot0, f), bar1 = bar1.drawnInto(dot1, f), tri0 = tri0.drawnInto(dot0, f), tri1 = tri1.drawnInto(dot1, f))

    /** The end's half turned over by [turn] (1 = upside down) about ([x], [y]), in one piece, so its triangle and bar never cross. */
    fun turnedOver(x: Float, y: Float, turn: Float): Shapes {
        if (turn == 0f) return this
        val a = PI.toFloat() * turn; val c = cos(a); val s = sin(a)
        fun over(q: Shape) = Shape(x + (q.x - x) * c - (q.y - y) * s, y + (q.x - x) * s + (q.y - y) * c, q.w, q.h, q.r + a)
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

        private fun upright(down: Vec2) = atan2(down.y, down.x) - HALF_PI_F

        /** The apparatus in [pose], as the same shapes, so the cursor can grow out of it and back into it. */
        fun of(kin: ApparatusKinematics, pose: Pose, bar: (Int) -> List<Vec2> = { kin.freeBarCorners(pose, it) }): Shapes {
            fun barShape(i: Int): Shape {
                val c = bar(i); val mid = (c[0] + c[2]) * 0.5f; val down = c[2] - c[1]
                return Shape(mid.x, mid.y, c[0].distanceTo(c[1]), down.length(), upright(down))
            }
            val t = kin.triangleVertices(pose)
            val base = (t[0] + t[1]) * 0.5f; val point = t[2] - base
            return Shapes(barShape(0), barShape(1), Shape(base.x, base.y, t[0].distanceTo(t[1]), point.length(), upright(point)),
                Shape(pose.pivot.x, pose.pivot.y, kin.pivotRadius(pose), 0f))
        }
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
        override val tucks get() = true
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
        override val tucks get() = false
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
    /** Its bars turn as it forms: the triangle ducks behind the circle while they do. */
    abstract val tucks: Boolean

    val motion: CursorMotion get() = if (this == UNDER) CursorMotion.CIRCLE_LEADS else CursorMotion.ONE_STROKE

    /** The middle of the red circle at one end of a selection, and its radius. */
    fun grip(s: CursorSpot, start: Boolean, least: Float): Pair<Vec2, Float> {
        val d = half(s, start, null, least).dot
        val y = if (turnsOver && !start) -s.tall - d.y else d.y
        return Vec2(s.foot.x, s.foot.y + y) to d.w
    }
}

/** Kinds of move, each with its own timing. */
enum class CursorMove {
    /** Out of the apparatus into the cursor. */ IN,
    /** Back into the apparatus. */ OUT,
    /** A letter or a word along. */ HOP,
    /** Another line, or far along this one. */ FAR,
    /** Coming apart round a selection, joining again, or growing beside a drawing. */ SPLIT,
}

/** The share of a move's time, from [a] to [b], in which a part does its moving. */
class Window(val a: Float, val b: Float)
/** When each part does its moving; [closing]: when the bars go sideways, together or apart, if not while they change length. */
class PartTimes(val bars: Window, val tri: Window, val dot: Window, val closing: Window = bars)

/** [shape]: when each part changes shape. [travel]: when it goes from place to place. */
class Timing(val ms: Float, val shape: PartTimes, val travel: PartTimes)

private val WHOLE = Window(0f, 1f)
private val TOGETHER = PartTimes(WHOLE, WHOLE, WHOLE)

/**
 * Closing up, the triangle clears the bars before they come in; opening, the bars part first
 * (voidfemme: the triangle never touches a bar).
 */
enum class CursorMotion(private val times: Map<CursorMove, Timing>) {
    /** The circle goes first and the rest catches up. At rest, the circle dips. */
    CIRCLE_LEADS(mapOf(
        CursorMove.IN to Timing(780f, PartTimes(Window(.36f, .94f), Window(.1f, .5f), Window(.3f, .8f)), PartTimes(Window(.1f, .6f), Window(.1f, .6f), Window(0f, .46f))),
        CursorMove.OUT to Timing(700f, PartTimes(Window(0f, .45f), Window(.45f, .9f), Window(0f, .4f)), PartTimes(Window(.36f, 1f), Window(.36f, 1f), Window(.25f, .85f))),
        CursorMove.HOP to Timing(200f, TOGETHER, PartTimes(Window(.2f, 1f), Window(.2f, 1f), Window(0f, .6f))),
        CursorMove.FAR to Timing(460f, TOGETHER, PartTimes(Window(.24f, 1f), Window(.24f, 1f), Window(0f, .62f))),
        // (each part changes shape and place together: an end's shape holds how far off it is)
        CursorMove.SPLIT to PartTimes(Window(.16f, .84f), Window(.16f, .84f), Window(0f, .6f)).let { Timing(380f, it, it) },
    )),

    /** Everything at once, fast in, still at the end. At rest, the circle shrinks and comes back. */
    ONE_STROKE(mapOf(
        CursorMove.IN to Timing(420f, PartTimes(Window(0f, .6f), Window(0f, .45f), Window(.14f, 1f), closing = Window(.3f, 1f)), TOGETHER),
        CursorMove.OUT to Timing(380f, PartTimes(Window(.2f, 1f), Window(.1f, 1f), Window(0f, .8f), closing = Window(0f, .6f)), TOGETHER),
        CursorMove.HOP to Timing(110f, TOGETHER, TOGETHER),
        CursorMove.FAR to Timing(230f, TOGETHER, TOGETHER),
        CursorMove.SPLIT to Timing(260f, TOGETHER, TOGETHER),
    ));

    fun timing(m: CursorMove): Timing = times.getValue(m)

    /** The resting cursor [s], [t] ms into its blink; [unit] is one unit of its drawing. */
    fun resting(s: Shapes, unit: Float, t: Float): Shapes {
        val wave = (1f - cos(2f * PI.toFloat() * (t % BLINK_MS) / BLINK_MS)) / 2f
        val d = when (this) {
            CIRCLE_LEADS -> s.dot0.moved(0f, (if (s.dot0.y > s.bar0.y) -13f else 13f) * unit * wave)
            ONE_STROKE -> s.dot0.copy(w = s.dot0.w * (1f - .55f * wave))
        }
        return s.copy(dot0 = d, dot1 = d)
    }

    companion object { const val BLINK_MS = 1060f }
}

/**
 * The drawn cursor: given each frame where it should be ([toward]), it moves there from wherever
 * it is now, so anything can interrupt anything.
 */
class CursorFigure {
    enum class State { REST, CARRIED, SELECTION, APPARATUS, GONE }

    /** Where it should be: [shapes] round [at]; [turn], [turnAt]: the end's half turns over there. */
    class Goal(val state: State, val at: Vec2, val shapes: Shapes, val look: CursorLook, val spot: CursorSpot?, val turnAt: Vec2? = null) {
        val turn: Float get() = if (turnAt != null) 1f else 0f
        /** What the end's half turns about, from [at]: the middle of its line. */
        val middle: Vec2 get() = turnAt?.let { it - at } ?: Vec2(0f, -(spot?.tall ?: 0f) / 2f)
    }

    private class Move(val kind: CursorMove, val motion: CursorMotion, var from: Vec2, val shapes: Shapes, val turn: Float, val middle: Vec2, val tuck: Boolean) {
        var ms = 0f
        /** Set by [toward] while the engine's own clock runs this move (in and out of the apparatus). */
        var share: Float? = null
        val timing = motion.timing(kind)
        val p: Float get() = (share ?: (ms / timing.ms)).coerceIn(0f, 1f)
    }

    private var goal: Goal? = null
    private var move: Move? = null

    val state: State? get() = goal?.state
    /** Still on its way somewhere. */
    val moving: Boolean get() = move != null
    /** Apart round a selection, or not yet joined again. */
    val apart: Boolean get() = goal?.state == State.SELECTION || (move?.kind == CursorMove.SPLIT && (move?.turn ?: 0f) > 0f)

    /** It isn't there any more: next time it starts from [Goal]s alone. */
    fun clear() { goal = null; move = null }

    /** Starts out as [shapes] round [at]: the apparatus where it was last drawn, or a selection's ends still to appear. */
    fun beginAs(shapes: Shapes, at: Vec2, look: CursorLook) {
        move = null
        goal = Goal(State.APPARATUS, at, shapes, look, null)
    }

    /**
     * [to] is where it should be now. It sets off when that is somewhere new; with [along] (the page
     * scrolled, or it's in the hand) it goes along instead. [share]: how far the engine is through
     * turning the apparatus into the cursor or back, when it is.
     */
    fun toward(to: Goal, along: Boolean = false, share: Float? = null) {
        val was = goal
        if (was == null) { goal = to; move = null; return }
        val m = move
        val d = to.at - was.at
        val turning = m != null && (m.kind == CursorMove.IN || m.kind == CursorMove.OUT) && share != null
        val kind = when {
            to.state == State.APPARATUS -> if (was.state == State.APPARATUS) null else CursorMove.OUT
            was.state == State.APPARATUS -> CursorMove.IN
            turning && m!!.kind == CursorMove.IN -> null
            along && to.state == was.state && to.look == was.look -> null
            to.state != was.state -> if (to.state == State.CARRIED || was.state == State.CARRIED) CursorMove.HOP else CursorMove.SPLIT
            was.same(to) -> null
            to.state == State.SELECTION -> CursorMove.HOP
            abs(d.y) > (to.spot?.text ?: 0f) * .5f || abs(d.x) > (to.spot?.text ?: 0f) * 2.5f -> CursorMove.FAR
            to.spot?.tall != was.spot?.tall || to.look != was.look -> CursorMove.SPLIT
            else -> CursorMove.HOP
        }
        if (kind == null) {
            if (along && m != null && d != Vec2.Zero) m.from += d
        } else {
            val (s, turn, middle) = raw()
            val from = m?.let { travelled(it, was, it.timing.travel.dot) } ?: was.at
            // the ends of an "Under" selection swap places with the triangle: it ducks out of the bars' way
            val tuck = to.look.tucks && (kind == CursorMove.IN || kind == CursorMove.OUT || (to.state == State.SELECTION) != (was.state == State.SELECTION))
            move = Move(kind, to.look.motion, from, s.moved(-from.x, -from.y), turn, middle - from, tuck)
        }
        goal = to
        move?.let { if (it.kind == CursorMove.IN || it.kind == CursorMove.OUT) it.share = share }
    }

    private fun Goal.same(o: Goal) = state == o.state && look == o.look && at.distanceTo(o.at) < .3f &&
        abs((spot?.text ?: 0f) - (o.spot?.text ?: 0f)) < .1f && abs((spot?.tall ?: 0f) - (o.spot?.tall ?: 0f)) < .1f &&
        (state != State.SELECTION || (shapes.dot0.near(o.shapes.dot0) && shapes.bar0.near(o.shapes.bar0) && shapes.bar1.near(o.shapes.bar1)))
    private fun Shape.near(o: Shape) = abs(x - o.x) < .3f && abs(y - o.y) < .3f && abs(h - o.h) < .3f

    fun step(ms: Float) {
        val m = move
        if (m == null) return
        m.ms += ms
        if (m.p >= 1f) move = null
    }

    /** What to draw now, or null. [blink]: ms into the resting blink, or null to stand still. */
    fun shown(blink: Float? = null): Shapes? {
        val g = goal ?: return null
        if (g.state == State.GONE && move == null) return null
        val (s, turn, middle) = raw()
        val whole = s.turnedOver(middle.x, middle.y, turn)
        return if (blink != null && move == null && g.state == State.REST) g.look.motion.resting(whole, g.spot?.unit ?: 0f, blink) else whole
    }

    private fun travelled(m: Move, g: Goal, w: Window) = m.from.lerp(g.at, share(m, w))
    private fun share(m: Move, w: Window) = ease(((m.p - w.a) / (w.b - w.a)).coerceIn(0f, 1f))

    /** Everything before the end's half is turned over, how far over it is, and about where: a point that goes along with it. */
    private fun raw(): Triple<Shapes, Float, Vec2> {
        val g = goal!!
        val m = move ?: return Triple(g.shapes.moved(g.at.x, g.at.y), g.turn, g.at + g.middle)
        val t = m.timing
        fun part(a: Shape, b: Shape, shape: Window, travel: Window, half: Boolean, sideways: Window = shape): Shape {
            val at = travelled(m, g, travel); val k = share(m, shape)
            // the short way round: a bar looks the same after half a turn
            val whole = if (half) PI.toFloat() else 2f * PI.toFloat()
            val r0 = b.r + (a.r - b.r).let { it - whole * Math.round(it / whole) }
            return Shape(at.x + lerp(a.x, b.x, share(m, sideways)), at.y + lerp(a.y, b.y, k), lerp(a.w, b.w, k), lerp(a.h, b.h, k), lerp(r0, b.r, k))
        }
        val a = m.shapes; val b = g.shapes
        var s = Shapes(
            part(a.bar0, b.bar0, t.shape.bars, t.travel.bars, true, t.shape.closing), part(a.bar1, b.bar1, t.shape.bars, t.travel.bars, true, t.shape.closing),
            part(a.tri0, b.tri0, t.shape.tri, t.travel.tri, false), part(a.tri1, b.tri1, t.shape.tri, t.travel.tri, false),
            part(a.dot0, b.dot0, t.shape.dot, t.travel.dot, false), part(a.dot1, b.dot1, t.shape.dot, t.travel.dot, false),
        )
        if (m.tuck) {
            // toward where its circle would be had it not gone ahead, so the triangle isn't dragged out through a bar after it
            val f = if (m.p < .5f) 1f - smooth(m.p / .16f) else smooth((m.p - .84f) / .16f)
            s = s.copy(tri0 = s.tri0.drawnInto(part(a.dot0, b.dot0, t.shape.tri, t.travel.tri, false), f), tri1 = s.tri1.drawnInto(part(a.dot1, b.dot1, t.shape.tri, t.travel.tri, false), f))
        }
        val turn = lerp(m.turn, g.turn, smooth(((m.p - t.shape.bars.a) / (t.shape.bars.b - t.shape.bars.a))))
        return Triple(s, turn, travelled(m, g, t.travel.bars) + m.middle.lerp(g.middle, share(m, t.shape.bars)))
    }

    companion object {
        private fun smooth(x: Float): Float { val c = x.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }
        private fun ease(x: Float): Float { val q = 1f - x; return 1f - q * q * q * q }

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

        /** The apparatus in [pose]. Held a little below its own feet, so that as it closes into the cursor the triangle drops clear of the bars first. */
        fun apparatus(kin: ApparatusKinematics, pose: Pose, look: CursorLook, unit: Float, bar: (Int) -> List<Vec2> = { kin.freeBarCorners(pose, it) }): Goal {
            val at = Vec2(pose.pivot.x, pose.pivot.y + kin.dims.barBottom * pose.size + 34f * unit)
            return Goal(State.APPARATUS, at, Shapes.of(kin, pose, bar).moved(-at.x, -at.y), look, null)
        }

        /** A selection's ends about to appear, or gone: each drawn into its circle, and that to nothing. */
        fun gone(from: Goal) = Goal(State.GONE, from.at, from.shapes.folded(0f).let { it.copy(dot0 = it.dot0.copy(w = 0f), dot1 = it.dot1.copy(w = 0f)) }, from.look, from.spot, from.turnAt)
    }
}
