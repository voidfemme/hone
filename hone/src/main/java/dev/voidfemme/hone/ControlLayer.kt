package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import dev.voidfemme.hone.core.ControlKind
import dev.voidfemme.hone.core.ControlMath
import dev.voidfemme.hone.core.DocControl
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.ValueSpec
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Placed controls, drawn over a page: sliders, switches, checkboxes, choice rows, readouts.
 *
 * Flat, in the page's own colours, like the rest of Hone: a filled circle is a handle you
 * drag (a slider's), a square is something you press, a bar separates, and red marks only
 * what is on or in hand. No shadows.
 *
 * Touch: a control takes a touch only where it is (anything else goes on to the page).
 * Drag a slider, tap a switch, a box or a choice. Hold one still to pick it up: it's
 * framed in the selection colour, and then dragging moves it and its round handle at the
 * right edge stretches it. Tap anywhere off it to put it down.
 */
class ControlLayer(context: Context) : View(context) {

    /** One control as it's drawn now. [rect] is in this view's px. [raw] is its value as written; null when it has none. */
    class Shown(
        val control: DocControl,
        val rect: RectF,
        val spec: ValueSpec,
        val raw: String?,
        val title: String,
        /** Its layer isn't locked: it can be picked up, moved, stretched. */
        val movable: Boolean = true,
    ) {
        val id: Long get() = control.id
        val kind: ControlKind get() = control.kind
        /** Bound to something it can show. */
        val live: Boolean get() = raw != null && spec.fits(kind)
    }

    var controls: List<Shown> = emptyList()
        set(v) { field = v; invalidate() }

    /** The control picked up (framed; dragging moves it), if any. */
    var selected: Long? = null
        set(v) { if (field != v) { field = v; invalidate() } }

    /** A control being carried in from the strip: its outline, where it would land. */
    var ghost: Pair<ControlKind, RectF>? = null
        set(v) { field = v; invalidate() }

    /** A value set by hand: [done] when the finger lifts (a slider sends many before). */
    var onSet: ((Shown, String, done: Boolean) -> Unit)? = null
    /** A control picked up (held still), or put down (null). */
    var onPick: ((Shown?) -> Unit)? = null
    /** A picked-up control dragged by (dx, dy) px since the drag began; [done] at the end. */
    var onMove: ((Shown, Float, Float, done: Boolean) -> Unit)? = null
    /** A picked-up control stretched by dw px since the stretch began. */
    var onStretch: ((Shown, Float, done: Boolean) -> Unit)? = null
    /** A control that isn't bound to anything yet was tapped. */
    var onUnbound: ((Shown) -> Unit)? = null

    private val d = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val holdMs = ViewConfiguration.getLongPressTimeout().toLong()

    // ---------------------------------------------------------------- drawing

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG)
    private val value = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }

    /** A slider being dragged: its id and where its handle is (0 to 1), drawn there before the value comes back. */
    private var sliding: Pair<Long, Double>? = null

    override fun onDraw(c: Canvas) {
        for (s in controls) drawControl(c, s)
        ghost?.let { (kind, r) ->
            line.color = Ui.theme.selection.let { HexColor.withAlpha(it, 0xff) }
            line.strokeWidth = Ui.heavy(context).toFloat()
            c.drawRect(r, line)
            label.textSize = 12 * d; label.typeface = Ui.sans; label.color = Ui.theme.muted
            c.drawText(kind.word, r.left + 6 * d, r.top + 15 * d, label)
        }
    }

    private fun drawControl(c: Canvas, s: Shown) {
        val t = Ui.theme
        val r = s.rect
        val ink = HexColor.withAlpha(t.text, 0xff)
        val rule = Ui.rule(context).toFloat()
        // the page under it, so it reads over ink
        fill.color = HexColor.withAlpha(t.page, 0xff)
        c.drawRect(r, fill)

        // the label along the top, the value at the right
        label.typeface = Ui.sansMedium; label.textSize = 12 * d; label.color = t.muted
        val name = if (t.lowercase) s.title.lowercase(Locale.getDefault()) else s.title
        val labelY = r.top + 13 * d
        c.drawText(ellipsize(name, label, r.width() * 0.62f), r.left, labelY, label)
        val body = RectF(r.left, r.top + LABEL_DP * d, r.right, r.bottom)

        if (!s.live) {
            label.typeface = Ui.sans; label.textSize = 13 * d; label.color = t.muted
            line.color = t.muted; line.strokeWidth = rule
            c.drawRect(body.left, body.top + 2 * d, body.right, body.bottom - 2 * d, line)
            val why = if (s.raw == null) "hold to pick up · tap to bind" else "can't show ${s.raw}"
            c.drawText(ellipsize(why, label, body.width() - 12 * d), body.left + 6 * d, body.centerY() + 4.5f * d, label)
            drawFrame(c, s)
            return
        }

        val shownValue = ControlMath.shown(s.spec, s.raw)
        // a slider says its value in figures; a switch, box, choice or readout shows it already
        if (s.kind == ControlKind.SLIDER) {
            value.textSize = 12 * d; value.color = ink
            val v = ellipsize(shownValue, value, r.width() * 0.36f)
            c.drawText(v, r.right - value.measureText(v), labelY, value)
        }

        when (s.kind) {
            ControlKind.SLIDER -> {
                val knob = KNOB_DP * d
                val l = body.left + knob; val rr = body.right - knob
                val cy = body.centerY()
                val f = sliding?.takeIf { it.first == s.id }?.second ?: ControlMath.slidFraction(s.spec, s.raw)
                val x = (l + (rr - l) * f).toFloat()
                // the track: a thin rule; the part up to the handle, heavy
                fill.color = t.muted
                c.drawRect(l, cy - rule / 2, rr, cy + rule / 2, fill)
                fill.color = ink
                val heavy = Ui.heavy(context).toFloat()
                c.drawRect(l, cy - heavy, x, cy + heavy, fill)
                // ticks for a choice's stops
                if (s.spec is ValueSpec.Choice) {
                    val n = s.spec.options.size
                    for (i in 0 until n) { val tx = l + (rr - l) * i / maxOf(1, n - 1); c.drawRect(tx - rule / 2, cy - 5 * d, tx + rule / 2, cy + 5 * d, fill) }
                }
                fill.color = if (sliding?.first == s.id) t.signal else ink
                c.drawCircle(x, cy, knob, fill)
            }
            ControlKind.SWITCH -> {
                val h = minOf(body.height() - 8 * d, 26 * d)
                val box = RectF(body.left, body.centerY() - h / 2, body.left + 2 * h, body.centerY() + h / 2)
                line.color = ink; line.strokeWidth = Ui.heavy(context).toFloat()
                c.drawRect(box, line)
                val on = ControlMath.bool(s.raw)
                val inset = 4 * d
                fill.color = if (on) t.signal else ink
                if (on) c.drawRect(box.left + h + inset / 2, box.top + inset, box.right - inset, box.bottom - inset, fill)
                else c.drawRect(box.left + inset, box.top + inset, box.left + h - inset / 2, box.bottom - inset, fill)
            }
            ControlKind.CHECK -> {
                val h = minOf(body.height() - 8 * d, 24 * d)
                val box = RectF(body.left, body.centerY() - h / 2, body.left + h, body.centerY() + h / 2)
                line.color = ink; line.strokeWidth = Ui.heavy(context).toFloat()
                c.drawRect(box, line)
                if (ControlMath.bool(s.raw)) { fill.color = t.signal; val i = 5 * d; c.drawRect(box.left + i, box.top + i, box.right - i, box.bottom - i, fill) }
            }
            ControlKind.CHOICE -> {
                val cells = ControlMath.cells(s.spec)
                val chosen = cells.indexOfFirst { it.value.equals(s.raw?.trim(), ignoreCase = true) }
                val top = body.top + 3 * d; val bottom = body.bottom - 3 * d
                val w = body.width() / maxOf(1, cells.size)
                line.color = ink; line.strokeWidth = rule
                label.typeface = Ui.sansMedium; label.textSize = 13 * d
                for ((i, o) in cells.withIndex()) {
                    val cell = RectF(body.left + i * w, top, body.left + (i + 1) * w, bottom)
                    if (i == chosen) { fill.color = t.signal; c.drawRect(cell, fill) }
                    c.drawRect(cell, line)
                    label.color = if (i == chosen) t.onSignal else ink
                    val text = ellipsize(if (t.lowercase) o.label.lowercase(Locale.getDefault()) else o.label, label, w - 8 * d)
                    c.drawText(text, cell.centerX() - label.measureText(text) / 2, cell.centerY() + 4.5f * d, label)
                }
            }
            ControlKind.READOUT -> {
                value.textSize = 20 * d; value.color = ink
                val v = ellipsize(shownValue, value, body.width())
                c.drawText(v, body.left, body.centerY() + 7 * d, value)
                fill.color = ink
                c.drawRect(body.left, body.bottom - rule, body.right, body.bottom, fill)
            }
        }
        drawFrame(c, s)
    }

    /** Picked up: framed in the selection colour, with a round handle at the right edge to stretch it. */
    private fun drawFrame(c: Canvas, s: Shown) {
        if (selected != s.id) return
        val pad = 4 * d
        line.color = HexColor.withAlpha(Ui.theme.selection, 0xff); line.strokeWidth = Ui.heavy(context).toFloat()
        c.drawRect(s.rect.left - pad, s.rect.top - pad, s.rect.right + pad, s.rect.bottom + pad, line)
        if (s.movable) {
            fill.color = HexColor.withAlpha(Ui.theme.text, 0xff)
            c.drawCircle(s.rect.right + pad, s.rect.centerY(), KNOB_DP * 0.8f * d, fill)
        }
    }

    private fun ellipsize(s: String, p: Paint, max: Float): String {
        if (p.measureText(s) <= max) return s
        var n = s.length
        while (n > 1 && p.measureText(s, 0, n) + p.measureText("…") > max) n--
        return s.substring(0, n) + "…"
    }

    // ---------------------------------------------------------------- touch

    private enum class Act { NONE, SLIDE, TAP, MOVE, STRETCH }

    private var act = Act.NONE
    private var target: Shown? = null
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var lastSent: String? = null
    private val hold = Runnable {
        val s = target ?: return@Runnable
        if (!moved && act != Act.MOVE && act != Act.STRETCH) {
            // held still: picked up (a slider that hasn't moved keeps its value)
            sliding = null
            act = Act.MOVE
            selected = s.id
            onPick?.invoke(s)
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        }
    }

    /** The control under (x, y), front first. */
    fun at(x: Float, y: Float): Shown? {
        val pad = 6 * d
        return controls.lastOrNull { s -> x >= s.rect.left - pad && x <= s.rect.right + pad && y >= s.rect.top - pad && y <= s.rect.bottom + pad }
    }

    private fun stretchHandle(s: Shown, x: Float, y: Float): Boolean =
        s.movable && hypot(x - (s.rect.right + 4 * d), y - s.rect.centerY()) <= 2.2f * KNOB_DP * d

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val sel = controls.firstOrNull { it.id == selected }
                val hit = if (sel != null && stretchHandle(sel, e.x, e.y)) sel else at(e.x, e.y)
                if (hit == null) {
                    // off every control: put down what's picked up, and let the page have the touch
                    if (selected != null) { selected = null; onPick?.invoke(null) }
                    return false
                }
                target = hit; downX = e.x; downY = e.y; moved = false; lastSent = null
                act = when {
                    hit.id == selected && hit.movable && stretchHandle(hit, e.x, e.y) -> Act.STRETCH
                    hit.id == selected && hit.movable -> Act.MOVE
                    hit.id == selected -> Act.NONE
                    !hit.live -> Act.TAP
                    hit.kind == ControlKind.SLIDER -> Act.SLIDE
                    hit.kind == ControlKind.READOUT -> Act.NONE
                    else -> Act.TAP
                }
                if (hit.id != selected && selected != null) { selected = null; onPick?.invoke(null) }
                if (act != Act.MOVE && act != Act.STRETCH) postDelayed(hold, holdMs)
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val s = target ?: return false
                val dx = e.x - downX; val dy = e.y - downY
                if (!moved && hypot(dx, dy) > slop) { moved = true; removeCallbacks(hold) }
                if (!moved) return true
                when (act) {
                    Act.SLIDE -> slideTo(s, e.x, done = false)
                    Act.MOVE -> onMove?.invoke(s, dx, dy, false)
                    Act.STRETCH -> onStretch?.invoke(s, dx, false)
                    else -> Unit
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(hold)
                val s = target ?: return false
                when (act) {
                    // a tap on a slider jumps it there
                    Act.SLIDE -> slideTo(s, e.x, done = true)
                    Act.MOVE -> if (moved) onMove?.invoke(s, e.x - downX, e.y - downY, true)
                    Act.STRETCH -> if (moved) onStretch?.invoke(s, e.x - downX, true)
                    Act.TAP -> if (!moved) tap(s, e.x)
                    Act.NONE -> Unit
                }
                finish()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(hold)
                target?.let { s ->
                    if (act == Act.MOVE && moved) onMove?.invoke(s, 0f, 0f, true)
                    if (act == Act.STRETCH && moved) onStretch?.invoke(s, 0f, true)
                    if (act == Act.SLIDE && moved) lastSent?.let { onSet?.invoke(s, it, true) }
                }
                finish()
                return true
            }
        }
        return target != null
    }

    private fun finish() {
        target = null; act = Act.NONE; sliding = null
        invalidate()
    }

    private fun slideTo(s: Shown, x: Float, done: Boolean) {
        val knob = KNOB_DP * d
        val l = s.rect.left + knob; val r = s.rect.right - knob
        val f = ((x - l) / maxOf(1f, r - l)).toDouble().coerceIn(0.0, 1.0)
        sliding = s.id to f
        invalidate()
        val v = ControlMath.slide(s.spec, f) ?: return
        if (v != lastSent || done) { lastSent = v; onSet?.invoke(s, v, done) }
    }

    private fun tap(s: Shown, x: Float) {
        if (!s.live) { onUnbound?.invoke(s); return }
        val v = when (s.kind) {
            ControlKind.SWITCH, ControlKind.CHECK -> ControlMath.onOff(!ControlMath.bool(s.raw))
            ControlKind.CHOICE -> {
                val cells = ControlMath.cells(s.spec)
                if (cells.isEmpty()) return
                val i = ((x - s.rect.left) / s.rect.width() * cells.size).toInt().coerceIn(0, cells.lastIndex)
                cells[i].value
            }
            else -> return
        }
        onSet?.invoke(s, v, true)
    }

    override fun onDetachedFromWindow() { removeCallbacks(hold); super.onDetachedFromWindow() }

    companion object {
        /** A control's height: the label line and the body, dp. */
        const val LABEL_DP = 18f
        const val BODY_DP = 34f
        const val HEIGHT_DP = LABEL_DP + BODY_DP
        /** A slider handle's radius, dp. */
        const val KNOB_DP = 9f
        /** The narrowest a control is drawn, dp. */
        fun minWidthDp(kind: ControlKind): Float = when (kind) {
            ControlKind.SWITCH, ControlKind.CHECK -> 80f
            ControlKind.READOUT -> 80f
            else -> 120f
        }
    }
}
