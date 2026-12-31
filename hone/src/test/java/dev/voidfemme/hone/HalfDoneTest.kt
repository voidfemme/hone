package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.everyTodo
import dev.voidfemme.hone.core.gathers
import dev.voidfemme.hone.core.todos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** To-dos under others: the box above fills up as they are ticked, and a line through a box drops it (voidfemme, 12/30). */
class HalfDoneTest : Drawers() {
    private fun line(text: String, set: Int = 0) {
        if (words.isNotEmpty()) { page.caretAtEnd(); page.paragraphBreak() }
        val n = words.size; given(text); val by = set - page.document.paragraphs.last().indent; if (by != 0) { page.indent(setOf(words[n].id), by); idle(200) }
    }
    private fun list() { line("[] pack"); line("[] socks", 1); line("[] tent", 1); line("[] stove", 1); line("[] leave"); page.removeCaret(); idle(300) }
    private fun signs(d: Doc = page.document) = d.everyTodo().joinToString("") { it.state.sign.toString() }
    private fun shown(n: Int) = page.shownWords.first { it.key == page.document.todos()[n].box.group.key }.box
    private fun tapBox(n: Int) { tap(shown(n).let { onPage(it.centerX(), it.centerY()) }); idle(400) }
    /** A line of the pen through box [n]. */
    private fun strike(n: Int) { val b = shown(n); ink(*(0..8).map { onPage(b.left + b.width() * (0.1f + 0.8f * it / 8), b.centerY() + (if (it % 2 == 0) 1f else -1f)) }.toTypedArray()); idle(9000) }
    @org.junit.After fun settled() { var over = false; DocIo.run({}) { over = true }; wait("the saves") { over } }

    @Test fun theBoxAboveFillsUp() {
        list(); assertEquals("     ", signs())
        tapBox(1); assertEquals(".X   ", signs())
        tapBox(2); assertEquals("oXX  ", signs()); picture("half-done")
        tapBox(3); assertEquals("XXXX ", signs())
        page.undoLast(); idle(300); assertEquals("one step", "oXX  ", signs())
        // the one above takes all of them with it
        tapBox(0); assertEquals("XXXX ", signs()); tapBox(0); assertEquals("     ", signs())
    }

    @Test fun aLineThroughABoxDropsIt() {
        list(); val n = words.size
        strike(4); assertEquals("    -", signs()); assertEquals("only the box changed", n, words.size); assertEquals(0, figures.size); picture("half-dropped")
        strike(4); assertEquals("     ", signs())
        strike(1); assertEquals(".-   ", signs())
        tapBox(1); assertEquals("a tap ticks it", ".X   ", signs())
    }

    @Test fun itIsKeptWithThePage() {
        list(); tapBox(1); tapBox(2); strike(4); assertEquals("oXX -", signs())
        val id = page.document.id; page.save()
        var d: Doc? = null; DocIo.run({ DocIo.load(Engine.get(page.activity).store, id) }) { d = it.getOrThrow() }; wait("the page") { d != null }
        assertNotNull(d); assertEquals("oXX -", signs(d!!))
    }

    @Suppress("UNCHECKED_CAST")
    private val spots get() = HonePage::class.java.getDeclaredField("gathered").apply { isAccessible = true }.get(page) as Map<String, Gathering.Spot>
    private val loading = HonePage::class.java.getDeclaredField("loading").apply { isAccessible = true }
    private fun ready(id: String) { wait("document $id") { loading.get(page) == null && page.document.id == id }; idle(400) }
    private fun saved(id: String): Doc { var d: Doc? = null; DocIo.run({ DocIo.load(Engine.get(page.activity).store, id) }) { d = it.getOrThrow() }; wait("page $id") { d != null }; return d!! }

    @Test fun fromAGatheredListTheOthersFollowThere() {
        val home = page.document.id; val trip = page.makeDoc("Trip"); page.openAt(trip); ready(trip); list()
        page.followBack(); ready(home); given("[] ring")
        finger().down(onWord("ring")).also { idle(500) }.up(); idle(200); press("gather"); idle(200); pressIn("gather them here")
        val order = saved(trip).todos().map { it.box.id }
        fun boxes() = spots.values.filterIsInstance<Gathering.Spot.Box>().filter { it.doc == trip }.distinctBy { it.box }.sortedBy { order.indexOf(it.box) }.joinToString("") { it.state.sign.toString() }
        wait("the list") { boxes().length == 5 }; idle(300)
        val second = saved(trip).todos()[1].box.id
        tap(page.shownWords.first { w -> (spots[w.key] as? Gathering.Spot.Box)?.box == second }.box.let { onPage(it.centerX(), it.centerY()) }); idle(600)
        assertEquals(".X   ", signs(saved(trip))); assertEquals("here too", ".X   ", boxes()); picture("half-gathered")
        page.undoLast(); idle(600); assertEquals("     ", signs(saved(trip))); assertEquals("     ", boxes())
        page.redoLast(); idle(600); assertEquals(".X   ", signs(saved(trip))); assertTrue(page.document.gathers().isNotEmpty())
    }
}
