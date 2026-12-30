package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs

/*
 * One way out of every joint (an experiment, PivotChain.pulls; voidfemme, 12/29): pull the arrow's tip off
 * it, or tap its red mark. A tip on a dot comes off that dot, and the dot stays where it is: to move the dot,
 * drag the dot. A tip on a meeting comes off when it is pulled away from the curve; turned along its own
 * circle it goes round as ever, and the meeting stays.
 */

/** The meeting that [p]'s tip sits on, or null. (An ellipse's second arrow has its own, [ChainPivot.touch].) */
fun PivotChain.meetingUnderTip(p: ChainPivot): PivotChain.Joint? {
    if (linked(p) || p.folded) return null
    val t = tip(p, true)
    return joints(true).filter { it.pole == null && (it.from == p.id || it.to == p.id) && it.at.distanceTo(t) <= ON }.minByOrNull { it.at.distanceTo(t) }
}
/** A tip let go this near its meeting, dp, still sits on it. */
private const val ON = PivotChain.JOIN_REACH

/** A hand on the arrow [p], whose tip sits on [joint]. */
internal class PullOff(private val chain: PivotChain, private val p: ChainPivot, private val joint: PivotChain.Joint) {
    private val from = chain.tip(p, true)
    enum class Way { HOLDS, OFF, ROUND }

    /** Where the tip goes while the meeting holds on to it: along its circle only. */
    fun along(want: Vec2): Vec2 = p.centre.target.let { c -> (want - c).takeIf { it.length() > 1e-3f }?.let { c + it.normalized() * chain.radius(p, true) } ?: want }

    /** What a hand that wants the tip at [want] is doing: near the meeting nothing yet; then pulling it off, or turning it round. */
    fun way(want: Vec2): Way {
        val v = want - from
        if (v.length() <= PivotChain.JOIN_REACH * PivotChain.LET_GO) return Way.HOLDS
        val out = (from - p.centre.target).normalized()
        return if (abs(v.dot(out)) >= abs(v.dot(out.perpendicular()))) Way.OFF else Way.ROUND
    }
    fun off() = chain.part(joint)
}
