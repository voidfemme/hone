package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GridModeTest {
    private val xh = 30.0

    private fun word(shape: String, text: String, x: Double, y: Double, seed: Int) =
        (Doc.capture(Fake.word(shape, Fake.Style(originX = x, baseY = y, xh = xh, seed = seed)).strokes).single() as DocWord)
            .copy(text = WordText(text, "en", 1.0, confirmed = true))

    private fun lay(d: Doc, grid: Double?): FlowResult {
        val shown = HashMap<Long, InkStroke>()
        for (w in d.words) w.group.strokes.forEach { shown[it.id] = it }
        return Flow.place(d.toFlow(), shown, d.rawFrames(), FlowSettings(width = 1400.0, xHeight = xh, grid = grid), xh, 1.2)
    }

    @Test fun wordsStartOnTheGrid() {
        val ws = listOf(word("hill", "hill", 100.0, 200.0, 1), word("gap", "gap", 260.0, 200.0, 2), word("yelp", "yelp", 400.0, 200.0, 3))
        val d = Doc.empty("g").insert(Where.End, ws)
        val r = lay(d, 1.15)
        val cell = 1.15 * xh
        val left = 2.0 * xh
        for (p in r.placed) {
            val k = (p.box.minX - left) / cell
            assertTrue("${p.key} starts at ${p.box.minX}", kotlin.math.abs(k - Math.round(k)) < 0.35)
        }
    }

    @Test fun aSumLinesUpOnTheRight() {
        // 123 / + 45 / 168, each its own paragraph
        val a = word("hull", "123", 100.0, 200.0, 1)
        val plus = word("i", "+", 100.0, 300.0, 2); val b = word("ill", "45", 160.0, 300.0, 3)
        val c = word("hull", "168", 100.0, 400.0, 4)
        var d = Doc.empty("s").appendParagraph(listOf(a), 0).appendParagraph(listOf(plus, b), 0).appendParagraph(listOf(c), 0)
        val r = lay(d, 1.15)
        val right = listOf(a, b, c).map { w -> r.placed.single { it.key == w.group.key }.box.maxX }
        val cell = 1.15 * xh
        assertTrue("right edges $right", right.max() - right.min() < cell)
        // and without grid mode they just start at the margin
        val plain = lay(d, null)
        assertTrue(plain.placed.single { it.key == b.group.key }.box.minX > plain.placed.single { it.key == plus.group.key }.box.maxX)
    }
}
