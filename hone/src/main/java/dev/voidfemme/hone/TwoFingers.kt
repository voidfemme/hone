package dev.voidfemme.hone

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/** One finger on the glass, in screen px: its pointer id and where it is. */
data class Touch(val id: Int, val x: Float, val y: Float)

/** Whether two fingers on the page pinch or scroll: decided once a touch, from how they moved so far. */
object TwoFingers {
    /** How far the fingers must move (apart, together, or along), dp, before the touch is decided. */
    const val DECIDE_DP = 14f
    /**
     * A pinch changes the gap between the fingers at least as much as it carries them along.
     * One finger held still while the other moves away changes the gap twice as much as it
     * moves their middle; a scroll carries both along and barely changes the gap.
     */
    const val PINCH_OVER_TRAVEL = 1f

    /**
     * [spreadDp]: how much the gap between the two fingers changed; [travelDp]: how far the
     * point between them moved. True: a pinch; false: a scroll; null: not clear yet.
     */
    fun decide(spreadDp: Float, travelDp: Float): Boolean? {
        val s = abs(spreadDp)
        val t = abs(travelDp)
        if (max(s, t) < DECIDE_DP) return null
        return s >= t * PINCH_OVER_TRAVEL
    }
}

/**
 * Two fingers on the page, from landing to the last lift, as a plain state machine (no
 * Android types, so tests can feed it real touch sequences).
 *
 * - The touch is a pinch or a scroll, decided once ([TwoFingers.decide]), and stays that.
 *   A scroll never changes the letter size; a pinch can still pan.
 * - Nothing moves until it's decided (a few dp); then a scroll catches up the distance
 *   it took, and a pinch grows from where the fingers are then (no jump in size).
 * - Only the first two fingers count. A third finger (a knuckle, the side of a hand)
 *   changes nothing, and fingers lifting don't make the page jump.
 * - The finger that's left when the other lifts first keeps moving the page, as in other
 *   apps. A quick scroll coasts on when it lifts ([end] gives the speed); a pinch doesn't.
 */
class TwoFingerGesture(private val density: Float) {
    enum class Kind { UNDECIDED, SCROLL, PINCH }

    /** What the page does for one frame: resize by [scale] about ([fx], [fy]), and move by [dy] px. */
    data class Step(val scale: Float, val dy: Float, val fx: Float, val fy: Float)

    var kind = Kind.UNDECIDED; private set
    /** The two fingers that count (pointer ids), -1 when that finger lifted. */
    private var a = -1
    private var b = -1
    private var ax0 = 0f; private var ay0 = 0f; private var bx0 = 0f; private var by0 = 0f
    private var lastSpan = 0f
    private var lastFy = 0f
    /** After one finger of a scroll lifts, the one still down keeps scrolling. */
    private var solo = -1
    private var soloY = 0f

    // how far the page was moved, over the last moments (for coasting on at the lift)
    private val ts = LongArray(SAMPLES)
    private val ys = FloatArray(SAMPLES)
    private var nSamples = 0

    // for the timing log: what this touch was like
    var startedAt = 0L; private set
    var maxSpreadDp = 0f; private set
    var maxTravelDp = 0f; private set
    var decidedAfterMs = -1L; private set
    var thirdFingers = 0; private set
    var lifts = 0; private set
    val decided get() = kind != Kind.UNDECIDED

    /** The second finger landed: [down] are the fingers on the glass now (the first two count). */
    fun begin(down: List<Touch>, t: Long) {
        kind = Kind.UNDECIDED
        solo = -1; nSamples = 0
        startedAt = t; maxSpreadDp = 0f; maxTravelDp = 0f; decidedAfterMs = -1; thirdFingers = 0; lifts = 0
        pair(down[0], down[1])
    }

    private fun pair(p: Touch, q: Touch) {
        a = p.id; b = q.id
        ax0 = p.x; ay0 = p.y; bx0 = q.x; by0 = q.y
        lastSpan = hypot(p.x - q.x, p.y - q.y)
        lastFy = (p.y + q.y) / 2
        solo = -1
    }

    /** Another finger landed while this touch goes on. */
    fun added(down: List<Touch>, t: Long) {
        val pa = down.firstOrNull { it.id == a }
        val pb = down.firstOrNull { it.id == b }
        if (pa != null && pb != null) { thirdFingers++; return }
        // one of the two had lifted: the one still down and the new one are the pair now
        val left = pa ?: pb ?: down.firstOrNull { it.id == solo }
        val other = down.lastOrNull { it.id != left?.id } ?: return
        if (left == null) { if (down.size >= 2) pair(down[0], down[1]); return }
        pair(left, other)
        // a pinch is decided again for the new pair; a scroll stays a scroll
        if (kind == Kind.PINCH) kind = Kind.UNDECIDED
    }

    /** The fingers moved: [down] are all the fingers on the glass now. Null: the page stays still. */
    fun moved(down: List<Touch>, t: Long): Step? {
        if (solo >= 0) {
            val s = down.firstOrNull { it.id == solo } ?: return null
            val dy = s.y - soloY
            soloY = s.y
            if (dy == 0f) return null
            if (kind == Kind.SCROLL) sample(t, dy)
            return Step(1f, dy, s.x, s.y)
        }
        val p = down.firstOrNull { it.id == a } ?: return null
        val q = down.firstOrNull { it.id == b } ?: return null
        val span = hypot(p.x - q.x, p.y - q.y)
        val fx = (p.x + q.x) / 2
        val fy = (p.y + q.y) / 2
        if (kind == Kind.UNDECIDED) {
            val spreadDp = (span - hypot(ax0 - bx0, ay0 - by0)) / density
            val travelDp = hypot(fx - (ax0 + bx0) / 2, fy - (ay0 + by0) / 2) / density
            maxSpreadDp = max(maxSpreadDp, abs(spreadDp)); maxTravelDp = max(maxTravelDp, travelDp)
            when (TwoFingers.decide(spreadDp, travelDp)) {
                null -> return null
                true -> { kind = Kind.PINCH; decidedAfterMs = t - startedAt; lastSpan = span; lastFy = fy; return null }
                // a scroll catches up from where the fingers landed (lastFy is still that)
                false -> { kind = Kind.SCROLL; decidedAfterMs = t - startedAt }
            }
        } else {
            maxSpreadDp = max(maxSpreadDp, abs(span - hypot(ax0 - bx0, ay0 - by0)) / density)
            maxTravelDp = max(maxTravelDp, hypot(fx - (ax0 + bx0) / 2, fy - (ay0 + by0) / 2) / density)
        }
        val scale = if (kind == Kind.PINCH && lastSpan > 10f && span > 10f) span / lastSpan else 1f
        val dy = fy - lastFy
        lastSpan = span; lastFy = fy
        if (scale == 1f && dy == 0f) return null
        if (kind == Kind.SCROLL) sample(t, dy)
        return Step(scale, dy, fx, fy)
    }

    /** Finger [id] lifted; [down] are the fingers still on the glass. */
    fun lifted(id: Int, down: List<Touch>, t: Long) {
        lifts++
        if (id == solo) { solo = -1; return }
        if (id != a && id != b) return
        val other = if (id == a) b else a
        if (id == a) a = -1 else b = -1
        val o = down.firstOrNull { it.id == other }
        // as in other apps, the finger left keeps moving the page (after a pinch too, while it's still magnified)
        if (kind != Kind.UNDECIDED && o != null) { solo = o.id; soloY = o.y }
    }

    /** Every finger lifted. The speed (px/s, down positive) a scroll was going at, to coast on; 0 if none. */
    fun end(t: Long): Float {
        a = -1; b = -1; solo = -1
        if (kind != Kind.SCROLL || nSamples < 2) return 0f
        val last = (nSamples - 1) % SAMPLES
        // the fingers had stopped before they lifted: no coasting
        if (t - ts[last] > STILL_MS) return 0f
        val n = minOf(nSamples, SAMPLES)
        var i = 0
        var dist = 0f
        var from = ts[last]
        while (i < n) {
            val k = (nSamples - 1 - i) % SAMPLES
            if (ts[last] - ts[k] > WINDOW_MS) break
            from = ts[k]
            if (i > 0) dist += ys[(k + 1) % SAMPLES]
            i++
        }
        val dt = ts[last] - from
        return if (dt <= 0) 0f else dist / dt * 1000f
    }

    private fun sample(t: Long, dy: Float) {
        val k = nSamples % SAMPLES
        ts[k] = t; ys[k] = dy
        nSamples++
    }

    private companion object {
        const val SAMPLES = 32
        /** Speed is measured over the last this many ms of a scroll. */
        const val WINDOW_MS = 100L
        /** Fingers held still this long before lifting don't coast on. */
        const val STILL_MS = 60L
    }
}

/** When a finger touch is a hand, as [PalmGuard] decides it (kept apart so tests can check it). */
object PalmRules {
    /**
     * How wide (mm) a touch can get before it's called a hand. A thumb pressed flat in a pinch
     * is wider than a fingertip, so while two fingers are going together the limit is half again as wide.
     */
    fun limitMm(palmMm: Float, fingersGoing: Int) = if (fingersGoing >= 2) palmMm * 1.5f else palmMm

    /** Widest a fingertip gets (mm); wider is a thumb pressed flat, a knuckle or a hand. */
    const val FINGERTIP_MM = 12f
    /** While the pen hovers, two fingertips must land within this long of each other to go through. */
    const val PAIR_MS = 250L

    /**
     * A finger held back only because the pen is near, joined by a second finger: two
     * fingertips landing together are a scroll or a pinch (by the other hand, or with the pen
     * held up out of the way), not a resting hand, so both go through, as in other note apps.
     * Just after the pen left, any two finger-sized touches go; while the pen hovers, only two
     * fingertips landing within [PAIR_MS] of each other. Never while the pen touches the glass,
     * when either touch is hand-sized, or while the apparatus is in hand.
     */
    fun releaseOnSecondFinger(heldForPen: Int, heldOtherwise: Int, passing: Int,
                              penHovering: Boolean, penDown: Boolean, newIsPalm: Boolean, apparatusHeld: Boolean,
                              bothFingertips: Boolean = true, apartMs: Long = 0L): Boolean {
        if (heldForPen != 1 || heldOtherwise != 0 || passing != 0) return false
        if (penDown || newIsPalm || apparatusHeld) return false
        return !penHovering || (bothFingertips && apartMs <= PAIR_MS)
    }
}
