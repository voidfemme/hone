package dev.voidfemme.hone.core

/**
 * Reads "x,y;x,y;..." without cutting it into strings first: the word samples run to
 * millions of numbers, and splitting them took most of ten seconds on a tablet.
 * Gives exactly the doubles String.toDouble gives.
 */
internal object PathText {
    private val TENS = DoubleArray(19) { "1e$it".toDouble() }

    /** The number in s[from until to]; NaN if it isn't one. */
    private fun num(s: String, from: Int, to: Int): Double {
        var i = from
        val neg = i < to && s[i] == '-'
        if (neg) i++
        var m = 0L
        var digits = 0
        var point = -1
        while (i < to) {
            val c = s[i]
            if (c in '0'..'9') { m = m * 10 + (c - '0'); digits++ }
            else if (c == '.' && point < 0) point = digits
            else break
            i++
        }
        // plain decimals short enough to be exact: one rounding, the division's
        if (i == to && digits in 1..15) {
            val v = m / TENS[if (point < 0) 0 else digits - point]
            return if (neg) -v else v
        }
        return s.substring(from, to).toDoubleOrNull() ?: Double.NaN
    }

    /** The points in s[from until to]. A pair that isn't two numbers is left out ([strict]: or has more). */
    fun parse(s: String, from: Int, to: Int, strict: Boolean): List<Vec> {
        val out = ArrayList<Vec>((to - from) / 14 + 1)
        var a = from
        while (a <= to) {
            var b = a
            var comma = -1
            var comma2 = -1
            while (b < to && s[b] != ';') {
                if (s[b] == ',') { if (comma < 0) comma = b else if (comma2 < 0) comma2 = b }
                b++
            }
            if (comma >= 0 && !(strict && comma2 >= 0)) {
                val x = num(s, a, comma)
                val y = num(s, comma + 1, if (comma2 >= 0) comma2 else b)
                if (!x.isNaN() && !y.isNaN()) out.add(Vec(x, y))
            }
            a = b + 1
        }
        return out
    }
}
