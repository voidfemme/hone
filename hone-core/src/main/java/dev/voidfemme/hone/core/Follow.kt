package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.Vec2
import kotlin.math.abs

/**
 * How far the page goes along while the pen draws a curve that is partly out of sight (voidfemme, 12/29). In dp;
 * nothing here knows of a screen.
 *
 * Mostly it is the pen that moves the page, not a clock: each step of the pen toward a side with hidden pivots
 * slides the page the other way by a set share of that step. The share is what is still hidden over there, over the
 * room the pen has left before that side, so both run out together and the share stays the same all the way:
 * the page seems to lie a little deeper than the pen, and a pen that stops, stops it.
 * It comes in over the pen's first [EASE] dp in a direction, and is never more than [MOST] of the pen's own step.
 *
 * Only near a side ([ZONE]) does the page also slide by itself, slowly, the nearer the faster, for as long as
 * the pen was last going that way and something is still hidden there.
 *
 * Places on the page are in the frame everything had when the pen came down. Since then the page has slid by
 * [gone]: what was at p is seen at p - [gone], and a pen seen at q is on the page at q + [gone].
 */
class Follow(private val view: Box, /** The least and the most the page can slide ([gone]); null: as far as you like. */ reach: Box? = null) {
    /** Something the curve runs on: where it is on the page, all of it and its [dot]. */
    class Rail(val id: Int, val box: Box, val dot: Vec2)

    var gone = Vec2.Zero
        private set
    /** The page is sliding by itself. */
    val pushing get() = x.speed != 0f || y.speed != 0f

    private val x = Axis(view.minX.toFloat(), view.maxX.toFloat(), reach?.minX?.toFloat(), reach?.maxX?.toFloat())
    private val y = Axis(view.minY.toFloat(), view.maxY.toFloat(), reach?.minY?.toFloat(), reach?.maxY?.toFloat())
    private val wanted = LinkedHashMap<Int, Rail>()

    /**
     * The rails the curve runs on, where they are now. One counts from when its dot is first out of sight,
     * and then for as long as the pen is down, so what the page goes to doesn't come and go. [always]: the dot needn't be.
     */
    fun rails(all: List<Rail>, always: Boolean = false) {
        for (r in all) {
            val seen = r.dot - gone
            if (always || r.id in wanted || seen.x < view.minX || seen.x > view.maxX || seen.y < view.minY || seen.y > view.maxY) wanted[r.id] = r
        }
        val b = wanted.values
        x.reach(b.minOfOrNull { it.box.minX.toFloat() }, b.maxOfOrNull { it.box.maxX.toFloat() })
        y.reach(b.minOfOrNull { it.box.minY.toFloat() }, b.maxOfOrNull { it.box.maxY.toFloat() })
    }

    /** The pen, seen at [at], came there from the last place it was seen. How much further the page slides for it. [along]: false for only the slow slide near a side ([step]). */
    fun pen(at: Vec2, along: Boolean = true): Vec2 = slid(x.pen(at.x, gone.x, along), y.pen(at.y, gone.y, along))

    /** [dt] seconds have passed. How much further the page slides by itself. */
    fun step(dt: Float): Vec2 = slid(x.step(dt, gone.x), y.step(dt, gone.y))

    private fun slid(dx: Float, dy: Float): Vec2 { val v = Vec2(dx, dy); gone += v; return v }

    /** One direction of the page, across or down. */
    private class Axis(val from: Float, val to: Float, val least: Float?, val most: Float?) {
        private var low = Float.POSITIVE_INFINITY; private var high = Float.NEGATIVE_INFINITY
        private var last = Float.NaN
        /** Which way the pen goes (1, -1, or 0 before it has), how far it has gone that way, and how far back since. */
        private var way = 0; private var run = 0f; private var back = 0f
        var speed = 0f; private set

        fun reach(l: Float?, h: Float?) { low = l ?: Float.POSITIVE_INFINITY; high = h ?: Float.NEGATIVE_INFINITY }

        /** How much of the rails is out of sight on the side the pen goes to, with a little air round it. */
        private fun hidden(gone: Float): Float {
            var h = if (way > 0) high + AIR - gone - to else from - (low - AIR - gone)
            // no further than the page can go
            if (way > 0) most?.let { h = minOf(h, it - gone) } else least?.let { h = minOf(h, gone - it) }
            return if (h.isFinite()) h.coerceAtLeast(0f) else 0f
        }
        /** The pen's way to that side. */
        private fun room() = if (way > 0) to - last else last - from

        fun pen(at: Float, gone: Float, along: Boolean): Float {
            if (last.isNaN()) { last = at; return 0f }
            val d = at - last; last = at
            if (d == 0f) return 0f
            // only new ground counts: a shake back and forth adds up to nothing
            var on = 0f
            if (way != 0 && d * way > 0) { val b = minOf(back, abs(d)); back -= b; on = abs(d) - b; run += on }
            else { back += abs(d); if (way == 0 || back > SHAKE) { way = if (d > 0) 1 else -1; run = back; back = 0f; speed = 0f } }
            if (!along || on == 0f) return 0f
            val h = hidden(gone); if (h == 0f) return 0f
            // the room as it was before this step, so that the share is the same however the step is cut up
            val room = (room() + on - EDGE).coerceAtLeast(MIN_ROOM)
            val e = (run / EASE).coerceAtMost(1f); val share = (h / room).coerceAtMost(MOST) * e * e * (3 - 2 * e)
            return way * minOf(h, on * share)
        }

        fun step(dt: Float, gone: Float): Float {
            if (way == 0 || dt <= 0f) return 0f
            val h = hidden(gone)
            val near = ((ZONE - room()) / ZONE).coerceIn(0f, 1f)
            val want = if (run < START) 0f else minOf(FASTEST * near * near, h * SOFT)
            speed += (want - speed) * (dt * SOFT).coerceAtMost(1f)
            if (speed < 0.5f && want < 0.5f) speed = 0f
            return way * minOf(h, speed * dt)
        }
    }

    companion object {
        /** The pen's first dp in a direction, over which the page starts to go along. */
        const val EASE = 40f
        /** The most the page slides for a dp of the pen. */
        const val MOST = 1.5f
        /** How near a side the page slides by itself, dp, and how fast at most, dp a second. */
        const val ZONE = 56f
        const val FASTEST = 260f
        /** Everything has come into sight by the time the pen is this near the side. */
        const val EDGE = 40f
        /** Air left round what comes into sight. */
        const val AIR = 24f
        /** A hand shakes this much without having turned round. */
        const val SHAKE = 3f
        private const val MIN_ROOM = 1f
        /** The pen has to have gone this far toward a side for the page to slide by itself there. */
        private const val START = 8f
        /** How quickly the slow slide comes and goes, a second. */
        private const val SOFT = 6f
    }
}
