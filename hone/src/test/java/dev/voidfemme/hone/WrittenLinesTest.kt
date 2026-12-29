package dev.voidfemme.hone

import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.PageSetup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What was written as lines stays lines: with a dot or a dash before them, a few short ones under one another, or a ↵ drawn between. */
class WrittenLinesTest : Drawers() {
    private val x get() = page.settings.docXhDp * d
    /** A word of [n] humps standing at ([at], [y]), in letters. */
    private fun word(at: Float, y: Float, n: Int = 4, size: Float = 1f, rest: Long = 350) {
        ink(*(0 until n).flatMap { i -> (0..8).map { k -> onPage((at + (i + k / 8f) * 0.8f * size) * x, (y - Math.sin(Math.PI * k / 8).toFloat() * size) * x) } }.toTypedArray()); idle(rest)
    }
    private fun dot(at: Float, y: Float, rest: Long = 350) { val a = at * x; val b = y * x; ink(onPage(a, b), onPage(a + 3, b + 2), onPage(a, b + 3), onPage(a - 1, b)); idle(rest) }
    private fun bar(at: Float, y: Float, w: Float = 0.9f, rest: Long = 350) { ink(*(0..6).map { onPage((at + w * it / 6) * x, y * x) }.toTypedArray()); idle(rest) }
    private fun settle() = idle(9000)
    /** The words of each paragraph: "•" and "-" as they are, others by a w. */
    private fun shape() = page.document.paragraphs.joinToString(" / ") { p -> p.items.joinToString(" ") { i -> (i as DocWord).text?.text?.takeIf { it in "•-" } ?: "w" } }
    private fun lines(n: Int, pitch: Float = 4f, rest: Long = 700, sign: (Float) -> Unit = {}) {
        for (i in 0 until n) { val y = 6 + i * pitch; sign(y); word(6f, y); word(11f, y, 5); idle(rest) }
        settle()
    }

    @Test fun dotsStartLines() {
        for (rest in listOf(0L, 700L, 2500L)) {
            clear(); lines(5, rest = rest) { dot(4f, it - 0.5f) }
            assertEquals("$rest ms at a line's end", List(5) { "• w w" }.joinToString(" / "), shape())
            assertTrue("no dot went onto a word", words.all { it.minor.isEmpty() }); assertEquals(0, figures.size)
        }
        picture("lines-dots")
    }
    @Test fun dashesStartLines() {
        for (rest in listOf(0L, 700L, 2500L)) { clear(); lines(5, rest = rest) { bar(3.6f, it - 0.5f) }; assertEquals("$rest ms", List(5) { "- w w" }.joinToString(" / "), shape()) }
        picture("lines-dashes")
    }
    @Test fun aSignIsPutDownQuicklyOrLongBeforeItsWords() {
        for (wait in listOf(60L, 1200L, 6500L)) {
            clear()
            for (i in 0..2) { dot(4f, 5.5f + 4 * i, wait); word(6f, 6f + 4 * i) }
            settle(); assertEquals("$wait ms", "• w / • w / • w", shape())
        }
    }
    @Test fun aLongItemGoesOnUnderItself() {
        dot(4f, 5.5f); word(6f, 6f); word(11f, 6f); word(6f, 10f); dot(4f, 13.5f); word(6f, 14f); settle()
        assertEquals("• w w w / • w", shape())
    }

    @Test fun shortLinesUnderOneAnotherStayLinesAndUndoJoinsThem() {
        lines(3); assertEquals("w w / w w / w w", shape()); picture("lines-plain")
        page.undoLast(); idle(400); assertEquals("w w w w w w", shape())
        val had = 6 + 3 * 4f; word(6f, had); settle()
        assertEquals("not again once it was undone", "w w w w w w w", shape())
    }
    @Test fun moreLinesGoOnBeingLines() { lines(6, rest = 2500); assertEquals(List(6) { "w w" }.joinToString(" / "), shape()) }

    @Test fun proseFlows() {
        // back to the left once, with room left on the line: nothing
        word(6f, 6f); word(11f, 6f); word(6f, 10f); word(11f, 10f); settle(); assertEquals("w w w w", shape()); clear()
        // three lines that reach most of the way over, or that start anywhere
        val far = page.surface.width / x
        for (i in 0..3) { word(4f, 6f + 4 * i); word(far * 0.4f, 6f + 4 * i); word(far * 0.7f, 6f + 4 * i) }
        settle(); assertEquals(1, page.document.paragraphs.size); clear()
        for ((i, at) in listOf(6f, 10f, 4f, 9f).withIndex()) { word(at, 6f + 4 * i); word(at + 5, 6f + 4 * i) }
        settle(); assertEquals(1, page.document.paragraphs.size)
    }

    @Test fun aDotOrBarThatIsPartOfALetterStaysOne() {
        // an i's dot, over what is being written and over what waits
        word(6f, 6f); word(6f, 10f); dot(7f, 8.4f); settle(); assertEquals(1, words.sumOf { it.minor.size }); clear()
        // a full stop, at once and after the word has gone in
        word(6f, 6f); dot(9.6f, 6f); settle(); assertEquals("w", shape()); assertEquals(1, words.single().minor.size); clear()
        word(6f, 6f); settle(); dot(9.6f, 6f); settle(); assertEquals(1, page.document.paragraphs.size); clear()
        // the bar of a T, drawn first: the stem hangs from it
        bar(6f, 5f, 1.2f, 60); ink(*(0..8).map { onPage(6.6f * x, (5f + it / 4f) * x) }.toTypedArray()); settle()
        assertEquals("w", shape())
    }

    @Test fun aDrawnReturnStartsAParagraph() {
        word(6f, 6f); arrow(11f, 6f); word(6f, 10f); settle(); assertEquals("w / w", shape())
        page.set("lines-as-written", "off"); clear()
        word(6f, 6f); arrow(11f, 6f); word(6f, 10f); settle(); assertEquals(1, page.document.paragraphs.size)
    }
    private fun arrow(at: Float, y: Float) {
        val p = listOf(at + 2 to y - 2f, at + 2 to y, at to y, at + 0.6f to y - 0.5f, at to y, at + 0.6f to y + 0.5f)
        ink(*p.zipWithNext().flatMap { (a, b) -> (0 until 6).map { a.first + (b.first - a.first) * it / 6 to a.second + (b.second - a.second) * it / 6 } }.map { onPage(it.first * x, it.second * x) }.toTypedArray()); idle(1200)
    }

    @Test fun switchedOffNothingChanges() {
        page.set("marks-margin", "off")
        press("text"); idle(300); pressIn("lines stay as written"); assertEquals("off", page.get("lines-as-written")); press("text"); idle(300)
        lines(4) { bar(3.6f, it - 0.5f) }; assertEquals(1, page.document.paragraphs.size); clear()
        lines(4); assertEquals(1, page.document.paragraphs.size)
    }

    @Test fun onPaperToo() {
        page.setPaper(PageSetup()); idle(500)
        lines(4) { dot(4f, it - 0.5f) }; picture("lines-paper")
        assertEquals(List(4) { "• w w" }.joinToString(" / "), shape())
    }
    private fun clear() { page.selectAll(); if (page.selection.isNotEmpty()) page.deleteSelection(); page.removeCaret(); idle(300); assertEquals(0, words.size) }
}
