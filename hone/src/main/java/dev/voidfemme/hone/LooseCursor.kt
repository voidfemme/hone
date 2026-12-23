package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * A cursor of its own (an experiment): the apparatus stays an instrument, and this marks the place in the writing.
 * Two bars, a red circle and a triangle, in one of three looks:
 *  - **under** handwriting: everything lies beneath the line, the triangle pointing up at the place, so no letter is covered;
 *  - **plumb** in typed text: the circle above the line, the bars hanging from it, the triangle its weight;
 *  - **long and thin** beside a drawing: as tall as the drawing and no wider for it.
 * Under and long and thin follow the circle; plumb goes over in one stroke.
 */
@SuppressLint("ViewConstructor")
class LooseCursor(context: Context, private val page: HonePage) : View(context) {
    enum class Look { UNDER, PLUMB, LONG }
    /** The finger tapped it, or held it. */
    var onOpen: () -> Unit = {}
    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /** A place that is gone to without overshooting. */
    private class Glide { var v = 0f; var to = 0f; var speed = 0f
        fun step(dt: Float, w: Float) { val x = v - to; val a = -2 * w * speed - w * w * x; speed += a * dt; v += speed * dt; if (abs(v - to) < 0.2f && abs(speed) < 4f) snap() }
        fun snap() { v = to; speed = 0f }
        val still get() = v == to && speed == 0f }
    /** Where the circle is, and where the rest is: across, and the line's top and bottom. */
    private val lead = List(3) { Glide() }
    private val rest = List(3) { Glide() }
    private val all = lead + rest

    var look: Look? = null
        private set
    /** Where it is drawn, the page's px: the circle's, and the rest's. */
    val circleAt get() = PointF(lead[0].v, circleY(look ?: Look.UNDER, lead[1].v, lead[2].v))
    val restAt get() = rest[0].v
    val still get() = all.all { it.still }

    // ---------- where it belongs ----------

    private var on = false
    private var corner = 0f
    private val watch = ViewTreeObserver.OnPreDrawListener { follow(); true }
    /** The experiment is on, or off. */
    fun use(yes: Boolean) {
        if (yes == on) return
        on = yes; visibility = if (yes) VISIBLE else GONE; look = null; ends = null
        if (isAttachedToWindow) watching(yes)
        invalidate()
    }
    private fun watching(yes: Boolean) = viewTreeObserver.run { removeOnPreDrawListener(watch); if (yes) addOnPreDrawListener(watch) }
    init { visibility = GONE; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (on) watching(true) }
    override fun onDetachedFromWindow() { watching(false); removeCallbacks(tick); removeCallbacks(blink); going = false; super.onDetachedFromWindow() }

    private var ends: Pair<RectF?, RectF?>? = null
    private fun follow() {
        val e = page.looseEnds(); if (e != ends) { ends = e; invalidate() }
        val c = if (e == null) page.looseCaret() else null
        if (c == null) { if (look != null) { look = null; invalidate() }; return }
        val l = when { c.height() > page.lineHeight() * TALL -> Look.LONG; page.caretTyped() -> Look.PLUMB; else -> Look.UNDER }
        val up = page.inkCorner().y * d
        val fresh = look == null
        // the page moved under it: it is where it was in the writing
        if (!fresh && up != corner) for (g in listOf(lead, rest)) for (k in 1..2) g[k].v += up - corner
        corner = up
        val same = l == look && lead[0].to == c.left && lead[1].to == c.top && lead[2].to == c.bottom
        if (same && !fresh) return
        look = l
        for (g in listOf(lead, rest)) { g[0].to = c.left; g[1].to = c.top; g[2].to = c.bottom }
        if (fresh) all.forEach { it.snap() }
        shownAt = SystemClock.uptimeMillis(); go()
    }

    private var going = false
    private var last = 0L
    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis(); val dt = ((now - last) / 1000f).coerceIn(0f, 0.05f); last = now
            // the circle first and the rest after it, or all of it as one
            val one = look == Look.PLUMB
            repeat(4) { for (g in lead) g.step(dt / 4, if (one) TOGETHER else FIRST); for (g in rest) g.step(dt / 4, if (one) TOGETHER else AFTER) }
            invalidate()
            if (still && !held) { going = false; pause() } else postOnAnimation(this)
        }
    }
    private fun go() { if (!going) { going = true; last = SystemClock.uptimeMillis(); removeCallbacks(blink); postOnAnimation(tick) } }

    // ---------- blinking ----------

    private var shownAt = 0L
    private val blink = Runnable { invalidate(); pause() }
    /** Nothing moves: it is drawn again only when a part goes or comes. */
    private fun pause() {
        removeCallbacks(blink)
        if (!page.settings.cursorBlink || look == null || !on) return
        val t = (SystemClock.uptimeMillis() - shownAt) % PERIOD
        postDelayed(blink, (listOf(OFF, OFF + LATER, PERIOD, PERIOD + LATER).first { it > t } - t))
    }
    private fun lit(late: Long): Boolean = !page.settings.cursorBlink || going || held || ((SystemClock.uptimeMillis() - shownAt - late).coerceAtLeast(0)) % PERIOD < OFF

    // ---------- drawing ----------

    private fun circleY(l: Look, top: Float, bottom: Float) = when (l) { Look.UNDER -> bottom + 15 * d; else -> max(top - 5 * d, minOf(10 * d, bottom)) }   // on the page to take hold of, even when its line runs off the top
    private fun bar(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) { fill.color = Ui.theme.text or (0xff shl 24); c.drawRect(x0, y0, x1, y1, fill) }
    private fun triangle(c: Canvas, x: Float, tip: Float, base: Float, half: Float) {
        fill.color = Ui.theme.text or (0xff shl 24); path.rewind(); path.moveTo(x, tip); path.lineTo(x - half, base); path.lineTo(x + half, base); path.close(); c.drawPath(path, fill)
    }
    private fun circle(c: Canvas, x: Float, y: Float, r: Float) { fill.color = Ui.theme.signal; c.drawCircle(x, y, r, fill) }

    override fun onDraw(c: Canvas) {
        ends?.let { (a, b) ->
            // what is selected: a half at each end
            a?.let { bar(c, it.left - d, it.top, it.left + d, it.bottom); circle(c, it.left, it.top - 6 * d, 6 * d) }
            b?.let { bar(c, it.left - d, it.top, it.left + d, it.bottom); triangle(c, it.left, it.bottom, it.bottom + 10 * d, 6 * d) }
            return
        }
        val l = look ?: return
        val x = rest[0].v; val top = rest[1].v; val bottom = rest[2].v
        val body = lit(if (l == Look.PLUMB) 0 else LATER)
        when (l) {
            Look.UNDER -> if (body) {
                triangle(c, x, bottom + 1 * d, bottom + 8 * d, 4 * d)
                bar(c, x - 18 * d, bottom + 14 * d, x - 7 * d, bottom + 16 * d); bar(c, x + 7 * d, bottom + 14 * d, x + 18 * d, bottom + 16 * d)
            }
            Look.PLUMB -> if (body) {
                val foot = bottom - 7 * d; val mid = top + (foot - top) * 0.62f
                bar(c, x - d, top, x + d, mid - d); bar(c, x - d, mid + d, x + d, foot); triangle(c, x, bottom, foot, 3.5f * d)
            }
            Look.LONG -> if (body) {
                val foot = bottom - 7 * d; val mid = (top + foot) / 2
                bar(c, x - 0.75f * d, top, x + 0.75f * d, mid - 2 * d); bar(c, x - 0.75f * d, mid + 2 * d, x + 0.75f * d, foot); triangle(c, x, bottom, foot, 3 * d)
            }
        }
        if (lit(0)) circleAt.let { circle(c, it.x, it.y, (if (l == Look.UNDER) 4.5f else 4f) * d) }
    }

    // ---------- a finger on it ----------

    private var held = false
    private var end = 0
    private var moved = false
    private val down = PointF()
    private var grab = 0f
    private var grabX = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val hold = Runnable { if (held && !moved) { opened = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); onOpen() } }
    private var opened = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // the pen writes, wherever it is
                if (e.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) return false
                val reach = 24 * d; end = 0
                fun on(x: Float, y: Float) = hypot(e.x - x, e.y - y) <= reach
                val s = ends
                if (s != null) {
                    val a = s.first; val b = s.second
                    end = if (a != null && on(a.left, a.top - 6 * d)) 1 else if (b != null && on(b.left, b.bottom + 6 * d)) 2 else return false
                    grab = if (end == 1) a!!.centerY() - e.y else b!!.centerY() - e.y; grabX = (if (end == 1) a!!.left else b!!.left) - e.x
                } else {
                    val l = look ?: return false; val c = circleAt
                    if (!on(c.x, c.y) && !(l != Look.UNDER && abs(e.x - rest[0].v) <= 8 * d && e.y in rest[1].v..rest[2].v)) return false
                    grab = (rest[1].to + rest[2].to) / 2 - e.y; grabX = rest[0].to - e.x
                }
                held = true; moved = false; opened = false; down.set(e.x, e.y)
                parent?.requestDisallowInterceptTouchEvent(true)
                if (end == 0) postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                if (!held) return false
                if (hypot(e.x - down.x, e.y - down.y) > slop) { moved = true; removeCallbacks(hold) }
                if (moved && !opened) carry(e, false)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!held) return false
                held = false; removeCallbacks(hold)
                if (moved && !opened) carry(e, true)
                else if (!opened && end == 0 && e.actionMasked == MotionEvent.ACTION_UP) { performClick(); onOpen() }
                shownAt = SystemClock.uptimeMillis(); go()
            }
        }
        return held || e.actionMasked == MotionEvent.ACTION_UP
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    private fun carry(e: MotionEvent, done: Boolean) {
        val p = PointF(e.x + grabX, max(0f, e.y + grab))
        if (end == 0) page.dropCaret(p.x, p.y, done) else page.pullSelection(end == 1, p, done)
    }

    companion object {
        /** Beside something this many lines tall, it is long and thin. */
        const val TALL = 1.8f
        const val FIRST = 60f
        const val AFTER = 26f
        const val TOGETHER = 42f
        const val PERIOD = 1100L
        const val OFF = 650L
        /** The rest goes, and comes, this much after the circle, ms. */
        const val LATER = 90L
    }
}
