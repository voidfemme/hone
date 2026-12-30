package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs

/*
 * Ellipses among chained curves (an experiment). The curve a string draws round its pins is a rail
 * like any other: a pivot's tip clicks onto it where the pivot's circle touches it, and the pen
 * goes on from one to the other.
 *
 * A circle has one reach, so it can only be fitted to one other curve that way. To touch a second
 * ellipse it is the string that gives: it takes the length that makes its curve touch the circle,
 * and from then on it rests there ([ChainPivot.rim]).
 */
class StringRails(private val chain: PivotChain, /** The number of the rail that [lead]'s string makes. */ private val idOf: (lead: Int) -> Int) {
    private class Made(val of: StringLoop, val way: Way)
    private val made = HashMap<Int, Made>()

    fun track(lead: Int): Track? {
        val l = chain.byId(lead)?.let { chain.string(it) }
        if (l == null) { made.remove(lead); return null }
        val m = made[lead]?.takeIf { it.of === l.base } ?: Made(l.base, Way(l.base.outline)).also { made[lead] = it }
        return Track(idOf(lead), m.way, l.shift, false)
    }
    fun near(at: Vec2, reach: Float): List<Track> = chain.leads().filter { it.loop != null }.mapNotNull { track(it.id) }.filter { it.distance(at) <= reach }
}

/** What a string's rail is numbered, while [Tracks] has it. */
private fun PivotChain.rimTrack(lead: ChainPivot): Track? = tracks?.loop(lead.id)

internal fun PivotChain.rimJoints(target: Boolean): List<PivotChain.Joint> {
    if (pivots.none { it.rim != null }) return emptyList()
    return pivots.mapNotNull { l ->
        val q = byId(l.rim) ?: return@mapNotNull null
        val t = rimTrack(l) ?: return@mapNotNull null
        PivotChain.Joint(q.id, t.id, centre(q, target) + Vec2.fromAngle(l.rimAt.toFloat()) * radius(q, target))
    }
}

/** Whether what [p] hangs off or, for the first pin of a string ([string]), what the string rests on, comes in the end to [goal]'s circle, or to [loop]'s string. */
internal fun PivotChain.leansOn(p: ChainPivot, string: Boolean, goal: ChainPivot?, loop: ChainPivot?): Boolean {
    var at = p; var s = string; var n = 0
    while (n++ <= 2 * pivots.size + 2) {
        if (if (s) at === loop else at === goal) return true
        if (s) { at = byId(at.rim) ?: return false; s = false; continue }
        val up = at.parent ?: return false
        if (up > PivotChain.HOST) at = byId(up) ?: return false
        else { at = byId(tracks?.lead(up)) ?: return false; s = true }
    }
    return true
}

/** Where on the circle ([c], [r]), near angle [from], a string round [pins] is shortest ([inside]: longest): its curve touches the circle there. The angle, and that length. */
internal fun touch(pins: List<Vec2>, c: Vec2, r: Float, from: Double, inside: Boolean): Pair<Double, Double> {
    val k = if (inside) -1.0 else 1.0
    fun f(t: Double) = k * StringLoop.around(pins, c.x + r * kotlin.math.cos(t), c.y + r * kotlin.math.sin(t))
    var t = from; var d = f(t); var step = 0.1; var n = 0
    while (step > 1e-6 && n++ < 400) {
        val up = f(t + step); val down = f(t - step)
        if (up < d && up <= down) { t += step; d = up } else if (down < d) { t -= step; d = down } else step /= 2
    }
    return t to k * d
}

/** Every string that rests on a circle takes the length it needs to touch it, as they stand now. */
internal fun PivotChain.rest() {
    val on = pivots.filter { it.rim != null }
    repeat(on.size) {
        for (l in on) {
            val q = byId(l.rim); val had = l.loop
            if (q == null || had == null || !isString(l)) { l.rim = null; continue }
            val pins = pins(l)
            val (t, long) = touch(pins, q.centre.value, radius(q), l.rimAt, l.rimIn)
            if (StringLoop.fits(pins, long)) { l.loop = long; l.rimAt = t }
            // it can't be as short as that: it comes off, and goes loose when it doesn't even go round
            else if (still(l, q)) { l.rim = null; onCue?.invoke(Cue(CueKind.PART)); if (!StringLoop.fits(pins, had)) loosen(l) }
        }
    }
    // a string that went, or got too short, lets go of the tips on it; they stay as they are
    val t = tracks ?: return
    for (p in pivots) p.parent?.takeIf { it < PivotChain.HOST }?.let { t.lead(it) }?.let { id ->
        val l = byId(id); val long = l?.loop
        if (l == null || long == null || !isString(l) || l.rim == null && !StringLoop.fits(pins(l, true), long)) unhang(p)
    }
}
/** Neither is on its way anywhere. */
private fun PivotChain.still(l: ChainPivot, q: ChainPivot) = (from(l) + q).all { it.centre.value.distanceTo(it.centre.target) < 0.5f }

/** [p]'s circle, already fitted to another curve, near a string's at [want]: the string that would come to rest on it, or null. */
internal class RimMeeting(val lead: ChainPivot, val track: Int, val distance: Float, val at: Vec2, val angle: Double, val length: Double, val inside: Boolean)

internal fun PivotChain.rimNear(p: ChainPivot, want: Vec2): RimMeeting? {
    val all = tracks ?: return null
    val c = p.centre.target; val r = radius(p, true); val a = (want - c).angle(); val w = c + Vec2.fromAngle(a) * r
    if (w.distanceTo(want) > 2 * PivotChain.JOIN_REACH) return null
    return all.near(w, PivotChain.JOIN_REACH).flatMap { t ->
        val l = byId(all.lead(t.id)) ?: return@flatMap emptyList()
        if (l.rim != null || p.parent == t.id || leansOn(p, false, null, l) || pivots.any { it.touch != null } && relies(listOf(p), from(l))) return@flatMap emptyList()
        val pins = pins(l, true)
        listOf(false, true).mapNotNull { inside ->
            val (at, long) = touch(pins, c, r, a.toDouble(), inside); val spot = c + Vec2.fromAngle(at.toFloat()) * r
            RimMeeting(l, t.id, t.distance(spot), spot, at, long, inside).takeIf { it.distance <= PivotChain.JOIN_REACH && spot.distanceTo(w) <= 2.5f * PivotChain.JOIN_REACH && StringLoop.fits(pins, long) }
        }
    }.minByOrNull { it.distance }
}

/** [p] is about to be carried and only a string rests on its circle: they change places, so that the ellipse stays as it is and the circle gives way. */
internal fun PivotChain.restsOn(p: ChainPivot) {
    if (p.parent != null) return
    val l = pivots.filter { it.rim == p.id }.singleOrNull() ?: return
    val j = rimJoints(true).firstOrNull { it.from == p.id } ?: return
    val (side, at) = rimTrack(l)?.touching(p.centre.target, j.at) ?: return
    if (at.distanceTo(j.at) > 1f) return
    l.rim = null; p.parent = tracks?.loop(l.id)?.id; p.side = side; p.beyond = null
}

/** Some lines are no longer rails (a switch went off): what was on them lets go and stays as it is. */
fun PivotChain.dropLost() {
    for (l in pivots) if (l.rim != null && rimTrack(l) == null) l.rim = null
    for (p in pivots) if (p.touch.let { it != null && it < PivotChain.HOST && tracks?.track(it) == null }) letGo(p)
    for (p in pivots) p.parent?.takeIf { it < PivotChain.HOST && tracks?.track(it) == null }?.let { unhang(p) }
}

/** The meeting whose red line is under [at], or null. */
fun PivotChain.jointAt(at: Vec2, reach: Float = PivotChain.HIT_SLOP): PivotChain.Joint? =
    joints().filter { it.at.distanceTo(at) <= reach }.minByOrNull { it.at.distanceTo(at) }

/** Undoes meeting [j]: both stay as they are, free. */
fun PivotChain.part(j: PivotChain.Joint) {
    val l = pivots.firstOrNull { it.rim == j.from && rimTrack(it)?.id == j.to }
    val p = pivots.firstOrNull { it.touch == j.to && tracks?.curve(leadOf(it).id) == j.from }
    if (p != null) letGo(p) else if (l != null) { l.rim = null; onCue?.invoke(Cue(CueKind.PART)) } else byId(j.from)?.let { part(it) }
}
