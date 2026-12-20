package dev.voidfemme.hone

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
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
 */
object Ui {
    fun dp(c: Context, v: Float) = v * c.resources.displayMetrics.density
    fun dpi(c: Context, v: Float) = dp(c, v).toInt()

    /** The theme every helper styles with. Set it before building a screen. */
    var theme: Theme = Theme.DEFAULT

    val ACTIVE: Int get() = theme.accent
    val BAR: Int get() = theme.chrome

    private val sans: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private val sansMedium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    /**
     * The display voice: titles, the page number, prompts. Upright and condensed, like
     * poster type. (Named serif because it used to be a serif italic.)
     */
    val serif: Typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    /** The documents' own voice, like a letter: their titles on cards and in renaming. */
    val letter: Typeface = Typeface.create("serif", Typeface.NORMAL)
    /** Bold condensed: the app's name and section titles. */
    val display: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    /** What a view is, so [restyle] knows how to colour it. */
    class Role(val kind: Kind) {
        var active = false
    }

    enum class Kind { BUTTON, LABEL, MUTED, MONO, HEADER, SLIDER, CHECK, FIELD, BAR, PANEL, DIVIDER, SWATCH, SEGMENT, DOT, MARK }

    private fun View.role(k: Kind): Role = Role(k).also { tag = it }

    // ---------------------------------------------------------------- building

    fun button(c: Context, label: String, onClick: (TextView) -> Unit) = TextView(c).apply {
        role(Kind.BUTTON)
        text = label
        textSize = 14f
        typeface = sansMedium
        gravity = Gravity.CENTER
        minHeight = dpi(c, 40f)
        setPadding(dpi(c, 14f), dpi(c, 8f), dpi(c, 14f), dpi(c, 8f))
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(dpi(c, 2f), dpi(c, 4f), dpi(c, 2f), dpi(c, 4f)) }
        setOnClickListener { Perf.input("tap", "button" to label); onClick(this) }
        style(this)
    }

    fun label(c: Context, s: String, size: Float = 13f, bold: Boolean = false) = TextView(c).apply {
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

    /** A section title: a small solid square, then the title in bold condensed capitals. */
    fun header(c: Context, s: String) = TextView(c).apply {
        role(Kind.HEADER)
        text = "\u25A0  ${s.uppercase(Locale.getDefault())}"
        contentDescription = s
        textSize = 14f
        typeface = Ui.display
        letterSpacing = 0.09f
        setPadding(dpi(c, 2f), dpi(c, 24f), dpi(c, 4f), dpi(c, 6f))
        style(this)
    }

    /** A ruled tray holding related buttons (Pen / Doodle / Select), like a segmented control. */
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

    /** A small square between groups, softer than a line. */
    fun dot(c: Context) = View(c).apply {
        role(Kind.DOT)
        layoutParams = LinearLayout.LayoutParams(dpi(c, 4f), dpi(c, 4f)).apply { setMargins(dpi(c, 8f), 0, dpi(c, 8f), 0) }
        style(this)
    }

    fun spacer(c: Context, w: Float = 12f) = View(c).apply { layoutParams = LinearLayout.LayoutParams(dpi(c, w), 1) }

    /** A thin vertical line between groups of buttons. */
    fun divider(c: Context) = View(c).apply {
        role(Kind.DIVIDER)
        layoutParams = LinearLayout.LayoutParams(dpi(c, 1f), dpi(c, 22f)).apply { setMargins(dpi(c, 8f), 0, dpi(c, 8f), 0) }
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
        role(Kind.CHECK)
        text = name
        textSize = 13f
        isChecked = value
        setOnCheckedChangeListener { _, b -> Perf.input("toggle", "setting" to name, "on" to b); onChange(b) }
        style(this)
    }

    /** A single-line text field. */
    fun field(c: Context, value: String, monospace: Boolean = false) = EditText(c).apply {
        role(Kind.FIELD)
        setText(value)
        textSize = 14f
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        if (monospace) typeface = Typeface.MONOSPACE
        setPadding(dpi(c, 10f), dpi(c, 6f), dpi(c, 10f), dpi(c, 6f))
        style(this)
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

    /** A dialog builder that matches the theme's light or dark mode. */
    fun dialog(c: Context) = android.app.AlertDialog.Builder(
        c, if (theme.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert,
    )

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

    /** A rounded fill, optionally with a hairline border. */
    fun rounded(c: Context, fill: Int, corner: Float = radius(c), border: Int? = null): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = corner
        if (border != null) setStroke(maxOf(1, dpi(c, 1f)), border)
    }

    /**
     * A key, like on an instrument panel. Active keys are tinted and carry a solid bar
     * along the bottom, so the state shows in shape as well as colour.
     */
    private fun pill(c: Context, active: Boolean): Drawable {
        val corner = radius(c)
        val fill = rounded(c, if (active) theme.accent else Color.TRANSPARENT, corner)
        val face: Drawable = if (!active) fill else LayerDrawable(arrayOf(fill, GradientDrawable().apply { setColor(theme.strong) })).apply {
            setLayerGravity(1, Gravity.BOTTOM or Gravity.FILL_HORIZONTAL)
            setLayerHeight(1, dpi(c, 3f))
        }
        val mask = rounded(c, Color.WHITE, corner)
        return RippleDrawable(ColorStateList.valueOf(HexColor.withAlpha(theme.text, 0x24)), face, mask)
    }

    /** A panel face: the surface with a ruled edge and a solid band across the top. */
    private fun panelFace(c: Context): Drawable =
        LayerDrawable(arrayOf(rounded(c, theme.surface, radius(c), HexColor.withAlpha(theme.text, 0x55)), GradientDrawable().apply { setColor(theme.strong) })).apply {
            setLayerGravity(1, Gravity.TOP or Gravity.FILL_HORIZONTAL)
            setLayerHeight(1, dpi(c, 3f))
        }

    /** Colours one view by its role. */
    fun style(v: View) {
        val r = v.tag as? Role ?: return
        val t = theme
        val c = v.context
        when (r.kind) {
            Kind.BUTTON -> { (v as TextView).setTextColor(t.text); v.background = pill(c, r.active) }
            Kind.LABEL -> (v as TextView).setTextColor(t.text)
            Kind.MUTED, Kind.MONO -> (v as TextView).setTextColor(t.muted)
            Kind.HEADER -> (v as TextView).setTextColor(t.strong)
            Kind.SLIDER -> (v as SeekBar).apply {
                progressTintList = ColorStateList.valueOf(t.strong)
                thumbTintList = ColorStateList.valueOf(t.strong)
                progressBackgroundTintList = ColorStateList.valueOf(HexColor.withAlpha(t.text, 0x30))
            }
            Kind.CHECK -> (v as CheckBox).apply { setTextColor(t.text); buttonTintList = ColorStateList.valueOf(t.strong) }
            Kind.FIELD -> (v as EditText).apply {
                setTextColor(t.text)
                setHintTextColor(t.muted)
                background = rounded(c, HexColor.withAlpha(t.text, 0x0f), radius(c) * 0.6f, HexColor.withAlpha(t.text, 0x22))
            }
            Kind.BAR -> v.setBackgroundColor(t.chrome)
            Kind.PANEL -> { v.background = panelFace(c); v.elevation = dp(c, 3f) }
            Kind.DIVIDER -> v.setBackgroundColor(HexColor.withAlpha(t.text, 0x26))
            Kind.SWATCH -> v.invalidate()
            Kind.SEGMENT -> v.background = rounded(c, HexColor.withAlpha(t.text, 0x08), radius(c), HexColor.withAlpha(t.text, 0x40))
            Kind.DOT -> v.background = GradientDrawable().apply { setColor(HexColor.withAlpha(t.accent, 0xff)) }
            Kind.MARK -> v.invalidate()
        }
    }

    /** Re-colours [root] and everything inside it from the current theme. */
    fun restyle(root: View) {
        style(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) restyle(root.getChildAt(i))
    }

    /** Tags [v] as a floating panel (rounded, translucent surface, soft shadow) and styles it. */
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
            val r = minOf(w, h) * 0.3f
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
            edge.strokeWidth = maxOf(1f, w / 28)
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
        paint.color = HexColor.withAlpha(Ui.theme.strong, 0xff)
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

    fun sheet(title: String, body: View?, actions: List<Action>, onCancel: () -> Unit = {}): () -> Unit {
        val scrim = FrameLayout(context).apply {
            setBackgroundColor(HexColor.withAlpha(Ui.theme.page, 0xb8))
            isClickable = true
            raise(this)
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            val p = Ui.dpi(context, 22f)
            setPadding(p, Ui.dpi(context, 18f), p, Ui.dpi(context, 14f))
        }
        Ui.panel(card)
        card.addView(Ui.label(context, title, 21f).apply { typeface = Ui.serif; setPadding(Ui.dpi(context, 2f), 0, 0, Ui.dpi(context, 10f)) })
        body?.let { card.addView(it, LinearLayout.LayoutParams(-1, -2)) }
        val closeIt = { close(scrim) }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dpi(context, 12f), 0, 0)
            for (a in actions) addView(Ui.button(context, a.label) { if (a.action()) closeIt() }.also { Ui.setActive(it, a.primary) })
        }
        card.addView(row, LinearLayout.LayoutParams(-1, -2))
        val w = minOf(Ui.dpi(context, 560f), (if (width > 0) width else resources.displayMetrics.widthPixels) - Ui.dpi(context, 32f))
        scrim.addView(card, LayoutParams(w, -2, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = Ui.dpi(context, 56f) })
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
