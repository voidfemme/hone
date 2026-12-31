package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke

/**
 * Words you type, written in your hand: made from your letter library and placed as
 * document words like any you wrote, read already (the text is what you typed) and
 * marked as made, so the library never learns from them.
 */
object Typing {
    /** What typing a line made: its words, or the letters your library hasn't got. */
    class Result(val words: List<DocWord>, val missing: Set<Char>)

    /**
     * [text] as words in your hand, letters [xHeight] tall and leaning [slant] (radians),
     * in [color] and [width]. Their ink sits at [baseY] (well away from anything written,
     * so a late dot never thinks it belongs to them). [mark]: extra tags on the strokes.
     */
    fun words(
        text: String, library: LetterLibrary, wordLib: WordLibrary?, xHeight: Double, slant: Double,
        color: Int, width: Float, baseY: Double, language: (String) -> String?, mark: Map<String, String> = emptyMap(), vary: kotlin.random.Random? = null,
        glyphs: Synth.GlyphSource? = null, fontOnly: Boolean = false,
    ): Result {
        val tokens = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val made = tokens.map { if (fontOnly && glyphs != null) Synth.fontWord(it, glyphs) else Synth.typed(it, library, wordLib, vary, glyphs) }
        val missing = made.flatMapTo(LinkedHashSet()) { it.missing }
        if (missing.isNotEmpty() || made.isEmpty()) return Result(emptyList(), missing)
        val baseline = Line(0.0, baseY)
        // a typeface stands as it was drawn: your lean is for your own letters
        val set = fontOnly && glyphs != null
        val lean = if (set) 0.0 else slant
        val tan = kotlin.math.tan(lean)
        val extra = if (set) mark + TypedText.tags(glyphs!!) else mark
        val all = mapOf(Tags.SYNTHETIC to "1", Tags.TYPED to "1") + extra
        var x = 0.0
        var t = System.currentTimeMillis()
        val words = tokens.indices.map { k ->
            val norm = made[k].paths!!
            val minX = norm.flatten().minOf { it.x }
            val placed = Synth.toPage(norm.map { p -> p.map { Vec(it.x - minX, it.y) } }, x, baseline, xHeight, tan)
            val strokes = placed.filter { it.isNotEmpty() }.map { path ->
                val pts = (if (path.size == 1) listOf(path[0], Vec(path[0].x + 0.3, path[0].y + 0.2)) else path)
                    .map { v -> InkPoint(v.x.toFloat(), v.y.toFloat(), 0.55f, 0f, 0f, t.also { t += 8 }) }
                InkStroke(PackedPoints.of(pts), color, width, tags = all)
            }
            x = placed.flatten().maxOf { it.x } + 1.2 * xHeight
            DocWord(Doc.newId(), strokes, emptyList(), LineMetrics(baseline, xHeight, lean, true),
                WordText(tokens[k], language(tokens[k]), 1.0, confirmed = true))
        }
        return Result(words, emptySet())
    }
}

/** Whether all of this word's ink is made, not written: typed, rebuilt from your letters. */
fun DocWord.isMade(): Boolean = main.isNotEmpty() && main.all { it.isSynthetic() }
