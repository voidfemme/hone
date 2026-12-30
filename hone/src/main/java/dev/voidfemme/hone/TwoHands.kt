package dev.voidfemme.hone

import android.view.MotionEvent
import android.view.View

/**
 * Two apparatuses, one in each hand (an experiment: [Trial.TWO]). Both their layers are as large as
 * the window, so a second finger is always given to the one in front, wherever it lands. When it
 * lands on the one [behind], that finger is taken out of what the one in [front] sees, and goes there.
 */
class TwoHands(private val front: View, private val behind: View, private val on: () -> Boolean, private val hitsFront: (Float, Float) -> Boolean, private val hitsBehind: (Float, Float) -> Boolean) {
    /** The finger that is the other's, or -1. */
    private var lent = -1
    /** The front one's own fingers have all lifted while the lent one stays. */
    private var alone = false
    private var passing = false

    /** A touch on its way to [front]: true when it has been dealt with here. */
    fun takes(e: MotionEvent): Boolean {
        if (passing) return false
        val act = e.actionMasked; val i = e.actionIndex
        if (act == MotionEvent.ACTION_DOWN) { lent = -1; alone = false; return false }
        if (lent < 0) {
            if (act != MotionEvent.ACTION_POINTER_DOWN || !on()) return false
            val x = e.getX(i); val y = e.getY(i)
            if (hitsFront(x, y) || !hitsBehind(x, y)) return false
            if (!send(behind, e, MotionEvent.ACTION_DOWN, listOf(i))) return false
            lent = e.getPointerId(i)
            return true
        }
        val at = e.findPointerIndex(lent)
        val rest = (0 until e.pointerCount).filter { it != at }
        when (act) {
            MotionEvent.ACTION_CANCEL -> {
                if (at >= 0) send(behind, e, act, listOf(at))
                if (!alone) send(front, e, act, rest)
                lent = -1
            }
            MotionEvent.ACTION_MOVE -> {
                if (at >= 0) send(behind, e, act, listOf(at))
                if (!alone) send(front, e, act, rest)
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> when {
                i == at -> { send(behind, e, MotionEvent.ACTION_UP, listOf(at)); lent = -1; if (alone) alone = false }
                !alone -> {
                    val last = rest.size == 1
                    send(front, e, if (last) MotionEvent.ACTION_UP else act or (rest.indexOf(i) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), rest)
                    alone = last
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (alone) { alone = !send(front, e, MotionEvent.ACTION_DOWN, listOf(i)) } else
                send(front, e, act or (rest.indexOf(i) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), rest)
        }
        return true
    }

    /** Only the fingers [which] of [e], with every place they went through since the last frame, as [action] to [v]. */
    private fun send(v: View, e: MotionEvent, action: Int, which: List<Int>): Boolean {
        if (which.isEmpty()) return false
        val props = which.map { i -> MotionEvent.PointerProperties().also { e.getPointerProperties(i, it) } }.toTypedArray()
        fun past(h: Int) = which.map { i -> MotionEvent.PointerCoords().also { e.getHistoricalPointerCoords(i, h, it) } }.toTypedArray()
        val now = which.map { i -> MotionEvent.PointerCoords().also { e.getPointerCoords(i, it) } }.toTypedArray()
        val n = if (action == MotionEvent.ACTION_MOVE) e.historySize else 0
        val out = MotionEvent.obtain(e.downTime, if (n > 0) e.getHistoricalEventTime(0) else e.eventTime, action, which.size, props, if (n > 0) past(0) else now,
            e.metaState, e.buttonState, e.xPrecision, e.yPrecision, e.deviceId, e.edgeFlags, e.source, e.flags)
        for (h in 1 until n) out.addBatch(e.getHistoricalEventTime(h), past(h), e.metaState)
        if (n > 0) out.addBatch(e.eventTime, now, e.metaState)
        passing = true
        try { return v.onTouchEvent(out) } finally { passing = false; out.recycle() }
    }
}
