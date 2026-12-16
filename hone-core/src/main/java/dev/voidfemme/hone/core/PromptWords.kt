package dev.voidfemme.hone.core

import kotlin.math.ln

/**
 * A sample line, word by word: which of the ink you wrote goes with which word of the
 * prompt. The prompt's words are what's between its spaces, so punctuation already sits
 * where you'd want it: a comma, period, question or exclamation mark with the word
 * before it, quotes with the words they quote, an apostrophe inside its word, a "$" with
 * the number after it. The ink then goes to those words in order, even when a comma or a
 * quote was written a little apart, or two words touch.
 */
object PromptWords {

    /** The prompt's words: what's between its spaces. */
    fun tokens(text: String): List<String> = text.split(Regex("\\s+")).filter { it.isNotEmpty() }

    /** About how wide [token] is when you write it, in x-heights. */
    fun expectedWidth(token: String): Double =
        token.sumOf { c -> Letters.symbol(c)?.width ?: Letters.prior(c).width }.coerceAtLeast(0.3)

    /**
     * One group of ink per token, in order, or null when the ink can't be shared out that
     * way. [groups] are the words the layout found (in any order). When there are fewer of
     * them than tokens, words are taken apart at their pen lifts so touching words can
     * still be separated; a word written in one unbroken stroke can't be.
     */
    fun assign(groups: List<WordGroup>, metrics: LineMetrics, tokens: List<String>): List<WordGroup>? {
        val m = tokens.size
        if (m == 0 || groups.isEmpty()) return null
        var units = groups.sortedBy { it.box.minX }
        if (units.size < m) units = strokeUnits(units)
        val n = units.size
        if (n < m) return null
        val xh = metrics.xHeight.coerceAtLeast(1e-6)
        val expect = tokens.map { expectedWidth(it) }
        val minX = units.map { it.box.minX }
        val maxX = units.map { it.box.maxX }
        // cost of token j taking units a until b (exclusive)
        fun cost(j: Int, a: Int, b: Int): Double {
            var lo = Double.POSITIVE_INFINITY; var hi = Double.NEGATIVE_INFINITY
            for (k in a until b) { if (minX[k] < lo) lo = minX[k]; if (maxX[k] > hi) hi = maxX[k] }
            val w = ((hi - lo) / xh).coerceAtLeast(0.15)
            val off = ln(w / expect[j])
            // a big gap inside one token is unlikely: a word is written in one go
            var gaps = 0.0
            for (k in a + 1 until b) gaps += maxOf(0.0, (minX[k] - maxX[k - 1]) / xh - 0.6)
            return off * off + 0.8 * gaps
        }
        val inf = Double.POSITIVE_INFINITY
        val dp = Array(n + 1) { DoubleArray(m + 1) { inf } }
        val back = Array(n + 1) { IntArray(m + 1) { -1 } }
        dp[0][0] = 0.0
        for (j in 1..m) for (b in j..n) {
            // leave enough units for the tokens after this one
            if (n - b < m - j) continue
            for (a in (j - 1) until b) {
                if (dp[a][j - 1] == inf) continue
                val c = dp[a][j - 1] + cost(j - 1, a, b)
                if (c < dp[b][j]) { dp[b][j] = c; back[b][j] = a }
            }
        }
        if (dp[n][m] == inf) return null
        val out = ArrayList<WordGroup>()
        var b = n
        for (j in m downTo 1) {
            val a = back[b][j]
            val part = units.subList(a, b)
            out.add(WordGroup(part.flatMap { it.main }.sortedBy { it.points.first().timeMs }, part.flatMap { it.minor }))
            b = a
        }
        return out.asReversed()
    }

    /** Each word's strokes as words of their own, its dots and crosses going with the stroke under them. */
    private fun strokeUnits(groups: List<WordGroup>): List<WordGroup> = groups.flatMap { g ->
        if (g.main.size < 2) listOf(g) else {
            val mains = g.main.sortedBy { s -> s.points.minOf { it.x } }
            val minors = mains.map { ArrayList<dev.voidfemme.ink.InkStroke>() }
            for (mk in g.minor) {
                val cx = mk.points.sumOf { it.x.toDouble() } / mk.points.size
                val k = mains.indices.minBy { i ->
                    val lo = mains[i].points.minOf { it.x }.toDouble(); val hi = mains[i].points.maxOf { it.x }.toDouble()
                    if (cx in lo..hi) 0.0 else minOf(kotlin.math.abs(cx - lo), kotlin.math.abs(cx - hi))
                }
                minors[k].add(mk)
            }
            mains.mapIndexed { i, s -> WordGroup(listOf(s), minors[i]) }
        }
    }.sortedBy { it.box.minX }
}
