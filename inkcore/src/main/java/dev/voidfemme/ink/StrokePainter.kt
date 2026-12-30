package dev.voidfemme.ink

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/**
 * The library's own stroke look: round-capped segments whose width follows pressure.
 * Used by the Plain and Front-buffer backends, and by every backend for strokes
 * given to setStrokes(). Not thread-safe: give each drawing thread its own instance.
 */
class StrokePainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** Pressure 0..1 maps to 35%..100% of the stroke width. */
    fun widthAt(base: Float, pressure: Float) = base * (0.35f + 0.65f * pressure.coerceIn(0f, 1f))

    fun segment(canvas: Canvas, a: InkPoint, b: InkPoint, color: Int, base: Float) {
        paint.color = color
        paint.strokeWidth = widthAt(base, (a.pressure + b.pressure) / 2f)
        canvas.drawLine(a.x, a.y, b.x, b.y, paint)
    }

    fun points(canvas: Canvas, pts: List<InkPoint>, color: Int, base: Float) {
        when (pts.size) {
            0 -> return
            1 -> segment(canvas, pts[0], pts[0], color, base)  // a dot
            else -> {
                // neighbouring pieces of the same width go down together: one call to the canvas for
                // many of them, not one each (a line from the apparatus has thousands, all alike).
                // Into a bitmap a long run is quicker still as one path
                paint.color = color
                var n = 0
                var width = 0f
                var a = pts[0]
                val asPath = !canvas.isHardwareAccelerated
                fun flush() {
                    if (n == 0) return
                    paint.strokeWidth = width
                    if (asPath && n >= 4 * LONG) {
                        path.rewind()
                        path.moveTo(run[0], run[1])
                        for (k in 0 until n step 4) path.lineTo(run[k + 2], run[k + 3])
                        canvas.drawPath(path, paint)
                    } else canvas.drawLines(run, 0, n, paint)
                    n = 0
                }
                for (i in 1 until pts.size) {
                    val b = pts[i]
                    val w = widthAt(base, (a.pressure + b.pressure) / 2f)
                    if (w != width || n == run.size) { flush(); width = w }
                    run[n++] = a.x; run[n++] = a.y; run[n++] = b.x; run[n++] = b.y
                    a = b
                }
                flush()
            }
        }
    }

    private val path = Path()
    /** Pieces waiting to be drawn, x and y of both ends: one array for good, as this is asked for every frame of writing. */
    private val run = FloatArray(4 * RUN)

    private companion object {
        /** Most pieces drawn in one call. */
        const val RUN = 500
        /** A run of at least this many pieces goes into a bitmap as a path. */
        const val LONG = 8
    }

    fun stroke(canvas: Canvas, s: InkStroke) = if (s.filled) shape(canvas, s) else points(canvas, s.points, s.color, s.width)

    private fun shape(canvas: Canvas, s: InkStroke) {
        path.rewind()
        path.fillType = Path.FillType.EVEN_ODD
        s.points.forEachIndexed { i, p -> if (i == 0 || p.pressure <= 0f) { if (i > 0) path.close(); path.moveTo(p.x, p.y) } else path.lineTo(p.x, p.y) }
        path.close()
        paint.style = Paint.Style.FILL; paint.color = s.color
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        path.fillType = Path.FillType.WINDING
    }
}
