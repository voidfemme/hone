package dev.voidfemme.hone.core.apparatus

import java.math.BigDecimal
import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * How many turns a linked pivot makes for one turn of its chain's lead: an exact fraction in
 * lowest terms, always above zero (which way it turns is kept apart, [ChainPivot.reverse]).
 *
 * The speed is what is stored, and the gray ring's radius is worked out from it (arrow / speed).
 * So stretching the arrow can't change the speed, and a typed 1/3 stays exactly 1/3.
 */
@ConsistentCopyVisibility // copy() is private like the constructor, so a speed can't skip lowest terms
data class Speed private constructor(val num: Long, val den: Long) {
    val value: Double get() = num.toDouble() / den

    /** "2", "3/2", "1.618": a decimal where it is one exactly and the fraction would be harder to read. */
    val label: String get() = when {
        den == 1L -> num.toString()
        den > 4 && plainDecimal() -> BigDecimal(num).divide(BigDecimal(den)).stripTrailingZeros().toPlainString()
        else -> "$num/$den"
    }

    private fun plainDecimal(): Boolean {
        var d = den
        while (d % 2 == 0L) d /= 2
        while (d % 5 == 0L) d /= 5
        return d == 1L
    }

    /** What typing gave: a speed, and which way it turns when a minus sign said so (null: as it was). */
    class Typed(val speed: Speed, val reverse: Boolean?)

    companion object {
        val ONE = Speed(1, 1)
        const val MIN = 0.01
        const val MAX = 100.0

        /** The simple ratios the ring clicks into. */
        val STOPS = listOf(of(1, 2), of(1, 1), of(3, 2), of(2, 1), of(3, 1))

        fun of(num: Long, den: Long): Speed {
            require(num > 0 && den > 0)
            val g = gcd(num, den)
            return Speed(num / g, den / g)
        }

        /** A speed set by hand (the ring dragged), to a thousandth. */
        fun near(v: Double): Speed = of((v.coerceIn(MIN, MAX) * 1000).roundToLong().coerceAtLeast(1), 1000)

        /** "5/3", "1.618", "-2" (reversed), "+2": exactly what was typed, or null if it isn't a speed from 0.01 to 100. */
        fun parse(text: String): Typed? {
            var s = text.trim().replace('\u2212', '-').replace(',', '.').replace(" ", "")
            if (s.length !in 1..24) return null
            val reverse = when (s[0]) { '-' -> true; '+' -> false; else -> null }
            if (reverse != null) s = s.drop(1)
            val parts = s.split('/')
            if (parts.size > 2 || parts.any { !NUMBER.matches(it) }) return null
            val top = parts[0].toBigDecimalOrNull() ?: return null
            val under = if (parts.size == 2) parts[1].toBigDecimalOrNull() ?: return null else BigDecimal.ONE
            if (top.signum() <= 0 || under.signum() <= 0) return null
            // both to whole numbers, then lowest terms
            val scale = maxOf(top.scale(), under.scale(), 0)
            val a = top.setScale(scale).unscaledValue(); val b = under.setScale(scale).unscaledValue()
            val g = a.gcd(b)
            val n = a / g; val d = b / g
            if (n > LIMIT || d > LIMIT) return null
            val speed = Speed(n.toLong(), d.toLong())
            return if (speed.value in MIN..MAX) Typed(speed, reverse) else null
        }

        /**
         * How many turns of the lead bring every arm back where it started: the least common
         * multiple of the denominators (each speed is in lowest terms). Null past [most].
         */
        fun closingTurns(speeds: List<Speed>, most: Long = Long.MAX_VALUE): Long? {
            var l = 1L
            for (s in speeds) {
                val k = s.den / gcd(l, s.den)
                if (l > most / k) return null
                l *= k
            }
            return l
        }

        /**
         * The speed the ring asks for at [ring] from its dot with an arrow [arrow] long: a simple
         * ratio when the ring is close to that ratio's place, or as it is, to a thousandth. Without [clicks], always as it is.
         */
        fun fromRing(arrow: Float, ring: Float, clicks: Boolean = true): Speed {
            if (!clicks) return near((arrow / ring).toDouble())
            val places = STOPS.map { arrow / it.value.toFloat() }
            val k = places.indices.minBy { abs(places[it] - ring) }
            // the places crowd together on a short arrow: the click reaches a third of the way to the next one at most
            val gap = places.indices.filter { it != k }.minOf { abs(places[it] - places[k]) }
            return if (abs(places[k] - ring) <= min(RING_CLICK, gap / 3f)) STOPS[k] else near((arrow / ring).toDouble())
        }

        /** How close, dp, the ring must be to a simple ratio's place to click into it. */
        const val RING_CLICK = 4f

        private val NUMBER = Regex("\\d+(\\.\\d*)?|\\.\\d+")
        private val LIMIT = BigInteger.valueOf(1_000_000_000L)
        private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
        private fun String.toBigDecimalOrNull(): BigDecimal? = runCatching { BigDecimal(this) }.getOrNull()
    }
}
