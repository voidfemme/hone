package dev.voidfemme.hone.core.apparatus

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * A pivot whose triangle is tipped draws a spiral (an experiment; voidfemme, 12/29: "holding the arrow tips
 * the triangle first to the right, then the left, then back outward", and "slide your finger away to set the angle").
 *
 * Pointing outward it draws a circle. Tipped, every turn round the dot is so many times as large as the one
 * before, as in a shell: outward the way the triangle points, inward going back. The arrow goes along with the pen
 * and stays where it is left, so the same spiral can be carried on with.
 */

/** The spiral round [c] through the place [r] from it at angle [a], [grow] in each radian on ([grow] is the natural logarithm of that). */
class Coil internal constructor(val c: Vec2, val r: Float, val a: Float, val grow: Double) : PivotChain.Rail() {
    /** The place [s] radians on from the arrow. */
    fun at(s: Double): Vec2 = c + Vec2.fromAngle((a + s).toFloat()) * (r * exp(grow * s)).toFloat()
    private fun far(s: Double) = r * exp(grow * s)
    /** Where it ends: at the dot, and further out than any page. */
    private val ends = listOf(ln(INNER / r) / grow, ln(OUTER / r) / grow).sorted()
    private fun within(s: Double) = s.coerceIn(ends[0], ends[1])
    /** The part that is shown and can be drawn on: a few turns in from the arrow, and one on. */
    val shown: ClosedFloatingPointRange<Double> get() = if (grow > 0) within(-TURNS_IN * TURN)..within(TURN) else within(-TURN)..within(TURNS_IN * TURN)

    /** How far on from the arrow [q] is: as its angle round the dot says, on the turn that passes nearest. */
    private fun s(q: Vec2): Double {
        val v = q - c; val l = v.length(); if (l < 1e-3f) return if (grow > 0) ends[0] else ends[1]
        val d = angleDelta(a, v.angle()).toDouble()
        val n = floor((ln(l / r.toDouble()) / grow - d) / TURN)
        return within(listOf(n, n + 1).map { d + it * TURN }.minByOrNull { abs(far(it) - l) }!!)
    }
    /** From [from], the pen having gone [past] the end already: where it is when it goes to [q], and how far past the end that is. */
    internal fun onward(from: Vec2, q: Vec2, past: Double): Pair<Vec2, Double> {
        if (q.distanceTo(c) < 1e-3f) return from to past
        val s = s(from) + past; val to = s + angleDelta((a + s).toFloat(), (q - c).angle())
        return at(within(to)) to to - within(to)
    }

    override val mark: Vec2? get() = null
    override val sides get() = IntArray(0)
    override fun meet(from: Vec2, side: Int): Vec2? = null
    override fun project(q: Vec2): Vec2? = at(s(q))
    override fun follow(from: Vec2, q: Vec2): Vec2? = onward(from, q, 0.0).first
    override fun distance(q: Vec2): Float { val s = s(q); return if (s in shown) (abs(far(s) - q.distanceTo(c)) / sqrt(1 + grow * grow)).toFloat().coerceAtMost(at(s).distanceTo(q)) else Float.MAX_VALUE }
    override fun near(q: Vec2, at: Vec2) = abs(s(q) - s(at)) * q.distanceTo(c) < NEAR
    override fun beyond(q: Vec2) = false

    /** The places on the way from [p] to [q], both on it and left out. */
    fun along(p: Vec2, q: Vec2, gap: Float): List<Vec2> {
        val from = s(p); val d = s(q) - from; val n = (abs(d) * maxOf(p.distanceTo(c), q.distanceTo(c)) / gap).toInt()
        return (1 until n).map { at(from + d * it / n) }
    }

    private fun lean(s: Double, from: Vec2): Float { val u = Vec2.fromAngle((a + s).toFloat()); return (from - at(s)).dot(u * grow.toFloat() + Vec2(-u.y, u.x)) }
    /** Where a circle round [from] touches it, on the part of it by [near]; null: nowhere there. */
    fun touching(from: Vec2, near: Vec2): Vec2? {
        val s0 = s(near); var up = lean(s0, from); var down = up; if (abs(up) < 1e-3f) return at(s0)
        for (k in 1..STEPS) {
            val p = s0 + k * STEP; val q = s0 - k * STEP
            if (p <= ends[1]) { val x = lean(p, from); if ((x >= 0f) != (up >= 0f)) return at(root(p - STEP, p, from)); up = x }
            if (q >= ends[0]) { val x = lean(q, from); if ((x >= 0f) != (down >= 0f)) return at(root(q, q + STEP, from)); down = x }
        }
        return null
    }
    private fun root(a: Double, b: Double, from: Vec2): Double {
        var lo = a; var hi = b; val up = lean(lo, from) >= 0f
        repeat(24) { val m = (lo + hi) / 2; if ((lean(m, from) >= 0f) == up) lo = m else hi = m }
        return (lo + hi) / 2
    }

    /** The shown part, as a line to look at. */
    fun outline(): List<Vec2> { val n = ((shown.endInclusive - shown.start) / 0.09).toInt().coerceIn(2, 600); return (0..n).map { at(shown.start + (shown.endInclusive - shown.start) * it / n) } }

    internal companion object {
        const val TURN = 2 * PI
        const val INNER = PivotChain.DOT_RADIUS + 3.0
        const val OUTER = 4000.0
        const val TURNS_IN = 3
        const val NEAR = 40f
        const val STEP = 0.04
        const val STEPS = 80
    }
}

/** How a triangle can be tipped, and what it does. Angles in radians from pointing outward, clockwise more than 0. */
object Tilt {
    /** Tipped as far as this, each turn is twice as large. */
    const val TWICE = (PI / 6).toFloat()
    const val MOST = (PI / 2).toFloat()
    /** Less than this is not tipped at all. */
    private const val LEAST = 0.06f
    /** How far along the finger's arc a neat number, or outward, holds it, dp. */
    private const val HOLD = 5f
    private val NEAT = floatArrayOf(1.5f, 2f, 3f, 4f, 6f, 8f)

    /** How many times as large each turn is. */
    fun growth(tilt: Float): Float = exp(ln(2.0) * abs(tilt) / TWICE).toFloat()
    fun of(growth: Float): Float = (ln(growth.toDouble()) / ln(2.0) * TWICE).toFloat()
    /**
     * What a hand's [tilt] settles on: outward, and with [neat] the plain numbers. The [further] the finger is from the
     * arrow, the finer it turns it, and the less a number holds it (voidfemme, 12/29).
     */
    fun settle(tilt: Float, neat: Boolean, further: Float): Float {
        val hold = (HOLD / maxOf(further, 1f)).coerceAtMost(0.13f)
        val t = abs(tilt).coerceAtMost(MOST); if (t < maxOf(LEAST, hold)) return 0f
        val to = if (neat) NEAT.map { of(it) }.minByOrNull { abs(it - t) }!!.takeIf { abs(it - t) < hold } ?: t else t
        return if (tilt < 0) -to else to
    }
    /** The next one in turn: right, left, outward. */
    fun next(tilt: Float): Float = if (tilt > 0f) -tilt else if (tilt < 0f) 0f else TWICE
    fun words(tilt: Float): String {
        if (tilt == 0f) return "Pointing outward: a circle"
        val g = growth(tilt); val x = (g * 10).roundToInt() / 10f
        return "Going ${if (tilt > 0) "clockwise" else "counterclockwise"}, each turn is ${if (x == x.toInt().toFloat()) x.toInt().toString() else x.toString()} times as large"
    }
}

/** Whether [p] draws a spiral now: tipped, and on its own (what turns it or is turned by it draws circles). */
fun PivotChain.leans(p: ChainPivot): Boolean = p.tilt != 0f && spirals && p.parent == null && !p.folded && p.guest == null && !linked(p)

/** Whether [p]'s triangle can be tipped. */
fun PivotChain.canTip(p: ChainPivot): Boolean = spirals && p.parent == null && !p.folded && p.guest == null && p.machine == null && !linked(p)

internal fun PivotChain.coil(p: ChainPivot, target: Boolean): Coil? =
    if (leans(p)) Coil(centre(p, target), radius(p, target), angle(p, target), ln(Tilt.growth(p.tilt).toDouble()) / Coil.TURN * (if (p.tilt > 0) 1 else -1)) else null

/** Tips [p]'s triangle; what is on its circle or spiral stays on it. */
fun PivotChain.tip(p: ChainPivot, tilt: Float) {
    if (p.tilt == tilt) return
    val kids = pivots.filter { it.parent == p.id }.map { k -> k to (joints(true).firstOrNull { it.from == k.id && it.to == p.id }?.at ?: tip(k, true)) }
    for (l in pivots) if (l.rim == p.id) l.rim = null
    p.tilt = tilt
    for ((k, at) in kids) seat(k, p, at)
    turnThrough()
}

/** [k] hangs on [p]'s rail, near [at]. */
internal fun PivotChain.seat(k: ChainPivot, p: ChainPivot, at: Vec2) {
    k.spot = at - p.centre.target; k.beyond = null
    val round = railOf(p.id, true) as? PivotChain.Rail.Circle ?: return
    k.side = round.sides.toList().minByOrNull { round.meet(k.centre.target, it)?.distanceTo(at) ?: Float.MAX_VALUE } ?: 1
}

/** [p]'s arrow to [at], which is on its rail. */
internal fun PivotChain.swing(p: ChainPivot, at: Vec2, from: Vec2) {
    val d = at - from; if (d.length() < 1e-3f) return
    if (leans(p)) p.freeLength = d.length()
    p.arm.angle = d.angle()
}

/** Left too near its dot to be taken hold of, an arrow goes back out along its spiral. */
internal fun PivotChain.reachable(p: ChainPivot) {
    if (!leans(p) || p.freeLength >= PivotChain.MIN_RADIUS) return
    val k = coil(p, true)!!.grow
    p.arm.angle = normalizeAngle((p.arm.angle + ln(PivotChain.MIN_RADIUS / p.freeLength.toDouble()) / k).toFloat()); p.freeLength = PivotChain.MIN_RADIUS
}
