package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * The whole screen: the rail on the side away from the writing hand, the page beside it inside
 * real lines (the instrument's legs rest on them), the places to go over it, a strip of small type under it, and the pivots
 * and the apparatus over everything. The rail's keys never change place.
 */
@SuppressLint("ViewConstructor")
class Shell(context: Context, private val page: HonePage) : ViewGroup(context) {
    /** Where the folded apparatus lives, and where pivots come from: empty places on the rail that they draw in themselves. */
    val home = View(context).apply { contentDescription = "apparatus" }
    /** The second apparatus's place, under the first; as large as nothing while there is only one ([Trial.TWO]). */
    val second = View(context).apply { contentDescription = "second apparatus" }
    val supply = View(context).apply { contentDescription = "pivot supply" }
    /** Beside it, the chains folded into one pivot, once there is one ([made]). */
    val shelf = View(context).apply { visibility = GONE }
    var made = false
        set(v) { if (v != field) { field = v; shelf.visibility = if (v) VISIBLE else GONE; requestLayout() } }
    val strip = Strip(context)
    /** Shows what can't be done, over all of it. */
    lateinit var refusals: Refusals
    private lateinit var places: PlacesRow
    private val keys = ArrayList<Key>()
    /** The keys' places, two to a row; null is a place with nothing in it. */
    private val slots = ArrayList<Key?>()

    private val names = ArrayList<NameKey>()
    /** Seven rows, for good: each name keeps its own, whether or not the others are there. */
    private val nameSlots = ArrayList<NameKey?>()
    private lateinit var drawer: Drawer
    private lateinit var blade: Blade
    private lateinit var typist: View
    private lateinit var guide: Guide
    private var lows: List<Low> = emptyList()
    private lateinit var words: FigureWords
    private lateinit var cursor: View

    /** The keyboard's height over the bottom of the screen. */
    var keyboard = 0
        set(v) { if (v != field) { field = v; requestLayout() } }

    /** The rail stands on the right. */
    var mirrored = false
        set(v) { if (v != field) { field = v; requestLayout(); invalidate() } }

    private var insetL = 0; private var insetT = 0; private var insetR = 0; private var insetB = 0
    private val paint = Paint()
    private fun px(dp: Float) = Ui.dp(context, dp).roundToInt()

    init { setWillNotDraw(false); clipChildren = false }

    /** Puts everything on, back to front. */
    fun assemble(rail: List<Key?>, names: List<NameKey?>, drawer: Drawer, blade: Blade, typist: View, guide: Guide, words: FigureWords, lows: List<Low>, cursor: View, places: PlacesRow, refusals: Refusals) {
        this.places = places
        this.cursor = cursor; this.blade = blade; this.typist = typist; this.guide = guide; this.words = words; this.lows = lows
        addView(typist)
        addView(page.surface)
        addView(strip); addView(places)
        addView(home); addView(second); addView(supply); addView(shelf)
        for (k in rail) { slots.add(k); if (k != null) { keys.add(k); addView(k) } }
        for (n in names) { nameSlots.add(n); if (n != null) { this.names.add(n); addView(n) } }
        addView(guide); for (x in lows) addView(x); addView(words)
        addView(page.pivots); addView(page.second); addView(page.apparatus)
        addView(blade)
        this.drawer = drawer; addView(drawer)
        addView(cursor)   // the cursor of whichever text field is typed in, over them all
        this.refusals = refusals; addView(refusals)
    }

    fun setInsets(l: Int, t: Int, r: Int, b: Int) {
        if (l == insetL && t == insetT && r == insetR && b == insetB) return
        insetL = l; insetT = t; insetR = r; insetB = b
        requestLayout()
    }

    private val side get() = px(ApparatusLayer.storedSizeDp(context))
    /** Two keys wide, and never narrower than the apparatus. */
    private val column get() = maxOf(px(112f), side + px(8f))
    private val stripHeight get() = maxOf(px(32f), insetB)

    /** Over the page, the apparatus and the pivots alike, so this is where it is known what the pen is doing. */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean { if (e.actionMasked == MotionEvent.ACTION_DOWN) refusals.touched(); page.penSees(e); return super.dispatchTouchEvent(e).also { page.penSaw(e) } }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec); val h = MeasureSpec.getSize(hSpec)
        setMeasuredDimension(w, h)
        place(w, h) { v, l, t, r, b -> v.measure(MeasureSpec.makeMeasureSpec(maxOf(0, r - l), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(maxOf(0, b - t), MeasureSpec.EXACTLY)) }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = place(r - l, b - t) { v, x0, y0, x1, y1 -> v.layout(x0, y0, x1, y1) }

    /** The one place that says where everything goes. */
    private fun place(w: Int, h: Int, put: (View, Int, Int, Int, Int) -> Unit) {
        val rule = Ui.rule(context); val col = column; val edge = px(24f)
        val railL = if (mirrored) w - insetR - col else insetL
        val pageL = if (mirrored) maxOf(insetL, edge) else railL + col
        val pageR = if (mirrored) railL else w - maxOf(insetR, edge)
        val bottom = h - stripHeight
        // the places to go stand over the page, and share its upper line
        val pageT = insetT + px(PlacesRow.heightDp(context))
        put(places, pageL, insetT, pageR, pageT)
        put(page.surface, pageL + rule, pageT + rule, pageR - rule, bottom - rule)
        put(strip, pageL, bottom, pageR, h)
        val sup = minOf(side, px(72f)); val two = page.tools.size > 1
        // two of them share what the keys and names leave, and are never too small to take hold of
        val s = if (!two) side else ((bottom - insetT - 2 * px(8f) - sup - (slots.size + 1) / 2 * px(56f) - rule - 7 * px(48f)) / 2).coerceIn(minOf(side, px(64f)), side)
        val cx = railL + col / 2
        var y = insetT + px(8f)
        put(home, cx - s / 2, y, cx + s / 2, y + s); y += s
        if (two) { put(second, cx - s / 2, y, cx + s / 2, y + s); y += s } else put(second, cx, y, cx, y)
        if (made) { put(supply, railL, y, cx, y + sup); put(shelf, cx, y, railL + col, y + sup) }
        else put(supply, cx - sup / 2, y, cx + sup / 2, y + sup)
        y += sup + px(8f)
        val half = col / 2; val rows = (slots.size + 1) / 2
        // on its side the tablet is short: the keys give a little, so all seven names stay
        val kh = ((bottom - y - rule - 7 * px(48f)) / maxOf(1, rows)).coerceIn(px(48f), px(56f))
        slots.forEachIndexed { i, k ->
            if (k == null) return@forEachIndexed
            val c = i % 2; val top = y + i / 2 * kh
            put(k, railL + c * half, top, railL + (c + 1) * half, top + kh)
        }
        y += rows * kh + rule
        val row = ((bottom - y) / 7).coerceIn(px(48f), px(56f))
        nameSlots.forEachIndexed { i, n -> if (n != null) put(n, railL, y + i * row, railL + col, y + (i + 1) * row) }
        val top = pageT + rule; val low = bottom - rule
        drawer.rowTop = y - top; drawer.rowHeight = row; drawer.keysWidth = px(112f); drawer.mirrored = mirrored
        drawer.covered = maxOf(0, keyboard - (h - low))
        val wide = (pageR - pageL - 2 * rule).let { if (drawer.wide) it else minOf(px(448f), it) }
        if (mirrored) put(drawer, pageR - rule - wide, top, pageR - rule, low) else put(drawer, pageL + rule, top, pageL + rule + wide, low)
        blade.mirrored = mirrored; blade.covered = drawer.covered
        put(blade, pageL + rule, top, pageR - rule, low); put(typist, pageL + rule, top, pageL + rule + 1, top + 1)
        put(guide, pageL + rule, top, pageR - rule, low); for (x in lows) { x.covered = drawer.covered; put(x, pageL + rule, top, pageR - rule, low) }
        put(words, 0, 0, w, h)
        put(page.pivots, 0, 0, w, h); put(page.second, 0, 0, w, h); put(page.apparatus, 0, 0, w, h); put(cursor, 0, 0, w, h); put(refusals, 0, 0, w, h)
    }

    override fun onDraw(c: Canvas) {
        val t = Ui.theme
        c.drawColor(t.chrome)
        val p = page.surface; val rule = Ui.rule(context).toFloat()
        val l = p.left - rule; val top = p.top - rule; val r = p.right + rule; val b = p.bottom + rule
        paint.color = t.text
        c.drawRect(l, top, r, top + rule, paint); c.drawRect(l, b - rule, r, b, paint)
        c.drawRect(l, top, l + rule, b, paint); c.drawRect(r - rule, top, r, b, paint)
        // the rail's own edge, heavier over the part of the document in view
        val total = maxOf(page.height, page.scrolled + page.viewHeight)
        if (total > page.viewHeight + 1f && page.viewHeight > 0f) {
            val x = if (mirrored) r - rule else l - rule
            val span = b - top
            c.drawRect(x, top + span * page.scrolled / total, x + 2 * rule, top + span * (page.scrolled + page.viewHeight) / total, paint)
        }
        // and the page's foot, over the part of the sheet in view, when there is more to either side
        val (least, most) = page.sidewaysReach
        if (most > least) {
            val wide = most - least + p.width; val span = r - l
            val at = l + span * (page.scrolledAcross - least) / wide
            c.drawRect(at, b - rule, at + span * p.width / wide, b + rule, paint)
        }
        // the keys, ruled off from the instruments above them
        if (keys.isNotEmpty()) {
            val x0 = keys[0].left.toFloat(); val x1 = keys[1].right.toFloat()
            c.drawRect(x0, keys[0].top - rule, x1, keys[0].top.toFloat(), paint)
            c.drawRect(x0, keys.last().bottom.toFloat(), x1, keys.last().bottom + rule, paint)
        }
    }

    /** The theme or what is shown changed: everything drawn again. */
    fun refresh() { strip.restyle(); invalidate(); for (k in keys) k.invalidate(); for (n in names) n.follow(); drawer.follow(); blade.follow() }

    /** Under the page: the document's title, and for a few seconds what just happened. A press on the title renames it. */
    class Strip(context: Context) : ViewGroup(context) {
        val title = TextView(context); val said = TextView(context)
        private val quiet = Runnable { said.text = "" }
        init {
            for (v in listOf(title, said)) {
                v.maxLines = 2; v.gravity = android.view.Gravity.CENTER_VERTICAL
                v.setAutoSizeTextTypeUniformWithConfiguration(8, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                addView(v)
            }
            said.gravity = android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END
            said.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            restyle()
        }

        fun restyle() {
            for (v in listOf(title, said)) v.typeface = Ui.sans
            title.setTextColor(Ui.theme.labels); said.setTextColor(Ui.theme.text)
        }

        /** [long]: it matters more than most, and stays. */
        fun say(s: String, long: Boolean = false) {
            removeCallbacks(quiet)
            said.text = s
            if (s.isNotEmpty()) postDelayed(quiet, if (long) 15000 else 5000)
        }

        override fun onMeasure(w: Int, h: Int) {
            val width = MeasureSpec.getSize(w); val height = MeasureSpec.getSize(h)
            setMeasuredDimension(width, height)
            for ((v, r) in split(width)) v.measure(MeasureSpec.makeMeasureSpec(r.last - r.first, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        }
        override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { for ((v, x) in split(r - l)) v.layout(x.first, 0, x.last, b - t) }
        private fun split(w: Int) = listOf(title to 0..(w * 0.3f).toInt(), said to (w * 0.34f).toInt()..w)
        override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(quiet) }
    }
}
