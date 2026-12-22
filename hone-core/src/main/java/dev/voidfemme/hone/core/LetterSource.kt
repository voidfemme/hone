package dev.voidfemme.hone.core

import kotlin.math.abs

/**
 * Finding where a letter sample was cut from, so it can be trimmed: the stretch of a
 * word's ink that, cut out the way [Aligner.samples] cuts letters, gives the sample's
 * points. Samples keep only their normalized points and the word's text, not where in
 * the word they sat, so this works it out again from the word's ink.
 */
object LetterSource {

    /** Where a sample's letter lies in a word's ink: cut positions [start], [end]. [exact]: the very points kept. */
    data class Spot(val start: Int, val end: Int, val exact: Boolean, val distance: Double)

    /** The letter [Aligner.samples] would keep for ink [start]..[end] of [ink], without marks; null for too little ink. */
    fun cut(ink: WordInk, start: Int, end: Int): List<Vec>? {
        if (start < 0 || end > ink.size || end <= start) return null
        val seg = ink.segment(start, end)
        if (seg.size < 2) return null
        val minX = seg.minOf { it.x }
        return resampleKeepingCorners(seg.map { Vec(it.x - minX, it.y) }, Shape.N)
    }

    /** Mean distance between two letter paths, point for point (resampled to the same count when they differ). */
    fun gap(a: List<Vec>, b: List<Vec>): Double {
        if (a.isEmpty() || b.isEmpty()) return Double.MAX_VALUE
        val (p, q) = if (a.size == b.size) a to b else resample(a, Shape.N) to resample(b, Shape.N)
        return p.indices.sumOf { p[it].dist(q[it]) } / p.size
    }

    /** Mean distance between two letter paths with each one's centre moved onto the other's: the shape alone, wherever it sits. */
    fun shapeGap(a: List<Vec>, b: List<Vec>): Double {
        if (a.isEmpty() || b.isEmpty()) return Double.MAX_VALUE
        val p = resample(a, Shape.N); val q = resample(b, Shape.N)
        val cp = Vec(p.sumOf { it.x } / p.size, p.sumOf { it.y } / p.size)
        val cq = Vec(q.sumOf { it.x } / q.size, q.sumOf { it.y } / q.size)
        return p.indices.sumOf { (p[it] - cp).dist(q[it] - cq) } / p.size
    }

    /** How close a sample's end points must sit to the ink's (the library keeps 4 decimals, older samples were spaced a little differently). */
    private const val ENDS = 6e-4

    /** Past this, ends that line up still aren't the same letter (another pass of the same line). */
    private const val SAME_SHAPE = 0.05

    /**
     * Where [points] (a sample's) were cut from in [ink]. First the very ink: a stretch
     * whose first and last points are the sample's (in the same place, to the 4 decimals
     * the library keeps) and whose shape is the same. Failing that (the word was measured
     * again since, so it sits differently), the stretch between two likely letter cuts
     * closest in shape, wherever it sits, when within [loose] (0: the very ink only).
     */
    fun locate(points: List<Vec>, ink: WordInk, loose: Double = 0.2): Spot? {
        if (points.size < 2 || ink.size < 2) return null
        exact(points, ink)?.let { return it }
        if (loose <= 0.0) return null
        val cuts = ink.cuts
        var best: Spot? = null
        for (i in cuts.indices) for (j in i + 1..minOf(cuts.lastIndex, i + 8)) {
            val c = cut(ink, cuts[i], cuts[j]) ?: continue
            val g = shapeGap(points, c)
            if (g < loose && (best == null || g < best.distance)) best = Spot(cuts[i], cuts[j], false, g)
        }
        return best
    }

    private fun exact(points: List<Vec>, ink: WordInk): Spot? {
        val p0 = points.first()
        val pl = points.last()
        val n = ink.size
        var best: Spot? = null
        for (a in 0 until n - 1) {
            if (abs(ink.norm[a].y - p0.y) > ENDS) continue
            var minX = ink.norm[a].x
            for (b in a + 1..n) {
                // the segment's last point: b itself when the ink runs on through it
                val last = if (b < n && !ink.strokeStart[b]) b else b - 1
                minX = minOf(minX, ink.norm[last].x)
                if (last <= a) continue
                if (abs(ink.norm[last].y - pl.y) > ENDS) continue
                // where the first and last points sit across the letter, as kept
                if (abs(ink.norm[a].x - minX - p0.x) > ENDS || abs(ink.norm[last].x - minX - pl.x) > ENDS) continue
                val c = cut(ink, a, b) ?: continue
                val g = gap(points, c)
                if (g < SAME_SHAPE && (best == null || g < best.distance)) best = Spot(a, b, true, g)
            }
        }
        return best
    }

    /**
     * Of [letters] (a word's alignment), the one a sample of [char] found at [spot] is:
     * the letter of that character overlapping it most, else whichever overlaps most.
     * Null when the word has no letters.
     */
    fun letterAt(letters: List<LetterMatch>, char: String, spot: Spot): Int? {
        if (letters.isEmpty()) return null
        fun overlap(l: LetterMatch) = maxOf(0, minOf(l.end, spot.end) - maxOf(l.start, spot.start))
        fun near(l: LetterMatch) = abs((l.start + l.end) / 2.0 - (spot.start + spot.end) / 2.0)
        val same = letters.indices.filter { letters[it].char.toString() == char }
        val pool = same.ifEmpty { letters.indices.toList() }
        return pool.maxWith(compareBy<Int> { overlap(letters[it]) }.thenByDescending { near(letters[it]) })
    }

    /**
     * [letters] with letter [focus] set to [start]..[end] (found, as you checked it), and the
     * others pushed out of its way: letters before it end by [start], letters after it start
     * from [end]. One squeezed to nothing counts as missing. For cutting the letter out with
     * its own dots and crosses ([Aligner.samples]).
     */
    fun withFocus(letters: List<LetterMatch>, focus: Int, start: Int, end: Int): List<LetterMatch> =
        letters.mapIndexed { i, l ->
            when {
                i == focus -> l.copy(start = start, end = end, status = LetterStatus.GOOD)
                i < focus -> squeeze(l, minOf(l.start, start), minOf(l.end, start))
                else -> squeeze(l, maxOf(l.start, end), maxOf(l.end, end))
            }
        }

    private fun squeeze(l: LetterMatch, s: Int, e: Int): LetterMatch =
        if (e <= s) l.copy(start = s, end = s, status = LetterStatus.MISSING) else l.copy(start = s, end = e)

    /**
     * The words on either side of word [at] in [order] (a document's words in reading order),
     * at most [around] each way, not past a paragraph's edge ([paragraphOf] says which
     * paragraph a word is in). Indices into [order], in order, [at] included.
     */
    fun around(size: Int, at: Int, around: Int, paragraphOf: (Int) -> Int): IntRange {
        if (at !in 0 until size) return IntRange.EMPTY
        val p = paragraphOf(at)
        var lo = at
        while (lo > 0 && at - lo < around && paragraphOf(lo - 1) == p) lo--
        var hi = at
        while (hi < size - 1 && hi - at < around && paragraphOf(hi + 1) == p) hi++
        return lo..hi
    }
}
