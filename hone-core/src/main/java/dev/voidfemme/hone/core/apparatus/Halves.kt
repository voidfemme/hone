package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/*
 * The red dot between the calipers' legs (an experiment; voidfemme, 12/29: "communicate the distance of the red dot in
 * relation to the two caliper legs"). In the middle, the two halves of the measuring line bear the same tick, as equal
 * lengths do in a geometry book. Out of the middle, each half says how long it is.
 */

/** Whether the dot is in the middle between its two legs, but for less than anyone can see. */
fun ApparatusEngine.centred(pose: Pose = currentPose()): Boolean = abs(pose.ext0 - pose.ext1) < 0.5f

/** From the red dot to leg [i]'s red tip, on the measuring line, as the calipers read. */
fun ApparatusEngine.half(i: Int, pose: Pose = currentPose()): Float = pose.pivot.distanceTo(tipPoint(i, pose))

/** The tick across half [i], in the middle of its open stretch: from, to. */
fun ApparatusEngine.halfTick(i: Int, pose: Pose = currentPose(), size: Float = 4f): Pair<Vec2, Vec2> {
    val u = Vec2.fromAngle(pose.angle); val c = pose.pivot + u * (barDir(i) * (open(pose) + inner(i, pose)) / 2f); val n = u.perpendicular() * size
    return c - n to c + n
}

/**
 * Where half [i]'s length is written: along the line, upright, on the side of it the arrow is on (the whole width is on
 * the other), between the dot and the leg, or past the leg where there is no room for it. [halfW], [halfH]: half its size.
 */
fun ApparatusEngine.halfSpot(i: Int, halfW: Float, halfH: Float, pose: Pose = currentPose()): ApparatusEngine.ReadingSpot {
    val a = upright(pose.angle); val up = Vec2(sin(a), -cos(a))
    val from = open(pose) + 4f; val to = inner(i, pose) - 4f; val fits = to - from >= 2f * halfW
    val along = if (fits) (from + to) / 2f else inner(i, pose) + 2f * dims.barHalfWidth * pose.size + 6f + halfW
    val side = if ((kin.tip(pose) - pose.pivot).dot(up) > 0f) 1f else -1f
    return ApparatusEngine.ReadingSpot(pose.pivot + Vec2.fromAngle(pose.angle) * (barDir(i) * along) + up * (if (fits) (halfH + 2f) * side else 0f), a)
}

private fun ApparatusEngine.open(pose: Pose) = kin.pivotRadius(pose)
private fun ApparatusEngine.inner(i: Int, pose: Pose) = (kin.halfSep(pose) + pose.ext(i) - dims.barHalfWidth) * pose.size
private fun upright(angle: Float): Float { var a = angle; while (a > HALF_PI_F + 1e-3f) a -= PI_F; while (a <= -HALF_PI_F + 1e-3f) a += PI_F; return a }
