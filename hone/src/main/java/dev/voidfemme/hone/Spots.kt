package dev.voidfemme.hone

import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.util.TypedValue
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import dev.voidfemme.hone.core.apparatus.Vec2

/** The page's writing, for the cursor that lies over [HonePage.surface]. It isn't there while a text field is being typed in. */
class PageSpot(private val page: HonePage, private val moved: () -> Unit, private val opened: () -> Unit) : LooseCursor.Spot {
    override val holder get() = page
    private fun elsewhere(v: View) = v.rootView.findFocus() is EditText
    override fun line(over: View) = if (elsewhere(over)) null else page.looseLine()
    override fun ends(over: View) = page.looseEnds()
    override fun corner(over: View) = page.inkCorner()
    override fun put(over: View, x: Float, y: Float, done: Boolean) = page.moveCaret(x, y, done).also { if (it) moved() }
    override fun pull(over: View, start: Boolean, x: Float, y: Float, done: Boolean) = page.pullSelection(start, PointF(x, y), done)
    override fun stretch(ratio: Float, done: Boolean) = page.stretchCursor(ratio, done)
    override fun open(over: View) = opened()
}

/** Whichever text field is being typed in, for the cursor that lies over the whole window. The field's own caret and handles are put out of sight. */
class FieldSpot(private val sized: (EditText, Float) -> Unit = { _, _ -> }) : LooseCursor.Spot {
    private var field: EditText? = null
    override val holder get() = field
    override val opensBeside get() = false
    override val yields get() = android.view.ViewConfiguration.getDoubleTapTimeout().toLong()

    private fun look(over: View): EditText? {
        val f = (over.rootView.findFocus() as? EditText)?.takeIf { it.isShown }
        if (f !== field) { field = f; from = 0f; if (f != null) hide(f) }
        return f
    }
    private fun hide(f: EditText) {
        f.isCursorVisible = false
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            fun none() = android.graphics.drawable.GradientDrawable().apply { setColor(0); setSize(1, 1) }
            f.setTextSelectHandleLeft(none()); f.setTextSelectHandleRight(none())
        }
    }

    /** [f]'s corner in [over]'s px. */
    private fun at(f: View, over: View): PointF {
        val a = IntArray(2); over.getLocationInWindow(a); val b = IntArray(2); f.getLocationInWindow(b)
        return PointF((b[0] - a[0]).toFloat(), (b[1] - a[1]).toFloat())
    }

    /** The line of text at [offset], where it is cut there; null while it is scrolled out of sight. */
    private fun cut(f: EditText, over: View, offset: Int): RectF? {
        val lay = f.layout ?: return null
        val n = lay.getLineForOffset(offset)
        val x = lay.getPrimaryHorizontal(offset) + f.totalPaddingLeft - f.scrollX
        val down = f.totalPaddingTop - f.scrollY
        val top = (lay.getLineTop(n) + down).toFloat(); val bottom = (lay.getLineBottom(n) + down).toFloat()
        val seen = Rect(); val slack = 2f * f.resources.displayMetrics.density
        if (!f.getLocalVisibleRect(seen) || x < seen.left - slack || x > seen.right + slack || bottom <= seen.top || top >= seen.bottom) return null
        val o = at(f, over)
        return RectF(o.x + x, o.y + top, o.x + x, o.y + bottom)
    }

    override fun line(over: View): HonePage.CaretLine? {
        val f = look(over) ?: return null
        return cut(f, over, f.selectionEnd.takeIf { it >= 0 } ?: return null)?.let { HonePage.CaretLine(it, 0f, true) }
    }
    override fun ends(over: View): HonePage.LooseEnds? {
        val f = look(over)?.takeIf { it.hasSelection() } ?: return null
        return HonePage.LooseEnds(cut(f, over, minOf(f.selectionStart, f.selectionEnd)), cut(f, over, maxOf(f.selectionStart, f.selectionEnd)), true)
    }
    override fun corner(over: View): Vec2 {
        val f = look(over) ?: return Vec2.Zero
        return at(f, over).let { Vec2(it.x - f.scrollX, it.y - f.scrollY) }
    }

    private fun offset(f: EditText, over: View, x: Float, y: Float) = at(f, over).let { f.getOffsetForPosition(x - it.x, y - it.y) }
    override fun put(over: View, x: Float, y: Float, done: Boolean): Boolean {
        val f = field ?: return false
        val was = f.selectionEnd; val i = offset(f, over, x, y); if (i >= 0) f.setSelection(i)
        return f.selectionEnd != was
    }
    override fun pull(over: View, start: Boolean, x: Float, y: Float, done: Boolean) {
        val f = field ?: return
        val a = minOf(f.selectionStart, f.selectionEnd); val b = maxOf(f.selectionStart, f.selectionEnd); val i = offset(f, over, x, y)
        // an end stops one letter short of the other, so there is always something selected
        if (i >= 0 && a != b) if (start) f.setSelection(minOf(i, b - 1), b) else f.setSelection(a, maxOf(i, a + 1))
    }

    private var from = 0f
    /** Its foot sizes the field's text, as it sizes the letters on the page. */
    override fun stretch(ratio: Float, done: Boolean) {
        val f = field ?: return
        if (from <= 0f) from = f.textSize
        f.setTextSize(TypedValue.COMPLEX_UNIT_PX, (from * ratio).coerceIn(Ui.sp(f.context, 9f), Ui.sp(f.context, 40f)))
        if (done) { from = 0f; sized(f, f.textSize) }
    }

    /** Android's own small bar for a caret: paste and select all, beside the line. */
    override fun open(over: View) {
        val f = field ?: return
        f.startActionMode(object : ActionMode.Callback2() {
            override fun onCreateActionMode(m: ActionMode, menu: Menu): Boolean {
                val clip = f.context.getSystemService(android.content.ClipboardManager::class.java)
                if (clip.hasPrimaryClip()) menu.add(0, android.R.id.paste, 0, android.R.string.paste)
                if (f.length() > 0) menu.add(0, android.R.id.selectAll, 1, android.R.string.selectAll)
                return menu.size() > 0
            }
            override fun onPrepareActionMode(m: ActionMode, menu: Menu) = false
            override fun onActionItemClicked(m: ActionMode, item: MenuItem): Boolean { m.finish(); return f.onTextContextMenuItem(item.itemId) }
            override fun onDestroyActionMode(m: ActionMode) {}
            override fun onGetContentRect(m: ActionMode, v: View, out: Rect) {
                val r = cut(f, f, maxOf(0, f.selectionEnd)); if (r == null) super.onGetContentRect(m, v, out) else r.round(out)
            }
        }, ActionMode.TYPE_FLOATING)
    }
}
