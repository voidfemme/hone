package dev.voidfemme.hone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import dev.voidfemme.hone.core.Seep
import dev.voidfemme.ink.InkStroke
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * A shape being filled, as ink seeping into the paper from ([x], [y]) (document px), where the pen touched. Until the
 * shape is known it is a drop of [colour] there. Then the page is painted with the fill in it, and what this does is
 * show the page as it was wherever the ink hasn't got to yet: so the fill is under its lines all along.
 */
class Bloom(val x: Float, val y: Float, val colour: Int) {
    /** The fill that is to spread, and its own colour ([dev.voidfemme.hone.core.Tags.INK]); 0 until it is known. */
    var stroke = 0L
        private set
    var ink: String? = null
        private set
    private var known = 0L
    /** Where it spreads from in the fill's own ink: elsewhere than the pen touched when the drawing was turned or moved from where it was drawn. */
    var fromX = x
        private set
    var fromY = y
        private set
    /** It is in a live drawing, so [LiveLayer] shows it. */
    @Volatile var live = false
    fun fills(stroke: Long, ink: String?, x: Float, y: Float) { this.ink = ink; fromX = x; fromY = y; known = now(); this.stroke = stroke }
    val born = now()
    /** When it began to spread; 0 until the page has been painted with it. */
    var began = 0L
        private set
    private var spread: Spread? = null
    var ms = 0L
        private set

    /** The page as it was in [part], and when the ink gets to each spot of [box]; as laid out at [zoom], where the shape was [extent]. */
    class Spread(val zoom: Float, val extent: FloatArray, val box: RectF, val times: Bitmap, val part: RectF?, val was: Bitmap?, val ms: Long)

    fun begin(s: Spread) { spread = s; ms = s.ms; began = now() }
    val box get() = spread?.box

    /** Whether it still belongs on a page where its fill is [st], at [zoom]. Moved, cut, recoloured or undone: then it is over. */
    fun holds(st: InkStroke?, zoom: Float): Boolean {
        val s = spread ?: return true
        return st != null && s.zoom == zoom && st.tags[dev.voidfemme.hone.core.Tags.INK] == ink && st.extent.indices.all { kotlin.math.abs(st.extent[it] - s.extent[it]) < 0.5f }
    }

    /** From 0 to 1. Ink runs quickly into dry paper and slower the further it has to come. */
    private fun at(t: Long) = if (ms <= 0) 1f else ((t - began).toFloat() / ms).coerceIn(0f, 1f).pow(0.85f)
    /** It has got everywhere; or its fill was never painted (it went again at once), so there is nothing to spread. */
    fun over(t: Long = now()) = if (began != 0L) t - began >= ms else stroke != 0L && t - known > LOST

    /** The drop, while there is only that. */
    fun drop(c: Canvas, dp: Float) {
        val r = DROP * dp * sqrt(((now() - born) / 120f).coerceIn(0f, 1f))
        c.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour })
    }

    /** Over the page as it is now, painted into a layer of its own on [c]: the page as it was, where the ink hasn't got to. */
    fun hold(c: Canvas) {
        val s = spread ?: return; val part = s.part ?: return; val was = s.was ?: return
        c.save(); c.clipRect(part)
        dry(c, PorterDuff.Mode.DST_OUT)
        c.saveLayer(part, ADD)
        c.drawBitmap(was, part.left, part.top, null)
        dry(c, PorterDuff.Mode.DST_IN)
        c.restore(); c.restore()
    }

    /** [draw]s the fill on [c], as far as the ink has got. */
    fun seep(c: Canvas, draw: () -> Unit) {
        val s = spread ?: return
        c.saveLayer(s.box, null); draw(); dry(c, PorterDuff.Mode.DST_OUT); c.restore()
    }

    /** Where the ink hasn't got to, onto [c] in [mode]. */
    private fun dry(c: Canvas, mode: PorterDuff.Mode) {
        val s = spread ?: return
        // not there yet: 1 before the ink's edge, 0 behind it, and wet between
        val f = SOFT + at(now())
        val dry = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1 / SOFT, 255 * (1 - f / SOFT)))
        }
        dry.xfermode = PorterDuffXfermode(mode)
        c.drawBitmap(s.times, null, s.box, dry)
    }

    companion object {
        private val ADD = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
        /** The time, ms. Tests stop it, to see how far the ink is. */
        internal var clock: () -> Long = { android.os.SystemClock.uptimeMillis() }
        private fun now() = clock()
        /** Which piece of paper a fill spreads on: each on its own. Tests hold it still, since an id comes from the time. */
        internal var paper: (InkStroke) -> Long = { it.id }
        /** The drop, dp. */
        private const val DROP = 3.5f
        /** How much of the way the wet edge is. */
        private const val SOFT = 0.16f
        private const val CELLS = 40_000f
        /** How long a fill may take to be painted, ms. */
        private const val LOST = 2000L

        /** The spreading of [st], touched at ([x], [y]), over the page painted as [was] ([part] of it) if [LiveLayer] doesn't show it, at [zoom]. */
        fun spread(st: InkStroke, x: Float, y: Float, zoom: Float, part: RectF?, was: Bitmap?, dp: Float): Spread {
            val box = around(st); val k = minOf(1f, sqrt(CELLS / (box.width() * box.height())))
            val w = ceil(box.width() * k).toInt().coerceAtLeast(1); val h = ceil(box.height() * k).toInt().coerceAtLeast(1)
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(b).apply { scale(w / box.width(), h / box.height()); drawPath(FillInk.path(st, box.left, box.top), Paint().apply { isAntiAlias = false; color = Color.BLACK }) }
            val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
            val t = Seep.times(BooleanArray(px.size) { px[it] != 0 }, w, h, ((x - box.left) * k).toInt(), ((y - box.top) * k).toInt(), DROP * dp * k, paper(st))
            for (i in t.indices) {
                // the cells round it are as those beside them, or the shape's rim would come early
                val v = if (t[i] >= 0) t[i] else (-1..1).maxOf { dy -> (-1..1).maxOf { dx -> val a = i % w + dx; val e = i / w + dy; if (a in 0 until w && e in 0 until h) t[a + e * w] else -1f } }
                px[i] = (if (v <= 0f) 0 else ((SOFT + (1 - SOFT) * v) * 255).toInt().coerceIn(1, 255)) shl 24
            }
            b.setPixels(px, 0, w, 0, 0, w, h)
            val far = maxOf(box.width(), box.height()) / dp
            return Spread(zoom, st.extent, box, b, part, was, (600 + 2 * far).toLong().coerceAtMost(1800))
        }

        /** Where [st] is, and a little more, on whole px. */
        fun around(st: InkStroke) = st.extent.let { e -> RectF(kotlin.math.floor(e[0]) - 3, kotlin.math.floor(e[1]) - 3, ceil(e[2]) + 3, ceil(e[3]) + 3) }
    }
}
