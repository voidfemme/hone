package dev.voidfemme.hone

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.MapPlaces.Cell
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** The documents, their links, and where each lies on the map. */
class Graph(val pages: Map<String, DocBriefs.Brief>, val at: Map<String, Cell>) {
    /** What each leads to, and what leads to each. */
    val out: Map<String, List<String>> = pages.mapValues { (id, b) -> b.links.map { it.target }.filter { it in pages && it != id }.distinct() }
    val into: Map<String, List<String>> = HashMap<String, MutableList<String>>().also { m -> for ((id, l) in out) for (t in l) m.getOrPut(t) { ArrayList() }.add(id) }
    fun title(id: String) = pages[id]?.title ?: ""
}

/**
 * The map. A press on a page brings it to the middle, and a press on the one in the middle opens
 * it. A drag moves the map; held and then dragged, a page moves. With [whole] every page is there
 * and two fingers bring it nearer; without, the one in the middle and what is one or two links off.
 */
@SuppressLint("ViewConstructor")
class MapView(context: Context, private val whole: Boolean, private val open: () -> String,
              private val picked: (String) -> Unit, private val opened: (String) -> Unit, private val put: (String, Cell) -> Unit) : View(context), Follows {
    var graph = Graph(emptyMap(), emptyMap())
        private set
    var middle = ""
        private set

    // the larger the text, the larger the places
    private val k = context.resources.configuration.fontScale.coerceIn(1f, 1.6f)
    private val cw = Ui.dp(context, 124f) * k; private val ch = Ui.dp(context, 76f) * k
    private val bw = Ui.dp(context, 100f) * k; private val bh = Ui.dp(context, 48f) * k
    private var cx = 0f; private var cy = 0f; private var zoom = 1f
    private var moving: ValueAnimator? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val type = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val names = HashMap<String, StaticLayout>()
    private val tip = Path()

    private var x0 = 0f; private var y0 = 0f; private var lx = 0f; private var ly = 0f
    private var spread = 0f
    private var under: String? = null
    private var dragging = false
    /** The page being moved, and where its middle is (in places). */
    private var carried: String? = null
    private var carriedX = 0f; private var carriedY = 0f
    private val slop = Ui.dp(context, 8f)
    private val hold = Runnable {
        val id = under ?: return@Runnable
        carried = id; val c = graph.at.getValue(id); carriedX = c.col.toFloat(); carriedY = c.row.toFloat()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); invalidate()
    }

    init { contentDescription = if (whole) "the whole map" else "map" }

    fun show(g: Graph, id: String) {
        graph = g; names.clear()
        val first = middle.isEmpty()
        if (whole && first) { middle = id; if (width > 0) fit() } else centre(id, slide = !first)
        invalidate()
    }

    /** All of it in view. */
    private fun fit() {
        val c = graph.at.values; if (c.isEmpty() || width == 0) return
        val l = c.minOf { it.col }; val r = c.maxOf { it.col }; val t = c.minOf { it.row }; val b = c.maxOf { it.row }
        cx = (l + r) / 2f; cy = (t + b) / 2f
        zoom = minOf(width / ((r - l + 1.2f) * cw), height / ((b - t + 1.2f) * ch)).coerceIn(SMALLEST, 1f)
    }

    fun centre(id: String, slide: Boolean) {
        val c = graph.at[id] ?: return
        middle = id; moving?.cancel(); moving = null
        val a = cx; val b = cy
        if (!slide || !isLaidOut || !ValueAnimator.areAnimatorsEnabled()) { cx = c.col.toFloat(); cy = c.row.toFloat(); invalidate(); return }
        moving = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 140; interpolator = DecelerateInterpolator()
            addUpdateListener { val f = it.animatedValue as Float; cx = a + (c.col - a) * f; cy = b + (c.row - b) * f; invalidate() }
            start()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        val least = (if (whole) Ui.dp(context, 320f) else 4 * ch).toInt()
        setMeasuredDimension(MeasureSpec.getSize(w), if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) maxOf(least, MeasureSpec.getSize(h)) else least)
    }
    private var fitted = false
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        // near by: the one in the middle with a whole page on either side of it
        if (!whole) { zoom = (w / (2 * cw + bw + Ui.dp(context, 12f))).coerceIn(0.4f, 1f); return }
        if ( !dragging && (!fitted || moving == null)) { fit(); fitted = w > 0 }
    }

    /** Which pages show, and how many links from the middle each is. */
    private fun shown(): Map<String, Int> {
        if (whole) return graph.at.keys.associateWith { if (it == middle) 0 else 1 }
        val far = LinkedHashMap<String, Int>()
        if (middle !in graph.at) return far
        far[middle] = 0
        for (step in 1..2) for (id in far.filterValues { it == step - 1 }.keys) for (n in graph.out[id].orEmpty() + graph.into[id].orEmpty()) if (n in graph.at) far.getOrPut(n) { step }
        return far
    }

    private fun box(id: String): RectF {
        val c = graph.at.getValue(id)
        val x = if (id == carried) carriedX else c.col.toFloat(); val y = if (id == carried) carriedY else c.row.toFloat()
        val mx = width / 2f + (x - cx) * cw * zoom; val my = height / 2f + (y - cy) * ch * zoom
        return RectF(mx - bw / 2 * zoom, my - bh / 2 * zoom, mx + bw / 2 * zoom, my + bh / 2 * zoom)
    }
    /** Where [id] is on this view, px. */
    fun spot(id: String): Pair<Float, Float>? = if (id in graph.at) box(id).let { it.centerX() to it.centerY() } else null

    private fun pageAt(x: Float, y: Float): String? {
        val more = maxOf(0f, (Ui.dp(context, 48f) - bh * zoom) / 2)
        return shown().keys.filter { id -> val b = box(id); b.inset(-more, -more); b.contains(x, y) }.minByOrNull { id -> box(id).let { hypot(it.centerX() - x, it.centerY() - y) } }
    }

    override fun follow() { names.clear(); invalidate() }

    override fun onDraw(c: Canvas) {
        val t = Ui.theme; val rule = Ui.rule(context).toFloat(); val text = HexColor.withAlpha(t.text, 0xff)
        c.drawColor(HexColor.withAlpha(t.page, 0xff))
        c.save(); c.clipRect(0, 0, width, height)
        val far = shown(); val boxes = far.keys.associateWith { box(it) }
        for ((id, step) in far) for (to in graph.out[id].orEmpty()) {
            val b = boxes[to] ?: continue
            // of the links two steps off, only those that lead to something nearer
            if (!whole && step == 2 && far[to] == 2) continue
            p.color = if (!whole && maxOf(step, far.getValue(to)) == 2) HexColor.withAlpha(t.labels, 0x90) else if (id == middle || to == middle) text else HexColor.withAlpha(t.labels, 0xff)
            arrow(c, boxes.getValue(id), b, if (id == middle || to == middle) rule * 1.5f else rule)
        }
        val now = open()
        for ((id, step) in far) {
            val b = boxes.getValue(id)
            if (b.right < 0 || b.left > width || b.bottom < 0 || b.top > height) continue
            val on = id == middle; val quiet = step == 2
            p.style = Paint.Style.FILL; p.color = if (on) t.signal else HexColor.withAlpha(t.page, 0xff); c.drawRect(b, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = rule; p.color = if (quiet) t.labels else text
            if (!on) c.drawRect(b, p)
            // the open one stands on a bar
            p.style = Paint.Style.FILL
            if (id == now) { p.color = text; c.drawRect(b.left - rule / 2, b.bottom, b.right + rule / 2, b.bottom + 3 * rule, p) }
            type.color = if (on) t.onSignal else if (quiet) t.labels else text
            name(c, id, b, on)
        }
        c.restore()
        p.style = Paint.Style.STROKE; p.strokeWidth = rule; p.color = text
        c.drawRect(rule / 2, rule / 2, width - rule / 2, height - rule / 2, p); p.style = Paint.Style.FILL
    }

    /** Its title, as large as it can be read; far off, only the box is left. */
    private fun name(c: Canvas, id: String, b: RectF, on: Boolean) {
        val size = Ui.sp(context, 13f)
        if (zoom * size < Ui.dp(context, 6f) && !on) return
        val pad = Ui.dp(context, 6f)
        val l = names.getOrPut(id) {
            type.textSize = size; type.typeface = Ui.sansMedium
            val s = graph.title(id)
            StaticLayout.Builder.obtain(s, 0, s.length, type, (bw - 2 * pad).toInt()).setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
        }
        val s = minOf(1f, (bh - pad / 2) / l.height)
        c.save(); c.translate(b.left + pad * zoom, b.centerY() - l.height * s * zoom / 2); c.scale(zoom * s, zoom * s); l.draw(c); c.restore()
    }

    private fun arrow(c: Canvas, a: RectF, b: RectF, thick: Float) {
        val dx = b.centerX() - a.centerX(); val dy = b.centerY() - a.centerY(); val n = hypot(dx, dy); if (n < 1f) return
        fun out(r: RectF): Float = minOf(if (dx == 0f) Float.MAX_VALUE else r.width() / 2 / abs(dx), if (dy == 0f) Float.MAX_VALUE else r.height() / 2 / abs(dy))
        val f0 = out(a); val f1 = 1 - out(b); if (f1 <= f0) return
        val x1 = a.centerX() + dx * f0; val y1 = a.centerY() + dy * f0; val x2 = a.centerX() + dx * f1; val y2 = a.centerY() + dy * f1
        p.style = Paint.Style.STROKE; p.strokeWidth = thick; c.drawLine(x1, y1, x2, y2, p)
        val s = Ui.dp(context, 7f) * zoom.coerceAtLeast(0.6f); val ux = dx / n; val uy = dy / n
        tip.rewind(); tip.moveTo(x2, y2); tip.lineTo(x2 - ux * s - uy * s * 0.6f, y2 - uy * s + ux * s * 0.6f); tip.lineTo(x2 - ux * s + uy * s * 0.6f, y2 - uy * s - ux * s * 0.6f); tip.close()
        p.style = Paint.Style.FILL; c.drawPath(tip, p)
    }

    @SuppressLint("ClickableViewAccessibility")   // the same pages are plain keys in the lists beside it
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true); moving?.cancel(); moving = null
                x0 = e.x; y0 = e.y; lx = x0; ly = y0; dragging = false; under = pageAt(x0, y0)
                if (under != null) postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_POINTER_DOWN -> { removeCallbacks(hold); carried = null; dragging = true; if (e.pointerCount == 2) begin2(e) }
            MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount >= 2) { two(e); return true }
                if (carried != null) { carriedX += (e.x - lx) / (cw * zoom); carriedY += (e.y - ly) / (ch * zoom); invalidate() }
                else {
                    if (!dragging && hypot(e.x - x0, e.y - y0) > slop) { dragging = true; removeCallbacks(hold) }
                    if (dragging) { cx -= (e.x - lx) / (cw * zoom); cy -= (e.y - ly) / (ch * zoom); invalidate() }
                }
                if (dragging || carried != null) { lx = e.x; ly = e.y }
            }
            MotionEvent.ACTION_POINTER_UP -> { val i = if (e.actionIndex == 0) 1 else 0; lx = e.getX(i); ly = e.getY(i) }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(hold)
                val id = carried; val u = under
                carried = null
                if (id != null) { if (hypot(e.x - x0, e.y - y0) > slop) put(id, Cell(carriedX.roundToInt(), carriedY.roundToInt())) else invalidate() }
                else if (!dragging && u != null) { if (u == middle) opened(u) else { centre(u, slide = true); picked(u) } }
                dragging = false
            }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(hold); carried = null; dragging = false; invalidate() }
        }
        return true
    }

    private fun begin2(e: MotionEvent) { spread = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)).coerceAtLeast(1f); lx = (e.getX(0) + e.getX(1)) / 2; ly = (e.getY(0) + e.getY(1)) / 2 }
    private fun two(e: MotionEvent) {
        val s0 = spread; val x = lx; val y = ly; begin2(e)
        // what is between the fingers stays between them
        val px = cx + (x - width / 2f) / (cw * zoom); val py = cy + (y - height / 2f) / (ch * zoom)
        zoom = (zoom * spread / s0).coerceIn(SMALLEST, 2f)
        cx = px - (lx - width / 2f) / (cw * zoom); cy = py - (ly - height / 2f) / (ch * zoom)
        invalidate()
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); moving?.cancel(); removeCallbacks(hold) }

    private companion object { const val SMALLEST = 0.12f }
}
