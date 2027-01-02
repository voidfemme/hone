package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/**
 * Monospace mode: slides each letter into a fixed-width cell, squeezing wide
 * letters (m, w, ш, ж) to fit. Letters keep their own shape; the shift fades
 * across the connectors between them, so joins stay unbroken.
 *
 * Runs on cleaned strokes. Cleanup never adds or removes points, so the letter
 * positions from an alignment of the raw word still index the cleaned one.
 */
object Monospace {

    /** [ink] is the strokes [alignment]'s points count through, in their order, where that isn't the word's main ink as it is. */
    class LineWord(val word: WordGroup, val alignment: WordAlignment?, ink: List<InkStroke>? = null) {
        val ink: List<InkStroke> = ink?.takeIf { it.isNotEmpty() } ?: word.main
        val marks: List<InkStroke> = if (ink.isNullOrEmpty()) word.minor else word.strokes.filter { s -> this.ink.none { it.id == s.id } }
    }

    /** Whether the letters were found well enough to move them about. Otherwise the word keeps its shape. */
    internal fun sure(a: WordAlignment) = a.letters.isNotEmpty() && a.normalizedCost <= 4.5 && a.missingCount * 4 <= a.letters.size

    /**
     * New versions of the strokes in one line. [cleaned] holds the current version of
     * every stroke by id; [cellXh] is the cell width in x-heights; [strength] 0..1.
     *
     * [metrics] is how the words were measured before, and [letter] how tall a letter of the
     * page is (px): with it every word's cells are equally wide. A word measured by itself
     * can take its tall letters for its usual ones, and "all" came out three times too wide.
     */
    fun applyLine(words: List<LineWord>, cleaned: Map<Long, InkStroke>, cellXh: Double, strength: Double, metrics: LineMetrics? = null, letter: Double? = null): Map<Long, InkStroke> {
        if (words.isEmpty() || strength <= 0) return emptyMap()
        val lineStrokes = words.flatMap { w -> w.word.main.map { cleaned[it.id] ?: it } }.filter { it.points.isNotEmpty() }
        if (lineStrokes.isEmpty()) return emptyMap()
        val own = Metrics.estimate(lineStrokes.map { it.points.vecs() }, metrics?.let { it.xHeight * 2 } ?: Layout.sizeUnit(lineStrokes.map { Box.of(it.points.vecs())!! }), fallback = metrics)
        val m = if (metrics == null || own.confident && Cleanup.agrees(own, metrics)) own else metrics
        val cell = cellXh * (letter ?: m.xHeight)
        fun up(p: Vec) = p.x + (p.y - m.baseline.y(p.x)) * m.slantTan

        val out = HashMap<Long, InkStroke>()
        val origin = lineStrokes.minOf { s -> s.points.minOf { up(it.vec()) } }
        var k = 0
        for (lw in words) {
            val main = lw.ink.map { cleaned[it.id] ?: it }
            val minor = lw.marks.map { cleaned[it.id] ?: it }
            val pts = main.flatMap { it.points.vecs() }
            val ups = pts.map { up(it) }
            // bars across letters already written: no letter's own ink, they go along with what is under them
            val bars = HashSet<Long>()
            val inBar = BooleanArray(pts.size)
            var at = 0
            for ((i, s) in main.withIndex()) {
                val n = s.points.size
                if (i > 0 && isBar(s, ups, at, m)) { bars.add(s.id); for (q in at until at + n) inBar[q] = true }
                at += n
            }
            val a = lw.alignment?.takeIf { sure(it) && inOrder(it, ups, inBar, 0.15 * m.xHeight) }

            // anchors: (point index, shift) and per-letter squeeze
            val anchorIdx = ArrayList<Double>()
            val anchorShift = ArrayList<Double>()
            val squeezes = ArrayList<Triple<IntRange, Double, Double>>()   // range, center, factor

            if (a == null || pts.isEmpty()) {
                // unaligned: move the whole word to the next cell boundary
                val left = ups.minOrNull() ?: continue
                val width = (ups.maxOrNull() ?: left) - left
                anchorIdx.add(0.0); anchorShift.add((origin + k * cell - left) * strength)
                k += max(1, ceil(width / cell).toInt())
            } else {
                for (l in a.letters) {
                    if (l.status == LetterStatus.MISSING || l.end <= l.start) continue   // no ink of its own: a cell for it would only tear its neighbours apart
                    val e = minOf(l.end, pts.size)
                    val own = (l.start until e).filter { !inBar[it] }
                    if (own.isEmpty()) continue
                    val seg = own.map { ups[it] }
                    val lo = seg.min(); val hi = seg.max()
                    val c = (lo + hi) / 2
                    val target = origin + (k + 0.5) * cell
                    val shift = (target - c) * strength
                    val n = own.size
                    anchorIdx.add(own.first() + 0.25 * n); anchorShift.add(shift)
                    anchorIdx.add(own.first() + 0.75 * n); anchorShift.add(shift)
                    val w = hi - lo
                    if (w > 0.95 * cell) squeezes.add(Triple(own.first()..own.last(), c, lerp(1.0, 0.95 * cell / w, strength)))
                    k++
                }
            }
            k++  // the space between words

            fun shiftAt(i: Double): Double {
                if (anchorIdx.isEmpty()) return 0.0
                if (i <= anchorIdx.first()) return anchorShift.first()
                if (i >= anchorIdx.last()) return anchorShift.last()
                val j = anchorIdx.indexOfFirst { it >= i }
                val t = (i - anchorIdx[j - 1]) / max(1e-9, anchorIdx[j] - anchorIdx[j - 1])
                return lerp(anchorShift[j - 1], anchorShift[j], t)
            }

            val body = ups.indices.filter { !inBar[it] }
            fun shiftUnder(x: Double) = shiftAt((body.minByOrNull { abs(ups[it] - x) } ?: 0).toDouble())
            fun follow(s: InkStroke): InkStroke {
                val xs = s.points.map { up(it.vec()) }
                val lo = xs.minOrNull() ?: return s; val hi = xs.max()
                // a dot goes as one; a long bar with the letters at both its ends
                val wide = hi - lo > 0.6 * m.xHeight
                val from = shiftUnder(if (wide) lo else (lo + hi) / 2); val to = if (wide) shiftUnder(hi) else from
                return s.withPoints(s.points.mapIndexed { i, p -> p.copy(x = (p.x + lerp(from, to, if (wide) (xs[i] - lo) / (hi - lo) else 0.0)).toFloat()) })
            }

            var idx = 0
            for (s in main) {
                if (s.id in bars) { idx += s.points.size; out[s.id] = follow(s); continue }
                val np = s.points.map { p ->
                    val i = idx++
                    var x = p.x + shiftAt(i.toDouble())
                    for ((r, c, f) in squeezes) if (i in r) {
                        // full squeeze in the middle of the letter, none at its edges
                        val t = (i - r.first).toDouble() / max(1, r.last - r.first)
                        val w = (1 - abs(2 * t - 1)).coerceIn(0.0, 1.0).let { minOf(1.0, it * 2) }
                        x += (ups[i] - c) * (f - 1) * w
                    }
                    p.copy(x = x.toFloat())
                }
                out[s.id] = s.withPoints(np)
            }
            // dots and crosses follow the letter under them
            for (d in minor) out[d.id] = follow(d)
        }
        return out
    }

    /** Whether the letters' ink goes from left to right. Where it doesn't, a crossbar or a late stroke was taken for a letter. */
    private fun inOrder(a: WordAlignment, ups: List<Double>, inBar: BooleanArray, slack: Double): Boolean {
        var last = Double.NEGATIVE_INFINITY
        for (l in a.letters) {
            val own = (l.start until minOf(l.end, ups.size)).filter { !inBar[it] }
            if (own.isEmpty()) continue
            val c = (own.minOf { ups[it] } + own.maxOf { ups[it] }) / 2
            if (c < last + slack) return false
            last = c
        }
        return true
    }

    /** Whether [s], whose points come after the [before] first of [ups], is a bar drawn across letters already there (a t's, or one over several). */
    private fun isBar(s: InkStroke, ups: List<Double>, before: Int, m: LineMetrics): Boolean {
        val n = s.points.size
        if (before == 0 || n < 2) return false
        val lo = (before until before + n).minOf { ups[it] }; val hi = (before until before + n).maxOf { ups[it] }
        val heights = s.points.map { m.baseline.y(it.x.toDouble()) - it.y }
        if (hi - lo < 2.5 * (heights.max() - heights.min()) || heights.average() < 0.5 * m.xHeight) return false
        // what it lies over was written before it: at least its middle
        val mid = (lo + hi) / 2
        return (0 until before).minOf { ups[it] } < mid && (0 until before).maxOf { ups[it] } > mid - 0.2 * m.xHeight
    }
}
