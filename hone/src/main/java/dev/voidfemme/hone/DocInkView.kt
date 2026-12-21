package dev.voidfemme.hone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.View
import dev.voidfemme.hone.core.Deco
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Tags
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
 * nothing. Ink you coloured goes on a full-colour layer, made only when there is some.
 * Highlights, heading bands, link marks and ruled lines are a few rectangles and lines,
 * drawn straight onto the screen each frame in the theme's colours.
 */
class DocInkView(context: Context) : View(context) {

    /** The ink, laid out from the document's top; strokes in [faded] are drawn faint, ones in [hidden] not at all. */
    private class Content(val gen: Int, val strokes: List<InkStroke>, val tops: FloatArray, val bottoms: FloatArray,
                          val faded: Set<Long>, val hidden: Set<Long>, val width: Float, val shapes: List<Shape>, val coloured: Boolean)
    /** A painted stretch of the document, from [top] to [top] + height (document px). [colour]: ink you coloured, if any. */
    private class Painted(val gen: Int, val top: Float, val ink: Bitmap, val doodle: Bitmap, val colour: Bitmap?)
    /** A highlight, heading band or link mark: a line from (x0, y0) to (x1, y1), [w] thick (document px). */
    private class Shape(val kind: String, val x0: Float, val y0: Float, val x1: Float, val y1: Float, val w: Float, val color: Int?, val level: Int, val id: Long,
                        /** A tick's points (x, y, x, y…). */ val pts: FloatArray? = null)

    /**
     * The margin where ↑ ↓ and other margin gestures go: the x of its inner edge, and
     * whether it's on the right. Shown as a faint wash and a dotted line; null: not shown.
     */
    var gestureMargin: Pair<Float, Boolean>? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    private val marginDash = android.graphics.DashPathEffect(floatArrayOf(2f, 7f), 0f)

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
    var ruled: RuledLines? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Where lines of writing sit ([baselines], document px) and how far apart lines are. */
    data class RuledLines(val baselines: List<Float>, val step: Float,
        /** Grid mode: also upright lines this far apart (px), from [left]; 0 for none. */
        val cell: Float = 0f, val left: Float = 0f)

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
    var imagesDir: java.io.File? = null

    /** Pictures decoded at about the size they're shown, newest kept (painter thread only). */
    private val pictures = object : LinkedHashMap<String, android.graphics.Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, android.graphics.Bitmap>?) = size > 12
    }

    /** [name] decoded to about [w] × [h] px (a power-of-two shrink of the file, so it stays sharp). */
    private fun picture(name: String, w: Int, h: Int): android.graphics.Bitmap? {
        val dir = imagesDir ?: return null
        val f = java.io.File(dir, name)
        if (!f.isFile || w <= 0 || h <= 0) return null
        val key = "$name@${w / 64}x${h / 64}"
        pictures[key]?.let { return it }
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
        val b = android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        pictures[key] = b
        return b
    }

    /** Whether [st] is painted into a mask in the theme's ink (its own strokes, underlines and strikes without a colour of their own). */
    private fun inMask(st: InkStroke): Boolean {
        if (st.tags.containsKey(Tags.INK) || st.tags[Tags.KIND] == Tags.PICTURE) return false
        val d = st.tags[Tags.DECO] ?: return true
        return d == Deco.UNDERLINE || d == Deco.STRIKE || d == Deco.QUOTE || d == Deco.TODO
    }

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
        val paths: List<List<Pair<Path, Paint>>> = moves.map { m -> pathsOf(m.strokes) }
        /** Typeface words are filled (one even-odd path per colour, so an o stays open), like the painted page; other ink is stroked. */
        private fun pathsOf(strokes: List<InkStroke>): List<Pair<Path, Paint>> {
            val out = ArrayList<Pair<Path, Paint>>()
            val fills = LinkedHashMap<Int, Pair<Path, Paint>>()
            for (st in strokes) {
                if (FontInk.isFont(st)) {
                    val (p, _) = fills.getOrPut(paintOf(st).color) {
                        Path().apply { fillType = Path.FillType.EVEN_ODD } to Paint(paintOf(st)).apply { style = Paint.Style.FILL_AND_STROKE; strokeWidth *= 0.5f }
                    }
                    FontInk.addTo(p, st)
                } else out.add(pathOf(st) to paintOf(st))
            }
            out.addAll(fills.values)
            return out
        }
        private fun pathOf(st: InkStroke) = Path().apply {
            st.points.forEachIndexed { k, p -> if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            if (st.points.size == 1) lineTo(st.points[0].x + 0.1f, st.points[0].y)
        }
        private fun paintOf(st: InkStroke) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            var pr = 0f
            for (p in st.points) pr += p.pressure
            pr /= maxOf(1, st.points.size)
            strokeWidth = maxOf(1f, st.width * (0.55f + 0.9f * pr.coerceIn(0f, 1f)))
            color = st.tags[Tags.INK]?.toIntOrNull()?.let { HexColor.withAlpha(it, 0xff) }
                ?: if (st.tags[Tags.KIND] == Tags.DOODLE) Ui.theme.doodleInk else Ui.theme.ink
            if (st.tags[Deco.MUTED] == "1") alpha = 0x50
        }
    }
    private var motion: Motion? = null

    /** New ink (a new layout). Returns its number, for [onShown]. [moves]: words to glide into place. */
    fun setContent(strokes: List<InkStroke>, tops: FloatArray, bottoms: FloatArray, faded: Set<Long>, hidden: Set<Long>,
                   moves: List<Move> = emptyList(), ms: Long = 260): Int {
        gen++
        val m = if (moves.isEmpty()) null else Motion(moves, moves.flatMapTo(HashSet()) { mv -> mv.strokes.map { it.id } }, ms, gen)
        // a new layout ends any glide still going (its words are painted where they now are)
        motion = m
        content = Content(gen, strokes, tops, bottoms, faded, hidden + (m?.ids ?: emptySet()), Ui.dp(context, 1f), shapesOf(strokes),
            strokes.any { (it.tags.containsKey(Tags.INK) && it.tags[Tags.DECO] != Deco.HIGHLIGHT) || it.tags[Tags.KIND] == Tags.PICTURE })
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
        gen++
        content = Content(gen, c.strokes, c.tops, c.bottoms, c.faded, all, c.width, c.shapes, c.coloured)
        paint()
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
                content = Content(gen, c.strokes, c.tops, c.bottoms, c.faded, c.hidden - m.ids, c.width, c.shapes, c.coloured)
                m.releaseGen = gen
                paint()
            }
        }
        if (shownGen >= m.releaseGen) { motion = null; invalidate() } else postInvalidateOnAnimation()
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
        val colour = if (c.coloured) Bitmap.createBitmap(w, ih, Bitmap.Config.ARGB_8888) else null
        val cc = colour?.let { Canvas(it) }
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val bottom = top + ih
        // typeface letters are filled shapes, not outlines: their contours gather here, drawn together
        // (even-odd, so the inside of an o stays open) when something else comes or the strokes end
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL_AND_STROKE; strokeJoin = Paint.Join.ROUND }
        var fillPath: Path? = null
        var fillOn: Canvas? = null
        fun flushFill() {
            val fp = fillPath; val on = fillOn
            if (fp != null && on != null) on.drawPath(fp, fillPaint)
            fillPath = null; fillOn = null
        }
        for (i in c.strokes.indices) {
            val st = c.strokes[i]
            if (st.id in c.hidden || c.bottoms[i] < top - 20 || c.tops[i] > bottom + 20 || st.points.isEmpty()) continue
            // a picture: drawn into its frame, in full colour
            if (st.tags[Tags.KIND] == Tags.PICTURE) {
                // the frame may be turned: the picture is drawn upright into it, then turned about its middle
                val pf = dev.voidfemme.hone.core.FigureRotate.pictureFrame(st)
                val xs = st.points.map { it.x }; val ys = st.points.map { it.y }
                val dst = if (pf != null) android.graphics.RectF(pf.cx - pf.w / 2, pf.cy - pf.h / 2 - top, pf.cx + pf.w / 2, pf.cy + pf.h / 2 - top)
                    else android.graphics.RectF(xs.min(), ys.min() - top, xs.max(), ys.max() - top)
                val bmp = st.tags[Tags.IMAGE]?.let { picture(it, dst.width().toInt(), dst.height().toInt()) }
                if (cc != null) {
                    cc.save()
                    if (pf != null && pf.angle != 0f) cc.rotate(Math.toDegrees(pf.angle.toDouble()).toFloat(), dst.centerX(), dst.centerY())
                    if (bmp != null) cc.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG).apply { if (st.id in c.faded) alpha = 0x60 })
                    else {
                        // not there (deleted, or not copied over): its frame, so the space shows
                        pen.color = Ui.theme.ink; pen.alpha = 0x50; pen.strokeWidth = maxOf(c.width, 2f)
                        cc.drawRect(dst, pen)
                    }
                    cc.restore()
                }
                continue
            }
            val mask = inMask(st)
            val decor = st.tags[Tags.KIND] == Tags.DECOR
            if (!mask && (cc == null || decor && st.tags[Tags.DECO] !in COLOURED_DECOR)) continue
            if (decor) pen.strokeWidth = maxOf(c.width, st.width) else {
                // about as heavy as the canvas draws it: the stroke's width, thicker where you pressed harder
                var pr = 0f
                for (p in st.points) pr += p.pressure
                pr /= st.points.size
                pen.strokeWidth = maxOf(c.width, st.width * (0.55f + 0.9f * pr.coerceIn(0f, 1f)))
            }
            // faded (being rewritten) or muted (a ticked to-do's line)
            val faded = st.id in c.faded || st.tags[Deco.MUTED] == "1"
            if (mask) pen.color = 0xff000000.toInt() else pen.color = st.tags[Tags.INK]?.toIntOrNull()?.let { HexColor.withAlpha(it, 0xff) } ?: Ui.theme.ink
            pen.alpha = if (faded) 0x38 else 0xff
            if (!decor && st.points.size >= 3 && st.tags[Tags.FONT] != null) {
                val target = when { !mask -> cc!!; st.tags[Tags.KIND] == Tags.DOODLE -> cd; else -> ci }
                if (fillOn !== target || fillPaint.color != pen.color || fillPaint.alpha != pen.alpha) flushFill()
                fillPaint.color = pen.color; fillPaint.alpha = pen.alpha
                fillPaint.strokeWidth = pen.strokeWidth * 0.5f
                val fp = fillPath ?: Path().also { it.fillType = Path.FillType.EVEN_ODD; fillPath = it; fillOn = target }
                st.points.forEachIndexed { k, p -> if (k == 0) fp.moveTo(p.x, p.y - top) else fp.lineTo(p.x, p.y - top) }
                fp.close()
                continue
            }
            flushFill()
            val path = Path()
            st.points.forEachIndexed { k, p -> if (k == 0) path.moveTo(p.x, p.y - top) else path.lineTo(p.x, p.y - top) }
            if (st.points.size == 1) path.lineTo(st.points[0].x + 0.1f, st.points[0].y - top)
            when {
                !mask -> cc!!.drawPath(path, pen)
                st.tags[Tags.KIND] == Tags.DOODLE -> cd.drawPath(path, pen)
                else -> ci.drawPath(path, pen)
            }
        }
        flushFill()
        return Painted(c.gen, top, ink, doodle, colour)
    }

    override fun onDraw(canvas: Canvas) {
        val t = Ui.theme
        gestureMargin?.let { (edge, right) ->
            // a faint wash over the margin, a dotted line at its edge
            shapePaint.pathEffect = null
            shapePaint.style = Paint.Style.FILL
            shapePaint.color = HexColor.withAlpha(t.text, 0x08)
            if (right) canvas.drawRect(edge, 0f, width.toFloat(), height.toFloat(), shapePaint)
            else canvas.drawRect(0f, 0f, edge, height.toFloat(), shapePaint)
            shapePaint.style = Paint.Style.STROKE
            shapePaint.pathEffect = marginDash
            shapePaint.strokeCap = Paint.Cap.ROUND
            shapePaint.strokeWidth = Ui.dp(context, 1.2f)
            shapePaint.color = HexColor.withAlpha(t.text, 0x40)
            canvas.drawLine(edge, 0f, edge, height.toFloat(), shapePaint)
            shapePaint.pathEffect = null
        }
        if (sheets.isNotEmpty()) drawSheets(canvas, t)
        ruled?.let { drawRuled(canvas, it, t) }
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
            val y = p.top - scroll
            canvas.drawBitmap(p.ink, 0f, y, inkPaint)
            canvas.drawBitmap(p.doodle, 0f, y, doodlePaint)
            p.colour?.let { canvas.drawBitmap(it, 0f, y, colourPaint) }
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
    }

    /** The sheets of paper: a faint wash off the paper, a fine rule round each sheet, the marked box's outline. */
    private fun drawSheets(canvas: Canvas, t: Theme) {
        shapePaint.pathEffect = null
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = HexColor.withAlpha(t.text, 0x14)
        val w = width.toFloat(); val h = height.toFloat()
        // the wash: everything but the sheets on screen, as bands between them
        var y = 0f
        for (r in sheets) {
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
            canvas.drawRect(r.left, r.top - scroll, r.right, r.bottom - scroll, shapePaint)
        }
        frameMark?.let { r ->
            shapePaint.strokeWidth = maxOf(1f, Ui.dp(context, 1f))
            shapePaint.color = HexColor.withAlpha(t.text, 0x30)
            shapePaint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(Ui.dp(context, 4f), Ui.dp(context, 4f)), 0f)
            canvas.drawRect(r.left, r.top - scroll, r.right, r.bottom - scroll, shapePaint)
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
            var x = r.left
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
        /** Coloured decorations drawn with the coloured ink. */
        val COLOURED_DECOR = setOf(Deco.UNDERLINE, Deco.STRIKE)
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
    }
}
