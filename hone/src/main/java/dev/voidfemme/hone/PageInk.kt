package dev.voidfemme.hone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import dev.voidfemme.hone.core.Damage
import dev.voidfemme.hone.core.Deco
import dev.voidfemme.hone.core.Fills
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Rubbing
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke

/**
 * Paints a stretch of the document's ink into masks, for [DocInkView]. There are two sets, taking
 * turns: a new layout goes onto the one that has left the screen, and only the bands that look
 * different from what is on it are painted ([Damage]). So an edit makes no new masks, and costs
 * what changed, not what's on the page. A scroll copies what is still in the stretch and paints the
 * new strip.
 *
 * [paint] is called on one thread at a time; [recycle] and [trim] on any.
 */
class PageInk {

    /** The ink, laid out from the document's top; strokes in [faded] are drawn faint, ones in [hidden] not at all. [width]: the thinnest line, px. */
    class Content(val gen: Int, val strokes: List<InkStroke>, val tops: FloatArray, val bottoms: FloatArray,
                  val faded: Set<Long>, val hidden: Set<Long>, val width: Float,
                  /** How near the sheet is, and how wide it is then, px. */ val zoom: Float = 1f, val across: Float = 0f,
                  /** The strokes that are drawings, not writing. */ val drawn: Set<Long> = emptySet(),
                  /** What the eraser has taken of them so far ([Damage.Page.gone]). */ val gone: Map<Long, List<ClosedRange<Double>>> = emptyMap(),
                  /** And of filled shapes ([Damage.Page.cut]). */ val cut: Map<Long, Damage.Cut> = emptyMap()) {
        /**
         * There is coloured ink on the page. The coloured layer lies over the masks, so drawings in the
         * theme's ink are painted into it too, each in its place in the pile: on top of the coloured
         * ink they were drawn on, not behind it.
         */
        internal val piled = drawn.isNotEmpty() && strokes.any { it.tags.containsKey(Tags.INK) && !it.tags.containsKey(Tags.DECO) || it.tags[Tags.KIND] == Tags.PICTURE || it.filled }
        /** What is painted into the coloured layer whatever its colour: the drawings, and writing on what is filled. */
        internal val pile = if (piled) drawn + Fills.written(strokes, drawn) else emptySet()
        internal val page = Damage.Page(strokes, tops, bottoms, faded, hidden, pile, gone, cut)
    }

    /**
     * A painted stretch of the document, from ([left], [top]) (document px). [doodle],
     * [colour]: drawings and ink you coloured, where there is any. [share]: how much of it had to be painted.
     */
    class Painted internal constructor(internal val content: Content, val left: Float, val top: Float, val ink: Bitmap, val doodle: Bitmap?, val colour: Bitmap?,
                                       val share: Float, internal val theme: Theme, internal val missing: Boolean) {
        val gen get() = content.gen
        val zoom get() = content.zoom

        /** Whether a screen [w] by [h], scrolled to ([x], [s]), is well inside it. */
        fun covers(x: Float, s: Float, w: Float, h: Float): Boolean {
            val side = (ink.width - w) / 6f
            if (x < left + side && left > 0f || x + w > left + ink.width - side && left + ink.width < content.across) return false
            val room = minOf(0.2f * h, (ink.height - h) / 4f)
            return s >= top + room && s + h <= top + ink.height - room
        }
    }

    /** Where pictures' files are (the app's images folder). */
    @Volatile var imagesDir: java.io.File? = null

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
    private fun inMask(c: Content, st: InkStroke): Boolean {
        if (st.id in c.pile) return false
        if (st.tags.containsKey(Tags.INK) || st.tags[Tags.KIND] == Tags.PICTURE) return false
        val d = st.tags[Tags.DECO] ?: return true
        return d == Deco.UNDERLINE || d == Deco.STRIKE || d == Deco.QUOTE || d == Deco.TODO || d == Deco.PART
    }

    private var last: Painted? = null
    /** What [paint] made last: what the next will take the place of. */
    val latest get() = last
    /** The one before [last], once it has left the screen. */
    private val spare = java.util.concurrent.atomic.AtomicReference<Painted?>()

    /** [old] has left the screen: its masks can be painted on again. */
    fun recycle(old: Painted) = spare.set(old)

    /** Lets the masks waiting to be used again go. */
    fun trim() = spare.set(null)

    /** The ink of [c] round a screen [sw] by [h] scrolled to ([x], [s]). */
    fun paint(c: Content, x: Float, s: Float, sw: Int, h: Int, theme: Theme): Painted {
        // a sheet wider than the screen: some way to either side too
        val w = if (c.across <= sw + 1f) sw else minOf(sw * 1.6f, c.across, 4000f).toInt().coerceAtLeast(sw)
        // the screen and some way above and below (no taller than a texture can be)
        val ih = minOf(h * 2.2f, 4000f).toInt()
        fun fits(p: Painted) = p.ink.width == w && p.ink.height == ih && p.theme === theme && p.content.zoom == c.zoom && !p.missing && p.content.width == c.width && p.content.piled == c.piled
        val old = last?.takeIf(::fits)
        val turn = spare.getAndSet(null)?.takeIf { it.ink.width == w && it.ink.height == ih }
        // whole px, so what was painted can be slid along exactly; and it stays put while the screen is well inside it
        val top = old?.top?.takeIf { old.covers(x, s, sw.toFloat(), h.toFloat()) } ?: kotlin.math.floor(s - (ih - h) / 2f)
        val bottom = top + ih
        val left = if (w == sw && c.across <= sw + 1f) 0f else old?.left?.takeIf { old.covers(x, s, sw.toFloat(), h.toFloat()) } ?: kotlin.math.floor((x - (w - sw) / 2f).coerceIn(0f, maxOf(0f, c.across - w)))
        val right = left + w
        val whole = listOf(Damage.Band(left, top, right, bottom))
        /** What to paint again to make [p], as it is or slid along, into this stretch; null when that isn't worth it. */
        fun again(p: Painted): List<Damage.Band>? {
            if (p.left != left || kotlin.math.abs(p.top - top) >= ih) return null
            val strip = when {
                top < p.top -> listOf(Damage.Band(left, top, right, p.top))
                top > p.top -> listOf(Damage.Band(left, p.top + ih, right, bottom))
                else -> emptyList()
            }
            return Damage.bands(p.content.page, c.page, top, bottom)?.let { Damage.merge(it + strip, top, bottom) }
                ?.takeIf { b -> b.sumOf { it.area.toDouble() } < MOST_AGAIN * w * ih }
        }
        // straight onto the masks whose turn it is, or onto a copy of the last ones, or all of it
        val inPlace = turn?.takeIf { fits(it) && it.top == top }?.let(::again)
        val keep = if (inPlace != null) turn else old
        val bands = inPlace ?: old?.let(::again) ?: whole

        // the strokes in this stretch, and which layers they need
        val near = ArrayList<Int>()
        var doodles = false; var colours = false
        for (i in c.strokes.indices) {
            val st = c.strokes[i]
            val room = Damage.room(st)
            if (st.id in c.hidden || c.bottoms[i] < top - room || c.tops[i] > bottom + room || st.points.isEmpty()) continue
            if (inMask(c, st)) { if (st.tags[Tags.KIND] == Tags.DOODLE) doodles = true }
            else if (st.tags[Tags.KIND] == Tags.DECOR && st.tags[Tags.DECO] !in COLOURED_DECOR) continue
            else colours = true
            near += i
        }
        fun layer(config: Bitmap.Config, was: Bitmap?, free: Bitmap?): Bitmap {
            if (inPlace != null && was != null) return was
            val b = free?.also { it.eraseColor(Color.TRANSPARENT) } ?: Bitmap.createBitmap(w, ih, config)
            if (was != null && bands !== whole) Canvas(b).drawBitmap(was, 0f, keep!!.top - top, null)
            return b
        }
        val ink = layer(Bitmap.Config.ALPHA_8, keep?.ink, turn?.ink)
        val doodle = if (doodles) layer(Bitmap.Config.ALPHA_8, keep?.doodle, turn?.doodle) else null
        val colour = if (colours) layer(Bitmap.Config.ARGB_8888, keep?.colour, turn?.colour) else null
        val on = listOfNotNull(ink, doodle, colour).map { b -> Canvas(b).apply { translate(-left, 0f) } }
        val ci = on[0]
        val cd = if (doodle != null) on[1] else null
        val cc = if (colour != null) on.last() else null
        var missing = false
        for (b in bands) {
            for (cv in on) {
                cv.save()
                cv.clipRect(b.left, b.top - top, b.right, b.bottom - top)
                if (bands !== whole) cv.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            }
            if (draw(c, near, b, top, ci, cd, cc, theme)) missing = true
            for (cv in on) cv.restore()
        }
        return Painted(c, left, top, ink, doodle, colour, bands.sumOf { it.area.toDouble() }.toFloat() / (w.toFloat() * ih), theme, missing).also { last = it }
    }

    /** Draws the strokes of [near] that reach into [band]. Returns whether a picture's file wasn't there. */
    private fun draw(c: Content, near: List<Int>, band: Damage.Band, top: Float, ci: Canvas, cd: Canvas?, cc: Canvas?, theme: Theme): Boolean {
        var missing = false
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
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
        for (i in near) {
            val st = c.strokes[i]
            val room = Damage.room(st)
            if (c.bottoms[i] < band.top - room || c.tops[i] > band.bottom + room || st.extent[2] < band.left - room || st.extent[0] > band.right + room) {
                // letters either side of other ink aren't one shape, whether that ink is in the band or not
                if (st.tags[Tags.FONT] == null) flushFill()
                continue
            }
            // under the eraser: what is left of it, as heavy as it was, so nothing but what was rubbed looks different
            val left = c.gone[st.id]?.let { Rubbing.kept(st.points.size, it) }
            if (left != null && left.isEmpty()) continue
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
                    if (bmp == null) missing = true
                    if (bmp != null) cc.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG).apply { if (st.id in c.faded) alpha = 0x60 })
                    else {
                        // not there (deleted, or not copied over): its frame, so the space shows
                        pen.color = theme.ink; pen.alpha = 0x50; pen.strokeWidth = maxOf(c.width, 2f)
                        cc.drawRect(dst, pen)
                    }
                    cc.restore()
                }
                continue
            }
            val mask = inMask(c, st)
            val decor = st.tags[Tags.KIND] == Tags.DECOR
            if (!mask && (cc == null || decor && st.tags[Tags.DECO] !in COLOURED_DECOR)) continue
            if (decor) pen.strokeWidth = maxOf(c.width, st.width) else {
                pen.strokeWidth = heavy(st, c.width)
            }
            // faded (being rewritten) or muted (a ticked to-do's line)
            val faded = st.id in c.faded || st.tags[Deco.MUTED] == "1"
            if (mask) pen.color = 0xff000000.toInt() else pen.color = st.tags[Tags.INK]?.toIntOrNull()?.let { HexColor.withAlpha(it, 0xff) } ?: if (st.tags[Tags.KIND] == Tags.DOODLE || st.filled) theme.doodleInk else theme.ink
            pen.alpha = if (faded) 0x38 else 0xff
            if (!decor && st.points.size >= 3 && st.tags[Tags.FONT] != null) {
                val target = when { !mask -> cc!!; st.tags[Tags.KIND] == Tags.DOODLE -> cd!!; else -> ci }
                if (fillOn !== target || fillPaint.color != pen.color || fillPaint.alpha != pen.alpha) flushFill()
                fillPaint.color = pen.color; fillPaint.alpha = pen.alpha
                fillPaint.strokeWidth = pen.strokeWidth * 0.5f
                val fp = fillPath ?: Path().also { it.fillType = Path.FillType.EVEN_ODD; fillPath = it; fillOn = target }
                st.points.forEachIndexed { k, p -> if (k == 0) fp.moveTo(p.x, p.y - top) else fp.lineTo(p.x, p.y - top) }
                fp.close()
                continue
            }
            flushFill()
            val target = when { !mask -> cc!!; st.tags[Tags.KIND] == Tags.DOODLE -> cd!!; else -> ci }
            if (st.filled) { shape(c, st, band, top, target, pen.color); continue }
            if (left != null) { for (r in left) line(Rubbing.stretch(st.points, r.start, r.endInclusive), top, target, pen, faded); continue }
            if (faded || st.points.size <= InkStroke.RUN + 1) line(st.points, top, target, pen, faded) else inBand(st, band, top, target, pen)
        }
        flushFill()
        return missing
    }

    /** A filled shape, without what the eraser is taking of it just now. */
    private fun shape(c: Content, st: InkStroke, band: Damage.Band, top: Float, target: Canvas, colour: Int) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour }
        val cut = c.cut[st.id]
        if (cut == null) return target.drawPath(FillInk.path(st, 0f, top), fill)
        target.saveLayer(band.left, band.top - top, band.right, band.bottom - top, null)
        target.drawPath(FillInk.path(st, 0f, top), fill)
        FillInk.rub(target, cut, 0f, top)
        target.restore()
    }

    /** The parts of a long line that reach into [band]: a drawing's shading can be one line all over it, and mostly not where something was added. */
    private fun inBand(st: InkStroke, band: Damage.Band, top: Float, target: Canvas, pen: Paint) {
        val room = Damage.room(st); val runs = st.runs; val n = runs.size / 4
        fun reaches(r: Int) = runs[4 * r] - room <= band.right && runs[4 * r + 2] + room >= band.left && runs[4 * r + 1] - room <= band.bottom && runs[4 * r + 3] + room >= band.top
        var r = 0
        while (r < n) {
            if (!reaches(r)) { r++; continue }
            val from = r
            while (r < n && reaches(r)) r++
            line(st.points.subList(from * InkStroke.RUN, minOf(r * InkStroke.RUN + 1, st.points.size)), top, target, pen, false)
        }
    }

    private fun line(points: List<InkPoint>, top: Float, target: Canvas, pen: Paint, faded: Boolean) {
        val path = Path()
        // a very long line goes down a stretch at a time: outlining it all at once takes a lot of memory
        // (a faint one stays whole, or it would be darker where the stretches meet)
        var inPath = 0
        points.forEachIndexed { k, p ->
            if (k == 0) path.moveTo(p.x, p.y - top) else path.lineTo(p.x, p.y - top)
            if (++inPath >= STRETCH && !faded) { target.drawPath(path, pen); path.rewind(); path.moveTo(p.x, p.y - top); inPath = 1 }
        }
        if (points.size == 1) path.lineTo(points[0].x + 0.1f, points[0].y - top)
        target.drawPath(path, pen)
    }

    companion object {
        /** How thick a line is painted: about as heavy as the canvas draws it, the stroke's width, thicker where you pressed harder; never less than [least]. */
        fun heavy(st: InkStroke, least: Float): Float {
            var pr = 0f
            for (p in st.points) pr += p.pressure
            pr /= maxOf(1, st.points.size)
            return maxOf(least, st.width * (0.55f + 0.9f * pr.coerceIn(0f, 1f)))
        }
        /** More of the stretch than this to paint again, and it is all painted: the copy wouldn't pay. */
        private const val MOST_AGAIN = 0.7
        /** Most points of a line painted in one go. */
        private const val STRETCH = 1000
        /** Coloured decorations drawn with the coloured ink. */
        private val COLOURED_DECOR = setOf(Deco.UNDERLINE, Deco.STRIKE)
    }
}
