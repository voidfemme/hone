package dev.voidfemme.hone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import dev.voidfemme.hone.core.Damage
import dev.voidfemme.hone.core.Detailing
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.Edges
import dev.voidfemme.hone.core.FillRegion
import dev.voidfemme.hone.core.Fills
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.Vec
import dev.voidfemme.hone.core.layerIndex
import dev.voidfemme.hone.core.layerOf
import dev.voidfemme.ink.InkStroke
import kotlin.math.ceil
import kotlin.math.sqrt

/** Filled shapes ([Fills]) as Android paints them, and what a tap to fill finds on the page. */
object FillInk {
    /** [st]'s edges, moved left by [left] and up by [top]. */
    fun path(st: InkStroke, left: Float = 0f, top: Float = 0f) = Path().apply {
        fillType = Path.FillType.EVEN_ODD
        st.points.forEachIndexed { i, p ->
            if (Fills.begins(st.points, i)) { if (i > 0) close(); moveTo(p.x - left, p.y - top) } else lineTo(p.x - left, p.y - top)
        }
        close()
    }

    /** Takes the eraser's way off what is on [c]. */
    fun rub(c: Canvas, cut: Damage.Cut, left: Float, top: Float, smooth: Boolean = true) {
        val p = Paint(if (smooth) Paint.ANTI_ALIAS_FLAG else 0).apply { isAntiAlias = smooth; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 2 * cut.r; xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        val v = cut.way
        for (k in v.indices step 4) if (v[k] == v[k + 2] && v[k + 1] == v[k + 3]) c.drawPoint(v[k] - left, v[k + 1] - top, p) else c.drawLine(v[k] - left, v[k + 1] - top, v[k + 2] - left, v[k + 3] - top, p)
    }

    /** What is left of [st] without [cut], as rings; none when that is no more than crumbs. */
    fun without(st: InkStroke, cut: Damage.Cut): List<List<Vec>> {
        val e = st.extent; val left = e[0] - 2; val top = e[1] - 2; val wide = e[2] - left + 2; val high = e[3] - top + 2
        val k = sqrt(CUT_PIXELS / (wide * high)).coerceAtMost(3f)
        val w = ceil(wide * k).toInt(); val h = ceil(high * k).toInt()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.scale(k, k)
        c.drawPath(path(st, left, top), Paint().apply { isAntiAlias = false; color = Color.BLACK })
        rub(c, cut, left, top, smooth = false)
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h); b.recycle()
        val rings = Edges.of(BooleanArray(px.size) { px[it] != 0 }, w, h)
        val crumb = (cut.r * k / 2).let { it * it }
        return rings.filter { val t = Fills.turn(it); t < 0 || t > crumb }.takeIf { all -> all.any { Fills.turn(it) > 0 } }.orEmpty().map { r -> r.map { Vec(left + it.x / k, top + it.y / k) } }
    }

    sealed class Got {
        /** A shape to fill, its edges on the sheet: stroke number [at] of the drawing [into] of those lying there, or a drawing of its own on [layer]. */
        class Shape(val rings: List<List<Vec>>, val into: Int?, val at: Int, val layer: Int?) : Got()
        /** All of a shape already filled, to have the new colour. */
        class Again(val figure: Long, val stroke: Long) : Got()
        /** [why]: what to say; null when there is nothing to say, as it is that colour already. */
        class Nothing(val why: String?, /** Where the shape is open, on the sheet, when it is only open too wide. */ val open: RectF? = null) : Got()
    }

    /**
     * What a tap at ([x], [y]) fills. [ink] is the drawings' strokes as painted on the sheet, back to front, of [doc];
     * [lies] the drawings that can be changed; [reach] how far off to look. The shape goes into the pile just over what is
     * seen in it now, so under the lines round it. When [chosen] is another layer to draw on, it goes there by itself.
     */
    fun find(doc: Doc, ink: List<InkStroke>, lies: List<Detailing.Lying>, x: Float, y: Float, reach: Float, dp: Float, gap: Float, chosen: Int?, usual: Int?, colour: Int): Got {
        val open = Got.Nothing("Nothing drawn closes that off. Close the outline, or let fill close wider gaps: tools, colour.")
        val all = RectF(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (s in ink) { val e = s.extent; val r = s.width + 2 * dp; all.left = minOf(all.left, e[0] - r); all.top = minOf(all.top, e[1] - r); all.right = maxOf(all.right, e[2] + r); all.bottom = maxOf(all.bottom, e[3] + r) }
        if (ink.isEmpty() || !all.intersect(x - reach, y - reach, x + reach, y + reach) || !all.contains(x, y)) return open
        val near = ink.filter { s -> val e = s.extent; val r = s.width + 2 * dp; e[0] - r < all.right && e[2] + r > all.left && e[1] - r < all.bottom && e[3] + r > all.top }
        val k = sqrt(PIXELS / (all.width() * all.height())).coerceAtMost(2f)
        val w = ceil(all.width() * k).toInt(); val h = ceil(all.height() * k).toInt()
        fun shown(s: InkStroke) = s.tags[Tags.INK]?.toIntOrNull()?.let { HexColor.withAlpha(it, 0xff) } ?: HexColor.withAlpha(s.color, 0xff)
        val marks = near.map { s -> FillRegion.Mark(shown(s), !s.filled, if (s.filled) 0f else PageInk.heavy(s, dp) * k / 2, s.tags[Tags.KIND] == Tags.PICTURE) }
        val region = FillRegion(seen(near, all, k, w, h, dp), w, h, marks)
        val got = region.at((x - all.left) * k, (y - all.top) * k, 4 * dp * k, minOf(3 * dp, gap) * k, gap * k)
            ?: return when (region.no) { FillRegion.No.PICTURE -> Got.Nothing("A picture can't be filled."); FillRegion.No.SMALL -> Got.Nothing("That is too small to fill. Go nearer first.")
                // what would close it, were wider gaps let be: the widest opening is the one to see to
                else -> region.at((x - all.left) * k, (y - all.top) * k, 4 * dp * k, minOf(3 * dp, gap) * k, maxOf(3 * gap, SEEN_GAP * dp) * k)?.gap()?.let { g ->
                    Got.Nothing(open.why, RectF(all.left + g[0] / k, all.top + g[1] / k, all.left + g[2] / k, all.top + g[3] / k)) } ?: open }

        val owner = HashMap<Long, DocFigure>()
        for (f in doc.allFigures()) for (s in f.strokes) owner[s.id] = f
        fun lie(i: Int): Int? = owner[near[i].id]?.takeIf { it.imageFile == null }?.let { f -> lies.indexOfFirst { it.fig.id == f.id } }?.takeIf { it >= 0 }
        fun level(i: Int) = owner[near[i].id]?.let { doc.layerIndex(doc.layerOf(it.id)) } ?: 0
        val top = got.on.lastOrNull()
        if (top != null && marks[top].colour == colour) return Got.Nothing(null)
        got.whole?.let { i -> if (near[i].filled && lie(i) != null) return Got.Again(owner.getValue(near[i].id).id, near[i].id) }
        fun rings(under: Int) = got.rings(under).map { r -> r.map { Vec(all.left + it.x / k, all.top + it.y / k) } }
        /** By itself on [layer], in front of what is there. */
        fun alone(layer: Int?): Got { val l = layer?.let { doc.layerIndex(it) } ?: Int.MAX_VALUE; return Got.Shape(rings(near.indices.firstOrNull { level(it) > l } ?: near.size), null, 0, layer) }
        // the drawing it belongs to: that of the ink it covers, or else the furthest back of those round it
        var into: Int? = null; var at = 0; var under = 0
        if (top != null) lie(top)?.let { into = it; at = lies[it].fig.strokes.indexOfFirst { s -> s.id == near[top].id } + 1; under = top + 1 }
        if (into == null) for (i in got.by) {
            if (i <= (top ?: -1)) continue
            val l = lie(i) ?: continue
            val first = near.indices.first { owner[near[it].id]?.id == lies[l].fig.id }
            if (first > (top ?: -1)) { into = l; at = 0; under = first; break }
        }
        val l = into ?: return alone(chosen ?: usual)
        if (chosen != null && doc.layerOf(lies[l].fig.id) != chosen && (top == null || level(top) <= doc.layerIndex(chosen))) return alone(chosen)
        return Got.Shape(rings(under), l, at, null)
    }

    /** Which of [ink] is seen at each pixel of [part] of the sheet, [k] pixels to a px: 0 none, otherwise its number and 1. Painted as [PageInk] does, but with hard edges. */
    private fun seen(ink: List<InkStroke>, part: RectF, k: Float, w: Int, h: Int, least: Float): IntArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.scale(k, k); c.translate(-part.left, -part.top)
        val pen = Paint().apply { isAntiAlias = false; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        ink.forEachIndexed { i, s ->
            pen.color = Color.BLACK or (i + 1)
            if (s.filled) { pen.style = Paint.Style.FILL; c.drawPath(path(s), pen); return@forEachIndexed }
            pen.style = if (s.tags[Tags.KIND] == Tags.PICTURE) Paint.Style.FILL else Paint.Style.STROKE
            pen.strokeWidth = PageInk.heavy(s, least)
            val p = Path(); var n = 0
            s.points.forEachIndexed { j, q ->
                if (j == 0) p.moveTo(q.x, q.y) else p.lineTo(q.x, q.y)
                // a stretch at a time, as a very long line takes a lot of memory whole
                if (++n >= STRETCH && pen.style == Paint.Style.STROKE) { c.drawPath(p, pen); p.rewind(); p.moveTo(q.x, q.y); n = 1 }
            }
            if (s.points.size == 1) p.rLineTo(0.1f, 0f)
            c.drawPath(p, pen)
        }
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h); b.recycle()
        for (i in px.indices) px[i] = px[i] and 0xffffff
        return px
    }

    /** About as many pixels as are looked at. */
    private const val PIXELS = 3_000_000f
    /** The same when a shape is cut, which the screen waits for. */
    private const val CUT_PIXELS = 1_000_000f
    private const val STRETCH = 1000
    /** An opening up to this wide, dp, is pointed at when it is why nothing was filled. */
    private const val SEEN_GAP = 150f
}
