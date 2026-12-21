package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Dashes, found by their shape the way list numbers are repaired from the list: a word
 * that is one short, flat, straight stroke is a dash. The reader often gives such a stroke
 * a letter ("l", "1", "_") or nothing; at the start of a paragraph it is a list bullet
 * (the same bullet as the item before), elsewhere a hyphen, en dash or em dash by length.
 */
object Dashes {
    /** Longest dash, in x-heights: past this it is a rule or a strike-through, not a mark. */
    const val MAX_WIDTH = 1.7
    /** Shortest, so a dot or a speck is not one. */
    const val MIN_WIDTH = 0.3
    /** Height over width: flat. */
    const val MAX_SLOPE = 0.22

    /** Is [strokes] (one word's main strokes) a lone dash at letter size [xh]? */
    fun isDash(strokes: List<InkStroke>, minor: List<InkStroke>, xh: Double): Boolean {
        if (strokes.size != 1 || minor.isNotEmpty() || xh <= 0.0) return false
        val pts = strokes[0].points
        if (pts.size < 2) return false
        val w = (pts.maxOf { it.x } - pts.minOf { it.x }).toDouble()
        val h = (pts.maxOf { it.y } - pts.minOf { it.y }).toDouble()
        if (w < MIN_WIDTH * xh || w > MAX_WIDTH * xh || h > MAX_SLOPE * w + 0.06 * xh) return false
        // straight: the path isn't much longer than the way across (no wavy "~", no hook)
        var path = 0.0
        for (i in 1 until pts.size) path += hypot((pts[i].x - pts[i - 1].x).toDouble(), (pts[i].y - pts[i - 1].y).toDouble())
        val chord = hypot((pts.last().x - pts.first().x).toDouble(), (pts.last().y - pts.first().y).toDouble())
        return chord > 0.0 && path <= 1.35 * chord
    }

    /** True for a reading that is already a dash or bullet mark ("-", "–", "—", "•"…). */
    fun isDashText(t: String): Boolean = t.trim().let { it.isNotEmpty() && it.all { c -> c in "-‐–—−" } }

    /**
     * What a dash [widthXh] letters wide says: [bullet] (the list's own, if the item before
     * had one) when it starts a paragraph, else "-", "–" or "—" by length.
     */
    fun text(widthXh: Double, atStart: Boolean, bullet: String?): String = when {
        atStart -> bullet ?: "-"
        widthXh < 0.65 -> "-"
        widthXh < 1.1 -> "–"
        else -> "—"
    }

    /** The reading to use for a word of ink [strokes], or null to keep what was read. */
    fun repair(read: String?, strokes: List<InkStroke>, minor: List<InkStroke>, xh: Double, atStart: Boolean, bullet: String?): String? {
        if (!isDash(strokes, minor, xh)) return null
        if (read != null && (isDashText(read) || Lists.marker(read)?.kind == Lists.Kind.BULLET)) return null
        val pts = strokes[0].points
        val w = (pts.maxOf { it.x } - pts.minOf { it.x }).toDouble() / xh
        return text(w, atStart, bullet)
    }
}
