package dev.voidfemme.hone.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/**
 * A seamless paper texture tile, made from noise rather than an image file.
 *
 * Each pixel is either a light or a dark speck: white with some alpha where the
 * paper catches light, black with some alpha in its hollows. Drawn over any page
 * colour, that lightens and darkens the colour itself, so the same tile reads as
 * paper on cream, on grey, or on a dark page.
 */
object Paper {

    /**
     * ARGB pixels, [size] x [size], row by row. The tile wraps on both edges.
     * [grain] scales the texture (1 = fine paper, 3 = coarse), [fibers] adds the
     * faint threads you see in cotton paper. Alpha tops out around 90 of 255; the
     * strength setting fades it further when drawn.
     */
    fun tile(size: Int = 256, grain: Double = 1.0, fibers: Double = 0.5, seed: Int = 7): IntArray {
        val rnd = Random(seed)
        val field = DoubleArray(size * size)

        // several octaves of value noise that wraps at the tile edge
        var amp = 1.0
        var cells = (size / (16.0 * grain)).toInt().coerceIn(2, size)
        var total = 0.0
        repeat(5) {
            val lattice = DoubleArray(cells * cells) { rnd.nextDouble() * 2 - 1 }
            for (y in 0 until size) for (x in 0 until size) {
                val fx = x.toDouble() * cells / size
                val fy = y.toDouble() * cells / size
                val x0 = floor(fx).toInt(); val y0 = floor(fy).toInt()
                val tx = smooth(fx - x0); val ty = smooth(fy - y0)
                fun at(i: Int, j: Int) = lattice[(j % cells) * cells + (i % cells)]
                val top = lerp(at(x0, y0), at(x0 + 1, y0), tx)
                val bottom = lerp(at(x0, y0 + 1), at(x0 + 1, y0 + 1), tx)
                field[y * size + x] += amp * lerp(top, bottom, ty)
            }
            total += amp
            amp *= 0.55
            cells = (cells * 2).coerceAtMost(size)
        }
        for (i in field.indices) field[i] /= total

        // fine speckle, the tooth of the paper
        for (i in field.indices) field[i] += (rnd.nextDouble() * 2 - 1) * 0.35

        // fibers: short, faint, slightly curved threads, wrapped around the edges
        val count = (size * size / 900.0 * fibers).toInt()
        repeat(count) {
            var x = rnd.nextDouble() * size
            var y = rnd.nextDouble() * size
            var a = rnd.nextDouble() * Math.PI * 2
            val len = 6 + rnd.nextDouble() * 18 * grain
            val shade = if (rnd.nextBoolean()) 0.5 else -0.4
            var t = 0.0
            while (t < len) {
                val i = ((y.toInt() % size + size) % size) * size + ((x.toInt() % size + size) % size)
                field[i] += shade
                x += cos(a); y += sin(a); a += (rnd.nextDouble() - 0.5) * 0.3
                t += 1.0
            }
        }

        return IntArray(size * size) { i ->
            val v = field[i].coerceIn(-1.0, 1.0)
            val alpha = (abs(v) * 90).toInt().coerceIn(0, 255)
            if (v >= 0) (alpha shl 24) or 0xffffff else (alpha shl 24)
        }
    }

    private fun smooth(t: Double) = t * t * (3 - 2 * t)
}
