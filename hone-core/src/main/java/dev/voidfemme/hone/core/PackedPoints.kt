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
            if (points is PackedPoints || points is EvenPoints || points is MovedPoints || points.isEmpty()) return points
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
            return of(f, t, t0)
        }

        /** The same points in as little as they need: made ones (a typeface's) differ only in where they are. */
        internal fun of(f: FloatArray, t: IntArray, t0: Long): List<InkPoint> {
            val n = t.size
            if (n < 3) return PackedPoints(f, t, t0)
            val step = t[1]
            for (k in 1 until n) {
                val i = k * 5
                if (f[i + 2] != f[2] || f[i + 3] != f[3] || f[i + 4] != f[4] || t[k] - t[k - 1] != step) return PackedPoints(f, t, t0)
            }
            return EvenPoints(FloatArray(n * 2) { f[it / 2 * 5 + it % 2] }, f[2], f[3], f[4], t0, step)
        }
    }
}

/** Points one [step] of time apart, all pressed and held alike: 8 bytes each. */
internal class EvenPoints(
    private val xy: FloatArray, private val pressure: Float, private val tilt: Float, private val orientation: Float, private val t0: Long, private val step: Int,
) : AbstractList<InkPoint>(), RandomAccess {
    /** What [InkCodec] makes of them, while there is room. */
    @Volatile var packed: java.lang.ref.SoftReference<ByteArray>? = null
    override val size: Int get() = xy.size / 2
    override fun get(index: Int) = InkPoint(xy[index * 2], xy[index * 2 + 1], pressure, tilt, orientation, t0 + index.toLong() * step)
}
