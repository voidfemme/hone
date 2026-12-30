package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.ScrollView
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.apparatus.Cue
import dev.voidfemme.hone.core.apparatus.CueKind
import dev.voidfemme.hone.core.apparatus.Gesture
import dev.voidfemme.hone.core.apparatus.GestureAct
import dev.voidfemme.hone.core.apparatus.GestureMap
import dev.voidfemme.hone.core.apparatus.GestureSpot
import dev.voidfemme.hone.core.apparatus.Stance
import kotlin.math.abs
import kotlin.math.hypot

/** Where the gesture map was left open, and what its undo takes back. */
class GestureBook { var apparatus = false; var stance = Stance.ALONE; val past = ArrayDeque<GestureMap>() }

/**
 * The gesture map (voidfemme, 12/29: "a fully mapped out diagram I can physically manipulate"). On top the states an
 * instrument can be in, and which lead to which; under them what every gesture does in the one that is chosen; and last
 * everything a hand could do there. A block moved to another square is what that gesture does from then on.
 */
@SuppressLint("ViewConstructor")
class GestureBoard(private val page: HonePage, private val book: GestureBook, private val changed: () -> Unit) : LinearLayout(page.activity), Follows {
    private val c: Context = page.activity
    private var map = page.settings.gestures
    private val chart = Chart(); private val grid = column(); private val shelf = Wrapping(c); private val shelfName = Parts.heading(c, "what it can do here")
    private var cells: List<Block> = emptyList()
    /** The block that was tapped, waiting for its square. */
    private var picked: Block? = null
    /** The one in the finger, and where that is (this view's px). */
    private var carried: Block? = null; private var x = 0f; private var y = 0f; private var over: Block? = null
    private val six = resources.configuration.screenWidthDp >= 720

    private fun column() = LinearLayout(c).apply { orientation = VERTICAL }

    init {
        orientation = VERTICAL
        addView(Parts.keys(c, listOf(
            SplitKey(c, "of", "the gestures of", Halves("pivot", "apparatus") { book.apparatus }) { book.apparatus = !book.apparatus; if (book.stance !in Stance.of(book.apparatus)) book.stance = if (book.stance == Stance.EVERY) Stance.EVERY else Stance.ALONE; fill() }.apply { minWidth = Parts.px(c, 196f); minimumWidth = minWidth },
            WordKey(c, "every state", "what holds in every state", { book.stance == Stance.EVERY }) { go(Stance.EVERY) },
            WordKey(c, "take back", "take back the last change") { back() },
            Sure(c, "all as it came", "all gestures as they came") { set(GestureMap.START); say("Every gesture does what it came with.") })))
        addView(chart, LayoutParams(-1, -2)); addView(grid, LayoutParams(-1, -2))
        addView(Parts.keys(c, listOf(
            WordKey(c, "nothing", "the chosen gesture does nothing") { chosen()?.let { put(null, it) } },
            WordKey(c, "as it came", "the chosen gesture as it came") { chosen()?.let { s -> set(map.without(s.spot!!)); say("${named(s.spot)}: ${map.act(s.spot)?.word ?: "nothing"}, as it came.") } })))
        addView(shelfName); addView(shelf, LayoutParams(-1, -2))
        fill()
    }

    private fun say(s: String) = page.host.say(s)
    private fun named(s: GestureSpot) = "${s.by.word} on the ${s.part.word}".replaceFirstChar { it.uppercase() }
    private fun chosen(): Block? = picked?.takeIf { it.spot != null } ?: null.also { say("Tap the square first, then this.") }

    private fun go(s: Stance) { book.stance = s; fill() }

    private fun fill() {
        chart.requestLayout()
        picked = null; carried = null; grid.removeAllViews(); shelf.removeAllViews()
        val all = ArrayList<Block>(); val gap = Parts.px(c, 2f)
        grid.addView(Parts.words(c, book.stance.word.shown(), 20f, heavy = true).apply { setPadding(0, Parts.px(c, 8f), 0, 0) })
        for (p in book.stance.parts(book.apparatus)) {
            grid.addView(Parts.words(c, p.word.shown()).apply { setPadding(0, Parts.px(c, 8f), 0, gap) })
            for (l in Gesture.entries.chunked(if (six) 6 else 3)) grid.addView(LinearLayout(c).apply {
                for (g in l) addView(Block(GestureSpot(book.apparatus, book.stance, p, g), null).also { all += it }, LayoutParams(0, Parts.px(c, 64f * k()), 1f).apply { setMargins(0, 0, gap, gap) })
            }, LayoutParams(-1, -2))
        }
        for (a in GestureAct.entries) if (a.works(book.apparatus, book.stance)) shelf.addView(Block(null, a))
        cells = all; follow()
    }
    private fun k() = resources.configuration.fontScale.coerceIn(1f, 1.6f)

    override fun follow() { chart.invalidate(); for (b in cells) b.follow(); for (i in 0 until shelf.childCount) (shelf.getChildAt(i) as Block).follow(); invalidate() }

    // ---------------------------------------------------------------- changing it

    private fun set(m: GestureMap, keep: Boolean = true) {
        if (keep && m != map) { book.past.addLast(map); if (book.past.size > 60) book.past.removeFirst() }
        map = m; page.settings.gestures = m; page.trials.apply(); picked = null; changed(); follow()
    }
    private fun back() { val m = book.past.removeLastOrNull(); if (m == null) page.host.end("Nothing was changed.") else { set(m, keep = false); say("Taken back.") } }

    /** [a] at [to] from now on; where it came [from] gets what was there, if that fits, or nothing. */
    private fun put(a: GestureAct?, to: Block, from: Block? = null) {
        val s = to.spot ?: return
        if (from === to) return follow()
        if (a != null && !map.fits(a, s)) {
            say("${a.word.replaceFirstChar { it.uppercase() }} needs another gesture: ${a.by.joinToString(" or ") { it.word }}."); to.refuse(); picked = null; follow(); return
        }
        val had = map.act(s); var m = map.with(s, a)
        from?.spot?.let { f -> m = m.with(f, had?.takeIf { map.fits(it, f) }) }
        set(m); page.feel?.cue(Cue(CueKind.CONNECT)); to.flash()
        val also = if (s.apparatus) " The pivot stays as it was." else if (a == null || s.stance != Stance.EVERY && !a.works(true, s.stance)) "" else if (m.act(s.copy(apparatus = true)) == a) " The apparatus follows." else " The apparatus keeps its own."
        say("${named(s)}: ${a?.word ?: "nothing"}.$also" + if (page.settings.tries(Trial.MAP)) "" else " Your own gesture map is off: tools, width.")
    }

    private fun tapped(b: Block) {
        val p = picked
        if (p != null && b.spot != null && p.act() != null && p !== b) { put(p.act(), b, p.takeIf { it.spot != null }); return }
        picked = if (p === b) null else b
        if (picked != null) say(b.act()?.let { "${it.word.replaceFirstChar { c -> c.uppercase() }}: tap a square with a thick edge to put it there." } ?: "Nothing happens there. Tap a block below, then the square.")
        follow()
    }

    // ---------------------------------------------------------------- a block in the finger

    private fun lift(b: Block) { carried = b; picked = b; follow() }
    private fun carry(rx: Float, ry: Float) {
        val at = IntArray(2); getLocationOnScreen(at); x = rx - at[0]; y = ry - at[1]
        over = cells.firstOrNull { it.holds(rx, ry) }
        // near the edge of what shows, the rest comes along
        generateSequence(parent) { it.parent }.filterIsInstance<ScrollView>().firstOrNull()?.let { s ->
            s.getLocationOnScreen(at); val e = Parts.px(c, 48f); if (ry < at[1] + e) s.scrollBy(0, -e / 4) else if (ry > at[1] + s.height - e) s.scrollBy(0, e / 4)
        }
        follow()
    }
    private fun drop(ok: Boolean) {
        val b = carried ?: return; val to = over; carried = null; over = null; picked = null
        if (ok && to != null) put(b.act(), to, b.takeIf { it.spot != null }) else follow()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val b = carried ?: return
        canvas.save(); canvas.translate(x - b.width / 2f, y - b.height * 0.8f); b.face(canvas, true); canvas.restore()
    }

    /** What a gesture does ([spot]), or something that can be done ([what]). */
    private inner class Block(val spot: GestureSpot?, private val what: GestureAct?) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val type = TextPaint(Paint.ANTI_ALIAS_FLAG); private val path = Path()
        private var x0 = 0f; private var y0 = 0f; private var dragging = false; private var lit = 0f
        init { isClickable = true; isFocusable = true; setOnClickListener { Refusals.asked(this); tapped(this) } }

        override fun onMeasure(w: Int, h: Int) { if (spot != null) super.onMeasure(w, h) else setMeasuredDimension(Parts.px(c, 124f), Parts.px(c, 52f * k())) }
        fun act(): GestureAct? = if (spot != null) map.act(spot) else what
        fun holds(rx: Float, ry: Float): Boolean { val at = IntArray(2); getLocationOnScreen(at); return rx >= at[0] && ry >= at[1] && rx < at[0] + width && ry < at[1] + height }
        fun follow() {
            contentDescription = if (spot == null) "block: ${what!!.word}" else "${spot.by.word}, ${spot.part.word}: ${act()?.word ?: "nothing"}${from()?.let { ", $it" }.orEmpty()}"
            isSelected = picked === this; invalidate()
        }
        /** Where it has it from, when it isn't its own. */
        private fun from(): String? { val r = map.rule(spot ?: return null) ?: return null; if (act() == null) return null
            return listOfNotNull("from the pivot".takeIf { r.apparatus != spot.apparatus }, "every state".takeIf { r.stance != spot.stance }).joinToString(", ").ifEmpty { null } }

        fun flash() { lit = 1f; animateIt() }
        private fun animateIt() { if (!android.animation.ValueAnimator.areAnimatorsEnabled()) { lit = 0f; return }; android.animation.ValueAnimator.ofFloat(1f, 0f).apply { duration = 420; addUpdateListener { lit = it.animatedValue as Float; invalidate() }; start() } }
        fun refuse() { page.feel?.cue(Cue(CueKind.PART)); if (android.animation.ValueAnimator.areAnimatorsEnabled()) { translationX = Parts.px(c, 6f).toFloat(); animate().translationX(0f).setDuration(160).start() } }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; dragging = false; if (act() != null) parent.requestDisallowInterceptTouchEvent(true) }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && act() != null && hypot(e.rawX - x0, e.rawY - y0) > Parts.px(c, 8f)) { dragging = true; isPressed = false; lift(this) }
                    if (dragging) { carry(e.rawX, e.rawY); return true }
                }
                MotionEvent.ACTION_UP -> if (dragging) { dragging = false; carry(e.rawX, e.rawY); drop(true); return true }
                MotionEvent.ACTION_CANCEL -> if (dragging) { dragging = false; drop(false); return true }
            }
            return super.onTouchEvent(e)
        }

        override fun onDraw(canvas: Canvas) = face(canvas, false)

        fun face(canvas: Canvas, floating: Boolean) {
            val t = Ui.theme; val a = act(); val ink = HexColor.withAlpha(t.text, 0xff); val ground = HexColor.withAlpha(t.page, 0xff); val w = width.toFloat(); val h = height.toFloat(); val rule = Ui.rule(c).toFloat()
            // black: said here. White with an edge: it has it from underneath, or it is one to take
            val own = floating || a != null && spot != null && map.rule(spot) == spot
            val gone = !floating && carried === this && spot != null
            p.style = Paint.Style.FILL; p.color = if (lit > 0f) t.signal else if (own && !gone) ink else ground; canvas.drawRect(0f, 0f, w, h, p)
            val asked = (picked ?: carried)?.act()
            val fits = !floating && spot != null && asked != null && map.fits(asked, spot)
            val edge = if (!floating && picked === this || over === this && !floating || fits) 3 * rule else rule
            p.style = Paint.Style.STROKE; p.strokeWidth = edge; p.color = if (!floating && (picked === this || over === this || fits)) t.signal else if (a == null || gone) t.labels else ink
            p.pathEffect = if ((a == null || gone) && !fits && picked !== this) DashPathEffect(floatArrayOf(4 * rule, 4 * rule), 0f) else null
            canvas.drawRect(edge / 2, edge / 2, w - edge / 2, h - edge / 2, p); p.pathEffect = null
            val front = if (lit > 0f) t.onSignal else if (own && !gone) ground else ink; val m = Ui.dp(c, 6f); var y = m
            if (spot != null && !floating) { type.typeface = Ui.sans; type.textSize = Ui.sp(c, 11f); type.color = if (own && !gone || lit > 0f) front else t.labels; canvas.drawText(spot.by.word.shown(), m, y - type.ascent(), type); y += type.descent() - type.ascent() }
            if (a != null && !gone) {
                sign(canvas, a.kind, w - m - Ui.dp(c, 9f), m, Ui.dp(c, 9f), front)
                type.typeface = Ui.sansMedium; type.color = front; type.textSize = Ui.sp(c, 12f)
                val room = (w - 2 * m - if (spot == null) Ui.dp(c, 12f) else 0f).toInt().coerceAtLeast(1)
                fun set() = StaticLayout.Builder.obtain(a.word.shown(), 0, a.word.shown().length, type, room).setEllipsize(TextUtils.TruncateAt.END).setMaxLines(4).setIncludePad(false).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
                var l = set(); while (l.height > h - y - m / 2 && type.textSize > Ui.sp(c, 9f)) { type.textSize -= 1f; l = set() }
                canvas.save(); canvas.translate(m, y); l.draw(canvas); canvas.restore()
            }
            // changed by hand
            if (spot != null && spot in map.own && !floating) { p.style = Paint.Style.FILL; p.color = t.signal; val s = Ui.dp(c, 12f); path.reset(); path.moveTo(w, h); path.lineTo(w - s, h); path.lineTo(w, h - s); path.close(); canvas.drawPath(path, p) }
        }

        /** What sort of thing it does: a disc, a triangle, half a square, a square, an arrowhead. */
        private fun sign(canvas: Canvas, k: GestureAct.Kind, l: Float, t: Float, s: Float, color: Int) {
            p.style = Paint.Style.FILL; p.color = color; path.reset()
            when (k) {
                GestureAct.Kind.PLACE -> path.addCircle(l + s / 2, t + s / 2, s / 2, Path.Direction.CW)
                GestureAct.Kind.DRAW -> { path.moveTo(l, t); path.lineTo(l + s, t); path.lineTo(l + s / 2, t + s); path.close() }
                GestureAct.Kind.FLIP -> { path.moveTo(l, t); path.lineTo(l + s, t); path.lineTo(l, t + s); path.close() }
                GestureAct.Kind.BECOME -> path.addRect(l, t, l + s, t + s, Path.Direction.CW)
                GestureAct.Kind.SEND -> { path.moveTo(l, t); path.lineTo(l + s, t + s / 2); path.lineTo(l, t + s); path.close() }
            }
            canvas.drawPath(path, p)
        }
        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(info); info.className = "android.widget.Button" }
    }

    // ---------------------------------------------------------------- the states

    /** The states, and an arrow wherever some gesture leads from one to another. */
    private inner class Chart : ViewGroup(c) {
        private val keys = Stance.entries.filter { it != Stance.EVERY }.associateWith { s -> WordKey(c, s.word, "state: ${s.word}", { book.stance == s }) { go(s) }.oneLine().also { it.gravity = android.view.Gravity.CENTER } }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val head = Path()
        /** Column and row of each: three columns are the pivot's, five the apparatus's. */
        private val at = mapOf(Stance.SPIRAL to (2 to 0), Stance.ALONE to (2 to 1), Stance.MEETING to (1 to 0), Stance.GEAR to (1 to 1), Stance.STRING to (1 to 2), Stance.RODS to (0 to 1), Stance.CALIPERS to (3 to 1), Stance.SWING to (4 to 0), Stance.TRACK to (4 to 2))
        init { setWillNotDraw(false); for (k in keys.values) addView(k) }
        private val shownNow get() = Stance.of(book.apparatus)
        private fun box(s: Stance): RectF { val (i, j) = at.getValue(s); val cw = width / (if (book.apparatus) 5f else 3f); val ch = height / 3f; val x = cw * (i + 0.5f); val y = ch * (j + 0.5f); val w = minOf(cw * 0.39f, Ui.dp(c, 60f)); val h = Ui.dp(c, 24f); return RectF(x - w, y - h, x + w, y + h) }
        override fun onMeasure(w: Int, h: Int) { setMeasuredDimension(MeasureSpec.getSize(w), Parts.px(c, 240f)) }
        override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
            for ((s, k) in keys) { val o = box(s); k.measure(MeasureSpec.makeMeasureSpec(o.width().toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(o.height().toInt(), MeasureSpec.EXACTLY)); k.layout(o.left.toInt(), o.top.toInt(), o.left.toInt() + k.measuredWidth, o.top.toInt() + k.measuredHeight) }
        }
        override fun invalidate() { super.invalidate(); @Suppress("UNNECESSARY_SAFE_CALL") keys?.let { l -> for ((s, k) in l) { k.visibility = if (s in shownNow) VISIBLE else INVISIBLE; k.follow() } } }
        override fun onDraw(canvas: Canvas) {
            val t = Ui.theme; val ways = map.ways(book.apparatus); val came = GestureMap.START.ways(book.apparatus); val rule = Ui.rule(c).toFloat()
            for (s in shownNow) { p.style = Paint.Style.STROKE; p.strokeWidth = rule; p.color = t.text
                // nothing leads there any more
                p.pathEffect = if (s != Stance.ALONE && ways.none { it.second == s }) DashPathEffect(floatArrayOf(4 * rule, 4 * rule), 0f) else null
                canvas.drawRect(box(s), p); p.pathEffect = null }
            for ((a, b) in ways + came.filter { it !in ways }) {
                val m = box(a); val n = box(b); var dx = n.centerX() - m.centerX(); var dy = n.centerY() - m.centerY(); val l = hypot(dx, dy); dx /= l; dy /= l
                // beside each other, one for each way
                val o = if ((b to a) in ways || (b to a) in came) Ui.dp(c, 5f) else 0f; val px = -dy * o; val py = dx * o
                fun out(r: RectF): Float = minOf(if (abs(dx) < 1e-3f) Float.MAX_VALUE else r.width() / 2 / abs(dx), if (abs(dy) < 1e-3f) Float.MAX_VALUE else r.height() / 2 / abs(dy)) + Ui.dp(c, 3f)
                val x1 = m.centerX() + dx * out(m) + px; val y1 = m.centerY() + dy * out(m) + py; val x2 = n.centerX() - dx * out(n) + px; val y2 = n.centerY() - dy * out(n) + py
                val lost = (a to b) !in ways; val new = (a to b) !in came
                p.style = Paint.Style.STROKE; p.strokeWidth = if (new) 2 * rule else rule; p.color = if (lost) t.labels else if (new) t.signal else HexColor.withAlpha(t.text, 0xff)
                p.pathEffect = if (lost) DashPathEffect(floatArrayOf(2 * rule, 4 * rule), 0f) else null; canvas.drawLine(x1, y1, x2, y2, p); p.pathEffect = null
                val s = Ui.dp(c, 7f); head.reset(); head.moveTo(x2, y2); head.lineTo(x2 - dx * s - dy * s * 0.5f, y2 - dy * s + dx * s * 0.5f); head.lineTo(x2 - dx * s + dy * s * 0.5f, y2 - dy * s - dx * s * 0.5f); head.close()
                p.style = Paint.Style.FILL; canvas.drawPath(head, p)
            }
        }
    }
}
