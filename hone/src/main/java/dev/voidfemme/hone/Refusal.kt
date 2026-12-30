package dev.voidfemme.hone

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import dev.voidfemme.hone.core.HexColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sin
import java.lang.ref.WeakReference

/**
 * Something that was asked for and not done. Whoever refuses says which [kind] it is and [why], and as
 * much as it knows of where: [Refusals] turns that into what is seen and heard. Every refusal in Hone
 * goes through [HonePage.Host.refuse]; the short ways to say one are under this class.
 */
class Refusal(
    val kind: Kind,
    /** A short sentence, for the strip and for a screen reader. Empty: it has been said. */
    val why: String,
    /** What refused. Null: the control that was pressed last, if that was just now. */
    val at: Spot? = null,
    /** What would make it work. */
    val cure: Spot? = null,
    /** Which way it was being pushed: -1 left (back), 1 right (on), 0 down. */
    val side: Int = 0,
    /** What was typed and can't be, and what can. */
    val typed: String? = null, val right: String? = null,
) {
    enum class Kind {
        /** As far as it goes: the first page, nothing left to undo. No mistake, so nothing turns red. */ END,
        /** That can't be: a word where a number goes, a chain closed into a loop. */ WRONG,
        /** Not yet: something else has to be there first. */ FIRST,
        /** Hone couldn't, and it was nobody's doing: a file that can't be read. */ FAILED,
    }
}

/** As far as it goes. [side]: which way it was going. */
fun HonePage.Host.end(why: String, side: Int = 0, at: Spot? = null) = refuse(Refusal(Refusal.Kind.END, why, at, side = side))
/** That can't be. */
fun HonePage.Host.wrong(why: String, at: Spot? = null, cure: Spot? = null) = refuse(Refusal(Refusal.Kind.WRONG, why, at, cure))
/** Not before [cure] has been seen to. */
fun HonePage.Host.needs(cure: Spot?, why: String, at: Spot? = null) = refuse(Refusal(Refusal.Kind.FIRST, why, at, cure))
/** Hone couldn't. */
fun HonePage.Host.failed(why: String) = refuse(Refusal(Refusal.Kind.FAILED, why))

/** A place on the screen, looked for again each time it is drawn, as things move. [round]: a handle or a tip, not a key. */
class Spot(val round: Boolean = false, private val view: (Refusals) -> View? = { null }, private val place: (Refusals) -> RectF?) {
    /** In [over]'s px; null while it is not to be seen. */
    fun on(over: Refusals): RectF? = place(over)
    /** The view it is, if it is one. */
    fun viewIn(over: Refusals): View? = view(over)

    companion object {
        fun of(v: View) = Spot(view = { v }) { it.rectOf(v) }
        /** The first of these that is on screen, by the name a screen reader gives it: a key, or failing that what it is behind. */
        fun named(vararg names: String) = Spot(view = { o -> o.find(names) }) { o -> o.find(names)?.let(o::rectOf) }
        /** Where the instruments are measured from: the whole screen's px. */
        fun screen(round: Boolean = false, place: () -> RectF?) = Spot(round) { place() }
        /** On the page: [place] in its view's px. What is scrolled off isn't there. */
        fun page(page: HonePage, round: Boolean = false, place: () -> RectF?) = Spot(round) { o ->
            val all = o.rectOf(page.surface)
            place()?.let { r -> RectF(r).apply { if (all != null) offset(all.left, all.top) } }?.takeIf { all != null && RectF.intersects(all, it) }
        }

        // ---------- what is most often missing ----------

        /** The key that has the pen choose things. */
        val SELECT = named("select")
        val PAPER = named("paper", "page")
        val LAYERS = named("layers", "tools")
        /** Where your letters are collected. */
        val LETTERS = named("practice", "hand")
        fun bars(page: HonePage) = screen {
            val d = page.activity.resources.displayMetrics.density; val e = page.apparatus.engine
            val v = e.barPolygon(0) + e.barPolygon(1)
            if (v.isEmpty()) null else RectF(v.minOf { it.x } * d, v.minOf { it.y } * d, v.maxOf { it.x } * d, v.maxOf { it.y } * d)
        }
        /** A table on the page, or where one is made. */
        fun table(page: HonePage) = Spot { o -> page.document.tables.firstNotNullOfOrNull { t -> page(page) { page.tableRect(t.id) }.on(o) } ?: named("table", "insert").on(o) }
        fun cursor(page: HonePage) = page(page) { page.cursor?.let { RectF(it.left - 4f, it.top, it.right + 4f, it.bottom) } }
    }
}

/**
 * How Hone says no: over everything, for a moment, where it happened. It takes no touches, and the next
 * touch ends it.
 *
 * - **The end of the way**: the key goes a little the way it was pushed and meets a bar. A dull knock.
 * - **Wrong**: what refused goes red and fades. A typed value is shown struck out, with what fits after it. Two notes down.
 * - **Not yet**: the same, and then a blue triangle goes from there to what is missing, and a blue frame closes on it. One
 *   note, and a second, higher, when the triangle is there.
 * - **Failed**: the sentence itself goes red, and stays longer. One low note.
 *
 * So red is always what didn't work and blue always the way on. Neither is the only sign: they are also a wash
 * and a frame, a bar and a triangle, and the words are said too. With Android's animations off nothing
 * travels: the two places just show.
 */
@SuppressLint("ViewConstructor")
class Refusals(context: Context, private val page: HonePage, private val say: (Refusal) -> Unit, private val sound: (Sound) -> Unit) : View(context) {
    enum class Sound(val file: String) { STOP("stop"), WRONG("wrong"), NOT_YET("not-yet"), HERE("here"), FAILED("failed") }

    /** What is shown now, for as long as it is. */
    var showing: Refusal? = null
        private set
    private var at: Spot? = null
    private var began = 0L
    private var arrived = false
    private var still = false
    /** The key that is being held back, and where it stands by itself. */
    private var held: View? = null
    private var heldX = 0f; private var heldY = 0f
    private var lastWhy = ""; private var lastAt = 0L

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val type = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private fun dp(v: Float) = Ui.dp(context, v)

    init { visibility = GONE; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun refuse(r: Refusal) {
        if (r.why.isNotEmpty()) say(r)
        if (!page.settings.showsRefusals) return
        val now = SystemClock.uptimeMillis()
        // a finger that keeps pushing is told once
        val asked = r.why + r.typed; val again = asked == lastWhy && now - lastAt < AGAIN
        lastWhy = asked; lastAt = now
        if (again) return
        end()
        showing = r; began = now; arrived = false; still = !ValueAnimator.areAnimatorsEnabled()
        at = r.at ?: if (r.kind == Refusal.Kind.FAILED) Spot.of((parent as Shell).strip.said) else pressed?.get()?.takeIf { now - pressedAt < JUST_NOW && it.isAttachedToWindow }?.let { Spot.of(it) }
        // a cure further down its list comes into sight, so there is something to point at
        r.cure?.viewIn(this)?.let { v -> v.requestRectangleOnScreen(Rect(0, 0, v.width, v.height), true) }
        sound(when (r.kind) { Refusal.Kind.END -> Sound.STOP; Refusal.Kind.WRONG -> Sound.WRONG; Refusal.Kind.FIRST -> Sound.NOT_YET; Refusal.Kind.FAILED -> Sound.FAILED })
        // only a key or a row is pushed: something the page or an instrument places stays where that has it
        if (!still) held = at?.viewIn(this)?.also { heldX = it.translationX; heldY = it.translationY }
        visibility = VISIBLE; invalidate(); postOnAnimation(step)
    }

    /** A new touch: whatever is shown is over, and the same thing asked again is answered again. */
    fun touched() { lastWhy = ""; end() }

    /** Each frame: the key is where it should be now, and once it has all been seen it is over. */
    private val step = object : Runnable {
        override fun run() {
            val r = showing ?: return; val t = SystemClock.uptimeMillis() - began
            if (t >= lasts(r)) return end()
            push(r, t); invalidate(); postOnAnimation(this)
        }
    }

    private fun end() {
        removeCallbacks(step)
        held?.let { it.translationX = heldX; it.translationY = heldY }; held = null
        showing = null; at = null
        if (visibility != GONE) visibility = GONE
    }

    private fun lasts(r: Refusal) = when {
        r.typed != null -> TYPED
        r.cure != null -> CURED
        r.kind == Refusal.Kind.END -> STOPS
        else -> GLOW
    }

    override fun onDraw(c: Canvas) {
        val r = showing ?: return
        val t = SystemClock.uptimeMillis() - began; val all = lasts(r)
        val from = at?.on(this)
        if (r.kind == Refusal.Kind.END) from?.let { bar(c, r, it, t) } else from?.let { glow(c, it, at!!.round, t) }
        r.cure?.let { cure -> cure.on(this)?.let { way(c, from, at?.round == true, it, cure.round, t, all) } }
        if (r.typed != null && from != null) tag(c, r, from, t, all)
    }

    /** Out to the stop and back: once, at a hand's pace, and never past where it stands. */
    private fun away(t: Long) = if (still || t >= PUSH) 0f else sin(PI * t / PUSH).toFloat()

    private fun push(r: Refusal, t: Long) {
        val v = held ?: return
        val by = away(t) * dp(if (r.kind == Refusal.Kind.END) 5f else 3f)
        v.translationX = heldX + if (r.kind == Refusal.Kind.END) by * r.side else 0f
        v.translationY = heldY + if (r.kind == Refusal.Kind.END && r.side != 0) 0f else by
    }

    /** What it came up against. */
    private fun bar(c: Canvas, r: Refusal, a: RectF, t: Long) {
        val w = 2f * Ui.heavy(context)
        p.style = Paint.Style.FILL; p.color = HexColor.withAlpha(Ui.theme.text, 0xff)
        // it stands still while the key comes to it
        val by = away(t) * dp(5f)
        when {
            r.side == 0 -> { val y = a.bottom - (if (held != null) by else 0f) + dp(5f); c.drawRect(a.left, y - w, a.right, y, p) }
            r.side < 0 -> { val x = (a.left + (if (held != null) by else 0f) - dp(5f)).coerceAtLeast(0f); c.drawRect(x, a.top, x + w, a.bottom, p) }
            else -> { val x = (a.right - (if (held != null) by else 0f) + dp(5f)).coerceAtMost(width.toFloat()); c.drawRect(x - w, a.top, x, a.bottom, p) }
        }
    }

    private fun shape(c: Canvas, a: RectF, round: Boolean, grow: Float = 0f) {
        if (round) c.drawCircle(a.centerX(), a.centerY(), maxOf(a.width(), a.height()) / 2 + grow, p)
        else c.drawRect(a.left - grow, a.top - grow, a.right + grow, a.bottom + grow, p)
    }

    /** Red, at once, and going. */
    private fun glow(c: Canvas, a: RectF, round: Boolean, t: Long) {
        val left = 1f - t.toFloat() / GLOW; if (left <= 0f) return
        val red = Ui.theme.signal
        p.style = Paint.Style.FILL; p.color = HexColor.withAlpha(red, (0x66 * left).toInt()); shape(c, a, round)
        p.style = Paint.Style.STROKE; p.strokeWidth = Ui.heavy(context).toFloat(); p.color = HexColor.withAlpha(red, (0xff * minOf(1f, 2 * left)).toInt()); shape(c, a, round)
    }

    /** From what refused to what would make it work. */
    private fun way(c: Canvas, from: RectF?, fromRound: Boolean, to: RectF, round: Boolean, t: Long, all: Long) {
        val blue = HexColor.withAlpha(Ui.theme.link, 0xff)
        val go = if (still || from == null) 1f else ((t - PUSH).toFloat() / GOES).coerceIn(0f, 1f)
        if (t < PUSH && !still) return
        val fade = ((all - t) / 300f).coerceIn(0f, 1f)
        if (go < 1f && from != null) {
            // it slows as it comes in
            val f = 1f - (1f - go) * (1f - go)
            val a = edge(from, fromRound, to.centerX(), to.centerY()); val b = edge(to, round, from.centerX(), from.centerY())
            val x = a[0] + (b[0] - a[0]) * f; val y = a[1] + (b[1] - a[1]) * f
            p.style = Paint.Style.STROKE; p.strokeWidth = Ui.rule(context).toFloat(); p.color = blue
            c.drawLine(a[0], a[1], x, y, p)
            if (hypot(b[0] - a[0], b[1] - a[1]) > 1f) {
                val r = dp(9f)
                c.save(); c.translate(x, y); c.rotate(Math.toDegrees(atan2((b[1] - a[1]).toDouble(), (b[0] - a[0]).toDouble())).toFloat())
                path.rewind(); path.moveTo(r, 0f); path.lineTo(-r * 0.7f, r * 0.8f); path.lineTo(-r * 0.7f, -r * 0.8f); path.close()
                p.style = Paint.Style.FILL; c.drawPath(path, p); c.restore()
            }
            return
        }
        if (!arrived) { arrived = true; sound(Sound.HERE) }
        // the frame closes on it, and stays to be found
        val since = if (still) CLOSES else t - PUSH - (if (from == null) 0 else GOES)
        val open = (1f - since.toFloat() / CLOSES).coerceIn(0f, 1f) * dp(12f)
        p.style = Paint.Style.FILL; p.color = HexColor.withAlpha(blue, (0x40 * fade).toInt()); shape(c, to, round)
        p.style = Paint.Style.STROKE; p.strokeWidth = Ui.heavy(context).toFloat(); p.color = HexColor.withAlpha(blue, (0xff * fade).toInt())
        shape(c, to, round, open)
    }

    /** Where the way to ([x], [y]) leaves [a]. */
    private fun edge(a: RectF, round: Boolean, x: Float, y: Float): FloatArray {
        val dx = x - a.centerX(); val dy = y - a.centerY(); val l = hypot(dx, dy); if (l < 1f) return floatArrayOf(a.centerX(), a.centerY())
        val k = if (round) maxOf(a.width(), a.height()) / 2 / l else minOf(if (dx == 0f) 1f else a.width() / 2 / abs(dx), if (dy == 0f) 1f else a.height() / 2 / abs(dy))
        return floatArrayOf(a.centerX() + dx * minOf(1f, k), a.centerY() + dy * minOf(1f, k))
    }

    /** Under a field: what was typed, struck out, and what goes there. */
    private fun tag(c: Canvas, r: Refusal, field: RectF, t: Long, all: Long) {
        val fade = ((all - t) / 300f).coerceIn(0f, 1f); val m = dp(8f); val th = Ui.theme
        fun faded(v: Int) = HexColor.withAlpha(v, (0xff * fade).toInt())
        type.typeface = Ui.sansMedium; type.textSize = Ui.sp(context, 15f)
        val was = TextUtils.ellipsize(r.typed!!.ifBlank { "nothing" }, type, dp(120f), TextUtils.TruncateAt.END).toString(); val wasWide = type.measureText(was)
        val arrow = dp(24f)
        val room = minOf(dp(320f), width - 4 * m - wasWide - arrow).toInt().coerceAtLeast(1)
        val right = r.right.orEmpty(); type.color = faded(th.text)
        val words = StaticLayout.Builder.obtain(right, 0, right.length, type, minOf(room, StaticLayout.getDesiredWidth(right, type).toInt() + 1)).build()
        val line = type.fontMetrics.descent - type.fontMetrics.ascent
        val w = m + wasWide + (if (right.isEmpty()) 0f else arrow + words.width) + m; val h = maxOf(line, words.height.toFloat()) + 2 * m
        val x = field.left.coerceIn(m, maxOf(m, width - w - m))
        val y = if (field.bottom + dp(4f) + h < height) field.bottom + dp(4f) else field.top - dp(4f) - h
        p.style = Paint.Style.FILL; p.color = faded(th.surface); c.drawRect(x, y, x + w, y + h, p)
        p.color = faded(th.text); val rule = Ui.rule(context).toFloat()
        c.drawRect(x, y, x + w, y + rule, p); c.drawRect(x, y + h - rule, x + w, y + h, p); c.drawRect(x, y, x + rule, y + h, p); c.drawRect(x + w - rule, y, x + w, y + h, p)
        val base = y + m - type.fontMetrics.ascent
        c.drawText(was, x + m, base, type)
        // the strike goes through it from left to right
        val struck = if (still) 1f else (t.toFloat() / PUSH).coerceIn(0f, 1f); val mid = y + m + line / 2
        p.color = faded(th.signal); c.drawRect(x + m - dp(2f), mid - rule, x + m - dp(2f) + (wasWide + dp(4f)) * struck, mid + rule, p)
        if (right.isEmpty()) return
        val ax = x + m + wasWide + arrow / 2
        path.rewind(); path.moveTo(ax + dp(5f), mid); path.lineTo(ax - dp(4f), mid - dp(5f)); path.lineTo(ax - dp(4f), mid + dp(5f)); path.close()
        p.color = faded(th.link); c.drawPath(path, p)
        c.save(); c.translate(x + m + wasWide + arrow, y + m); words.draw(c); c.restore()
    }

    // ---------- finding things ----------

    /** What of [v] can be seen, in this view's px; null: nothing. */
    fun rectOf(v: View): RectF? {
        val r = Rect(); if (!v.isAttachedToWindow || !v.isShown || !v.getGlobalVisibleRect(r)) return null
        val o = Rect(); val at = android.graphics.Point(); if (!(parent as View).getGlobalVisibleRect(o, at)) return null
        return RectF(r).apply { offset(-at.x.toFloat(), -at.y.toFloat()) }
    }

    fun find(names: Array<out String>): View? {
        fun look(v: View, name: String): View? {
            if (v.visibility != VISIBLE || v === this) return null
            // a drawer's own keys stand before the rail's names: what is over the rest is looked at first
            if (v is ViewGroup) for (i in v.childCount - 1 downTo 0) look(v.getChildAt(i), name)?.let { return it }
            return v.takeIf { it.width > 0 && it.contentDescription?.toString() == name }
        }
        return names.firstNotNullOfOrNull { look(parent as View, it) }
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); end() }

    companion object {
        private var pressed: WeakReference<View>? = null
        private var pressedAt = 0L
        /** [v] is about to do what it is for: if that is refused, it is [v] that refuses. Every kind of key says so. */
        fun asked(v: View) { pressed = WeakReference(v); pressedAt = SystemClock.uptimeMillis() }

        /** Those over the screen [v] is on. */
        fun over(v: View): Refusals? = generateSequence(v.parent) { it.parent }.filterIsInstance<Shell>().firstOrNull()?.refusals

        /** Ms: out to the stop and back; how long the stop shows; the red; the way there; the frame closing; all of it with a cure, and with something typed. */
        const val PUSH = 220L
        const val STOPS = 450L
        const val GLOW = 900L
        const val GOES = 420L
        const val CLOSES = 140L
        const val CURED = 2600L
        const val TYPED = 3400L
        private const val AGAIN = 700L
        private const val JUST_NOW = 3000L
    }
}
