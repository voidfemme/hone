package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * One word's main ink (dots and crosses left out), joined end to end in the
 * order you wrote it, plus an upright, baseline-relative copy in x-height units
 * that alignment works on.
 */
class WordInk(
    /** Page coordinates. */
    val points: List<Vec>,
    /** True where a new pen-down starts. */
    val strokeStart: BooleanArray,
    /** Upright, x from 0, y 0 on the baseline and -1 at the x-height (y grows down). */
    val norm: List<Vec>,
    val metrics: LineMetrics,
    /** Upright x (px) that norm's x = 0 corresponds to; lets [toPage] undo the normalization. */
    val originX: Double = 0.0,
    /** The strokes that make up [points], in order (empty when built from bare paths). */
    val strokes: List<InkStroke> = emptyList(),
    /** The word's small strokes that are dots and crosses of letters, not ink of their own (null: all of them). */
    val marks: List<InkStroke>? = null,
) {
    val size get() = points.size

    /** From the page into normalized word space (the inverse of [toPage]). */
    fun normalize(p: Vec): Vec {
        val v = p.y - metrics.baseline.y(p.x)
        return Vec((p.x + v * metrics.slantTan - originX) / metrics.xHeight, v / metrics.xHeight)
    }

    /** From normalized word space back to the page. */
    fun toPage(q: Vec): Vec {
        val v = q.y * metrics.xHeight
        val x = originX + q.x * metrics.xHeight - v * metrics.slantTan
        return Vec(x, metrics.baseline.y(x) + v)
    }

    /** Points between cut positions [a] and [b]: [a, b), plus b itself when the ink continues through it. */
    fun segment(a: Int, b: Int, src: List<Vec> = norm): List<Vec> {
        val end = if (b < size && !strokeStart[b]) b + 1 else b
        return src.subList(a, min(end, size))
    }

    /** Where new pen strokes start inside [segment] ([a], [b]), as indices into it. */
    fun breaks(a: Int, b: Int): IntArray {
        val end = min(if (b < size && !strokeStart[b]) b + 1 else b, size)
        return (a + 1 until end).filter { strokeStart[it] }.map { it - a }.toIntArray()
    }

    /** Where letters could start or end: valleys, pen lifts, high connectors. Includes 0 and [size]. */
    val cuts: List<Int> by lazy { candidateCuts() }

    private fun candidateCuts(): List<Int> {
        val n = size
        if (n == 0) return listOf(0)
        val s = cumulative(norm)
        val strong = sortedSetOf(0, n)
        for (i in 1 until n) if (strokeStart[i]) strong.add(i)
        val weak = sortedSetOf<Int>()

        // valleys near the baseline: where most cursive letters hand off
        var i = 1
        while (i < n - 1) {
            val y = norm[i].y
            if (y > -0.45 && y < 0.3 && y >= norm[i - 1].y && y >= norm[i + 1].y && !strokeStart[i] && !strokeStart[i + 1]) {
                strong.add(i)
            }
            i++
        }
        // high joins (after o, b, v, w, о, в, б, ю): the pen turns over below the x-height.
        // Hump tops sit at the x-height itself, so the band stops short of it.
        for (k in 1 until n - 1) {
            val y = norm[k].y
            if (y < -0.3 && y > -0.88 && y <= norm[k - 1].y && y <= norm[k + 1].y) weak.add(k)
        }
        // only where nothing else offers a cut for a long stretch, a fallback grid
        val anchors = (strong + weak).sorted()
        for (q in 0 until anchors.lastIndex) {
            val a = anchors[q]; val b = anchors[q + 1]
            val gap = s[min(b, n - 1)] - s[a]
            if (gap > 1.6) {
                val steps = min((gap / 0.6).toInt(), 200)   // ink measured as if it were a speck has no end of them
                for (t in 1..steps) {
                    val target = s[a] + gap * t / (steps + 1)
                    weak.add((a until min(b, n)).minBy { kotlin.math.abs(s[it] - target) })
                }
            }
        }
        // thin out: keep strong cuts, then weak ones not crowding anything kept
        val kept = strong.toMutableList()
        for (w in weak) if (kept.none { kotlin.math.abs(s[min(it, n - 1)] - s[w]) < 0.12 }) kept.add(w)
        kept.sort()
        // and strong ones crowding each other: keep the first
        val out = ArrayList<Int>()
        for (c in kept) {
            if (out.isEmpty() || c == n || strokeStart.getOrElse(c) { false } || s[min(c, n - 1)] - s[min(out.last(), n - 1)] >= 0.08) out.add(c)
        }
        return out
    }

    companion object {
        fun from(word: WordGroup, metrics: LineMetrics): WordInk {
            // small strokes that are part of a glyph's body (a 4's L) are ink, not marks
            val (main, minor) = GlyphParts.split(word.main, word.minor, metrics)
            return fromPaths(main.map { it.points.vecs() }, metrics).let { WordInk(it.points, it.strokeStart, it.norm, it.metrics, it.originX, main, minor) }
        }

        /**
         * For text with punctuation or symbols: the main ink plus the word's small strokes
         * that are marks of their own (a period, a comma, the dots of a colon, a dash), each
         * slotted in where it sits from left to right. Small strokes with ink right below
         * them are dots and crosses of letters (i, j, t, ё) and stay [marks].
         */
        fun withSymbols(group: WordGroup, metrics: LineMetrics): WordInk {
            val word = GlyphParts.split(group.main, group.minor, metrics).let { (main, minor) -> if (main === group.main) group else WordGroup(main, minor) }
            val xh = metrics.xHeight
            fun dx(p: Vec) = p.x + (p.y - metrics.baseline.y(p.x)) * metrics.slantTan
            fun h(p: Vec) = (metrics.baseline.y(p.x) - p.y) / xh
            val mainPts = word.main.flatMap { it.points.vecs() }.map { dx(it) to h(it) }
            // the word's last stretch is its exit tail: nothing sits on that, so marks there
            // (an apostrophe, a period) follow the word rather than belonging to a letter
            val bodyEnd = (mainPts.maxOfOrNull { it.first } ?: 0.0) - 0.25 * xh
            val own = ArrayList<InkStroke>()
            val marks = ArrayList<InkStroke>()
            for (m in word.minor) {
                val pts = m.points.vecs()
                if (pts.isEmpty()) continue
                val cx = pts.sumOf { dx(it) } / pts.size
                val ch = pts.sumOf { h(it) } / pts.size
                val inkBelow = cx < bodyEnd && mainPts.any { (x, y) -> kotlin.math.abs(x - cx) <= 0.2 * xh && y <= ch - 0.3 }
                if (inkBelow) marks.add(m) else own.add(m)
            }
            // main strokes keep the order you wrote them, except one added afterwards wholly to
            // the left of what came before (an opening bracket or quote put in after the word):
            // it goes first, where it's read
            val ordered = ArrayList<InkStroke>()
            for (s in word.main) {
                val hi = s.points.maxOf { dx(it.vec()) }
                val at = ordered.indexOfFirst { o -> o.points.minOf { dx(it.vec()) } > hi }
                if (at < 0) ordered.add(s) else ordered.add(at, s)
            }
            if (own.isEmpty()) {
                if (ordered == word.main) return from(word, metrics)
                val base = fromPaths(ordered.map { it.points.vecs() }, metrics)
                return WordInk(base.points, base.strokeStart, base.norm, base.metrics, base.originX, ordered, word.minor)
            }
            // each mark goes before the first main stroke that starts to its right
            for (m in own.sortedBy { s -> s.points.minOf { dx(it.vec()) } }) {
                val cx = m.points.sumOf { dx(it.vec()) } / m.points.size
                val at = ordered.indexOfFirst { s -> s !in own && s.points.minOf { dx(it.vec()) } > cx }
                // after any marks already placed in front of that stroke
                if (at < 0) ordered.add(m) else ordered.add(at, m)
            }
            val base = fromPaths(ordered.map { it.points.vecs() }, metrics)
            return WordInk(base.points, base.strokeStart, base.norm, base.metrics, base.originX, ordered, marks)
        }

        /** The ink to align [text] against: with symbols' own strokes only if the text has symbols. */
        fun forText(word: WordGroup, metrics: LineMetrics, text: String): WordInk =
            if (text.any { Letters.isSymbol(it) }) withSymbols(word, metrics) else from(word, metrics)

        fun fromStrokes(main: List<InkStroke>, metrics: LineMetrics) =
            fromPaths(main.map { it.points.vecs() }, metrics).let { WordInk(it.points, it.strokeStart, it.norm, it.metrics, it.originX, main) }

        fun fromPaths(paths: List<List<Vec>>, metrics: LineMetrics): WordInk {
            val pts = ArrayList<Vec>()
            val starts = ArrayList<Boolean>()
            for (p in paths) {
                p.forEachIndexed { i, v -> pts.add(v); starts.add(i == 0) }
            }
            val xh = metrics.xHeight
            val up = pts.map { p ->
                val v = p.y - metrics.baseline.y(p.x)
                Vec(p.x + v * metrics.slantTan, v)
            }
            val minX = up.minOfOrNull { it.x } ?: 0.0
            val norm = up.map { Vec((it.x - minX) / xh, it.y / xh) }
            return WordInk(pts, starts.toBooleanArray(), norm, metrics, minX)
        }
    }
}

enum class LetterStatus {
    /** Matches the expected letter well. */
    GOOD,
    /** Placed, but doesn't look much like the letter (or there's no sample to compare with yet). */
    WEAK,
    /** Expected by the text but not found in the ink. */
    MISSING,
}

/** Where one expected letter landed. [start]/[end] are cut positions into [WordInk]; equal for MISSING. */
data class LetterMatch(
    val char: Char,
    val textIndex: Int,
    val start: Int,
    val end: Int,
    val cost: Double,
    /** DTW distance to your closest variant; null when the library has none. */
    val shapeDistance: Double?,
    val status: LetterStatus,
)

data class WordAlignment(
    val text: String,
    val letters: List<LetterMatch>,
    /** Ink that matched no letter (cut position ranges). */
    val extras: List<IntRange>,
    val cost: Double,
) {
    val letterCount get() = max(1, letters.size)
    val normalizedCost get() = cost / letterCount
    val goodFraction get() = letters.count { it.status == LetterStatus.GOOD }.toDouble() / letterCount
    val missingCount get() = letters.count { it.status == LetterStatus.MISSING }
}

data class AlignParams(
    val missPenalty: Double = 3.0,
    val extraPenaltyPerXh: Double = 1.6,
    val extraBase: Double = 0.4,
    /** Longest path one letter may cover, in x-heights (an m with loops is about 6). */
    val maxLetterPath: Double = 9.0,
    /** Weight of the template match against the rough priors. */
    val templateWeight: Double = 8.0,
    /**
     * A letter is GOOD when its distance to your closest variant is under
     * max([goodShapeMin], [goodShapeSpread] × how much that variant's samples vary).
     */
    val goodShapeMin: Double = 0.08,
    val goodShapeSpread: Double = 3.0,
    /** Shape distance assumed for letters the library has never seen. */
    val unknownShape: Double = 0.15,
    /** How much a width far from your own version of the letter costs (log-ratio squared). */
    val widthWeight: Double = 2.5,
)

/**
 * Letter scores for one word's ink, kept so they're worked out once: the same letter
 * over the same stretch of ink scores the same in every candidate reading ("gully",
 * "golly", "gaily" all ask about the g, the l's and the y), and each stretch of ink is
 * measured and resampled only once for all letters. Only valid for one ink, library
 * (at one version) and set of params; [Aligner.align] checks and makes a fresh one if not.
 */
class AlignCache(val ink: WordInk, val library: LetterLibrary?, val params: AlignParams) {
    private val libraryVersion = library?.version
    private val pieces = HashMap<Long, Aligner.Piece>()
    private val scores = HashMap<Long, Aligner.LetterScore>()
    /** What a score not worked out to the end is sure to be more than. */
    private val atLeast = HashMap<Long, Double>()

    fun fits(ink: WordInk, library: LetterLibrary?, params: AlignParams) =
        ink === this.ink && library === this.library && library?.version == libraryVersion && params == this.params

    /** The stretch of ink from cut position [a] to [b], measured. */
    fun piece(a: Int, b: Int): Aligner.Piece = pieces.getOrPut(pair(a, b)) { Aligner.Piece(ink.segment(a, b), ink.breaks(a, b)) }

    fun score(c: Char, a: Int, b: Int): Aligner.LetterScore =
        scores.getOrPut((c.code.toLong() shl 42) or pair(a, b)) { Aligner.letterCost(c, piece(a, b), library, params) }

    fun knows(c: Char, a: Int, b: Int): Boolean = scores.containsKey((c.code.toLong() shl 42) or pair(a, b))

    /**
     * [score], or null when it is more than [bound]: then the shapes are only compared until that
     * is sure. Of what an alignment asks, nearly all is for stretches that can't be the letter.
     */
    fun scoreWithin(c: Char, a: Int, b: Int, bound: Double): Aligner.LetterScore? {
        val key = (c.code.toLong() shl 42) or pair(a, b)
        scores[key]?.let { return if (it.cost > bound) null else it }
        atLeast[key]?.let { if (it >= bound) return null }
        val s = Aligner.letterCost(c, piece(a, b), library, params, bound)
        if (s == null) { atLeast[key] = bound; return null }
        scores[key] = s
        return if (s.cost > bound) null else s
    }

    /**
     * A cost [score] is sure not to go below, without comparing shapes: the rough
     * priors part. The shape and width terms only ever add to it.
     */
    fun floor(c: Char, a: Int, b: Int): Double {
        scores[(c.code.toLong() shl 42) or pair(a, b)]?.let { return it.cost }
        atLeast[(c.code.toLong() shl 42) or pair(a, b)]?.let { return it }
        val p = piece(a, b)
        if (p.size < 2 || library == null || library.shapes(c.toString()).isEmpty()) return score(c, a, b).cost
        return 0.35 * Aligner.priorCost(c, p)
    }

    private fun pair(a: Int, b: Int) = (a.toLong() shl 21) or b.toLong()
}

/**
 * Forced alignment: given the text a word is supposed to say, find where each
 * letter is in the ink. The text is a strong hint, not the truth: letters can be
 * declared missing, and ink can be left over as matching nothing, each at a price.
 */
object Aligner {

    /** Symbols written apart from the letters, never joined to them. */
    fun symbolNeedsOwnStrokes(c: Char): Boolean = Letters.isSymbol(c) && c !in "-–—_~"

    private fun startsStroke(ink: WordInk, i: Int) = i <= 0 || i >= ink.size || ink.strokeStart[i]
    private fun endsStroke(ink: WordInk, i: Int) = i >= ink.size || ink.strokeStart[i]

    /**
     * Longest path [c] may cover. Digits can stand far taller than an x-height (a 4
     * can be three or four of them), and a 4 written as an L plus a line, or in one stroke
     * that goes up and back down, covers its height twice: under the plain limit only its
     * line fit, and the L was left over.
     */
    fun pathLimit(c: Char, params: AlignParams): Double =
        if (c.isDigit()) params.maxLetterPath * TALL_PATH else params.maxLetterPath

    /**
     * Digits are written apart, one or two strokes each: a digit that starts or ends partway
     * through a stroke costs a little, so a 4's L or the foot of its line isn't handed to
     * the next letter or left over.
     */
    fun liftCost(c: Char, ink: WordInk, a: Int, b: Int): Double {
        if (!c.isDigit()) return 0.0
        var cost = 0.0
        if (!startsStroke(ink, a)) cost += DIGIT_MID_STROKE
        if (!endsStroke(ink, b)) cost += DIGIT_MID_STROKE
        return cost
    }

    /** How often [align] guesses at the best alignment before going through them all. */
    private const val GUESSES = 12

    /** What [liftCost] charges for each end of a digit that's partway through a stroke. */
    const val DIGIT_MID_STROKE = 1.0

    /** How much further a digit's path may run than a letter's. */
    const val TALL_PATH = 1.6

    /** Settings for prompted words: the text is certainly what was written. */
    val PROMPT = AlignParams(missPenalty = 12.0)

    fun align(
        ink: WordInk, text: String, library: LetterLibrary? = null, params: AlignParams = AlignParams(),
        /** Share one across several texts for the same ink (see [AlignCache]). */
        cache: AlignCache? = null,
        /** False: everything is compared to the end, for the tests to hold the short way against. */
        short: Boolean = true,
    ): WordAlignment {
        val scores = cache?.takeIf { it.fits(ink, library, params) } ?: AlignCache(ink, library, params)
        val chars = text.withIndex().filter { !it.value.isWhitespace() }
        val cuts = ink.cuts
        val L = chars.size
        val M = cuts.size
        val inf = Double.POSITIVE_INFINITY
        val dp = Array(L + 1) { DoubleArray(M) { inf } }
        // back: kind 0 match, 1 miss, 2 extra; plus the previous cut index
        val backKind = Array(L + 1) { IntArray(M) { -1 } }
        val backCut = Array(L + 1) { IntArray(M) { -1 } }
        dp[0][0] = 0.0
        val s = cumulative(ink.norm)

        fun lenOf(a: Int, b: Int) = s[min(b, ink.size - 1)] - s[min(a, ink.size - 1)]

        fun missing(j: Int) = if (Letters.isSymbol(chars[j].value)) 0.5 * params.missPenalty else params.missPenalty
        fun left(m: Int) = params.extraBase + params.extraPenaltyPerXh * lenOf(cuts[m], cuts[m + 1])
        /** What the letters from j on and the ink from cut m on cost at the very least, and the step that is from: 0 missing, 1 left over, else the cut the letter ends at. */
        val rest = Array(L + 1) { DoubleArray(M) }
        val step = Array(L + 1) { IntArray(M) }
        /** What a whole alignment costs that has been worked out. */
        var known = inf
        // From what each letter costs at the least, the cheapest alignment there could be; then what that
        // one really costs. What is found out on the way makes the next one a better guess. Nothing past
        // the best of them need be looked at, and that is nearly everything.
        if (short) for (guess in 0 until GUESSES) {
            for (m in M - 1 downTo 0) for (j in L downTo 0) {
                if (j == L && m == M - 1) continue
                var best = inf; var by = 0
                if (j < L) { best = rest[j + 1][m] + missing(j); by = 0 }
                if (m + 1 < M) { val c = rest[j][m + 1] + left(m); if (c < best) { best = c; by = 1 } }
                if (j < L) {
                    val ch = chars[j].value; val limit = pathLimit(ch, params); val own = symbolNeedsOwnStrokes(ch)
                    for (m2 in m + 1 until M) {
                        if (lenOf(cuts[m], cuts[m2]) > limit) break
                        if (rest[j + 1][m2] >= best) continue
                        if (own && !(startsStroke(ink, cuts[m]) && endsStroke(ink, cuts[m2]))) continue
                        val c = rest[j + 1][m2] + scores.floor(ch, cuts[m], cuts[m2]) + liftCost(ch, ink, cuts[m], cuts[m2])
                        if (c < best) { best = c; by = m2 + 1 }
                    }
                }
                rest[j][m] = best; step[j][m] = by
            }
            if (!(rest[0][0] < inf)) break   // ink with a point that is nowhere (not a number): nothing to guess from
            var j = 0; var m = 0; var cost = 0.0; var new = false
            while (j < L || m < M - 1) when (val by = step[j][m]) {
                0 -> { cost += missing(j); j++ }
                1 -> { cost += left(m); m++ }
                else -> {
                    val ch = chars[j].value
                    if (!scores.knows(ch, cuts[m], cuts[by - 1])) new = true
                    cost += scores.score(ch, cuts[m], cuts[by - 1]).cost + liftCost(ch, ink, cuts[m], cuts[by - 1]); j++; m = by - 1
                }
            }
            known = min(known, cost)
            if (!new) break
        }

        for (m in 0 until M) for (j in 0..L) {
            val here = dp[j][m]
            if (here == inf) continue
            // a letter the ink doesn't have
            if (j < L) {
                // a symbol is small and easily lost (or taken for a letter's dot): missing one costs less
                val miss = if (Letters.isSymbol(chars[j].value)) 0.5 * params.missPenalty else params.missPenalty
                if (here + miss < dp[j + 1][m]) { dp[j + 1][m] = here + miss; backKind[j + 1][m] = 1; backCut[j + 1][m] = m }
            }
            // ink that is no letter
            if (m + 1 < M) {
                val c = here + params.extraBase + params.extraPenaltyPerXh * lenOf(cuts[m], cuts[m + 1])
                if (c < dp[j][m + 1]) { dp[j][m + 1] = c; backKind[j][m + 1] = 2; backCut[j][m + 1] = m }
            }
            // the next letter
            if (j < L) for (m2 in m + 1 until M) {
                if (lenOf(cuts[m], cuts[m2]) > pathLimit(chars[j].value, params)) break
                // punctuation and symbols are strokes of their own: one squeezed into the last
                // points of a letter's tail (". " on the end of an "e") was the practice lines'
                // boundary glitch, and pushed every letter after it along
                if (symbolNeedsOwnStrokes(chars[j].value) && !(startsStroke(ink, cuts[m]) && endsStroke(ink, cuts[m2]))) continue
                // skip the shape comparison when even its cheapest outcome can't win here
                val floor = scores.floor(chars[j].value, cuts[m], cuts[m2])
                if (here + floor >= dp[j + 1][m2]) continue
                val lift = liftCost(chars[j].value, ink, cuts[m], cuts[m2])
                // nor when with the least that the rest can cost it is more than an alignment already known
                val most = if (!short) inf else (min(dp[j + 1][m2], known - rest[j + 1][m2]) - here - lift).let { it + 1e-9 * (1 + kotlin.math.abs(it) + here) }
                if (floor > most) continue
                val c = (scores.scoreWithin(chars[j].value, cuts[m], cuts[m2], most) ?: continue).cost + lift
                val t = here + c
                if (t < dp[j + 1][m2]) { dp[j + 1][m2] = t; backKind[j + 1][m2] = 0; backCut[j + 1][m2] = m }
            }
        }

        // walk back
        val letters = ArrayList<LetterMatch>()
        val extras = ArrayList<IntRange>()
        var j = L
        var m = M - 1
        while (j > 0 || m > 0) {
            val kind = backKind[j][m]
            val pm = backCut[j][m]
            if (kind < 0) break
            when (kind) {
                0 -> {
                    val sc = scores.score(chars[j - 1].value, cuts[pm], cuts[m])
                    // without samples to compare, nothing is GOOD: priors are too rough to learn from
                    val status = if (sc.distance != null && sc.distance < sc.limit) LetterStatus.GOOD else LetterStatus.WEAK
                    letters.add(LetterMatch(chars[j - 1].value, chars[j - 1].index, cuts[pm], cuts[m], sc.cost, sc.distance, status))
                    j--; m = pm
                }
                1 -> {
                    val miss = if (Letters.isSymbol(chars[j - 1].value)) 0.5 * params.missPenalty else params.missPenalty
                    letters.add(LetterMatch(chars[j - 1].value, chars[j - 1].index, cuts[m], cuts[m], miss, null, LetterStatus.MISSING))
                    j--
                }
                else -> { extras.add(cuts[pm] until cuts[m]); m = pm }
            }
        }
        return WordAlignment(text, letters.asReversed().toList(), extras.asReversed().toList(), dp[L][M - 1])
    }

    /**
     * Like [align], but also tries the other x-heights the word's ink suggests.
     * One short word can fool the measurement (in "lil" or "the", most letter tops
     * are ascenders), and when the text is known, the x-height that explains the
     * ink best can decide. Meant for single words such as prompts, so by default it uses
     * [PROMPT]: you wrote every letter on purpose, so calling one missing costs a lot.
     */
    fun alignBest(word: WordGroup, metrics: LineMetrics, text: String, library: LetterLibrary? = null, params: AlignParams = PROMPT): Pair<WordInk, WordAlignment> {
        val xh = metrics.xHeight
        val heights = word.main.flatMap { s ->
            Metrics.extrema(resampleSpacing(s.points.vecs(), xh * 0.04), xh * 0.25)
                .filter { !it.isBottom }
                .map { metrics.baseline.y(it.p.x) - it.p.y }
        }.filter { it > 0.4 * xh && it < 2.6 * xh }
        val candidates = ArrayList<Double>()
        for (h in (heights + xh).sorted()) if (candidates.none { kotlin.math.abs(it - h) < 0.12 * it }) candidates.add(h)
        return candidates.map { c ->
            val ink = WordInk.forText(word, metrics.copy(xHeight = c), text)
            ink to align(ink, text, library, params)
        }.minBy { it.second.normalizedCost }
    }

    /**
     * A written line against its known text, word by word: each written word ([words],
     * in reading order) is aligned with its word of [text] (faster and surer than one
     * long alignment), and the results are joined into one alignment over the whole line,
     * with letter positions into one ink and text positions into [text]. Null when the
     * line wasn't written as that many words (then align it whole).
     */
    fun alignLine(words: List<WordGroup>, metrics: LineMetrics, text: String, library: LetterLibrary? = null, params: AlignParams = PROMPT): Pair<WordInk, WordAlignment>? {
        val tokens = Regex("\\S+").findAll(text).toList()
        if (words.isEmpty() || tokens.size != words.size) return null
        val parts = words.zip(tokens).map { (g, t) -> alignBest(g, metrics, t.value, library, params) }
        return joinParts(parts, text, metrics)
    }

    /**
     * Words of a line, each aligned on its own ([parts], in the order of [text]'s words),
     * as one ink and one alignment of the whole line.
     */
    fun joinParts(parts: List<Pair<WordInk, WordAlignment>>, text: String, metrics: LineMetrics): Pair<WordInk, WordAlignment> {
        val starts = Regex("\\S+").findAll(text).map { it.range.first }.toList()
        val strokes = parts.flatMap { it.first.strokes }
        val base = WordInk.fromPaths(strokes.map { it.points.vecs() }, metrics)
        val ink = WordInk(base.points, base.strokeStart, base.norm, metrics, base.originX, strokes, parts.flatMap { it.first.marks ?: emptyList() })
        val letters = ArrayList<LetterMatch>()
        val extras = ArrayList<IntRange>()
        var off = 0
        var cost = 0.0
        parts.forEachIndexed { k, (wi, a) ->
            val at = starts.getOrElse(k) { 0 }
            for (l in a.letters) letters.add(l.copy(textIndex = l.textIndex + at, start = l.start + off, end = l.end + off))
            for (e in a.extras) extras.add((e.first + off)..(e.last + off))
            cost += a.cost
            off += wi.size
        }
        return ink to WordAlignment(text, letters, extras, cost)
    }

    /** How well a stretch of ink fits a letter. [distance] is null without templates; under [limit] counts as GOOD. */
    data class LetterScore(val cost: Double, val distance: Double?, val limit: Double)

    /** A stretch of ink, measured once: its extent, and its resampled shape for comparing (made on first use). */
    class Piece(val points: List<Vec>, val breaks: IntArray = IntArray(0)) {
        val size get() = points.size
        val minX = if (points.isEmpty()) 0.0 else points.minOf { it.x }
        val width = if (points.isEmpty()) 0.0 else points.maxOf { it.x } - minX
        val above = if (points.isEmpty()) 0.0 else -points.minOf { it.y }
        val below = if (points.isEmpty()) 0.0 else points.maxOf { it.y }
        /** Height of the lowest point above the baseline (negative below it). */
        val bottom get() = -below
        val features: Array<DoubleArray> by lazy {
            val pts = points.map { Vec(it.x - minX, it.y) }
            Dtw.prepare(resample(if (pts.size == 1) listOf(pts[0], pts[0] + Vec(0.01, 0.0)) else pts, Shape.N))
        }
        /** For digits: the shape scaled to a set height, as written and (several strokes) left to right. */
        val heightFeatures: List<Array<DoubleArray>> by lazy {
            if (points.size < 2) return@lazy emptyList()
            listOfNotNull(points, Shape.leftToRight(points, breaks)).map { Dtw.prepare(resample(Shape.toHeight(it), Shape.N)) }
        }
        val heightWidth: Double get() = Shape.width(Shape.toHeight(points))
    }

    /** Cost of calling [seg] the letter [c], and the shape distance if templates exist. */
    fun letterCost(c: Char, seg: List<Vec>, library: LetterLibrary?, params: AlignParams = AlignParams()): LetterScore =
        letterCost(c, Piece(seg), library, params)

    /** The rough part of a letter's cost: width, ascender and descender against what the letter usually has. */
    fun priorCost(c: Char, seg: Piece): Double {
        Letters.symbol(c)?.let { sp ->
            // a symbol is mostly where it sits: low (. ,), high (' "), middle (- =) or tall ( ( / )
            var cost = sq((seg.width - sp.width) / (0.35 * sp.width + 0.25))
            cost += 3 * sq(max(0.0, kotlin.math.abs(seg.above - sp.top) - 0.35))
            cost += 3 * sq(max(0.0, kotlin.math.abs(seg.bottom - sp.bottom) - 0.35))
            return cost
        }
        val p = Letters.prior(c)
        val w = seg.width
        val above = seg.above
        val below = seg.below
        var cost = sq((w - p.width) / (0.35 * p.width + 0.25))
        cost += if (p.ascends) 4 * sq(max(0.0, 1.5 - above)) else 4 * sq(max(0.0, above - 1.45))
        cost += if (p.descends) 4 * sq(max(0.0, 0.45 - below)) else 4 * sq(max(0.0, below - 0.5))
        return cost
    }

    fun letterCost(c: Char, seg: Piece, library: LetterLibrary?, params: AlignParams = AlignParams()): LetterScore =
        letterCost(c, seg, library, params, Double.POSITIVE_INFINITY)!!

    /** [letterCost], or null as soon as it is sure to be more than [bound]. */
    internal fun letterCost(c: Char, seg: Piece, library: LetterLibrary?, params: AlignParams, bound: Double): LetterScore? {
        // a period or a dot can be a single point; letters can't
        if (seg.size < 2 && !(seg.size == 1 && Letters.isSymbol(c))) return LetterScore(50.0, null, 0.0)
        val w = seg.width
        val cost = priorCost(c, seg)

        val variants = library?.shapes(c.toString()).orEmpty()
        if (variants.isEmpty()) {
            // Once the library knows some letters, an unknown one can't be checked, so it
            // costs about what a so-so match would. Otherwise unseen letters would win by default.
            return if (library == null || library.size == 0) LetterScore(cost, null, 0.0)
            else LetterScore(0.35 * cost + params.templateWeight * params.unknownShape, null, 0.0)
        }
        // the furthest a shape may be with the whole still within the bound
        val furthest = if (bound == Double.POSITIVE_INFINITY) bound else (bound - 0.35 * cost) / params.templateWeight * (1 + 1e-9) + 1e-12
        if (furthest < 0.0) return null
        if (c.isDigit()) return digitCost(cost, seg, variants, params, furthest)
        // closest variant; a comparison stops early once it can't beat the best so far
        val shape = seg.features
        var best = variants[0]
        var d = Dtw.distance(shape, best.features, abandonAbove = furthest)
        for (k in 1 until variants.size) {
            val dk = Dtw.distance(shape, variants[k].features, abandonAbove = min(d, furthest))
            if (dk < d) { d = dk; best = variants[k] }
        }
        if (d > furthest) return null
        val limit = max(params.goodShapeMin, params.goodShapeSpread * best.spread)
        // Ink much wider or narrower than your own version of the letter is probably more
        // (or less) than one letter. DTW alone forgives this, since it stretches freely.
        val tw = best.width
        val widthTerm = if (tw > 0.05 && w > 0.01) params.widthWeight * ln(w / tw).let { it * it } else 0.0
        // with real samples to compare against, the rough priors count for less
        return LetterScore(0.35 * cost + params.templateWeight * d + widthTerm, d, limit)
    }

    /**
     * [letterCost] for a digit: shapes compared at one height ([Shape.toHeight]), and a
     * digit of several strokes also with its strokes put left to right, so the order you
     * wrote them in doesn't matter.
     */
    private fun digitCost(cost: Double, seg: Piece, variants: List<Template>, params: AlignParams, furthest: Double): LetterScore? {
        val shapes = seg.heightFeatures
        if (shapes.isEmpty()) return LetterScore(50.0, null, 0.0)
        var best = variants[0]
        var d = Double.POSITIVE_INFINITY
        for (v in variants) for (f in shapes) {
            val dk = Dtw.distance(f, v.heightFeatures, abandonAbove = min(d, furthest))
            if (dk < d) { d = dk; best = v }
        }
        if (d > furthest) return null
        val limit = max(params.goodShapeMin, params.goodShapeSpread * best.spread)
        val tw = best.heightWidth
        val w = seg.heightWidth
        val widthTerm = if (tw > 0.05 && w > 0.01) params.widthWeight * ln(w / tw).let { it * it } else 0.0
        return LetterScore(0.35 * cost + params.templateWeight * d + widthTerm, d, limit)
    }

    private fun sq(v: Double) = v * v

    /**
     * Which letter each dot, cross or accent belongs to, by index into
     * [WordAlignment.letters]. A mark goes to the nearest letter that takes one
     * (i, j, t, ё, й, capitals), even when it sits over a neighbour (slanted dots
     * and long t-crosses drift right); only with no such letter nearby does it go
     * to whichever letter it sits over.
     */
    fun markOwners(ink: WordInk, a: WordAlignment, marks: List<InkStroke>): Map<Int, List<InkStroke>> {
        val ranges = a.letters.map { l ->
            if (l.status == LetterStatus.MISSING || l.end <= l.start) null
            else ink.segment(l.start, l.end).let { seg -> seg.minOf { it.x }..seg.maxOf { it.x } }
        }
        val found = a.letters.indices.filter { ranges[it] != null }
        if (found.isEmpty()) return emptyMap()
        val out = HashMap<Int, MutableList<InkStroke>>()
        for (m in marks) {
            if (m.points.isEmpty()) continue
            val xs = m.points.map { ink.normalize(it.vec()).x }
            val lo = xs.min()
            val hi = xs.max()
            fun gap(i: Int): Double { val r = ranges[i]!!; return max(0.0, max(r.start - hi, lo - r.endInclusive)) }
            fun centre(i: Int): Double { val r = ranges[i]!!; return kotlin.math.abs((r.start + r.endInclusive) / 2 - (lo + hi) / 2) }
            // one bar across several letters that take a cross ("tt", "attitude"): each gets the
            // part of the bar nearest it, so each learns a cross of its own length
            val crossed = found.filter { i ->
                val r = ranges[i]!!
                Letters.takesMark(a.letters[i].char) && min(hi, r.endInclusive) - max(lo, r.start) > 0.1
            }
            if (crossed.size >= 2 && hi - lo > 1.0) {
                val centres = crossed.map { i -> ranges[i]!!.let { (it.start + it.endInclusive) / 2 } }
                val parts = crossed.map { ArrayList<dev.voidfemme.ink.InkPoint>() }
                m.points.forEachIndexed { k, p ->
                    val near = centres.indices.minBy { kotlin.math.abs(centres[it] - xs[k]) }
                    parts[near].add(p)
                }
                crossed.forEachIndexed { j, i ->
                    if (parts[j].size >= 2) out.getOrPut(i) { ArrayList() }.add(m.withPoints(parts[j]))
                }
                continue
            }
            val takers = found.filter { Letters.takesMark(a.letters[it].char) && gap(it) < 0.8 }
            val pick = takers.ifEmpty { found }.minBy { gap(it) * 10 + centre(it) }
            out.getOrPut(pick) { ArrayList() }.add(m)
        }
        return out
    }

    /**
     * Normalized letter samples worth learning from: only GOOD letters, unless
     * [acceptWeak] (you checked them). Each letter keeps the [marks] that belong to it.
     */
    fun samples(
        ink: WordInk, a: WordAlignment, form: Form, source: String,
        acceptWeak: Boolean = false, marks: List<InkStroke> = emptyList(),
        /** Whether you checked the text (a word you fixed); by default, prompted samples are. */
        confirmed: Boolean? = null,
        /** Only this letter (by its index in [a]); null: every letter worth keeping. */
        only: Int? = null,
    ): List<LetterSample> {
        val owners = if (marks.isEmpty()) emptyMap() else markOwners(ink, a, marks)
        return a.letters.withIndex()
            .filter { (i, _) -> only == null || i == only }
            .filter { (_, l) -> l.status == LetterStatus.GOOD || (acceptWeak && l.status == LetterStatus.WEAK) }
            .mapNotNull { (i, l) ->
                // a digit of several strokes is kept with them left to right (see [Shape.leftToRight])
                val seg = ink.segment(l.start, l.end).let { seg ->
                    if (l.char.isDigit()) Shape.leftToRight(seg, ink.breaks(l.start, l.end)) ?: seg else seg
                }
                if (seg.size < 2) return@mapNotNull null
                val minX = seg.minOf { it.x }
                // only letters that take a dot, cross or accent learn one
                val ms = if (!Letters.takesMark(l.char)) emptyList() else owners[i].orEmpty().map { s ->
                    val pts = s.points.map { ink.normalize(it.vec()).let { q -> Vec(q.x - minX, q.y) } }
                    if (pts.size == 1) listOf(pts[0], pts[0] + Vec(0.01, 0.0)) else pts
                }
                LetterSample(l.char.toString(), form, resampleKeepingCorners(seg.map { Vec(it.x - minX, it.y) }, Shape.N),
                    confirmed = confirmed ?: acceptWeak, source = source, marks = ms, word = a.text, at = i)
            }
    }
}

/** A possible reading of a word, from the recognizer. */
data class Reading(val text: String, val language: String, val rank: Int = 0)

data class ReadingChoice(
    val reading: Reading, val alignment: WordAlignment, val score: Double,
    /** The ink the alignment is on (with symbols' own strokes, for a reading that has symbols). */
    val ink: WordInk? = null,
    /** A clear fit ([Reader.cutoff]); otherwise the best there was, to be shown as unsure. */
    val sure: Boolean = true,
    /** A spelling guess ([Spelling]) that nearly won: offered first in Fix text, and the word shown as unsure. */
    val suggestion: Reading? = null,
)

/**
 * Picks which recognizer answer (English or Russian, top or runner-up) your
 * ink actually supports. Returns null when none fits: hands off that word.
 */
object Reader {
    fun choose(
        ink: WordInk,
        readings: List<Reading>,
        library: LetterLibrary?,
        preferScript: Script? = null,
        /** How much a reading in [preferScript] is favoured (its score is multiplied by this). */
        preferFactor: Double = 0.85,
        /** The worst score taken as a clear fit; null: [cutoff], which allows short words more. */
        maxScore: Double? = null,
        params: AlignParams = READ,
        /** The same word with its punctuation's own strokes ([WordInk.withSymbols]), for readings with symbols. */
        symbolInk: (() -> WordInk)? = null,
        /** The words around it and your vocabulary, to tip readings the ink fits about equally. */
        context: ReadContext? = null,
    ): ReadingChoice? = pick(score(ink, readings, library, preferScript, preferFactor, params, symbolInk), context, maxScore)?.takeIf { it.sure }

    /**
     * Settings for reading. A letter your library has never seen (a capital, a digit, a
     * Cyrillic letter when you've only sampled Latin) is priced about like an ordinary match
     * of one it knows; priced lower, as before, one unknown letter beat whole words you'd
     * written ("W" for "joined", "Д" for "it", measured on your own documents).
     */
    val READ = AlignParams(unknownShape = 0.35)

    /**
     * A whole-word distance ([WordMatch], about x-heights apart) times this is a score like
     * an alignment's. Tuned on your corrected words (Dec 2026).
     */
    const val WORD_SCALE = 16.0

    /** Ink per letter, in x-heights (the median over your confirmed words). */
    const val INK_PER_LETTER = 1.07

    /**
     * The worst score that still counts as a clear fit. Short words score worse than long
     * ones even when right (one so-so letter weighs more), so they're allowed more; a flat
     * 2.6 turned down nearly half of the right answers in your documents. Readings with no
     * letters (dashes, brackets, #) are judged mostly by where they sit, so loosely.
     */
    fun cutoff(text: String): Double {
        val n = text.count { it.isLetterOrDigit() }
        return if (n == 0) 8.0 else 3.2 + 1.5 / n
    }

    /** Past this, a reading isn't kept even as unsure: the ink and the text have little to do with each other. */
    const val HOPELESS = 14.0

    /**
     * How much a reading's letter count disagrees with how wide the ink is: nothing within
     * about a third either way, then growing fast. Stops one wide letter from claiming a
     * whole word's ink.
     */
    fun lengthCost(text: String, ink: WordInk): Double {
        val n = text.count { it.isLetterOrDigit() }
        if (n == 0 || ink.norm.isEmpty()) return 0.0
        val width = ink.norm.maxOf { it.x } - ink.norm.minOf { it.x }
        val expect = maxOf(1.0, width / INK_PER_LETTER)
        val off = maxOf(0.0, kotlin.math.abs(ln(n / expect)) - 0.35)
        return 4.0 * off * off
    }

    /** A reading measured against the ink, before the words around it are taken into account. */
    class Scored(val reading: Reading, val alignment: WordAlignment, val score: Double, val ink: WordInk)

    /**
     * Every usable reading aligned to the ink, and scored on the ink alone. The alignments
     * are the slow part; [pick] can then be run again as the neighbouring words get read,
     * without aligning anything again.
     */
    fun score(
        ink: WordInk,
        readings: List<Reading>,
        library: LetterLibrary?,
        preferScript: Script? = null,
        preferFactor: Double = 0.85,
        params: AlignParams = READ,
        symbolInk: (() -> WordInk)? = null,
        /** Your whole-word writings ([WordMatch]): a reading that looks like yours of the same word scores by that too. */
        words: WordRecognizer? = null,
        /** Null: the recognizer's own [WordRecognizer.scoreScale]. */
        wordScale: Double? = null,
    ): List<Scored> {
        val out = ArrayList<Scored>()
        val cache = AlignCache(ink, library, params)   // letters shared between readings are scored once
        val withSymbols by lazy { symbolInk?.invoke()?.let { it to AlignCache(it, library, params) } }
        for (r in readings.distinctBy { it.text }) {
            // several words in one reading can't be one word's letters (they may split it instead)
            if (r.text.isBlank() || r.text.trim().contains(' ')) continue
            val (useInk, useCache) = if (r.text.any { Letters.isSymbol(it) }) withSymbols ?: (ink to cache) else ink to cache
            val a = Aligner.align(useInk, r.text, library, params, useCache)
            // most letters missing: not this word. A reading of marks alone ("." "," "—") on a
            // lone dot or tick can't be checked letter by letter, so its score decides.
            val letters = r.text.any { it.isLetterOrDigit() }
            if (letters && a.missingCount * 2 > a.letterCount) continue
            var score = (if (letters) a.normalizedCost else minOf(a.normalizedCost, cutoff(r.text))) + lengthCost(r.text, ink) + 0.05 * r.rank
            // as a whole shape it may be plainly one of your words, however its letters align
            words?.distance(ink, r.text)?.let { d -> score = minOf(score, (wordScale ?: words.scoreScale) * d + 0.05 * r.rank) }
            if (preferScript != null && Script.of(r.text) == preferScript) score *= preferFactor
            out.add(Scored(r, a, score, useInk))
        }
        return out
    }

    /**
     * The best of [scored], with the words around it ([context]) tipping close calls. It
     * comes back marked [ReadingChoice.sure] or not ([cutoff], or [maxScore] when given);
     * null only when nothing was usable or even the best is [HOPELESS].
     */
    fun pick(scored: List<Scored>, context: ReadContext? = null, maxScore: Double? = null): ReadingChoice? {
        var best: ReadingChoice? = null
        for (s in scored) {
            var score = s.score
            if (context != null) {
                context.vocabulary?.let { score *= it.factor(s.reading.text, context.prev) }
                score *= Punctuation.factor(s.reading.text, context)
            }
            if (best == null || score < best.score) best = ReadingChoice(s.reading, s.alignment, score, s.ink)
        }
        val b = best ?: return null
        if (b.score > HOPELESS) return null
        return b.copy(sure = b.score <= (maxScore ?: cutoff(b.reading.text)))
    }

    /**
     * The readings worth aligning: the first [perLanguage] of each language, and when
     * the document's script is known, only the very first of the other script's (a Russian
     * word in an English page still gets a look; its fifth guess doesn't).
     */
    fun shortlist(readings: List<Reading>, mainScript: Script?, perLanguage: Int = 3): List<Reading> =
        readings.filter { r ->
            r.rank < perLanguage && (mainScript == null || r.rank == 0 || Script.of(r.text) == mainScript || Script.of(r.text) == Script.OTHER)
        }
}
