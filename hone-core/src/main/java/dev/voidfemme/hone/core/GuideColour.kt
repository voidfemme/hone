package dev.voidfemme.hone.core

import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.pow

/**
 * The colour of a thin guide line, worked out from what lies behind it (voidfemme, 12/29): the same hue as the
 * ground, a deeper or a paler shade of it, just as far off in lightness as [ask] says. So it reads the same
 * on cream, on a dark page and on a coloured drawing, and belongs to all of them.
 *
 * On [page] itself it is deeper on a light page and paler on a dark one, and it keeps to that side over
 * everything the side has room for, so a line doesn't change over at every stroke it passes.
 * [ask] is a contrast ratio as the web's accessibility rules count it (WCAG 2).
 */
class GuideColour(private val page: Int, private val ask: Double = ASK) {
    private val home = lab(page)
    private val deeper = light(page) > TURN

    /** What stands out from [ground] (alpha is not looked at); opaque. */
    fun against(ground: Int): Int {
        val y = light(ground); val g = lab(ground)
        val dark = (y + 0.05) / ask - 0.05 >= 0.0; val pale = (y + 0.05) * ask - 0.05 <= 1.0
        val down = if (deeper) dark || !pale && y > TURN else !pale && (dark || y > TURN)
        // the ground's own hue; a gray one leans a little toward the page's
        var a = g[1] * KEEP; var b = g[2] * KEEP
        val h = hypot(home[1], home[2])
        if (h > 1e-3) { a += home[1] / h * LEAN; b += home[2] / h * LEAN }
        // yellow made deep turns to olive; a little toward brown is the shade the eye takes for the same
        if (down && b > 0) a += b * WARM
        val c = hypot(a, b)
        if (c > MOST) { a *= MOST / c; b *= MOST / c }
        // lightness only rises with l, so halving finds it
        var lo = if (down) 0.0 else g[0]; var hi = if (down) g[0] else 1.0
        repeat(14) {
            val mid = (lo + hi) / 2
            val far = contrast(rgb(mid, a, b), ground) >= ask
            if (far == down) lo = mid else hi = mid
        }
        return rgb(if (down) lo else hi, a, b)
    }

    /**
     * For a picture of the ground, [w] by [h]: softened, so that a line crossing thin ink takes the place's
     * colour and not each stroke's, and every pixel turned into the colour that stands out there. The outermost pixels
     * are the page's, which is what is beyond them.
     */
    fun over(ground: IntArray, w: Int, h: Int): IntArray {
        val soft = soften(ground, w, h)
        val known = HashMap<Int, Int>()
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val edge = x == 0 || y == 0 || x == w - 1 || y == h - 1
            // five bits a channel: near enough, and few to work out
            val k = (if (edge) page else soft[y * w + x]) shr 3 and 0x1f1f1f
            out[y * w + x] = known.getOrPut(k) { against((k shl 3) or 0x040404) }
        }
        return out
    }

    companion object {
        /** How far a guide stands off its ground at full strength; the lines themselves are thin and partly see-through. */
        const val ASK = 4.5
        /** Where black and white are as far from a ground. */
        private const val TURN = 0.179
        private const val KEEP = 1.0; private const val LEAN = 0.02; private const val WARM = 0.3; private const val MOST = 0.11

        /** Half the size: each pixel the middle of four. [w] and [h] are even. */
        fun half(p: IntArray, w: Int, h: Int) = IntArray(w / 2 * (h / 2)) { i ->
            val x = i % (w / 2) * 2; val o = i / (w / 2) * 2 * w + x
            mean(4) { k -> p[o + (k and 1) + (k shr 1) * w] }
        }

        private fun soften(p: IntArray, w: Int, h: Int): IntArray {
            val across = IntArray(p.size) { i -> val x = i % w; val o = i - x; mean(3) { k -> p[o + (x + k - 1).coerceIn(0, w - 1)] } }
            return IntArray(p.size) { i -> val x = i % w; val y = i / w; mean(3) { k -> across[(y + k - 1).coerceIn(0, h - 1) * w + x] } }
        }

        private inline fun mean(n: Int, at: (Int) -> Int): Int {
            var r = n / 2; var g = n / 2; var b = n / 2
            for (k in 0 until n) { val c = at(k); r += c shr 16 and 0xff; g += c shr 8 and 0xff; b += c and 0xff }
            return (0xff shl 24) or (r / n shl 16) or (g / n shl 8) or b / n
        }

        private fun line(v: Int): Double { val x = v / 255.0; return if (x <= 0.04045) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4) }
        private fun back(v: Double): Int { val x = v.coerceIn(0.0, 1.0); return ((if (x <= 0.0031308) 12.92 * x else 1.055 * x.pow(1 / 2.4) - 0.055) * 255 + 0.5).toInt() }

        /** Relative luminance, 0 to 1. */
        fun light(c: Int) = 0.2126 * line(c shr 16 and 0xff) + 0.7152 * line(c shr 8 and 0xff) + 0.0722 * line(c and 0xff)
        fun contrast(a: Int, b: Int): Double { val x = light(a); val y = light(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }

        /** Oklab, where lightness, and hue by angle, are as the eye has them (Björn Ottosson, 2020). */
        internal fun lab(c: Int): DoubleArray {
            val r = line(c shr 16 and 0xff); val g = line(c shr 8 and 0xff); val b = line(c and 0xff)
            val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            return doubleArrayOf(0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s, 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s)
        }

        /** Back from [lab]; a colour the screen hasn't got loses some of its strength, not its hue. */
        internal fun rgb(l: Double, a0: Double, b0: Double): Int {
            var a = a0; var b = b0
            for (go in 0..12) {
                val x = l + 0.3963377774 * a + 0.2158037573 * b; val y = l - 0.1055613458 * a - 0.0638541728 * b; val z = l - 0.0894841775 * a - 1.2914855480 * b
                val p = x * x * x; val q = y * y * y; val s = z * z * z
                val r = 4.0767416621 * p - 3.3077115913 * q + 0.2309699292 * s
                val g = -1.2684380046 * p + 2.6097574011 * q - 0.3413193965 * s
                val u = -0.0041960863 * p - 0.7034186147 * q + 1.7076147010 * s
                if (go == 12 || minOf(r, g, u) >= -1e-4 && maxOf(r, g, u) <= 1.0001) return (0xff shl 24) or (back(r) shl 16) or (back(g) shl 8) or back(u)
                a *= 0.8; b *= 0.8
            }
            error("not reached")
        }
    }
}
