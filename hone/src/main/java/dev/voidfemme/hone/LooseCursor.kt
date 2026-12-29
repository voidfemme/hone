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
import android.widget.Magnifier
import dev.voidfemme.hone.core.apparatus.CursorFigure
import dev.voidfemme.hone.core.apparatus.CursorLook
import dev.voidfemme.hone.core.apparatus.CursorMotion
import dev.voidfemme.hone.core.apparatus.CursorSpot
import dev.voidfemme.hone.core.apparatus.Shapes
import dev.voidfemme.hone.core.apparatus.Vec2
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The cursor. It is its own object: the apparatus is only ever an instrument, and never becomes this.
 * One stands in the page's writing ([PageSpot]), and one in whichever text field is being typed in ([FieldSpot]).
 * [CursorFigure] says how it looks and moves, as picked in the cursor studies: under the line in handwriting, where the
 * circle leads; a plumb line in typed text, over in one stroke, that beside a drawing only grows longer. Round a selection it comes apart.
 */
@SuppressLint("ViewConstructor")
class LooseCursor(context: Context, private val settings: Prefs, private val spot: Spot) : View(context) {
    /** What it stands in. All places are this view's px. */
    interface Spot {
        /** What holds the text. Another one: the cursor doesn't travel there, it comes up out of nothing. */
        val holder: Any?
        fun line(over: View): HonePage.CaretLine?
        fun ends(over: View): HonePage.LooseEnds?
        /** Moves as the text does, when what it is in scrolls or slides. */
        fun corner(over: View): Vec2
        /** The cursor to ([x], [y]), and whether it stands anywhere else for it. */
        fun put(over: View, x: Float, y: Float, done: Boolean): Boolean
        /** One end of the selection to ([x], [y]). */
        fun pull(over: View, start: Boolean, x: Float, y: Float, done: Boolean)
        fun stretch(ratio: Float, done: Boolean)
        /** Tapped or held: its keys. */
        fun open(over: View)
        /** Whether a tap just beside it is a tap on it, when it is already as near as it can stand. */
        val opensBeside: Boolean get() = true
        /** How long after it moved a press there is still the text's (the second tap on a word), ms. */
        val yields: Long get() = 0L
    }

    private val d = resources.displayMetrics.density
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val red = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.MITER; strokeWidth = RIM * 2 }
    private val path = Path()

    private val figure = CursorFigure()
    var look = CursorLook.PLUMB
        private set
    /** What is drawn now, dp, or null while there is no cursor. */
    val shown: Shapes? get() = figure.shown()
    val state: CursorFigure.State? get() = figure.state
    val still: Boolean get() = !figure.moving

    // ---------- where it belongs ----------

    private var holder: Any? = null
    private var line: HonePage.CaretLine? = null
    private var ends: HonePage.LooseEnds? = null
    private var corner = Vec2.Zero
    /** The page scrolled: it goes along with its text instead of setting off after it. */
    private var along = false
    private val watch = ViewTreeObserver.OnPreDrawListener { follow(); true }

    private fun watching(yes: Boolean) = viewTreeObserver.run { removeOnPreDrawListener(watch); if (yes) addOnPreDrawListener(watch) }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); watching(true) }
    override fun onDetachedFromWindow() { watching(false); drop(); removeCallbacks(tick); going = false; super.onDetachedFromWindow() }

    private fun follow() {
        val h = spot.holder; val e = spot.ends(this); val l = spot.line(this); val y = spot.corner(this)
        if (h === holder && e == ends && l == line && y == corner) return
        if (h !== holder && h != null) { figure.clear(); drop() }
        if (y != corner) along = true
        holder = h; ends = e; line = l; corner = y; movedAt = SystemClock.uptimeMillis(); cameAt = movedAt
        go()
    }

    private var going = false
    /** Every frame while it is on its way somewhere, and only then. */
    private val tick = object : Runnable { override fun run() { going = false; move(); invalidate(); if (figure.moving || figure.state == CursorFigure.State.GONE) go() } }
    private fun go() { if (!going && isAttachedToWindow) { going = true; postOnAnimation(tick) } }

    /** A line of text (px) as a place for the cursor (dp), no smaller than the smallest cursor. */
    private fun spotOf(r: RectF, tall: Float = 0f): CursorSpot {
        val text = r.height() / d; val h = maxOf(text, settings.cursorMinDp, 4f)
        // grown to the least height round the middle of the line; what hangs under the line stays where the line is
        return CursorSpot(Vec2(r.left / d, r.bottom / d + (if (look == CursorLook.UNDER) 0f else (h - text) / 2f)), h, maxOf(h, tall / d))
    }

    private var last: CursorFigure.Goal? = null
    private var steppedAt = 0L
    /** Tells the figure where to be, and moves it on. */
    private fun move() {
        val now = SystemClock.uptimeMillis(); val ms = if (steppedAt == 0L) 16f else (now - steppedAt).coerceIn(0L, 64L).toFloat()
        val e = ends; val l = line
        look = if (e?.typed ?: l?.typed ?: (look == CursorLook.PLUMB)) CursorLook.PLUMB else CursorLook.UNDER
        val to = when {
            e != null -> CursorFigure.selection(look, e.start?.let { spotOf(it) }, e.end?.let { spotOf(it) }, DOT)
            l == null || l.box.centerY() !in 0f..height.toFloat() -> null
            held == Hold.WHOLE && moved && !stretching -> CursorFigure.carried(look, spotOf(RectF(l.box).apply { offsetTo(finger.x, finger.y - height() / 2) }))
            else -> CursorFigure.resting(look, spotOf(l.box, l.tall))
        }
        if (to != null) {
            // out of nothing, and back into it
            if (figure.state == null) figure.toward(CursorFigure.gone(to))
            figure.toward(to, along || stretching || held == Hold.WHOLE && moved); last = to
        } else if (figure.state != null) {
            if (figure.state != CursorFigure.State.GONE) last?.let { figure.toward(CursorFigure.gone(it)) } else if (!figure.moving) figure.clear()
        }
        along = false
        figure.step(ms)
        steppedAt = if (figure.moving) now else 0L
        if (figure.moving) movedAt = now
    }

    // ---------- drawing ----------

    private var movedAt = 0L
    private var cameAt = 0L
    /** How far into its blink it is, ms: still for a moment, then blinking, then still again once left alone for a long while (null). */
    private fun blink(): Float? {
        if (!settings.cursorBlink || held != null || figure.moving || figure.state != CursorFigure.State.REST) return null
        val idle = SystemClock.uptimeMillis() - movedAt - BLINK_AFTER
        if (idle >= BLINKS * CursorMotion.BLINK_MS) return null
        if (idle < 0) { postInvalidateDelayed(-idle); return null }
        postInvalidateOnAnimation(); return idle.toFloat()
    }

    private fun polygon(c: Canvas, p: List<Vec2>, with: Paint) { path.rewind(); p.forEachIndexed { i, q -> if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }; path.close(); c.drawPath(path, with) }

    override fun onDraw(c: Canvas) {
        val s = figure.shown(blink()) ?: return
        val black = listOf(s.bar0, s.bar1).filter { it.w > 0.05f && it.h > 0.05f }.map { Shapes.barCorners(it) } + listOf(s.tri0, s.tri1).filter { it.w > 0.05f && it.h > 0.05f }.map { Shapes.triangleCorners(it) }
        val dots = listOf(s.dot0, s.dot1).distinct().filter { it.w > 0.05f }
        body.color = Ui.theme.text or (0xff shl 24); red.color = Ui.theme.signal; rim.color = Ui.theme.page or (0xff shl 24)
        c.save(); c.scale(d, d)
        // over a thin rim of the page's colour, so it stands clear of the ink behind it
        for (p in black) polygon(c, p, rim)
        for (q in dots) c.drawCircle(q.x, q.y, q.w, rim)
        for (p in black) polygon(c, p, body)
        for (q in dots) c.drawCircle(q.x, q.y, q.w, red)
        c.restore()
    }

    // ---------- a finger on it ----------

    private enum class Hold { WHOLE, START, END }
    private var held: Hold? = null
    private var moved = false
    private var opened = false
    private var beside = false
    private val down = PointF()
    /** From the finger to the point in the text it stands for. */
    private val grab = PointF()
    private val finger = PointF()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val hold = Runnable { if (held == Hold.WHOLE && !moved) { opened = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); spot.open(this) } }

    /** The middle of the circle to drag at one end of what is selected, px, or null while it is out of sight. */
    fun grip(start: Boolean): PointF? = (if (start) ends?.start else ends?.end)?.let { r -> look.grip(spotOf(r), start, DOT).first.let { PointF(it.x * d, it.y * d) } }

    /** Whether a pen takes hold of it, when it is right on it: not while the pen selects, erases or draws. */
    var penTakes: () -> Boolean = { true }

    private fun take(x: Float, y: Float, pen: Boolean): Hold? {
        if (ends != null) {
            fun far(p: PointF?) = p?.let { hypot(x - it.x, y - it.y) } ?: Float.MAX_VALUE
            val a = far(grip(true)); val b = far(grip(false))
            return if (minOf(a, b) > REACH * d) null else if (a <= b) Hold.START else Hold.END
        }
        val at = Vec2(x / d, y / d)
        val off = figure.shown()?.distanceTo(at) ?: return null
        // its circle is what a finger aims at, so there is no missing that by a little
        beside = off > BESIDE && (pen || figure.shown()!!.dot0.let { hypot(at.x - it.x, at.y - it.y) } > NEAR)
        return if (off <= if (pen) PEN_NEAR else NEAR) Hold.WHOLE else null
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // beside it, the pen writes
                val pen = PalmGuard.isPen(e, 0)
                if (pen && (!penTakes() || PalmGuard.Pen.writing(e.eventTime) || e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER || e.buttonState != 0)) return false
                if (SystemClock.uptimeMillis() - cameAt < spot.yields) return false
                val h = take(e.x, e.y, pen) ?: return false
                val r = (when (h) { Hold.WHOLE -> line?.box; Hold.START -> ends?.start; Hold.END -> ends?.end }) ?: return false
                // the point in the text follows the finger from the middle of the line, not from the circle
                grab.set(r.left - e.x, r.centerY() - e.y); finger.set(r.left, r.centerY())
                held = h; moved = false; opened = false; down.set(e.x, e.y)
                foot = h == Hold.WHOLE && look == CursorLook.PLUMB && e.y >= r.top + r.height() * 0.6f; tall0 = r.height(); stretching = false
                parent?.requestDisallowInterceptTouchEvent(true)
                if (h == Hold.WHOLE) postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                if (held == null) return false
                if (!moved && hypot(e.x - down.x, e.y - down.y) > slop) {
                    moved = true; removeCallbacks(hold)
                    stretching = foot && !opened && abs(e.y - down.y) > 2 * abs(e.x - down.x)
                }
                if (moved && !opened) { if (stretching) stretch(e, false) else carry(e, false) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val h = held ?: return false
                if (moved && !opened) { if (stretching) stretch(e, true) else carry(e, true) }
                else if (!opened && h == Hold.WHOLE && e.actionMasked == MotionEvent.ACTION_UP) {
                    performClick()
                    // a near miss is a tap in the text beside it
                    val went = beside && spot.put(this, e.x, e.y, true)
                    if (!beside || spot.opensBeside && !went) spot.open(this)
                }
                drop()
            }
        }
        go()
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    private fun drop() { held = null; moved = false; stretching = false; removeCallbacks(hold); if (lensUp) { lens.dismiss(); lensUp = false }; movedAt = SystemClock.uptimeMillis() }

    /** The plumb line pulled straight up or down by its foot: the letters' size goes with it. */
    private var foot = false
    private var stretching = false
    private var tall0 = 1f
    private fun stretch(e: MotionEvent, done: Boolean) {
        val least = 8f * d
        spot.stretch(maxOf(least, tall0 + e.y - down.y) / maxOf(least, tall0), done)
    }

    private fun carry(e: MotionEvent, done: Boolean) {
        finger.set((e.x + grab.x).coerceIn(0f, width.toFloat()), (e.y + grab.y).coerceIn(0f, height.toFloat()))
        val h = held!!
        if (h == Hold.WHOLE) spot.put(this, finger.x, finger.y, done) else spot.pull(this, h == Hold.START, finger.x, finger.y, done)
        if (!done) { lens.show(finger.x, finger.y); lensUp = true }
    }

    /** The loupe while it, or an end, is dragged: flat, no shadow, as the apparatus's own. */
    private val lens by lazy {
        Magnifier.Builder(this).setSize((110 * d).toInt(), (52 * d).toInt()).setCornerRadius(6 * d).setElevation(0f).setInitialZoom(1.4f)
            .setDefaultSourceToMagnifierOffset(0, (-72 * d).toInt()).build()
    }
    private var lensUp = false

    companion object {
        /** The rim's width, dp. */
        const val RIM = 1.25f
        /** The circle at an end of a selection, its least radius, and how near a press must be, dp. */
        const val DOT = 9f
        const val REACH = 24f
        /** How near it a finger takes hold of it, and how near a tap still counts as on it, dp. */
        const val NEAR = 14f
        const val PEN_NEAR = 5f
        const val BESIDE = 5f
        const val BLINK_AFTER = 600L
        /** Whole blinks before it rests, about 20 s. */
        const val BLINKS = 19
    }
}
