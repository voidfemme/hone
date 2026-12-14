package dev.voidfemme.notebook

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.Handler
import android.os.Looper
import android.view.View
import dev.voidfemme.hand.Tags
import dev.voidfemme.ink.InkStroke
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/**
 * The document's ink, painted once and slid on scroll. Handing every stroke to the ink
 * canvas on each change repainted all of them every time (0.3 to 0.7 s on a long
 * document, on the screen thread, for every pen stroke and every scroll step); here the
 * ink is painted in the background into two masks (writing and drawings) covering the
 * screen and some way above and below it, and the screen just shows them, offset by the
 * scroll, in the theme's colours. Only a change to the layout paints again.
 *
 * Masks are one byte a pixel and take their colour when shown, so a theme change costs
 * nothing.
 */
class DocInkView(context: Context) : View(context) {

    /** The ink, laid out from the document's top; strokes in [faded] are drawn faint, ones in [hidden] not at all. */
    private class Content(val gen: Int, val strokes: List<InkStroke>, val tops: FloatArray, val bottoms: FloatArray,
                          val faded: Set<Long>, val hidden: Set<Long>, val width: Float)
    /** A painted stretch of the document, from [top] to [top] + height (document px). */
    private class Painted(val gen: Int, val top: Float, val ink: Bitmap, val doodle: Bitmap)

    private val painter = Executors.newSingleThreadExecutor { r -> Thread(r, "ink-paint").apply { priority = Thread.NORM_PRIORITY } }
    private val main = Handler(Looper.getMainLooper())
    private val next = AtomicReference<Pair<Content, Float>?>(null)
    @Volatile private var content: Content? = null
    private var painted: Painted? = null
    private var gen = 0
    private var scroll = 0f
    private var painting = false

    /** Called (screen thread) once the ink of layout [gen] is on screen. */
    var onShown: ((Int) -> Unit)? = null
    /** The newest layout painted and shown. */
    var shownGen = 0
        private set

    private val inkPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val doodlePaint = Paint(Paint.FILTER_BITMAP_FLAG)

    init { applyTheme() }

    fun applyTheme() {
        // each mask pixel's coverage, in the theme's colour (alpha-only bitmaps take the paint's
        // colour on Android anyway; the filter makes sure of it)
        inkPaint.color = Ui.theme.ink
        inkPaint.colorFilter = PorterDuffColorFilter(Ui.theme.ink, PorterDuff.Mode.SRC_IN)
        doodlePaint.color = Ui.theme.doodleInk
        doodlePaint.colorFilter = PorterDuffColorFilter(Ui.theme.doodleInk, PorterDuff.Mode.SRC_IN)
        invalidate()
    }

    /** New ink (a new layout). Returns its number, for [onShown]. */
    fun setContent(strokes: List<InkStroke>, tops: FloatArray, bottoms: FloatArray, faded: Set<Long>, hidden: Set<Long>): Int {
        gen++
        content = Content(gen, strokes, tops, bottoms, faded, hidden, Ui.dp(context, 1f))
        paint()
        return gen
    }

    /** Only some strokes hidden or shown differently (a selection being dragged): same layout, painted again. */
    fun setHidden(hidden: Set<Long>) {
        val c = content ?: return
        if (c.hidden == hidden) return
        gen++
        content = Content(gen, c.strokes, c.tops, c.bottoms, c.faded, hidden, c.width)
        paint()
    }

    fun setScroll(s: Float) {
        scroll = s
        val p = painted
        val h = height.toFloat()
        // painted far enough around the screen: just slide; near the edge of it: paint more
        if (p == null || s < p.top + 0.1f * h || s + h > p.top + p.ink.height - 0.1f * h) paint()
        invalidate()
    }

    /** Paints the newest content around the current scroll, in the background; the newest request wins. */
    private fun paint() {
        val c = content ?: return
        if (width <= 0 || height <= 0) { post { paint() }; return }
        next.set(c to scroll)
        if (painting) return
        painting = true
        val w = width
        val h = height
        painter.execute(object : Runnable {
            override fun run() {
                val job = next.getAndSet(null)
                if (job == null) { main.post { painting = false; if (next.get() != null) paint() }; return }
                val (ct, s) = job
                val result = Perf.span("paint_ink", cause = null) { span -> render(ct, s, w, h).also { span?.put("strokes", ct.strokes.size) } }
                main.post {
                    // the old masks are left to the collector: the drawing thread may still be showing them
                    painted = result
                    invalidate()
                    if (result.gen > shownGen) { shownGen = result.gen; onShown?.invoke(result.gen) }
                }
                // anything asked for meanwhile
                if (next.get() != null) painter.execute(this) else main.post { painting = false; if (next.get() != null) paint() }
            }
        })
    }

    private fun render(c: Content, s: Float, w: Int, h: Int): Painted {
        // the screen and some way above and below (no taller than a texture can be)
        val span = minOf(h * 2.2f, 4000f)
        val top = s - (span - h) / 2f
        val ih = span.toInt()
        val ink = Bitmap.createBitmap(w, ih, Bitmap.Config.ALPHA_8)
        val doodle = Bitmap.createBitmap(w, ih, Bitmap.Config.ALPHA_8)
        val ci = Canvas(ink)
        val cd = Canvas(doodle)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val bottom = top + ih
        for (i in c.strokes.indices) {
            val st = c.strokes[i]
            if (st.id in c.hidden || c.bottoms[i] < top - 20 || c.tops[i] > bottom + 20 || st.points.isEmpty()) continue
            // about as heavy as the canvas draws it: the stroke's width, thicker where you pressed harder
            var pr = 0f
            for (p in st.points) pr += p.pressure
            pr /= st.points.size
            pen.strokeWidth = maxOf(c.width, st.width * (0.55f + 0.9f * pr.coerceIn(0f, 1f)))
            pen.alpha = if (st.id in c.faded) 0x38 else 0xff
            val path = Path()
            st.points.forEachIndexed { k, p -> if (k == 0) path.moveTo(p.x, p.y - top) else path.lineTo(p.x, p.y - top) }
            if (st.points.size == 1) path.lineTo(st.points[0].x + 0.1f, st.points[0].y - top)
            (if (st.tags[Tags.KIND] == Tags.DOODLE) cd else ci).drawPath(path, pen)
        }
        return Painted(c.gen, top, ink, doodle)
    }

    override fun onDraw(canvas: Canvas) {
        val p = painted ?: return
        val y = p.top - scroll
        canvas.drawBitmap(p.ink, 0f, y, inkPaint)
        canvas.drawBitmap(p.doodle, 0f, y, doodlePaint)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) paint()
    }

    fun release() {
        painter.shutdownNow()
        painted = null
    }
}
