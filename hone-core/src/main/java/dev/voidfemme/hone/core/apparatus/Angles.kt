package dev.voidfemme.hone.core.apparatus

import kotlin.math.PI
import kotlin.math.roundToInt

const val PI_F = PI.toFloat()
const val TAU_F = (2 * PI).toFloat()
const val HALF_PI_F = (PI / 2).toFloat()

/** Wraps an angle into (-PI, PI]. */
fun normalizeAngle(radians: Float): Float {
    var a = radians % TAU_F
    if (a > PI_F) a -= TAU_F
    if (a <= -PI_F) a += TAU_F
    return a
}

/** Shortest signed turn from [from] to [to]. */
fun angleDelta(from: Float, to: Float): Float = normalizeAngle(to - from)

fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * Snaps [angle] to the nearest of [count] evenly spaced detents.
 * The detents are laid out so that [reference] is always one of them
 * (the apparatus uses straight down, so "down" stays a detent at 4, 6 and 12).
 */
fun snapToDetent(angle: Float, count: Int, reference: Float = HALF_PI_F): Float {
    val step = TAU_F / count
    val k = (angleDelta(reference, angle) / step).roundToInt()
    return normalizeAngle(reference + k * step)
}

fun radiansToDegrees(radians: Float): Float = radians * 180f / PI_F
