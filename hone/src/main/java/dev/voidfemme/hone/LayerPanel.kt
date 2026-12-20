package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import dev.voidfemme.hone.core.DocLayer
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Layers

/**
 * The layers of a document as one self-contained column of square keys. It knows nothing
 * of the document or the activity: give it the list ([show]) and it calls back. The tray
 * layout can lift it out and put it anywhere.
 *
 * Top of the column is top of the stack. The active layer's name key is a red field; the
 * square after each name shows (filled: shown) and locks (filled: locked). Below the list:
 * new, rename, up, down, merge down, remove, all acting on the active layer.
 *
 * Flat: no rounding, no shadow, no gradient, whatever the theme's radius says.
 */
class LayerPanel(context: Context, private val actions: Actions) : LinearLayout(context) {
    interface Actions {
        fun select(id: Int)
        fun add()
        fun rename(id: Int)
        fun shift(id: Int, by: Int)
        fun setVisible(id: Int, visible: Boolean)
        fun setLocked(id: Int, locked: Boolean)
        fun mergeDown(id: Int)
        fun remove(id: Int)
    }

    private var layers: List<DocLayer> = emptyList()
    private var active = Layers.DRAWINGS
    private var counts: Map<Int, Int> = emptyMap()

    init { orientation = VERTICAL }

    /** Redraws for [layers] (bottom first, as the document keeps them). [counts] is how many things each holds. */
    fun show(layers: List<DocLayer>, active: Int, counts: Map<Int, Int> = emptyMap()) {
        this.layers = layers
        this.active = active
        this.counts = counts
        rebuild()
    }

    private fun dp(v: Float) = Ui.dpi(context, v)

    private fun rebuild() {
        removeAllViews()
        val t = Ui.theme
        val rule = Ui.rule(context)
        // top of the stack first
        for ((i, layer) in layers.withIndex().reversed()) {
            val on = layer.id == active
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LayoutParams(-1, -2).apply { topMargin = if (i == layers.lastIndex) 0 else rule }
            }
            val name = key(layer.name, on) { actions.select(layer.id) }.apply {
                layoutParams = LayoutParams(0, dp(52f), 1f)
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(dp(14f), 0, dp(10f), 0)
                if (!layer.visible) alpha = 0.55f
                contentDescription = "Layer ${layer.name}" + if (on) ", active" else ""
            }
            row.addView(name)
            counts[layer.id]?.let { n ->
                row.addView(TextView(context).apply {
                    text = n.toString()
                    textSize = 12f
                    typeface = android.graphics.Typeface.MONOSPACE
                    setTextColor(if (on) t.onSignal else t.muted)
                    gravity = Gravity.CENTER
                    setBackgroundColor(if (on) t.signal else 0)
                    layoutParams = LayoutParams(dp(36f), dp(52f))
                })
            }
            row.addView(mark(Mark.SHOWN, layer.visible, on, if (layer.visible) "Hide ${layer.name}" else "Show ${layer.name}") {
                actions.setVisible(layer.id, !layer.visible)
            })
            row.addView(mark(Mark.LOCKED, layer.locked, on, if (layer.locked) "Unlock ${layer.name}" else "Lock ${layer.name}") {
                actions.setLocked(layer.id, !layer.locked)
            })
            addView(row)
        }
        addView(View(context).apply { setBackgroundColor(t.text); layoutParams = LayoutParams(-1, Ui.heavy(context)).apply { topMargin = dp(8f); bottomMargin = dp(6f) } })
        val idx = layers.indexOfFirst { it.id == active }
        val cur = layers.getOrNull(idx)
        val keys = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun cmd(label: String, desc: String, enabled: Boolean = true, go: () -> Unit) = keys.addView(key(label, false) { go() }.apply {
            layoutParams = LayoutParams(0, dp(52f), 1f).apply { setMargins(rule, 0, rule, 0) }
            gravity = Gravity.CENTER
            contentDescription = desc
            isEnabled = enabled
            if (!enabled) alpha = 0.35f
        })
        cmd("new", "New layer above the active one") { actions.add() }
        cmd("rename", "Rename the active layer", cur != null) { cur?.let { actions.rename(it.id) } }
        cmd("▲", "Move the active layer up", idx in 0 until layers.lastIndex) { cur?.let { actions.shift(it.id, 1) } }
        cmd("▼", "Move the active layer down", idx > 0) { cur?.let { actions.shift(it.id, -1) } }
        cmd("merge", "Merge the active layer down into the one below", cur != null && cur.id != Layers.TEXT && idx > 0) { cur?.let { actions.mergeDown(it.id) } }
        cmd("remove", "Remove the active layer and what's in it (Undo brings it back)", cur != null && cur.id != Layers.TEXT) { cur?.let { actions.remove(it.id) } }
        addView(keys)
    }

    /** A square-cornered key: bare at rest, inverted pressed, a red field when [active]. */
    private fun key(label: String, active: Boolean, go: () -> Unit) = TextView(context).apply {
        val t = Ui.theme
        text = label
        textSize = 15f
        typeface = Ui.sansMedium
        isAllCaps = false
        minWidth = dp(48f)
        setPadding(dp(8f), 0, dp(8f), 0)
        background = face(active)
        setTextColor(android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf()),
            intArrayOf(HexColor.withAlpha(t.page, 0xff), if (active) t.onSignal else t.text),
        ))
        if (t.lowercase) text = label.lowercase()
        setOnClickListener { Perf.input("tap", "button" to "layers.$label"); go() }
    }

    private fun face(active: Boolean) = StateListDrawable().apply {
        val t = Ui.theme
        addState(intArrayOf(android.R.attr.state_pressed), GradientDrawable().apply { setColor(HexColor.withAlpha(t.text, 0xff)) })
        addState(intArrayOf(), GradientDrawable().apply { setColor(if (active) t.signal else 0) })
    }

    private enum class Mark { SHOWN, LOCKED }

    /**
     * A drawn key, not a glyph: a circle for shown (filled when shown, outline when hidden),
     * a square for locked (filled when locked, outline when open). The emblem's two shapes.
     */
    private fun mark(kind: Mark, on: Boolean, rowActive: Boolean, desc: String, go: () -> Unit): View {
        val t = Ui.theme
        val rule = Ui.rule(context).toFloat()
        val ink = if (rowActive) t.onSignal else t.text
        val v = object : View(context) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: Canvas) {
                val s = minOf(width, height) * 0.30f
                val cx = width / 2f; val cy = height / 2f
                p.color = ink
                p.style = if (on) Paint.Style.FILL else Paint.Style.STROKE
                p.strokeWidth = rule * 1.5f
                if (kind == Mark.SHOWN) c.drawCircle(cx, cy, s, p) else c.drawRect(cx - s, cy - s, cx + s, cy + s, p)
            }
        }
        return v.apply {
            layoutParams = LayoutParams(dp(52f), dp(52f))
            background = face(false)
            contentDescription = desc
            setOnClickListener { Perf.input("tap", "button" to "layers.${kind.name.lowercase()}"); go() }
            // the row's red shows behind the mark too
            if (rowActive) setBackgroundColor(t.signal)
        }
    }
}
