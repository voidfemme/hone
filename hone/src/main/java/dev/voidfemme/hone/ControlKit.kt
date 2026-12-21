package dev.voidfemme.hone

import android.content.Context
import android.graphics.Paint
import android.text.Editable
import android.text.Spanned
import android.text.style.LineHeightSpan
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.voidfemme.hone.core.Binding
import dev.voidfemme.hone.core.Conf
import dev.voidfemme.hone.core.ControlKind
import dev.voidfemme.hone.core.ValueSpec
import kotlin.math.abs

/**
 * What every screen with placed controls shares: the pieces you take from the strip, the
 * list of things a control can set, and the hone.conf page's room for controls under its lines.
 */
object ControlKit {

    /** The pieces, in the order the strip shows them. */
    val kinds = listOf(ControlKind.SLIDER, ControlKind.SWITCH, ControlKind.CHECK, ControlKind.CHOICE, ControlKind.READOUT)

    /**
     * The strip's pieces, one key each: tap one to place it (where the host decides), or
     * drag it up out of the strip and let go where it should go. [carry] hears the drag in
     * screen px; [done] when it ends, with [cancelled] if it was taken away.
     */
    fun pieces(c: Context, tap: (ControlKind) -> Unit, carry: (ControlKind, Float, Float, done: Boolean, cancelled: Boolean) -> Unit): List<View> {
        val slop = ViewConfiguration.get(c).scaledTouchSlop * 1.5f
        return kinds.map { kind ->
            Ui.button(c, kind.word) { tap(kind) }.apply {
                contentDescription = "Place a ${kind.word}: tap, or drag it onto the page"
                var x0 = 0f; var y0 = 0f; var carrying = false
                setOnTouchListener { v, e ->
                    when (e.actionMasked) {
                        MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; carrying = false; v.isPressed = true; true }
                        MotionEvent.ACTION_MOVE -> {
                            // up and out of the strip: carried; sideways is the strip scrolling
                            if (!carrying && y0 - e.rawY > slop && y0 - e.rawY > abs(e.rawX - x0)) {
                                carrying = true; v.isPressed = false
                                v.parent?.requestDisallowInterceptTouchEvent(true)
                            }
                            if (carrying) carry(kind, e.rawX, e.rawY, false, false)
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            v.isPressed = false
                            if (carrying) carry(kind, e.rawX, e.rawY, true, false)
                            else if (e.x >= 0 && e.y >= 0 && e.x <= v.width && e.y <= v.height) v.performClick()
                            true
                        }
                        MotionEvent.ACTION_CANCEL -> { v.isPressed = false; if (carrying) carry(kind, e.rawX, e.rawY, true, true); true }
                        else -> false
                    }
                }
            }
        }
    }

    /** A hone.conf setting a control of [kind] can show and set. */
    fun fits(s: HoneConf.Setting, kind: ControlKind) = s.spec.fits(kind)

    /**
     * What a control of [kind] can set, as a list to pick from: values on this page
     * ([pageValues], and a new one called [fresh]) when there's a page, then hone.conf's
     * settings that suit it, those named in [first] at the top.
     */
    fun bindList(c: Context, kind: ControlKind, pageValues: List<String>?, fresh: String?, current: Binding, first: List<String> = emptyList(), pick: (Binding) -> Unit): View {
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        fun head(s: String) = col.addView(Ui.label(c, s, 14f, bold = true).apply { setPadding(0, Ui.dpi(c, 10f), 0, Ui.dpi(c, 2f)) })
        fun row(word: String, about: String?, b: Binding) {
            val key = Ui.button(c, word) { pick(b) }.apply { if (b == current) Ui.setActive(this, true) }
            val r = Ui.row(c, key)
            if (about != null) r.addView(Ui.muted(c, about, 12f).apply { setPadding(Ui.dpi(c, 8f), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
            col.addView(r)
        }
        if (pageValues != null) {
            head("a value on this page")
            if (fresh != null) row("new: $fresh", "kept with this page; name it later", Binding.PageValue(fresh))
            for (n in pageValues) row(n, null, Binding.PageValue(n))
        }
        val settings = HoneConf.settings.filter { fits(it, kind) }
        val ordered = settings.filter { it.key in first }.sortedBy { first.indexOf(it.key) } + settings.filter { it.key !in first }
        head(if (ordered.isEmpty()) "no hone.conf setting suits a ${kind.word}" else "a line of hone.conf")
        for (s in ordered) row(s.key, s.comment, Binding.ConfLine(s.key))
        return ScrollView(c).apply { addView(col) }
    }

    // ---------------------------------------------------------------- hone.conf: room under a line

    /** Room under a line of the settings page, for its control. */
    class Gap(val px: Int) : LineHeightSpan {
        override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanstartv: Int, lineHeight: Int, fm: Paint.FontMetricsInt) {
            // only below the span's last line
            val sp = text as? Spanned ?: return
            if (end < sp.getSpanEnd(this)) return
            fm.descent += px
            fm.bottom += px
        }
    }

    /** One control on the settings page: its line, key and kind. */
    class ConfSpot(val line: Int, val key: String, val kind: ControlKind, val value: String?)

    /** The lines of [text] that ask for a control. */
    fun confSpots(text: CharSequence): List<ConfSpot> {
        val out = ArrayList<ConfSpot>()
        text.toString().lines().forEachIndexed { i, l ->
            val kind = Conf.markerOf(l) ?: return@forEachIndexed
            val key = Conf.keyOf(l) ?: return@forEachIndexed
            out += ConfSpot(i, key, kind, Conf.valueOf(l))
        }
        return out
    }

    /** Makes room under every line of [e] that asks for a control ([gapPx] tall), and none under the rest. */
    fun gaps(e: Editable, gapPx: Int) {
        for (g in e.getSpans(0, e.length, Gap::class.java)) e.removeSpan(g)
        val s = e.toString()
        var start = 0
        for (l in s.split('\n')) {
            val end = start + l.length
            if (Conf.markerOf(l) != null && Conf.keyOf(l) != null && end > start) e.setSpan(Gap(gapPx), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            start = end + 1
        }
    }

    /** Where line [n] of [text] starts and ends (without its newline). */
    fun lineRange(text: CharSequence, n: Int): IntRange? {
        var start = 0
        var i = 0
        val s = text.toString()
        while (i < n) {
            val nl = s.indexOf('\n', start)
            if (nl < 0) return null
            start = nl + 1; i++
        }
        val end = s.indexOf('\n', start).let { if (it < 0) s.length else it }
        return start until end
    }

    /** Line [n] of [field] replaced by [change] of it, keeping the text cursor where it was. */
    fun changeLine(field: EditText, n: Int, change: (String) -> String) {
        val e = field.text ?: return
        val r = lineRange(e, n) ?: return
        val old = e.substring(r.first, r.last + 1)
        val new = change(old)
        if (new == old) return
        val sel = field.selectionStart
        e.replace(r.first, r.last + 1, new)
        if (sel >= 0) {
            val moved = if (sel > r.last + 1) sel + new.length - old.length else minOf(sel, r.first + new.length)
            field.setSelection(moved.coerceIn(0, e.length))
        }
    }

    /** The line of [field]'s text at y px (in the field's own coordinates, scroll included). */
    fun lineAt(field: TextView, y: Float): Int? {
        val layout = field.layout ?: return null
        return layout.getLineForVertical((y - field.totalPaddingTop + field.scrollY).toInt())
    }

    /** A control's values from the settings it binds, or nothing it can show. */
    fun confSpec(key: String): ValueSpec = HoneConf.setting(key)?.spec ?: ValueSpec.Text
}
