package dev.voidfemme.hone.core.apparatus

import kotlin.math.min

/** The four walls of the workspace. [inward] points into the workspace; [tangent] runs along the wall. */
enum class Side(val inward: Vec2, val tangent: Vec2) {
    LEFT(Vec2(1f, 0f), Vec2(0f, 1f)),
    RIGHT(Vec2(-1f, 0f), Vec2(0f, 1f)),
    TOP(Vec2(0f, 1f), Vec2(1f, 0f)),
    BOTTOM(Vec2(0f, -1f), Vec2(1f, 0f)),
}

/** A plain axis-aligned rectangle in workspace units. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun contains(p: Vec2, margin: Float = 0f) =
        p.x >= left + margin && p.x <= right - margin && p.y >= top + margin && p.y <= bottom - margin
}

data class RayHit(val distance: Float, val point: Vec2, val side: Side)

/**
 * The workspace in workspace units (dp, origin at the window's top-left).
 * Drawing, hit testing and the physics all read these same numbers,
 * so the storage square you see is the storage square the engine uses.
 */
data class WorkspaceBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val storageLeft: Float,
    val storageTop: Float,
    val storageSize: Float,
) {
    val width get() = right - left
    val height get() = bottom - top
    val storageRight get() = storageLeft + storageSize
    val storageBottom get() = storageTop + storageSize

    /** One apparatus unit (the 100-unit viewbox in ApparatusGeometry) in dp. */
    val apparatusScale get() = storageSize / ApparatusViewbox

    val frame get() = Box(left, top, right, bottom)

    /** True when the storage square sits inside the workspace (the desktop layout), false for a tray outside it. */
    val storageInside get() = storageLeft >= left && storageRight <= right && storageTop >= top && storageBottom <= bottom

    /**
     * The way between the workspace and a storage square outside it: the square, stretched
     * across the gap until it overlaps the workspace by its own size. The apparatus may be
     * anywhere in here as well as in the workspace.
     */
    val corridor: Box
        get() {
            val inL = storageLeft.coerceIn(left, maxOf(left, right - storageSize))
            val inT = storageTop.coerceIn(top, maxOf(top, bottom - storageSize))
            return Box(
                minOf(storageLeft, inL), minOf(storageTop, inT),
                maxOf(storageRight, inL + storageSize), maxOf(storageBottom, inT + storageSize),
            )
        }

    /** Every point inside the workspace, or (for a tray outside it) every point inside the corridor. */
    fun allows(points: List<Vec2>, margin: Float = 0f): Boolean =
        points.all { contains(it, margin) } || (!storageInside && points.all { corridor.contains(it, margin) })

    fun contains(p: Vec2, margin: Float = 0f): Boolean =
        p.x >= left + margin && p.x <= right - margin && p.y >= top + margin && p.y <= bottom - margin

    /** Positive [margin] grows the square, negative shrinks it (used for hysteresis). */
    fun storageContains(p: Vec2, margin: Float = 0f): Boolean =
        p.x >= storageLeft - margin && p.x <= storageRight + margin &&
            p.y >= storageTop - margin && p.y <= storageBottom + margin

    /**
     * Casts a ray from [origin] (inside the workspace) along the unit vector [dir]
     * and returns where it meets the border. At an exact corner, the left/right wall wins.
     */
    fun rayHit(origin: Vec2, dir: Vec2): RayHit {
        var best = Float.POSITIVE_INFINITY
        var side = Side.RIGHT
        if (dir.x > EPS) {
            best = (right - origin.x) / dir.x; side = Side.RIGHT
        } else if (dir.x < -EPS) {
            best = (left - origin.x) / dir.x; side = Side.LEFT
        }
        if (dir.y > EPS) {
            val t = (bottom - origin.y) / dir.y
            if (t < best) { best = t; side = Side.BOTTOM }
        } else if (dir.y < -EPS) {
            val t = (top - origin.y) / dir.y
            if (t < best) { best = t; side = Side.TOP }
        }
        val d = if (best.isFinite()) best.coerceAtLeast(0f) else 0f
        return RayHit(d, origin + dir * d, side)
    }

    companion object {
        private const val EPS = 1e-6f
        private const val ApparatusViewbox = 100f
        const val FRAME_INSET = 16f
        const val STORAGE_GAP = 12f

        /** Same sizing rules as the original backdrop: 16 dp inset, storage square 14% of the short side, 72..104 dp. */
        fun fromSize(widthDp: Float, heightDp: Float): WorkspaceBounds {
            val zone = (min(widthDp, heightDp) * 0.14f).coerceIn(72f, 104f)
            return WorkspaceBounds(
                left = FRAME_INSET,
                top = FRAME_INSET,
                right = widthDp - FRAME_INSET,
                bottom = heightDp - FRAME_INSET,
                storageLeft = FRAME_INSET + STORAGE_GAP,
                storageTop = FRAME_INSET + STORAGE_GAP,
                storageSize = zone,
            )
        }
    }
}
