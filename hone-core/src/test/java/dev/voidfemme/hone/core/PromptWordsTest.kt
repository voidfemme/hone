package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptWordsTest {
    private val xh = 40.0
    private fun metrics() = LineMetrics(Line(0.0, 300.0), xh, 0.0, true)

    /** Words at x positions; returns strokes per word. */
    private fun word(t: String, x: Double, seed: Int) = Fake.word(t, Fake.Style(originX = x, baseY = 300.0, xh = xh, seed = seed)).strokes
    private fun width(t: String) = Fake.normalized(t).first.maxOf { it.x } * xh

    @Test fun tokensKeepTheirPunctuation() {
        assertEquals(listOf("Hello,", "world!", "How", "are", "you?"), PromptWords.tokens("Hello, world! How are you?"))
        assertEquals(listOf("«Да»,", "—", "сказал", "он."), PromptWords.tokens("«Да», — сказал он."))
    }

    @Test fun aCommaWrittenApartGoesWithTheWordBeforeIt() {
        val hello = word("help", 100.0, 1)
        val comma = listOf(Fake.line(100.0 + width("help") + 30, 290.0, 100.0 + width("help") + 24, 315.0))
        val wx = 100.0 + width("help") + 90
        val world = word("gully", wx, 2)
        val groups = listOf(WordGroup(hello, emptyList()), WordGroup(comma, emptyList()), WordGroup(world, emptyList()))
        val out = PromptWords.assign(groups, metrics(), listOf("help,", "gully"))
        assertNotNull(out)
        assertEquals((hello + comma).map { it.id }.toSet(), out!![0].main.map { it.id }.toSet())
        assertEquals(world.map { it.id }.toSet(), out[1].main.map { it.id }.toSet())
    }

    @Test fun touchingWordsAreSeparatedAtAPenLift() {
        val a = word("hill", 100.0, 3)
        val b = word("gap", 100.0 + width("hill") + 10, 4)
        // the layout saw one word
        val out = PromptWords.assign(listOf(WordGroup(a + b, emptyList())), metrics(), listOf("hill", "gap"))
        assertNotNull(out)
        assertTrue(out!![0].main.map { it.id }.containsAll(a.map { it.id }))
        assertTrue(out[1].main.map { it.id }.containsAll(b.map { it.id }))
    }

    @Test fun moreWordsThanInkCantBeShared() {
        val a = word("hill", 100.0, 5)
        assertEquals(null, PromptWords.assign(listOf(WordGroup(a.take(1), emptyList())), metrics(), listOf("a", "b", "c")))
    }
}
