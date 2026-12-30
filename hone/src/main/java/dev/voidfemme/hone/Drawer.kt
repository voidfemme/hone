package dev.voidfemme.hone

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.math.abs

/**
 * One of the keys at the front of a drawer. Its place never changes. Either it does something
 * ([act]), or it shows a part of the drawer ([section]).
 */
class Quick(val name: () -> String, val lit: () -> Boolean = { false }, val act: (() -> Unit)? = null, val section: (() -> List<View>)? = null,
            /** Its part takes the whole width of the page. */
            val wide: Boolean = false,
            /** The part shows from the view with this tag down. */
            val at: String? = null,
            /** It is one of two: the block with both stands under its name. */
            val halves: Halves? = null) {
    constructor(name: String, lit: () -> Boolean = { false }, act: (() -> Unit)? = null, section: (() -> List<View>)? = null, wide: Boolean = false, at: String? = null) : this({ name }, lit, act, section, wide, at)
    /** A switch: on or off, or one of two that have names of their own. */
    constructor(name: String, halves: Halves, act: () -> Unit) : this({ name }, act = act, halves = halves)
}

/** What a name on the rail pulls out: up to seven quick keys, in the rail's own rows, and which of them shows first. */
class Pulls(val name: String, val quick: List<Quick?>, val first: Int)

/**
 * The drawer. It slides out from under the rail in two pieces, one out of the other: the quick
 * keys, level with the names, and then what the chosen one shows. A pull has the keys follow the
 * finger; let go on one and it is done.
 */
@SuppressLint("ViewConstructor")
class Drawer(context: Context, private val tick: () -> Unit, private val changed: () -> Unit) : ViewGroup(context) {
    private val keysClip = Clip(context); private val bodyClip = Clip(context)
    private val keys = Keys(context)
    private val scroll = ScrollView(context)
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val paint = Paint()

    /** What is out, or being pulled out; null: nothing. */
    var shows: Pulls? = null
        private set
    /** All the way out, to stay. */
    var open = false
        private set
    private var section = -1
    private var aim = -1

    /** How far each piece is out: the keys in px, the rest as a part of its width, which can change. */
    private var keysOut = 0f; private var bodyOut = 0f
    /** What shows needs the page's whole width. */
    val wide get() = shows?.quick?.getOrNull(section)?.wide == true
    private var moving: ValueAnimator? = null

    var mirrored = false
        set(v) { if (v != field) { field = v; requestLayout() } }
    /** The rows of the names on the rail (this view's px): top of the first, and one's height. */
    var rowTop = 0; var rowHeight = 1
    var keysWidth = 1
    /** Covered by the keyboard at the bottom. */
    var covered = 0
        set(v) { if (v != field) { field = v; requestLayout() } }

    /** A window onto one piece: what is not out yet is cut off at its edge. It takes no touches of its own. */
    private class Clip(c: Context) : ViewGroup(c) {
        init { clipChildren = true }
        override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, h); for (i in 0 until childCount) getChildAt(i).measure(w, h) }
        override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { for (i in 0 until childCount) getChildAt(i).layout(0, 0, r - l, b - t) }
    }

    /** The front piece: the drawer's name, and the quick keys level with the names. */
    private inner class Keys(c: Context) : ViewGroup(c) {
        val title = Parts.words(c, "", 20f, heavy = true)
        val rows = ArrayList<WordKey?>()
        init { setWillNotDraw(false); isClickable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; Parts.oneLine(title, 20); addView(title) }

        fun fill(p: Pulls) {
            removeAllViews(); rows.clear(); addView(title); title.text = p.name.shown(); title.setTextColor(Ui.theme.text); title.typeface = Ui.display
            p.quick.forEachIndexed { i, q ->
                val k = q?.let {
                    if (it.halves != null) SplitKey(context, it.name(), it.name(), it.halves) { fire(i, stay = true) }
                    else WordKey(context, it.name(), it.name(), { if (it.section != null) open && section == i else it.lit() }, it.section != null) { fire(i, stay = true) }.oneLine()
                }
                rows.add(k); if (k != null) addView(k)
            }
        }
        override fun onMeasure(w: Int, h: Int) {
            setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
            val wide = MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY)
            title.measure(MeasureSpec.makeMeasureSpec(maxOf(0, measuredWidth - 2 * Parts.px(context, 12f)), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Parts.px(context, 40f), MeasureSpec.EXACTLY))
            for (k in rows) k?.measure(wide, MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY))
        }
        override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val m = Parts.px(context, 12f)
            title.layout(m, 2 * m, r - l - m, 2 * m + title.measuredHeight)
            rows.forEachIndexed { i, k -> k?.layout(0, rowTop + i * rowHeight, r - l, rowTop + (i + 1) * rowHeight) }
        }
        override fun onDraw(c: Canvas) {
            c.drawColor(Ui.theme.surface)
            paint.color = Ui.theme.text
            val h = Ui.heavy(context).toFloat()
            if (mirrored) c.drawRect(0f, 0f, h / 2, height.toFloat(), paint) else c.drawRect(width - h / 2, 0f, width.toFloat(), height.toFloat(), paint)
        }
    }

    /** The far edge of the drawer is a bar. */
    private inner class Edge(c: Context) : android.widget.FrameLayout(c) {
        init { setWillNotDraw(false); isClickable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(c: Canvas) {
            c.drawColor(Ui.theme.surface); paint.color = Ui.theme.text
            val h = Ui.heavy(context).toFloat()
            if (mirrored) c.drawRect(0f, 0f, h, height.toFloat(), paint) else c.drawRect(width - h, 0f, width.toFloat(), height.toFloat(), paint)
        }
    }
    private val edge = Edge(context)
    private val cross = CloseKey(context) { close() }

    init {
        scroll.addView(body, LayoutParams(-1, -2))
        val m = Parts.px(context, 24f); body.setPadding(m, 0, m, m)
        scroll.isFillViewport = true
        // the cross has a line of its own over the rest, which slides under nothing
        val s = Parts.px(context, 48f); val h = Ui.heavy(context)
        edge.addView(scroll, android.widget.FrameLayout.LayoutParams(-1, -1).apply { topMargin = s })
        edge.addView(cross, android.widget.FrameLayout.LayoutParams(s, s, android.view.Gravity.TOP or android.view.Gravity.RIGHT).apply { rightMargin = h })
        bodyClip.addView(edge); keysClip.addView(keys)
        addView(bodyClip); addView(keysClip)
        visibility = GONE
    }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w); val height = MeasureSpec.getSize(h)
        setMeasuredDimension(width, height)
        val tall = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        keysClip.measure(MeasureSpec.makeMeasureSpec(keysWidth, MeasureSpec.EXACTLY), tall)
        bodyClip.measure(MeasureSpec.makeMeasureSpec(maxOf(0, width - keysWidth), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(maxOf(0, height - covered), MeasureSpec.EXACTLY))
    }

    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l; val h = b - t
        if (mirrored) { keysClip.layout(w - keysWidth, 0, w, h); bodyClip.layout(0, 0, w - keysWidth, h - covered) }
        else { keysClip.layout(0, 0, keysWidth, h); bodyClip.layout(keysWidth, 0, w, h - covered) }
        slide()
    }

    private val bodyWidth get() = maxOf(0, width - keysWidth)
    private fun slide() {
        val s = if (mirrored) 1 else -1
        keys.translationX = s * (keysWidth - keysOut)
        edge.translationX = s * bodyWidth * (1 - bodyOut)
        bodyClip.visibility = if (bodyOut > 0f) VISIBLE else INVISIBLE
    }

    /** Moves both pieces to where they rest. A touch can catch it anywhere; with animation off in Android it is there at once. */
    private fun glide(keysTo: Float, bodyTo: Float, then: () -> Unit = {}) {
        moving?.cancel(); moving = null
        val k0 = keysOut; val b0 = bodyOut
        fun at(f: Float) { keysOut = k0 + (keysTo - k0) * f; bodyOut = b0 + (bodyTo - b0) * f; slide() }
        if (!ValueAnimator.areAnimatorsEnabled() || !isLaidOut || width == 0) {
            // not laid out yet (its first time out): it is there once it is
            at(1f); if (keysTo > 0f && width == 0) post { keysOut = keysWidth.toFloat(); bodyOut = if (open) 1f else 0f; slide() }
            then(); return
        }
        moving = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 140; interpolator = DecelerateInterpolator()
            var stopped = false
            addUpdateListener { at(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(a: android.animation.Animator) { stopped = true }
                override fun onAnimationEnd(a: android.animation.Animator) { if (!stopped) { moving = null; then() } }
            })
            start()
        }
    }

    // ---------------------------------------------------------------- by a press

    fun toggle(p: Pulls) = if (open && shows === p) close() else show(p, p.first)

    /** Out, showing [p]'s part [i]. */
    fun show(p: Pulls, i: Int) {
        take(p); open = true
        val was = wide
        fill(i)
        if (wide != was) parent?.requestLayout()
        visibility = VISIBLE
        glide(keysWidth.toFloat(), 1f)
        changed()
    }

    fun close() {
        if (shows == null) return
        findFocus()?.clearFocus()
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
        open = false; aimAt(-1)
        glide(0f, 0f) { visibility = GONE; body.removeAllViews(); section = -1; shows = null; changed() }
        changed()
    }

    private fun take(p: Pulls) { if (shows !== p) { shows = p; section = -1; keys.fill(p); requestLayout() } }

    private fun fill(i: Int) {
        findFocus()?.clearFocus()
        section = i
        body.removeAllViews()
        shows?.quick?.getOrNull(i)?.section?.invoke()?.forEach { body.addView(it, if (wide && (it is MapView || it is Browser<*>)) LinearLayout.LayoutParams(-1, 0, 1f) else LinearLayout.LayoutParams(-1, -2)) }
        scroll.scrollTo(0, 0)
        shows?.quick?.getOrNull(i)?.at?.let { tag -> scroll.post { body.findViewWithTag<View>(tag)?.let { if (it !== body.getChildAt(0)) scroll.scrollTo(0, it.top) } } }
        follow()
    }

    /** The part that shows made again: the things in it have changed. */
    fun remake() { if (open && section >= 0) { val y = scroll.scrollY; fill(section); scroll.post { scroll.scrollTo(0, y) } } }

    private fun fire(i: Int, stay: Boolean) {
        val q = shows?.quick?.getOrNull(i) ?: return close()
        if (q.section != null) { val p = shows!!; if (!open || section != i) show(p, i) }
        else { q.act?.invoke(); if (!stay && !open) close(); keys.fill(shows ?: return); keys.requestLayout(); follow() }
    }

    // ---------------------------------------------------------------- by a pull

    private var pulledFromOpen = false

    /** The keys come out [out] px with the finger, which is at [y] (this view's px). */
    fun pull(p: Pulls, out: Float, y: Float) {
        if (moving != null) { moving?.cancel(); moving = null }
        if (aim == -1 && visibility != VISIBLE) visibility = VISIBLE
        if (shows !== p) { if (open) { open = false; bodyOut = 0f; body.removeAllViews() }; take(p) }
        if (!open) { keysOut = out.coerceIn(0f, keysWidth.toFloat()); bodyOut = 0f; slide() }
        val row = Math.floorDiv((y - rowTop).toInt(), rowHeight)
        aimAt(if (out < keysWidth / 2f || p.quick.getOrNull(row) == null) -1 else row)
    }

    private fun aimAt(i: Int) {
        if (i == aim) return
        keys.rows.getOrNull(aim)?.aimed = false
        aim = i
        keys.rows.getOrNull(i)?.aimed = true
        if (i >= 0) tick()
    }

    /** The finger let go: the key it is on, or nothing. */
    fun letGo() {
        val i = aim
        aimAt(-1)
        if (i < 0) { if (!open) close() } else fire(i, stay = false)
    }

    fun pullCancelled() { aimAt(-1); if (!open) close() }

    /** Something changed: every part that shows a value shows it as it is now. */
    fun follow() {
        fun walk(v: View) { if (v is Follows) v.follow(); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        if (visibility == VISIBLE) walk(this)
        invalidate(); keys.invalidate(); edge.invalidate()
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); moving?.cancel(); moving = null }
}

/** A name on the rail. Pressed, its drawer opens or closes; pulled toward the page, the drawer's keys come with it. */
@SuppressLint("ViewConstructor")
class NameKey(context: Context, val pulls: Pulls, private val drawer: Drawer, private val outward: () -> Int) :
    WordKey(context, pulls.name, pulls.name, { drawer.open && drawer.shows === pulls }, act = { drawer.toggle(pulls) }) {
    private var x0 = 0f; private var y0 = 0f
    private var pulling = false

    init { oneLine(); opening() }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; pulling = false; isPressed = true }
            MotionEvent.ACTION_MOVE -> {
                val out = (e.x - x0) * outward()
                if (!pulling && out > Ui.dp(context, 8f) && out > abs(e.y - y0)) { pulling = true; isPressed = false }
                if (pulling) drawer.pull(pulls, out, e.y + top - drawer.top)
            }
            MotionEvent.ACTION_UP -> {
                isPressed = false
                if (pulling) drawer.letGo() else if (e.x >= 0 && e.x < width && e.y >= 0 && e.y < height) performClick()
            }
            MotionEvent.ACTION_CANCEL -> { isPressed = false; if (pulling) drawer.pullCancelled() }
        }
        return true
    }
}
