package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint

/**
 * A stroke's points kept in two plain arrays (24 bytes a point) instead of one object each
 * (about 44), and handed out one at a time when asked for. A long document holds over a
 * million points, so this is tens of megabytes. Read only, like every point list here.
 */
class PackedPoints internal constructor(
    private val f: FloatArray, private val t: IntArray, private val t0: Long,
) : AbstractList<InkPoint>(), RandomAccess {
    override val size: Int get() = t.size

    override fun get(index: Int): InkPoint {
        val i = index * 5
        return InkPoint(f[i], f[i + 1], f[i + 2], f[i + 3], f[i + 4], t0 + t[index])
    }

    companion object {
        /** [points] packed; returned as they are when packed or lazy already, or when times don't fit. */
        fun of(points: List<InkPoint>): List<InkPoint> {
            if (points is PackedPoints || points is MovedPoints || points.isEmpty()) return points
            val n = points.size
            val f = FloatArray(n * 5)
            val t = IntArray(n)
            val t0 = points[0].timeMs
            for (k in 0 until n) {
                val p = points[k]
                val d = p.timeMs - t0
                if (d < Int.MIN_VALUE || d > Int.MAX_VALUE) return points
                val i = k * 5
                f[i] = p.x; f[i + 1] = p.y; f[i + 2] = p.pressure; f[i + 3] = p.tilt; f[i + 4] = p.orientation
                t[k] = d.toInt()
            }
            return PackedPoints(f, t, t0)
        }
    }
}
