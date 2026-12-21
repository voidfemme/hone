package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/*
 * Chained pivots (voidfemme, 12/20): small pieces that live in the tray, each a red dot and a
 * triangle. The dot is a compass point and the triangle's tip says how far the compass reaches,
 * so every piece on the page carries a circle, its rail. Line one piece's triangle up on
 * another's rail and the two join: the triangle's tip sits where the line through both dots
 * crosses the other rail, so the two circles touch there and share a tangent. Run the pen along
 * a rail and it rides it; where it crosses a joint's meeting line (the line through both dots)
 * it is handed to the next rail, so one stroke draws a compound curve with smooth joints.
 *
 * Everything is in dp, in the host's view coordinates. Pure Kotlin: no Android here.
 */

/** One piece: a red dot (the centre) and a triangle whose tip lies on its circle. */
class ChainPivot internal constructor(val id: Int, at: Vec2, angle: Float, length: Float) {
    /** The dot. Carried with a little lag, like the apparatus's own pivot. */
    val centre = Vec2Follower(at)
    /** Where the triangle's tip is drawn: it slides after the exact tip (a joint clicking in). */
    val shownTip = Vec2Follower(at + Vec2.fromAngle(angle) * length)
    internal var freeAngle = angle
    internal var freeLength = length
    /** The piece whose rail this one's tip sits on, or null while it's free. */
    var joinedTo: Int? = null
        internal set
    /** Which of the two crossings of the dots' line with that rail: +1 the one toward this dot, -1 the far one. */
    var side = 1
        internal set
}

class PivotChain {

    private val list = ArrayList<ChainPivot>()
    private var nextId = 1
    val pivots: List<ChainPivot> get() = list

    fun byId(id: Int?): ChainPivot? = if (id == null) null else list.firstOrNull { it.id == id }

    /** A new piece with its dot at [at] and its triangle pointing [angle] (radians), [length] out. */
    fun add(at: Vec2, angle: Float = HALF_PI_F, length: Float = DEFAULT_RADIUS): ChainPivot =
        ChainPivot(nextId++, at, angle, max(MIN_RADIUS, length)).also { list += it }

    /** Takes a piece away (back to the tray). Pieces joined to it keep their tips where they are, free. */
    fun remove(id: Int) {
        val gone = byId(id) ?: return
        for (p in list) if (p.joinedTo == id) free(p)
        list.remove(gone)
    }

    fun clear() { list.clear() }

    // ------------------------------------------------------------------
    // Geometry: radius and tip, derived through the joints
    // ------------------------------------------------------------------

    private fun c(p: ChainPivot, target: Boolean) = if (target) p.centre.target else p.centre.value

    /** How far [p]'s compass reaches: its circle's radius. */
    fun radius(p: ChainPivot, target: Boolean = false): Float = tipAndRadius(p, target, 0).second

    /** Where [p]'s triangle's tip is: on its own circle and, when joined, on the other's too. */
    fun tip(p: ChainPivot, target: Boolean = false): Vec2 = tipAndRadius(p, target, 0).first

    fun centre(p: ChainPivot, target: Boolean = false): Vec2 = c(p, target)

    private fun freeTip(p: ChainPivot, target: Boolean) = c(p, target) + Vec2.fromAngle(p.freeAngle) * p.freeLength

    private fun tipAndRadius(p: ChainPivot, target: Boolean, depth: Int): Pair<Vec2, Float> {
        val to = byId(p.joinedTo)
        if (to != null && depth <= list.size) {
            val ct = c(to, target)
            val cp = c(p, target)
            val u = (cp - ct).normalized()
            if (u != Vec2.Zero) {
                val rt = tipAndRadius(to, target, depth + 1).second
                val at = ct + u * (p.side * rt)
                val r = at.distanceTo(cp)
                if (r >= MIN_RADIUS * 0.25f) return at to r
            }
        }
        return freeTip(p, target) to p.freeLength
    }

    /** Lets go of a joint: the tip stays where it is now, free. */
    private fun free(p: ChainPivot) {
        if (p.joinedTo == null) return
        val (t, r) = tipAndRadius(p, true, 0)
        p.freeAngle = (t - p.centre.target).angle()
        p.freeLength = max(MIN_RADIUS, r)
        p.joinedTo = null
    }

    /** Whether [p] may join [to]'s rail: not itself, and not something that already hangs off [p]. */
    fun canJoin(p: ChainPivot, to: ChainPivot): Boolean {
        if (p === to) return false
        var at: ChainPivot? = to
        var n = 0
        while (at != null && n++ <= list.size) {
            if (at === p) return false
            at = byId(at.joinedTo)
        }
        return true
    }

    /** A meeting point: [from]'s tip on [to]'s rail. Both rails pass through [at] and share a tangent there. */
    data class Joint(val from: Int, val to: Int, val at: Vec2)

    fun joints(target: Boolean = false): List<Joint> = list.mapNotNull { p ->
        val to = byId(p.joinedTo) ?: return@mapNotNull null
        Joint(p.id, to.id, tip(p, target))
    }

    // ------------------------------------------------------------------
    // The triangle (drawn shape and hits)
    // ------------------------------------------------------------------

    /** The triangle's three corners: tip, then the base, which faces the dot. */
    fun triangle(p: ChainPivot, tipAt: Vec2 = p.shownTip.value): List<Vec2> {
        val d = (tipAt - p.centre.value).normalized().let { if (it == Vec2.Zero) Vec2(0f, 1f) else it }
        val len = min(TRIANGLE_LENGTH, tipAt.distanceTo(p.centre.value) * 0.7f).coerceAtLeast(4f)
        val half = len * TRIANGLE_HALF_BASE / TRIANGLE_LENGTH
        val base = tipAt - d * len
        val n = d.perpendicular()
        return listOf(tipAt, base + n * half, base - n * half)
    }

    enum class Part { DOT, TRIANGLE }

    /** The piece and part under [at] (dot first, topmost piece first), or null. */
    fun hit(at: Vec2, slop: Float = HIT_SLOP): Pair<ChainPivot, Part>? {
        for (p in list.asReversed()) if (at.distanceTo(p.centre.value) <= DOT_RADIUS + slop) return p to Part.DOT
        for (p in list.asReversed()) if (distanceToPolygon(triangle(p), at) <= slop * 0.6f) return p to Part.TRIANGLE
        return null
    }

    /** The rail nearest [at] within [reach], or null. */
    fun railAt(at: Vec2, reach: Float = RAIL_REACH): ChainPivot? =
        list.map { it to abs(at.distanceTo(it.centre.value) - radius(it)) }
            .filter { it.second <= reach }
            .minByOrNull { it.second }?.first

    // ------------------------------------------------------------------
    // Carrying pieces
    // ------------------------------------------------------------------

    /** A finger (or the pen) on a piece: [move] it, then [end]. */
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

    fun beginDrag(at: Vec2, slop: Float = HIT_SLOP): Drag? = hit(at, slop)?.let { (p, part) ->
        // the piece in hand comes to the top
        list.remove(p); list += p
        Drag(p, part, at)
    }

    /**
     * Points [p]'s triangle at [want] (its dot stays put). Near another rail's meeting point
     * (where the line through the two dots crosses that rail) the tip clicks onto it and the
     * two pieces join; anywhere else the tip just follows. Returns the piece it joined, or null.
     */
    fun aim(p: ChainPivot, want: Vec2): ChainPivot? {
        p.joinedTo = null
        val cp = p.centre.target
        var best: Triple<ChainPivot, Int, Float>? = null
        for (t in list) {
            if (!canJoin(p, t)) continue
            val ct = t.centre.target
            val u = (cp - ct).normalized()
            if (u == Vec2.Zero) continue
            val rt = radius(t, true)
            for (s in intArrayOf(1, -1)) {
                val at = ct + u * (s * rt)
                if (at.distanceTo(cp) < MIN_RADIUS * 0.5f) continue
                val d = at.distanceTo(want)
                if (d <= JOIN_REACH && (best == null || d < best.third)) best = Triple(t, s, d)
            }
        }
        if (best != null) {
            p.joinedTo = best.first.id
            p.side = best.second
            return best.first
        }
        p.freeAngle = (want - cp).let { if (it.length() < 1e-3f) Vec2.fromAngle(p.freeAngle) else it }.angle()
        p.freeLength = max(MIN_RADIUS, want.distanceTo(cp))
        return null
    }

    // ------------------------------------------------------------------
    // Physics
    // ------------------------------------------------------------------

    fun step(dt: Float = ApparatusConfig.STEP_SECONDS) {
        for (p in list) p.centre.step(dt, ApparatusConfig.FOLLOW_OMEGA, ApparatusConfig.FOLLOW_ZETA)
        for (p in list) {
            p.shownTip.target = tip(p)
            p.shownTip.step(dt, ApparatusConfig.FOLLOW_OMEGA, ApparatusConfig.FOLLOW_ZETA)
        }
    }

    /** Puts every piece exactly where it's going (no glide): for tests and for a restored layout. */
    fun settleNow() {
        for (p in list) p.centre.snap(p.centre.target)
        for (p in list) p.shownTip.snap(tip(p))
    }

    fun atRest(eps: Float = 0.02f): Boolean = list.all {
        it.centre.value.distanceTo(it.centre.target) < eps && it.centre.velocity.length() < eps &&
            it.shownTip.value.distanceTo(tip(it)) < eps && it.shownTip.velocity.length() < eps
    }

    // ------------------------------------------------------------------
    // The pen riding the rails
    // ------------------------------------------------------------------

    /**
     * The pen on [at], within reach of a rail: a ride along it, or null. Each [Ride.move] adds the
     * line's points to [Ride.points]; crossing a joint's meeting line near the joint hands the pen
     * to the other rail, there and then, so the line carries on with no corner.
     */
    fun startRide(at: Vec2, reach: Float = RAIL_REACH): Ride? = railAt(at, reach)?.let { Ride(it.id, at) }

    inner class Ride internal constructor(start: Int, pen: Vec2) {
        /** The rail the pen is on now. */
        var on: Int = start
            private set
        /** Rails the pen has been handed to, in order (the first is where it started). */
        val path = arrayListOf(start)
        val points = ArrayList<Vec2>()
        private var last: Vec2

        init {
            last = project(byId(start)!!, pen) ?: pen
            points += last
        }

        private fun project(p: ChainPivot, pen: Vec2): Vec2? {
            val c = p.centre.value
            val u = (pen - c).normalized()
            if (u == Vec2.Zero) return null
            return c + u * radius(p)
        }

        /** The arc on [p]'s circle from [a] to [b], the short way, a point every [ARC_STEP] dp ([a] left out). */
        private fun arc(p: ChainPivot, a: Vec2, b: Vec2) {
            val c = p.centre.value
            val r = radius(p)
            val a0 = (a - c).angle()
            val d = angleDelta(a0, (b - c).angle())
            val n = max(1, ceil(abs(d) * r / ARC_STEP).toInt())
            for (k in 1 until n) points += c + Vec2.fromAngle(a0 + d * k / n) * r
            points += b
        }

        fun move(pen: Vec2) {
            val cur = byId(on) ?: return
            val q = project(cur, pen) ?: return
            val cc = cur.centre.value
            // a joint on this rail whose meeting line the pen just crossed (on the joint's own side of the circle)
            for (j in joints()) {
                val other = when (on) { j.from -> j.to; j.to -> j.from; else -> continue }
                val next = byId(other) ?: continue
                val dir = (j.at - cc).normalized()
                if (dir == Vec2.Zero) continue
                fun side(v: Vec2) = dir.x * (v.y - j.at.y) - dir.y * (v.x - j.at.x)
                fun near(v: Vec2) = (v - cc).dot(j.at - cc) > 0f
                val s0 = side(last); val s1 = side(q)
                if (near(last) && near(q) && s0 != 0f && s1 != 0f && (s0 > 0f) != (s1 > 0f)) {
                    arc(cur, last, j.at)
                    on = other
                    path += other
                    last = j.at
                    val q2 = project(next, pen) ?: return
                    arc(next, last, q2)
                    last = q2
                    return
                }
            }
            arc(cur, last, q)
            last = q
        }
    }

    companion object {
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
        /** How close a tip must come to a meeting point to click onto it, dp. */
        const val JOIN_REACH = 18f
        /** Spacing of the points along a ridden arc, dp. */
        const val ARC_STEP = 1.5f
    }
}
