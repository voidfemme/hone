package dev.voidfemme.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import kotlin.math.floor

/**
 * The part of a long stroke that won't change any more, painted once while the rest is still
 * being drawn. Drawing a whole stroke again every frame costs more the longer it gets; with this
 * a frame draws at most [RUN] pieces, however long the pen has been down. Ink goes onto square
 * tiles, one byte a pixel, made only where the stroke goes, and used again for the next one.
 * A short stroke (most writing) never gets here.
 */
internal class SettledInk(private val painter: StrokePainter) {
    private val tiles = HashMap<Long, Bitmap>()
    private val spare = ArrayList<Bitmap>()
    private val onto = Canvas()
    private val show = Paint()
    private var tint = 0

    /** How many of the stroke's points are on the tiles. The next piece starts at the last of them. */
    var count = 0
        private set

    /** Paints what is ready of [pts], in the stroke's full width [width], onto the tiles. The view is [w] by [h] px. */
    fun settle(pts: List<InkPoint>, width: Float, w: Int, h: Int) {
        while (pts.size - count >= 2 * RUN) {
            val part = pts.subList(maxOf(0, count - 1), count + RUN)
            var x0 = Float.POSITIVE_INFINITY; var y0 = x0; var x1 = Float.NEGATIVE_INFINITY; var y1 = x1
            for (p in part) { if (p.x < x0) x0 = p.x; if (p.x > x1) x1 = p.x; if (p.y < y0) y0 = p.y; if (p.y > y1) y1 = p.y }
            for (i in tile(x0 - width)..tile(x1 + width)) for (j in tile(y0 - width)..tile(y1 + width)) {
                // off the view there is nothing to show
                if (i < 0 || j < 0 || i * SIZE >= w || j * SIZE >= h) continue
                onto.setBitmap(tiles.getOrPut(i * 1000L + j) { spare.removeLastOrNull()?.also { it.eraseColor(0) } ?: Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ALPHA_8) })
                onto.save()
                onto.translate(-i * SIZE.toFloat(), -j * SIZE.toFloat())
                painter.points(onto, part, 0xff000000.toInt(), width)
                onto.restore()
            }
            onto.setBitmap(null)
            count += RUN
        }
    }

    fun draw(canvas: Canvas, color: Int) {
        if (tiles.isEmpty()) return
        if (tint != color || show.colorFilter == null) {
            tint = color
            show.color = color
            show.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
        }
        for ((at, b) in tiles) canvas.drawBitmap(b, (at / 1000) * SIZE.toFloat(), (at % 1000) * SIZE.toFloat(), show)
    }

    /** The stroke is over: its tiles wait for the next, a few of them. Call it once they are off the screen. */
    fun clear() {
        for (b in tiles.values) if (spare.size < KEEP) spare += b
        tiles.clear()
        count = 0
    }

    fun release() { tiles.clear(); spare.clear(); count = 0 }

    private fun tile(v: Float) = floor(v / SIZE).toInt()

    companion object {
        /** Points painted onto the tiles in one go. */
        const val RUN = 128
        private const val SIZE = 256
        /** Tiles kept for the next stroke. */
        private const val KEEP = 16
    }
}
