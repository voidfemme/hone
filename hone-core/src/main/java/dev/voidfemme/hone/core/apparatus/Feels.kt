package dev.voidfemme.hone.core.apparatus

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor

/*
 * Small experiments in how the instruments answer the hand. Each is handed to the engine or the
 * pivots only while its switch is on; without it they do what they always did.
 */

/** Turning clicks at the same places at every reach: every 15 degrees, holding wider at 30, 45, 60 and 90. */
class EvenClicks(private val clicked: (strong: Boolean) -> Unit = {}) {
    private var last: Int? = null

    /** A new turn begins at [angle]: the place it stands at doesn't click. */
    fun begin(angle: Float) { last = place(angle) }

    /** [angle] settled on its click. */
    fun settle(angle: Float): Float {
        val k = place(angle)
        if (last != null && k != last) clicked(strong(k))
        last = k
        return normalizeAngle(k * STEP)
    }

    companion object {
        const val STEP = (PI / 12).toFloat()
        /** How much further a strong place reaches than one of the others. */
        const val PULL = 1.5f
        /** 15 and 75 degrees from a quarter turn are the weaker ones. */
        fun strong(k: Int) = Math.floorMod(k, 6).let { it != 1 && it != 5 }

        /** Which of the 24 places [angle] belongs to. */
        fun place(angle: Float): Int {
            val x = angle / STEP
            val a = floor(x).toInt()
            val wa = if (strong(a)) PULL else 1f; val wb = if (strong(a + 1)) PULL else 1f
            return Math.floorMod(if (x - a <= wa / (wa + wb)) a else a + 1, 24)
        }
    }
}

/** Notices when the hand clearly changes from pulling a triangle to turning it, or back, in the same drag. */
class ChangeOfMind {
    private val trail = ArrayDeque<Vec2>()

    fun begin(at: Vec2) { trail.clear(); trail += at }

    /** The finger is at [at], round [pivot], doing [now]. What it is doing instead, or null when it carries on. */
    fun moved(at: Vec2, pivot: Vec2, now: TriangleGesture): TriangleGesture? {
        if (trail.lastOrNull()?.let { it.distanceTo(at) < 0.5f } != true) trail += at
        // only the last stretch counts: long ago it was going the other way, and that is the point
        while (trail.size > 2 && trail[1].distanceTo(at) >= STRETCH) trail.removeFirst()
        val d = at - trail.first()
        if (d.length() < STRETCH) return null
        val out = ((at + trail.first()) * 0.5f - pivot).normalized()
        if (out == Vec2.Zero) return null
        val pull = abs(d.dot(out)); val turn = abs(d.dot(out.perpendicular()))
        val other = when (now) {
            TriangleGesture.RADIAL -> TriangleGesture.ROTATIONAL.takeIf { turn > CLEAR * pull }
            TriangleGesture.ROTATIONAL -> TriangleGesture.RADIAL.takeIf { pull > CLEAR * turn }
            else -> null
        } ?: return null
        begin(at)
        return other
    }

    companion object {
        /** How far, dp, the hand goes the new way before it counts. */
        const val STRETCH = 22f
        /** And how much more that way than the other. */
        const val CLEAR = 2.5f
    }
}

/** While a reach is pulled it clicks where it equals another circle's, or is half or double it. */
class ReachMatch(private val circles: () -> List<Circle>, private val clicked: (Double) -> Unit = {}) {
    /** A circle there is to match: [owner] is whose it is, so a piece never matches itself. */
    data class Circle(val c: Vec2, val r: Float, val owner: Any? = null)
    /** What the reach in hand is settled on: [times] that circle's. */
    data class Found(val circle: Circle, val times: Float)

    var now: Found? = null
        private set

    fun clear() { now = null }

    /** The reach [r] of [owner] settles on, or null when nothing is near. Between [least] and [most]. */
    fun settle(r: Float, owner: Any?, least: Float = PivotChain.MIN_RADIUS, most: Float = Float.MAX_VALUE): Float? {
        var best: Found? = null; var cost = Float.MAX_VALUE
        for (c in circles()) {
            if (c.owner == owner || c.r < 1f) continue
            for (k in TIMES) {
                val want = c.r * k
                if (want < least || want > most) continue
                val held = now?.let { it.times == k && it.circle.owner == c.owner && abs(it.circle.r - c.r) < 0.01f } == true
                val off = abs(want - r)
                if (off > REACH * (if (held) HOLD else 1f)) continue
                // the same reach comes before half or double when both are near
                val x = off + if (k == 1f) 0f else 1f
                if (x < cost) { cost = x; best = Found(c, k) }
            }
        }
        if (best != null && (now?.times != best.times || now?.circle?.owner != best.circle.owner)) clicked(best.times.toDouble())
        now = best
        return best?.let { it.circle.r * it.times }
    }

    companion object {
        val TIMES = floatArrayOf(1f, 0.5f, 2f)
        const val REACH = 4f
        const val HOLD = 1.5f
    }
}
