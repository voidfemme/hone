package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/*
 * Chained pivots (voidfemme, 12/20): small pieces that live in the tray, each a red dot and a
 * triangle. The dot is a compass point and the triangle's tip says how far the compass reaches,
 * so every piece on the page carries a circle, its rail.
 *
 * Joining is tip to tip (voidfemme, 12/20): triangle tips are magnetic to each other. Drag one
 * piece's triangle so its tip kisses another's and they click together, lined up where the line
 * through both dots crosses the rails, so the two circles touch there and share a tangent. The
 * meeting is remembered (a short red line marks it) and the triangles are free again.
 *
 * Each triangle is its piece's drawing point. Put the pen on a rail and the triangle rides
 * round its dot under the pen; when the pen passes a meeting the drawing point switches to the
 * other piece's triangle, so one stroke draws a compound curve with smooth joints. For a third
 * arc, swing the middle piece's triangle elsewhere round its circle and kiss a third piece there.
 *
 * The apparatus can be one more pivot ([host]): as a compass, the circle its triangle's tip
 * sweeps round the red ring; on one wall, the arc its triangle's tip swings round the hinge; on
 * two walls, the line its tip runs along. Its triangle's tip ([Rail.mark]) is magnetic like a
 * piece's (its red dot never is: on the walls its legs hold it).
 *
 * Meetings form a tree: a piece hangs off at most one other (its parent, whose rail sets its
 * reach); any number can hang off it. Carrying a dot keeps every meeting tangent: the meeting
 * slides to stay on the line between the dots. A tap on a meeting's red line undoes it.
 *
 * Everything is in dp, in the host's view coordinates. Pure Kotlin: no Android here.
 */

/** A piece's triangle, its drawing point: its tip lies on the piece's circle. */
class Arm internal constructor(angle: Float, tipAt: Vec2) {
    internal var angle = angle
    /** Where the tip is drawn: it slides after the exact tip (a meeting clicking in). */
    val shown = Vec2Follower(tipAt)
}

/** One piece: a red dot (the centre) and its triangle on its circle. */
class ChainPivot internal constructor(val id: Int, at: Vec2, angle: Float, length: Float) {
    /** The dot. Carried with a little lag, like the apparatus's own pivot. */
    val centre = Vec2Follower(at)
    internal var freeLength = length
    val arm = Arm(angle, at + Vec2.fromAngle(angle) * length)
    /** The piece (or [PivotChain.HOST]) this one hangs off, or null. */
    var parent: Int? = null
        internal set
    /** Which crossing of the dots' line with the parent's rail: +1 the one toward this dot, -1 the far one. */
    var side = 1
        internal set
}

class PivotChain {

    /** A rail the pen can ride: a circle, or a straight track (the apparatus between two walls). */
    sealed class Rail {
        /** The apparatus's tip on it (magnetic, like a triangle's), or null. */
        abstract val mark: Vec2?
        /** Where a piece whose dot is at [from] meets this rail with a tangent joint: on the line through [from] square to the rail. */
        abstract fun meet(from: Vec2, side: Int): Vec2?
        /** The point of the rail nearest [q]. */
        abstract fun project(q: Vec2): Vec2?
        abstract fun distance(q: Vec2): Float
        /** Whether [q] (on the rail) is on the same part of the rail as [at]: a circle's line through its centre crosses it twice. */
        abstract fun near(q: Vec2, at: Vec2): Boolean
        /** How many tangent meetings a dot has with it: a circle two, a line one. */
        abstract val sides: IntArray

        data class Circle(val c: Vec2, val r: Float, override val mark: Vec2? = null) : Rail() {
            override fun meet(from: Vec2, side: Int): Vec2? {
                val u = (from - c).normalized()
                return if (u == Vec2.Zero) null else c + u * (side * r)
            }
            override fun project(q: Vec2): Vec2? {
                val u = (q - c).normalized()
                return if (u == Vec2.Zero) null else c + u * r
            }
            override fun distance(q: Vec2) = abs(q.distanceTo(c) - r)
            override fun near(q: Vec2, at: Vec2) = (q - c).dot(at - c) > 0f
            override val sides get() = intArrayOf(1, -1)
        }

        data class Line(val a: Vec2, val b: Vec2, override val mark: Vec2? = null) : Rail() {
            private val u get() = (b - a).normalized()
            private fun along(q: Vec2) = (q - a).dot(u)
            override fun meet(from: Vec2, side: Int): Vec2? = if (u == Vec2.Zero) null else a + u * along(from)
            override fun project(q: Vec2): Vec2? = if (u == Vec2.Zero) null else a + u * along(q).coerceIn(0f, a.distanceTo(b))
            override fun distance(q: Vec2) = project(q)?.distanceTo(q) ?: q.distanceTo(a)
            override fun near(q: Vec2, at: Vec2) = true
            override val sides get() = intArrayOf(1)
        }
    }

    /**
     * The apparatus's rail, or null while it isn't one (folded, the cursor, or plain B). The host
     * sets it every frame; pieces joined to it follow it, and when it goes they stay put, free.
     */
    var host: Rail? = null
        set(value) {
            if (value == null && field != null) for (p in list) if (p.parent == HOST) unhang(p)
            field = value
        }

    private val list = ArrayList<ChainPivot>()
    private var nextId = 1
    val pivots: List<ChainPivot> get() = list

    fun byId(id: Int?): ChainPivot? = if (id == null) null else list.firstOrNull { it.id == id }

    /** A new piece with its dot at [at] and its triangle pointing [angle] (radians), [length] out. */
    fun add(at: Vec2, angle: Float = HALF_PI_F, length: Float = DEFAULT_RADIUS): ChainPivot =
        ChainPivot(nextId++, at, angle, max(MIN_RADIUS, length)).also { list += it }

    /** Takes a piece away (back to the tray). Pieces hanging off it stay where they are, free. */
    fun remove(id: Int) {
        val gone = byId(id) ?: return
        for (p in list) if (p.parent == id) unhang(p)
        list.remove(gone)
    }

    fun clear() { list.clear() }

    // ------------------------------------------------------------------
    // Geometry: reach and tips, derived through the joints
    // ------------------------------------------------------------------

    private fun c(p: ChainPivot, target: Boolean) = if (target) p.centre.target else p.centre.value

    fun centre(p: ChainPivot, target: Boolean = false): Vec2 = c(p, target)

    /** Where [p] meets its parent's rail, or null when it hangs off nothing (or the meeting can't be found). */
    private fun meeting(p: ChainPivot, target: Boolean, depth: Int): Vec2? {
        val to = p.parent ?: return null
        if (depth > list.size + 1) return null
        val at = railOf(to, target, depth + 1)?.meet(c(p, target), p.side) ?: return null
        return at.takeIf { it.distanceTo(c(p, target)) >= MIN_RADIUS * 0.25f }
    }

    /** How far [p]'s compass reaches: its circle's radius. */
    fun radius(p: ChainPivot, target: Boolean = false): Float = radius(p, target, 0)

    private fun radius(p: ChainPivot, target: Boolean, depth: Int): Float =
        meeting(p, target, depth)?.distanceTo(c(p, target)) ?: p.freeLength

    /** Where [p]'s triangle has its tip: on its circle. */
    fun tip(p: ChainPivot, target: Boolean = false): Vec2 = c(p, target) + Vec2.fromAngle(p.arm.angle) * radius(p, target)

    /** The rail of piece [id] (or of the apparatus, [HOST]), or null. */
    fun railOf(id: Int, target: Boolean = false): Rail? = railOf(id, target, 0)

    private fun railOf(id: Int, target: Boolean, depth: Int): Rail? {
        if (id == HOST) return host
        val p = byId(id) ?: return null
        return Rail.Circle(c(p, target), radius(p, target, depth))
    }

    /** Whether a piece hangs off the apparatus. */
    val hostJoined: Boolean get() = host != null && list.any { it.parent == HOST }

    /** [p] lets go of its parent: its reach stays what it is now. */
    private fun unhang(p: ChainPivot) {
        if (p.parent == null) return
        p.freeLength = max(MIN_RADIUS, radius(p, true))
        p.parent = null
    }

    /** Undoes [p]'s meeting with its parent. */
    fun part(p: ChainPivot) = unhang(p)

    /** The piece whose meeting's red line is under [at] (within [reach]), or null. */
    fun meetingAt(at: Vec2, reach: Float = HIT_SLOP): ChainPivot? =
        joints().filter { it.at.distanceTo(at) <= reach }.minByOrNull { it.at.distanceTo(at) }?.let { byId(it.from) }

    /** Whether [a] is [b] or hangs (however far down) off [b]. */
    private fun under(a: ChainPivot, b: ChainPivot): Boolean {
        var at: ChainPivot? = a
        var n = 0
        while (at != null && n++ <= list.size) {
            if (at === b) return true
            at = byId(at.parent)
        }
        return false
    }

    /** A meeting: [from] hangs off [to] (a piece, or the apparatus, [HOST]) at [at]. Both rails pass through [at] and share a tangent there. */
    data class Joint(val from: Int, val to: Int, val at: Vec2)

    fun joints(target: Boolean = false): List<Joint> = list.mapNotNull { p ->
        val to = p.parent ?: return@mapNotNull null
        val at = meeting(p, target, 0) ?: return@mapNotNull null
        Joint(p.id, to, at)
    }

    // ------------------------------------------------------------------
    // The triangles (drawn shape and hits)
    // ------------------------------------------------------------------

    /** The triangle's three corners: tip, then the base, which faces the dot. */
    fun triangle(p: ChainPivot, tipAt: Vec2 = p.arm.shown.value): List<Vec2> {
        val d = (tipAt - p.centre.value).normalized().let { if (it == Vec2.Zero) Vec2(0f, 1f) else it }
        val len = minOf(TRIANGLE_LENGTH, tipAt.distanceTo(p.centre.value) * 0.7f).coerceAtLeast(4f)
        val half = len * TRIANGLE_HALF_BASE / TRIANGLE_LENGTH
        val base = tipAt - d * len
        val n = d.perpendicular()
        return listOf(tipAt, base + n * half, base - n * half)
    }

    enum class Part { DOT, TRIANGLE }

    data class Hit(val piece: ChainPivot, val part: Part)

    /** The piece and part under [at] (dots first, topmost piece first), or null. */
    fun hit(at: Vec2, slop: Float = HIT_SLOP): Hit? {
        for (p in list.asReversed()) if (at.distanceTo(p.centre.value) <= DOT_RADIUS + slop) return Hit(p, Part.DOT)
        for (p in list.asReversed()) if (distanceToPolygon(triangle(p), at) <= slop * 0.6f) return Hit(p, Part.TRIANGLE)
        return null
    }

    /** The rail nearest [at] within [reach] (a piece's id, or [HOST] for the apparatus once a piece hangs off it), or null. */
    fun railAt(at: Vec2, reach: Float = RAIL_REACH): Int? {
        val ids = list.map { it.id } + (if (hostJoined) listOf(HOST) else emptyList())
        return ids.mapNotNull { id -> railOf(id)?.let { id to it.distance(at) } }
            .filter { it.second <= reach }
            .minByOrNull { it.second }?.first
    }

    // ------------------------------------------------------------------
    // Carrying pieces and triangles
    // ------------------------------------------------------------------

    /** A finger (or the pen) on a piece: [move] it. */
    inner class Drag internal constructor(val piece: ChainPivot, val part: Part, grab: Vec2) {
        private val offset = when (part) {
            Part.DOT -> piece.centre.target - grab
            Part.TRIANGLE -> tip(piece, true) - grab
        }
        fun move(at: Vec2) {
            val want = at + offset
            when (part) {
                Part.DOT -> piece.centre.target = want
                Part.TRIANGLE -> aim(piece, want)
            }
        }
    }

    fun beginDrag(at: Vec2, slop: Float = HIT_SLOP): Drag? = hit(at, slop)?.let { h ->
        // the piece in hand comes to the top
        list.remove(h.piece); list += h.piece
        Drag(h.piece, h.part, at)
    }

    /**
     * Points [p]'s triangle at [want] (its dot stays put). Kissing another triangle's tip (or the
     * apparatus's) it clicks onto it: the two meet, lined up, where the line through both dots
     * crosses the rails, and both tips sit there. Otherwise the tip just follows (round the circle
     * only, once a meeting sets the piece's reach). Returns the piece (or [HOST]) it met, or null.
     */
    fun aim(p: ChainPivot, want: Vec2): Int? {
        val cp = p.centre.target
        val best = bestMeeting(p, want)
        if (best != null) {
            best.apply()
            // both triangles to the meeting
            val child = if (best.childIsP) p else byId(best.with)!!
            val at = meeting(child, true, 0)
            if (at != null) {
                child.arm.angle = (at - child.centre.target).angle()
                byId(child.parent)?.let { par -> par.arm.angle = (at - par.centre.target).angle() }
            }
            return best.with
        }
        p.arm.angle = (want - cp).let { if (it.length() < 1e-3f) Vec2.fromAngle(p.arm.angle) else it }.angle()
        if (p.parent == null) p.freeLength = max(MIN_RADIUS, want.distanceTo(cp))
        return null
    }

    private class Meeting(val with: Int, val distance: Float, val childIsP: Boolean, val apply: () -> Unit)

    private fun bestMeeting(p: ChainPivot, want: Vec2): Meeting? {
        val found = ArrayList<Meeting>()
        // which crossing of the dots' line with [rail], seen from [from], lies nearest [near]
        fun sideFor(rail: Rail, from: Vec2, near: Vec2): Int? =
            rail.sides.filter { s -> rail.meet(from, s)?.let { it.distanceTo(from) >= MIN_RADIUS * 0.5f } == true }
                .minByOrNull { s -> rail.meet(from, s)!!.distanceTo(near) }
        for (q in list) {
            if (q === p || q.parent == p.id || p.parent == q.id) continue
            val t = tip(q, true)
            val d = t.distanceTo(want)
            if (d > JOIN_REACH) continue
            // p hangs off q (q's rail sets p's reach); if p already hangs off something, q hangs off p
            if (p.parent == null && !under(q, p)) {
                val s = sideFor(railOf(q.id, true) ?: continue, p.centre.target, t) ?: continue
                found += Meeting(q.id, d, true) { p.parent = q.id; p.side = s }
            } else if (q.parent == null && !under(p, q)) {
                val s = sideFor(railOf(p.id, true) ?: continue, q.centre.target, want) ?: continue
                found += Meeting(q.id, d, false) { q.parent = p.id; q.side = s }
            }
        }
        // the apparatus's tip: one piece can hang off it
        val h = host
        val mark = h?.mark
        if (h != null && mark != null && p.parent == null && list.none { it.parent == HOST }) {
            val d = mark.distanceTo(want)
            if (d <= JOIN_REACH) sideFor(h, p.centre.target, mark)?.let { s ->
                found += Meeting(HOST, d, true) { p.parent = HOST; p.side = s }
            }
        }
        return found.minByOrNull { it.distance }
    }

    // ------------------------------------------------------------------
    // Physics
    // ------------------------------------------------------------------

    fun step(dt: Float = ApparatusConfig.STEP_SECONDS) {
        for (p in list) p.centre.step(dt, ApparatusConfig.FOLLOW_OMEGA, ApparatusConfig.FOLLOW_ZETA)
        for (p in list) {
            p.arm.shown.target = tip(p)
            p.arm.shown.step(dt, ApparatusConfig.FOLLOW_OMEGA, ApparatusConfig.FOLLOW_ZETA)
        }
    }

    /** Puts every piece exactly where it's going (no glide): for tests and for a restored layout. */
    fun settleNow() {
        for (p in list) p.centre.snap(p.centre.target)
        for (p in list) p.arm.shown.snap(tip(p))
    }

    fun atRest(eps: Float = 0.02f): Boolean = list.all { p ->
        p.centre.value.distanceTo(p.centre.target) < eps && p.centre.velocity.length() < eps &&
            p.arm.shown.value.distanceTo(tip(p)) < eps && p.arm.shown.velocity.length() < eps
    }

    // ------------------------------------------------------------------
    // The pen riding the rails
    // ------------------------------------------------------------------

    /**
     * The pen on [at], within reach of a rail: a ride along it, or null. Each [Ride.move] adds the
     * line's points to [Ride.points]; crossing a meeting's line near the meeting hands the pen to
     * the other rail, there and then, so the line carries on with no corner.
     */
    fun startRide(at: Vec2, reach: Float = RAIL_REACH): Ride? = railAt(at, reach)?.let { Ride(it, at) }

    inner class Ride internal constructor(start: Int, pen: Vec2) {
        /** The rail the pen is on now (a piece's id, or [HOST]). */
        var on: Int = start
            private set
        /** Rails the pen has been handed to, in order (the first is where it started). */
        val path = arrayListOf(start)
        val points = ArrayList<Vec2>()
        private var last: Vec2

        init {
            last = railOf(start)?.project(pen) ?: pen
            points += last
        }

        /** Along [rail] from [a] to [b]: the short way round a circle, a point every [ARC_STEP] dp ([a] left out). */
        private fun along(rail: Rail, a: Vec2, b: Vec2) {
            if (rail is Rail.Circle) {
                val a0 = (a - rail.c).angle()
                val d = angleDelta(a0, (b - rail.c).angle())
                val n = max(1, ceil(abs(d) * rail.r / ARC_STEP).toInt())
                for (k in 1 until n) points += rail.c + Vec2.fromAngle(a0 + d * k / n) * rail.r
            }
            points += b
        }

        fun move(pen: Vec2) {
            val cur = railOf(on) ?: return
            val q = cur.project(pen) ?: return
            // a meeting on this rail whose line (through the piece's dot and the meeting) the pen just crossed, near the meeting
            for (j in joints()) {
                val other = when (on) { j.from -> j.to; j.to -> j.from; else -> continue }
                val next = railOf(other) ?: continue
                val dot = byId(j.from)?.centre?.value ?: continue
                val dir = (j.at - dot).normalized()
                if (dir == Vec2.Zero) continue
                fun side(v: Vec2) = dir.x * (v.y - j.at.y) - dir.y * (v.x - j.at.x)
                val s0 = side(last); val s1 = side(q)
                if (cur.near(last, j.at) && cur.near(q, j.at) && s0 != 0f && s1 != 0f && (s0 > 0f) != (s1 > 0f)) {
                    along(cur, last, j.at)
                    on = other
                    path += other
                    last = j.at
                    val q2 = next.project(pen) ?: return
                    along(next, last, q2)
                    last = q2
                    nib()
                    return
                }
            }
            along(cur, last, q)
            last = q
            nib()
        }

        /** The triangle of the piece the pen is on is the drawing point: it goes round with the pen. */
        private fun nib() {
            val p = byId(on) ?: return
            val d = last - p.centre.value
            if (d.length() > 1e-3f) p.arm.angle = d.angle()
        }
    }

    companion object {
        /** The id that stands for the apparatus's own rail in joints and rides. */
        const val HOST = 0
        /** A new piece's reach, dp. */
        const val DEFAULT_RADIUS = 72f
        /** The shortest a piece's reach can be, dp. */
        const val MIN_RADIUS = 16f
        const val DOT_RADIUS = 7f
        const val TRIANGLE_LENGTH = 20f
        const val TRIANGLE_HALF_BASE = 8f
        const val HIT_SLOP = 10f
        /** How close the pen must come down to a rail to ride it, dp. */
        const val RAIL_REACH = 14f
        /** How close two tips must come to click together, dp. */
        const val JOIN_REACH = 18f
        /** Spacing of the points along a ridden arc, dp. */
        const val ARC_STEP = 1.5f
    }
}
