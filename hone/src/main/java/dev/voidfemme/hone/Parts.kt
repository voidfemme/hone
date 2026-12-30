package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import dev.voidfemme.hone.core.ControlMath
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.ValueSpec
import kotlin.math.abs
import kotlin.math.roundToInt

/** A part of a drawer that shows something that can change elsewhere. */
interface Follows { fun follow() }

/** The parts drawers are made of: words, keys, switches, ranges and fields. */
object Parts {
    fun px(c: Context, dp: Float) = Ui.dp(c, dp).roundToInt()

    fun words(c: Context, text: String, size: Float = 15f, quiet: Boolean = false, heavy: Boolean = false) = TextView(c).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        typeface = if (heavy) Ui.display else Ui.sans
        setTextColor(if (quiet) Ui.theme.labels else Ui.theme.text)
    }

    fun oneLine(v: TextView, size: Int) { v.maxLines = 1; v.setAutoSizeTextTypeUniformWithConfiguration(8, size, 1, TypedValue.COMPLEX_UNIT_SP) }

    /** A group's heading, ruled off from what is above it. */
    fun heading(c: Context, text: String): View = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, px(c, 24f), 0, px(c, 8f))
        addView(View(c).apply { setBackgroundColor(Ui.theme.text) }, LinearLayout.LayoutParams(-1, Ui.rule(c)))
        addView(words(c, text.shown(), 20f, heavy = true).apply { setPadding(0, px(c, 8f), 0, 0); if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true })
    }

    fun note(c: Context, text: String): View = words(c, text, 13f, quiet = true).apply { setPadding(0, 0, 0, px(c, 8f)) }

    /** Keys side by side, wrapping onto more rows when they need to. */
    fun keys(c: Context, keys: List<View>): ViewGroup = Wrapping(c).apply { keys.forEach { addView(it) } }

    /** A setting shown as what it is: a switch, a range, a choice, or something typed. */
    fun setting(page: HonePage, key: String, name: String, onSet: () -> Unit = {}): View {
        val c = page.activity
        val s = Settings.setting(key)!!
        val open = s.comment.lastIndexOf('(')
        // nothing said twice: a hint that only repeats the name is left out
        val about = (if (open > 0) s.comment.substring(0, open) else s.comment).trim().takeUnless { it.startsWith(name, true) }.orEmpty()
        fun set(v: String, done: Boolean = true): String? = page.set(key, v, done).also { if (it != null) page.host.say(it.replaceFirst("$key wants", "$name wants")); onSet() }
        val get = { page.get(key).orEmpty() }
        return when (val spec = s.spec) {
            is ValueSpec.OnOff -> SwitchRow(c, name, about, { ControlMath.bool(get()) }) { set(ControlMath.onOff(it)) }
            is ValueSpec.Number -> RangeRow(c, name, about, spec, get, ::set)
            is ValueSpec.Choice -> column(c, words(c, name.shown()), if (about.isEmpty()) null else note(c, about),
                keys(c, spec.options.map { o -> WordKey(c, o.label, "$name: ${o.label}", { get().equals(o.value, true) }) { set(o.value) } }))
            is ValueSpec.Text -> column(c, words(c, name.shown()), note(c, about), FieldRow(c, name, get, ::set))
        }
    }

    fun column(c: Context, vararg v: View?): View = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL; setPadding(0, px(c, 8f), 0, px(c, 8f)); for (x in v.filterNotNull()) addView(x, LinearLayout.LayoutParams(-1, -2))
    }
}

/** Lays its children out like words on a line. */
class Wrapping(context: Context) : ViewGroup(context) {
    override fun onMeasure(w: Int, h: Int) {
        val room = MeasureSpec.getSize(w)
        for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
        setMeasuredDimension(room, place(room) { _, _, _ -> })
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { place(r - l) { v, x, y -> v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight) } }
    private fun place(room: Int, put: (View, Int, Int) -> Unit): Int {
        var x = 0; var y = 0; var row = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (x > 0 && x + v.measuredWidth > room) { x = 0; y += row; row = 0 }
            put(v, x, y); x += v.measuredWidth; row = maxOf(row, v.measuredHeight)
        }
        return y + row
    }
}

/** A key that is a word: a black field while it is pressed, and on the one of several that is the case. Red while what it opens is out ([opening]). */
@SuppressLint("ViewConstructor")
open class WordKey(context: Context, private val word: String, name: String = word, private val lit: () -> Boolean = { false },
                   /** Lit means only that its part is what shows: a red bar beside it, not a field. */
                   private val shows: Boolean = false, private val act: () -> Unit) : TextView(context), Follows {
    /** Shown as pressed by something other than a touch on it (a pull that has reached it). */
    var aimed = false
        set(v) { if (v != field) { field = v; follow() } }

    init {
        contentDescription = name
        isClickable = true; isFocusable = true
        gravity = android.view.Gravity.CENTER_VERTICAL
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        minHeight = Parts.px(context, 48f); minWidth = Parts.px(context, 48f)
        setPadding(Parts.px(context, 12f), 0, Parts.px(context, 12f), 0)
        setOnClickListener { Refusals.asked(this); act(); follow() }
        follow()
    }

    /** It is a name or letters, not one of the interface's own words: shown just as it is, capitals and all. */
    private var exact = false
    fun exactly() = apply { exact = true; follow() }

    /** Lit means that what it opens is out: its field is red. */
    private var opens = false
    fun opening() = apply { opens = true; follow() }

    /** On one line whatever the size of the text: it shrinks to its place, which can't grow. */
    fun oneLine() = apply { Parts.oneLine(this, 15) }

    override fun follow() {
        val t = Ui.theme; val on = lit()
        typeface = if (on) Ui.display else Ui.sansMedium
        text = if (exact) word else word.shown()
        isSelected = on
        val down = isPressed || aimed
        setBackgroundColor(if (down) HexColor.withAlpha(t.text, 0xff) else if (on && !shows) (if (opens) t.signal else HexColor.withAlpha(t.text, 0xff)) else 0)
        setTextColor(if (down) HexColor.withAlpha(t.page, 0xff) else if (on && !shows) (if (opens) t.onSignal else HexColor.withAlpha(t.page, 0xff)) else t.text)
    }

    private val bar = Paint()
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (shows && isSelected && !isPressed && !aimed) { bar.color = Ui.theme.signal; c.drawRect(0f, 0f, 2f * Ui.heavy(context), height.toFloat(), bar) }
    }

    override fun dispatchSetPressed(pressed: Boolean) { super.dispatchSetPressed(pressed); follow() }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(info); info.className = "android.widget.Button" }
}

/** Puts away what it stands on: a cross, always in the far upper corner. */
@SuppressLint("ViewConstructor")
class CloseKey(context: Context, name: String = "close", act: () -> Unit) : WordKey(context, "", name, act = act) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val r = Ui.dp(context, 7f); val x = width / 2f; val y = height / 2f
        p.color = currentTextColor; p.strokeWidth = Ui.dp(context, 2f)
        c.drawLine(x - r, y - r, x + r, y + r, p); c.drawLine(x - r, y + r, x + r, y - r, p)
    }
}

/** The two things a switch can be, in the order they stand in its block, and which of them it is. */
class Halves(val first: String, val second: String, val onOff: Boolean = false, val isSecond: () -> Boolean) {
    companion object { fun onOff(on: () -> Boolean) = Halves("off", "on", true, on) }
}

/** Draws a switch's block: both words, side by side, the one it is now filled. On is red; every other one is black. */
class HalvesBlock(private val context: Context, val of: Halves) {
    private val p = Paint(); private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    fun draw(c: Canvas, l: Float, t: Float, r: Float, b: Float, down: Boolean = false) {
        val th = Ui.theme; val rule = Ui.rule(context).toFloat(); val mid = (l + r) / 2f; val second = of.isSecond()
        val ink = HexColor.withAlpha(if (down) th.page else th.text, 0xff); val ground = HexColor.withAlpha(if (down) th.text else th.page, 0xff)
        val red = of.onOff && second
        p.style = Paint.Style.FILL; p.color = if (red) th.signal else ink
        c.drawRect(if (second) mid else l, t, if (second) r else mid, b, p)
        p.color = ink
        c.drawRect(l, t, r, t + rule, p); c.drawRect(l, b - rule, r, b, p); c.drawRect(l, t, l + rule, b, p); c.drawRect(r - rule, t, r, b, p)
        val room = (r - l) / 2f - 4 * rule
        for (i in 0..1) {
            val s = (if (i == 0) of.first else of.second).shown(); val now = (i == 1) == second
            word.typeface = Ui.sansMedium; word.textSize = Ui.sp(context, 14f)
            // whatever the size of the text, the word keeps inside its half
            val most = minOf(room / word.measureText(s), (b - t) / (word.descent() - word.ascent())); if (most < 1f) word.textSize *= most
            word.color = if (!now) ink else if (red) th.onSignal else ground
            c.drawText(s, if (i == 0) (l + mid) / 2f else (mid + r) / 2f, (t + b) / 2f - (word.ascent() + word.descent()) / 2f, word)
        }
    }

    companion object { const val HEIGHT = 26f }
}

/** Something that is one of two: its name, and under it the block with both. A press anywhere on it turns it to the other. */
@SuppressLint("ViewConstructor")
class SplitKey(context: Context, word: String, name: String, halves: Halves, act: () -> Unit) : WordKey(context, word, name, act = act) {
    private val block = HalvesBlock(context, halves)
    init {
        gravity = android.view.Gravity.BOTTOM
        val m = Parts.px(context, 12f); setPadding(m, 0, m, Parts.px(context, HalvesBlock.HEIGHT + 3f))
        minHeight = Parts.px(context, 56f); minWidth = Parts.px(context, 104f); minimumWidth = minWidth
        Parts.oneLine(this, 15)
    }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val m = Ui.dp(context, 8f); val b = height - Ui.dp(context, 2f)
        block.draw(c, m, b - Ui.dp(context, HalvesBlock.HEIGHT), width - m, b, isPressed || aimed)
    }
    override fun follow() { super.follow(); invalidate() }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info); val h = block.of; val second = h.isSecond()
        if (h.onOff) { info.className = "android.widget.Switch"; info.isCheckable = true; @Suppress("DEPRECATION") run { info.isChecked = second } }
        else if (Build.VERSION.SDK_INT >= 30) info.stateDescription = if (second) h.second else h.first
    }
}

/** One of a list: a name, and under it, quieter, something about it. Black while pressed, like any key. */
@SuppressLint("ViewConstructor")
class PageRow(context: Context, title: String, under: String, name: String, act: () -> Unit) : LinearLayout(context), Follows {
    private val a = Parts.words(context, title); private val b = Parts.words(context, under, 13f, quiet = true)
    init {
        orientation = VERTICAL; gravity = android.view.Gravity.CENTER_VERTICAL
        minimumHeight = Parts.px(context, 48f); val m = Parts.px(context, 8f); setPadding(m, m / 2, m, m / 2)
        a.maxLines = 2; a.ellipsize = android.text.TextUtils.TruncateAt.END; addView(a)
        b.maxLines = 2; b.ellipsize = android.text.TextUtils.TruncateAt.END; if (under.isNotEmpty()) addView(b)
        contentDescription = name; isClickable = true; isFocusable = true
        setOnClickListener { Refusals.asked(this); act() }
        follow()
    }
    override fun follow() {
        val t = Ui.theme; val down = isPressed
        setBackgroundColor(if (down) HexColor.withAlpha(t.text, 0xff) else 0)
        a.typeface = Ui.sansMedium; a.setTextColor(if (down) HexColor.withAlpha(t.page, 0xff) else t.text)
        b.setTextColor(if (down) HexColor.withAlpha(t.page, 0xff) else t.labels)
    }
    override fun dispatchSetPressed(pressed: Boolean) { super.dispatchSetPressed(pressed); follow() }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(info); info.className = "android.widget.Button" }
}

/** On or off: the block with both at the end of the row. The whole row presses it. */
@SuppressLint("ViewConstructor")
class SwitchRow(context: Context, name: String, about: String, private val get: () -> Boolean, private val set: (Boolean) -> Unit) : LinearLayout(context), Follows {
    private var on = get()
    private val block = HalvesBlock(context, Halves.onOff { on })

    init {
        orientation = VERTICAL; setWillNotDraw(false)
        gravity = android.view.Gravity.CENTER_VERTICAL
        minimumHeight = Parts.px(context, 48f)
        setPadding(0, Parts.px(context, 8f), Parts.px(context, WIDE + 12f), Parts.px(context, 8f))
        addView(Parts.words(context, name.shown()))
        if (about.isNotEmpty()) addView(Parts.words(context, about, 13f, quiet = true))
        contentDescription = name; isClickable = true; isFocusable = true
        setOnClickListener { Refusals.asked(this); set(!get()); follow() }
    }

    override fun follow() { on = get(); isSelected = on; invalidate() }

    override fun onDraw(c: Canvas) {
        val top = Ui.dp(context, 6f)
        block.draw(c, width - Ui.dp(context, WIDE), top, width.toFloat(), top + Ui.dp(context, HalvesBlock.HEIGHT), isPressed)
    }
    override fun dispatchSetPressed(pressed: Boolean) { super.dispatchSetPressed(pressed); invalidate() }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Switch"; info.isCheckable = true
        @Suppress("DEPRECATION")
        info.isChecked = on
    }

    private companion object { const val WIDE = 80f }
}

/** Something typed: a heavy underline and no box. It goes in with the keyboard's done, or when the field is left. */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
open class FieldRow(context: Context, name: String, private val get: () -> String, private val set: (String) -> String?, numbers: Boolean = false) : EditText(context), Follows {
    private val p = Paint()
    /** What is typed stays when the field is left; whoever made it reads it. */
    var keeps = false

    init {
        contentDescription = name
        background = null
        minHeight = Parts.px(context, 48f)
        setPadding(0, Parts.px(context, 8f), 0, Parts.px(context, 8f))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        if (numbers) setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED)
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setSingleLine()
        setOnEditorActionListener { _, action, e ->
            if (action == EditorInfo.IME_ACTION_DONE || e?.keyCode == android.view.KeyEvent.KEYCODE_ENTER) {
                if (e == null || e.action == android.view.KeyEvent.ACTION_DOWN) finish()
                true
            } else false
        }
        follow()
    }

    /** What is typed goes in; something that can't be is put back as it was, and shown struck out beside what can. */
    private fun putIn() {
        if (keeps) return
        val typed = text.toString().trim()
        val wrong = if (text.toString() != get()) set(typed)?.takeIf { it.isNotEmpty() } else null
        setText(get())
        // whoever [set] it has said the whole of it; here it is only what fits, without the setting's own name before it
        if (wrong != null) Refusals.over(this)?.refuse(Refusal(Refusal.Kind.WRONG, "", Spot.of(this), typed = typed, right = wrong.substringAfter(" wants ")))
    }

    /** Done with: it goes in, and the keyboard goes down. */
    fun finish() {
        putIn()
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
        clearFocus()
    }

    override fun onFocusChanged(focused: Boolean, direction: Int, previous: android.graphics.Rect?) {
        super.onFocusChanged(focused, direction, previous)
        if (!focused) putIn()
    }

    override fun follow() {
        typeface = Ui.sans; setTextColor(Ui.theme.text)
        if (!keeps && !isFocused && text.toString() != get()) setText(get())
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        p.color = if (isFocused) Ui.theme.signal else Ui.theme.text
        val h = Ui.heavy(context).toFloat()
        c.drawRect(scrollX.toFloat(), height - h, (scrollX + width).toFloat(), height.toFloat(), p)
    }
}

/** A number in a range: a black line, heavier where it is covered, a red circle to drag, and the figure to type. */
@SuppressLint("ViewConstructor")
class RangeRow(context: Context, name: String, about: String, private val spec: ValueSpec.Number, private val get: () -> String, private val set: (String, Boolean) -> String?) : LinearLayout(context), Follows {
    private val field = FieldRow(context, "$name, typed", get, { set(it, true).also { follow() } }, numbers = true)
    private val track = Track(context, name)

    init {
        orientation = VERTICAL
        setPadding(0, Parts.px(context, 8f), 0, Parts.px(context, 8f))
        val top = LinearLayout(context).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
        top.addView(Parts.words(context, name.shown()), LayoutParams(0, -2, 1f))
        field.typeface = android.graphics.Typeface.MONOSPACE
        top.addView(field, LayoutParams(Parts.px(context, 88f), -2))
        addView(top)
        if (about.isNotEmpty()) addView(Parts.words(context, about, 13f, quiet = true))
        addView(track, LayoutParams(-1, Parts.px(context, 48f)))
    }

    override fun follow() { field.follow(); field.typeface = android.graphics.Typeface.MONOSPACE; track.invalidate() }

    inner class Track(context: Context, name: String) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val knob = Ui.dp(context, 10f)
        private var x0 = 0f; private var y0 = 0f
        private var sliding = false
        private var began = ""

        init { contentDescription = name; isFocusable = true }

        private fun value() = ControlMath.number(spec, get())
        override fun onDraw(c: Canvas) {
            val t = Ui.theme; val r = Ui.rule(context).toFloat(); val y = height / 2f
            val x = knob + ((width - 2 * knob) * ControlMath.fraction(spec, value())).toFloat()
            p.color = t.text
            c.drawRect(knob, y - r / 2, width - knob, y + r / 2, p); c.drawRect(knob, y - r, x, y + r, p)
            p.color = t.signal; c.drawCircle(x, y, knob, p)
            if (isFocused) { p.color = t.link; c.drawRect(0f, height - 2 * r, width.toFloat(), height.toFloat(), p) }
        }

        private fun put(x: Float, done: Boolean) {
            val v = ControlMath.at(spec, ((x - knob) / (width - 2 * knob)).toDouble())
            set(ControlMath.format(spec, v), done); this@RangeRow.follow()
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; sliding = false; began = get() }
                MotionEvent.ACTION_MOVE -> {
                    if (!sliding && abs(e.x - x0) > Ui.dp(context, 8f) && abs(e.x - x0) > abs(e.y - y0)) { sliding = true; parent.requestDisallowInterceptTouchEvent(true) }
                    if (sliding) put(e.x, false)
                }
                MotionEvent.ACTION_UP -> put(e.x, true)
                MotionEvent.ACTION_CANCEL -> if (sliding) { set(began, true); this@RangeRow.follow() }
            }
            return true
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = "android.widget.SeekBar"
            @Suppress("DEPRECATION")
            info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, spec.min.toFloat(), spec.max.toFloat(), value().toFloat())
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }

        private fun nudge(by: Int) { set(ControlMath.format(spec, (value() + by * ControlMath.stepOf(spec)).coerceIn(spec.min, spec.max)), true); this@RangeRow.follow() }
        override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> { nudge(1); true }
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> { nudge(-1); true }
            else -> super.performAccessibilityAction(action, args)
        }
        override fun onKeyDown(code: Int, e: android.view.KeyEvent): Boolean = when (code) {
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { nudge(1); true }
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { nudge(-1); true }
            else -> super.onKeyDown(code, e)
        }
    }
}
