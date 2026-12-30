package dev.voidfemme.hone.core

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot

/**
 * How ink seeps through a shape from where the pen touched it: when it gets to each spot. It goes
 * round what is in its way, not through it, and quicker along some of the paper than the rest, so
 * its edge is lobes and fingers and not a circle.
 */
object Seep {
    /**
     * For each of [w] by [h] cells, when the ink is there: 0 at the touch ([x], [y]), 1 at the last of them, and -1 where
     * [m] has no shape. Within [drop] cells of the touch it is there from the start. [seed]: which piece of paper.
     */
    fun times(m: BooleanArray, w: Int, h: Int, x: Int, y: Int, drop: Float, seed: Long): FloatArray {
        val out = FloatArray(w * h) { -1f }
        var from = -1; var least = Double.MAX_VALUE
        for (i in m.indices) if (m[i]) { val d = hypot((i % w - x).toDouble(), (i / w - y).toDouble()); if (d < least) { least = d; from = i } }
        if (from < 0) return out
        val paper = paper(w, h, seed)
        val best = IntArray(w * h) { Int.MAX_VALUE }
        // the nearest first: what is as far as another is in the same heap, and no step is as long as there are heaps
        val heaps = Array(HEAPS) { Heap() }
        best[from] = 0; heaps[0].add(from); var left = 1; var far = 0
        while (left > 0) {
            val heap = heaps[far % HEAPS]
            while (heap.size > 0) {
                val i = heap.take(); left--
                if (best[i] != far) continue
                val cx = i % w; val cy = i / w
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = cx + dx; val ny = cy + dy
                    if (dx == 0 && dy == 0 || nx !in 0 until w || ny !in 0 until h) continue
                    val n = nx + ny * w
                    // not through the corner between two lines
                    if (!m[n] || dx != 0 && dy != 0 && !m[cx + ny * w] && !m[nx + cy * w]) continue
                    val d = far + maxOf(1, ((if (dx != 0 && dy != 0) 14 else 10) * paper[n]).toInt()).coerceAtMost(HEAPS - 1)
                    if (d < best[n]) { best[n] = d; heaps[d % HEAPS].add(n); left++ }
                }
            }
            far++
        }
        // a part that hangs together with the rest only under a line: as far as it is straight across
        var last = 1f
        for (i in m.indices) if (m[i]) {
            val straight = hypot((i % w - x).toDouble(), (i / w - y).toDouble()).toFloat()
            out[i] = if (straight <= drop) 0f else if (best[i] == Int.MAX_VALUE) 10 * straight else best[i].toFloat()
            last = maxOf(last, out[i])
        }
        for (i in out.indices) if (out[i] > 0) out[i] /= last
        return out
    }

    /** How slowly each cell takes ink, about 1: broad patches, and fibres in them. */
    private fun paper(w: Int, h: Int, seed: Long): FloatArray {
        val broad = maxOf(w, h) / 7.0; val fine = maxOf(w, h) / 28.0
        return FloatArray(w * h) { i ->
            val x = (i % w).toDouble(); val y = (i / w).toDouble()
            exp(1.1 * noise(x / broad, y / broad, seed) + 0.9 * noise(x / fine, y / fine, seed + 1) + 0.5 * noise(x / 1.7, y / 1.7, seed + 2)).toFloat()
        }
    }

    /** From -1 to 1, smooth, the same every time. */
    private fun noise(x: Double, y: Double, seed: Long): Double {
        val x0 = floor(x); val y0 = floor(y)
        fun s(t: Double) = t * t * (3 - 2 * t)
        val u = s(x - x0); val v = s(y - y0)
        fun at(i: Int, j: Int): Double {
            var n = (x0.toLong() + i) * 374761393L + (y0.toLong() + j) * 668265263L + seed * 2147483647L
            n = (n xor (n ushr 13)) * 1274126177L; n = n xor (n ushr 16)
            return (n and 0xffff) / 32767.5 - 1
        }
        return (at(0, 0) * (1 - u) + at(1, 0) * u) * (1 - v) + (at(0, 1) * (1 - u) + at(1, 1) * u) * v
    }

    private class Heap {
        private var a = IntArray(64)
        var size = 0
            private set
        fun add(i: Int) { if (size == a.size) a = a.copyOf(size * 2); a[size++] = i }
        fun take() = a[--size]
    }
    private const val HEAPS = 256
}
