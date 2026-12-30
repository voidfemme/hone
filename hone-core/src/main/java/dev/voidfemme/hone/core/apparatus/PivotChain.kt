package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sign
import kotlin.math.sin

/*
 * Chained pivots: small pieces that live in storage, each a red dot and a
 * triangle. The dot is a compass point and the triangle's tip says how far the compass reaches,
 * so every piece on the page carries a circle, its rail.
 *
 * Joining is tip to tip: triangle tips are magnetic to each other. Drag one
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
 * Linking is tip to dot: a triangle's tip on another piece's red dot clicks on, and
 * from then on the two are one point. What the linked pieces do is up to the last one's arrow:
 *  - out, they turn as gears. The pen goes round the first piece's circle (the lead), every later
 *    arm turns by itself at its own [Speed], measured against the page, and the last tip draws.
 *    The pen can take any later arrow by its tip instead, and pull the chain round by that;
 *  - folded into its dot, the dots are pins for a loop of string ([StringLoop]) that holds the pen.
 * The apparatus's tip can lead gears the same way, and its red dot can be the last pin.
 * A piece is linked or meets tip to tip, never both: a linked piece moves while you draw.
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
    /** Which side of its parent's rail this dot was on when last looked at ([PivotChain.turnThrough]), or null. */
    internal var beyond: Boolean? = null

    /** The piece whose dot this one's tip is on ([PivotChain.HOST]: the apparatus's red dot), or null. */
    var next: Int? = null
        internal set
    /** Turns for each turn of the lead, while an earlier piece's tip is on this dot. */
    var speed: Speed = Speed.ONE
        internal set
    /** Turning against the lead. A new link starts that way: at speed 1 it draws an ellipse at once. */
    var reverse = true
        internal set
    /** The arrow is pushed into the dot: the piece is only a pin. */
    var folded = false
        internal set
    /** A whole chain folded into this one piece (an experiment, see [Machine]), and how far the lead has turned it; null: a plain pivot. */
    var machine: Machine? = null
        internal set
    internal var phase = 0.0
    /** The piece whose dot this one's dot sits on (an experiment): another arm from the same place. Null: its dot is its own. */
    var stem: Int? = null
        internal set
    /** Among rods: the piece whose rod this one's arrow is fixed to, or null. */
    var hold: Int? = null
        internal set
    /** The first piece round a string: the loop's length, or null while it is loose. */
    var loop: Double? = null
        internal set
    /** The first piece round a string (an experiment, see [StringRails]): the piece whose circle the string's curve rests on, where round that circle, and whether from inside the curve. Null: the string has a length of its own. */
    var rim: Int? = null
        internal set
    internal var rimAt = 0.0
    internal var rimIn = false
    /** The apparatus that this piece is (an experiment, see [Guest]); null: a pivot. */
    var guest: Guest? = null
        internal set
    /** The shortest its arrow can be, dp. */
    internal val least get() = guest?.least ?: PivotChain.MIN_RADIUS
    /** Its red dot's radius, dp. */
    val dot get() = guest?.dot ?: PivotChain.DOT_RADIUS
    /** Where the free tip stays while the dot is still on its way to its new place ([moveJoint]). */
    internal var stays: Vec2? = null
    /** The last piece of a linked chain (an experiment, see [lean]): the rail its tip is on, where what the chain draws touches it. Null: none. */
    var touch: Int? = null
        internal set
    /** How far the triangle is tipped from pointing outward (an experiment, see [Coil]), and how far it shows. */
    var tilt = 0f
        internal set
    internal var tiltShown = 0f
    /** Its arrow is inside out ([PivotChain.small]): the triangle lies on the far side of its tip and points back at the dot. And how far it shows so, 0 to 1. */
    var inside = false
        internal set
    internal var insideShown = 0f
    /** Where that is, and the place the chain turns about there. On a spiral ([seat]): where it meets that, seen from its dot. */
    internal var spot = Vec2.Zero
    internal var pole = Vec2.Zero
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
        /** Where a pen that was at [from], on the rail, is when it goes to [q]. */
        open fun follow(from: Vec2, q: Vec2): Vec2? = project(q)
        /** Whether [q] (on the rail) is on the same part of the rail as [at]: a circle's line through its centre crosses it twice. */
        abstract fun near(q: Vec2, at: Vec2): Boolean
        /** Which side of the rail [q] is on: outside a circle or in it, one side of a line or the other. */
        abstract fun beyond(q: Vec2): Boolean
        /** How many tangent meetings a dot has with it: a circle two, a line one. */
        abstract val sides: IntArray

        data class Circle(val c: Vec2, val r: Float, override val mark: Vec2? = null) : Rail() {
            override fun meet(from: Vec2, side: Int): Vec2? {
                // right on the middle every way out is as good: the circles are then the same one
                val u = (from - c).normalized().let { if (it == Vec2.Zero) Vec2(1f, 0f) else it }
                return c + u * (side * r)
            }
            override fun beyond(q: Vec2) = q.distanceTo(c) > r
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
            override fun beyond(q: Vec2) = u.x * (q.y - a.y) - u.y * (q.x - a.x) > 0f
            override fun distance(q: Vec2) = project(q)?.distanceTo(q) ?: q.distanceTo(a)
            override fun near(q: Vec2, at: Vec2) = true
            override val sides get() = intArrayOf(1)
        }
    }

    /**
     * Circles smaller than the triangle that draws them (an experiment; voidfemme, 12/30): once an arrow this short is let go,
     * its triangle goes to the far side of its tip, where there is room to hold it, and the tip can go on in to the dot.
     */
    var small = false
        set(value) { field = value; if (!value) for (p in list) if (p.parent == null) p.freeLength = max(p.least, p.freeLength) }
    private val shortest get() = if (small) SHORTEST else MIN_RADIUS
    /** A place on the page that a dot or a tip carried there settles on ([PageMark]), or null. */
    var aims: ((Vec2) -> Vec2?)? = null
    /** The piece whose arrow is in a hand: its triangle stays on the side it was taken by. */
    var inHand: ChainPivot? = null
    private fun turnsInside(p: ChainPivot) = small && p.guest == null && p.machine == null && p.next == null && !p.folded && !leans(p) && radius(p, true) < INSIDE
    private fun sideOf(p: ChainPivot) { if (p !== inHand || !small) p.inside = turnsInside(p) }

    /** The gray speed ring clicks into the simple ratios; off with the rest of the snapping. */
    var ringClicks = true

    // Where experiments connect: null until their switch is on, and then all is as it was.
    /** A pulled arrow clicks at other circles' reaches (see [ReachMatch]). */
    var reachMatch: ReachMatch? = null
    /** The apparatus's straight track turns the pivots on it, as a rack turns a pinion. */
    var racks = false
    /** Several dots may sit on one place, so one tip drives several arms. */
    var branches = false
    /** The lines on the page, as rails a tip can meet and the pen can ride; null: they are only lines. */
    var tracks: Tracks? = null
        set(value) { if (value == null) for (p in list) if (p.parent.let { it != null && it < HOST }) unhang(p); if (value == null) for (p in list) { p.rim = null; p.touch = null }; field = value }
    /** A triangle can be tipped, and its circle is then a spiral ([Coil]). */
    var spirals = false
        set(value) { if (!value) for (p in list) if (p.tilt != 0f) tip(p, 0f); field = value }
    /** A tip pulled off a joint takes it apart, whichever kind it is ([PullOff]). */
    var pulls = false
    /** The page moved under the pieces, or a line on it changed. */
    fun tracksMoved() { if (tracks != null) turnThrough() }
    /** Several tips may sit on one dot, and the arms round it are then rods ([Linkage]). */
    var linkages = false
    /** A dot that is carried moves alone, and everything joined to it stays pinned (see [Carry] for all of it at once). */
    var oneJoint = false

    /**
     * The apparatus's rail, or null while it isn't one (folded, the cursor, or plain B). The host
     * sets it every frame; pieces joined to it follow it, and when it goes they stay put, free.
     */
    var host: Rail? = null
        set(value) {
            if (value == null && field != null) for (p in list) if (p.parent == HOST) unhang(p)
            // a different kind of rail: which side of it a dot was on says nothing now
            if (value != null && field != null && value::class != field!!::class) for (p in list) if (p.parent == HOST) p.beyond = null
            field = value
            turnThrough()
            // its tip on a piece's dot carries the piece (and all that is linked after it)
            val q = byId(hostNext) ?: return
            val at = (value as? Rail.Circle)?.mark ?: line()?.mark
            if (at == null) hostNext = null
            else (at - q.centre.target).let { d -> if (d.length() > 1e-4f && riding !== q) carry(tree(q), d, rigid = true) }
            tidy()
        }

    /** The piece whose dot the apparatus's tip is on: the apparatus leads its chain. Null: none. */
    var hostNext: Int? = null
        private set
    private var riding: ChainPivot? = null
    /** The lead of the chain whose joined curve the pen is turning, or null. */
    internal var spinning: Int? = null
        private set
    /** Where the pen has a wound arrow's tip while it draws ([winds]). */
    private var wound: Vec2? = null

    /** The apparatus's red dot, for a pin, or null while it isn't out on the page. The host sets it every frame. */
    var hostDot: Vec2? = null
        set(value) {
            field = value
            val p = list.firstOrNull { it.next == HOST } ?: return
            if (value == null) { unlink(p); return }
            // pulled past what the string allows: it slips loose
            val lead = leadOf(p)
            lead.loop?.let { if (!StringLoop.fits(pins(lead, true), it)) loosen(lead) }
        }

    /** What can be heard and felt ([Cue]). */
    var onCue: ((Cue) -> Unit)? = null
    private fun cue(kind: CueKind, notes: List<Double> = emptyList(), apart: Boolean = false, size: Float = 0f) { onCue?.invoke(Cue(kind, notes, apart, size)) }

    private val list = ArrayList<ChainPivot>()
    private var nextId = 1
    val pivots: List<ChainPivot> get() = list

    fun byId(id: Int?): ChainPivot? = if (id == null) null else list.firstOrNull { it.id == id }

    /** A new piece with its dot at [at] and its triangle pointing [angle] (radians), [length] out. */
    fun add(at: Vec2, angle: Float = HALF_PI_F, length: Float = DEFAULT_RADIUS): ChainPivot =
        ChainPivot(nextId++, at, angle, max(MIN_RADIUS, length)).also { list += it }

    /** Takes a piece away (back to storage). Pieces hanging off it stay where they are, free. */
    fun remove(id: Int) {
        val gone = byId(id) ?: return
        for (p in list) { if (p.parent == id) unhang(p); if (p.rim == id) p.rim = null; if (p.touch == id) p.touch = null }
        // the pieces before it keep their arrows, the ones after it become a chain of their own
        val heir = list.firstOrNull { it.stem == id }
        if (heir != null) {
            // another arm sits on the same dot: that one is now what the tips there are on
            for (p in list) { if (p.next == id) p.next = heir.id; if (p.stem == id && p !== heir) p.stem = heir.id }
            heir.stem = null
            if (hostNext == id) hostNext = heir.id
        }
        if (gone.stem == null) for (p in list.filter { it.next == id }) unlink(p)
        if (hostNext == id) hostNext = null
        if (gone.next != null) unlink(gone)
        list.remove(gone)
        tidy()
    }

    fun clear() { list.clear(); hostNext = null }

    /** An apparatus comes in as a piece, under all the others. */
    internal fun seatGuest(p: ChainPivot) { list.add(0, p) }
    /** The apparatus on the glass leads from piece [id] on. */
    internal fun leadFrom(id: Int?) { hostNext = id; hostArmed = false }

    /** Exactly these pieces, for undo ([restore]). */
    internal fun put(pieces: List<ChainPivot>, host: Int?) {
        list.clear(); list += pieces
        nextId = max(nextId, (pieces.filter { it.id < Guest.FIRST }.maxOfOrNull { it.id } ?: 0) + 1)
        hostNext = host; hostArmed = false; strings.clear()
    }

    // ------------------------------------------------------------------
    // Geometry: reach and tips, derived through the joints
    // ------------------------------------------------------------------

    private fun c(p: ChainPivot, target: Boolean) = if (target) p.centre.target else p.centre.value

    fun centre(p: ChainPivot, target: Boolean = false): Vec2 = c(p, target)

    /** Where [p] meets its parent's rail, or null when it hangs off nothing (or the meeting can't be found). */
    private fun meeting(p: ChainPivot, target: Boolean, depth: Int): Vec2? {
        val to = p.parent ?: return null
        if (depth > list.size + 1) return null
        // however small that leaves p's circle: it shrinks to nothing and grows again past its dot
        val rail = railOf(to, target, depth + 1)
        if (rail is Coil) return rail.touching(c(p, target), rail.c + p.spot)
        return rail?.meet(c(p, target), p.side)
    }

    /**
     * Resizing or moving one piece can bring its rail over the dot of a piece that hangs off it.
     * That piece's reach goes down to nothing and comes out the other side (its circle was beside
     * the rail, and is then inside it), so its arrow turns to face the other way: its tip stays on
     * the meeting instead of jumping across the circle.
     */
    internal fun turnThrough() {
        if (tracks != null) { rest(); if (list.any { it.touch != null }) { lean(); rest() } }
        for (p in list) {
            (p.parent?.takeIf { it < HOST }?.let { tracks?.track(it) })?.let { t -> p.side = t.sideNow(c(p, tracks?.lead(t.id) == null), p.side); p.freeLength = max(shortest, radius(p, true)) }
            byId(p.parent)?.takeIf { leans(it) }?.let { q -> meeting(p, true, 0)?.let { p.spot = it - c(q, true); p.freeLength = max(shortest, radius(p, true)) } }
            // from the far crossing the dots are always on the same side of it
            val rail = p.parent?.let { railOf(it, true) }
            val now = rail?.takeIf { p.side == 1 }?.beyond(c(p, true))
            if (now != null && p.beyond != null && now != p.beyond) p.arm.angle = normalizeAngle(p.arm.angle + PI_F)
            p.beyond = now
        }
    }

    /** How far [p]'s compass reaches: its circle's radius. */
    fun radius(p: ChainPivot, target: Boolean = false): Float = held(p, target)?.distanceTo(c(p, target)) ?: radius(p, target, 0)

    /** The dot [p]'s tip is on, or null. */
    internal fun linkedTip(p: ChainPivot, target: Boolean): Vec2? = when (val n = p.next) {
        null -> null
        HOST -> wound?.takeIf { riding === p } ?: hostDot
        else -> byId(n)?.let { c(it, target) }
    }

    /** Where [p]'s tip is held: by a dot, or where it stays while its own dot is on the way. */
    private fun held(p: ChainPivot, target: Boolean): Vec2? = linkedTip(p, target)
        ?: p.stays?.takeIf { !target && !p.folded && p.parent == null && (c(p, true) + Vec2.fromAngle(p.arm.angle) * p.freeLength).distanceTo(it) < 0.05f }

    /** Which way [p]'s arrow points, radians. */
    fun angle(p: ChainPivot, target: Boolean = false): Float =
        held(p, target)?.let { t -> (t - c(p, target)).takeIf { it.length() > 1e-3f }?.angle() } ?: p.arm.angle

    private fun radius(p: ChainPivot, target: Boolean, depth: Int): Float =
        meeting(p, target, depth)?.distanceTo(c(p, target)) ?: p.freeLength

    /** Where [p]'s triangle has its tip: on its circle. */
    fun tip(p: ChainPivot, target: Boolean = false): Vec2 = held(p, target)
        ?: if (p.folded) c(p, target) + Vec2.fromAngle(p.arm.angle) * NUB
        else c(p, target) + Vec2.fromAngle(p.arm.angle) * radius(p, target)

    /** The rail of piece [id] (or of the apparatus, [HOST]), or null. */
    fun railOf(id: Int, target: Boolean = false): Rail? = railOf(id, target, 0)

    private fun railOf(id: Int, target: Boolean, depth: Int): Rail? {
        if (id == HOST) return host
        if (id < HOST) return tracks?.track(id)
        val p = byId(id) ?: return null
        return coil(p, target) ?: Rail.Circle(c(p, target), radius(p, target, depth))
    }

    /** Any piece is joined to the apparatus, one way or another. */
    val hostTaken: Boolean get() = hostJoined || hostNext != null || list.any { it.next == HOST }
    /** Whether a piece hangs off the apparatus. */
    val hostJoined: Boolean get() = host != null && list.any { it.parent == HOST }

    /** [p] lets go of its parent: its reach stays what it is now. */
    internal fun unhang(p: ChainPivot) {
        if (p.parent == null) return
        p.freeLength = max(shortest, radius(p, true))
        p.parent = null
        p.beyond = null
    }

    /** Undoes [p]'s meeting with its parent. */
    fun part(p: ChainPivot) { if (p.parent != null) { unhang(p); cue(CueKind.PART) } }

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
        // or by way of a string that rests on a circle
        if (list.any { it.touch != null }) return relies(listOf(a), listOf(b))
        if (list.any { it.rim != null }) return leansOn(a, false, b, null)
        return false
    }

    /** A meeting: [from] hangs off [to] (a piece, or the apparatus, [HOST]) at [at]. Both rails pass through [at] and share a tangent there. */
    data class Joint(val from: Int, val to: Int, val at: Vec2, /** What the line across both at [at] goes through, when [from] is no piece with a dot. */ val pole: Vec2? = null)

    fun joints(target: Boolean = false): List<Joint> = list.mapNotNull { p ->
        val to = p.parent ?: return@mapNotNull null
        val at = meeting(p, target, 0) ?: return@mapNotNull null
        Joint(p.id, to, at)
    } + rimJoints(target) + touchJoints()

    // ------------------------------------------------------------------
    // Links: tip on dot
    // ------------------------------------------------------------------

    /** The piece whose tip is on [p]'s dot, or null (none, or the apparatus's: [hostNext]). */
    fun before(p: ChainPivot): ChainPivot? = (p.stem ?: p.id).let { id -> list.firstOrNull { it.next == id } }

    /** Every piece whose dot is where [p]'s is, [p] among them. */
    fun mates(p: ChainPivot): List<ChainPivot> = (p.stem ?: p.id).let { id -> list.filter { it.id == id || it.stem == id } }

    /** [p] and everything carried along by its dot: the arms on the same dot, and all that is linked after them. */
    internal fun tree(p: ChainPivot): List<ChainPivot> {
        if (list.none { it.stem != null }) return from(p)
        val out = LinkedHashSet<ChainPivot>(); val todo = ArrayDeque<ChainPivot>(); todo += p
        while (todo.isNotEmpty()) for (m in mates(todo.removeFirst())) if (out.add(m)) byId(m.next)?.let { todo += it }
        return out.toList()
    }

    /** Every piece joined to [p] by tips on dots, whichever way round. */
    internal fun web(p: ChainPivot): Set<ChainPivot> {
        val out = LinkedHashSet<ChainPivot>(); val todo = ArrayDeque<ChainPivot>(); todo += p
        while (todo.isNotEmpty()) for (m in mates(todo.removeFirst())) if (out.add(m)) {
            byId(m.next)?.let { todo += it }
            list.filterTo(todo) { it.next == (m.stem ?: m.id) }
        }
        return out
    }

    /** Whether [p] is one of a linkage's rods: somewhere among all it is joined to, two tips are on one dot. */
    fun inRods(p: ChainPivot): Boolean {
        val seen = HashSet<Int>()
        if (list.none { it.next != null && !seen.add(it.next!!) }) return false
        val w = web(p); seen.clear()
        return w.any { it.next != null && it.next != HOST && !seen.add(it.next!!) }
    }

    /** One piece of every linkage there is. */
    fun linkagesNow(): List<ChainPivot> { val seen = HashSet<Int>(); return list.filter { p -> p.id !in seen && inRods(p) && web(p).let { w -> w.forEach { seen += it.id }; true } } }

    internal fun reaching(p: ChainPivot) = (p.stem ?: p.id).let { id -> list.filter { it.next == id }.sortedBy { it.id } }
    /** The piece whose rod [p]'s arrow is fixed to: the one chosen, or for an arrow that ends nowhere the first there is. */
    internal fun heldBy(p: ChainPivot): ChainPivot? { val to = reaching(p); return to.firstOrNull { it.id == p.hold } ?: if (p.next == null) to.firstOrNull() else null }

    /** Every arrow fixed to a rod: the dot, and which ways the two of them lie from it. */
    fun braces(): List<Triple<Vec2, Float, Float>> = if (!linkages) emptyList() else list.filter { inRods(it) && !it.folded }.mapNotNull { p -> heldBy(p)?.let { q -> Triple(p.centre.value, angle(p), (q.centre.value - p.centre.value).angle()) } }

    /** A tap on a rod's dot: its arrow is fixed to the next rod that reaches there, or hinges. What it is now, in words. */
    fun turnHold(p: ChainPivot): String {
        val to = reaching(p)
        if (to.isEmpty()) return "No tip reaches this dot, so it stays where it is"
        val k = to.indexOfFirst { it.id == (heldBy(p)?.id ?: -1) }
        p.hold = to.getOrNull(k + 1)?.id ?: if (p.next == null) to[0].id else null
        cue(CueKind.SPIN, listOf(1.0))
        return if (p.hold == null) "It hinges here" else "Fixed at this angle to an arm that reaches this dot"
    }

    /** Arms that shared a dot with one no tip is on any more stand alone again. */
    private fun tidy() { if (!linkages) for (p in list) p.stem?.let { s -> if (byId(s) == null || s != hostNext && list.none { it.next == s }) p.stem = null } }

    /** [p] comes off the dot it shares, a little to the side. */
    fun takeOff(p: ChainPivot) {
        val m = mates(p); if (m.size < 2) return
        if (p.stem == null) { val heir = m.first { it !== p }; for (q in list) { if (q.next == p.id) q.next = heir.id; if (q.stem == p.id && q !== heir) q.stem = heir.id }; heir.stem = null; if (hostNext == p.id) hostNext = heir.id }
        p.stem = null; p.hold = null
        carry(tree(p), Vec2(0f, 48f)); cue(CueKind.PART)
    }

    /** [p] and every piece linked after it, in order. */
    fun from(p: ChainPivot): List<ChainPivot> {
        val out = arrayListOf(p)
        while (out.size <= list.size) out += byId(out.last().next) ?: break
        return out
    }

    /** The first piece of [p]'s chain ([p] itself when nothing points at it). */
    fun leadOf(p: ChainPivot): ChainPivot {
        var at = p
        var n = 0
        while (n++ <= list.size) { if (heldLead(byId(at.stem) ?: at)) break; at = before(at) ?: break }
        return byId(at.stem) ?: at
    }

    /** Whether [p] is linked to anything. */
    fun linked(p: ChainPivot): Boolean = p.next != null || p.id == hostNext || before(p) != null || p.machine != null || p.stem != null || list.any { it.stem == p.id }

    /** Whether [p] meets anything tip to tip. */
    internal fun meets(p: ChainPivot): Boolean = p.parent != null || list.any { it.parent == p.id || it.rim == p.id || it.touch == p.id }

    /** The first piece of every chain of linked pieces. */
    fun leads(): List<ChainPivot> = list.filter { linked(it) && (before(it) == null || heldLead(it)) && it.stem == null && !inRods(it) }

    /**
     * Whether [p] is an apparatus with a foot on a wall and an arrow on its dot. That dot is held to the glass, so
     * nothing before it can turn it: the chain turns from there on. A string goes round it as round any pin.
     */
    fun heldLead(p: ChainPivot): Boolean = p.guest?.walled == true && p.stem == null && !from(p).last().let { it.folded || it.next == HOST } && before(p) != null
    /** Whether [lead]'s arrows end on a dot that is held to the glass: they reach for it, and the pen can't turn them. */
    fun stopped(lead: ChainPivot): Boolean = tree(lead).any { it !== lead && heldLead(it) }

    /** Whether [lead]'s chain holds a string: the last arrow is folded in (or the last dot is the apparatus's own). */
    fun isString(lead: ChainPivot): Boolean = from(lead).last().let { it.folded || it.next == HOST } && lead.id != hostNext && lead.next != null && !winds(lead) && !inRods(lead)

    /** Whether [p] turns by itself: a piece of a gear chain that some tip is on. */
    fun isGear(p: ChainPivot): Boolean = ((p.stem ?: p.id) == hostNext || before(p) != null && !heldLead(byId(p.stem) ?: p)) && !isString(leadOf(p)) && !p.folded && !inRods(p) || winds(p)

    /** The straight track that turns a chain: where the part on it is, which way it runs, and how far there is to go back and on, dp. */
    internal class Rack(val from: Vec2, val u: Vec2, val back: Float, val on: Float)

    private fun line() = if (racks) host as? Rail.Line else null

    /** Whether [p]'s tip is on the red dot of an apparatus between two walls: the carriage pulls its arrow out and turns it, which winds a spiral. */
    fun winds(p: ChainPivot): Boolean = p.next == HOST && !p.folded && before(p) == null && p.id != hostNext && line() != null && hostDot != null

    internal fun rackOf(lead: ChainPivot): Rack? {
        val l = line() ?: return null
        val mark = l.mark ?: return null
        val from = if (lead.id == hostNext) mark else if (winds(lead)) hostDot!! else return null
        val u = (l.b - l.a).normalized()
        val at = (mark - l.a).dot(u)
        return Rack(from, u, at.coerceAtLeast(0f), (l.a.distanceTo(l.b) - at).coerceAtLeast(0f))
    }
    /** Whether a straight track turns [lead]'s chain. */
    fun racked(lead: ChainPivot): Boolean = rackOf(lead) != null

    /** A link, for its red mark: from the piece [from] ([HOST]: the apparatus's tip) to the dot of [to]. */
    data class Link(val from: Int, val to: Int, val a: Vec2, val b: Vec2) { val at get() = (a + b) * 0.5f }

    fun links(target: Boolean = false): List<Link> {
        val out = list.mapNotNullTo(ArrayList()) { p -> linkedTip(p, target)?.let { Link(p.id, p.next!!, c(p, target), it) } }
        byId(hostNext)?.let { q -> ((host as? Rail.Circle)?.c ?: hostDot?.takeIf { line() != null })?.let { out += Link(HOST, q.id, it, c(q, target)) } }
        return out
    }

    /** The link whose red mark is under [at], or null. */
    fun linkAt(at: Vec2, reach: Float = HIT_SLOP): Link? = links().filter { it.at.distanceTo(at) <= reach }.minByOrNull { it.at.distanceTo(at) }

    /** Undoes link [l]: the arrow stays as it was, and so does the dot. */
    fun part(l: Link) {
        if (l.from == HOST) { hostNext = null; hostArmed = false; tidy() } else byId(l.from)?.let { unlink(it) } ?: return
        cue(CueKind.PART)
    }

    private fun unlink(p: ChainPivot) {
        val n = p.next ?: return
        val lead = leadOf(p)
        p.arm.angle = angle(p, true)
        p.freeLength = max(shortest, radius(p, true))
        p.next = null
        lead.loop = null
        byId(n)?.loop = null
        tidy()
    }

    /** Why [p]'s tip can't go on [q]'s dot: "" when it is only not wanted, null when it can. */
    private fun linkRefusal(p: ChainPivot, q: ChainPivot): String? = when {
        q === p || p.next != null -> ""
        meets(p) || meets(q) -> "A pivot that meets another tip to tip can't be linked too. Tap the red line to undo the meeting first"
        // two tips on one dot: rods
        linkages && before(q) != null && web(p).none { it.id == hostNext } && web(q).none { it.id == hostNext || it.next == HOST } && p !in tree(q) -> null
        (q.stem ?: q.id) == hostNext || before(q) != null -> "Another tip is already on that dot"
        leadOf(p).id == hostNext && from(q).last().let { it.folded || it.next == HOST } -> "The apparatus can lead gears, but not a string"
        p in tree(q) -> "That would close the chain into a loop, and then it couldn't turn"
        else -> null
    }

    /** What to tell when [p]'s tip was let go on a dot it can't be linked to, or null. */
    fun refusal(p: ChainPivot): String? {
        if (p.folded || p.next != null) return null
        val t = tip(p, true)
        val q = list.filter { it !== p && it.centre.target.distanceTo(t) <= JOIN_REACH }.minByOrNull { it.centre.target.distanceTo(t) } ?: return null
        return linkRefusal(p, q)?.takeIf { it.isNotEmpty() }
    }

    private fun link(p: ChainPivot, to: Int) {
        // everything already after the dot comes too; a string there starts again with one more pin
        byId(to)?.loop = null
        p.next = byId(to)?.stem ?: to
        leadOf(p).loop = null
        linkCue(leadOf(p))
    }

    private fun linkCue(lead: ChainPivot) = cue(CueKind.CONNECT, if (isString(lead)) emptyList() else chord(lead))

    /** The chain's notes: the lead's own, then each later piece's. */
    fun chord(lead: ChainPivot): List<Double> = listOf(1.0) + gears(lead).map { it.speed.value }

    /** The pieces after the lead: they turn by themselves. */
    private fun gears(lead: ChainPivot) = if (lead.id == hostNext) from(lead) else from(lead).drop(1)

    /** Moves [pieces]' dots by [d]. [rigid]: at once, with whatever carries them, rather than gliding after. */
    internal fun carry(pieces: List<ChainPivot>, d: Vec2, rigid: Boolean = false) {
        for (p in pieces) {
            if (held(p)) continue
            p.centre.target += d
            if (rigid) { p.centre.value += d; p.arm.shown.value += d; p.arm.shown.target += d }
        }
    }

    /**
     * Puts [p]'s dot at [to], with everything linked after it: the arrow of the piece before it
     * stretches and swings to follow. Pins stop where the string would go flat.
     */
    fun moveDot(p: ChainPivot, to: Vec2) {
        if (held(p)) return
        if (oneJoint) { moveJoint(p, to); return }
        val d = to - p.centre.target
        val moving = tree(p)
        val lead = leadOf(p)
        val length = lead.loop
        // an arrow can't be shorter than its shortest
        val back = before(p)?.centre?.target; val least = before(p)?.least ?: MIN_RADIUS
        fun ok(k: Float): Boolean {
            if (back != null) {
                val was = p.centre.target.distanceTo(back); val now = (p.centre.target + d * k).distanceTo(back)
                if (now < least && now < was) return false
            }
            if (length == null) return true
            val pins = pins(lead, true)
            val moved = moving.mapTo(HashSet()) { it.centre.target }
            return StringLoop.fits(pins.map { if (it in moved) it + d * k else it }, length)
        }
        if (ok(1f)) { carry(moving, d); turnThrough(); return }
        var lo = 0f; var hi = 1f
        repeat(16) { val m = (lo + hi) / 2; if (ok(m)) lo = m else hi = m }
        carry(moving, d * lo)
        turnThrough()
    }

    /** [p]'s speed set outright: typed ([Speed.parse]), so it never clicks into a ratio. */
    fun setSpeed(p: ChainPivot, typed: Speed.Typed) {
        p.speed = typed.speed
        typed.reverse?.let { p.reverse = it }
        cue(CueKind.SPEED, chord(leadOf(p)))
    }

    /** Turns [p] the other way. */
    fun flip(p: ChainPivot) {
        p.reverse = !p.reverse
        // the lead's note then the pivot's, or the other way about: the order says which way
        cue(CueKind.SPIN, if (p.reverse) listOf(1.0, p.speed.value) else listOf(p.speed.value, 1.0), apart = true)
    }

    /** Whether [p]'s dot is held to the glass: an apparatus with a foot on a wall has it. Only a hand on that apparatus moves it. */
    internal fun held(p: ChainPivot) = !placing && mates(p).any { it.guest?.walled == true }
    private var placing = false
    /** An apparatus on a wall has its dot at [to]: exactly there, whatever the arrows have to do for it. */
    internal fun placeHeld(p: ChainPivot, to: Vec2) {
        placing = true
        try { moveDot(p, to) } finally { placing = false }
        val d = to - p.centre.target
        if (d.length() > 1e-5f) { for (m in mates(p)) m.centre.target += d; turnThrough() }
    }
    /** [p] is what the others on its dot sit on, rather than one of them. */
    internal fun seatFirst(p: ChainPivot) {
        val was = p.stem ?: return
        for (q in list) { if (q.next == was) q.next = p.id; if (q.stem == was && q !== p) q.stem = p.id }
        byId(was)?.stem = p.id; p.stem = null
        if (hostNext == was) hostNext = p.id
    }

    /** The gray ring's radius: the arrow's length over the speed. */
    fun ring(p: ChainPivot, target: Boolean = false): Float = (radius(p, target) / p.speed.value).toFloat()

    /** Where [p]'s number sits: beside its dot, in the widest gap between the arrows there. */
    fun numberAt(p: ChainPivot): Vec2 {
        val at = p.centre.value
        val busy = arrayListOf(angle(p))
        before(p)?.let { busy += (it.centre.value - at).angle() }
        // beside the numbers of the arms that share its dot, not on them
        for (m in mates(p)) if (m !== p) { busy += angle(m); if (m.id < p.id) busy += (numberAt(m) - at).angle() }
        if (p.id == hostNext) (host as? Rail.Circle)?.let { busy += (it.c - at).angle() }
        // between an apparatus's legs there is only up and down
        p.guest?.let { g ->
            val b = listOf(-HALF_PI_F, HALF_PI_F, -HALF_PI_F - 0.4f, -HALF_PI_F + 0.4f, HALF_PI_F - 0.4f, HALF_PI_F + 0.4f).map { g.axis + it }.maxByOrNull { a -> busy.minOf { abs(angleDelta(it, a)) } }!!
            return at + Vec2.fromAngle(b) * (g.dot + 18f)
        }
        val a = (0 until 8).map { it * TAU_F / 8 }.maxByOrNull { a -> busy.minOf { abs(angleDelta(it, a)) } }!!
        // just outside the ring when the ring would run through it
        val r = ring(p)
        return at + Vec2.fromAngle(a) * (if (abs(r - NUMBER_OUT) < NUMBER_ROOM) r + NUMBER_ROOM else NUMBER_OUT)
    }

    // ------------------------------------------------------------------
    // The string
    // ------------------------------------------------------------------

    /** The dots the string goes round. */
    fun pins(lead: ChainPivot, target: Boolean = false): List<Vec2> {
        val all = from(lead)
        val out = all.mapTo(ArrayList()) { c(it, target) }
        if (all.last().next == HOST) hostDot?.let { out += it }
        return out
    }

    /** The string round [lead]'s chain, or null while it is loose (or there is none). */
    fun string(lead: ChainPivot): StringLoop? {
        val l = lead.loop ?: return null
        val pins = pins(lead)
        val had = strings[lead.id]?.takeIf { it.length == l }
        had?.takeIf { it.pins == pins }?.let { return it }
        had?.carried(pins)?.takeIf { isString(lead) }?.let { strings[lead.id] = it; return it }
        return StringLoop(pins, l).takeIf { isString(lead) && it.taut }?.also { strings[lead.id] = it }
    }
    /** The last one worked out for each chain: its outline is used again until a pin moves. */
    private val strings = HashMap<Int, StringLoop>()

    /** The chain whose string is under [at], or null. */
    fun stringAt(at: Vec2, reach: Float = HIT_SLOP): ChainPivot? =
        leads().mapNotNull { l -> string(l)?.let { l to it.distance(at) } }.filter { it.second <= reach }.minByOrNull { it.second }?.first

    /** The string goes loose: the pen's next touch sets its length. */
    fun loosen(lead: ChainPivot) {
        if (lead.loop == null) return
        lead.loop = null; lead.rim = null
        cue(CueKind.LOOSE)
        if (tracks != null) rest()
    }

    // ------------------------------------------------------------------
    // The triangles (drawn shape and hits)
    // ------------------------------------------------------------------

    /** The triangle's three corners: tip, then the base, which faces the dot. */
    fun triangle(p: ChainPivot, tipAt: Vec2 = p.arm.shown.value): List<Vec2> {
        val out = (tipAt - p.centre.value).normalized().let { if (it == Vec2.Zero) Vec2(0f, 1f) else it }
        val d = if (p.tiltShown == 0f) out else out.rotate(p.tiltShown)
        // folded in, only the tip shows past the dot's edge
        if (p.folded && p.next == null) {
            val n = d.perpendicular() * NUB_HALF
            val base = p.centre.value + d * (DOT_RADIUS + 1f)
            return listOf(tipAt, base + n, base - n)
        }
        val short = minOf(TRIANGLE_LENGTH, tipAt.distanceTo(p.centre.value) * 0.7f).coerceAtLeast(4f)
        // turning inside out, its base slides out through its tip
        val len = if (p.insideShown == 0f) short else lerp(short, -TRIANGLE_LENGTH, p.insideShown)
        val half = abs(len) * TRIANGLE_HALF_BASE / TRIANGLE_LENGTH
        val base = tipAt - d * len
        val n = d.perpendicular()
        return listOf(tipAt, base + n * half, base - n * half)
    }

    enum class Part { DOT, TRIANGLE, RING }

    data class Hit(val piece: ChainPivot, val part: Part)

    /** The piece and part under [at] (dots first, topmost piece first), or null. */
    fun hit(at: Vec2, slop: Float = HIT_SLOP): Hit? {
        // a folded arrow's tip shows at its dot's edge: pressed there, past the dot, it's the arrow
        for (p in list.asReversed()) if (p.folded && p.guest == null && at.distanceTo(p.centre.value) > DOT_RADIUS + 2f &&
            distanceToPolygon(triangle(p), at) <= slop * 0.6f) return Hit(p, Part.TRIANGLE)
        // and one inside out lies right beside its dot, or over it
        insideUnder(at, slop * 0.6f)?.let { return Hit(it, Part.TRIANGLE) }
        // so is an arrow whose tip is on a dot, where it can be pulled off
        if (pulls) for (p in list.asReversed()) if (p.next != null && p.guest == null && list.none { at.distanceTo(it.centre.value) <= DOT_RADIUS + 2f } &&
            distanceToPolygon(triangle(p), at) <= 2f) return Hit(p, Part.TRIANGLE)
        // (an apparatus is taken hold of by its own dot and arrow)
        for (p in list.asReversed()) if (p.guest == null && at.distanceTo(p.centre.value) <= DOT_RADIUS + slop) return Hit(p, Part.DOT)
        for (p in list.asReversed()) if (p.guest == null && distanceToPolygon(triangle(p), at) <= slop * 0.6f) return Hit(p, Part.TRIANGLE)
        return list.filter { isGear(it) }.map { it to abs(at.distanceTo(it.centre.value) - ring(it)) }
            .filter { it.second <= slop }.minByOrNull { it.second }?.let { Hit(it.first, Part.RING) }
    }

    /** The piece whose arrow is inside out and under [at], past its dot, or null. */
    fun insideUnder(at: Vec2, slop: Float = HIT_SLOP): ChainPivot? =
        if (!small) null else list.lastOrNull { it.inside && at.distanceTo(it.centre.value) > DOT_RADIUS && distanceToPolygon(triangle(it), at) <= slop }
    /** The pen on such an arrow turns it from there, further out than the line it draws: the smaller the circle, the finer the hand on it. */
    fun rideInside(at: Vec2): Ride? = insideUnder(at)?.takeIf { !linked(it) }?.let { Ride(it.id, at) }

    /** Whether the pen at [at] is nearer a rail than to [dot]'s edge, so it draws there rather than carrying the dot. */
    fun railBeats(dot: ChainPivot, at: Vec2): Boolean {
        val edge = at.distanceTo(dot.centre.value) - DOT_RADIUS
        return edge > PEN_ON_DOT && railAt(at)?.let { railOf(it)!!.distance(at) < edge } == true
    }

    /** Whether something meets rail [id]. */
    private fun joined(id: Int) = list.any { it.parent == id || it.touch == id || it.touch != null && tracks?.curve(leadOf(it).id) == id || it.rim != null && tracks?.loop(it.id)?.id == id }

    /** The rail nearest [at] within [reach] (a piece's id, or [HOST] for the apparatus once a piece hangs off it), or null. */
    fun railAt(at: Vec2, reach: Float = RAIL_REACH): Int? {
        // linked pieces have their own ways to draw (startRide), and a pin has no circle
        val ids = list.filter { !it.folded && !linked(it) && (it.guest == null || meets(it)) }.map { it.id } + (if (hostJoined) listOf(HOST) else emptyList()) +
            (tracks?.let { t -> t.near(at, reach).filter { l -> l.open || joined(l.id) }.map { it.id } } ?: emptyList())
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
            // a folded arrow is pulled out by the finger itself
            Part.TRIANGLE -> if (piece.folded) Vec2.Zero else tip(piece, true) - grab
            Part.RING -> Vec2.Zero
        }
        /** Taken inside out: how much further from the dot than the tip the hand is. */
        private val beyondTip = if (part == Part.TRIANGLE && piece.inside) grab.distanceTo(piece.centre.target) - radius(piece, true) else null
        init { if (part == Part.TRIANGLE) inHand = piece }
        /** How far inside or outside the ring it was taken hold of. */
        private val ringOffset = if (part == Part.RING) ring(piece, true) - grab.distanceTo(piece.centre.target) else 0f
        /** Ends that were already together when this drag began: they click on only after they have been apart. */
        private val close = HashSet<Int>().apply {
            if (part == Part.TRIANGLE) tip(piece, true).let { t -> list.filterTo(ArrayList()) { it !== piece && it.centre.target.distanceTo(t) <= JOIN_REACH }.mapTo(this) { it.id } }
            if (part == Part.TRIANGLE && hostDot?.let { it.distanceTo(tip(piece, true)) <= JOIN_REACH } == true) add(HOST)
        }
        private val sat = HashSet<Int>().apply { if (part == Part.DOT) list.filterTo(ArrayList()) { it !== piece && it.centre.target.distanceTo(piece.centre.target) <= JOIN_REACH }.mapTo(this) { it.id } }
        /** This drag put the dot on another's. */
        private var seated = false
        /** Carried onto a dot with a tip on it (or, for rods, any linked dot), the dot clicks on: another arm from there. True when that is all there is to do. */
        private fun seat(want: Vec2): Boolean {
            val p = piece
            if (p.stem != null) {
                // it holds on until it is pulled well away, and then only this one comes off
                if (want.distanceTo(p.centre.target) <= JOIN_REACH * LET_GO) return true
                sat += mates(p).map { it.id }; p.stem = null; p.hold = null; seated = false; cue(CueKind.PART)
                return false
            }
            if (before(p) != null || p.id == hostNext || meets(p) || mates(p).size > 1 || isString(leadOf(p))) return false
            for (q in list) if (q.centre.target.distanceTo(want) > JOIN_REACH) sat -= q.id
            val mine = tree(p)
            val q = list.filter { it.stem == null && it.id !in sat && it !in mine && !meets(it) && it.centre.target.distanceTo(want) <= JOIN_REACH &&
                (before(it) != null || it.id == hostNext || linkages && linked(it) && it.machine == null) && !isString(leadOf(it)) }.minByOrNull { it.centre.target.distanceTo(want) } ?: return false
            if (oneJoint) moveJoint(p, q.centre.target) else carry(mine, q.centre.target - p.centre.target)
            p.stem = q.id; seated = true
            cue(CueKind.CONNECT, if (isGear(p)) listOf(1.0, p.speed.value) else emptyList())
            return true
        }
        /** A link this drag made: pulled well off it again, it lets go. */
        private var made = false
        /** The meeting the tip sat on when this drag began, until it is clear what the hand does with it. */
        private var pulling = if (pulls && part == Part.TRIANGLE) meetingUnderTip(piece)?.let { PullOff(this@PivotChain, piece, it) } else null

        fun move(at: Vec2) {
            val want = at + offset
            when (part) {
                Part.DOT -> {
                    // the apparatus stays where it is: pulling the dot off its tip unlinks them
                    if (hostNext == piece.id) {
                        if (want.distanceTo(piece.centre.target) <= JOIN_REACH * LET_GO) return
                        hostNext = null; hostArmed = false
                        tidy()
                        cue(CueKind.PART)
                    }
                    if ((branches || linkages) && seat(want)) return
                    moveDot(piece, aims?.invoke(want) ?: want)
                }
                Part.TRIANGLE -> if (beyondTip == null) arrow(want) else {
                    // the hand goes round the dot further out than the tip, and in and out along with it
                    val v = at - piece.centre.target; val r = v.length() - beyondTip
                    if (r < -PUSHED_IN && !meets(piece) && leadOf(piece).id != hostNext) { if (!piece.folded) { piece.folded = true; leadOf(piece).loop = null; piece.touch = null; cue(CueKind.FOLD) } }
                    else if (v.length() > 1f) {
                        if (piece.folded) { if (r < SHORTEST) return; piece.folded = false; leadOf(piece).loop = null; cue(CueKind.UNFOLD) }
                        arrow(piece.centre.target + v.normalized() * max(SHORTEST, r))
                    }
                }
                Part.RING -> {
                    val r = (at.distanceTo(piece.centre.target) + ringOffset).coerceAtLeast(MIN_RING)
                    val was = piece.speed
                    piece.speed = Speed.fromRing(radius(piece, true), r, ringClicks)
                    if (piece.speed != was && piece.speed in Speed.STOPS) cue(CueKind.RATIO, listOf(piece.speed.value))
                }
            }
        }

        /** The dot the tip can click onto at [want], and how far off it is; one it was on when this drag began only after it has been off it. */
        private fun dotNear(want: Vec2): Pair<Int, Float>? {
            val p = piece
            fun apart(id: Int, d: Float): Boolean { if (d > JOIN_REACH) close -= id; return id !in close }
            val dots = list.filter { it !== p }.map { it.id to it.centre.target.distanceTo(want) } + listOfNotNull(hostDot?.let { HOST to it.distanceTo(want) })
            return dots.filter { (id, d) -> apart(id, d) && d <= JOIN_REACH }
                .filter { (id, _) -> if (id == HOST) !meets(p) && list.none { it.next == HOST } && leadOf(p).id != hostNext else linkRefusal(p, byId(id)!!) == null }
                .minByOrNull { it.second }
        }
        /** Whether the tip has something to do at [want]: it is on a dot, or could click onto something there. */
        internal fun catches(want: Vec2): Boolean = pulling != null || piece.next != null || dotNear(want) != null || !linked(piece) && bestMeeting(piece, want) != null || catchNear(piece, want) != null

        private fun arrow(want: Vec2) {
            val p = piece
            // on a dot already: the tip carries that dot, unless this same drag only just put it there (or it's the apparatus's)
            p.next?.let { n ->
                val dot = linkedTip(p, true) ?: return
                if (!made && n != HOST && !pulls) { byId(n)?.let { moveDot(it, want) }; return }
                if (want.distanceTo(dot) <= JOIN_REACH * LET_GO) return
                unlink(p); made = false; close += n
                cue(CueKind.PART)
            }
            pulling?.let { o ->
                when (o.way(want)) {
                    PullOff.Way.HOLDS -> { aim(p, o.along(want)); return }
                    PullOff.Way.OFF -> o.off()
                    PullOff.Way.ROUND -> {}
                }
                pulling = null
            }
            val out = want.distanceTo(p.centre.target)
            if (p.folded) {
                if (out < MIN_RADIUS) { if (out > DOT_RADIUS) p.arm.angle = (want - p.centre.target).angle(); return }
                p.folded = false; leadOf(p).loop = null
                cue(CueKind.UNFOLD)
            } else if (out < FOLD_IN && beyondTip == null && !(small && p.guest != null) && p.machine == null && !meets(p) && leadOf(p).id != hostNext) {
                p.folded = true; leadOf(p).loop = null; p.touch = null
                cue(CueKind.FOLD)
                return
            }
            val near = dotNear(want)
            val kiss = if (linked(p)) null else bestMeeting(p, want)
            if (near != null && (kiss == null || near.second <= kiss.distance)) { p.touch = null; link(p, near.first); made = true }
            else catchNear(p, want)?.let { catch(p, it) } ?: run { letGo(p); aim(p, aims?.invoke(want) ?: want) }
        }
    }

    fun beginDrag(at: Vec2, slop: Float = HIT_SLOP): Drag? = hit(at, slop)?.let { h0 ->
        // of several dots on one place, the last one put there
        val h = if (h0.part == Part.DOT && h0.piece.stem == null) mates(h0.piece).lastOrNull { it.stem != null && it.guest == null }?.let { Hit(it, Part.DOT) } ?: h0 else h0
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
        val best = if (linked(p)) null else bestMeeting(p, want)
        if (best != null) {
            best.apply()
            cue(CueKind.CONNECT)
            if (best.at != null) { p.arm.angle = (best.at - cp).angle(); turnThrough(); return best.with }
            // both triangles to the meeting
            val child = if (best.childIsP) p else byId(best.with)!!
            val at = meeting(child, true, 0)
            if (at != null) {
                child.arm.angle = (at - child.centre.target).angle()
                byId(child.parent)?.let { par -> swing(par, at, par.centre.target) }
            }
            child.beyond = null
            turnThrough()
            return best.with
        }
        p.arm.angle = (want - cp).let { if (it.length() < 1e-3f) Vec2.fromAngle(p.arm.angle) else it }.angle()
        if (p.parent == null) p.freeLength = max(if (p.inside || small && p.guest != null) SHORTEST else p.least, want.distanceTo(cp)).let { if (p.guest != null) it else reachMatch?.settle(it, p.id) ?: it }
        turnThrough()
        return null
    }

    private class Meeting(val with: Int, val distance: Float, val childIsP: Boolean, val at: Vec2? = null, val apply: () -> Unit)

    private fun bestMeeting(p: ChainPivot, want: Vec2): Meeting? {
        val found = ArrayList<Meeting>()
        // a spiral's own arrow is what sets its size: others come to it
        if (leans(p)) return null
        // which crossing of the dots' line with [rail], seen from [from], lies nearest [near]
        fun short(p: ChainPivot) = if (p.guest == null) { if (small) SHORTEST else MIN_RADIUS * 0.5f } else if (small) SHORTEST else p.least
        fun sideFor(rail: Rail, from: Vec2, near: Vec2, least: Float): Int? =
            rail.sides.filter { s -> rail.meet(from, s)?.let { it.distanceTo(from) >= least } == true }
                .minByOrNull { s -> rail.meet(from, s)!!.distanceTo(near) }
        for (q in list) {
            if (q === p || q.parent == p.id || p.parent == q.id || q.folded || linked(q)) continue
            if (leans(q)) {
                val at = coil(q, true)!!.takeIf { p.parent == null && !under(q, p) && it.distance(want) <= JOIN_REACH }?.touching(p.centre.target, want) ?: continue
                if (at.distanceTo(want) <= JOIN_REACH && at.distanceTo(p.centre.target) >= short(p)) found += Meeting(q.id, at.distanceTo(want), true) { p.parent = q.id; seat(p, q, at) }
                continue
            }
            val t = tip(q, true)
            val d = t.distanceTo(want)
            if (d > JOIN_REACH) continue
            // p hangs off q (q's rail sets p's reach); if p already hangs off something, q hangs off p
            if (p.parent == null && !under(q, p)) {
                val s = sideFor(railOf(q.id, true) ?: continue, p.centre.target, t, short(p)) ?: continue
                found += Meeting(q.id, d, true) { p.parent = q.id; p.side = s }
            } else if (q.parent == null && !under(p, q)) {
                val s = sideFor(railOf(p.id, true) ?: continue, q.centre.target, want, short(q)) ?: continue
                found += Meeting(q.id, d, false) { q.parent = p.id; q.side = s }
            }
        }
        // the apparatus's tip: one piece can hang off it
        val h = host
        val mark = h?.mark
        if (h != null && mark != null && p.parent == null && hostNext == null && list.none { it.parent == HOST }) {
            val d = mark.distanceTo(want)
            if (d <= JOIN_REACH) sideFor(h, p.centre.target, mark, short(p))?.let { s ->
                found += Meeting(HOST, d, true) { p.parent = HOST; p.side = s }
            }
        }
        if (p.parent == null) tracks?.near(want, JOIN_REACH)?.forEach { t ->
            if (byId(tracks?.lead(t.id))?.let { leansOn(it, true, p, null) } == true) return@forEach
            if (list.any { it.touch != null } && byId(tracks?.lead(t.id) ?: tracks?.turns(t.id))?.let { relies(from(it), listOf(p)) } == true) return@forEach
            val (side, at) = t.touching(p.centre.target, want) ?: return@forEach
            val d = at.distanceTo(want)
            if (d <= JOIN_REACH && at.distanceTo(p.centre.target) >= short(p)) found += Meeting(t.id, d, true) { p.parent = t.id; p.side = side }
        }
        // fitted to one curve already: a string can still come to rest on its circle
        if (p.parent != null) rimNear(p, want)?.let { m -> found += Meeting(m.track, m.distance, true, m.at) { m.lead.rim = p.id; m.lead.rimAt = m.angle; m.lead.rimIn = m.inside; m.lead.loop = m.length } }
        return found.minByOrNull { it.distance }
    }

    private var hostArmed = true

    /**
     * The apparatus's own arrow is being turned ([held]) and may have brought its tip onto a
     * piece's dot: they link, the apparatus leading. The dot comes the last few dp to the tip.
     */
    fun hostTipMoved(held: Boolean) {
        val at = ((host as? Rail.Circle)?.mark ?: line()?.mark) ?: return
        if (hostNext != null) return
        val q = list.filter { before(it) == null && !meets(it) && !hostJoined && from(it).last().let { e -> !e.folded && e.next != HOST } }
            .minByOrNull { it.centre.target.distanceTo(at) }
        if (q == null || q.centre.target.distanceTo(at) > JOIN_REACH) { hostArmed = true; return }
        if (!held || !hostArmed) return
        hostNext = q.id
        if (oneJoint) moveJoint(q, at) else carry(tree(q), at - q.centre.target)
        linkCue(q)
    }

    // ------------------------------------------------------------------
    // Physics
    // ------------------------------------------------------------------

    fun step(dt: Float = ApparatusConfig.STEP_SECONDS) {
        for (p in list) p.centre.step(dt, ApparatusConfig.FOLLOW_OMEGA, ApparatusConfig.FOLLOW_ZETA)
        settleStrings()
        for (p in list) {
            p.arm.shown.target = tip(p)
            p.arm.shown.step(dt, ApparatusConfig.FOLLOW_OMEGA, ApparatusConfig.FOLLOW_ZETA)
            val lean = if (leans(p)) p.tilt else 0f
            sideOf(p); val over = if (p.inside) 1f else 0f
            if (p.insideShown != over) p.insideShown = if (abs(over - p.insideShown) < 0.01f) over else p.insideShown + (over - p.insideShown) * (dt * 20f).coerceAtMost(1f)
            if (p.tiltShown != lean) p.tiltShown = if (abs(lean - p.tiltShown) < 0.01f) lean else p.tiltShown + (lean - p.tiltShown) * (dt * 20f).coerceAtMost(1f)
        }
    }

    /** Pins on their way: what rests on their strings goes along. */
    private fun settleStrings() {
        val t = tracks ?: return
        if (list.any { it.touch != null }) lean()
        if (list.none { it.rim != null || it.parent.let { up -> up != null && up < HOST && t.lead(up) != null } }) return
        rest()
        for (p in list) p.parent?.takeIf { it < HOST && t.lead(it) != null }?.let { t.track(it) }?.let { p.side = it.sideNow(c(p, false), p.side); p.freeLength = max(shortest, radius(p)) }
    }

    /** Puts every piece exactly where it's going (no glide): for tests and for a restored layout. */
    fun settleNow() {
        for (p in list) p.centre.snap(p.centre.target)
        settleStrings()
        for (p in list) { p.arm.shown.snap(tip(p)); p.tiltShown = if (leans(p)) p.tilt else 0f; sideOf(p); p.insideShown = if (p.inside) 1f else 0f }
    }

    fun atRest(eps: Float = 0.02f): Boolean = list.all { p ->
        p.centre.value.distanceTo(p.centre.target) < eps && p.centre.velocity.length() < eps &&
            p.arm.shown.value.distanceTo(tip(p)) < eps && p.arm.shown.velocity.length() < eps && p.tiltShown == (if (leans(p)) p.tilt else 0f) && p.insideShown == (if (p.inside) 1f else 0f) && (p === inHand || p.inside == turnsInside(p))
    }

    // ------------------------------------------------------------------
    // The pen riding the rails
    // ------------------------------------------------------------------

    /** A pen stroke being drawn by the pieces: [move] it, and [points] is the line so far. */
    interface PenRide {
        val points: List<Vec2>
        /** How many of [points], from the first, won't change any more: they can be painted once and left. */
        val settled: Int get() = points.size
        /** Rails the pen has been handed along, in order (the first is where it started). */
        val path: List<Int>
        /** The rail the pen is on now (a piece's id, or [HOST]). */
        val on: Int
        /** The other lines drawn at the same time, when more than one tip draws. */
        val more: List<List<Vec2>> get() = emptyList()
        fun move(pen: Vec2)
        /** The pen lifted. */
        fun end() {}
    }

    /** What the pen takes hold of to turn [lead]'s chain: the lead's circle ([arm] 0), or the tip of a later arrow. */
    class Grip internal constructor(val lead: ChainPivot, val arm: Int, val distance: Float, internal val way: Int = 0)

    /** The pen's hold on a gear chain at [at], or null: the lead's circle or any later arrow's tip, whichever is nearer. */
    fun gripAt(at: Vec2, reach: Float = RAIL_REACH): Grip? = leads().filter { !isString(it) && !stopped(it) }.flatMap { l ->
        val rack = rackOf(l)
        val first = when {
            rack != null -> (at - rack.from).let { v -> val t = v.dot(rack.u).coerceIn(-rack.back, rack.on); (v - rack.u * t).length() }
            l.machine != null && l.id != hostNext -> gearsOf(l)?.nearest(at) ?: return@flatMap emptyList()
            else -> (leadCircle(l) ?: return@flatMap emptyList()).distance(at)
        }
        listOf(Grip(l, 0, first)) + ways(l).flatMapIndexed { w, ps -> ps.mapIndexed { k, p -> Grip(l, k + 1, tip(p).distanceTo(at), w) } }
    }.filter { it.distance <= reach }.minByOrNull { it.distance }

    /**
     * The pen on [at] of a linked chain: round the lead's circle (even on top of a dot), pulling a
     * later arrow's tip along its own curve, or along the string. A loose string takes any touch
     * ([anywhere]) and is set by it. Null: none of them.
     */
    fun startLinkedRide(at: Vec2, reach: Float = RAIL_REACH, anywhere: Boolean = false): PenRide? {
        linkagesNow().firstNotNullOfOrNull { p -> Linkage(this, p).let { l -> l.grip(at, reach)?.let { g -> LinkRide(this, p, l, g) } } }?.let { return it }
        val grip = gripAt(at, reach)
        curveUnder(at, reach, grip)?.let { return Ride(it, at) }
        grip?.let { return GearRide(it.lead, at, it.arm, it.way) }
        stringAt(at, reach)?.let { l ->
            // others meet it: the pen can go on from it to them, and may be nearer one of those
            if (tracks?.loop(l.id)?.let { joined(it.id) } == true) startRide(at, reach)?.let { return it }
            return StringRide(l, string(l)!!, at)
        }
        if (!anywhere) return null
        val l = leads().filter { isString(it) && it.loop == null }.minByOrNull { l -> pins(l).let { p -> p.minOf { it.distanceTo(at) } } } ?: return null
        val s = StringLoop.through(pins(l), at) ?: return null
        l.loop = s.length
        cue(CueKind.TAUT, size = s.length.toFloat())
        return StringRide(l, s, at)
    }

    /** The circle the pen goes round to turn [lead]'s chain. */
    fun leadCircle(lead: ChainPivot): Rail.Circle? =
        if (lead.id == hostNext) host as? Rail.Circle else Rail.Circle(c(lead, false), radius(lead))

    /** The arms of a gear chain as they stand, and where each is after the lead has turned by any angle. */
    inner class Gears internal constructor(val lead: ChainPivot, internal val turning: List<ChainPivot>) {
        private val hosted = lead.id == hostNext
        /** What turns the chain when it isn't a circle: the pen goes along it. */
        internal val rack = rackOf(lead)
        private val centre: Vec2
        private val r: DoubleArray
        private val a: DoubleArray
        /** Turns of each arm for one of the lead, below zero when it goes the other way. */
        private val w: DoubleArray
        /** The last arm of the lead and of each piece in [turning]: a plain piece has one, a folded chain several. */
        private val ends: IntArray
        /** What each arm gains in length for each radian of the lead (a wound arrow), or null. */
        private val grow: DoubleArray?
        /** How far everything moves along for each radian of the lead (on a straight track). */
        private val drift: Vec2
        /** The arms as fractions of a turn, for folding them into one pivot. */
        private val exact = ArrayList<Pair<Speed, Boolean>>()
        /** How far the lead can turn back and on: as far as the track goes. */
        internal val least: Double
        internal val most: Double
        /** dp of the track for each radian. */
        internal val roll: Double
        /** The most the drawing tip can move for each radian of the lead, dp. */
        val reach: Double
        /** How far the lead turns between two points of the drawn line: as far as it can with no corner showing. */
        val step: Double
        /** Turns of the lead that bring the curve back to its start, or null past [MOST_TURNS]. */
        val turns: Long?

        init {
            val rr = ArrayList<Double>(); val aa = ArrayList<Double>(); val ww = ArrayList<Double>(); val ee = ArrayList<Int>()
            fun arm(far: Double, at: Double, speed: Speed, back: Boolean) { rr += far; aa += at; ww += if (back) -speed.value else speed.value; exact += speed to back }
            fun piece(p: ChainPivot, speed: Speed, back: Boolean) {
                val m = p.machine
                if (m == null) arm(radius(p).toDouble(), angle(p).toDouble(), speed, back)
                else {
                    val (k, turn) = p.scaleAndTurn(radius(p).toDouble(), angle(p).toDouble())
                    for (x in m.arms) arm(x.reach * k, x.angle + turn + x.turns * p.phase, speed * Speed.of(abs(x.num), x.den), back xor (x.num < 0))
                }
                ee += rr.lastIndex
            }
            val circle = leadCircle(lead)
            var gain: DoubleArray? = null
            when {
                rack != null && hosted -> { centre = rack.from; arm(0.0, 0.0, Speed.ONE, false); ee += 0 }
                rack != null -> {
                    centre = c(lead, false)
                    val v = rack.from - centre
                    arm(v.length().toDouble(), v.angle().toDouble(), lead.speed, lead.reverse)
                    arm(0.0, rack.u.angle().toDouble(), lead.speed, lead.reverse); ee += 1
                }
                lead.machine != null && !hosted -> { centre = c(lead, false); piece(lead, Speed.ONE, false) }
                else -> {
                    centre = circle?.c ?: c(lead, false)
                    val first = (if (hosted) circle?.mark else tip(lead)) ?: centre
                    arm(first.distanceTo(centre).toDouble(), (first - centre).angle().toDouble(), Speed.ONE, false); ee += 0
                }
            }
            for (p in turning) piece(p, p.speed, p.reverse)
            r = rr.toDoubleArray(); a = aa.toDoubleArray(); w = ww.toDoubleArray(); ends = ee.toIntArray()
            // the first piece rolls along on its gray ring
            roll = if (rack == null) 0.0 else max(MIN_RADIUS.toDouble(), radius(turning.firstOrNull() ?: lead).toDouble())
            drift = if (rack != null && hosted) rack.u * roll.toFloat() else Vec2.Zero
            if (rack != null && !hosted) gain = DoubleArray(r.size).also { it[1] = roll }
            grow = gain
            least = if (rack == null) Double.NEGATIVE_INFINITY else -rack.back / roll
            most = if (rack == null) Double.POSITIVE_INFINITY else rack.on / roll
            turns = if (rack != null) null else Speed.closingTurns(exact.map { it.first }, MOST_TURNS)
            val far = if (rack == null) 0.0 else maxOf(-least, most)
            reach = r.indices.sumOf { (r[it] + (grow?.get(it) ?: 0.0) * far) * abs(w[it]) + (grow?.get(it) ?: 0.0) } + drift.length()
            // the line between two points strays from the curve by at most (step² ÷ 8) × this sum
            step = minOf(kotlin.math.sqrt(8 * CURVE_ERROR / r.indices.sumOf { (r[it] + (grow?.get(it) ?: 0.0) * far) * w[it] * w[it] + 2 * (grow?.get(it) ?: 0.0) * abs(w[it]) }.coerceAtLeast(1e-6)), LONGEST_STEP / max(reach, 1e-6))
        }

        internal val start get() = a[0]
        internal val middle get() = centre
        /** The pen's angle round the lead's dot is the lead's turn (its path is a plain circle). */
        internal val round get() = rack == null && (hosted || lead.machine == null)
        /** The lead's turn that brings the track's part to where [pen] is along it. */
        internal fun along(pen: Vec2): Double = ((pen - rack!!.from).dot(rack.u) / roll).coerceIn(least, most)

        /** The arms as one machine's, as they stand. */
        internal val arms: List<Machine.Arm> get() = r.indices.map { k -> Machine.Arm(r[k], a[k], exact[k].let { (s, back) -> if (back) -s.num else s.num }, exact[k].first.den) }

        /** The arrow tips in order, the lead's first and the drawing tip last, with the lead turned by [t]. */
        fun tips(t: Double): List<Vec2> {
            var x = centre.x.toDouble() + drift.x * t; var y = centre.y.toDouble() + drift.y * t
            var k = 0
            return ends.map { end ->
                while (k <= end) { val far = r[k] + (grow?.get(k) ?: 0.0) * t; x += far * cos(a[k] + w[k] * t); y += far * sin(a[k] + w[k] * t); k++ }
                Vec2(x.toFloat(), y.toFloat())
            }
        }
        fun pen(t: Double): Vec2 = tip(ends.lastIndex, t)

        /** The place the whole chain turns about, for the drawing tip, as it stands: the tip goes square to the line from there. The last arrow has no part in it. Null: there is none (it stands still, or is on a track). */
        internal fun pole(): Vec2? {
            val k = r.lastIndex
            if (rack != null || k < 1 || abs(w[k]) < 1e-6) return null
            var x = centre.x.toDouble(); var y = centre.y.toDouble()
            for (i in 0 until k) { val s = r[i] * (1 - w[i] / w[k]); x += s * cos(a[i]); y += s * sin(a[i]) }
            return Vec2(x.toFloat(), y.toFloat())
        }

        /** Arrow [arm]'s tip (0: the lead's) with the lead turned by [t]. */
        fun tip(arm: Int, t: Double): Vec2 {
            var x = centre.x.toDouble() + drift.x * t; var y = centre.y.toDouble() + drift.y * t
            for (k in 0..ends[arm]) { val far = r[k] + (grow?.get(k) ?: 0.0) * t; x += far * cos(a[k] + w[k] * t); y += far * sin(a[k] + w[k] * t) }
            return Vec2(x.toFloat(), y.toFloat())
        }

        /** How fast arrow [arm]'s tip moves there, dp for each radian of the lead. */
        private fun pace(arm: Int, t: Double): Double {
            var x = drift.x.toDouble(); var y = drift.y.toDouble()
            for (k in 0..ends[arm]) {
                val g = grow?.get(k) ?: 0.0; val far = r[k] + g * t; val at = a[k] + w[k] * t
                x += g * cos(at) - far * w[k] * sin(at); y += g * sin(at) + far * w[k] * cos(at)
            }
            return hypot(x, y)
        }

        /**
         * The lead's turn that brings arrow [arm]'s tip nearest [pen], looking only a little way
         * along its curve either way from [t], so where the curve crosses itself the tip stays on
         * its own strand. At a point of the curve the strand back and the strand on lie together:
         * [way] (+1 or -1, 0 for neither) is how it was going, and it keeps going that way.
         */
        internal fun follow(arm: Int, t: Double, pen: Vec2, way: Int): Double {
            var at = t
            repeat(8) {
                val far = pen.distanceTo(tip(arm, at)) * 1.5 + 6.0
                var best = at; var least = pen.distanceTo(tip(arm, at)).toDouble(); var edge = false
                for (dir in intArrayOf(1, -1)) {
                    var u = at; var gone = 0.0; var n = 0
                    while (gone < far && n++ < 1500) {
                        val du = minOf(1.0 / max(pace(arm, u), 1e-6), 0.03)
                        val was = tip(arm, u)
                        u += dir * du
                        val here = tip(arm, u)
                        gone += here.distanceTo(was)
                        val cost = pen.distanceTo(here) + if (way != 0 && dir != way) BACK_COST * gone else 0.0
                        if (cost < least - 1e-4) { least = cost; best = u; edge = gone >= far }
                    }
                }
                if (best == at) return fine(arm, at, pen)
                at = best
                if (!edge) return fine(arm, at, pen)
            }
            return at
        }

        /** [t] to the exact nearest place, within the step it was found with. */
        private fun fine(arm: Int, t: Double, pen: Vec2): Double {
            val du = minOf(1.0 / max(pace(arm, t), 1e-6), 0.03)
            var lo = t - du; var hi = t + du
            repeat(24) {
                val m = lo + (hi - lo) / 3; val k = hi - (hi - lo) / 3
                if (pen.distanceTo(tip(arm, m)) < pen.distanceTo(tip(arm, k))) hi = k else lo = m
            }
            return ((lo + hi) / 2).let { if (pen.distanceTo(tip(arm, it)) < pen.distanceTo(tip(arm, t))) it else t }
        }
        fun angleOf(k: Int, t: Double) = a[ends[k + 1]] + w[ends[k + 1]] * t
        /** How far [p]'s own folded chain has turned when the lead has turned [t]. */
        internal fun phaseOf(p: ChainPivot, t: Double): Double = if (p === lead && !hosted) t else p.speed.value * t * (if (p.reverse) -1 else 1)

        /** How far [at] is from the whole curve, near enough to take hold of it. */
        internal fun nearest(at: Vec2): Float { val c = curve(); return (0 until c.size / 2).minOf { hypot(c[2 * it] - at.x, c[2 * it + 1] - at.y) } }

        /** The whole curve, or its first [MOST_TURNS] turns: x, y, x, y… about [step] dp apart. */
        fun curve(step: Float = 3f): FloatArray {
            val from = if (rack != null) least else 0.0
            val all = if (rack != null) most - least else (turns ?: MOST_TURNS) * 2 * Math.PI
            val n = ceil(all * reach / step).toInt().coerceIn(48, MOST_POINTS)
            val out = FloatArray((n + 1) * 2)
            for (k in 0..n) pen(from + all * k / n).let { out[2 * k] = it.x; out[2 * k + 1] = it.y }
            return out
        }
    }

    fun gearsOf(lead: ChainPivot): Gears? = if (isString(lead) || !linked(lead) || stopped(lead) || leadCircle(lead) == null && rackOf(lead) == null) null else Gears(lead, gears(lead))

    /** The pieces after [lead], along each way its chain goes: more than one where arms share a dot. The first is the lead's own. */
    private fun ways(lead: ChainPivot): List<List<ChainPivot>> {
        val main = gears(lead)
        if (list.none { it.stem != null }) return listOf(main)
        return listOf(main) + tree(lead).filter { it.next == null && it !== (main.lastOrNull() ?: lead) }.mapNotNull { leaf ->
            val way = arrayListOf(leaf); var at = leaf
            while (way.size <= list.size) { if (at === lead) break; at = before(at) ?: break; way.add(0, at) }
            when {
                lead.id == hostNext -> way.takeIf { (it[0].stem ?: it[0].id) == lead.id }
                way[0] === lead -> way.drop(1)
                else -> null   // on the lead's own dot, which nothing turns
            }
        }
    }
    /** [lead] and every piece it turns. */
    fun turnedBy(lead: ChainPivot): List<ChainPivot> = tree(lead)
    /** As [gearsOf], for every tip that draws. */
    fun allGears(lead: ChainPivot): List<Gears> { val g = gearsOf(lead) ?: return emptyList(); return listOf(g) + ways(lead).drop(1).map { Gears(lead, it) } }

    /**
     * The pen turning a gear chain: every arm turns with it, and the last tip draws. It goes round
     * the lead's circle, or has hold of a later arrow ([arm]) and pulls its tip along the curve
     * that tip makes. Only the lead's angle counts, kept adding up past whole turns, so the pen's
     * pace doesn't matter and going back runs back along the same line.
     */
    inner class GearRide internal constructor(val lead: ChainPivot, pen: Vec2, val arm: Int = 0, way0: Int = 0, start: Double = 0.0) : PenRide {
        private val all = ways(lead).map { Gears(lead, it) }
        val gears = all[way0]
        private val others = all - gears
        private val lines = others.map { ArrayList<Vec2>() }
        override val more: List<List<Vec2>> get() = lines
        private val stride = all.minOf { it.step }
        /** Turns that bring every line back to its start. */
        private val round: Long? = if (others.isEmpty()) gears.turns else if (all.any { it.turns == null }) null else Speed.closingTurns(all.map { Speed.of(1, it.turns!!) }, MOST_TURNS)
        private fun add(t: Double) { points += gears.pen(t); others.forEachIndexed { i, g -> lines[i] += g.pen(t) } }
        /** The folded chains in it as they stood: how much larger than made and how turned, and how far on. */
        private val stands = HashMap<Int, Pair<Pair<Double, Double>, Double>>()
        override val on = if (lead.id == hostNext) HOST else lead.id
        override val path = listOf(on)
        override val points = ArrayList<Vec2>()
        /** How far the lead has turned from where the arms stood, and where that was when the pen came down. */
        var turned = 0.0
            private set
        private val from: Double
        /** Which way a held arrow last went: +1 with the lead's angle, -1 against, 0 not yet. */
        private var way = 0
        var closed = false
            private set
        /** The line has all the points a line may have ([MOST_INK]): the arms still turn, but nothing more is drawn. */
        var full = false
            private set
        /** The turn of the last point that stays; one more after it, the end of the line, moves with the pen. */
        private var kept = 0.0
        private var going = 0
        override val settled get() = if (closed || full) points.size else points.size - 1

        init {
            if (on == HOST || gears.rack != null) riding = lead
            // a folded chain: how large it stands and how it is turned, which turning it doesn't change
            for (p in all.flatMap { it.turning } + lead) if (p.machine != null) stands[p.id] = p.scaleAndTurn(radius(p).toDouble(), angle(p).toDouble()) to p.phase
            // joined to another curve by its last arrow: that is let be while it turns
            if (all.any { g -> g.turning.any { it.touch != null } }) spinning = lead.id
            turned = seek(start, pen, 0)
            from = turned
            kept = turned
            add(turned); add(turned)
            place()
        }

        /** The lead's turn for the pen at [pen], from [t]. */
        private fun seek(t: Double, pen: Vec2, way: Int): Double = when {
            arm == 0 && gears.rack != null -> gears.along(pen)
            arm == 0 && gears.round -> t + delta(gears.start + t, pen)
            else -> gears.follow(arm, t, pen, way).coerceIn(gears.least, gears.most)
        }

        /** The turn from [a] to where [pen] is round the lead's dot, the short way. */
        private fun delta(a: Double, pen: Vec2): Double {
            val d = pen - gears.middle
            if (d.length() < 1e-3f) return 0.0
            return Math.IEEEremainder(atan2(d.y.toDouble(), d.x.toDouble()) - a, 2 * Math.PI)
        }

        override fun move(pen: Vec2) {
            val to = seek(turned, pen, way)
            // a tremble isn't a change of direction
            if (abs(to - turned) * gears.reach > 0.5) way = sign(to - turned).toInt()
            // once round (as many turns as it takes): the end goes exactly onto the start
            val whole = round?.let { it * 2 * Math.PI }
            val stop = if (!closed && whole != null && abs(to - from) >= whole) from + whole * sign(to - from) else null
            if (!closed && !full) draw(stop ?: to, stop != null)
            if (stop != null) { closed = true; cue(CueKind.CLOSED, chord(lead)) }
            turned = to
            place()
        }

        /**
         * The line on to the lead's turn [end]. Points go down a fixed [Gears.step] apart however
         * slowly the pen goes, so a long curve is no heavier than it has to be.
         */
        private fun draw(end: Double, last: Boolean) {
            val dir = sign(end - turned).toInt()
            if (dir == 0) return
            // turned back: where it turned is a point that stays
            if (going != 0 && dir != going) { points += points.last(); for (l in lines) l += l.last(); kept = turned }
            going = dir
            points.removeAt(points.lastIndex); for (l in lines) l.removeAt(l.lastIndex)
            while (abs(end - kept) > stride && points.size < MOST_INK) { kept += dir * stride; add(kept) }
            if (points.size >= MOST_INK) { full = true; return }
            if (last) { points += points.first(); for (l in lines) l += l.first() } else add(end)
        }

        /** Every piece where the lead's turn has put it, at once: the pen is on them. */
        private fun place() {
            for (g in all) {
                val tips = g.tips(turned)
                g.turning.forEachIndexed { k, p ->
                    p.centre.snap(tips[k])
                    p.arm.angle = normalizeAngle(Math.IEEEremainder(g.angleOf(k, turned), 2 * Math.PI).toFloat())
                }
            }
            for (p in all.flatMap { it.turning } + lead) stands[p.id]?.let { (s, phase) -> p.pose(s.first, s.second, phase + gears.phaseOf(p, turned)) }
            if (gears.rack != null && on != HOST) wound = gears.pen(turned)
            else if (on != HOST && lead.machine == null) lead.arm.angle = angle(lead)
            for (p in tree(lead)) p.arm.shown.snap(tip(p))
        }

        override fun end() {
            // the apparatus's own arrow hasn't turned, so its chain goes back to it
            if (on == HOST) { turned = 0.0; place(); riding = null }
            else if (gears.rack != null) { riding = null; wound = null }
            // and one that is joined goes back to where it touches the other
            if (spinning == lead.id) { turned = 0.0; place(); spinning = null }
            // a folded chain left with its tip near its dot goes on to where its arrow can be taken hold of
            for (p in tree(lead)) { val s = stands[p.id]; val m = p.machine; if (s != null && m != null && p.next == null) p.pose(s.first.first, s.first.second, m.rest(p.phase)) }
        }
    }

    /** The pen held to the taut string. */
    inner class StringRide internal constructor(val lead: ChainPivot, val string: StringLoop, pen: Vec2) : PenRide {
        override val on = lead.id
        override val path = listOf(lead.id)
        override val points = ArrayList<Vec2>()
        private var a = string.angleOf(pen)
        private val from = a
        var closed = false
            private set
        /** Where the pen is held: the string's corner. */
        val at: Vec2 get() = string.at(a)

        init { points += string.at(a) }

        override fun move(pen: Vec2) {
            if (pen.distanceTo(string.middle) < 1e-3f) return
            val to = a + Math.IEEEremainder(string.angleOf(pen) - a, 2 * Math.PI)
            val whole = 2 * Math.PI
            if (!closed) {
                val stop = if (abs(to - from) >= whole) from + whole * sign(to - from) else null
                string.arc(a, stop ?: to, out = points)
                if (stop != null) { points[points.lastIndex] = points.first(); closed = true; cue(CueKind.CLOSED) }
            }
            a = to
        }
    }

    /**
     * The pen on [at], within reach of a rail: a ride along it, or null. Each [Ride.move] adds the
     * line's points to [Ride.points]; crossing a meeting's line near the meeting hands the pen to
     * the other rail, there and then, so the line carries on with no corner.
     */
    fun startRide(at: Vec2, reach: Float = RAIL_REACH): Ride? = railAt(at, reach)?.let { Ride(it, at) }

    inner class Ride internal constructor(start: Int, pen: Vec2) : PenRide {
        /** The rail the pen is on now (a piece's id, or [HOST]). */
        override var on: Int = start
            private set
        /** Rails the pen has been handed to, in order (the first is where it started). */
        override val path = arrayListOf(start)
        override val points = ArrayList<Vec2>()
        private var last: Vec2
        /** Where the pen came down. */
        private val down = pen
        /** The pen came down on two tips that meet: which circle it follows is settled by where it goes. */
        private var open: Joint?
        override val settled get() = if (open != null) 0 else points.size
        /** On what a chain draws: the chain's arms, turning along with the pen. */
        private var spin: GearRide? = null
        /** How far the pen has gone round past the end of a spiral, radians: it comes back just as far first. */
        private var past = 0.0

        init {
            last = railOf(start)?.project(pen) ?: pen
            points += last
            open = joints().filter { (it.from == start || it.to == start) && it.at.distanceTo(pen) <= AT_TIPS }.minByOrNull { it.at.distanceTo(pen) }
        }

        /** While it isn't settled ([open]): the line from where the pen came down, along whichever of the two rails it is nearer. */
        private fun choose(j: Joint, pen: Vec2) {
            val other = if (on == j.from) j.to else j.from
            val a = railOf(on); val b = railOf(other)
            if (a != null && b != null && b.distance(pen) < a.distance(pen) - 0.3f) {
                byId(on)?.let { swing(it, j.at, it.centre.value) }
                on = other
                path[0] = other
            }
            val rail = railOf(on) ?: return
            val from = rail.project(down) ?: return
            last = rail.project(pen) ?: return
            points.clear(); points += from
            along(rail, from, last)
            nib()
            if (pen.distanceTo(j.at) > SETTLED) open = null
        }

        /** Along [rail] from [a] to [b]: the short way round a circle, a point every [ARC_STEP] dp ([a] left out). */
        private fun along(rail: Rail, a: Vec2, b: Vec2) {
            if (rail is Rail.Circle) {
                val a0 = (a - rail.c).angle()
                val d = angleDelta(a0, (b - rail.c).angle())
                val n = max(1, ceil(abs(d) * (if (small) max(rail.r / ARC_STEP, ROUND_STEPS) else rail.r / ARC_STEP)).toInt())
                for (k in 1 until n) points += rail.c + Vec2.fromAngle(a0 + d * k / n) * rail.r
            }
            (rail as? Track)?.let { points += it.along(a, b, ARC_STEP) }
            (rail as? Coil)?.let { points += it.along(a, b, ARC_STEP) }
            points += b
        }

        override fun move(pen: Vec2) {
            open?.let { choose(it, pen); return }
            val cur = railOf(on) ?: return
            val q = if (cur is Coil) cur.onward(last, pen, past).let { past = it.second; it.first } else cur.follow(last, pen) ?: return
            // a meeting on this rail whose line (through the piece's dot and the meeting) the pen just crossed, near the meeting
            for (j in joints()) {
                val other = when (on) { j.from -> j.to; j.to -> j.from; else -> continue }
                val next = railOf(other) ?: continue
                val dot = j.pole ?: byId(j.from)?.centre?.value ?: continue
                val dir = (j.at - dot).normalized()
                if (dir == Vec2.Zero) continue
                fun side(v: Vec2) = dir.x * (v.y - j.at.y) - dir.y * (v.x - j.at.x)
                val s0 = side(last); val s1 = side(q)
                if (cur.near(last, j.at) && cur.near(q, j.at) && (s0 >= 0f) != (s1 >= 0f)) {
                    // right on the meeting it isn't past it yet: seen from the other rail it could still be before it, and be handed back
                    if ((cur is Track || next is Track || cur is Coil || next is Coil) && abs(s1) < 0.5f) return
                    along(cur, last, j.at)
                    on = other; past = 0.0
                    path += other
                    last = j.at
                    val q2 = next.follow(last, pen) ?: return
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
            val chain = byId(tracks?.turns(on))
            if (spin?.lead !== chain) { spin?.end(); spin = chain?.let(::turner) }
            spin?.move(last)
            val p = byId(on) ?: return
            swing(p, last, p.centre.value)
        }
        private fun turner(lead: ChainPivot): GearRide? {
            val g = gearsOf(lead)?.takeIf { it.rack == null } ?: return null
            // where on its curve the pen is, nearly
            val all = 2 * Math.PI * (g.turns ?: MOST_TURNS); val n = (all / g.step).toInt().coerceIn(48, MOST_POINTS)
            val t = (0 until n).minByOrNull { g.pen(all * it / n).distanceTo(last) }!! * all / n
            return GearRide(lead, last, from(lead).size - 1, 0, if (t > all / 2) t - all else t)
        }
        override fun end() { spin?.end(); spin = null; byId(on)?.let(::reachable) }
    }

    companion object {
        /** The id that stands for the apparatus's own rail in joints and rides. */
        const val HOST = 0
        /** A new piece's reach, dp. */
        const val DEFAULT_RADIUS = 72f
        /** The shortest a piece's reach can be, dp. */
        const val MIN_RADIUS = 16f
        /** Let go shorter than this, dp, an arrow turns inside out ([small]), and then it can be as short as [SHORTEST]; pushed on in past its dot by [PUSHED_IN] it folds. */
        const val INSIDE = 26f
        const val SHORTEST = 1f
        const val PUSHED_IN = 4f
        const val DOT_RADIUS = 7f
        const val TRIANGLE_LENGTH = 20f
        const val TRIANGLE_HALF_BASE = 8f
        const val HIT_SLOP = 10f
        /** How close the pen must come down to a rail to ride it, dp. */
        const val RAIL_REACH = 14f
        /** The pen this near two tips that meet can still take either circle, until it is [SETTLED] away, dp. */
        const val AT_TIPS = 8f
        const val SETTLED = 24f
        /** The pen this far off a dot's edge or nearer always takes the dot, dp. */
        const val PEN_ON_DOT = 3f
        /** How close a tip must come to another tip, or to a dot, to click onto it, dp. */
        const val JOIN_REACH = 9f
        /** The drag that put a tip on a dot takes it off again this many times [JOIN_REACH] away. */
        const val LET_GO = 1.6f
        /** An arrow pushed closer to its dot than this folds in, dp; pulled past [MIN_RADIUS] it comes out. */
        const val FOLD_IN = 9f
        /** How far a folded arrow's tip shows from its dot's middle, dp, and half how wide. */
        const val NUB = 15f
        const val NUB_HALF = 5f
        /** The smallest the ring can be dragged, dp; a faster speed is typed. */
        const val MIN_RING = 6f
        /** From a dot's middle to its number's, dp. */
        const val NUMBER_OUT = 30f
        const val NUMBER_ROOM = 13f
        /** A curve that takes more turns of the lead than this to close is shown (and closed) only so far. */
        const val MOST_TURNS = 24L
        /** What a dp back along the curve costs a held arrow against a dp of distance from the pen. */
        const val BACK_COST = 0.35
        /** Most points in a curve's preview. */
        const val MOST_POINTS = 4000
        /** How far a gear curve's drawn line may stray from the true curve, dp: well under a pixel. */
        const val CURVE_ERROR = 0.05
        /** The longest piece of a gear curve between two points, dp. */
        const val LONGEST_STEP = 10.0
        /** The most points one gear line may have. */
        const val MOST_INK = 60_000
        /** Spacing of the points along a ridden arc, dp. */
        const val ARC_STEP = 1.5f
        /** The fewest points for each radian of an arc: a circle too small for [ARC_STEP] is round all the same. */
        const val ROUND_STEPS = 6f
    }
}
