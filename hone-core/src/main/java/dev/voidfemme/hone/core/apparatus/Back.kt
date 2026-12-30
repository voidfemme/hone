package dev.voidfemme.hone.core.apparatus

/*
 * A pivot set back as it came out of the supply (an experiment; voidfemme, 12/29), as a tap slides the
 * apparatus's legs and arrow in. Its dot stays where it is.
 */

/** It is joined to nothing, and is a plain pivot. */
fun PivotChain.canSetBack(p: ChainPivot): Boolean = p.guest == null && p.machine == null && !linked(p) && !meets(p)

/** Its arrow up, at its first reach, neither tipped nor folded. Whether that changed anything. */
fun PivotChain.setBack(p: ChainPivot): Boolean {
    if (!canSetBack(p)) return false
    val up = -HALF_PI_F
    if (!p.folded && p.tilt == 0f && kotlin.math.abs(angleDelta(p.arm.angle, up)) < 1e-4f && kotlin.math.abs(p.freeLength - PivotChain.DEFAULT_RADIUS) < 1e-3f) return false
    p.folded = false; p.stays = null
    tip(p, 0f)
    p.arm.angle = up; p.freeLength = PivotChain.DEFAULT_RADIUS
    turnThrough()
    onCue?.invoke(Cue(CueKind.UNFOLD))
    return true
}
