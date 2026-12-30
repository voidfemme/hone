package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs


/**
 * A snapshot of everything that positions the apparatus. The engine builds one from its
 * targets (to test a move before accepting it) and one from its current values (to draw).
 *
 * [angle] is the bar axis direction (0 = bars left/right). [triAngle] is the triangle's
 * world direction (PI/2 = pointing down). [unfold] is 0 when compact, 1 when unfolded.
 */
data class Pose(
    val pivot: Vec2,
    val angle: Float,
    val triAngle: Float,
    val triExt: Float,
    val ext0: Float,
    val ext1: Float,
    val unfold: Float,
    /** 0 = bars apart, 1 = bars closed together behind the red dot (cursor mode). */
    val close: Float = 0f,
    /** Uniform size of the whole apparatus around the pivot. 1 = normal, smaller in cursor mode. */
    val size: Float = 1f,
    /**
     * 0 = the apparatus's own widths, 1 = the cursor's thin form: the bars, the red
     * dot and the triangle are [ApparatusGeometry.CURSOR_SLIM] as wide, and the red dot rides up
     * to the top of the bars (the bars and triangle slide down under it).
     */
    val slim: Float = 0f,
    /**
     * Which way [unfold] is heading. The parts don't move together: opening, the bars part
     * first, then the red circle grows, then the triangle slides down; folding, the triangle
     * comes up first, then the bars and circle close round it (the folded emblem's timing).
     */
    val opening: Boolean = true,
    /** 1 = the triangle lies on the far side of its tip and points back at the red dot (a circle smaller than the triangle). */
    val inside: Float = 0f,
) {
    /** How far the bars have parted, 0..1. */
    val barUnfold: Float get() = stagger(unfold, opening, Stagger.BARS)
    /** How far the triangle has dropped, 0..1. */
    val triUnfold: Float get() = stagger(unfold, opening, Stagger.TRIANGLE)
    /** How far the red circle has grown, 0..1. */
    val ringUnfold: Float get() = stagger(unfold, opening, Stagger.RING)

    fun ext(i: Int) = if (i == 0) ext0 else ext1
    fun withExt(i: Int, v: Float) = if (i == 0) copy(ext0 = v) else copy(ext1 = v)
}

enum class Stagger(val openFrom: Float, val openTo: Float, val foldFrom: Float, val foldTo: Float) {
    // Windows of the overall unfold value (0 folded .. 1 open) in which each part moves.
    // Folding runs the value from 1 down to 0, so a window near 1 moves first.
    BARS(0.0f, 0.65f, 0.0f, 0.75f),
    RING(0.15f, 0.8f, 0.0f, 0.7f),
    TRIANGLE(0.35f, 1.0f, 0.3f, 1.0f),
}

fun stagger(t: Float, opening: Boolean, part: Stagger): Float {
    val (a, b) = if (opening) part.openFrom to part.openTo else part.foldFrom to part.foldTo
    return ((t - a) / (b - a)).coerceIn(0f, 1f)
}

/** Bar 0 sits on the negative side of the axis, bar 1 on the positive side. */
fun barDir(i: Int): Float = if (i == 0) -1f else 1f

/**
 * Kinematics: where every part is, given a Pose. Pure geometry, no state, no time.
 * Works in apparatus-local terms (pivot at the origin) and converts to workspace at the end.
 */
class ApparatusKinematics(val dims: ApparatusDims) {

    fun halfSep(unfold: Float) = lerp(dims.compactHalfSep, dims.openHalfSep, unfold)

    /** How much of its width everything keeps in this pose: 1, or less as it thins into the cursor. */
    fun widthFactor(pose: Pose) = lerp(1f, ApparatusGeometry.CURSOR_SLIM, pose.slim)

    /** Half a bar's width (unscaled by [Pose.size]), thinner in the cursor's thin form. */
    fun barHalfWidth(pose: Pose) = dims.barHalfWidth * widthFactor(pose)

    /**
     * How far the bars and the triangle have slid down under the red dot (unscaled by [Pose.size]):
     * 0 normally; in the cursor's thin form, far enough that the dot sits at the top of the bars,
     * its top edge level with theirs.
     */
    fun slimDrop(pose: Pose) = pose.slim * (-dims.barTop - dims.pivotRadius * ApparatusGeometry.CURSOR_SLIM)

    /** Bar centre distance from the pivot, including cursor mode's closing: at 1 the bars touch at the pivot line. */
    fun halfSep(pose: Pose) = lerp(halfSep(pose.barUnfold), barHalfWidth(pose), pose.close)
    fun triBase(unfold: Float) = lerp(dims.triCompactBase, dims.triOpenBase, unfold)

    /** The red circle's radius: 12 units folded, a little bigger open (still clear of the bars). */
    fun pivotRadius(pose: Pose) =
        // as the bars close behind it into the cursor, it settles back to 12, the closed bars' half width
        lerp(lerp(dims.pivotRadius, dims.openPivotRadius, pose.ringUnfold), dims.pivotRadius, pose.close) * widthFactor(pose) * pose.size

    /** Distance along the axis from the pivot to a bar's outer face (its contact edge). */
    fun contactDistance(pose: Pose, i: Int) = (halfSep(pose) + pose.ext(i) + barHalfWidth(pose)) * pose.size

    /** A free bar's outer face, on the axis line. This is the point that anchors on a wall. */
    fun freeContact(pose: Pose, i: Int): Vec2 =
        pose.pivot + Vec2.fromAngle(pose.angle) * (barDir(i) * contactDistance(pose, i))

    /** Local (along-axis, down-the-bars) to workspace. */
    fun localToWorkspace(pose: Pose, local: Vec2): Vec2 {
        val axis = Vec2.fromAngle(pose.angle)
        return pose.pivot + (axis * local.x + axis.perpendicular() * local.y) * pose.size
    }

    fun freeBarCorners(pose: Pose, i: Int): List<Vec2> {
        val d = barDir(i)
        val center = halfSep(pose) + pose.ext(i)
        val hw = barHalfWidth(pose)
        val near = d * (center - hw)
        val far = d * (center + hw)
        val top = dims.barTop + slimDrop(pose)
        val bottom = dims.barBottom + slimDrop(pose)
        return listOf(
            Vec2(near, top), Vec2(far, top),
            Vec2(far, bottom), Vec2(near, bottom),
        ).map { localToWorkspace(pose, it) }
    }

    /** An anchored bar lies flat against its wall, outer face on the hinge. */
    fun anchoredBarCorners(hinge: Vec2, side: Side, tangentOffset: Vec2): List<Vec2> {
        val center = hinge + side.inward * dims.barHalfWidth + tangentOffset
        val across = side.inward * dims.barHalfWidth
        val along = side.tangent * ((dims.barBottom - dims.barTop) / 2f)
        return listOf(center - across - along, center + across - along, center + across + along, center - across + along)
    }

    /** Base corners first, tip last. */
    fun triangleVertices(pose: Pose): List<Vec2> {
        val u = Vec2.fromAngle(pose.triAngle)
        val n = u.perpendicular()
        // (in the cursor's thin form the triangle points straight down, so sliding it down is along its own axis)
        val tip = triBase(pose.triUnfold) + pose.triExt + slimDrop(pose) + dims.triHeight
        val turned = 1f - 2f * pose.inside
        val base = if (pose.inside == 0f) triBase(pose.triUnfold) + pose.triExt + slimDrop(pose) else tip - dims.triHeight * turned
        val halfBase = dims.triHalfBase * widthFactor(pose) * pose.size * if (pose.inside == 0f) 1f else abs(turned)
        return listOf(
            pose.pivot + u * (base * pose.size) + n * halfBase,
            pose.pivot + u * (base * pose.size) - n * halfBase,
            pose.pivot + u * ((if (pose.inside == 0f) base + dims.triHeight else tip) * pose.size),
        )
    }

    fun tipDistance(pose: Pose) = (triBase(pose.triUnfold) + pose.triExt + slimDrop(pose) + dims.triHeight) * pose.size
    fun tip(pose: Pose): Vec2 = pose.pivot + Vec2.fromAngle(pose.triAngle) * tipDistance(pose)

    /** Points that must stay inside the workspace. Anchored bars are already on the wall, so they're skipped. */
    fun extentPoints(pose: Pose, includeBar: (Int) -> Boolean): List<Vec2> {
        val r = pivotRadius(pose)
        val pts = mutableListOf(
            pose.pivot + Vec2(r, 0f), pose.pivot + Vec2(-r, 0f),
            pose.pivot + Vec2(0f, r), pose.pivot + Vec2(0f, -r),
        )
        pts += triangleVertices(pose)
        for (i in 0..1) if (includeBar(i)) pts += freeBarCorners(pose, i)
        return pts
    }
}

/** Point-in-convex-polygon (any winding). */
fun polygonContains(poly: List<Vec2>, p: Vec2): Boolean {
    var sign = 0
    for (k in poly.indices) {
        val a = poly[k]
        val b = poly[(k + 1) % poly.size]
        val cross = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
        val s = if (cross > 0f) 1 else if (cross < 0f) -1 else 0
        if (s != 0) {
            if (sign == 0) sign = s else if (s != sign) return false
        }
    }
    return true
}

/** Distance from [p] to segment [a]-[b]. */
fun distanceToSegment(p: Vec2, a: Vec2, b: Vec2): Float {
    val ab = b - a
    val lenSq = ab.dot(ab)
    if (lenSq < 1e-9f) return p.distanceTo(a)
    val t = ((p - a).dot(ab) / lenSq).coerceIn(0f, 1f)
    return p.distanceTo(a + ab * t)
}

fun distanceToPolygon(poly: List<Vec2>, p: Vec2): Float {
    if (polygonContains(poly, p)) return 0f
    return poly.indices.minOf { distanceToSegment(p, poly[it], poly[(it + 1) % poly.size]) }
}

private fun cross(o: Vec2, a: Vec2, b: Vec2) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

/** True when segments a-b and c-d cross or touch. */
fun segmentsIntersect(a: Vec2, b: Vec2, c: Vec2, d: Vec2): Boolean {
    val d1 = cross(a, b, c); val d2 = cross(a, b, d)
    val d3 = cross(c, d, a); val d4 = cross(c, d, b)
    if (((d1 > 0f && d2 < 0f) || (d1 < 0f && d2 > 0f)) && ((d3 > 0f && d4 < 0f) || (d3 < 0f && d4 > 0f))) return true
    fun onSeg(p: Vec2, q: Vec2, r: Vec2) =
        r.x >= minOf(p.x, q.x) && r.x <= maxOf(p.x, q.x) && r.y >= minOf(p.y, q.y) && r.y <= maxOf(p.y, q.y)
    return (d1 == 0f && onSeg(a, b, c)) || (d2 == 0f && onSeg(a, b, d)) ||
        (d3 == 0f && onSeg(c, d, a)) || (d4 == 0f && onSeg(c, d, b))
}

/** Distance between two convex polygons: 0 when they overlap or touch. */
fun polygonDistance(a: List<Vec2>, b: List<Vec2>): Float {
    for (i in a.indices) for (j in b.indices) {
        if (segmentsIntersect(a[i], a[(i + 1) % a.size], b[j], b[(j + 1) % b.size])) return 0f
    }
    if (a.any { polygonContains(b, it) } || b.any { polygonContains(a, it) }) return 0f
    var best = Float.MAX_VALUE
    for (p in a) for (j in b.indices) best = minOf(best, distanceToSegment(p, b[j], b[(j + 1) % b.size]))
    for (p in b) for (i in a.indices) best = minOf(best, distanceToSegment(p, a[i], a[(i + 1) % a.size]))
    return best
}

/**
 * A lower bound on the distance between two polygons: the gap between the boxes around them
 * (0 when the boxes overlap). Cheap, and never more than [polygonDistance].
 */
fun boxGap(a: List<Vec2>, b: List<Vec2>): Float {
    var ax0 = Float.MAX_VALUE; var ay0 = Float.MAX_VALUE; var ax1 = -Float.MAX_VALUE; var ay1 = -Float.MAX_VALUE
    for (p in a) { if (p.x < ax0) ax0 = p.x; if (p.x > ax1) ax1 = p.x; if (p.y < ay0) ay0 = p.y; if (p.y > ay1) ay1 = p.y }
    var bx0 = Float.MAX_VALUE; var by0 = Float.MAX_VALUE; var bx1 = -Float.MAX_VALUE; var by1 = -Float.MAX_VALUE
    for (p in b) { if (p.x < bx0) bx0 = p.x; if (p.x > bx1) bx1 = p.x; if (p.y < by0) by0 = p.y; if (p.y > by1) by1 = p.y }
    val dx = maxOf(0f, bx0 - ax1, ax0 - bx1)
    val dy = maxOf(0f, by0 - ay1, ay0 - by1)
    return kotlin.math.hypot(dx, dy)
}

/**
 * Air (dp) left over when a shortcut decides a clearance question without the exact distance,
 * so float rounding can never make a shortcut answer differ from the exact test.
 */
internal const val CLEAR_SLACK = 0.05f
