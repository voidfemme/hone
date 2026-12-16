package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke

/**
 * Splits ink that was taken for one word into several, when the text says there are
 * more (ML Kit read "to check", or you typed two words). Words can only be split at
 * pen lifts, so a word joined to the next in one unbroken stroke stays whole.
 */
object Splitter {

    /**
     * The strokes that should start a new word, to turn [word] into [texts].size words,
     * or null when it can't be split that way. Tries every way of cutting the word's
     * strokes (left to right) into that many runs and keeps the one whose runs line up
     * best with their texts.
     */
    fun breaks(word: WordGroup, metrics: LineMetrics, texts: List<String>, library: LetterLibrary?, maxTries: Int = 400): List<InkStroke>? {
        val n = texts.size
        val strokes = word.main.sortedBy { s -> s.points.minOf { it.x } }
        if (n < 2 || strokes.size < n) return null
        var best: Pair<Double, List<Int>>? = null
        var tries = 0
        fun visit(start: Int, left: Int, cuts: MutableList<Int>) {
            if (tries >= maxTries) return
            if (left == 0) {
                tries++
                val bounds = listOf(0) + cuts + strokes.size
                var total = 0.0
                for (k in 0 until n) {
                    val part = strokes.subList(bounds[k], bounds[k + 1])
                    val ink = WordInk.fromStrokes(part.sortedBy { it.points.first().timeMs }, metrics)
                    val a = Aligner.align(ink, texts[k], library)
                    // a run where most letters are missing is the wrong cut
                    total += a.normalizedCost + if (a.missingCount * 2 > a.letterCount) 10.0 else 0.0
                }
                if (best == null || total < best!!.first) best = total to cuts.toList()
                return
            }
            for (c in start..strokes.size - left) { cuts.add(c); visit(c + 1, left - 1, cuts); cuts.removeAt(cuts.lastIndex) }
        }
        visit(1, n - 1, ArrayList())
        return best?.second?.map { strokes[it] }
    }
}
