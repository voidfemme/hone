package dev.voidfemme.hone

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.text.method.TransformationMethod
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import dev.voidfemme.hone.core.HexColor
import java.util.Locale

/**
 * Builds the screens in code and styles them from the current [theme].
 *
 * Every view made here carries a [Role], so [restyle] can recolour a whole screen
 * live when the theme changes, without rebuilding it.
 *
 * The forms each have one job (see the design doc): a square is a key you press, a
 * filled circle is a handle you drag, a triangle points somewhere, a bar separates
 * and groups, and red marks what is active. Nothing has a shadow, gradient or ripple.
 */
object Ui {
    fun dp(c: Context, v: Float) = v * c.resources.displayMetrics.density
    fun dpi(c: Context, v: Float) = dp(c, v).toInt()
    /** Text sizes: follows the system's text size setting, on the same curve text views use (big sizes grow less). */
    fun sp(c: Context, v: Float) = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, v, c.resources.displayMetrics)

    /** The theme every helper styles with. Set it before building a screen. */
    var theme: Theme = Theme.DEFAULT

    val ACTIVE: Int get() = theme.accent
    val BAR: Int get() = theme.chrome

    // ---------------------------------------------------------------- type

    private val sysSans: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private val sysMedium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val sysCondensed: Typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    private val sysLetter: Typeface = Typeface.create("serif", Typeface.NORMAL)
    private val sysDisplay: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    private var assets: android.content.res.AssetManager? = null
    private val jost = HashMap<Int, Typeface>()

    /** Lets the helpers load the bundled typeface. Every builder calls it; activities call it first thing. */
    fun prepare(c: Context) { if (assets == null) assets = c.applicationContext.assets }

    /** Jost (a Futura revival, SIL OFL, in assets/fonts) at weight [w], or null if it can't load. */
    private fun jost(w: Int): Typeface? {
        if (theme.font != "jost") return null
        jost[w]?.let { return it }
        val a = assets ?: return null
        val f = runCatching { Typeface.Builder(a, "fonts/Jost.ttf").setFontVariationSettings("'wght' $w").setWeight(w).build() }.getOrNull() ?: return null
        jost[w] = f
        return f
    }

    /** Running text: help lines, values, list entries. */
    val sans: Typeface get() = jost(400) ?: sysSans
    /** Keys and menu items. */
    val sansMedium: Typeface get() = jost(500) ?: sysMedium
    /**
     * The display voice: titles, the page number, prompts. (Named serif because it
     * used to be a serif italic; condensed in the system font, Jost medium otherwise.)
     */
    val serif: Typeface get() = jost(500) ?: sysCondensed
    /** The documents' own voice: their titles on cards and in renaming. */
    val letter: Typeface get() = jost(400) ?: sysLetter
    /** Bold: the app's name, section and sheet titles. */
    val display: Typeface get() = jost(700) ?: sysDisplay

    /** The typefaces these helpers hand out, so restyling swaps only ours and leaves any a caller chose. */
    private fun ours(f: Typeface?) = f == null || f === sysSans || f === sysMedium || f === sysCondensed || f === sysLetter ||
        f === sysDisplay || jost.values.any { it === f } || f === Typeface.DEFAULT

    /** Kleinschreibung: keys, menus, tabs and titles in lowercase, whatever text they're given later. */
    private object Lower : TransformationMethod {
        override fun getTransformation(source: CharSequence?, view: View?): CharSequence? = source?.toString()?.lowercase(Locale.getDefault())
        override fun onFocusChanged(view: View?, sourceText: CharSequence?, focused: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {}
    }

    /** The weight of a structural line, px (theme.conf's rule, in dp). */
    fun rule(c: Context): Int = maxOf(1, dpi(c, theme.rule.toFloat()))
    /** A heavy line: twice the rule. */
    fun heavy(c: Context): Int = 2 * rule(c)

    /** What a view is, so [restyle] knows how to colour it. */
    class Role(val kind: Kind) {
        var active = false
        /** Shows your own words (a title, a heading): never lowercased. */
        var keepCase = false
        /** The weight its typeface is restyled to (null: leave the typeface alone). */
        var weight: Int? = null
    }

    enum class Kind { BUTTON, LABEL, MUTED, MONO, HEADER, SLIDER, CHECK, FIELD, BAR, PANEL, DIVIDER, SWATCH, SEGMENT, DOT, MARK, TITLE }

    private fun View.role(k: Kind): Role = Role(k).also { tag = it }

    // ---------------------------------------------------------------- building

    /** A key: flat, square, its label in lowercase. Pressed it inverts; active it's a red field. */
    fun button(c: Context, label: String, onClick: (TextView) -> Unit) = TextView(c).apply {
        prepare(c)
        role(Kind.BUTTON).weight = 500
        text = label
        textSize = 15f
        typeface = sansMedium
        gravity = Gravity.CENTER
        minHeight = dpi(c, 48f)
        minWidth = dpi(c, 48f)
        setPadding(dpi(c, 14f), dpi(c, 8f), dpi(c, 14f), dpi(c, 8f))
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(dpi(c, 2f), dpi(c, 4f), dpi(c, 2f), dpi(c, 4f)) }
        setOnClickListener { Perf.input("tap", "button" to label); onClick(this) }
        style(this)
    }

    fun label(c: Context, s: String, size: Float = 13f, bold: Boolean = false) = TextView(c).apply {
        prepare(c)
        role(Kind.LABEL)
        text = s
        textSize = size
        typeface = if (bold) sansMedium else sans
        setPadding(dpi(c, 4f), dpi(c, 4f), dpi(c, 4f), dpi(c, 2f))
        setLineSpacing(0f, 1.15f)
        style(this)
    }

    fun muted(c: Context, s: String, size: Float = 12f) = label(c, s, size).apply { role(Kind.MUTED); style(this) }

    fun mono(c: Context, s: String, size: Float = 12f) = label(c, s, size).apply {
        role(Kind.MONO); typeface = Typeface.MONOSPACE; style(this)
    }

    /** A section title: a heavy bar across the top, then the title in bold lowercase. */
    fun header(c: Context, s: String) = TextView(c).apply {
        prepare(c)
        role(Kind.HEADER).weight = 700
        text = s
        contentDescription = s
        textSize = 20f
        typeface = Ui.display
        setPadding(0, dpi(c, 10f), dpi(c, 4f), dpi(c, 6f))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(c, 24f) }
        style(this)
    }

    /** A panel's or sheet's title: large, bold, lowercase, flush left. */
    fun title(c: Context, s: String, size: Float = 28f) = TextView(c).apply {
        prepare(c)
        role(Kind.TITLE).weight = 700
        text = s
        textSize = size
        typeface = Ui.display
        setPadding(0, 0, 0, dpi(c, 4f))
        style(this)
    }

    /** Related keys side by side (Pen / Doodle / Select). Groups are told apart by the [dot] bars between them, not by frames. */
    fun segment(c: Context, vararg views: View) = LinearLayout(c).apply {
        role(Kind.SEGMENT)
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val p = dpi(c, 3f)
        setPadding(p, 0, p, 0)
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(dpi(c, 4f), dpi(c, 4f), dpi(c, 4f), dpi(c, 4f)) }
        views.forEach { addView(it) }
        style(this)
    }

    /** A heavy vertical bar between groups of keys: the emblem's bar, which separates. */
    fun dot(c: Context) = View(c).apply {
        role(Kind.DOT)
        layoutParams = LinearLayout.LayoutParams(heavy(c), dpi(c, 32f)).apply { setMargins(dpi(c, 10f), 0, dpi(c, 10f), 0) }
        style(this)
    }

    /** A space that takes up whatever is left in a row, to push the rest to the far end. */
    fun fill(c: Context) = View(c).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }

    fun spacer(c: Context, w: Float = 12f) = View(c).apply { layoutParams = LinearLayout.LayoutParams(dpi(c, w), 1) }

    /** A vertical line between groups of buttons. */
    fun divider(c: Context) = View(c).apply {
        role(Kind.DIVIDER)
        layoutParams = LinearLayout.LayoutParams(heavy(c), dpi(c, 32f)).apply { setMargins(dpi(c, 10f), 0, dpi(c, 10f), 0) }
        style(this)
    }

    /** A horizontal rule across a column or between the bars and the page; [heavy] for twice the weight. */
    fun rule(c: Context, heavy: Boolean = false) = View(c).apply {
        role(Kind.DIVIDER)
        layoutParams = LinearLayout.LayoutParams(-1, if (heavy) heavy(c) else rule(c))
        style(this)
    }

    fun row(c: Context, vararg views: View) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        views.forEach { addView(it) }
    }

    /** A toolbar strip. */
    fun bar(c: Context) = LinearLayout(c).apply {
        role(Kind.BAR)
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpi(c, 8f), dpi(c, 2f), dpi(c, 8f), dpi(c, 2f))
        style(this)
    }

    /**
     * A labelled slider from [min] to [max], with its exact value shown in monospace.
     * [onChange] fires while dragging. Returns the row and a setter for moving it from code.
     */
    fun slider(
        c: Context, name: String, min: Double, max: Double, value: Double,
        format: (Double) -> String = { String.format(Locale.ROOT, "%.0f%%", it * 100) },
        onChange: (Double) -> Unit,
    ): Pair<LinearLayout, (Double) -> Unit> {
        val title = label(c, name)
        val shown = mono(c, "").apply { gravity = Gravity.END }
        fun show(v: Double) { shown.text = format(v) }
        val bar = SeekBar(c).apply {
            role(Kind.SLIDER)
            this.max = 1000
            progress = (((value - min) / (max - min)) * 1000).toInt().coerceIn(0, 1000)
            style(this)
        }
        show(value)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                val v = min + (max - min) * p / 1000.0
                show(v)
                if (fromUser) { Perf.input("slider", "setting" to name, mergeMs = 800); onChange(v) }
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) { Perf.event("slider.end", "setting" to name, "value" to min + (max - min) * sb.progress / 1000.0) }
        })
        val top = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            addView(shown, LinearLayout.LayoutParams(-2, -2))
        }
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpi(c, 4f), 0, 0)
            addView(top)
            addView(bar)
        }
        return box to { v: Double -> bar.progress = (((v - min) / (max - min)) * 1000).toInt().coerceIn(0, 1000); show(v) }
    }

    fun check(c: Context, name: String, value: Boolean, onChange: (Boolean) -> Unit) = CheckBox(c).apply {
        prepare(c)
        role(Kind.CHECK).weight = 400
        text = name
        textSize = 14f
        minHeight = dpi(c, 44f)
        compoundDrawablePadding = dpi(c, 12f)
        isChecked = value
        setOnCheckedChangeListener { _, b -> Perf.input("toggle", "setting" to name, "on" to b); onChange(b) }
        style(this)
    }

    /** A single-line text field. */
    fun field(c: Context, value: String, monospace: Boolean = false) = EditText(c).apply {
        prepare(c)
        role(Kind.FIELD).weight = if (monospace) null else 400
        setText(value)
        textSize = 15f
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        typeface = if (monospace) Typeface.MONOSPACE else sans
        setPadding(dpi(c, 2f), dpi(c, 8f), dpi(c, 2f), dpi(c, 8f))
        style(this)
        SystemCursor.dress(this)
    }

    /**
     * A colour as editable hex (#RRGGBBAA or #RRGGBB) beside a swatch that shows its
     * transparency over a checkerboard. [onChange] gets every valid colour you type.
     * Returns the row and a setter that updates it without calling [onChange].
     */
    fun colorRow(c: Context, name: String, value: Int, onChange: (Int) -> Unit): Pair<LinearLayout, (Int) -> Unit> {
        val swatch = Swatch(c).apply { color = value }
        val text = field(c, HexColor.format(value), monospace = true).apply { minEms = 6 }
        var quiet = false
        text.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val v = HexColor.parse(s?.toString().orEmpty())
                text.setTextColor(if (v == null) Color.rgb(200, 70, 60) else theme.text)
                if (v != null) { swatch.color = v; if (!quiet) onChange(v) }
            }
        })
        val r = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(swatch, LinearLayout.LayoutParams(dpi(c, 28f), dpi(c, 28f)).apply { setMargins(dpi(c, 4f), 0, dpi(c, 10f), 0) })
            addView(label(c, name), LinearLayout.LayoutParams(0, -2, 1f))
            addView(text, LinearLayout.LayoutParams(dpi(c, 132f), -2))
        }
        return r to { v: Int -> quiet = true; text.setText(HexColor.format(v)); swatch.color = v; quiet = false }
    }

    /** Dims and disables a control (and everything in it) when it can't do anything right now. */
    fun enable(v: View, on: Boolean) {
        v.alpha = if (on) 1f else 0.38f
        setEnabledDeep(v, on)
    }

    private fun setEnabledDeep(v: View, on: Boolean) {
        v.isEnabled = on
        if (v is ViewGroup) for (i in 0 until v.childCount) setEnabledDeep(v.getChildAt(i), on)
    }

    /** Marks a button as the current choice (tinted) or not. */
    fun setActive(v: View, on: Boolean) {
        (v.tag as? Role)?.active = on
        style(v)
    }

    // ---------------------------------------------------------------- styling

    fun radius(c: Context) = dp(c, theme.radius.toFloat())

    /** A flat fill, square unless the theme rounds corners, optionally framed by a line. */
    fun rounded(c: Context, fill: Int, corner: Float = radius(c), border: Int? = null): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = corner
        if (border != null) setStroke(rule(c), border)
    }

    /**
     * A key's face. At rest it's nothing at all, just the label on the ground. Pressed,
     * it inverts to a solid field of the text colour. Active, it's a red field. So the
     * state shows as a filled square, not only as a colour.
     */
    private fun keyFace(c: Context, active: Boolean): Drawable {
        val t = theme
        val corner = radius(c)
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), rounded(c, HexColor.withAlpha(t.text, 0xff), corner))
            addState(intArrayOf(), if (active) rounded(c, t.signal, corner) else rounded(c, Color.TRANSPARENT, corner))
        }
    }

    /** A key's label: the text colour at rest, the ground when pressed, and on red whichever reads. */
    private fun keyInk(active: Boolean): ColorStateList {
        val t = theme
        return ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(HexColor.withAlpha(t.page, 0xff), HexColor.withAlpha(t.text, 0x60), if (active) t.onSignal else t.text),
        )
    }

    /** A panel face: an opaque flat field, framed by the rule, with a heavy bar across the top. */
    private fun panelFace(c: Context): Drawable {
        val t = theme
        return LayerDrawable(arrayOf(rounded(c, HexColor.withAlpha(t.surface, 0xff), radius(c), t.text), GradientDrawable().apply { setColor(t.text) })).apply {
            setLayerGravity(1, Gravity.TOP or Gravity.FILL_HORIZONTAL)
            setLayerHeight(1, heavy(c) * 2)
        }
    }

    /** A bar of [color] [h] px high along the [edge] of a view (Gravity.TOP or BOTTOM). */
    private fun edgeBar(fill: Int, color: Int, h: Int, edge: Int): Drawable =
        LayerDrawable(arrayOf(GradientDrawable().apply { setColor(fill) }, GradientDrawable().apply { setColor(color) })).apply {
            setLayerGravity(1, edge or Gravity.FILL_HORIZONTAL)
            setLayerHeight(1, h)
        }

    /** A slider: a fine line, the filled part heavier, and a red circle to drag (the apparatus's pivot). */
    private fun styleSlider(sb: SeekBar) {
        val c = sb.context
        val t = theme
        val track = LayerDrawable(arrayOf(
            GradientDrawable().apply { setColor(HexColor.withAlpha(t.text, 0x55)) },
            ClipDrawable(GradientDrawable().apply { setColor(HexColor.withAlpha(t.text, 0xff)) }, Gravity.START, ClipDrawable.HORIZONTAL),
        )).apply {
            setId(0, android.R.id.background); setId(1, android.R.id.progress)
            setLayerGravity(0, Gravity.CENTER_VERTICAL or Gravity.FILL_HORIZONTAL); setLayerHeight(0, rule(c))
            setLayerGravity(1, Gravity.CENTER_VERTICAL or Gravity.FILL_HORIZONTAL); setLayerHeight(1, heavy(c))
        }
        val p = sb.progress
        sb.progressTintList = null
        sb.progressBackgroundTintList = null
        sb.thumbTintList = null
        sb.progressDrawable = track
        sb.thumb = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(t.signal); setSize(dpi(c, 22f), dpi(c, 22f)) }
        sb.splitTrack = false
        sb.minHeight = dpi(c, 36f)
        sb.progress = p
    }

    /** A check box: a square frame; on, a red square fills it. */
    private fun checkFace(c: Context): Drawable {
        val t = theme
        val s = dpi(c, 22f)
        fun frame() = GradientDrawable().apply { setColor(Color.TRANSPARENT); setStroke(rule(c), t.text); setSize(s, s) }
        val on = LayerDrawable(arrayOf(frame(), GradientDrawable().apply { setColor(t.signal) })).apply {
            val i = dpi(c, 5f); setLayerInset(1, i, i, i, i)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), on)
            addState(intArrayOf(), frame())
        }
    }

    /** Colours one view by its role. */
    fun style(v: View) {
        val r = v.tag as? Role ?: return
        val t = theme
        val c = v.context
        prepare(c)
        if (v is TextView && r.weight != null && ours(v.typeface)) v.typeface = when (r.weight) { 700 -> display; 500 -> sansMedium; else -> sans }
        when (r.kind) {
            Kind.BUTTON -> {
                (v as TextView).setTextColor(keyInk(r.active)); v.background = keyFace(c, r.active)
                v.transformationMethod = if (t.lowercase && !r.keepCase && v !is android.widget.EditText) Lower else null
            }
            Kind.LABEL -> (v as TextView).setTextColor(t.text)
            Kind.MUTED, Kind.MONO -> (v as TextView).setTextColor(t.muted)
            Kind.HEADER -> (v as TextView).apply {
                setTextColor(t.text)
                background = edgeBar(Color.TRANSPARENT, t.text, heavy(c), Gravity.TOP)
                transformationMethod = if (t.lowercase && !r.keepCase) Lower else null
            }
            Kind.TITLE -> (v as TextView).apply {
                setTextColor(t.text)
                transformationMethod = if (t.lowercase && !r.keepCase) Lower else null
            }
            Kind.SLIDER -> styleSlider(v as SeekBar)
            Kind.CHECK -> (v as CheckBox).apply { setTextColor(t.text); buttonTintList = null; buttonDrawable = checkFace(c) }
            Kind.FIELD -> (v as EditText).apply {
                setTextColor(t.text)
                setHintTextColor(t.muted)
                background = edgeBar(HexColor.withAlpha(t.text, 0x0a), t.text, rule(c), Gravity.BOTTOM)
                highlightColor = t.selection
            }
            Kind.BAR -> v.setBackgroundColor(t.chrome)
            Kind.PANEL -> { v.background = panelFace(c); v.outlineProvider = null }
            Kind.DIVIDER -> v.setBackgroundColor(HexColor.withAlpha(t.text, 0xff))
            Kind.SWATCH -> v.invalidate()
            Kind.SEGMENT -> v.background = null
            Kind.DOT -> v.setBackgroundColor(HexColor.withAlpha(t.text, 0xff))
            Kind.MARK -> v.invalidate()
        }
    }

    /** Re-colours [root] and everything inside it from the current theme. */
    fun restyle(root: View) {
        style(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) restyle(root.getChildAt(i))
    }

    /** Tags [v] as a floating panel (an opaque, ruled field; no shadow) and styles it. */
    fun panel(v: View): View { v.tag = Role(Kind.PANEL); style(v); return v }

    /** Shows a colour over a checkerboard, so its alpha is visible. */
    class Swatch(context: Context) : View(context) {
        var color: Int = Color.BLACK
            set(v) { field = v; invalidate() }
        private val light = Paint().apply { this.color = Color.rgb(235, 235, 235) }
        private val dark = Paint().apply { this.color = Color.rgb(190, 190, 190) }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        init { tag = Role(Kind.SWATCH) }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val r = if (theme.radius <= 0.0) 0f else minOf(w, h) * 0.3f
            val save = canvas.save()
            val path = android.graphics.Path().apply { addRoundRect(0f, 0f, w, h, r, r, android.graphics.Path.Direction.CW) }
            canvas.clipPath(path)
            val cell = maxOf(4f, w / 4)
            var y = 0f; var row = 0
            while (y < h) {
                var x = 0f; var col = 0
                while (x < w) { canvas.drawRect(x, y, x + cell, y + cell, if ((row + col) % 2 == 0) light else dark); x += cell; col++ }
                y += cell; row++
            }
            fill.color = color
            canvas.drawRect(0f, 0f, w, h, fill)
            canvas.restoreToCount(save)
            edge.color = HexColor.withAlpha(theme.text, 0x40)
            edge.strokeWidth = rule(context).toFloat()
            canvas.drawRoundRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, r, r, edge)
        }
    }
}

/**
 * Hone's mark, the Bauhaus H: two bars, and between them the eye (a circle) over the
 * nib (a triangle). Drawn in the theme's text colour, with the eye in the accent.
 */
class HoneMark(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val nib = android.graphics.Path()

    init { tag = Ui.Role(Ui.Kind.MARK); contentDescription = "Hone" }

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height) / 100f
        if (s <= 0f) return
        val save = canvas.save()
        canvas.translate((width - 100 * s) / 2f, (height - 100 * s) / 2f)
        canvas.scale(s, s)
        paint.color = Ui.theme.text
        canvas.drawRect(18f, 15f, 30f, 85f, paint)
        canvas.drawRect(70f, 15f, 82f, 85f, paint)
        nib.reset(); nib.moveTo(38f, 55f); nib.lineTo(62f, 55f); nib.lineTo(50f, 84f); nib.close()
        canvas.drawPath(nib, paint)
        paint.color = Ui.theme.signal
        canvas.drawCircle(50f, 37f, 12f, paint)
        canvas.restoreToCount(save)
    }
}

/**
 * Wraps the ink canvas and notes whether the S Pen's side button was held when a
 * stroke began, without taking any touches away from the canvas.
 */
class PenFrame(context: Context) : FrameLayout(context) {
    /** True if the side button was down at the start of the latest stroke. */
    var buttonAtDown = false
        private set

    /** Sees every touch on its way to the canvas without taking it (for live analysis). */
    var onMotion: ((MotionEvent) -> Unit)? = null

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            buttonAtDown = (e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_SECONDARY)) != 0
        }
        onMotion?.invoke(e)
        return super.dispatchTouchEvent(e)
    }
}

/**
 * A see-through cover with a spinner and a label. While showing, it takes every
 * touch over the area it covers, so nothing underneath can be pressed or drawn on
 * in the middle of an operation.
 */
class BusyOverlay(context: Context) : FrameLayout(context) {
    private val label = TextView(context).apply {
        textSize = 15f
        gravity = Gravity.CENTER
        setPadding(0, Ui.dpi(context, 10f), 0, 0)
    }
    private val spinner = ProgressBar(context)
    private val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        val p = Ui.dpi(context, 22f)
        setPadding(p, p, p, p)
        addView(spinner)
        addView(label)
    }

    init {
        isClickable = true
        visibility = View.GONE
        addView(card, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        applyTheme()
    }

    fun applyTheme() {
        val t = Ui.theme
        setBackgroundColor(HexColor.withAlpha(t.page, 0x66))
        Ui.panel(card)
        label.setTextColor(t.text)
        label.typeface = Ui.serif
        spinner.indeterminateTintList = ColorStateList.valueOf(t.strong)
    }

    /** Starts blocking touches; the spinner itself only appears with [reveal]. */
    fun block() {
        alpha = 0f
        visibility = View.VISIBLE
    }

    fun reveal(text: String) {
        label.text = text
        animate().alpha(1f).setDuration(140).start()
    }

    fun hide() {
        animate().cancel()
        visibility = View.GONE
        alpha = 1f
    }
}

/**
 * Runs one job you started at a time. While it runs, every button in [controls] is
 * disabled and dimmed and [cover] blocks the work area, so extra taps don't queue up
 * behind it. The spinner and label show only after 150 ms, so quick jobs don't flash.
 */
class Busy(private val cover: BusyOverlay, private vararg val controls: ViewGroup) {
    var active = false
        private set
    private val handler = Handler(Looper.getMainLooper())
    private var reveal: Runnable? = null

    /** Starts [work] on the engine unless something is already running; returns false if it didn't start. */
    fun <T> run(engine: Engine, label: String, work: () -> T, name: String = "busy." + label.substringBefore('\n').trimEnd('…', '.', ' ').lowercase().replace(' ', '_'), done: (Result<T>) -> Unit): Boolean {
        if (active) return false
        active = true
        setControls(false)
        cover.block()
        reveal = Runnable { cover.reveal(label) }.also { handler.postDelayed(it, 150) }
        engine.run(work, urgent = true, name = name) { r ->   // what you asked for goes ahead of background reading
            reveal?.let { handler.removeCallbacks(it) }
            reveal = null
            cover.hide()
            setControls(true)
            active = false
            done(r)
        }
        return true
    }

    private fun setControls(on: Boolean) = controls.forEach { setAll(it, on) }

    private fun setAll(v: View, on: Boolean) {
        v.isEnabled = on
        if (v is ViewGroup) for (i in 0 until v.childCount) setAll(v.getChildAt(i), on)
        else v.alpha = if (on) 1f else 0.4f
    }
}

/**
 * A layer over the work area for floating cards: menus beside what they act on, and
 * sheets (a card over a soft scrim) for questions and typing. Touches pass through
 * when nothing is open.
 */
class CardLayer(context: Context) : FrameLayout(context) {

    /** One button on a sheet. Return false from [action] to keep the sheet open. */
    class Action(val label: String, val primary: Boolean = false, val action: () -> Boolean = { true })

    private val open = ArrayList<View>()
    val isOpen get() = open.isNotEmpty()
    /** Called whenever something opens or closes (to switch the back button over). */
    var onChange: (() -> Unit)? = null

    fun closeTop() { open.lastOrNull()?.let { close(it) } }

    private fun close(v: View) {
        if (!open.remove(v)) return
        v.animate().alpha(0f).setDuration(120).withEndAction { removeView(v) }.start()
        onChange?.invoke()
    }

    private fun show(v: View) {
        v.alpha = 0f
        addView(v, LayoutParams(-1, -1))
        open.add(v)
        v.animate().alpha(1f).setDuration(160).start()
        onChange?.invoke()
    }

    /**
     * A sheet: [title], then [body], then [actions] right-aligned (the primary one filled).
     * Tapping outside or Back cancels. Returns a function that closes it.
     */
    /**
     * Cards and popups open above everything already in this layer. The selection menu
     * floats on an elevation, and Android draws raised views above flat ones whatever
     * order they were added in, so each new one is raised higher than the last (with no
     * shadow: it's the whole layer).
     */
    private var lift = 0
    private fun raise(v: View) {
        lift++
        v.elevation = Ui.dp(context, 20f + 2f * lift)
        v.outlineProvider = null
    }

    /**
     * A sheet, docked: a flat band across the bottom of the work area, just above the tray
     * (where the strip opens), never a card floating over the page. [title], then [body],
     * then [actions] at the right. Tapping the page above it, or Back, cancels. Returns a
     * function that closes it.
     */
    fun sheet(title: String, body: View?, actions: List<Action>, onCancel: () -> Unit = {}): () -> Unit {
        // the page above stays visible (no wash over it); a tap there cancels
        val scrim = FrameLayout(context).apply {
            isClickable = true
            raise(this)
        }
        // never taller than most of the space it opens in: the body gives way, so the actions stay on screen
        val card = object : LinearLayout(context) {
            override fun onMeasure(w: Int, h: Int) {
                val room = ((if (this@CardLayer.height > 0) this@CardLayer.height else resources.displayMetrics.heightPixels) * 0.72f).toInt()
                val given = if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) room else minOf(room, MeasureSpec.getSize(h))
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(given, MeasureSpec.AT_MOST))
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            val p = Ui.dpi(context, 18f)
            setPadding(p, Ui.dpi(context, 12f), p, Ui.dpi(context, 10f))
        }
        Ui.panel(card)
        card.addView(Ui.title(context, title, 20f).apply { setPadding(0, Ui.dpi(context, 6f), 0, Ui.dpi(context, 8f)) })
        body?.let { card.addView(it, LinearLayout.LayoutParams(-1, -2, 1f)) }
        val closeIt = { close(scrim) }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dpi(context, 8f), 0, 0)
            // the main action is last, at the far right; red is kept for what's active, so it isn't red
            for (a in actions) addView(Ui.button(context, a.label) { if (a.action()) closeIt() }.also { b -> if (a.primary) b.typeface = Ui.display })
        }
        card.addView(row, LinearLayout.LayoutParams(-1, -2))
        scrim.addView(card, LayoutParams(-1, -2, Gravity.BOTTOM))
        scrim.setOnClickListener { onCancel(); closeIt() }
        show(scrim)
        return closeIt
    }

    /**
     * A small floating card at ([x], [y]) in this layer's coordinates, nudged to stay on
     * screen. With [dismissOnOutside], a tap anywhere else closes it.
     */
    fun popup(card: View, x: Float, y: Float, dismissOnOutside: Boolean = true): () -> Unit {
        val holder = FrameLayout(context).apply { isClickable = dismissOnOutside; raise(this) }
        Ui.panel(card)
        card.isClickable = true
        holder.addView(card, LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        val closeIt = { close(holder) }
        if (dismissOnOutside) holder.setOnClickListener { closeIt() }
        show(holder)
        place(card, x, y)
        return closeIt
    }

    /** Puts [card] at ([x], [y]) once it has a size, kept inside this layer. */
    fun place(card: View, x: Float, y: Float) {
        card.post {
            val m = Ui.dpi(context, 8f)
            card.translationX = x.coerceIn(m.toFloat(), maxOf(m.toFloat(), (width - card.width - m).toFloat()))
            card.translationY = y.coerceIn(m.toFloat(), maxOf(m.toFloat(), (height - card.height - m).toFloat()))
        }
    }
}

/** A word's ink, drawn to fit, for previews. */
class InkPreview(context: Context, private val strokes: List<dev.voidfemme.ink.InkStroke>) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        val pts = strokes.flatMap { it.points }
        if (pts.isEmpty()) return
        val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
        val pad = Ui.dp(context, 10f)
        val k = minOf((width - 2 * pad) / maxOf(1f, maxX - minX), (height - 2 * pad) / maxOf(1f, maxY - minY), 1.6f)
        val ox = (width - (maxX - minX) * k) / 2 - minX * k
        val oy = (height - (maxY - minY) * k) / 2 - minY * k
        paint.color = Ui.theme.ink
        paint.strokeWidth = Ui.dp(context, 2.2f)
        for (s in strokes) {
            if (s.points.size < 2) continue
            val path = android.graphics.Path()
            s.points.forEachIndexed { i, p -> if (i == 0) path.moveTo(ox + p.x * k, oy + p.y * k) else path.lineTo(ox + p.x * k, oy + p.y * k) }
            canvas.drawPath(path, paint)
        }
    }
}
