package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import dev.voidfemme.hone.core.ColourCompass
import dev.voidfemme.hone.core.ColourCompass.Pick
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Tags
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** The key a colour is picked with: a square of it and its name, red while the compass is out. */
@SuppressLint("ViewConstructor")
class ColourKey(context: Context, word: String, name: String, colour: () -> Int, open: () -> Boolean, act: () -> Unit) :
    InkKey(context, word, name, colour, open, act) {
    init { opening() }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(if (isSelected) AccessibilityNodeInfo.AccessibilityAction.ACTION_COLLAPSE else AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND)
    }
    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean =
        if (action == AccessibilityNodeInfo.ACTION_COLLAPSE || action == AccessibilityNodeInfo.ACTION_EXPAND) performClick() else super.performAccessibilityAction(action, args)
}

/** A colour: its key, its figures to type, and, once the key is pressed, the compass under them. */
@SuppressLint("ViewConstructor")
class ColourRow(private val page: HonePage, name: String, private val get: () -> Int, private val seeThrough: Boolean = false, private val used: Boolean = true,
                private val set: (Int) -> Unit) : LinearLayout(page.activity), Follows {
    private var picker: ColourPicker? = null
    /** The colour the compass holds, which is ahead of what is set while a finger is on it. */
    private val key = ColourKey(context, name, "pick $name colour", { picker?.now ?: get() }, { picker != null }) { open(picker == null) }
    private val field = ColourField(page, name, { picker?.now ?: get() }) { set(it); picker?.follow() }

    init {
        orientation = VERTICAL
        addView(LinearLayout(context).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            // the key is as wide as its word, and never pushes the figures off
            addView(Wrapping(context).apply { addView(key) }, LayoutParams(0, -2, 1f))
            addView(field, LayoutParams(Parts.px(context, 112f), -2).apply { marginStart = Parts.px(context, 8f) })
        }, LayoutParams(-1, -2))
    }

    fun open(on: Boolean) {
        if (on == (picker != null)) return
        picker?.let { removeView(it) }; picker = null
        if (on) {
            // one compass at a time
            (parent as? ViewGroup)?.let { p -> for (i in 0 until p.childCount) (p.getChildAt(i) as? ColourRow)?.open(false) }
            val p = ColourPicker(page, get, set, seeThrough, used) { key.invalidate(); field.follow() }
            picker = p; addView(p, LayoutParams(-1, -2))
            post { if (picker === p) requestRectangleOnScreen(android.graphics.Rect(0, 0, width, height)) }
        }
        key.follow()
    }

    override fun follow() { field.follow() }
}

/** A colour's figures, to type. */
@SuppressLint("ViewConstructor")
class ColourField(page: HonePage, name: String, get: () -> Int, set: (Int) -> Unit) :
    FieldRow(page.activity, "$name colour", { HexColor.format(get()) }, { v -> HexColor.parse(v)?.let { set(it); null } ?: "a colour, like #3d7bd9".also { page.host.say("$name wants $it") } })

/**
 * The colour compass: the disc with its hand (which colour, and how light), how strong it is, how
 * solid ([seeThrough]), the colour it was beside the one it is now, and the colours [used] on the page.
 *
 * While a finger is on it only the compass itself changes ([held] is called); the colour is [set] when
 * the finger lifts, so each go is one step to undo and nothing heavy runs under a moving finger.
 */
@SuppressLint("ViewConstructor")
class ColourPicker(private val page: HonePage, private val get: () -> Int, private val set: (Int) -> Unit, seeThrough: Boolean = false, used: Boolean = true,
                   /** Its name, and the palettes it can be kept in and others taken from. */
                   palettes: Boolean = true,
                   /** Typed figures that stand beside what it was, where there is no row for them. */
                   field: View? = null, private val held: () -> Unit = {}) : ViewGroup(page.activity), Follows {
    private val was = get()
    private val kept: KeptColours?
    /** What [get] said when it was last looked at: only when it says something else has the colour been changed elsewhere. */
    private var seen = was
    private var pick = ColourCompass.of(was, null)
    /** It as it was before the finger that is on it now. */
    private var settled = pick
    val now get() = pick.argb
    /**
     * It came as a grey, a black or a white. The disc would then be all greys, and no colour could be got from
     * it: so it shows colours, and pressing it takes one. A strength of nothing that was asked for stays.
     */
    private var plain = pick.strength == 0.0
    private var settledPlain = plain

    private val disc = ColourDisc(context, { page.snapping }, { pick }, { if (plain) pick.copy(strength = FRESH) else pick }, { p, done -> put(p, done) }, ::back)
    private val rest = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val shown = ArrayList<View>()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(disc); addView(rest)
        fun add(v: View, above: Float) = rest.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Parts.px(context, above) })
        val strength = Ruler(context, "strength", { pick.strength }, { p, f -> HexColor.withAlpha(ColourCompass.argb(p.turn, f, p.light.coerceIn(0.3, 0.7)), 0xff) }, false, { pick }, ::back) { v, done -> put(pick.copy(strength = v), done, asked = true) }
        add(strength, 0f); shown.add(strength)
        if (seeThrough) {
            val solid = Ruler(context, "how solid", { pick.solid }, { p, f -> p.copy(solid = f).argb }, true, { pick }, ::back) { v, done -> put(pick.copy(solid = v), done) }
            add(solid, 8f); shown.add(solid)
        }
        val halves = WasNow(context, was, { now }) { take(was) }
        shown.add(halves)
        add(LinearLayout(context).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(halves, LinearLayout.LayoutParams(0, -2, 1f))
            if (field != null) addView(field, LinearLayout.LayoutParams(Parts.px(context, 96f), -2).apply { marginStart = Parts.px(context, 12f) })
        }, 12f)
        kept = if (palettes) KeptColours(page, { now }) { c -> take(if (seeThrough) HexColor.withAlpha(c, HexColor.alpha(now)) else c) } else null
        kept?.let { add(it, 8f) }
        val others = if (used) page.coloursUsed() else emptyList()
        if (others.isNotEmpty()) {
            add(Parts.words(context, "on this page".shown(), 13f, quiet = true), 12f)
            add(Parts.keys(context, others.map { c -> ColourSquare(context, c) { take(if (seeThrough) c else HexColor.withAlpha(c, 0xff)) } }), 0f)
        }
    }

    private fun put(p: Pick, done: Boolean, asked: Boolean = false) {
        // still a grey if only how light or how solid it is was changed
        plain = plain && p.strength == pick.strength && !asked
        pick = p; if (done) { settled = p; settledPlain = plain; if (p.argb != get()) commit(p.argb) }
        show()
    }
    /** The finger was taken away from it: as it was before. */
    private fun back() { pick = settled; plain = settledPlain; show() }
    private fun load(c: Int, near: Pick = pick) { pick = ColourCompass.of(c, near); plain = pick.strength == 0.0; settled = pick; settledPlain = plain }
    private fun take(c: Int) { load(c); if (c != get()) commit(c); show() }
    private fun commit(c: Int) { set(c); seen = get(); if (seen != now) load(seen) }
    private fun show() { disc.invalidate(); shown.forEach { it.invalidate() }; kept?.follow(); held() }

    override fun follow() {
        val c = get()
        if (c != seen) { seen = c; if (c != now) load(c) }
        show()
    }

    /** Told when it comes out and when it goes. */
    var onOut: ((Boolean) -> Unit)? = null
    override fun onAttachedToWindow() { super.onAttachedToWindow(); onOut?.invoke(true) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); onOut?.invoke(false) }

    private companion object { /** How strong the colours are that are offered for a grey. */ const val FRESH = 0.62 }

    // ---------------------------------------------------------------- one under the other, or side by side where it is wide

    private fun beside(w: Int) = w >= Parts.px(context, 400f)
    override fun onMeasure(w: Int, h: Int) {
        val room = MeasureSpec.getSize(w); val gap = Parts.px(context, 8f)
        val size = if (beside(room)) Parts.px(context, 194f) else minOf(room, Parts.px(context, 288f))
        disc.measure(MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY))
        val left = if (beside(room)) room - size - Parts.px(context, 20f) else room
        rest.measure(MeasureSpec.makeMeasureSpec(left, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        setMeasuredDimension(room, 2 * gap + if (beside(room)) maxOf(size, rest.measuredHeight) else size + gap + rest.measuredHeight)
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val gap = Parts.px(context, 8f); val w = r - l; val s = disc.measuredWidth
        if (beside(w)) { disc.layout(0, gap, s, gap + s); rest.layout(w - rest.measuredWidth, gap, w, gap + rest.measuredHeight) }
        else { val x = (w - s) / 2; disc.layout(x, gap, x + s, gap + s); rest.layout(0, 2 * gap + s, w, 2 * gap + s + rest.measuredHeight) }
    }
}

/** The colours ink on this page has, the most used first. */
fun HonePage.coloursUsed(most: Int = 6): List<Int> {
    val many = LinkedHashMap<Int, Int>()
    for (i in document.items) {
        val (strokes, plain) = when (i) { is DocWord -> i.main to Ui.theme.ink; is DocFigure -> i.strokes to Ui.theme.doodleInk; else -> continue }
        for (s in strokes) if (s.tags[Tags.KIND] != Tags.PICTURE) many.merge(HexColor.withAlpha(s.tags[Tags.INK]?.toIntOrNull() ?: plain, 0xff), 1, Int::plus)
    }
    return many.entries.sortedByDescending { it.value }.take(most).map { it.key }
}

/**
 * What a finger holds on a ruler of the compass: a circle of the colour it is picking, in a ring of the theme's
 * black (white at night), or the other of the two round a colour that would swallow it.
 */
private fun View.handle(c: Canvas, x: Float, y: Float, r: Float, colour: Int, p: Paint) {
    val t = Ui.theme; p.style = Paint.Style.FILL
    p.color = t.ringFor(colour); c.drawCircle(x, y, r, p)
    p.color = HexColor.withAlpha(colour, 0xff); c.drawCircle(x, y, r - Ui.dp(context, 3f), p)
}

/** The disc and its hand. A finger anywhere on it puts the hand there. */
@SuppressLint("ViewConstructor")
class ColourDisc(context: Context, private val settle: () -> Boolean, private val now: () -> Pick, /** What a touch goes on from. */ private val get: () -> Pick,
                 private val put: (Pick, Boolean) -> Unit, private val back: () -> Unit) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hand = Path()
    private val piece = Path()
    private val cell = Path()
    private val round = RectF()
    /** The finger went down on the ring outside the disc: it only turns the hand. */
    private var turning = false
    /** The fields, painted once for each strength: under a moving hand they stay as they are. */
    private var fields: Bitmap? = null
    private var painted = -1.0

    init { contentDescription = "colour compass"; isFocusable = true }

    private val unit get() = (width / ColourCompass.SIZE).toFloat()

    private fun paintFields(strength: Double): Bitmap {
        fields?.let { if (painted == strength && it.width == width) return it }
        val b = fields?.takeIf { it.width == width } ?: Bitmap.createBitmap(width, width, Bitmap.Config.ARGB_8888)
        b.eraseColor(0)
        val c = Canvas(b); val m = width / 2f; val k = unit
        // each is a hair larger than its place, so nothing shows between two
        p.style = Paint.Style.FILL_AND_STROKE; p.strokeWidth = 0.6f * k
        val step = 360f / ColourCompass.HOURS; val deep = (ColourCompass.RIM - ColourCompass.INNER) / ColourCompass.RINGS
        val path = Path(); val inner = RectF(); val outer = RectF()
        for (ring in 0 until ColourCompass.RINGS) for (hour in 0 until ColourCompass.HOURS) {
            val r0 = ((ColourCompass.INNER + ring * deep) * k).toFloat(); val r1 = ((ColourCompass.INNER + (ring + 1) * deep) * k).toFloat()
            inner.set(m - r0, m - r0, m + r0, m + r0); outer.set(m - r1, m - r1, m + r1, m + r1)
            val a = (hour - 0.5f) * step - 90f
            path.rewind(); path.arcTo(outer, a, step, true); path.arcTo(inner, a + step, -step); path.close()
            p.color = ColourCompass.argb(hour.toDouble(), strength, ColourCompass.lightOf(ring)); c.drawPath(path, p)
        }
        fields = b; painted = strength
        return b
    }

    override fun onDraw(c: Canvas) {
        if (width == 0) return
        val t = Ui.theme; val k = unit; val m = width / 2f; val at = get()
        c.drawBitmap(paintFields(at.strength), 0f, 0f, null)
        p.style = Paint.Style.FILL
        val rim = m - (ColourCompass.RIM * k).toFloat(); val bar = Ui.dp(context, 2f)
        // the field of the ring over the column the hand is in, in the colour picked
        val r0 = (ColourCompass.RING_IN * k).toFloat(); val r1 = (ColourCompass.RING_OUT * k).toFloat(); val step = 360f / ColourCompass.HOURS
        val a = Math.round(at.turn) * step - step / 2 - 90f
        cell.rewind(); round.set(m - r1, m - r1, m + r1, m + r1); cell.arcTo(round, a, step, true)
        round.set(m - r0, m - r0, m + r0, m + r0); cell.arcTo(round, a + step, -step); cell.close()
        p.color = HexColor.withAlpha(now().argb, 0xff); c.drawPath(cell, p)
        t.edgeFor(now().argb)?.let { p.style = Paint.Style.STROKE; p.strokeWidth = Ui.rule(context).toFloat(); p.color = it; c.drawPath(cell, p); p.style = Paint.Style.FILL }
        // the hand, its handle and its pivot are one piece in the colour, with an outline that stands out from it
        val colour = HexColor.withAlpha(now().argb, 0xff); val y = m - (ColourCompass.reach(at.light) * k).toFloat(); val r = Ui.dp(context, if (width < Ui.dp(context, 240f)) 11f else 13f)
        hand.rewind(); hand.addRect(m - bar, rim - bar, m + bar, m, Path.Direction.CW)
        piece.rewind(); piece.moveTo(m, m - r0 + 2f * k); piece.lineTo(m + 7.5f * k, rim); piece.lineTo(m - 7.5f * k, rim); piece.close(); hand.op(piece, Path.Op.UNION)
        piece.rewind(); piece.addCircle(m, y, r, Path.Direction.CW); hand.op(piece, Path.Op.UNION)
        piece.rewind(); piece.addCircle(m, m, 7f * k, Path.Direction.CW); hand.op(piece, Path.Op.UNION)
        c.save(); c.rotate((at.turn * step).toFloat(), m, m)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2 * bar; p.color = t.ringFor(colour); c.drawPath(hand, p)
        p.style = Paint.Style.FILL; p.color = colour; c.drawPath(hand, p)
        c.restore()
        if (isFocused) { p.color = t.link; p.style = Paint.Style.STROKE; p.strokeWidth = 2f * Ui.rule(context); c.drawCircle(m, m, m - 1.5f * Ui.rule(context), p) }
    }

    private fun to(e: MotionEvent, done: Boolean) {
        val m = width / 2f; val from = get()
        val p = ColourCompass.at(((e.x - m) / unit).toDouble(), ((e.y - m) / unit).toDouble(), from, settle())
        put(if (turning) p.copy(light = from.light) else p, done)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // beside the disc is not on it: what it stands in can be scrolled there
                val out = hypot(e.x - width / 2f, e.y - width / 2f); if (out > width / 2f) return false
                turning = out > (ColourCompass.RIM + ColourCompass.RING_IN) / 2 * unit
                parent.requestDisallowInterceptTouchEvent(true); to(e, false)
            }
            MotionEvent.ACTION_MOVE -> to(e, false)
            MotionEvent.ACTION_UP -> to(e, true)
            MotionEvent.ACTION_CANCEL -> back()
        }
        return true
    }

    private fun turn(by: Int): Boolean { put(ColourCompass.turned(get(), by), true); return true }
    private fun lighter(by: Int): Boolean { put(ColourCompass.lighter(now(), by), true); return true }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean = when (code) {
        KeyEvent.KEYCODE_DPAD_RIGHT -> turn(1)
        KeyEvent.KEYCODE_DPAD_LEFT -> turn(-1)
        KeyEvent.KEYCODE_DPAD_UP -> lighter(1)
        KeyEvent.KEYCODE_DPAD_DOWN -> lighter(-1)
        else -> super.onKeyDown(code, e)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        val said = now().said
        if (Build.VERSION.SDK_INT >= 30) info.stateDescription = said else info.text = said
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.colour_lighter, "lighter")); info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.colour_darker, "darker"))
    }
    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean = when (action) {
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> turn(1)
        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> turn(-1)
        R.id.colour_lighter -> lighter(1)
        R.id.colour_darker -> lighter(-1)
        else -> super.performAccessibilityAction(action, args)
    }
}

/** How much of one thing the colour has: nine flat fields from none to all of it, and the line of every range, with the compass's own circle on it. */
@SuppressLint("ViewConstructor")
class Ruler(context: Context, private val name: String, private val get: () -> Double, private val field: (Pick, Double) -> Int, private val overLine: Boolean,
            private val pick: () -> Pick, private val back: () -> Unit, private val put: (Double, Boolean) -> Unit) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Ui.dp(context, 10f)
    private var x0 = 0f; private var y0 = 0f
    private var sliding = false

    init { contentDescription = name; isFocusable = true }

    private val line: Float get() { words.typeface = Ui.sans; words.textSize = Ui.sp(context, 15f); return words.descent() - words.ascent() }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (line + Ui.dp(context, 50f)).roundToInt())

    private fun percent() = (get() * 100).roundToInt()

    override fun onDraw(c: Canvas) {
        val t = Ui.theme; val at = pick(); val r = Ui.rule(context).toFloat(); val l = knob; val wide = width - 2 * knob
        val top = line + Ui.dp(context, 4f); val tall = Ui.dp(context, 18f)
        words.color = t.text; words.textAlign = Paint.Align.LEFT; c.drawText(name.shown(), 0f, -words.ascent(), words)
        // on the same line as the name
        val foot = -words.ascent()
        words.typeface = android.graphics.Typeface.MONOSPACE; words.textSize = Ui.sp(context, 14f); words.textAlign = Paint.Align.RIGHT
        c.drawText(percent().toString(), width.toFloat(), foot, words)
        p.style = Paint.Style.FILL; p.isAntiAlias = false
        if (overLine) {
            // something to see through to
            p.color = HexColor.withAlpha(t.page, 0xff); c.drawRect(l, top, l + wide, top + tall, p)
            p.color = HexColor.withAlpha(t.text, 0xff); c.drawRect(l, top + tall / 2 - r, l + wide, top + tall / 2 + r, p)
        }
        for (i in 0 until FIELDS) { p.color = field(at, i / (FIELDS - 1.0)); c.drawRect((l + wide * i / FIELDS).roundToInt().toFloat(), top, (l + wide * (i + 1) / FIELDS).roundToInt().toFloat(), top + tall, p) }
        p.isAntiAlias = true
        val y = height - Ui.dp(context, 12f); val x = l + (wide * get().coerceIn(0.0, 1.0)).toFloat()
        p.color = t.text; c.drawRect(l, y - r / 2, l + wide, y + r / 2, p); c.drawRect(l, y - r, x, y + r, p)
        handle(c, x, y, knob, at.argb, p)
        if (isFocused) { p.color = t.link; c.drawRect(0f, height - r, width.toFloat(), height.toFloat(), p) }
    }

    private fun to(x: Float, done: Boolean) = put((((x - knob) / (width - 2 * knob)).coerceIn(0f, 1f) * 100).roundToInt() / 100.0, done)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { if (e.y < line) return false; x0 = e.x; y0 = e.y; sliding = false }
            MotionEvent.ACTION_MOVE -> {
                if (!sliding && abs(e.x - x0) > Ui.dp(context, 8f) && abs(e.x - x0) > abs(e.y - y0)) { sliding = true; parent.requestDisallowInterceptTouchEvent(true) }
                if (sliding) to(e.x, false)
            }
            MotionEvent.ACTION_UP -> to(e.x, true)
            MotionEvent.ACTION_CANCEL -> if (sliding) back()
        }
        return true
    }

    private fun nudge(by: Int): Boolean { put(((get() * 100).roundToInt() + 5 * by).coerceIn(0, 100) / 100.0, true); return true }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        @Suppress("DEPRECATION")
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0f, 100f, percent().toFloat())
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }
    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean = when (action) {
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> nudge(1)
        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> nudge(-1)
        else -> super.performAccessibilityAction(action, args)
    }
    override fun onKeyDown(code: Int, e: KeyEvent): Boolean = when (code) {
        KeyEvent.KEYCODE_DPAD_RIGHT -> nudge(1)
        KeyEvent.KEYCODE_DPAD_LEFT -> nudge(-1)
        else -> super.onKeyDown(code, e)
    }

    private companion object { const val FIELDS = 9 }
}

/** The colour it was and the colour it is now, side by side. Pressing the first goes back to it. */
@SuppressLint("ViewConstructor")
class WasNow(context: Context, private val was: Int, private val now: () -> Int, back: () -> Unit) : View(context) {
    private val p = Paint(); private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    init { contentDescription = "back to the colour it was"; isClickable = true; isFocusable = true; setOnClickListener { back() } }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), Parts.px(context, 48f))

    override fun onDraw(c: Canvas) {
        val t = Ui.theme; val r = Ui.rule(context).toFloat(); val w = width.toFloat(); val h = height.toFloat(); val mid = (w / 2).roundToInt().toFloat()
        val ink = HexColor.withAlpha(t.text, 0xff); val ground = HexColor.withAlpha(t.page, 0xff)
        fun half(l: Float, e: Float, colour: Int, said: String, down: Boolean) {
            val seen = if (down) ink else HexColor.withAlpha(HexColor.mix(ground, HexColor.withAlpha(colour, 0xff), HexColor.alpha(colour) / 255.0), 0xff)
            p.color = seen; c.drawRect(l, 0f, e, h, p)
            word.typeface = Ui.sansMedium; word.textSize = Ui.sp(context, 14f)
            val s = said.shown(); val most = (e - l - 6 * r) / word.measureText(s); if (most < 1f) word.textSize *= most
            word.color = if (Theme.contrast(seen, ground) >= Theme.contrast(seen, ink)) ground else ink
            c.drawText(s, (l + e) / 2, h / 2 - (word.ascent() + word.descent()) / 2, word)
        }
        half(0f, mid, was, "was", isPressed); half(mid, w, now(), "now", false)
        p.color = if (isFocused) t.link else ink
        c.drawRect(0f, 0f, w, r, p); c.drawRect(0f, h - r, w, h, p); c.drawRect(0f, 0f, r, h, p); c.drawRect(w - r, 0f, w, h, p)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        // now is what it is already: only the other half is a key
        if (e.actionMasked == MotionEvent.ACTION_DOWN && e.x > width / 2f) return false
        return super.onTouchEvent(e)
    }
    override fun dispatchSetPressed(pressed: Boolean) { super.dispatchSetPressed(pressed); invalidate() }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(info); info.className = "android.widget.Button" }
}

/** A key that is only a colour. */
@SuppressLint("ViewConstructor")
class ColourSquare(context: Context, private val colour: () -> Int, name: String, /** What it opens is out: its field is red, as on every key. */ private val open: () -> Boolean = { false }, act: () -> Unit) : View(context) {
    constructor(context: Context, colour: Int, name: String = "use ${HexColor.format(colour)}", act: () -> Unit) : this(context, { colour }, name, act = act)

    private val p = Paint()
    init { contentDescription = name; isClickable = true; isFocusable = true; setOnClickListener { act() } }
    override fun onMeasure(w: Int, h: Int) = Parts.px(context, 48f).let { setMeasuredDimension(it, it) }
    override fun onDraw(c: Canvas) {
        val t = Ui.theme; val r = Ui.rule(context).toFloat(); val s = Ui.dp(context, 26f); val l = ((width - s) / 2).roundToInt().toFloat()
        val out = open(); isSelected = out
        if (isPressed || out) { p.color = if (isPressed) HexColor.withAlpha(t.text, 0xff) else t.signal; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p) }
        p.color = if (isPressed) HexColor.withAlpha(t.page, 0xff) else if (out) t.onSignal else if (isFocused) t.link else HexColor.withAlpha(t.text, 0xff); c.drawRect(l, l, l + s, l + s, p)
        p.color = colour(); c.drawRect(l + r, l + r, l + s - r, l + s - r, p)
    }
    override fun dispatchSetPressed(pressed: Boolean) { super.dispatchSetPressed(pressed); invalidate() }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(info); info.className = "android.widget.Button" }
}
