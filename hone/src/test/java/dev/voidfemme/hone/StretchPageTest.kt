package dev.voidfemme.hone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A short word with a tail, like "up", keeps its shape when it's tidied. */
class StretchPageTest : Drawers() {
    @Test fun aShortWordWithATailKeepsItsShape() {
        given("some words here")
        val b = page.shownWords.last().box
        // one foot on the line, a second letter that only goes down into its tail
        val x = b.right / d + 30f; val foot = page.shownWords.first { it.info?.text == "some" }.box.bottom / d
        val turns = listOf(0f to -14f, 3f to 0f, 9f to -13f, 11f to 24f, 14f to -13f, 19f to -13f, 21f to -4f)
        val at = turns.zipWithNext().flatMap { (p, q) -> (0 until 6).map { p.first + (q.first - p.first) * it / 6 to p.second + (q.second - p.second) * it / 6 } } + turns.last()
        ink(*at.map { (dx, dy) -> onPage((x + dx) * d, (foot + dy) * d) }.toTypedArray())
        wait("the word to go in") { words.size == 4 }; idle(2500)
        picture("stretch")
        val shown = page.shownWords.last().box
        val m = words.last().metrics
        assertTrue("measured on a line of ${m.baseline.slope}", kotlin.math.abs(m.baseline.slope) < 0.3)
        assertEquals("as wide for its height as written", 21f / 38f, shown.width() / shown.height(), 0.12f)
    }
}
