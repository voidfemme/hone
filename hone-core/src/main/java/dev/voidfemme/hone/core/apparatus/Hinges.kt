package dev.voidfemme.hone.core.apparatus

import kotlin.math.max

/*
 * The second arrow of an ellipse joins other curves (an experiment; voidfemme, 12/29: "it's like one single
 * pivot with a hinge in the arrow. The secondary arrow should be free to connect on another side of the ellipse").
 *
 * What a linked chain draws goes through its last arrow's tip. Where that tip clicks onto another curve, the two
 * curves have to touch, not cross, so that a line can go on from one to the other. At any moment the whole
 * chain turns, for its tip, about one place ([PivotChain.Gears.pole]): the tip goes square to the line from there. So the curve
 * touches the other one just where a circle round that place would, and that place doesn't depend on the last arrow at all.
 * The dots stay where they are, and the last arrow takes the length and the way that reach it.
 */

/** Whether [p]'s arrow is the one that draws at the end of a linked chain, so that it can join another curve. */
private fun PivotChain.draws(p: ChainPivot): Boolean {
    if (tracks == null || p.next != null || p.folded || p.machine != null || before(p) == null || inRods(p)) return false
    val lead = leadOf(p)
    return lead.id != hostNext && !racked(lead) && from(lead).last() === p
}

private fun PivotChain.pole(p: ChainPivot): Vec2? = if (draws(p)) gearsOf(leadOf(p))?.pole() else null

/** The pieces that make rail [id]: none for a line on the page. */
private fun PivotChain.makers(id: Int): List<ChainPivot> =
    if (id > PivotChain.HOST) listOfNotNull(byId(id)) else byId(tracks?.lead(id) ?: tracks?.turns(id))?.let { from(it) } ?: emptyList()

/** Whether where any of [these] stand, or how large they are, follows in the end from one of [on]. */
internal fun PivotChain.relies(these: Collection<ChainPivot>, on: Collection<ChainPivot>): Boolean {
    val seen = HashSet<ChainPivot>(); val todo = ArrayDeque(these)
    while (todo.isNotEmpty()) {
        val a = todo.removeFirst(); if (!seen.add(a)) continue
        if (a in on) return true
        todo += web(a)
        for (id in listOfNotNull(a.parent, a.rim, a.touch)) todo += makers(id)
    }
    return false
}

private fun foot(rail: PivotChain.Rail, pole: Vec2, near: Vec2): Vec2? =
    if (rail is Coil) rail.touching(pole, near) else if (rail is Track) rail.touching(pole, near)?.second else rail.sides.toList().mapNotNull { rail.meet(pole, it) }.minByOrNull { it.distanceTo(near) }

private fun place(p: ChainPivot, at: Vec2, pole: Vec2): Boolean {
    val v = at - p.centre.value
    if (v.length() < (if (p.guest == null) p.least / 2 else p.least)) return false
    p.arm.angle = v.angle(); p.freeLength = v.length(); p.stays = null; p.spot = at; p.pole = pole
    return true
}

/** A curve that [p]'s tip at [want] would click onto: its number, and where they would touch. */
internal class Catch(val rail: Int, val at: Vec2, val pole: Vec2)

internal fun PivotChain.catchNear(p: ChainPivot, want: Vec2): Catch? {
    val all = tracks ?: return null; val pole = pole(p) ?: return null
    // on one already, it slides along that and holds on until it is pulled well off it
    p.touch?.let { id ->
        val r = railOf(id)
        if (r != null && r.distance(want) <= PivotChain.JOIN_REACH * PivotChain.LET_GO) foot(r, pole, want)?.let { return Catch(id, it, pole) }
    }
    val mine = web(p)
    val lines = all.near(want, PivotChain.JOIN_REACH).map { it.id }
    // a pivot's circle by its tip, as ever
    val tips = pivots.filter { it !in mine && !it.folded && !linked(it) && (if (leans(it)) coil(it, true)!!.distance(want) else tip(it).distanceTo(want)) <= PivotChain.JOIN_REACH }.map { it.id }
    return (lines + tips).filter { id -> makers(id).let { m -> m.none { it in mine } && !relies(m, mine) } }
        .mapNotNull { id -> foot(railOf(id) ?: return@mapNotNull null, pole, want)?.let { Catch(id, it, pole) } }
        .filter { it.at.distanceTo(want) <= CATCH && it.at.distanceTo(p.centre.value) >= p.least }
        .minByOrNull { it.at.distanceTo(want) }
}

/** [p]'s tip goes onto [c]. */
internal fun PivotChain.catch(p: ChainPivot, c: Catch) {
    val new = p.touch != c.rail
    if (!place(p, c.at, c.pole)) return
    p.touch = c.rail
    if (new) byId(c.rail)?.let { q -> swing(q, c.at, q.centre.target) }
    turnThrough()
    if (new) onCue?.invoke(Cue(CueKind.CONNECT))
}

/** [p]'s tip comes off the curve it is on; its arrow stays as it is. */
internal fun PivotChain.letGo(p: ChainPivot) {
    if (p.touch == null) return
    p.touch = null; p.freeLength = max(p.least, p.freeLength)
    onCue?.invoke(Cue(CueKind.PART))
}

/** Every last arrow that is on a curve reaches to where the two touch, as everything stands now. */
internal fun PivotChain.lean() {
    val on = pivots.filter { it.touch != null }
    repeat(on.size) {
        for (p in on) {
            val id = p.touch ?: continue
            // the pen is turning it: it is back where it was when that is over
            if (leadOf(p).id == spinning) continue
            val rail = railOf(id); val pole = pole(p); val m = makers(id); val mine = web(p)
            val at = if (rail == null || pole == null || m.any { it in mine } || relies(m, mine)) null else foot(rail, pole, tip(p))
            if (at == null || !place(p, at, pole!!)) letGo(p)
        }
    }
}

/** What the chains draw that end on another curve, as they touch it. */
internal fun PivotChain.touchJoints(): List<PivotChain.Joint> = pivots.mapNotNull { p ->
    val to = p.touch ?: return@mapNotNull null
    tracks?.curve(leadOf(p).id)?.let { PivotChain.Joint(it, to, p.spot, p.pole) }
}

/** The joined curve of a chain that the pen at [at] is on, when it is nearer than what else would turn that chain ([grip]); the pen can go on from it to the others. */
internal fun PivotChain.curveUnder(at: Vec2, reach: Float, grip: PivotChain.Grip?): Int? {
    val t = tracks ?: return null
    if (pivots.none { it.touch != null || it.parent.let { up -> up != null && up < PivotChain.HOST } }) return null
    val id = railAt(at, reach)?.takeIf { t.turns(it) != null } ?: return null
    if (grip == null) return id
    // the drawing arrow's tip is on the curve as well, and that is the same line
    val own = grip.lead.id == t.turns(id) && grip.way == 0 && grip.arm > 0 && grip.arm == from(grip.lead).size - 1
    return id.takeIf { own || railOf(id)!!.distance(at) < grip.distance }
}

/** How far along a curve a tip let go near it slides to where the two touch, dp. */
private const val CATCH = 36f
