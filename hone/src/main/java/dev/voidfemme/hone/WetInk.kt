package dev.voidfemme.hone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import dev.voidfemme.hone.core.apparatus.Vec2
import kotlin.math.floor

/**
 * A line while it is being drawn, painted once as it grows. Drawing the whole line again every
 * frame took longer, and more of the graphics memory, the longer it got. Here each new bit is
 * painted onto square tiles (one byte a pixel, made only where the line goes), so a frame costs
 * the same however long the line is.
 */
class WetInk {
    private val tiles = HashMap<Long, Bitmap>()
    private var line: List<Vec2>? = null
    private var done = 0
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = 0xff000000.toInt()
    }
    private val show = Paint()
    private var shown = 0
    private val path = Path()
    private val onto = Canvas()

    /** Paints what is new in the first [settled] of [pts] (times [scale], px), [width] px thick. */
    fun add(pts: List<Vec2>, settled: Int, scale: Float, width: Float) {
        // another line, or this one begun again
        if (line !== pts || settled < done) { tiles.clear(); done = 0; line = pts }
        var a = maxOf(0, done - 1)
        done = settled
        while (a < settled - 1) {
            val b = minOf(a + RUN, settled - 1)
            path.rewind()
            var x0 = Float.POSITIVE_INFINITY; var y0 = x0; var x1 = Float.NEGATIVE_INFINITY; var y1 = x1
            for (k in a..b) {
                val x = pts[k].x * scale; val y = pts[k].y * scale
                if (k == a) path.moveTo(x, y) else path.lineTo(x, y)
                if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
            }
            pen.strokeWidth = width
            paint(x0 - width, y0 - width, x1 + width, y1 + width)
            a = b
        }
    }

    /** The page this is shown on, px: nothing is painted off it. */
    private fun paint(x0: Float, y0: Float, x1: Float, y1: Float) {
        for (i in tile(x0)..tile(x1)) for (j in tile(y0)..tile(y1)) {
            if (i < -off || j < -off || i >= ACROSS + off || j >= ACROSS + off) continue
            if (off > 0 && tiles.size >= MOST) makeRoom(key(i, j))
            val b = tiles.getOrPut(key(i, j)) { Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ALPHA_8) }
            onto.setBitmap(b)
            onto.save()
            onto.translate(-i * SIZE.toFloat(), -j * SIZE.toFloat())
            onto.drawPath(path, pen)
            onto.restore()
        }
        onto.setBitmap(null)
    }

    private fun key(i: Int, j: Int) = (i + HALF) * WIDE + (j + HALF)
    private fun col(k: Long) = (k / WIDE).toInt() - HALF
    private fun row(k: Long) = (k % WIDE).toInt() - HALF

    /** How many tiles beyond the screen are painted too: some of it can come into sight. */
    private var off = 0
    private var mx = 0f; private var my = 0f
    /** The page slides while the line is drawn, and now ([x], [y]) is in the middle of what is seen, px. */
    fun roam(x: Float, y: Float) { off = BEYOND; mx = x / SIZE - 0.5f; my = y / SIZE - 0.5f }
    /** The tile furthest from what is seen goes, for [k]. */
    private fun makeRoom(k: Long) { if (k !in tiles) tiles.keys.maxByOrNull { maxOf(kotlin.math.abs(col(it) - mx), kotlin.math.abs(row(it) - my)) }?.let { tiles.remove(it) } }

    private fun tile(v: Float) = floor(v / SIZE).toInt()

    fun draw(canvas: Canvas, colour: Int) {
        if (shown != colour || show.colorFilter == null) {
            shown = colour
            show.color = colour
            show.colorFilter = PorterDuffColorFilter(colour, PorterDuff.Mode.SRC_IN)
        }
        for ((at, b) in tiles) canvas.drawBitmap(b, col(at) * SIZE.toFloat(), row(at) * SIZE.toFloat(), show)
    }

    fun clear() { tiles.clear(); line = null; done = 0; off = 0 }

    private companion object {
        const val SIZE = 512
        /** Most points painted in one go. */
        const val RUN = 200
        /** Tiles across or down the biggest screen: ink past that is off it. */
        const val ACROSS = 16
        /** So many more on every side for a page that slides, and the most there are then. */
        const val BEYOND = 40
        const val MOST = 160
        const val HALF = 1000
        const val WIDE = 100_000L
    }
}
