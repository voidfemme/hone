package dev.voidfemme.hone.core

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The colour compass, without its drawing. Twelve colours stand round it like hours, yellow at the
 * top, then orange, red, violet, blue and green. The middle is light and the rim is dark. Where a
 * hand points is a colour ([Pick.turn], in hours) and how far out its handle is, how light it is.
 *
 * It is measured in its own units: [SIZE] across, whatever size it is drawn.
 */
object ColourCompass {
    const val HOURS = 12
    const val RINGS = 7
    const val SIZE = 288.0
    /** The handle goes from here (white) ... */
    const val INNER = 17.0
    /** ... to here (black), where the disc ends. */
    const val RIM = 111.0
    /** Round it, past a margin the hand's arrow stands in, the one field that is picked. */
    const val RING_IN = 126.0
    const val RING_OUT = 143.0

    val NAMES = listOf("yellow", "yellow-orange", "orange", "red-orange", "red", "red-violet", "violet", "blue-violet", "blue", "blue-green", "green", "yellow-green")

    /** The hue at each hour, in degrees, going down all the way round. A painter's circle has more room for the warm colours than the spectrum does. */
    private val HUES = doubleArrayOf(54.0, 42.0, 28.0, 14.0, 4.0, -32.0, -75.0, -105.0, -142.0, -180.0, -225.0, -280.0, -306.0)

    /** A colour as the compass holds it: the hour, and 0..1 for how strong, how light and how solid. */
    data class Pick(val turn: Double, val strength: Double, val light: Double, val solid: Double = 1.0) {
        val argb: Int get() = ColourCompass.argb(turn, strength, light, solid)
        /** Said in words, for whoever can't see it. */
        val said: String get() = when {
            light < 0.01 -> "black"
            light > 0.99 -> "white"
            strength < 0.01 -> "grey, light ${percent(light)}"
            else -> "${NAMES[turn.roundToInt().mod(HOURS)]}, light ${percent(light)}"
        }
    }

    private fun percent(v: Double) = (v * 100).roundToInt()

    fun hueOf(turn: Double): Double {
        val t = turn.mod(HOURS.toDouble()); val i = floor(t).toInt().coerceAtMost(HOURS - 1)
        return (HUES[i] + (HUES[i + 1] - HUES[i]) * (t - i)).mod(360.0)
    }

    fun turnOf(hue: Double): Double {
        val h = hue.mod(360.0)
        for (g in listOf(h, h - 360)) for (i in 0 until HOURS)
            if (g <= HUES[i] && g >= HUES[i + 1]) return (i + (HUES[i] - g) / (HUES[i] - HUES[i + 1])).mod(HOURS.toDouble())
        return 0.0
    }

    fun argb(turn: Double, strength: Double, light: Double, solid: Double = 1.0): Int {
        val h = hueOf(turn); val s = strength.coerceIn(0.0, 1.0); val l = light.coerceIn(0.0, 1.0)
        fun ch(n: Int): Int {
            val k = (n + h / 30).mod(12.0)
            return ((l - s * minOf(l, 1 - l) * maxOf(-1.0, minOf(k - 3, 9 - k, 1.0))) * 255).roundToInt().coerceIn(0, 255)
        }
        return ((solid.coerceIn(0.0, 1.0) * 255).roundToInt() shl 24) or (ch(0) shl 16) or (ch(8) shl 8) or ch(4)
    }

    /**
     * Where [argb] is. A grey has no colour of its own, and black and white no strength either: there
     * the hand stays as it was ([was]), so a colour taken to black comes back as itself.
     */
    fun of(argb: Int, was: Pick? = null): Pick {
        val (h, s, l) = HexColor.toHsl(argb)
        val grey = s < 1e-9; val end = l < 1e-9 || l > 1 - 1e-9
        return Pick(if (grey) was?.turn ?: 0.0 else turnOf(h), if (end) was?.strength ?: 0.0 else s, l, HexColor.alpha(argb) / 255.0)
    }

    /** How far out the handle is for this [light]. */
    fun reach(light: Double) = INNER + (1 - light.coerceIn(0.0, 1.0)) * (RIM - INNER)

    /** The hand put at ([x], [y]) from the middle; [settle]: in the middle of the nearest field. */
    fun at(x: Double, y: Double, from: Pick, settle: Boolean): Pick {
        val r = hypot(x, y)
        // in the very middle it points nowhere, so it keeps pointing where it did
        val t = if (r < 4) from.turn else (atan2(x, -y) / (2 * PI) * HOURS).mod(HOURS.toDouble())
        val out = ((r - INNER) / (RIM - INNER)).coerceIn(0.0, 1.0)
        return if (!settle) from.copy(turn = t, light = 1 - out)
            else from.copy(turn = t.roundToInt().mod(HOURS).toDouble(), light = lightOf(floor(out * RINGS).toInt().coerceAtMost(RINGS - 1)))
    }

    /** How light ring [ring] is, counted from the middle. */
    fun lightOf(ring: Int) = 1 - (ring + 0.5) / RINGS

    /** To the next hour, or the one before. */
    fun turned(p: Pick, by: Int): Pick {
        val on = p.turn.roundToInt()
        // between two hours the first step goes to the one on that side
        val next = if (kotlin.math.abs(p.turn - on) < 0.01) on + by else if (by > 0) floor(p.turn).toInt() + 1 else floor(p.turn).toInt()
        return p.copy(turn = next.mod(HOURS).toDouble())
    }
    /** One ring lighter ([by] 1) or darker (-1). */
    fun lighter(p: Pick, by: Int) = p.copy(light = (p.light + by.toDouble() / RINGS).coerceIn(0.0, 1.0))
}
