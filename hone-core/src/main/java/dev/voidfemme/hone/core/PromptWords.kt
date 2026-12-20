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
    fun assign(groups: List<WordGroup>, metrics: LineMetrics, tokens: List<String>, debug: StringBuilder? = null): List<WordGroup>? {
        val m = tokens.size
        if (m == 0 || groups.isEmpty()) return null
        // strokes stacked one above the other (the bars of "=", the dots of ":", a "+")
        // are one mark: split between two words, everything after them was off by one.
        // Words are taken apart at their pen lifts only when there are too few to go round.
        val sorted = groups.sortedBy { it.box.minX }
        // A line with symbols ("c++;", "a[i] = b") is shared out stroke by stroke: its marks
        // sit so close that the layout groups them with the wrong word.
        val xh0 = metrics.xHeight.coerceAtLeast(1e-6)
        val symbols = tokens.any { t -> t.any { Letters.isSymbol(it) && it !in "'’" } }
        val tries = if (symbols) listOf({ stacked(strokeUnits(sorted, xh0)) }, { strokeUnits(sorted, xh0) }, { stacked(sorted) }, { sorted })
            else listOf({ stacked(sorted) }, { stacked(strokeUnits(sorted, xh0)) }, { sorted }, { strokeUnits(sorted, xh0) })
        val units = tries.asSequence().map { it() }.firstOrNull { it.size >= m } ?: return null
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
            // (measured from the furthest ink so far: a quote mark inside a word's extent isn't where the word ends)
            var gaps = 0.0
            var reach = maxX[a]
            for (k in a + 1 until b) { gaps += maxOf(0.0, (minX[k] - reach) / xh - 0.6); reach = maxOf(reach, maxX[k]) }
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
        debug?.let { d ->
            d.append("   units: " + units.joinToString { "%.1f-%.1f".format(it.box.minX / xh, it.box.maxX / xh) } + "\n")
            d.append("   expect: " + expect.joinToString { "%.2f".format(it) } + " total=%.3f\n".format(dp[n][m]))
        }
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

    /** Neighbouring units one above the other (sharing most of their left-to-right extent, not their height), joined. */
    private fun stacked(units: List<WordGroup>): List<WordGroup> {
        if (units.size < 2) return units
        val out = ArrayList<WordGroup>()
        for (u in units) {
            val last = out.lastOrNull()
            if (last != null) {
                val a = last.box; val b = u.box
                val overlap = minOf(a.maxX, b.maxX) - maxOf(a.minX, b.minX)
                val narrower = minOf(a.maxX - a.minX, b.maxX - b.minX).coerceAtLeast(1e-6)
                // one above the other, not crossing: a dash through a 4 is two marks
                val overlapY = minOf(a.maxY, b.maxY) - maxOf(a.minY, b.minY)
                val shorter = minOf(a.maxY - a.minY, b.maxY - b.minY).coerceAtLeast(1e-6)
                if (overlap >= 0.6 * narrower && overlapY <= 0.3 * shorter) {
                    out[out.size - 1] = WordGroup((last.main + u.main).sortedBy { it.points.first().timeMs }, last.minor + u.minor)
                    continue
                }
            }
            out.add(u)
        }
        return out
    }

    /** Each word's strokes as words of their own, its dots and crosses going with the stroke under them. */
    private fun strokeUnits(groups: List<WordGroup>, xh: Double): List<WordGroup> = groups.flatMap { g ->
        // a small stroke clear of every main stroke is a mark of its own (a period, a dash, a
        // "+"'s bar written apart), not the dot or cross of a letter
        val free = g.minor.filter { mk ->
            val cx = mk.points.sumOf { it.x.toDouble() } / mk.points.size
            g.main.none { s -> cx >= s.points.minOf { it.x } - 0.3 * xh && cx <= s.points.maxOf { it.x } + 0.3 * xh }
        }
        val own = free.map { WordGroup(listOf(it), emptyList()) }
        val g = if (free.isEmpty()) g else WordGroup(g.main, g.minor - free.toSet())
        own + if (g.main.size < 2) listOf(g) else {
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
