package dev.voidfemme.ink

import android.graphics.Canvas
import android.graphics.Paint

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
            else -> for (i in 1 until pts.size) segment(canvas, pts[i - 1], pts[i], color, base)
        }
    }

    fun stroke(canvas: Canvas, s: InkStroke) = points(canvas, s.points, s.color, s.width)
}
