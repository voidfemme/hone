package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint

/**
 * The points of a stroke scaled by [k] about (fromX, fromY) and put at (toX, toY), made one at a
 * time when asked for instead of copied up front. Laying a page out moves every stroke on it, and
 * the layout after each edit moves them all again (everything below the edit shifts down a line):
 * copying every point each time is what ran long pages out of memory. This keeps the source list
 * and six numbers; the points it hands out are the same floats the copy gave.
 */
class MovedPoints(
    val src: List<InkPoint>, private val k: Double,
    private val fromX: Double, private val fromY: Double, private val toX: Double, private val toY: Double,
) : AbstractList<InkPoint>(), RandomAccess {
    override val size: Int get() = src.size

    override fun get(index: Int): InkPoint {
        val p = src[index]
        return p.copy(x = (toX + (p.x - fromX) * k).toFloat(), y = (toY + (p.y - fromY) * k).toFloat())
    }

    /** The lowest and highest y of the moved points, without making them (one pass over the source's). */
    fun yRange(): Pair<Float, Float> {
        var a = Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (p in src) { if (p.y < a) a = p.y; if (p.y > b) b = p.y }
        val y0 = (toY + (a - fromY) * k).toFloat()
        val y1 = (toY + (b - fromY) * k).toFloat()
        return minOf(y0, y1) to maxOf(y0, y1)
    }

    companion object {
        /** The lowest and highest y of [points], without copying them when they were made by a move. */
        fun yRange(points: List<InkPoint>): Pair<Float, Float> {
            if (points is MovedPoints) return points.yRange()
            var a = Float.MAX_VALUE; var b = -Float.MAX_VALUE
            for (p in points) { if (p.y < a) a = p.y; if (p.y > b) b = p.y }
            return a to b
        }
    }
}
