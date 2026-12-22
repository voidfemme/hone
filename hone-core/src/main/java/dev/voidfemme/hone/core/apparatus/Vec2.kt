package dev.voidfemme.hone.core.apparatus

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A 2D vector in workspace units (dp). Immutable: every operation returns a new Vec2.
 */
data class Vec2(val x: Float, val y: Float) {
    operator fun plus(other: Vec2) = Vec2(x + other.x, y + other.y)
    operator fun minus(other: Vec2) = Vec2(x - other.x, y - other.y)
    operator fun times(scalar: Float) = Vec2(x * scalar, y * scalar)
    operator fun div(scalar: Float) = Vec2(x / scalar, y / scalar)
    operator fun unaryMinus() = Vec2(-x, -y)

    fun length(): Float = hypot(x, y)
    fun distanceTo(other: Vec2): Float = (other - this).length()

    /** How much this vector points along [other]. Used for projecting drags onto an axis. */
    fun dot(other: Vec2): Float = x * other.x + y * other.y

    /** Same direction, length 1. Returns [Zero] for a (near) zero vector instead of dividing by zero. */
    fun normalized(): Vec2 {
        val len = length()
        return if (len < 1e-6f) Zero else this / len
    }

    /** Rotates around the origin. Positive radians turn clockwise on screen (y points down). */
    fun rotate(radians: Float): Vec2 {
        val c = cos(radians)
        val s = sin(radians)
        return Vec2(x * c - y * s, x * s + y * c)
    }

    /** Rotated a quarter turn: for an axis direction, this is the "down the bars" direction. */
    fun perpendicular(): Vec2 = Vec2(-y, x)

    fun lerp(other: Vec2, t: Float): Vec2 = this + (other - this) * t

    /** The direction of this vector, in radians (0 = pointing right, PI/2 = pointing down). */
    fun angle(): Float = atan2(y, x)

    /** The direction from this point to [other], in radians. */
    fun angleTo(other: Vec2): Float = (other - this).angle()

    companion object {
        val Zero = Vec2(0f, 0f)
        fun fromAngle(radians: Float) = Vec2(cos(radians), sin(radians))
    }
}
