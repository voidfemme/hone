package dev.voidfemme.hone.core.apparatus


/*
 * Dynamics: each moving quantity keeps a target (where input wants it), a value (where it is)
 * and a velocity. Every fixed physics step pulls the value toward the target like a damped spring.
 * There is no rest position: the target is wherever you last put it, so nothing springs back.
 * Integration is semi-implicit Euler: update velocity first, then position with the new velocity.
 */

class Follower(initial: Float = 0f) {
    var value = initial
    var target = initial
    var velocity = 0f

    fun step(dt: Float, omega: Float, zeta: Float) {
        val accel = omega * omega * (target - value) - 2f * zeta * omega * velocity
        velocity += accel * dt
        value += velocity * dt
    }

    fun snap(v: Float) { value = v; target = v; velocity = 0f }
}

class AngleFollower(initial: Float = 0f) {
    var value = initial
    var target = initial
    var velocity = 0f

    fun step(dt: Float, omega: Float, zeta: Float) {
        val accel = omega * omega * angleDelta(value, target) - 2f * zeta * omega * velocity
        velocity += accel * dt
        value += velocity * dt
    }

    fun snap(v: Float) { value = v; target = v; velocity = 0f }
}

class Vec2Follower(initial: Vec2 = Vec2.Zero) {
    var value = initial
    var target = initial
    var velocity = Vec2.Zero

    fun step(dt: Float, omega: Float, zeta: Float) {
        val accel = (target - value) * (omega * omega) - velocity * (2f * zeta * omega)
        velocity += accel * dt
        value += velocity * dt
    }

    fun snap(v: Vec2) { value = v; target = v; velocity = Vec2.Zero }
}
