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
import kotlin.math.hypot

/**
 * Controls placed on a page as part of its content (sliders, switches, checkboxes, choice rows,
 * readouts), drawn over it, flat, in the page's own colours.
 *
 * Touch: a control takes a touch only where it is; anything else goes on to the page. It is used
 * where it stands: a slider follows the finger, the others take a tap. Placing, moving,
 * stretching and binding one are [HonePage]'s operations, for the interface to offer.
 */
class ControlLayer(context: Context) : View(context) {

    /** One control as it's drawn now. [rect] is in this view's px. [raw] is its value as written; null when it has none. */
    class Shown(
        val control: DocControl,
        val rect: RectF,
        val spec: ValueSpec,
        val raw: String?,
        val title: String,
        /** Its layer isn't locked: it can be moved and stretched. */
        val movable: Boolean = true,
    ) {
        val id: Long get() = control.id
        val kind: ControlKind get() = control.kind
        /** Bound to something it can show. */
        val live: Boolean get() = raw != null && spec.fits(kind)
    }

    var controls: List<Shown> = emptyList()
        set(v) { field = v; invalidate() }

    /** The control being worked on, if any: framed in the selection colour. */
    var selected: Long? = null
        set(v) { if (field != v) { field = v; invalidate() } }

    /** A value set by hand: [done] when the finger lifts (a slider sends many before). */
    var onSet: ((Shown, String, done: Boolean) -> Unit)? = null
    /** A control that isn't bound to anything yet was tapped. */
    var onUnbound: ((Shown) -> Unit)? = null

    /** A finger held still on a control: it is to be worked on. */
    var onHold: ((Shown) -> Unit)? = null
    private val held = Runnable {
        val s = target ?: return@Runnable
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        finish(); onHold?.invoke(s)
    }

    private val d = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    // ---------------------------------------------------------------- drawing

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG)
    private val value = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }

    /** A slider being dragged: its id and where its handle is (0 to 1), drawn there before the value comes back. */
    private var sliding: Pair<Long, Double>? = null

    override fun onDraw(c: Canvas) {
        for (s in controls) drawControl(c, s)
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
            val why = if (s.raw == null) "not bound" else "can't show ${s.raw}"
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

    private fun drawFrame(c: Canvas, s: Shown) {
        if (selected != s.id) return
        val pad = 4 * d
        line.color = HexColor.withAlpha(Ui.theme.selection, 0xff); line.strokeWidth = Ui.heavy(context).toFloat()
        c.drawRect(s.rect.left - pad, s.rect.top - pad, s.rect.right + pad, s.rect.bottom + pad, line)
    }

    private fun ellipsize(s: String, p: Paint, max: Float): String {
        if (p.measureText(s) <= max) return s
        var n = s.length
        while (n > 1 && p.measureText(s, 0, n) + p.measureText("…") > max) n--
        return s.substring(0, n) + "…"
    }

    // ---------------------------------------------------------------- touch

    private enum class Act { NONE, SLIDE, TAP }

    private var act = Act.NONE
    private var target: Shown? = null
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var lastSent: String? = null
    /** The control under (x, y), front first. */
    fun at(x: Float, y: Float): Shown? {
        val pad = 6 * d
        return controls.lastOrNull { s -> x >= s.rect.left - pad && x <= s.rect.right + pad && y >= s.rect.top - pad && y <= s.rect.bottom + pad }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hit = at(e.x, e.y) ?: return false
                target = hit; downX = e.x; downY = e.y; moved = false; lastSent = null
                act = when {
                    !hit.live -> Act.TAP
                    hit.kind == ControlKind.SLIDER -> Act.SLIDE
                    hit.kind == ControlKind.READOUT -> Act.NONE
                    else -> Act.TAP
                }
                parent?.requestDisallowInterceptTouchEvent(true)
                if (e.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) postDelayed(held, ViewConfiguration.getLongPressTimeout().toLong())
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val s = target ?: return true
                if (!moved && hypot(e.x - downX, e.y - downY) > slop) { moved = true; removeCallbacks(held) }
                if (moved && act == Act.SLIDE) slideTo(s, e.x, done = false)
                return true
            }
            MotionEvent.ACTION_UP -> {
                val s = target ?: return true
                when (act) {
                    // a tap on a slider jumps it there
                    Act.SLIDE -> slideTo(s, e.x, done = true)
                    Act.TAP -> if (!moved) tap(s, e.x)
                    Act.NONE -> Unit
                }
                finish()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                target?.let { s -> if (act == Act.SLIDE && moved) lastSent?.let { onSet?.invoke(s, it, true) } }
                finish()
                return true
            }
        }
        return target != null
    }

    private fun finish() {
        removeCallbacks(held)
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
