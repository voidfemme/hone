package dev.voidfemme.hone

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import android.view.View
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.tutorial.About
import dev.voidfemme.hone.core.apparatus.tutorial.Drawing
import dev.voidfemme.hone.core.apparatus.tutorial.Passage
import dev.voidfemme.hone.core.apparatus.tutorial.Passages
import kotlin.math.abs
import kotlin.math.hypot

/**
 * What Euclid says of the figure, on the page beside the part it is about. It fades in when its
 * line is drawn, out when that is undone, and goes with the drawing when the page moves. It is
 * only shown: it takes no touch, and is never part of the document.
 */
class FigureWords(context: Context, private val page: HonePage) : View(context) {
    /** Where the page is, and what lies over it, in this view's px. */
    var area: () -> RectF = { RectF() }
    var covered: () -> List<RectF> = { emptyList() }

    private inner class Said(val id: String, val letter: Boolean, val layout: StaticLayout) {
        var anchor = Vec2.Zero
        /** Its top left corner, from the anchor, px. */
        var dx = 0f; var dy = 0f
        var since = 0L
        var going = false
        val w = (0 until layout.lineCount).maxOf { layout.getLineWidth(it) }; val h = layout.height.toFloat()
        val box get() = RectF(anchor.x * d + dx, anchor.y * d + dy, anchor.x * d + dx + w, anchor.y * d + dy + h)
        fun alpha(now: Long): Float { if (!ValueAnimator.areAnimatorsEnabled()) return if (going) 0f else 1f
            val f = ((now - since) / (if (going) OUT else IN).toFloat()).coerceIn(0f, 1f); return if (going) 1 - f else f }
    }
    private val said = ArrayList<Said>()
    private val d = resources.displayMetrics.density
    private var styled: Theme? = null

    /** The passages on the page now, each where it is (this view's px). */
    val shown: Map<String, RectF> get() = said.filter { !it.going }.associate { it.id to it.box }

    /** The names of points, set like the letters on the figure. */
    private class Name : MetricAffectingSpan() {
        override fun updateDrawState(p: TextPaint) { p.typeface = Ui.display }
        override fun updateMeasureState(p: TextPaint) { p.typeface = Ui.display }
    }

    private fun set(p: Passage, width: Float): StaticLayout {
        val letter = p.about is About.Point
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { textSize = Ui.sp(context, if (letter) 20f else 14f); typeface = if (letter) Ui.display else Ui.sans; color = Ui.theme.text }
        val s = SpannableString(p.text)
        if (!letter) {
            val words = Regex("\\S+").findAll(p.text).toList()
            words.forEachIndexed { i, w -> if (Passages.names(w.value, words.getOrNull(i + 1)?.value)) s.setSpan(Name(), w.range.first, w.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }
        return StaticLayout.Builder.obtain(s, 0, s.length, paint, (width * d).toInt()).setLineSpacing(0f, 1.15f).setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).build()
    }

    private fun anchorOf(a: About): Vec2 = when (a) {
        is About.Point -> a.at
        is About.Circle -> a.c
        is About.Line -> (a.a + a.b) * 0.5f
        is About.Figure -> a.points.values.let { v -> if (v.isEmpty()) Vec2.Zero else v.reduce { x, y -> x + y } / v.size.toFloat() }
    }

    /** Reads them again: called when they come and go, and when the page moves. */
    fun update() {
        val c = page.chapter
        val now = c?.passages.orEmpty()
        if (now.isEmpty() && said.isEmpty()) return
        if (styled !== Ui.theme) { styled = Ui.theme; said.clear() }
        val t = System.nanoTime() / 1_000_000
        for (s in said) if (!s.going && now.none { it.id == s.id }) { s.going = true; s.since = t }
        val drawn = c?.drawn
        for (p in now) {
            val old = said.firstOrNull { it.id == p.id && !it.going }
            if (old != null) { old.anchor = anchorOf(p.about); continue }
            if (drawn == null) continue
            place(p, drawn)?.let { it.since = t; said.add(it) }
        }
        val told = now.joinToString(" ") { it.text }.takeIf { it.isNotEmpty() }
        if (contentDescription?.toString() != told) contentDescription = told
        invalidate()
    }

    // ---------------------------------------------------------------- where they go

    private fun place(p: Passage, drawn: Drawing): Said? {
        val room = area().apply { inset(8 * d, 8 * d) }
        val anchor = anchorOf(p.about)
        val over = covered() + said.filter { !it.going }.map { it.box }
        val writing = page.shownWords.filter { page.document.wordByKey(it.key) is DocWord }.map { w -> RectF(w.box).apply { offset(area().left, area().top) } }
        val points = page.chapter?.passages.orEmpty().mapNotNull { (it.about as? About.Point)?.at }
        val gap = 6 * d
        fun cost(r: RectF): Float {
            val g = RectF(r).apply { inset(-gap, -gap) }
            var n = 0f
            if (r.left < room.left || r.top < room.top || r.right > room.right || r.bottom > room.bottom) n += 4000f
            for (o in over) if (RectF.intersects(o, g)) n += 2000f
            for (o in writing) if (RectF.intersects(o, g)) n += 400f
            for (o in drawn.circles) if (cuts(g, o.c * d, o.r * d)) n += 700f
            for (o in drawn.lines) if (cuts(g, o.a * d, o.b * d)) n += 700f
            for (o in points) if (g.contains(o.x * d, o.y * d)) n += 700f
            return n
        }
        val letter = p.about is About.Point
        var best: Said? = null; var least = Float.MAX_VALUE
        fun offer(s: Said, x: Float, y: Float) {
            val r = RectF(x, y, x + s.w, y + s.h)
            val n = cost(r) + far(r, p.about) / d * (if (letter) 4f else 0.6f)
            if (n < least) { least = n; s.anchor = anchor; s.dx = x - anchor.x * d; s.dy = y - anchor.y * d; best = s }
        }
        if (letter) {
            val s = Said(p.id, true, set(p, 60f))
            for (k in 0 until 16) for (out in floatArrayOf(16f, 24f, 34f)) {
                val v = Vec2.fromAngle((k * Math.PI / 8).toFloat()) * (out * d)
                offer(s, anchor.x * d + v.x - s.w / 2, anchor.y * d + v.y - s.h / 2)
            }
            return best
        }
        for (wide in floatArrayOf(260f, 200f, 150f)) {
            val s = Said(p.id, false, set(p, wide))
            var y = room.top
            while (y + s.h <= room.bottom) { var x = room.left; while (x + s.w <= room.right) { offer(s, x, y); x += STEP * d }; y += STEP * d }
        }
        // nowhere clear of other words and of what lies over the page: it waits until there is
        return best.takeIf { least < 2000f }
    }

    /** How far [r] is from what it is about, px. */
    private fun far(r: RectF, a: About): Float {
        fun near(v: Vec2) = hypot(maxOf(r.left - v.x, 0f, v.x - r.right), maxOf(r.top - v.y, 0f, v.y - r.bottom))
        return when (a) {
            is About.Point -> near(a.at * d)
            is About.Circle -> { val n = near(a.c * d); if (n == 0f) a.r * d else abs(n - a.r * d) }
            is About.Line -> (0..10).minOf { near(a.a.lerp(a.b, it / 10f) * d) }
            is About.Figure -> near(anchorOf(a) * d)
        }
    }

    private fun cuts(r: RectF, c: Vec2, radius: Float): Boolean {
        val nx = maxOf(r.left - c.x, 0f, c.x - r.right); val ny = maxOf(r.top - c.y, 0f, c.y - r.bottom)
        val fx = maxOf(abs(r.left - c.x), abs(r.right - c.x)); val fy = maxOf(abs(r.top - c.y), abs(r.bottom - c.y))
        return radius in hypot(nx, ny)..hypot(fx, fy)
    }

    /** Whether the line from [a] to [b] goes through [r]. */
    private fun cuts(r: RectF, a: Vec2, b: Vec2): Boolean {
        var t0 = 0f; var t1 = 1f; val v = b - a
        for ((p, q) in listOf(-v.x to a.x - r.left, v.x to r.right - a.x, -v.y to a.y - r.top, v.y to r.bottom - a.y)) {
            if (p == 0f) { if (q < 0) return false } else { val t = q / p; if (p < 0) t0 = maxOf(t0, t) else t1 = minOf(t1, t) }
        }
        return t0 <= t1
    }

    override fun onDraw(c: Canvas) {
        if (said.isEmpty()) return
        val now = System.nanoTime() / 1_000_000
        c.save(); c.clipRect(area())
        var more = false
        val it = said.iterator()
        while (it.hasNext()) {
            val s = it.next(); val a = s.alpha(now)
            if (s.going && a <= 0f) { it.remove(); continue }
            if (a < 1f) more = true
            s.layout.paint.alpha = (a * 255).toInt()
            c.save(); c.translate(s.anchor.x * d + s.dx, s.anchor.y * d + s.dy); s.layout.draw(c); c.restore()
        }
        c.restore()
        if (more) postInvalidateOnAnimation()
    }

    private companion object { const val IN = 700L; const val OUT = 300L; const val STEP = 16f }
}
