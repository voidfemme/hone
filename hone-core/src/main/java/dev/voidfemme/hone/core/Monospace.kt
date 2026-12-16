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

    class LineWord(val word: WordGroup, val alignment: WordAlignment?)

    /**
     * New versions of the strokes in one line. [cleaned] holds the current version of
     * every stroke by id; [cellXh] is the cell width in x-heights; [strength] 0..1.
     */
    fun applyLine(words: List<LineWord>, cleaned: Map<Long, InkStroke>, cellXh: Double, strength: Double): Map<Long, InkStroke> {
        if (words.isEmpty() || strength <= 0) return emptyMap()
        val lineStrokes = words.flatMap { w -> w.word.main.map { cleaned[it.id] ?: it } }
        val m = Metrics.estimate(lineStrokes.map { it.points.vecs() }, Layout.sizeUnit(lineStrokes.map { Box.of(it.points.vecs())!! }))
        val cell = cellXh * m.xHeight
        fun up(p: Vec) = p.x + (p.y - m.baseline.y(p.x)) * m.slantTan

        val out = HashMap<Long, InkStroke>()
        val origin = words.minOf { w -> w.word.main.minOf { s -> (cleaned[s.id] ?: s).points.minOf { up(it.vec()) } } }
        var k = 0
        for (lw in words) {
            val main = lw.word.main.map { cleaned[it.id] ?: it }
            val minor = lw.word.minor.map { cleaned[it.id] ?: it }
            val pts = main.flatMap { it.points.vecs() }
            val ups = pts.map { up(it) }
            val a = lw.alignment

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
                    if (l.status == LetterStatus.MISSING || l.end <= l.start) { k++; continue }
                    val e = minOf(l.end, pts.size)
                    val seg = ups.subList(l.start, e)
                    if (seg.isEmpty()) { k++; continue }
                    val lo = seg.min(); val hi = seg.max()
                    val c = (lo + hi) / 2
                    val target = origin + (k + 0.5) * cell
                    val shift = (target - c) * strength
                    val n = e - l.start
                    anchorIdx.add(l.start + 0.25 * n); anchorShift.add(shift)
                    anchorIdx.add(l.start + 0.75 * n); anchorShift.add(shift)
                    val w = hi - lo
                    if (w > 0.95 * cell) squeezes.add(Triple(l.start until e, c, lerp(1.0, 0.95 * cell / w, strength)))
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

            var idx = 0
            for (s in main) {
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
            for (d in minor) {
                val cx = d.points.map { up(it.vec()) }.average()
                val nearest = ups.indices.minByOrNull { abs(ups[it] - cx) } ?: 0
                val sh = shiftAt(nearest.toDouble())
                out[d.id] = d.withPoints(d.points.map { it.copy(x = (it.x + sh).toFloat()) })
            }
        }
        return out
    }
}
