package dev.voidfemme.hone

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * Keeps a resting hand away from the page while the pen is near.
 *
 * Wraps the page's layers (paper, ink, the pen's canvas, the word layer, the scroll
 * rail). While the pen hovers over the screen, touches it, or left it less than
 * [graceMs] ago, finger touches never reach those layers: no scrolling, no pinch, no
 * three-finger swipe, no taps from a palm. A finger gesture already going when the pen
 * comes near is cancelled (the layers get ACTION_CANCEL, as for any palm).
 *
 * Why here and not in each view: Android hands a new pointer to a view that's already
 * taking the touch, if it lands inside it. The word layer covers the whole page, so a
 * palm that landed first used to take the pen's touch too, and pen + palm read as a
 * two-finger pinch. Filtering above the layers stops that: the pen's pointer arrives
 * as a touch of its own and goes to the canvas as usual.
 *
 * Only fingers are filtered. Pen, eraser and mouse always go through, and events
 * with nothing to filter go through untouched (no copying on the writing path).
 * The toolbar, menus and side panels sit outside this frame, so your other hand
 * can still use them while you write.
 */
class PalmGuard(context: Context) : FrameLayout(context) {

    /** Off: fingers always go through, as before. */
    var guarding = true
    /** How long after the pen leaves (stops hovering, or lifts with no hover) fingers stay ignored. */
    var graceMs = 600L

    /** Pointer ids being passed down, and the ones being held back for this gesture. */
    private val passing = LinkedHashSet<Int>()
    private val held = HashSet<Int>()
    /** The last event passed down, kept to cancel it if the pen comes near mid-gesture. */
    private var lastPassed: MotionEvent? = null

    /** Feed hover events here (from the activity's dispatchGenericMotionEvent). */
    fun onHover(e: MotionEvent) {
        if (!isPen(e, 0)) return
        when (e.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> { Pen.hovering = true; Pen.seenAt = e.eventTime; dropFingers() }
            MotionEvent.ACTION_HOVER_EXIT -> { Pen.hovering = false; Pen.seenAt = e.eventTime }
        }
    }

    /** Sees every touch, palms included, before the guard filters it (for live analysis). */
    var onMotion: ((MotionEvent) -> Unit)? = null

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        onMotion?.invoke(e)
        // what the pen is doing, whatever happens to this event
        val penHere = (0 until e.pointerCount).any { isPen(e, it) }
        if (penHere) Pen.seenAt = e.eventTime
        if (penHere) {
            val pens = (0 until e.pointerCount).count { isPen(e, it) }
            val penLifting = e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL ||
                (e.actionMasked == MotionEvent.ACTION_POINTER_UP && isPen(e, e.actionIndex))
            Pen.down = !(penLifting && (e.actionMasked != MotionEvent.ACTION_POINTER_UP || pens == 1))
        }

        if (!guarding && held.isEmpty()) return pass(e)
        val action = e.actionMasked
        val id = e.getPointerId(e.actionIndex)

        // a new pointer: a finger is held back while the pen is near (or already on the glass)
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (action == MotionEvent.ACTION_DOWN) { passing.clear(); held.clear() }
            val finger = isFinger(e, e.actionIndex)
            if (finger && guarding && Pen.near(e.eventTime, graceMs)) held.add(id)
            else if (isPen(e, e.actionIndex) && passing.any { p -> idx(e, p)?.let { isFinger(e, it) } == true }) {
                // the pen lands while fingers are going: they were a palm (or are about to be ignored)
                cancelDownstream(e)
                held.addAll(passing); passing.clear()
            }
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
                if (id in held) { held.remove(id); true }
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
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) { passing.clear(); held.clear(); forgetLast() }
        return result
    }

    /** A finger gesture going when the pen came near: cancel it below and hold those fingers. */
    private fun dropFingers() {
        if (!guarding || passing.isEmpty()) return
        val last = lastPassed ?: return
        val fingers = passing.filter { p -> idx(last, p)?.let { isFinger(last, it) } == true }
        if (fingers.isEmpty()) return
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

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); forgetLast(); passing.clear(); held.clear() }

    /** Where the pen is, as far as any screen has seen it. */
    object Pen {
        @Volatile var hovering = false
        @Volatile var down = false
        /** When the pen was last seen (event time, uptime ms); 0: never. */
        @Volatile var seenAt = 0L
        /** Near the screen: hovering, touching, or seen in the last [graceMs]. */
        fun near(now: Long = SystemClock.uptimeMillis(), graceMs: Long = 600L) =
            hovering || down || (seenAt > 0 && now - seenAt <= graceMs)
    }

    companion object {
        fun isPen(e: MotionEvent, i: Int): Boolean {
            val t = e.getToolType(i)
            return t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER
        }
        fun isFinger(e: MotionEvent, i: Int) = e.getToolType(i) == MotionEvent.TOOL_TYPE_FINGER ||
            e.getToolType(i) == MotionEvent.TOOL_TYPE_UNKNOWN
    }
}
