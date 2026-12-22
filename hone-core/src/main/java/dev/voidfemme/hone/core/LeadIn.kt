package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.hypot

/**
 * The lead-in your cursive starts many words with: a c's little opening loop, a w's
 * hook, the upstroke into an n. A recognizer reads it as a letter of its own ("ammon"
 * for "common", "urapping" for "wrapping", "rumbers" for "numbers"), so the word is
 * also read once without it. Only a short start of the first stroke goes, ending
 * where the first real downstroke begins.
 */
object LeadIn {

    /**
     * [strokes] without the first stroke's lead-in, or null when it has none worth
     * trimming. [xHeight] in the strokes' own units (screen y grows downward).
     */
    fun trim(strokes: List<InkStroke>, xHeight: Double): List<InkStroke>? {
        if (strokes.isEmpty() || xHeight <= 0) return null
        val first = strokes.minBy { it.points.firstOrNull()?.timeMs ?: Long.MAX_VALUE }
        val cut = cutAt(first, xHeight) ?: return null
        val rest = first.withPoints(first.points.subList(cut, first.points.size))
        return strokes.map { if (it === first) rest else it }
    }

    /**
     * Where the lead-in of [s] ends, or null. That's the top of the first downstroke
     * longer than half an x-height, when the ink before it is short (under [MAX_PATH]
     * x-heights along the pen's path) and narrow, so a whole letter is never cut off.
     */
    fun cutAt(s: InkStroke, xHeight: Double): Int? {
        val p = s.points
        if (p.size < 8) return null
        var path = 0.0
        var top = 0          // highest point so far (smallest y): where a downstroke would start
        for (i in 1 until p.size) {
            path += hypot((p[i].x - p[i - 1].x).toDouble(), (p[i].y - p[i - 1].y).toDouble())
            // the lead-in and the start of the downstroke together stay short; past that,
            // what's before the downstroke is more likely a letter's bowl ("a", "d") than a lead-in
            if (path > MAX_PATH * xHeight) return null
            if (p[i].y < p[top].y) top = i
            // a downstroke from that top, half an x-height long so far
            if (p[i].y - p[top].y > 0.5 * xHeight) {
                if (top < 2) return null      // it starts with the downstroke: no lead-in
                val lead = p.subList(0, top + 1)
                val width = lead.maxOf { it.x } - lead.minOf { it.x }
                val leadPath = (1..top).sumOf { k -> hypot((p[k].x - p[k - 1].x).toDouble(), (p[k].y - p[k - 1].y).toDouble()) }
                if (leadPath < 0.25 * xHeight || width > 0.7 * xHeight) return null
                // the rest must still be most of the stroke
                return if (top < p.size * 0.4) top else null
            }
        }
        return null
    }

    /** How far along the pen's path a lead-in and the first half x-height of the downstroke after it can go, in x-heights. */
    const val MAX_PATH = 1.3
}
