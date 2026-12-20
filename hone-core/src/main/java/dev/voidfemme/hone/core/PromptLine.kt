package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke

/**
 * A sample line from the Samples page checked against its prompt, word by word: the ink
 * is shared out over the prompt's words ([PromptWords]) and each word is aligned on its
 * own. Kept apart from the app so it can be replayed on lines you accepted.
 */
object PromptLine {

    /**
     * Each prompt word's ink and alignment, in order; [onWord] hears of each as soon as it's
     * done (its index, how many words, the result). Stops (null) once [cancelled] says so.
     * A line that can't be shared out, or a single word, is aligned whole as one part.
     * Null when there's no ink.
     */
    fun align(
        strokes: List<InkStroke>, text: String, library: LetterLibrary?,
        cancelled: () -> Boolean = { false },
        onWord: (Int, Int, Pair<WordInk, WordAlignment>) -> Unit = { _, _, _ -> },
    ): List<Pair<WordInk, WordAlignment>>? {
        val layout = Layout.analyze(strokes.map { it.withPoints(it.points, it.tags + (Tags.KIND to Tags.TEXT)) })
        val ink0 = layout.lines.flatMap { l -> l.words.flatMap { it.main } }.sortedBy { it.points.first().timeMs }
        if (ink0.isEmpty()) return null
        val minor = layout.lines.flatMap { l -> l.words.flatMap { it.minor } } + layout.unsure
        val unit = Layout.sizeUnit(ink0.map { s -> Box.of(s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) })!! })
        val metrics = Metrics.estimate(ink0.map { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }, unit, fallback = layout.lines.first().metrics)
        val tokens = PromptWords.tokens(text)
        // anything the layout set aside as unsure belongs to the line too: it goes with the nearest word
        val groups = layout.lines.flatMap { it.words }.let { ws ->
            if (layout.unsure.isEmpty() || ws.isEmpty()) ws else {
                val extra = ws.map { ArrayList<InkStroke>() }
                for (u in layout.unsure) {
                    val cx = u.points.sumOf { it.x.toDouble() } / u.points.size
                    extra[ws.indices.minBy { i -> val b = ws[i].box; if (cx in b.minX..b.maxX) 0.0 else minOf(kotlin.math.abs(cx - b.minX), kotlin.math.abs(cx - b.maxX)) }].add(u)
                }
                ws.mapIndexed { i, w -> if (extra[i].isEmpty()) w else WordGroup(w.main, w.minor + extra[i]) }
            }
        }
        val words = if (tokens.size > 1) PromptWords.assign(groups, metrics, tokens) else null
        if (words == null) {
            val best = Aligner.alignBest(WordGroup(ink0, minor), metrics, text, library)
            onWord(0, 1, best)
            return listOf(best)
        }
        val out = ArrayList<Pair<WordInk, WordAlignment>>()
        for ((k, g) in words.withIndex()) {
            if (cancelled()) return null
            val r = Aligner.alignBest(g, metrics, tokens[k], library)
            out.add(r)
            onWord(k, words.size, r)
        }
        return out
    }
}
