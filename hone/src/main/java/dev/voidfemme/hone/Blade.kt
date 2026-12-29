package dev.voidfemme.hone

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView

/** One key of a blade: it does something, or ([part]) opens a part of the blade under the keys. */
class BladeKey(val word: String, val part: (() -> List<View>)? = null, val view: (() -> View)? = null)

/**
 * A bar that slides out of the rail to the line of whatever is selected, with the keys for it. It
 * lies over the page and lets touches beside it through. It never covers what it is for, unless
 * there is no room above or below.
 */
@SuppressLint("ViewConstructor")
class Blade(context: Context, private val changed: () -> Unit, private val away: () -> Unit) : ViewGroup(context) {
    /** What it is out for: the same thing keeps the same keys. Null: it is in. */
    var kind: Any? = null
        private set
    /** Which part is open under the keys. */
    var openPart: String? = null
        private set
    private var about: Any? = null
    /** What went in just now, and its open part: out again at once for the same, it is as it was. */
    private var left: Pair<Any, String?>? = null
    private var leftAt = 0L
    private var keys: List<BladeKey> = emptyList()
    private val row = LinearLayout(context)
    private val rowScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    /** The keys, which slide along when there are many, and the cross, which never does. */
    private val top = LinearLayout(context).apply {
        addView(rowScroll, LinearLayout.LayoutParams(0, -2, 1f))
        addView(CloseKey(context) { leaveField(); away() }, LinearLayout.LayoutParams(Parts.px(context, 48f), Parts.px(context, 48f)))
    }
    private val part = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; val m = Parts.px(context, 12f); setPadding(m, 0, m, m) }
    private val partScroll = object : ScrollView(context) {
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(this@Blade.measuredHeight * 2 / 5, MeasureSpec.AT_MOST))
    }.apply { addView(part) }
    private val paint = Paint()
    private val panel = object : LinearLayout(context) {
        init { setWillNotDraw(false); orientation = VERTICAL; isClickable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun dispatchDraw(c: Canvas) {
            super.dispatchDraw(c)
            val r = Ui.rule(context).toFloat(); val h = 2 * r; val w = width.toFloat(); val b = height.toFloat()
            paint.color = Ui.theme.text
            c.drawRect(0f, 0f, w, r, paint); c.drawRect(0f, b - r, w, b, paint)
            if (mirrored) c.drawRect(0f, 0f, h, b, paint) else c.drawRect(w - h, 0f, w, b, paint)
        }
    }
    var mirrored = false
        set(v) { if (v != field) { field = v; requestLayout() } }
    /** Covered by the keyboard at the bottom. */
    var covered = 0
        set(v) { if (v != field) { field = v; set() } }
    private var anchor = RectF()
    private var above = false
    private var out = 0f
    private var moving: ValueAnimator? = null

    init { clipChildren = true; panel.addView(top); panel.addView(partScroll); addView(panel); panel.visibility = GONE; partScroll.visibility = GONE }

    /** Out for [kind], about [about] (something else of the same kind: the open part is made again). */
    fun show(kind: Any, about: Any?, above: Boolean, keys: () -> List<BladeKey>) {
        this.above = above
        if (kind != this.kind) {
            this.kind = kind; this.about = about; openPart = left?.takeIf { it.first == kind && android.os.SystemClock.uptimeMillis() - leftAt < 300 }?.second
            this.keys = keys(); row.removeAllViews(); rowScroll.scrollTo(0, 0)
            for (k in this.keys) row.addView(k.view?.invoke() ?: WordKey(context, k.word, k.word, { openPart == k.word }) { open(if (openPart == k.word) null else k.word) }.opening())
            fill(); slide(1f)
        } else if (about != this.about) { this.about = about; fill(); if (out < 1f && moving == null) slide(1f) }
        panel.visibility = VISIBLE
        follow()
    }

    /** Typing in it is over, and the keyboard goes. */
    private fun leaveField() {
        val f = panel.findFocus() ?: return
        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0); f.clearFocus()
    }

    fun hide() { if (kind != null) { left = kind!! to openPart; leftAt = android.os.SystemClock.uptimeMillis(); kind = null; openPart = null; slide(0f) } }

    fun open(p: String?) { openPart = p; fill(); follow(); changed() }
    /** The open part made again. */
    fun fill() {
        part.findFocus()?.clearFocus()
        part.removeAllViews()
        val made = keys.firstOrNull { it.word == openPart }?.part?.invoke().orEmpty()
        for (v in made) part.addView(v, LinearLayout.LayoutParams(-1, -2))
        partScroll.visibility = if (made.isEmpty()) GONE else VISIBLE
        partScroll.scrollTo(0, 0)
    }

    /** What it is for is at [r] (this view's px). */
    fun at(r: RectF) { if (r != anchor) { anchor.set(r); set() } }

    private fun set() {
        val gap = Ui.dp(context, 12f); val h = panel.height.toFloat(); val room = height - covered
        val under = anchor.bottom + gap; val over = anchor.top - gap - h
        val y = if (above) (if (over >= 0) over else under) else (if (under + h <= room) under else over)
        panel.translationY = y.coerceIn(0f, maxOf(0f, room - h))
        val w = panel.width.toFloat()
        panel.translationX = if (mirrored) w * (1 - out) else -w * (1 - out)
    }

    private fun slide(to: Float) {
        moving?.cancel(); moving = null
        val a = out
        fun done() { if (to == 0f) { panel.visibility = GONE; row.removeAllViews(); part.removeAllViews(); keys = emptyList(); about = null } }
        if (!ValueAnimator.areAnimatorsEnabled()) { out = to; set(); return done() }
        moving = ValueAnimator.ofFloat(a, to).apply {
            duration = 140; interpolator = DecelerateInterpolator()
            var stopped = false
            addUpdateListener { out = it.animatedValue as Float; set() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(x: android.animation.Animator) { stopped = true }
                override fun onAnimationEnd(x: android.animation.Animator) { if (!stopped) { moving = null; done() } }
            })
            start()
        }
    }

    fun follow() {
        fun walk(v: View) { if (v is Follows) v.follow(); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        if (kind == null) return
        panel.setBackgroundColor(dev.voidfemme.hone.core.HexColor.withAlpha(Ui.theme.surface, 0xff)); walk(panel); panel.invalidate()
    }

    /** Keys that would run under the cross by a little stand closer together, so the last one is all there; more than that slides. */
    private fun closer(room: Int) {
        val words = (0 until row.childCount).map { row.getChildAt(it) }.filterIsInstance<WordKey>()
        if (words.size < row.childCount) return
        val least = Parts.px(context, 48f)
        fun wide(pad: Int) = words.sumOf { maxOf(least, kotlin.math.ceil(it.paint.measureText(it.text.toString())).toInt() + 2 * pad) }
        val pads = (12 downTo 6).map { Parts.px(context, it.toFloat()) }; val pad = pads.firstOrNull { wide(it) <= room } ?: pads.first()
        for (k in words) if (k.paddingLeft != pad) k.setPadding(pad, 0, pad, 0)
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
        val room = measuredWidth
        closer(room - Parts.px(context, 48f) - Ui.heavy(context))
        rowScroll.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
        val keysWide = rowScroll.measuredWidth + Parts.px(context, 48f)
        // with a part open it is wide enough for that; otherwise as wide as its keys
        val wide = if (partScroll.visibility == VISIBLE) maxOf(keysWide, minOf(room, Parts.px(context, 440f))) else keysWide
        panel.measure(MeasureSpec.makeMeasureSpec(minOf(room, wide + Ui.heavy(context)), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.AT_MOST))
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = panel.measuredWidth; val x = if (mirrored) r - l - w else 0
        panel.layout(x, 0, x + w, panel.measuredHeight); set()
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); moving?.cancel(); moving = null }
}
