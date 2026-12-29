package dev.voidfemme.hone

import android.view.View
import android.view.ViewGroup
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.MarginMarks
import dev.voidfemme.hone.core.PageSetup
import dev.voidfemme.hone.core.todos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The margin for marks: any small sign in it is the mark of the line beside it, and hiding it loses none. */
class MarginTest : Drawers() {
    private val x get() = page.settings.docXhDp * d
    private fun line(vararg p: Pair<Float, Float>, rest: Long = 200) {
        ink(*p.toList().zipWithNext().flatMap { (a, b) -> (0..6).map { a.first + (b.first - a.first) * it / 6 to a.second + (b.second - a.second) * it / 6 } }.map { onPage(it.first * x, it.second * x) }.toTypedArray()); idle(rest)
    }
    /** A word of [n] humps standing at ([at], [y]), in letters. */
    private fun word(at: Float, y: Float, n: Int = 4, rest: Long = 350) {
        ink(*(0 until n).flatMap { i -> (0..8).map { k -> onPage((at + (i + k / 8f) * 0.8f) * x, (y - Math.sin(Math.PI * k / 8).toFloat()) * x) } }.toTypedArray()); idle(rest)
    }
    private fun dot(at: Float, y: Float) { val a = at * x; val b = y * x; ink(onPage(a, b), onPage(a + 3, b + 2), onPage(a, b + 3), onPage(a - 1, b)); idle(200) }
    private fun box(at: Float, y: Float) = line(at to y - 1.1f, at + 1.1f to y - 1.1f, at + 1.1f to y, at to y, at to y - 1.1f)
    private fun cross(at: Float, y: Float) { line(at to y - 1f, at + 1f to y); line(at + 1f to y - 1f, at to y) }
    private fun star(at: Float, y: Float) { cross(at, y); line(at + 0.5f to y - 1.2f, at + 0.5f to y + 0.2f) }
    private fun all(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { i -> all(g.getChildAt(i)) } } ?: emptyList())
    private fun rule(): Float? = all(page.surface).filterIsInstance<DocInkView>().first().marginRule
    private fun settle() = idle(9000)
    private fun shape() = page.document.paragraphs.joinToString(" / ") { p -> p.items.joinToString(" ") { i -> (i as DocWord).let { w -> if (MarginMarks.isMark(w)) "[${w.text?.text ?: "?"}]" else "w" } } }
    /** Where the writing of line [y] is shown, in letters: where that row's baseline is on the page. */
    private fun shown(i: Int) = page.shownWords.first { it.key == words[i].group.key }.box
    private fun row(i: Int) = shown(i).bottom / x
    private fun clear() { page.selectAll(); if (page.selection.isNotEmpty()) page.deleteSelection(); page.removeCaret(); idle(300); assertEquals(0, words.size) }

    @Test fun anySignBeforeItsWords() {
        dot(2.6f, 5.5f); word(6f, 6f); word(11f, 6f)
        star(2f, 10f); word(6f, 10f)
        box(2f, 14f); word(6f, 14f)
        cross(2f, 18f); word(6f, 18f); word(11f, 18f)
        settle(); picture("margin-shown")
        assertEquals("[•] w w / [?] w / [☐] w / [?] w w", shape())
        assertEquals(0, figures.size); assertEquals(1, page.document.todos().size)
    }

    @Test fun aSignBesideALineThatIsThere() {
        word(6f, 6f); word(11f, 6f); word(6f, 10f); settle()
        assertEquals("w w w", shape())
        // in the middle of a paragraph the line becomes its own; at its start it just gets the mark
        dot(2.6f, row(0) - 0.5f); settle(); assertEquals("[•] w w w", shape())
        // while its words still wait on screen
        clear(); word(6f, 6f); settle(); word(6f, 14f); star(2f, 14f); settle(); assertEquals("w / [?] w", shape())
    }

    @Test fun writingOverAMarkChangesIt() {
        dot(2.6f, 5.5f); word(6f, 6f); settle(); assertEquals("[•] w", shape())
        val c = shown(0); cross(c.centerX() / x - 0.5f, c.centerY() / x + 0.5f); settle()
        assertEquals("[?] w", shape()); assertEquals(3, words[0].main.size); picture("margin-over")
        assertTrue("the cross is as big as it was made", shown(0).width() / x in 0.7f..1.4f)
        page.undoLast(); idle(300); assertEquals("[•] w", shape())
    }

    @Test fun writingOverABoxTicksIt() {
        box(2f, 6f); word(6f, 6f); settle(); assertFalse(page.document.todos().single().checked)
        val c = shown(0); line(c.centerX() / x - 0.4f to c.centerY() / x, c.centerX() / x to c.centerY() / x + 0.4f, c.centerX() / x + 0.5f to c.centerY() / x - 0.5f); settle()
        assertTrue(page.document.todos().single().checked); assertEquals("[☐] w", shape())
    }

    /** A tick as a hand makes it: down into the box, and far up out of it (voidfemme, 12/29). */
    private fun tick(b: android.graphics.RectF, far: Float) { val h = b.height() / x; val l = b.left / x; val t = b.top / x; line(l + 0.15f * h to t + 0.45f * h, l + 0.4f * h to t + 0.9f * h, l + (0.4f + 0.75f * far) * h to t + (0.9f - far) * h) }
    @Test fun aLargeTickTicksIt() {
        box(2f, 6f); word(6f, 6f); word(11f, 6f); settle(); assertFalse(page.document.todos().single().checked); val shape = shape()
        for ((n, far) in listOf(1f, 1.5f, 1.9f).withIndex()) { tick(shown(0), far); settle(); if (n == 0) picture("margin-ticked"); assertEquals("$far", n % 2 == 0, page.document.todos().single().checked); assertEquals(shape, shape()); assertEquals(0, figures.size) }
        // a cross is one mark, though it is two lines
        val c = shown(0); page.undoLast(); idle(300); assertFalse(page.document.todos().single().checked); cross(c.left / x + 0.1f, c.bottom / x - 0.2f); settle(); assertTrue(page.document.todos().single().checked); assertEquals(shape, shape())
    }
    @Test fun withTheMarginHiddenOrOnPaperATickStillTicks() {
        box(2f, 6f); word(6f, 6f); settle(); page.set("marks-margin", "off"); idle(500); val shape = shape()
        tick(shown(0), 1.6f); settle(); assertTrue(page.document.todos().single().checked); assertEquals(shape, shape())
        page.setPaper(PageSetup()); idle(500); tick(shown(0), 1.6f); settle(); assertFalse(page.document.todos().single().checked); assertEquals(shape, shape())
        // the words beside it are still only written
        word(shown(1).right / x + 1.5f, shown(1).bottom / x); settle(); assertFalse(page.document.todos().single().checked); assertEquals(3, words.size)
    }

    @Test fun hiddenItTakesNoRoomAndKeepsEveryMark() {
        page.set("marks-margin", "off"); word(6f, 6f); settle(); val bare = shown(0).left; clear()
        page.set("marks-margin", "on"); idle(300)
        dot(2.6f, 5.5f); word(6f, 6f); star(2f, 10f); word(6f, 10f); settle()
        val before = shape(); val inks = words.map { it.main }
        assertTrue("the writing stands right of the mark's margin", shown(1).left > bare + 2 * x); assertTrue(shown(0).right < shown(1).left)
        assertEquals("both lines start at one place", shown(1).left, shown(3).left, 2f); assertNotNull(rule())
        page.set("marks-margin", "off"); idle(500); picture("margin-hidden")
        assertEquals(before, shape()); assertEquals(inks, words.map { it.main }); assertNull(rule())
        assertTrue("marks stand where the writing starts", kotlin.math.abs(shown(0).left - bare) < 1.2f * x); assertTrue(shown(0).right < shown(1).left)
        page.set("marks-margin", "on"); idle(500); assertEquals(before, shape()); assertTrue(shown(1).left > bare + 2 * x)
    }

    @Test fun marksDownTheMarginFirst() {
        for (i in 0..2) { dot(2.6f, 5.5f + 4 * i); idle(1200) }
        settle(); assertEquals("[•] / [•] / [•]", shape())
        val rows = (0..2).map { shown(it).centerY() / x + 0.5f }
        for (i in 0..2) { word(6f, rows[i]); word(11f, rows[i]); settle() }
        assertEquals("[•] w w / [•] w w / [•] w w", shape())
    }

    @Test fun whatIsBiggerStaysWhatItIs() {
        word(6f, 6f); settle()
        word(0.4f, 10f, 5); settle(); assertTrue(shape(), "[" !in shape())
    }

    @Test fun theSwitchIsInPage() {
        press("page"); idle(300); assertEquals("on", page.get("marks-margin"))
        press("paper"); idle(300); picture("margin-switch"); pressIn("margin for marks"); assertEquals("off", page.get("marks-margin")); assertNull(rule())
    }

    @Test fun paperHasNone() {
        page.setPaper(PageSetup()); idle(500); assertNull(rule())
    }
}
