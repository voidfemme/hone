package dev.voidfemme.hone

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * Keeps a resting hand away from the page while the pen is near.
 *
 * Wraps the page's layers. While the pen hovers over the screen, touches it, or left it less than
 * [graceMs] ago, finger touches never reach those layers. A finger touch already going when the
 * pen comes near is cancelled (the layers get ACTION_CANCEL, as for any palm).
 *
 * Why here and not in each view: Android hands a new pointer to a view that's already taking the
 * touch, if it lands inside it, so a palm that landed first could take the pen's touch too.
 * Filtering above the layers stops that: the pen's pointer arrives as a touch of its own and goes
 * to the canvas as usual.
 *
 * Only fingers are filtered. Pen, eraser and mouse always go through, and events with nothing to
 * filter go through untouched (no copying on the writing path). What sits outside this frame isn't
 * filtered at all.
 */
class PalmGuard(context: Context) : FrameLayout(context) {

    /** Off: fingers always go through, as before. */
    var guarding = true
    /** How long after the pen leaves (stops hovering, or lifts with no hover) fingers stay ignored. */
    var graceMs = 600L
    /**
     * A touch wider than this (mm across) is a hand, not a fingertip: held back even with the
     * pen away, and a finger touch that spreads this wide is called off. 0: size not used.
     */
    var palmMm = 18f
    /** The pen was seen (hovering or touching). */
    var onPen: (() -> Unit)? = null
    /** True while something else has the page's attention (the apparatus in hand): new fingers are held back. */
    var holdFingers: (() -> Boolean)? = null

    /** Pointer ids being passed down, and the ones being held back for this gesture. */
    private val passing = LinkedHashSet<Int>()
    private val held = HashSet<Int>()
    /**
     * Of [held], the fingers held back only because the pen is near (hovering, or left a moment
     * ago), not for being hand-sized: when each landed, and whether it was fingertip-sized.
     */
    private val heldForPen = HashMap<Int, Pair<Long, Boolean>>()
    /** The last event passed down, kept to cancel it if the pen comes near mid-gesture. */
    private var lastPassed: MotionEvent? = null

    /** Feed hover events here (from the activity's dispatchGenericMotionEvent). */
    fun onHover(e: MotionEvent) {
        if (!isPen(e, 0)) return
        when (e.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> { Pen.hovering = true; Pen.seenAt = e.eventTime; onPen?.invoke(); dropFingers() }
            MotionEvent.ACTION_HOVER_EXIT -> { Pen.hovering = false; Pen.seenAt = e.eventTime }
        }
    }

    /** Sees every touch, palms included, before the guard filters it (for live analysis). */
    var onMotion: ((MotionEvent) -> Unit)? = null

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        onMotion?.invoke(e)
        // what the pen is doing, whatever happens to this event
        val penHere = (0 until e.pointerCount).any { isPen(e, it) }
        if (penHere) { Pen.seenAt = e.eventTime; onPen?.invoke() }
        if (penHere) {
            val pens = (0 until e.pointerCount).count { isPen(e, it) }
            val penLifting = e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL ||
                (e.actionMasked == MotionEvent.ACTION_POINTER_UP && isPen(e, e.actionIndex))
            if (penLifting) Pen.liftedAt = e.eventTime
            Pen.down = !(penLifting && (e.actionMasked != MotionEvent.ACTION_POINTER_UP || pens == 1))
        }

        if (!guarding && held.isEmpty()) return pass(e)
        val action = e.actionMasked
        val id = e.getPointerId(e.actionIndex)

        // a new pointer: a finger is held back while the pen is near (or already on the glass)
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (action == MotionEvent.ACTION_DOWN) { passing.clear(); held.clear(); heldForPen.clear() }
            val finger = isFinger(e, e.actionIndex)
            val going = fingersPassing(e)
            // a second fingertip joining one held back only because the pen is near: two fingers
            // landing together are meant (the other hand, or with the pen held up), so both go through
            if (finger && guarding && action == MotionEvent.ACTION_POINTER_DOWN && heldForPen.size == 1) {
                val (firstAt, firstTip) = heldForPen.values.single()
                if (PalmRules.releaseOnSecondFinger(
                        heldForPen.size, held.size - heldForPen.size, passing.size, Pen.hovering, Pen.down,
                        isPalm(e, e.actionIndex, going + 2), holdFingers?.invoke() == true,
                        bothFingertips = firstTip && isFingertip(e, e.actionIndex), apartMs = e.eventTime - firstAt)) {
                    return releaseWithSecond(e, heldForPen.keys.single(), id)
                }
            }
            if (finger && guarding && (Pen.near(e.eventTime, graceMs) || isPalm(e, e.actionIndex, going + 1) || holdFingers?.invoke() == true)) {
                held.add(id)
                if (!Pen.down && !isPalm(e, e.actionIndex, going + 1) && holdFingers?.invoke() != true)
                    heldForPen[id] = e.eventTime to isFingertip(e, e.actionIndex)
            }
            else if (isPen(e, e.actionIndex) && passing.any { p -> idx(e, p)?.let { isFinger(e, it) } == true }) {
                // the pen lands while fingers are going: they were a palm (or are about to be ignored)
                cancelDownstream(e)
                held.addAll(passing); passing.clear()
            }
        }
        // a finger touch that spreads out as it goes (a hand rolling onto the glass): called off below
        if (guarding && action == MotionEvent.ACTION_MOVE && passing.isNotEmpty() &&
            passing.any { p -> idx(e, p)?.let { isFinger(e, it) && isPalm(e, it, fingersPassing(e)) } == true }) {
            calledOffAsPalm = true
            cancelDownstream(e)
            calledOffAsPalm = false
            held.addAll(passing); passing.clear()
            return true
        }
        if (held.isEmpty()) {
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) passing.add(id)
            val r = pass(e)
            afterPass(e)
            return r
        }
        // some pointers held back: pass a copy with only the others
        val keep = (0 until e.pointerCount).filter { e.getPointerId(it) !in held }
        val result = when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (id in held) true
                else {
                    passing.add(id)
                    val a = if (passing.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN
                    sendSubset(e, keep, a, id)
                }
            }
            MotionEvent.ACTION_MOVE -> if (passing.isEmpty()) true else sendSubset(e, keep, MotionEvent.ACTION_MOVE, -1)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (id in held) { held.remove(id); heldForPen.remove(id); true }
                else if (id in passing) {
                    val a = if (passing.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP
                    val r = sendSubset(e, keep, a, id)
                    passing.remove(id)
                    r
                } else true
            }
            MotionEvent.ACTION_CANCEL -> { if (passing.isNotEmpty()) pass(e); true }
            else -> true
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) { passing.clear(); held.clear(); heldForPen.clear(); forgetLast() }
        return result
    }

    /** How many of the pointers going through now are fingers. */
    private fun fingersPassing(e: MotionEvent) = passing.count { p -> idx(e, p)?.let { isFinger(e, it) } == true }

    /**
     * Finger [first] was held back because the pen was near and [second] just landed: two
     * fingertips, so they go through together, as a touch of their own (down, then the second).
     */
    private fun releaseWithSecond(e: MotionEvent, first: Int, second: Int): Boolean {
        held.remove(first); heldForPen.clear()
        val i1 = idx(e, first) ?: return true
        val i2 = e.actionIndex
        passing.add(first)
        sendSubset(e, listOf(i1), MotionEvent.ACTION_DOWN, first)
        passing.add(second)
        // the rest of this touch has nothing held back left, unless more fingers are
        return sendSubset(e, listOf(i1, i2).sorted(), MotionEvent.ACTION_POINTER_DOWN, second)
    }

    /** A finger gesture going when the pen came near: cancel it below and hold those fingers. */
    private fun dropFingers() {
        if (!guarding || passing.isEmpty()) return
        val last = lastPassed ?: return
        val fingers = passing.filter { p -> idx(last, p)?.let { isFinger(last, it) } == true }
        if (fingers.isEmpty()) return
        // two fingertips already on the page carry on while the pen only hovers
        // (it comes and goes as the other hand moves); the pen touching down still stops them
        if (fingers.size >= 2 && fingers.all { p -> idx(last, p)?.let { isFingertip(last, it) } == true }) return
        cancelDownstream(last)
        held.addAll(passing); passing.clear()
    }

    private fun cancelDownstream(from: MotionEvent) {
        if (passing.isEmpty()) return
        val src = lastPassed ?: from
        val c = MotionEvent.obtain(src)
        c.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(c)
        c.recycle()
        forgetLast()
    }

    private fun pass(e: MotionEvent): Boolean = super.dispatchTouchEvent(e)

    private fun afterPass(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { passing.clear(); held.clear(); forgetLast() }
            MotionEvent.ACTION_POINTER_UP -> { passing.remove(e.getPointerId(e.actionIndex)); remember(e) }
            else -> remember(e)
        }
    }

    private fun remember(e: MotionEvent) { lastPassed?.recycle(); lastPassed = MotionEvent.obtain(e) }
    private fun forgetLast() { lastPassed?.recycle(); lastPassed = null }

    /**
     * Passes on [e] with only the pointers at [keep] (indices into [e]), as [action];
     * [actionId] is the pointer the action is about (for DOWN/UP kinds). Historical
     * samples come along, so no ink point is lost.
     */
    private fun sendSubset(e: MotionEvent, keep: List<Int>, action: Int, actionId: Int): Boolean {
        if (keep.isEmpty()) return true
        val n = keep.size
        val props = Array(n) { MotionEvent.PointerProperties().also { p -> e.getPointerProperties(keep[it], p) } }
        val coords = Array(n) { MotionEvent.PointerCoords() }
        val actionIndex = if (actionId < 0) 0 else keep.indexOfFirst { e.getPointerId(it) == actionId }.coerceAtLeast(0)
        val fullAction = if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP)
            action or (actionIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT) else action
        val hs = e.historySize
        fun fill(h: Int) = keep.forEachIndexed { k, i -> if (h < 0) e.getPointerCoords(i, coords[k]) else e.getHistoricalPointerCoords(i, h, coords[k]) }
        fill(if (hs > 0) 0 else -1)
        val out = MotionEvent.obtain(e.downTime, if (hs > 0) e.getHistoricalEventTime(0) else e.eventTime, fullAction, n, props, coords,
            e.metaState, e.buttonState, e.xPrecision, e.yPrecision, e.deviceId, e.edgeFlags, e.source, e.flags)
        if (hs > 0) {
            for (h in 1 until hs) { fill(h); out.addBatch(e.getHistoricalEventTime(h), coords, e.metaState) }
            fill(-1); out.addBatch(e.eventTime, coords, e.metaState)
        }
        val r = super.dispatchTouchEvent(out)
        if (action == MotionEvent.ACTION_UP) forgetLast() else remember(out)
        out.recycle()
        return r
    }

    private fun idx(e: MotionEvent, id: Int) = e.findPointerIndex(id).takeIf { it >= 0 }

    /** Wider than [palmMm] across: the side of a hand (touch size is in screen px; xdpi turns it to mm). */
    private fun isPalm(e: MotionEvent, i: Int, fingers: Int = 1): Boolean {
        if (palmMm <= 0f) return false
        val major = e.getTouchMajor(i)
        if (major <= 0f) return false
        val dm = resources.displayMetrics
        val dpi = dm.xdpi.takeIf { it > 100f } ?: dm.densityDpi.toFloat()
        val mm = major / dpi * 25.4f
        return mm > PalmRules.limitMm(palmMm, fingers)
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); forgetLast(); passing.clear(); held.clear(); heldForPen.clear() }

    /** No wider than a fingertip ([PalmRules.FINGERTIP_MM]); a touch that reports no size counts as one. */
    private fun isFingertip(e: MotionEvent, i: Int): Boolean {
        val major = e.getTouchMajor(i)
        if (major <= 0f) return true
        val dm = resources.displayMetrics
        val dpi = dm.xdpi.takeIf { it > 100f } ?: dm.densityDpi.toFloat()
        return major / dpi * 25.4f <= PalmRules.FINGERTIP_MM
    }

    /** Where the pen is, as far as any page has seen it. */
    object Pen {
        @Volatile var hovering = false
        @Volatile var down = false
        /** When the pen was last seen (event time, uptime ms); 0: never. */
        @Volatile var seenAt = 0L
        /** When it last left the glass (event time); 0: never. */
        @Volatile var liftedAt = 0L
        /** It is writing: a dot or a bar put down now belongs to the word, even right beside the cursor. */
        fun writing(now: Long = SystemClock.uptimeMillis()) = liftedAt > 0 && now - liftedAt < WRITING_MS
        private const val WRITING_MS = 1500L
        /** Near the screen: hovering, touching, or seen in the last [graceMs]. */
        fun near(now: Long = SystemClock.uptimeMillis(), graceMs: Long = 600L) =
            hovering || down || (seenAt > 0 && now - seenAt <= graceMs)
    }

    companion object {
        /** True only while a touch is being called off because it spread to a palm's size (so what it moved goes back). */
        @JvmStatic var calledOffAsPalm = false
        fun isPen(e: MotionEvent, i: Int): Boolean {
            val t = e.getToolType(i)
            return t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER
        }
        fun isFinger(e: MotionEvent, i: Int) = e.getToolType(i) == MotionEvent.TOOL_TYPE_FINGER ||
            e.getToolType(i) == MotionEvent.TOOL_TYPE_UNKNOWN
    }
}
