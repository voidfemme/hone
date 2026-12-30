package dev.voidfemme.hone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.View
import dev.voidfemme.hone.core.Damage
import dev.voidfemme.hone.core.Deco
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.ink.InkStroke
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * The document's ink, painted once and slid on scroll. Handing every stroke to the ink
 * canvas on each change repainted all of them every time (0.3 to 0.7 s on a long
 * document, on the screen thread, for every pen stroke and every scroll step); here the
 * ink is painted in the background into two masks (writing and drawings) covering the
 * screen and some way above and below it, and the screen just shows them, offset by the
 * scroll, in the theme's colours. Only a change to the layout paints again, and then only
 * where the page looks different ([PageInk]).
 *
 * Masks are one byte a pixel and take their colour when shown, so a theme change costs
 * nothing. Ink you coloured goes on a full-colour layer, made only when there is some.
 * Highlights, heading bands, link marks and ruled lines are a few rectangles and lines,
 * drawn straight onto the screen each frame in the theme's colours.
 */
class DocInkView(context: Context) : View(context) {

    /** The ink as [PageInk] paints it, and the [shapes] drawn straight onto the screen. */
    private class Content(val ink: PageInk.Content, val shapes: List<Shape>) {
        val gen get() = ink.gen
        val hidden get() = ink.hidden
        /** The same, with only [hidden] left out. */
        fun hiding(gen: Int, hidden: Set<Long>) = with(gen, hidden, ink.gone, ink.cut)
        /** The same, without what the eraser has taken. */
        fun rubbed(gen: Int, gone: Map<Long, List<ClosedRange<Double>>>, cut: Map<Long, Damage.Cut>) = with(gen, hidden, gone, cut)
        private fun with(gen: Int, hidden: Set<Long>, gone: Map<Long, List<ClosedRange<Double>>>, cut: Map<Long, Damage.Cut>) =
            Content(PageInk.Content(gen, ink.strokes, ink.tops, ink.bottoms, ink.faded, hidden, ink.width, ink.zoom, ink.across, ink.drawn, gone, cut), shapes)
    }
    /** A highlight, heading band or link mark: a line from (x0, y0) to (x1, y1), [w] thick (document px). */
    private class Shape(val kind: String, val x0: Float, val y0: Float, val x1: Float, val y1: Float, val w: Float, val color: Int?, val level: Int, val id: Long,
                        /** A tick's points (x, y, x, y…). */ val pts: FloatArray? = null)

    /**
     * Page layout: each sheet of paper (document px). Around and between them the page is
     * washed faintly, like a desk, and each sheet has a fine rule at its edge: flat, no shadow.
     * Empty: the document flows, no sheets.
     */
    var sheets: List<RectF> = emptyList()
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Page layout: the box of text the cursor or selection is in (document px), ruled faintly; null: none. */
    var frameMark: RectF? = null
        set(v) { if (field != v) { field = v; invalidate() } }

    /** Lines like a notebook's, at each line of writing and on down the page (document px); null: none. */
    /** The rule of the margin for marks (document px), or null while it is hidden. */
    var marginRule: Float? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    var ruled: RuledLines? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Where lines of writing sit ([baselines], document px) and how far apart lines are. */
    data class RuledLines(val baselines: List<Float>, val step: Float,
        /** Grid mode: also upright lines this far apart (px), from [left]; 0 for none. */
        val cell: Float = 0f, val left: Float = 0f)

    // a layout can arrive just after the screen has closed, when there is nothing left to paint it on: it is dropped
    private val painter = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue(),
        { r -> Thread(r, "ink-paint").apply { priority = Thread.NORM_PRIORITY } }, ThreadPoolExecutor.DiscardPolicy())
    private val main = Handler(Looper.getMainLooper())
    private val next = AtomicReference<Triple<Content, Float, Float>?>(null)
    @Volatile private var content: Content? = null
    private var painted: PageInk.Painted? = null
    /** What [painted] took the place of: its memory is used again once the screen has moved on from it. */
    private var retiring: PageInk.Painted? = null
    private val pageInk = PageInk()
    private var gen = 0
    private var scroll = 0f
    private var across = 0f
    private var painting = false
    /** [blooms] as the painter may see them. */
    @Volatile private var blooming = emptyList<Bloom>()

    /** Called (screen thread) once the ink of layout [gen] is on screen. */
    var onShown: ((Int) -> Unit)? = null
    /** The newest layout painted and shown. */
    var shownGen = 0
        private set

    private val inkPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val doodlePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val colourPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dash = android.graphics.DashPathEffect(floatArrayOf(6f, 5f), 0f)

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

    /** Where pictures' files are (the app's images folder). */
    var imagesDir: java.io.File? by pageInk::imagesDir

    private fun shapesOf(strokes: List<InkStroke>): List<Shape> = strokes.mapNotNull { st ->
        val d = st.tags[Tags.DECO] ?: return@mapNotNull null
        if (d != Deco.HIGHLIGHT && d != Deco.BAND && d != Deco.LINK && d != Deco.TICK) return@mapNotNull null
        val a = st.points.first(); val b = st.points.last()
        Shape(d, a.x, a.y, b.x, b.y, st.width, st.tags[Tags.INK]?.toIntOrNull(), st.tags[Deco.LEVEL]?.toIntOrNull() ?: 1, st.id,
            if (d == Deco.TICK) FloatArray(st.points.size * 2) { k -> if (k % 2 == 0) st.points[k / 2].x else st.points[k / 2].y } else null)
    }

    // ---------------- motion ----------------

    /**
     * Words gliding to where the new layout puts them: each [Move]'s strokes (as laid out,
     * in document px) drawn from [Move.from] towards [Move.to], their own box, over [ms].
     * They're left out of the painted layer until they arrive, then painted in again.
     */
    class Move(val strokes: List<InkStroke>, val from: dev.voidfemme.hone.core.Box, val to: dev.voidfemme.hone.core.Box,
               /** Words just typed: they land with the cursor's soft settle ([CursorMotion]) instead of the usual glide. */
               val soft: Boolean = false)
    private class Motion(val moves: List<Move>, val ids: Set<Long>, val ms: Long, val gen: Int) {
        var start = 0L
        var released = false
        var releaseGen = Int.MAX_VALUE
        val paths: List<List<Pair<Path, Paint>>> = moves.map { m -> InkPaths.of(m.strokes) }
    }
    private var motion: Motion? = null

    /** New ink (a new layout). Returns its number, for [onShown]. [moves]: words to glide into place. */
    fun setContent(strokes: List<InkStroke>, tops: FloatArray, bottoms: FloatArray, faded: Set<Long>, hidden: Set<Long>,
                   moves: List<Move> = emptyList(), ms: Long = 260, zoom: Float = 1f, across: Float = 0f, drawn: Set<Long> = emptySet()): Int {
        gen++
        val m = if (moves.isEmpty()) null else Motion(moves, moves.flatMapTo(HashSet()) { mv -> mv.strokes.map { it.id } }, ms, gen)
        // a new layout ends any glide still going (its words are painted where they now are)
        motion = m
        // a fill that has changed since is shown as it is
        if (blooms.any { it.began != 0L }) { val by = strokes.filter { it.filled }.associateBy { it.id }; blooms = blooms.filter { b -> b.began == 0L || b.holds(by[b.stroke]?.takeIf { it.id !in hidden }, zoom) } }
        content = Content(PageInk.Content(gen, strokes, tops, bottoms, faded, hidden + (m?.ids ?: emptySet()), Ui.dp(context, 1f), zoom, across, drawn), shapesOf(strokes))
        paint()
        if (m != null) invalidate()
        return gen
    }

    /** Only some strokes hidden or shown differently (a selection being dragged): same layout, painted again. */
    fun setHidden(hidden: Set<Long>) {
        val c = content ?: return
        // words still gliding stay out of the painted layer until they arrive
        val all = motion?.takeIf { !it.released }?.let { hidden + it.ids } ?: hidden
        if (c.hidden == all) return
        blooms = blooms.filter { it.began == 0L || it.stroke !in all }
        gen++
        content = c.hiding(gen, all)
        paint()
    }

    /**
     * What the eraser has taken so far, by stroke ([dev.voidfemme.hone.core.Rubbing.joined]): same layout, and only those
     * stretches are painted again. It holds until the next [setContent], which has the ink as it is then.
     */
    fun setGone(gone: Map<Long, List<ClosedRange<Double>>>, cut: Map<Long, Damage.Cut> = emptyMap()) {
        val c = content ?: return
        if (c.ink.gone.isEmpty() && gone.isEmpty() && c.ink.cut.isEmpty() && cut.isEmpty()) return
        blooms = blooms.filter { it.began == 0L || it.stroke !in cut }
        gen++
        content = c.rubbed(gen, gone, cut)
        paint()
    }

    // ---------------- filling ----------------

    /** Shapes being filled, and drops waiting for theirs. */
    private var blooms = emptyList<Bloom>()

    /** The pen touched the page at ([x], [y]) (document px) to fill in [colour]: a drop there. Then [bloom] or [lift]. Null when things aren't to move. */
    fun drop(x: Float, y: Float, colour: Int): Bloom? {
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return null
        return Bloom(x, y, colour).also { blooms = blooms + it; invalidate() }
    }
    /** Those that know what they fill and wait for it to be painted. */
    internal val waiting get() = blooms.filter { it.stroke != 0L && it.began == 0L }
    /** There was nothing for [b] to fill, or it is no longer wanted. */
    fun lift(b: Bloom) { blooms = blooms - b; invalidate() }

    /** Painter thread: how the ink of those of [waiting] that are new in [ink] will spread, over the page as it was painted last. */
    private fun spreads(waiting: List<Bloom>, ink: PageInk.Content, theme: Theme): List<Pair<Bloom, Bloom.Spread?>> = waiting.mapNotNull { b ->
        if (b.stroke == 0L || b.began != 0L || b.live) return@mapNotNull null
        val st = ink.strokes.firstOrNull { it.id == b.stroke && it.filled && it.tags[Tags.INK] == b.ink } ?: return@mapNotNull null
        val old = pageInk.latest
        if (old == null || old.zoom != ink.zoom || old.theme !== theme || st.id in ink.hidden) return@mapNotNull b to null
        val part = Bloom.around(st)
        if (!part.intersect(old.left, old.top, old.left + old.ink.width, old.top + old.ink.height)) return@mapNotNull b to null
        val was = android.graphics.Bitmap.createBitmap(part.width().toInt(), part.height().toInt(), android.graphics.Bitmap.Config.ARGB_8888)
        Canvas(was).let { c -> c.translate(-part.left, -part.top); layers(c, old) }
        b to Bloom.spread(st, b.fromX, b.fromY, ink.zoom, part, was, Ui.dp(context, 1f))
    }

    private fun layers(canvas: Canvas, p: PageInk.Painted) {
        canvas.drawBitmap(p.ink, p.left, p.top, inkPaint)
        p.doodle?.let { canvas.drawBitmap(it, p.left, p.top, doodlePaint) }
        p.colour?.let { canvas.drawBitmap(it, p.left, p.top, colourPaint) }
    }

    /** [p] with what is being filled only as far as the ink has got. */
    private fun drawBlooming(canvas: Canvas, p: PageInk.Painted) {
        val going = blooms.filter { it.began != 0L && !it.live }
        val all = going.mapNotNull { it.box }.fold(RectF()) { r, b -> r.apply { union(b) } }
        canvas.save(); canvas.clipOutRect(all); layers(canvas, p); canvas.restore()
        canvas.save(); canvas.clipRect(all)
        canvas.saveLayer(all, null); layers(canvas, p); for (b in going) b.hold(canvas); canvas.restore()
        canvas.restore()
    }

    /** Whether words are gliding right now. */
    val moving get() = motion != null

    private fun drawMotion(canvas: Canvas) {
        val m = motion ?: return
        // starts once the layer without them is on screen (until then the old one shows them where they were)
        if (shownGen < m.gen) { postInvalidateOnAnimation(); return }
        val now = android.os.SystemClock.uptimeMillis()
        if (m.start == 0L) m.start = now
        val raw = ((now - m.start).toFloat() / m.ms).coerceIn(0f, 1f)
        // eased: quick off the mark, settling gently
        val t0 = 1f - (1f - raw) * (1f - raw) * (1f - raw)
        val settle = android.view.animation.DecelerateInterpolator(2f)   // soft, no bounce (CursorMotion has none now)
        for ((i, mv) in m.moves.withIndex()) {
            val t = if (mv.soft) settle.getInterpolation(raw) else t0
            val sx = if (mv.to.width > 1) (mv.from.width / mv.to.width).toFloat() else 1f
            val sy = if (mv.to.height > 1) (mv.from.height / mv.to.height).toFloat() else sx
            val kx = (1 - t) * sx + t
            val ky = (1 - t) * sy + t
            val ox = (1 - t) * (mv.from.minX - mv.to.minX * sx).toFloat()
            val oy = (1 - t) * (mv.from.minY - mv.to.minY * sy).toFloat()
            val save = canvas.save()
            canvas.translate(ox, oy - scroll)
            canvas.scale(kx, ky)
            for ((path, paint) in m.paths[i]) canvas.drawPath(path, paint)
            canvas.restoreToCount(save)
        }
        if (raw < 1f) { postInvalidateOnAnimation(); return }
        // arrived: painted in again; drawn here until that layer is on screen
        if (!m.released) {
            m.released = true
            val c = content
            if (c != null) {
                gen++
                content = c.hiding(gen, c.hidden - m.ids)
                m.releaseGen = gen
                paint()
            }
        }
        if (shownGen >= m.releaseGen) { motion = null; invalidate() } else postInvalidateOnAnimation()
    }

    fun setScroll(s: Float, x: Float) {
        scroll = s; across = x
        val p = painted
        val h = height.toFloat()
        // painted far enough around the screen: just slide; well before the edge of it: paint more
        if (p == null || !p.covers(x, s, width.toFloat(), h)) paint()
        invalidate()
    }

    /** Paints the newest content around the current scroll, in the background; the newest request wins. */
    private fun paint() {
        val c = content ?: return
        if (width <= 0 || height <= 0) { post { paint() }; return }
        next.set(Triple(c, across, scroll)); blooming = blooms
        if (painting) return
        painting = true
        val w = width
        val h = height
        painter.execute(object : Runnable {
            override fun run() {
                val job = next.getAndSet(null)
                if (job == null) { main.post { painting = false; if (next.get() != null) paint() }; return }
                val (ct, x, s) = job
                val theme = Ui.theme
                val spread = blooming.takeIf { it.isNotEmpty() }?.let { runCatching { spreads(it, ct.ink, theme) }.getOrNull() }.orEmpty()
                val result = Perf.span("paint_ink", cause = null) { span ->
                    pageInk.paint(ct.ink, x, s, w, h, theme).also {
                        // [painted]: how much of the page was painted again, percent
                        span?.put("strokes", ct.ink.strokes.size); span?.put("painted", (it.share * 100).toInt())
                    }
                }
                main.post {
                    // the drawing thread may still be showing the old masks: see onDraw
                    if (painted !== result) retiring = painted
                    painted = result
                    for ((b, sp) in spread) if (b in blooms && b.began == 0L && !b.live) { if (sp == null) blooms = blooms - b else b.begin(sp) }
                    invalidate()
                    if (result.gen > shownGen) { shownGen = result.gen; onShown?.invoke(result.gen) }
                }
                // anything asked for meanwhile
                if (next.get() != null) painter.execute(this) else main.post { painting = false; if (next.get() != null) paint() }
            }
        })
    }

    override fun onDraw(canvas: Canvas) {
        val t = Ui.theme
        if (sheets.isNotEmpty()) drawSheets(canvas, t)
        ruled?.let { drawRuled(canvas, it, t) }
        marginRule?.let { x ->
            shapePaint.pathEffect = null; shapePaint.strokeWidth = maxOf(1f, Ui.dp(context, 0.75f)); shapePaint.color = HexColor.withAlpha(t.ink, 0x44)
            canvas.drawLine(x - across, 0f, x - across, height.toFloat(), shapePaint)
        }
        canvas.save(); canvas.translate(-across, 0f)
        val c = content
        // highlights and heading bands behind the ink
        if (c != null) for (s in c.shapes) {
            if (s.kind == Deco.LINK || s.kind == Deco.TICK || s.id in c.hidden) continue
            shapePaint.pathEffect = null
            shapePaint.strokeCap = Paint.Cap.BUTT
            shapePaint.strokeWidth = s.w
            shapePaint.color = if (s.kind == Deco.BAND) HexColor.withAlpha(t.accent, BAND_ALPHA[(s.level - 1).coerceIn(0, 3)])
                else (s.color ?: 0x66ffd54f)
            canvas.drawLine(s.x0, s.y0 - scroll, s.x1, s.y1 - scroll, shapePaint)
        }
        val p = painted
        if (p != null) {
            // painted at another zoom: it stands in, larger or smaller, until the new one is ready
            val k = (c?.ink?.zoom ?: p.zoom) / p.zoom
            canvas.save(); canvas.translate(0f, -scroll); canvas.scale(k, k)
            blooms = blooms.filterNot { it.over() }
            if (k == 1f && blooms.any { it.began != 0L && !it.live }) drawBlooming(canvas, p) else layers(canvas, p)
            for (b in blooms) if (b.began == 0L) b.drop(canvas, Ui.dp(context, 1f))
            if (blooms.isNotEmpty()) postInvalidateOnAnimation()
            canvas.restore()
            // by the next frame this one has been handed over, so nothing shows the masks before these any more
            retiring?.let { old -> retiring = null; if (canvas.isHardwareAccelerated) postOnAnimation { pageInk.recycle(old) } }
        }
        drawMotion(canvas)
        // ticks in done to-dos: in the accent colour, over the faint line
        if (c != null) for (s in c.shapes) {
            val p = s.pts ?: continue
            if (s.id in c.hidden || p.size < 4) continue
            shapePaint.pathEffect = null
            shapePaint.strokeCap = Paint.Cap.ROUND
            shapePaint.strokeJoin = Paint.Join.ROUND
            shapePaint.strokeWidth = maxOf(Ui.dp(context, 1.5f), s.w)
            shapePaint.color = HexColor.withAlpha(t.strong, 0xff)
            val path = Path()
            path.moveTo(p[0], p[1] - scroll)
            var k = 2
            while (k + 1 < p.size) { path.lineTo(p[k], p[k + 1] - scroll); k += 2 }
            canvas.drawPath(path, shapePaint)
        }
        // links: a fine dashed line in the link colour (blue: a way to somewhere else)
        if (c != null) for (s in c.shapes) {
            if (s.kind != Deco.LINK || s.id in c.hidden) continue
            shapePaint.pathEffect = dash
            shapePaint.strokeCap = Paint.Cap.BUTT
            shapePaint.strokeWidth = maxOf(Ui.dp(context, 1f), s.w)
            shapePaint.color = HexColor.withAlpha(t.link, 0xff)
            canvas.drawLine(s.x0, s.y0 - scroll, s.x1, s.y1 - scroll, shapePaint)
        }
        shapePaint.pathEffect = null
        canvas.restore()
    }

    /** The sheets of paper: a faint wash off the paper, a fine rule round each sheet, the marked box's outline. */
    private fun drawSheets(canvas: Canvas, t: Theme) {
        shapePaint.pathEffect = null
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = HexColor.withAlpha(t.text, 0x14)
        val w = width.toFloat(); val h = height.toFloat()
        // the wash: everything but the sheets on screen, as bands between them
        var y = 0f
        for (r0 in sheets) {
            val r = RectF(r0.left - across, r0.top, r0.right - across, r0.bottom)
            val top = r.top - scroll; val bottom = r.bottom - scroll
            if (bottom < 0f) { y = maxOf(y, bottom); continue }
            if (top > h) break
            if (top > y) canvas.drawRect(0f, y, w, top, shapePaint)
            if (r.left > 0f) canvas.drawRect(0f, maxOf(top, 0f), r.left, minOf(bottom, h), shapePaint)
            if (r.right < w) canvas.drawRect(r.right, maxOf(top, 0f), w, minOf(bottom, h), shapePaint)
            y = bottom
        }
        if (y < h) canvas.drawRect(0f, maxOf(y, 0f), w, h, shapePaint)
        shapePaint.style = Paint.Style.STROKE
        shapePaint.strokeWidth = maxOf(1f, Ui.dp(context, (t.rule * 0.75).toFloat()))
        shapePaint.color = HexColor.withAlpha(t.text, 0x66)
        for (r in sheets) {
            if (r.bottom - scroll < 0f || r.top - scroll > h) continue
            canvas.drawRect(r.left - across, r.top - scroll, r.right - across, r.bottom - scroll, shapePaint)
        }
        frameMark?.let { r ->
            shapePaint.strokeWidth = maxOf(1f, Ui.dp(context, 1f))
            shapePaint.color = HexColor.withAlpha(t.text, 0x30)
            shapePaint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(Ui.dp(context, 4f), Ui.dp(context, 4f)), 0f)
            canvas.drawRect(r.left - across, r.top - scroll, r.right - across, r.bottom - scroll, shapePaint)
            shapePaint.pathEffect = null
        }
        shapePaint.style = Paint.Style.STROKE
    }

    /** Faint lines at each line of writing, between paragraphs, and on down the page past the end. */
    private fun drawRuled(canvas: Canvas, r: RuledLines, t: Theme) {
        if (r.step <= 1f) return
        shapePaint.pathEffect = null
        shapePaint.strokeWidth = maxOf(1f, Ui.dp(context, 0.75f))
        shapePaint.color = HexColor.withAlpha(t.ink, 0x22)
        val top = scroll
        val bottom = scroll + height
        fun line(y: Float) { if (y in top..bottom) canvas.drawLine(0f, y - scroll, width.toFloat(), y - scroll, shapePaint) }
        // grid mode: squares all over the page, like a grid notebook's: upright lines a cell
        // apart from the margin, level ones a cell apart through the first line of writing
        if (r.cell > 1f) {
            var x = r.left - across
            while (x < 0f) x += r.cell
            while (x > r.cell) x -= r.cell
            while (x < width) { canvas.drawLine(x, 0f, x, height.toFloat(), shapePaint); x += r.cell }
            val first = r.baselines.firstOrNull() ?: (r.step * 2)
            var y = first - kotlin.math.floor((first - top) / r.cell) * r.cell
            while (y <= bottom) { line(y); y += r.cell }
            return
        }
        val bs = r.baselines
        if (bs.isEmpty()) { var y = r.step * 2; while (y < bottom) { line(y); y += r.step }; return }
        for (i in bs.indices) {
            line(bs[i])
            // a wide gap (between paragraphs, empty lines): lines up from the next one, a line apart
            if (i + 1 < bs.size) {
                var y = bs[i + 1] - r.step
                while (y > bs[i] + 0.8f * r.step) { line(y); y -= r.step }
            }
        }
        var y = bs.last() + r.step
        while (y < bottom) { line(y); y += r.step }
    }

    private companion object {
        /** A heading band's strength by level (1 is the strongest). */
        val BAND_ALPHA = intArrayOf(0x2a, 0x20, 0x18, 0x12)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) paint()
    }

    fun release() {
        painter.shutdownNow()
        painted = null
        retiring = null
        pageInk.trim()
    }

    /** Out of sight: the spare masks go (they are made again when needed). */
    fun trim() {
        retiring = null
        pageInk.trim()
    }
}
