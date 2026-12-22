package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.abs

/**
 * Quotation marks written by hand: one or two short ticks (or dots) up at the top of a
 * line, beside a word rather than on it. They're written in every order: before the
 * word, after the closing quote has gone in, or after a pause on their own. Wherever
 * they're written, they belong to the word they sit beside, on that side of it.
 *
 * Measured at [xh], the size you write at.
 */
object QuoteMarks {

    /** How far before a word's first letter a quote can sit and still open it, in x-heights. */
    const val BEFORE_REACH = 1.3

    /** How far after a word's last letter a quote can sit and still close it, in x-heights. */
    const val AFTER_REACH = 1.6

    /** One tick of a quotation mark (or an apostrophe, or a dot): short, and narrow (no round letter is). */
    fun tick(s: InkStroke, xh: Double): Boolean {
        if (s.isDoodle()) return false
        val b = Box.of(s.points.vecs()) ?: return false
        return b.height <= 1.3 * xh && b.width <= 0.7 * xh
    }

    /**
     * Whether [strokes] (one to four ticks) sit high beside the letters of [body]: their
     * bottom above the middle of those letters, where a quote sits and a period or comma
     * never does.
     */
    fun high(strokes: List<InkStroke>, body: List<InkStroke>, xh: Double): Boolean {
        if (strokes.isEmpty() || strokes.size > 4 || strokes.any { !tick(it, xh) }) return false
        val letters = body.filter { !it.isDoodle() && it.points.isNotEmpty() }
        if (letters.isEmpty()) return false
        val mid = median(letters.flatMap { s -> s.points.map { it.y.toDouble() } })
        val bottom = strokes.maxOf { s -> s.points.maxOf { it.y.toDouble() } }
        return bottom <= mid
    }

    /** Before or after a word. */
    enum class Side { BEFORE, AFTER }

    /**
     * Which side of a word (the box of its letters, [word]) a quote at [q] is on: just
     * before its first letter or just after its last, up at the word's height. Null if
     * it's on the word (a dot, an apostrophe), too far away, or on another line.
     */
    fun side(q: Box, word: Box, xh: Double): Side? {
        if (q.maxY > word.maxY + 0.2 * xh || q.centerY < word.minY - 1.4 * xh) return null
        return when {
            q.centerX < word.minX && word.minX - q.centerX <= BEFORE_REACH * xh -> Side.BEFORE
            q.centerX > word.maxX && q.centerX - word.maxX <= AFTER_REACH * xh -> Side.AFTER
            else -> null
        }
    }

    /**
     * A quote written just after a word, with nothing after it yet, can close that word
     * ([prev], the box of its letters) or open the next one. When the next writing comes
     * ([next], its first stroke), the side it hugs decides: closer to the word before, it
     * closes that word; closer to the new writing, it opens it. Writing that starts
     * somewhere else (another line, back to the left) means it closed the word before.
     * With no word before it on its line, it opens the new writing.
     */
    fun closesPrevious(q: Box, prev: Box?, next: Box, xh: Double): Boolean {
        val prevOnLine = prev != null && prev.maxX <= q.centerX + 0.2 * xh &&
            q.centerY in (prev.minY - 1.4 * xh)..(prev.maxY + 0.2 * xh)
        val nextOnLine = next.minX >= q.centerX - 0.2 * xh && next.minX - q.maxX <= 3.0 * xh &&
            abs(next.centerY - q.centerY) <= 2.0 * xh
        if (!nextOnLine) return prevOnLine
        if (!prevOnLine) return false
        val l = q.minX - prev!!.maxX
        val r = next.minX - q.maxX
        return l < r
    }

    /**
     * [ticks], written at [writtenXh] beside a word already in the document, moved into
     * that word's own ink ([word]: its letters as written, [baseline] and [wordXh] in the
     * same coordinates): scaled to its letters, a little before its first letter or after
     * its last, up where a quote sits. The word shows them on that side wherever it flows.
     */
    fun fitTo(ticks: List<InkStroke>, word: Box, baseline: Line, wordXh: Double, side: Side, writtenXh: Double): List<InkStroke> {
        val q = Box.of(ticks.flatMap { it.points.vecs() }) ?: return ticks
        val k = if (writtenXh > 0) (wordXh / writtenXh).coerceIn(0.2, 5.0) else 1.0
        val toX = if (side == Side.BEFORE) word.minX - 0.25 * wordXh - q.width * k else word.maxX + 0.25 * wordXh
        val atX = if (side == Side.BEFORE) word.minX else word.maxX
        // the marks' bottom a little above the x-height, where a quote sits however tall its ticks
        val toY = baseline.y(atX) - 1.1 * wordXh - q.height * k
        return ticks.map { s ->
            s.withPoints(s.points.map { p ->
                p.copy(x = (toX + (p.x - q.minX) * k).toFloat(), y = (toY + (p.y - q.minY) * k).toFloat())
            })
        }
    }

    private fun median(v: List<Double>): Double {
        if (v.isEmpty()) return 0.0
        val s = v.sorted()
        return s[s.size / 2]
    }
}
