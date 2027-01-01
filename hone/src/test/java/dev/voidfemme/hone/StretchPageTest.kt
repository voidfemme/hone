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

    /** One stroke through [turns], from ([x], [y]) dp on the page. */
    private fun draw(x: Float, y: Float, turns: List<Pair<Float, Float>>) {
        val at = turns.zipWithNext().flatMap { (p, q) -> (0 until 6).map { p.first + (q.first - p.first) * it / 6 to p.second + (q.second - p.second) * it / 6 } } + turns.last()
        ink(*at.map { (dx, dy) -> onPage((x + dx) * d, (y + dy) * d) }.toTypedArray())
    }

    @Test fun inGridModeTallLettersGetNoWiderCells() {
        // a word of small letters, to say how tall they are, and one of tall ones only
        draw(150f, 300f, (0 until 7).flatMap { listOf(it * 12f to 0f, it * 12f + 4f to -14f, it * 12f + 8f to -13f) } + listOf(84f to 0f))
        wait("the first word") { words.size == 1 }; idle(2500)
        val b = page.shownWords[0].box
        draw(b.right / d + 40f, b.bottom / d, (0 until 3).flatMap { listOf(it * 12f to 0f, it * 12f + 6f to -38f, it * 12f + 3f to -38f) } + listOf(36f to 0f))
        wait("the second word") { words.size == 2 }; idle(2500); penAway()
        val at = page.shownWords[1].box
        finger().down(onPage(at.centerX(), at.centerY())).also { idle(600) }.up(); idle(400); press("word"); idle(200)
        (key("what it says") as android.widget.EditText).let { it.requestFocus(); it.setText("lll"); it.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE) }
        wait("the text") { words[1].text?.text == "lll" }; page.selection = emptySet(); idle(400)
        fun shape() = page.shownWords[1].box.let { it.width() / it.height() }
        val before = shape()
        press("page"); idle(300); press("paper"); idle(200)
        pressIn("grid"); press("page"); idle(3000); picture("stretch-grid")
        assertTrue("$before wide for its height, and in grid mode ${shape()}", shape() in before * 0.6f..before * 1.6f)
        assertTrue("grid mode is on", page.get("grid") == "on")
    }
}
