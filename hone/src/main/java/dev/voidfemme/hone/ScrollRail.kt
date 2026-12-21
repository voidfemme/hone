package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Heading

/**
 * The document's scrollbar: a slim rail at the right edge with a tick for each heading.
 * Drag the thumb (or tap the rail, a quick tap that doesn't move) with a finger to jump;
 * resting a hand on the rail does nothing, and a touch called off puts the page back. While dragging, a bubble shows
 * the heading of the part you're in. The pen goes straight through, so you can still
 * write at the edge. Faint when idle, clear while scrolling.
 *
 * It covers the whole document area so the bubble can sit beside the thumb, but only
 * takes touches in its strip at the right.
 */
class ScrollRail(context: Context) : View(context) {

    /** Asked to scroll the document to [y] px from its top. */
    var onScrollTo: ((Float) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val strip = 34 * density
    private var docHeight = 1f
    private var viewHeight = 1f
    private var scroll = 0f
    /** Headings and where they are, px from the document's top. */
    private var marks: List<Pair<Float, Heading>> = emptyList()

    /** On the left edge instead of the right. */
    var onLeft = false
        set(v) { field = v; invalidate() }

    private var dragging = false
    /** A touch on the rail off the thumb: it jumps only if it lifts quickly, without moving (a tap). */
    private var tapping = false
    private var downY = 0f
    private var downAt = 0L
    /** The scroll when the touch began, put back if the touch is called off. */
    private var startScroll = 0f
    private var grab = 0f
    private var lastActive = 0L

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 2 * density; strokeCap = Paint.Cap.ROUND }
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 2 * density; strokeCap = Paint.Cap.ROUND }
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubbleText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 16 * density }

    init { applyTheme() }

    fun applyTheme() {
        val t = Ui.theme
        track.color = HexColor.withAlpha(t.text, 0x22)
        thumb.color = HexColor.withAlpha(t.strong, 0xb0)
        tick.color = HexColor.withAlpha(t.text, 0x70)
        bubble.color = t.surface
        bubbleText.color = t.text
        bubbleText.typeface = Ui.serif
        invalidate()
    }

    fun update(docHeight: Float, viewHeight: Float, scroll: Float, marks: List<Pair<Float, Heading>>) {
        val moved = scroll != this.scroll
        this.docHeight = maxOf(docHeight, 1f)
        this.viewHeight = maxOf(viewHeight, 1f)
        this.scroll = scroll
        this.marks = marks
        if (moved) wake()
        invalidate()
    }

    private val scrollable get() = docHeight > viewHeight * 1.05f
    private val thumbH get() = maxOf(36 * density, viewHeight * viewHeight / docHeight).coerceAtMost(viewHeight)
    private val maxScroll get() = maxOf(1f, docHeight - viewHeight * 0.5f)
    private fun thumbTop() = (scroll / maxScroll).coerceIn(0f, 1f) * (viewHeight - thumbH)

    /** Shows clearly for a moment, then fades back. */
    private fun wake() {
        lastActive = System.currentTimeMillis()
        alpha = 1f
        removeCallbacks(fade)
        postDelayed(fade, 1400)
    }
    private val fade = Runnable { if (!dragging) animate().alpha(0.45f).setDuration(300).start() }

    /** The heading of the part at the top of the screen (the last one above it). */
    private fun current(): Heading? = marks.lastOrNull { it.first <= scroll + viewHeight * 0.2f }?.second ?: marks.firstOrNull()?.second

    override fun onDraw(c: Canvas) {
        if (!scrollable && marks.isEmpty()) return
        val x = if (onLeft) strip / 2 else width - strip / 2
        c.drawLine(x, 6 * density, x, height - 6 * density, track)
        // heading ticks, longer for higher levels
        for ((y, h) in marks) {
            val ty = (y / docHeight).coerceIn(0f, 1f) * height
            val len = (if (h.level <= 1) 12f else if (h.level == 2) 8f else 5f) * density
            c.drawLine(x - len / 2, ty, x + len / 2, ty, tick)
        }
        if (scrollable) {
            val top = thumbTop()
            val w = (if (dragging) 8f else 5f) * density
            c.drawRoundRect(RectF(x - w / 2, top, x + w / 2, top + thumbH), w, w, thumb)
            if (dragging) current()?.let { h ->
                val text = h.text.ifBlank { "…" }.let { if (it.length > 40) it.take(39) + "…" else it }
                val tw = bubbleText.measureText(text)
                val pad = 12 * density
                val cy = (top + thumbH / 2).coerceIn(24 * density, height - 24 * density)
                // beside the rail, on the page side of it
                val r = if (onLeft) RectF(x + strip, cy - 20 * density, x + strip + tw + 2 * pad, cy + 20 * density)
                    else RectF(x - strip - tw - 2 * pad, cy - 20 * density, x - strip, cy + 20 * density)
                c.drawRoundRect(r, 14 * density, 14 * density, bubble)
                c.drawText(text, r.left + pad, cy + 6 * density, bubbleText)
            }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        // only fingers, and only in the strip: the pen writes there as anywhere
        if (e.actionMasked == MotionEvent.ACTION_DOWN &&
            (e.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER || (if (onLeft) e.x > strip else e.x < width - strip) ||
                (!scrollable && marks.isEmpty()))) return false
        val calledOff = e.actionMasked == MotionEvent.ACTION_CANCEL || (e.flags and FLAG_CANCELED) != 0
        when {
            e.actionMasked == MotionEvent.ACTION_DOWN -> {
                startScroll = scroll
                val top = thumbTop()
                // on the thumb (with a little extra to grab): drag it, keeping where it was grabbed
                val pad = 10 * density
                if (e.y in (top - pad)..(top + thumbH + pad)) {
                    dragging = true; tapping = false
                    grab = (e.y - top).coerceIn(0f, thumbH)
                    Perf.input("scrollbar")
                } else {
                    // elsewhere on the rail: a tap jumps there when it lifts; a hand resting here does nothing
                    tapping = true; dragging = false
                    downY = e.y; downAt = e.eventTime
                }
                wake()
            }
            calledOff -> {
                // a palm, or the pen came near: the page goes back to where it was
                val undo = (e.flags and FLAG_CANCELED) != 0 || PalmGuard.calledOffAsPalm || e.eventTime - e.downTime < UNDO_WITHIN_MS
                if (dragging && undo && scroll != startScroll) onScrollTo?.invoke(startScroll)
                dragging = false; tapping = false; wake(); invalidate()
            }
            e.actionMasked == MotionEvent.ACTION_MOVE -> {
                if (dragging) drag(e.y)
                else if (tapping && kotlin.math.abs(e.y - downY) > 12 * density) tapping = false
            }
            e.actionMasked == MotionEvent.ACTION_UP -> {
                if (tapping && e.eventTime - downAt < 350 && e.pointerCount == 1) {
                    Perf.input("scrollbar")
                    grab = thumbH / 2
                    drag(e.y)
                }
                dragging = false; tapping = false; wake(); invalidate()
            }
            // a second finger on the rail: the touch is not a tap any more
            e.actionMasked == MotionEvent.ACTION_POINTER_DOWN -> tapping = false
        }
        return true
    }

    private fun drag(y: Float) {
        val f = ((y - grab) / maxOf(1f, viewHeight - thumbH)).coerceIn(0f, 1f)
        onScrollTo?.invoke(f * maxScroll)
        invalidate()
    }
}
