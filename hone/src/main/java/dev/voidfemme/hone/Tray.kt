package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import dev.voidfemme.hone.core.HexColor
import java.util.EnumMap

/**
 * The tray: the one piece of chrome while you write. The apparatus lies folded in its
 * slot at the left; beside it, behind a heavy bar, square keys in named groups.
 *
 * The parts don't know where they sit: a [TrayView] is given its rows of [TrayGroup]s,
 * so the upright tablet lays them two groups to a row, two rows deep, and a phone or a
 * PC can stack or line up the same groups differently. A later group (placed controls:
 * sliders and switches) is one more [TrayGroup] in a row; the tray leaves room for it
 * at the right.
 *
 * Keys follow two rules:
 *  - a *mode* key (ink, draw) switches the pen on the first tap and is red while it's
 *    the pen's mode; tapped again it opens its strip.
 *  - any other key opens its strip (or, like undo, just acts). Red while its strip is open.
 *
 * Red means active, nothing else. Everything is flat: no shadows, gradients or rounding.
 */
class TrayKey(
    val id: String,
    /** Its word, written in the key (lowercase like all chrome). */
    val word: String,
    /** An [Icons] name, drawn above the word. */
    val icon: String?,
    /** What it does, for long-press and accessibility. */
    val name: String,
    val onTap: () -> Unit,
)

class TrayGroup(val name: String, val keys: List<TrayKey>)

/** A key: a ruled square with its icon and word. Active, it's a red field (see [Ui.style]). */
class KeyView(context: Context, val key: TrayKey, size: Int) : TextView(context) {
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val icon = key.icon?.let { Icons.all[it] }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.SQUARE; strokeJoin = Paint.Join.MITER }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paths = icon?.paths?.map { Icons.parse(it) }.orEmpty()
    private val fills = icon?.fills?.map { Icons.parse(it) }.orEmpty()
    private val arc = RectF()

    init {
        tag = Ui.Role(Ui.Kind.BUTTON).apply { weight = 500 }
        text = key.word
        textSize = 10f
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        includeFontPadding = false
        setPadding(0, 0, 0, Ui.dpi(context, 4f))
        contentDescription = key.name
        tooltipText = key.name
        layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = Ui.dpi(context, 6f) }
        setOnClickListener { Perf.input("tap", "button" to "tray:" + key.id); key.onTap() }
        Ui.style(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val c = currentTextColor
        val rule = Ui.rule(context).toFloat()
        frame.color = c; frame.strokeWidth = rule
        canvas.drawRect(rule / 2, rule / 2, width - rule / 2, height - rule / 2, frame)
        val ic = icon ?: return
        // the icon in the upper part, above the word
        val size = minOf(width * 0.46f, (height - textSize * 1.6f) * 0.72f)
        if (size <= 0) return
        val k = size / 24f
        val save = canvas.save()
        canvas.translate((width - size) / 2f, (height - textSize * 1.4f - size) / 2f)
        canvas.scale(k, k)
        stroke.color = c; stroke.strokeWidth = 2f
        fill.color = c
        for (p in paths) canvas.drawPath(p, stroke)
        for ((x, y, r) in ic.rings) canvas.drawCircle(x, y, r, stroke)
        for (a in ic.arcs) { arc.set(a[0] - a[2], a[1] - a[2], a[0] + a[2], a[1] + a[2]); canvas.drawArc(arc, a[3], a[4], false, stroke) }
        for (p in fills) canvas.drawPath(p, fill)
        for ((x, y, r) in ic.dots) canvas.drawCircle(x, y, r, fill)
        canvas.restoreToCount(save)
    }
}

/**
 * The tray: the apparatus's slot, a heavy bar, then the groups in [rows]. [slotPx] is
 * the storage square the apparatus folds into (its own size rule); the keys are sized so
 * the rows fill the same height.
 */
class TrayView(context: Context, slotPx: Int, rows: List<List<TrayGroup>>) : LinearLayout(context) {

    /** The storage square: the apparatus draws itself over it. */
    val slot: View = View(context)
    /** The chained pivots' well: pull a piece (a dot and a triangle) out onto the page; carry it back to put it away. */
    val pivotWell: View = View(context).apply { contentDescription = "Pivots: pull one out onto the page, carry it back here to put it away" }
    private val keys = LinkedHashMap<String, KeyView>()
    /** Background work (reading, cleanup): a small spinner at the tray's far end, where it moves nothing. */
    val working: ProgressBar = ProgressBar(context, null, android.R.attr.progressBarStyleSmall).apply { visibility = View.INVISIBLE }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        tag = Ui.Role(Ui.Kind.BAR)
        val pad = Ui.dpi(context, 10f)
        setPadding(pad, pad, pad, pad)
        val labelH = Ui.dpi(context, 14f)
        val gap = Ui.dpi(context, 6f)
        // two rows of (group name + key) fill the slot's height; a key is never smaller than 48 dp
        val n = rows.size.coerceAtLeast(1)
        val keySize = maxOf(Ui.dpi(context, 48f), (slotPx - n * labelH - (n - 1) * gap) / n)
        val height = maxOf(slotPx, n * (labelH + keySize) + (n - 1) * gap)
        addView(FrameLayout(context).apply {
            addView(slot, FrameLayout.LayoutParams(slotPx, slotPx, Gravity.CENTER))
            contentDescription = "Apparatus: pull the red pivot out onto the page, tap it for the cursor"
        }, LayoutParams(slotPx, height))
        // the chained pivots' well, beside the slot: one more piece always waits in it (PivotLayer draws it)
        addView(pivotWell, LayoutParams((slotPx * 0.42f).toInt(), height).apply { setMargins(pad / 2, 0, 0, 0) })
        // the emblem's bar: the slot is ruled off from the keys
        addView(View(context).apply { tag = Ui.Role(Ui.Kind.DIVIDER); Ui.style(this) },
            LayoutParams(Ui.heavy(context), height).apply { setMargins(pad, 0, pad + Ui.dpi(context, 4f), 0) })
        val grid = LinearLayout(context).apply { orientation = VERTICAL }
        rows.forEachIndexed { r, groups ->
            val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.TOP }
            groups.forEachIndexed { g, group ->
                if (g > 0) row.addView(View(context).apply { tag = Ui.Role(Ui.Kind.DIVIDER); Ui.style(this) },
                    LayoutParams(Ui.rule(context), keySize).apply { setMargins(Ui.dpi(context, 8f), labelH, Ui.dpi(context, 14f), 0) })
                val col = LinearLayout(context).apply { orientation = VERTICAL }
                col.addView(Ui.muted(context, group.name, 10f).apply {
                    tag = Ui.Role(Ui.Kind.TITLE).apply { weight = 500 }
                    Ui.style(this)
                    includeFontPadding = false
                    gravity = Gravity.BOTTOM
                    setPadding(0, 0, 0, Ui.dpi(context, 3f))
                }, LayoutParams(-2, labelH))
                val keyRow = LinearLayout(context).apply { orientation = HORIZONTAL }
                for (k in group.keys) keyRow.addView(KeyView(context, k, keySize).also { keys[k.id] = it })
                // wrap, not the vertical default (match), or the row would shrink to the group's name
                col.addView(keyRow, LayoutParams(-2, -2))
                row.addView(col)
            }
            grid.addView(row, LayoutParams(-2, -2).apply { if (r > 0) topMargin = gap })
        }
        addView(grid, LayoutParams(-2, -2))
        // room for a later group (placed controls), then the background-work mark at the end
        addView(View(context), LayoutParams(0, 1, 1f))
        addView(working, LayoutParams(Ui.dpi(context, 18f), Ui.dpi(context, 18f)).apply { gravity = Gravity.BOTTOM })
        Ui.style(this)
    }

    fun key(id: String): KeyView? = keys[id]

    fun setActive(id: String, on: Boolean) { keys[id]?.let { Ui.setActive(it, on) } }

    /** Every key's view, so busy work can dim them. */
    val keyViews: Collection<KeyView> get() = keys.values
}

/**
 * The strip: a flat band just above the tray, on the bottom edge of the page, holding
 * whatever is in hand right now. Several things can want it; the most pressing shows:
 *
 *  KEY       the strip of the key you just pressed (close it and what was under it is back)
 *  TASK      something you're in the middle of (finding, typing, a table, rewriting, a settings file)
 *  SELECTION what you can do with the selected words or drawing
 *  CURSOR    the cursor's keys (word by word, indent, delete, return, size)
 *
 * When nothing wants it, it's gone, and the page runs down to the tray. A status line
 * (a note on what just happened) sits on top of it for a few seconds, then goes.
 */
class StripHost(context: Context) : LinearLayout(context) {

    enum class Slot { CURSOR, SELECTION, TASK, KEY }

    private val slots = EnumMap<Slot, View>(Slot::class.java)
    private val holder = FrameLayout(context)
    private val statusLine = Ui.muted(context, "", 12f).apply {
        setPadding(Ui.dpi(context, 14f), Ui.dpi(context, 6f), Ui.dpi(context, 14f), Ui.dpi(context, 2f))
        visibility = View.GONE
    }
    private val handler = Handler(Looper.getMainLooper())
    private val clearStatus = Runnable { statusLine.text = ""; refresh() }
    /** Which slot is on show (null: none). */
    var showing: Slot? = null
        private set
    /** Told when what's on show changes (the host re-marks its keys). */
    var onChange: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        addView(statusLine, LayoutParams(-1, -2))
        addView(holder, LayoutParams(-1, -2))
        isClickable = true
        visibility = View.GONE
        setWillNotDraw(false)
    }

    private val bar = Paint()

    /** Flat: the panel colour, a heavy rule along the top, and a red bar at the left while a key's or a task's strip is up. */
    override fun onDraw(canvas: Canvas) {
        val t = Ui.theme
        canvas.drawColor(HexColor.withAlpha(t.surface, 0xff))
        bar.color = HexColor.withAlpha(t.text, 0xff)
        canvas.drawRect(0f, 0f, width.toFloat(), Ui.heavy(context).toFloat(), bar)
        if (showing == Slot.KEY || showing == Slot.TASK) {
            bar.color = t.signal
            canvas.drawRect(0f, Ui.heavy(context).toFloat(), Ui.dp(context, 4f), height.toFloat(), bar)
        }
    }

    /** Puts [view] in [slot] (null empties it). */
    fun put(slot: Slot, view: View?) {
        val old = slots[slot]
        if (old === view) { refresh(); return }
        if (view == null) slots.remove(slot) else slots[slot] = view
        refresh()
    }

    fun get(slot: Slot): View? = slots[slot]

    fun has(slot: Slot) = slots[slot] != null

    /** A short note, gone after [ms] (an empty note clears it now). */
    fun status(text: String, ms: Long = 6000) {
        handler.removeCallbacks(clearStatus)
        // the same words again (the cursor carried along a line says so on every move) keep their timer fresh but aren't laid out again
        if (statusLine.text.toString() != text) statusLine.text = text
        if (text.isNotEmpty()) handler.postDelayed(clearStatus, ms)
        refresh()
    }

    private fun refresh() {
        val top = Slot.entries.lastOrNull { slots[it] != null }
        val view = top?.let { slots[it] }
        if (holder.getChildAt(0) !== view) {
            holder.removeAllViews()
            if (view != null) {
                (view.parent as? android.view.ViewGroup)?.removeView(view)
                holder.addView(view, FrameLayout.LayoutParams(-1, -2))
            }
        }
        statusLine.visibility = if (statusLine.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        holder.visibility = if (view == null) View.GONE else View.VISIBLE
        visibility = if (view == null && statusLine.visibility == View.GONE) View.GONE else View.VISIBLE
        val changed = showing != top
        showing = top
        invalidate()
        if (changed) onChange?.invoke()
    }

    companion object {
        /**
         * One line of a strip: its [word] first (what this strip is), then the [views], scrolling
         * sideways if they don't fit. [rows] more lines can follow under it.
         */
        fun lines(c: Context, word: String?, vararg rows: List<View>): View {
            val col = LinearLayout(c).apply {
                orientation = VERTICAL
                setPadding(Ui.dpi(c, 14f), Ui.dpi(c, 4f), Ui.dpi(c, 8f), Ui.dpi(c, 4f))
            }
            rows.forEachIndexed { i, views ->
                val row = Ui.row(c)
                if (i == 0 && word != null) {
                    row.addView(Ui.label(c, word, 15f).apply {
                        tag = Ui.Role(Ui.Kind.TITLE).apply { weight = 700 }
                        Ui.style(this)
                        minWidth = Ui.dpi(c, 52f)
                        setPadding(0, 0, Ui.dpi(c, 4f), 0)
                    })
                    row.addView(Ui.dot(c).apply { (layoutParams as LinearLayout.LayoutParams).setMargins(Ui.dpi(c, 4f), 0, Ui.dpi(c, 8f), 0) })
                } else if (word != null) {
                    row.addView(View(c), LinearLayout.LayoutParams(Ui.dpi(c, 52f) + Ui.heavy(c) + Ui.dpi(c, 16f), 1))
                }
                for (v in views) { (v.parent as? android.view.ViewGroup)?.removeView(v); row.addView(v) }
                col.addView(HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(row) })
            }
            return col
        }
    }
}
