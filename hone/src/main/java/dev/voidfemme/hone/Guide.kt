package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.tutorial.Lesson
import dev.voidfemme.hone.core.apparatus.tutorial.Mark
import dev.voidfemme.hone.core.apparatus.tutorial.Sketch
import dev.voidfemme.hone.core.apparatus.tutorial.Stamp

/**
 * What to do next in a lesson or a construction: a card over the page's lower edge, or its upper
 * one. The page under it never moves or changes size. The instruments lie over it, and touches
 * beside it go through.
 */
@SuppressLint("ViewConstructor")
class Guide(context: Context, private val page: HonePage, private val changed: () -> Unit) : ViewGroup(context) {
    private val card = object : LinearLayout(context) {
        private val p = Paint()
        init { setWillNotDraw(false); isClickable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(c: Canvas) {
            c.drawColor(HexColor.withAlpha(Ui.theme.surface, 0xff)); p.color = Ui.theme.text
            val h = Ui.heavy(context).toFloat()
            // beside it there is page: it has edges there too
            if (width < this@Guide.width) { c.drawRect(0f, 0f, h / 2, height.toFloat(), p); c.drawRect(width - h / 2, 0f, width.toFloat(), height.toFloat(), p) }
            if (atTop) c.drawRect(0f, height - h, width.toFloat(), height.toFloat(), p) else c.drawRect(0f, 0f, width.toFloat(), h, p)
        }
    }
    private val picture = Figure(context)
    private val words = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    /** It lies along the page's upper edge. */
    private var atTop = false
    /** Only its first line and its keys. */
    private var small = false
    private var shown: List<Any?>? = null

    /** What it covers, in this view's px; empty when it is not there. */
    val covers: RectF get() = if (card.visibility == VISIBLE) RectF(card.left.toFloat(), card.top.toFloat(), card.right.toFloat(), card.bottom.toFloat()) else RectF()

    init {
        val m = Parts.px(context, 12f)
        card.setPadding(m, m + Ui.heavy(context), m, m)
        card.addView(picture, LinearLayout.LayoutParams(Parts.px(context, 104f), Parts.px(context, 104f)).apply { marginEnd = m })
        card.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(CloseKey(context, "leave the lesson") { if (page.chapter != null) page.endChapter() else page.endPractice(); update(); changed() },
            LinearLayout.LayoutParams(Parts.px(context, 48f), Parts.px(context, 48f)))
        addView(card); card.visibility = GONE
    }

    /** Reads the lesson again, and shows it as it is now. */
    fun update() {
        val c = page.chapter; val l = page.practice
        val now = listOf(c, c?.at, c?.said, c?.missing, l, l?.at, l?.said, l?.reading, atTop, small, page.snapping, Ui.theme)
        if (now == shown) return
        shown = now
        card.visibility = if (c == null && l == null) GONE else VISIBLE
        words.removeAllViews()
        if (c != null) construction(c) else if (l != null) lesson(l)
        picture.visibility = if (small) GONE else VISIBLE
        requestLayout(); card.invalidate()
    }

    private fun key(word: String, name: String = word, act: () -> Unit) = WordKey(context, word, name) { act(); update(); changed() }
    private fun places() = listOf(key(if (small) "more" else "less", if (small) "show the whole step" else "show less of the step") { small = !small },
        key(if (atTop) "to the bottom" else "to the top") { atTop = !atTop })

    private fun line(title: String, at: Int, of: Int) = words.addView(Parts.words(context, if (at < of) "$title  ·  ${at + 1} of $of" else "$title  ·  done", 13f, quiet = true))

    /** The step's name and what to do, read out as they change. */
    private fun say(title: String, what: String, said: String?, extra: String? = null) {
        words.addView(Parts.words(context, title.shown(), 20f, heavy = true).apply { accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE })
        if (small) return
        words.addView(Parts.words(context, what))
        if (extra != null) words.addView(Parts.words(context, extra, 13f, quiet = true))
        if (said != null) words.addView(Told(context, said))
    }

    private fun keys(vararg k: List<View>) = words.addView(Parts.keys(context, k.flatMap { it }), LinearLayout.LayoutParams(-1, -2).apply { marginStart = -Parts.px(context, 12f) })

    private fun construction(c: Construction) {
        val s = c.step
        line(c.title, c.at, c.steps.size)
        if (s != null) say(s.title, s.hint, c.said) else say("Done", c.finish, null)
        if (s != null && !page.snapping) words.addView(Told(context, "Settling is off, and these steps count on it."))
        val off = if (s != null) c.missing else emptyList()
        if (off.isNotEmpty()) words.addView(Told(context, "These steps count on something that is off: ${off.joinToString(", ") { it.label }}."))
        keys(if (off.isNotEmpty()) listOf(key("turn it on") { off.forEach { page.set(it.key, "on") } }) else emptyList(), if (s != null && !page.snapping) listOf(key("turn settling on") { page.snapping = true }) else emptyList(),
            listOfNotNull(if (s == null) c.next?.let { n -> key("next: ${n.title}", "next: ${n.title}") { page.startChapter(n.id) } } else null,
                key(if (s == null) "do it again" else "start over", "start over") { c.startOver() }),
            places())
        picture.show(c.sketch, c.at)
    }

    private fun lesson(l: LessonRun) {
        val s = l.step
        line(l.lesson.title, l.at, l.steps.size)
        if (s != null) say(s.title, OURS[s.id] ?: s.hint, l.said, l.reading)
        else say("Done", l.lesson.finish ?: "That is all of it. Any step can be done again.", null, l.reading)
        keys(listOfNotNull(if (s == null) l.next?.let { n -> key("next: ${n.title}") { page.startPractice(n.id) } } else null,
            if (l.at > 0) key("step back", "the step before") { l.go(l.at - 1) } else null, if (s != null) key("skip", "skip this step") { l.go(l.at + 1) } else null),
            places())
        picture.show(l.lesson.stamp, s == null)
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
        card.measure(MeasureSpec.makeMeasureSpec(minOf(measuredWidth, Parts.px(context, 720f)), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.AT_MOST))
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val x = (r - l - card.measuredWidth) / 2; val y = if (atTop) 0 else b - t - card.measuredHeight
        card.layout(x, y, x + card.measuredWidth, y + card.measuredHeight)
    }

    /** What went wrong, beside a red bar. */
    @SuppressLint("AppCompatCustomView", "ViewConstructor")
    private class Told(c: Context, s: String) : android.widget.TextView(c) {
        private val p = Paint()
        init {
            text = s; textSize = 15f; typeface = Ui.sansMedium; setTextColor(Ui.theme.text)
            val m = Parts.px(c, 12f); setPadding(m, m / 3, 0, m / 3); accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        }
        override fun onDraw(c: Canvas) { super.onDraw(c); p.color = Ui.theme.signal; c.drawRect(0f, 0f, Ui.heavy(context).toFloat(), height.toFloat(), p) }
    }

    companion object {
        /** The lessons' own words where they speak of places that have another name here. */
        private val OURS = mapOf(
            "first.unfold" to "Drag the red dot off the rail onto the page.",
            "first.flick" to "Take the apparatus out, then flick the red dot toward its place on the rail: it flies home.",
            "pivots.place" to "Drag two pivots onto the page. They come from the rail, just under the apparatus.",
            "straight.place" to "Drag two pivots from the rail onto the page. Leave about three fingers between them.")
    }
}

/** The figure of a construction: what is drawn, black; this step, red and heavier; what comes, a thin dashed line. Or a lesson's mark. */
class Figure(context: Context) : View(context) {
    private var sketch: Sketch? = null
    private var at = 0
    private var stamp: Stamp? = null
    private var full = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun show(s: Sketch?, step: Int) { sketch = s; at = step; stamp = null; invalidate() }
    fun show(s: Stamp, done: Boolean) { stamp = s; full = done; sketch = null; invalidate() }

    override fun onDraw(c: Canvas) {
        val t = Ui.theme; val r = Ui.rule(context).toFloat()
        stamp?.let { s ->
            val cx = width / 2f; val cy = height / 2f; val u = minOf(width, height) * 0.36f
            p.color = t.text; p.strokeWidth = 2 * r; p.pathEffect = null; p.style = if (full) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
            when (s) {
                Stamp.DOT -> c.drawCircle(cx, cy, u * 0.6f, p)
                Stamp.RING -> { p.style = Paint.Style.STROKE; p.strokeWidth = if (full) u * 0.4f else 2 * r; c.drawCircle(cx, cy, u * 0.8f, p) }
                Stamp.BAR -> c.drawRect(cx - u, cy - u * 0.2f, cx + u, cy + u * 0.2f, p)
                Stamp.SQUARE -> c.drawRect(cx - u, cy - u, cx + u, cy + u, p)
                Stamp.TRIANGLE -> { path.rewind(); path.moveTo(cx, cy - u); path.lineTo(cx + u, cy + u * 0.8f); path.lineTo(cx - u, cy + u * 0.8f); path.close(); c.drawPath(path, p) }
            }
            return
        }
        val s = sketch ?: return
        val b = RectF()
        fun take(v: Vec2, by: Float = 0f) { if (b.isEmpty && b.left == 0f && b.right == 0f) b.set(v.x - by - 1e-4f, v.y - by - 1e-4f, v.x + by + 1e-4f, v.y + by + 1e-4f) else b.union(RectF(v.x - by - 1e-4f, v.y - by - 1e-4f, v.x + by + 1e-4f, v.y + by + 1e-4f)) }
        for (m in s.marks) when (m) { is Mark.Circle -> take(m.c, m.r); is Mark.Line -> { take(m.a); take(m.b) }; is Mark.Dot -> take(m.at) }
        val pad = 6 * r; val k = minOf((width - 2 * pad) / b.width(), (height - 2 * pad) / b.height())
        fun x(v: Vec2) = width / 2f + (v.x - b.centerX()) * k
        fun y(v: Vec2) = height / 2f + (v.y - b.centerY()) * k
        if (at >= (s.marks.maxOfOrNull { it.step } ?: 0) + 1 && s.shape.size > 2) {
            path.rewind(); s.shape.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(v), y(v)) else path.lineTo(x(v), y(v)) }; path.close()
            p.style = Paint.Style.FILL; p.color = HexColor.withAlpha(t.selection, 0xff); c.drawPath(path, p)
        }
        // what comes first, then what is there, then this step on top
        for (m in s.marks.sortedBy { if (it.step > at) 0 else if (it.step < at) 1 else 2 }) {
            p.style = Paint.Style.STROKE
            p.color = if (m.step == at) t.signal else if (m.step < at) t.text else t.labels
            p.strokeWidth = if (m.step == at) 3 * r else if (m.step < at) 1.5f * r else r
            p.pathEffect = if (m.step > at) android.graphics.DashPathEffect(floatArrayOf(3 * r, 3 * r), 0f) else null
            when (m) {
                is Mark.Circle -> c.drawCircle(x(m.c), y(m.c), m.r * k, p)
                is Mark.Line -> c.drawLine(x(m.a), y(m.a), x(m.b), y(m.b), p)
                is Mark.Dot -> if (m.step <= at) { p.style = Paint.Style.FILL; c.drawCircle(x(m.at), y(m.at), (if (m.step == at) 4 else 2) * r, p) }
            }
        }
        p.pathEffect = null
    }
}

/** A lesson in a list: its figure or mark, its name, and how far along it is. */
@SuppressLint("ViewConstructor")
class LessonRow(context: Context, lesson: Lesson, done: Int, act: () -> Unit) : LinearLayout(context) {
    init {
        gravity = android.view.Gravity.CENTER_VERTICAL
        val all = lesson.steps.size
        val fig = Figure(context).apply { val s = lesson.sketch; if (s != null) show(s, if (done >= all) all else done) else show(lesson.stamp, done >= all) }
        addView(fig, LayoutParams(Parts.px(context, 56f), Parts.px(context, 56f)))
        addView(PageRow(context, lesson.title.shown(), if (done == 0) "$all steps" else if (done >= all) "done" else "$done of $all steps done", "lesson: ${lesson.title}", act), LayoutParams(0, -2, 1f))
    }
}
