package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs
import kotlin.math.max

/*
 * The apparatus as one more pivot (an experiment; voidfemme, 12/29: "completely interchangeable with
 * a pivot. It's like a pivot with fancy calipers and straightedge capabilities").
 *
 * Out on the page with no foot on a wall, an apparatus is a piece of the chain like any other: its
 * red dot is the piece's dot, its arrow the piece's arrow, an arrow that is in is one folded into
 * its dot. Every rule of the chain then holds for it by itself. The legs are its own, and turn with the arrow.
 *
 * With a foot on a wall its dot is held to the glass, and nothing that is joined to it comes apart for that
 * (voidfemme, 12/30: "do fix the wall"): the pivots stay where they are on the page, and the arrows between
 * them and the dot give ([walled]). What a wall can lead by itself it still leads: joined there, or between
 * two walls by one end only, it is the chain's host as it always was ([PivotChain.host]).
 *
 * There are two of everything then, the engine's parts and the piece's, and [sync] keeps them one: what a
 * hand did to the engine since the last time is done to the piece, as a finger on a pivot would do it;
 * and then the engine is told where the chain has put the piece. Whoever moved it last also says how it gets there.
 */
class Guest(val id: Int, private val chain: PivotChain, val engine: ApparatusEngine) {
    /** What the piece needs to know of its body: the red dot's radius, the shortest its arrow can be, which way the legs lie. */
    internal val dot get() = engine.kin.pivotRadius(engine.targetPose())
    internal val least get() = engine.kin.dims.triHeight + STUB
    private val shortest get() = if (engine.small) PivotChain.SHORTEST else least
    internal val axis get() = engine.angle.value

    /** It can be a piece: out on the page, open, no foot on a wall. */
    val free get() = (engine.mode == Mode.B || engine.mode == Mode.B1) && engine.unfold.target >= 0.5f && engine.bars.none { it.anchored }
    /** A foot of it is on a wall: its dot is held to the glass, and only a hand on it moves it. */
    val walled get() = (engine.mode == Mode.C || engine.mode == Mode.D) && engine.unfold.target >= 0.5f && engine.bars.any { it.anchored }
    val piece: ChainPivot? get() = chain.byId(id)
    /** Something else is joined to it. */
    val joined get() = piece?.let { chain.linked(it) || chain.meets(it) } == true

    /** It shows the circle its arrow sweeps itself. */
    val showsCircle get() = engine.visualMode == Mode.B && engine.compass

    private data class Stand(val dot: Vec2, val angle: Float, val reach: Float, val out: Boolean)
    private fun now() = Stand(engine.pivot.target, engine.triAngle.target, stem + engine.triExt.target, engine.arrowOut)
    private val stem get() = engine.kin.let { it.triBase(1f) + it.dims.triHeight }
    /** How the engine stood when the two were last one. */
    private var seen: Stand? = null
    /** Where the dot last rested: carried or flicked home from there, the others stay as they were. */
    private var stood = Vec2.Zero
    /** The hand on it, as the chain knows a hand. */
    private var hand: PivotChain.Drag? = null
    /** The chain moved it last, and it goes there as the pieces go. */
    private var led = false
    private var busy = false

    /** What the last [sync] changed: the engine, the chain. */
    var toldEngine = false; private set
    var toldChain = false; private set

    /** The chain is right about where it stands (undo, the page moved): what the engine did meanwhile was no hand's doing. */
    fun trust() { seen = now(); hand = null; holding = false }

    /** Makes the two one again. [wanted]: it is to be a piece at all. [hosting]: up to now the pieces were joined to it as their host. [riding]: the pen is on the pieces. */
    fun sync(wanted: Boolean, hosting: Boolean, riding: Boolean) {
        if (busy) return
        busy = true; toldEngine = false; toldChain = false
        try {
            var p = piece
            if (p != null && p.guest !== this) { p.guest = this; trust() }
            if (p != null && wanted && walled && joined) chain.seatFirst(p)
            if (!wanted || !free && !(walled && if (p != null) joined && (holding || !leads(p)) else hosting && (holding || fingered || chain.crowded))) {
                // where it stands now, before it lets go of the piece
                if (p != null && wanted && walled && joined) { hear(p); tell(p, riding) }
                if (p != null) { leave(p); toldChain = true }
                hand = null; seen = null; engine.quiet = false
                return
            }
            if (p == null) { p = enter(hosting); toldChain = true }
            hear(p); tell(p, riding)
            if (free && !engine.isHeld && engine.tipHeld?.invoke() == true) engine.legsClear()
            if (!engine.isHeld) stood = p.centre.target
            engine.quiet = joined
            seen = now()
        } finally { busy = false }
    }

    /** The page is about to move under it, and what is joined to it goes along: as a piece its arrow can follow. */
    fun hold() { holding = walled }
    private var holding = false

    init {
        engine.arrowJoined = { piece?.let { it.guest === this && (chain.linked(it) || chain.meets(it)) } == true }
        engine.tipHeld = { piece?.let { it.guest === this && (it.next != null || chain.meets(it)) } == true }
        engine.tipOn = { piece?.next != null }
    }

    /** Between two walls the dot runs on a track, and the pen on it turns or draws out what is joined to one end of it, as [PivotChain.host]. A finger moves only what it holds, there as anywhere. */
    private fun leads(p: ChainPivot) = engine.mode == Mode.D && !engine.inFinger && chain.hostable(p)
    private val fingered get() = engine.mode == Mode.D && engine.inFinger

    private fun enter(hosting: Boolean): ChainPivot {
        val n = now()
        val p = ChainPivot(id, n.dot, n.angle, max(shortest, n.reach))
        p.guest = this; p.folded = !n.out; p.centre.value = engine.pivot.value
        chain.enter(p, hosting)
        // just off a wall with its tip on a dot: the arrow stays there, and the legs as they are to it
        if (p.next != null && !walled) engine.run { angle.target = normalizeAngle(triAngle.target + angleDelta(triAngle.value, angle.value)) }
        seen = n; led = false
        return p
    }

    private fun leave(p: ChainPivot) {
        // put away: it goes alone, and what it was joined to stands as it stood before the hand took it
        if (engine.mode == Mode.A || engine.mode == Mode.CURSOR) { if (joined) chain.moveDot(p, stood); chain.remove(id) }
        else { chain.leaveToHost(p); engine.arrowLeft() }
    }

    // ---------- a hand on it ----------

    private fun grip(p: ChainPivot): PivotChain.Drag? {
        val part = when (engine.dragTarget) { DragTarget.PIVOT -> PivotChain.Part.DOT; DragTarget.TRIANGLE -> PivotChain.Part.TRIANGLE; else -> null }
        if (part == null) hand = null
        else if (hand.let { it == null || it.part != part || it.piece !== p }) hand = chain.Drag(p, part, if (part == PivotChain.Part.DOT) p.centre.target else chain.tip(p, true))
        return hand
    }

    private fun hear(p: ChainPivot) {
        val n = now(); val was = seen ?: n; val h = grip(p)
        if (engine.isHeld) led = false
        if (n.dot.distanceTo(was.dot) > TINY && n.dot.distanceTo(p.centre.target) > TINY) {
            if (walled) chain.placeHeld(p, n.dot) else if (h != null && h.part == PivotChain.Part.DOT) h.move(n.dot) else chain.moveDot(p, n.dot)
            led = false; toldChain = true
        }
        val turned = abs(angleDelta(n.angle, was.angle)) > 1e-4f; val pulled = abs(n.reach - was.reach) > TINY
        if (turned || pulled) {
            val held = p.next != null || chain.meets(p)
            when {
                h != null && h.part == PivotChain.Part.TRIANGLE && (held || n.out) -> { fold(p, false); h.move(p.centre.target + Vec2.fromAngle(n.angle) * n.reach) }
                p.next != null -> {}
                else -> { p.arm.angle = n.angle; p.stays = null; if (p.parent == null) p.freeLength = max(shortest, n.reach); fold(p, !n.out && !held); chain.turnThrough() }
            }
            toldChain = true
        }
        // its arrow is in, and nothing holds the tip any more
        if (!p.folded && !n.out && p.next == null && !chain.meets(p) && !chain.linked(p)) fold(p, true)
    }

    private fun fold(p: ChainPivot, to: Boolean) { if (p.folded != to) { p.folded = to; chain.leadOf(p).loop = null; toldChain = true } }

    // ---------- where the chain has it ----------

    /** How far the arrow is out for its tip to be [reach] from the dot. On something it is there exactly, also nearer than an arrow alone goes: the foot or the page may bring the two together. */
    private fun ext(reach: Float) = if (piece?.next != null) reach - stem else max(if (engine.small) engine.shortestExt else STUB - engine.kin.triBase(1f), reach - stem)

    private fun tell(p: ChainPivot, riding: Boolean) {
        val e = engine
        val before = listOf(e.pivot.value, e.triAngle.value, e.triExt.value, e.pivot.target, e.triAngle.target, e.triExt.target)
        var moved = false
        if (walled) { if (e.pivot.target.distanceTo(p.centre.target) > 1e-3f) { chain.placeHeld(p, e.pivot.target); toldChain = true } }
        else if (e.pivot.target.distanceTo(p.centre.target) > 1e-3f) { e.pivot.target = p.centre.target; moved = true }
        if (!p.folded) {
            val by = angleDelta(e.triAngle.target, chain.angle(p, true))
            if (abs(by) > 1e-4f) { e.triAngle.target = normalizeAngle(e.triAngle.target + by); if (!walled) e.angle.target = normalizeAngle(e.angle.target + by); moved = true }
            val x = ext(chain.radius(p, true))
            if (abs(x - e.triExt.target) > TINY) { e.triExt.target = x; moved = true }
        } else if (e.arrowOut) { e.triExt.target = 0f; moved = true }
        if (moved && !e.isHeld) led = true
        // on the way there
        if (!walled && (led || riding)) { e.pivot.value = p.centre.value; e.pivot.velocity = p.centre.velocity }
        else { p.centre.value = e.pivot.value; p.centre.velocity = e.pivot.velocity }
        if (!p.folded) {
            val turning = hand?.part == PivotChain.Part.TRIANGLE && p.next == null
            val at = when {
                chain.linked(p) && !turning -> chain.tip(p)      // its tip is on something, or stays where it was: exactly there, all the way
                led || riding -> p.arm.shown.value
                else -> null
            }
            if (at != null) {
                val v = at - p.centre.value
                if (v.length() > 1f) {
                    val by = angleDelta(e.triAngle.value, v.angle()); e.triAngle.value += by; e.triAngle.velocity = 0f; if (!walled) { e.angle.value += by; e.angle.velocity = 0f }
                    e.triExt.value = ext(v.length()); e.triExt.velocity = 0f
                }
                if (chain.linked(p)) p.arm.shown.snap(at)
            } else {
                if (p.parent != null) { e.triExt.value = ext(chain.radius(p)); e.triExt.velocity = 0f }
                p.arm.shown.value = e.kin.tip(e.currentPose()); p.arm.shown.velocity = Vec2.Zero
            }
        }
        if (led && !riding && p.centre.value.distanceTo(p.centre.target) < 0.02f && p.centre.velocity.length() < 0.02f &&
            (p.folded || p.arm.shown.value.distanceTo(chain.tip(p)) < 0.02f && p.arm.shown.velocity.length() < 0.02f)) led = false
        toldEngine = before != listOf(e.pivot.value, e.triAngle.value, e.triExt.value, e.pivot.target, e.triAngle.target, e.triExt.target)
    }

    // ---------- its red dot tapped, its arrow near something ----------

    /** What a tap on its red dot does while it is joined to something, in words; null: what it does on its own. */
    fun tap(): String? {
        val p = piece ?: return null
        return when {
            chain.isGear(p) -> { chain.flip(p); toldChain = true; if (p.reverse) "Turns against the first pivot" else "Turns with the first pivot" }
            chain.inRods(p) -> chain.turnHold(p) + "."
            // its arrow holds on to something: only the legs slide in
            p.next != null || chain.meets(p) || chain.linked(p) && !p.folded || walled -> { engine.legsIn(); "" }
            else -> null
        }
    }

    /** A finger has its arrow and wants the tip at [want]: whether it goes right there, out of its steps, because there is something to click onto or it holds a dot. */
    fun pulls(want: Vec2): Boolean {
        val p = piece ?: return false
        // an arrow that is in, or went in on the way, counts from where it would be out
        if (p.folded && want.distanceTo(p.centre.target) < stem + ApparatusConfig.TRIANGLE_OUT) return false
        return grip(p)?.takeIf { it.part == PivotChain.Part.TRIANGLE }?.catches(want) == true
    }

    /** Whether the pen at [at] is the pieces' rather than this body's: on a line that it is part of. */
    fun penRides(at: Vec2): Boolean {
        val p = piece ?: return false
        if (!joined) return false
        if (chain.linked(p)) return chain.gripAt(at) != null || chain.stringAt(at) != null || chain.curveUnder(at, PivotChain.RAIL_REACH, null) != null
        val rail = chain.railAt(at)?.let { chain.railOf(it) } ?: return false
        return rail.distance(at) < at.distanceTo(p.centre.value) - dot
    }
    /** Whether a finger at [at] takes another piece's dot there: an arm that sits on this red dot, or, as anywhere in a chain, the dot under this arrow's tip. */
    fun coveredAt(at: Vec2): Boolean {
        val p = piece ?: return false; val own = at.distanceTo(p.centre.value)
        if (own <= PivotChain.DOT_RADIUS + PivotChain.HIT_SLOP && chain.pivots.any { it.stem == id && it.guest == null }) return true
        val q = chain.byId(p.next) ?: return false; val off = at.distanceTo(q.centre.value)
        return off < own && off <= (q.guest?.dot ?: PivotChain.DOT_RADIUS) + if (chain.pulls) 2f else PivotChain.HIT_SLOP
    }

    companion object {
        /** The pieces' ids of the two apparatuses: [FIRST], and one more. No pivot comes near them. */
        const val FIRST = 1_000_000
        private const val TINY = 1e-2f
        /** At its shortest, this much of the arrow's straight part is left, dp. */
        private const val STUB = 2f
    }
}

/** The pieces that hung on the apparatus as their host hang on [p], which is the same apparatus, now one of them. */
internal fun PivotChain.enter(p: ChainPivot, hosting: Boolean) {
    seatGuest(p)
    if (!hosting) return
    for (q in pivots) {
        if (q.parent == PivotChain.HOST) { q.parent = p.id; q.beyond = null; p.folded = false }
        if (q.next == PivotChain.HOST) q.next = p.id
    }
    byId(hostNext)?.let { q -> leadFrom(null); if (pivots.none { it.parent == p.id }) { p.next = q.id; p.folded = false } }
    turnThrough()
}

/** More is joined to the apparatus on its wall than a host can hold together: a chain on both sides of it. */
internal val PivotChain.crowded: Boolean get() = hostNext != null && pivots.any { it.next == PivotChain.HOST || it.parent == PivotChain.HOST } || hostJoined && pivots.any { it.next == PivotChain.HOST }

/** Whether everything joined to [p] can be joined to a host as well, the way it is: one link, or circles that meet it. */
internal fun PivotChain.hostable(p: ChainPivot): Boolean {
    if (pivots.any { it.stem == p.id || it.rim == p.id || it.touch == p.id } || p.stem != null || p.touch != null || p.rim != null || inRods(p)) return false
    val kids = pivots.count { it.parent == p.id }; val last = before(p)
    return when {
        meets(p) -> p.next == null && last == null && (p.parent == null || kids == 0 && byId(p.parent)?.parent.let { byId(p.parent) != null && it == null })
        last != null -> p.next == null && (p.folded || racks && before(last) == null && last.stem == null)
        else -> p.next != null
    }
}

/** [p]'s apparatus is no piece any more: what can be joined to a host stays joined to it ([hostable]: all of it), and the rest stands free. */
internal fun PivotChain.leaveToHost(p: ChainPivot) {
    val after = byId(p.next); val kids = pivots.filter { it.parent == p.id }; val up = byId(p.parent); val at = joints(true)
    val lead = leadOf(p); val loop = lead.loop; val last = before(p); val string = p.next == null && last != null && (isString(lead) || hostable(p))
    remove(p.id)
    if (hostTaken) return
    when {
        after != null -> leadFrom(after.id)
        string && last != null -> { last.next = PivotChain.HOST; lead.loop = loop }
        kids.isNotEmpty() -> for (q in kids) { q.parent = PivotChain.HOST; q.beyond = null }
        up != null && up.parent == null -> at.firstOrNull { it.from == p.id }?.let { j ->
            up.side = if ((up.centre.target - p.centre.target).dot(j.at - p.centre.target) >= 0f) 1 else -1
            up.parent = PivotChain.HOST; up.beyond = null
        }
    }
}
