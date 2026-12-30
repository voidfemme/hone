package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import dev.voidfemme.hone.core.HexColor
import java.util.Locale
import kotlin.math.abs

/** The interface's own words are lowercase, unless the theme says otherwise. */
fun String.shown(): String = if (Ui.theme.lowercase) lowercase(Locale.getDefault()) else this

/** Signs built from bar, square, circle and triangle, on a 24 unit grid with a 2 unit line. */
enum class Sign { WRITE, DRAW, SELECT, ERASE, UNDO, REDO, INDEX, HUB, FILL }

object Signs {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    private fun tri(c: Canvas, x: Float, y: Float, r: Float, angle: Float) {
        c.save(); c.translate(x, y); c.rotate(angle)
        path.rewind(); path.moveTo(0f, -r); path.lineTo(r * 0.8f, r * 0.7f); path.lineTo(-r * 0.8f, r * 0.7f); path.close()
        p.style = Paint.Style.FILL; c.drawPath(path, p); c.restore()
    }

    /** [s] drawn about ([x], [y]), [u] px to a unit. */
    fun draw(c: Canvas, s: Sign, x: Float, y: Float, u: Float, colour: Int) {
        p.color = colour; p.strokeWidth = 2f; p.strokeCap = Paint.Cap.BUTT; p.pathEffect = null
        c.save(); c.translate(x, y); c.scale(u, u)
        fun line(x0: Float, y0: Float, x1: Float, y1: Float) { p.style = Paint.Style.STROKE; c.drawLine(x0, y0, x1, y1, p) }
        when (s) {
            Sign.WRITE -> { line(-9f, 8f, 9f, 8f); tri(c, 0f, -1f, 7f, 180f) }
            Sign.DRAW -> { p.style = Paint.Style.STROKE; c.drawArc(-9f, -6f, 17f, 20f, 180f, 82f, false, p); tri(c, 7f, -6f, 5f, 75f) }
            Sign.SELECT -> for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
                line(sx * 10f, sy * 8f, sx * 4f, sy * 8f); line(sx * 9f, sy * 8f, sx * 9f, sy * 3f)
            }
            // a line, and a square of it gone
            Sign.ERASE -> { line(-10f, 6f, -5f, 6f); line(5f, 6f, 10f, 6f); p.style = Paint.Style.STROKE; c.drawRect(-5f, -8f, 5f, 2f, p) }
            Sign.UNDO -> { line(-3f, 0f, 10f, 0f); tri(c, -6f, 0f, 6f, -90f) }
            Sign.REDO -> { line(-10f, 0f, 3f, 0f); tri(c, 6f, 0f, 6f, 90f) }
            // a ring, filling
            Sign.FILL -> { p.style = Paint.Style.STROKE; c.drawCircle(0f, -1f, 9f, p); p.style = Paint.Style.FILL; c.drawArc(-9f, -10f, 9f, 8f, 0f, 180f, true, p) }
            // a list
            Sign.INDEX -> for (y in intArrayOf(-6, 0, 6)) { line(-10f, y.toFloat(), -7f, y.toFloat()); line(-4f, y.toFloat(), 10f, y.toFloat()) }
            // a page, and the ways out of it
            Sign.HUB -> { for (y in intArrayOf(-7, 0, 7)) line(-3f, 0f, 10f, y.toFloat()); p.style = Paint.Style.FILL; c.drawRect(-10f, -4f, -2f, 4f, p) }
        }
        c.restore()
    }
}

/**
 * A square to press: its sign over its word. Pressed it is a black field, active a red one, and
 * when it can do nothing now it goes quiet but keeps its place.
 */
open class Key(context: Context, val sign: Sign, label: String) : View(context) {
    /** The word on it; what a screen reader says is [contentDescription]. */
    var label: String = label
        set(v) { if (v != field) { field = v; invalidate() } }
    /** Lit: this is what is going on now. */
    var on = false
        set(v) { if (v != field) { field = v; isSelected = v; invalidate() } }
    /** Nothing for it to do now: drawn grey, still in its place, and pressing it says why. */
    var quiet = false
        set(v) { if (v != field) { field = v; invalidate() } }

    protected val slop = Ui.dp(context, 8f)
    private val fill = Paint()
    private val type = Paint(Paint.ANTI_ALIAS_FLAG)

    init { contentDescription = label; isClickable = true; isFocusable = true }

    override fun onDraw(c: Canvas) {
        val t = Ui.theme
        val field = if (isPressed) HexColor.withAlpha(t.text, 0xff) else if (on) t.signal else 0
        if (field != 0) { fill.color = field; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill) }
        val ink = if (isPressed) HexColor.withAlpha(t.page, 0xff) else if (on) t.onSignal else if (quiet) t.labels else t.text
        val d = resources.displayMetrics.density
        type.color = ink; type.typeface = Ui.sansMedium; type.textAlign = Paint.Align.CENTER
        type.textSize = Ui.sp(context, 13f)
        val word = label.shown()
        val room = width - 6 * d
        val w = type.measureText(word)
        if (w > room) type.textSize *= room / w
        val base = height - 7 * d
        c.drawText(word, width / 2f, base, type)
        Signs.draw(c, sign, width / 2f, (base - type.textSize) / 2f + 2 * d, d, ink)
        if (isFocused) { fill.color = t.link; c.drawRect(0f, height - 4 * d, width.toFloat(), height.toFloat(), fill) }
    }

    override fun onFocusChanged(gain: Boolean, direction: Int, previous: android.graphics.Rect?) { super.onFocusChanged(gain, direction, previous); invalidate() }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Button"
        if (quiet && Build.VERSION.SDK_INT >= 30) info.stateDescription = "nothing to do now"
    }

    protected fun press(down: Boolean) { isPressed = down; invalidate() }
    protected fun inside(e: MotionEvent) = e.x >= -slop && e.y >= -slop && e.x < width + slop && e.y < height + slop
}

/**
 * What the pen does. A press lights it and it stays. Held, it is on only while held. [again] is
 * told of a second press soon after the first.
 */
class ModeKey(context: Context, sign: Sign, label: String, private val pick: () -> Unit, private val back: () -> Unit, private val again: (() -> Unit)? = null) : Key(context, sign, label) {
    private var downAt = 0L
    private var lastTap = 0L
    private var wasOn = false

    @Suppress("ClickableViewAccessibility")   // a screen reader's click comes through performClick, below
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downAt = e.eventTime; wasOn = on; press(true); if (!on) pick() }
            MotionEvent.ACTION_MOVE -> if (isPressed && !inside(e)) press(false)
            MotionEvent.ACTION_UP -> {
                val held = e.eventTime - downAt > ViewConfiguration.getLongPressTimeout()
                press(false)
                if (held) { if (!wasOn) back() }
                else if (!inside(e)) { if (!wasOn) back() }
                else {
                    if (again != null && e.eventTime - lastTap < ViewConfiguration.getDoubleTapTimeout()) { again.invoke(); lastTap = 0L } else lastTap = e.eventTime
                }
            }
            MotionEvent.ACTION_CANCEL -> { press(false); if (!wasOn) back() }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); pick(); return true }
}

/**
 * One step by a press; pulled out sideways from the rail, a step for every [NOTCH_DP], and slid
 * back the steps come back the other way. Back where it began, nothing has changed.
 */
class StepKey(context: Context, sign: Sign, label: String, private val outward: () -> Int,
              private val step: (forward: Boolean) -> Boolean, private val tick: () -> Unit) : Key(context, sign, label) {
    private var x0 = 0f
    private var taken = 0
    private var stopped = false
    private var pulling = false

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.rawX; taken = 0; stopped = false; pulling = false; press(true) }
            MotionEvent.ACTION_MOVE -> {
                val out = (e.rawX - x0) * outward()
                if (!pulling && abs(out) > slop) { pulling = true; parent?.requestDisallowInterceptTouchEvent(true) }
                if (pulling) go(((out - slop) / Ui.dp(context, NOTCH_DP)).toInt().coerceAtLeast(0))
            }
            MotionEvent.ACTION_UP -> { press(false); if (!pulling && inside(e)) performClick() }
            MotionEvent.ACTION_CANCEL -> { press(false); if (pulling) go(0) }
        }
        return true
    }

    private fun go(want: Int) {
        // pulled past the last step it is refused once, not at every move of the finger
        while (taken < want && !stopped) { Refusals.asked(this); if (!step(true)) { stopped = true; break }; taken++; tick() }
        while (taken > want) { if (!step(false)) break; taken--; stopped = false; tick() }
    }

    override fun performClick(): Boolean { super.performClick(); Refusals.asked(this); step(true); return true }

    companion object { const val NOTCH_DP = 28f }
}
