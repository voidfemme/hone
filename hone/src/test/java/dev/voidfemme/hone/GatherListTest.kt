package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocBox
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.GatherSpec
import dev.voidfemme.hone.core.Line
import dev.voidfemme.hone.core.LineMetrics
import dev.voidfemme.hone.core.PageSetup
import dev.voidfemme.hone.core.Paragraph
import dev.voidfemme.hone.core.WordText
import dev.voidfemme.hone.core.layerOf
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import dev.voidfemme.hone.core.Todo
import dev.voidfemme.hone.core.everyTodo
import dev.voidfemme.hone.core.gathers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Gathered lists: a box selected, everything like it gathered, and ticked there and here. */
class GatherListTest : Drawers() {
    private val loading = HonePage::class.java.getDeclaredField("loading").apply { isAccessible = true }
    private fun ready(id: String? = null) { wait("document $id") { loading.get(page) == null && (id == null || page.document.id == id) }; idle(400) }
    @Suppress("UNCHECKED_CAST")
    private val spots get() = HonePage::class.java.getDeclaredField("gathered").apply { isAccessible = true }.get(page) as Map<String, Gathering.Spot>
    private fun boxes() = spots.values.filterIsInstance<Gathering.Spot.Box>().distinctBy { it.doc to it.box }
    private fun spot(ok: (Gathering.Spot) -> Boolean) = page.shownWords.first { w -> spots[w.key]?.let(ok) == true }.box.let { onPage(it.centerX(), it.centerY()) }
    private fun box(id: Long) = spot { it is Gathering.Spot.Box && it.box == id }
    private fun saved(id: String): Doc { var d: Doc? = null; DocIo.run({ DocIo.load(Engine.get(page.activity).store, id) }) { d = it.getOrThrow() }; wait("page $id") { d != null }; return d!! }
    private fun said(t: Todo) = t.words.joinToString(" ") { it.text?.text ?: "?" }
    private fun find(d: Doc, w: String) = d.everyTodo().first { said(it).startsWith(w) }
    private fun hold(w: Pair<Float, Float>) { finger().down(w).also { idle(500) }.up(); idle(200) }

    /** Saves still under way are this test's own: the next one has other files under the same names. */
    @org.junit.After fun settled() { var over = false; DocIo.run({}) { over = true }; wait("the saves") { over } }

    private lateinit var home: String; private lateinit var garden: String; private lateinit var shed: String
    /** The opening page with one box; Garden with two run together on a line; Shed, tagged, with one ticked. */
    private fun notebook() {
        home = page.document.id
        garden = page.makeDoc("Garden"); page.openAt(garden); ready(garden); given("[] weed the beds [] water")
        shed = page.makeDoc("Shed"); page.openAt(shed); ready(shed); given("[] sweep [x] oil hinges"); page.addTags("tools"); idle(200)
        page.followBack(); ready(garden); page.followBack(); ready(home)
        given("[] ring Sam")
    }
    private fun gatherHere() {
        hold(onWord("ring")); press("gather"); idle(200); picture("gather-ask"); pressIn("gather them here")
        wait("the list") { boxes().size == 4 }; idle(300); assertEquals("the page stays where it is", 0f, page.scrolled)
    }

    @Test fun aBoxGathersTheRest() {
        notebook(); gatherHere(); picture("gather-list")
        assertEquals(setOf(null, garden, shed), boxes().map { it.doc }.toSet())
        assertEquals("only the sentence is in the document", 1, page.document.everyTodo().size)
        assertEquals(1, page.document.gathers().size)
        page.save(); assertEquals(1, saved(home).everyTodo().size)
        // what is gathered isn't this page's to select
        page.selectAll(); assertTrue(page.selection.none { it in spots.keys }); page.selection = emptySet()
        assertTrue(page.export(HonePage.Export.TEXT).readText().contains("weed the beds"))
    }

    @Test fun aTickReachesThePageItCameFrom() {
        notebook(); gatherHere()
        val water = find(saved(garden), "water").box.id
        tap(box(water)); idle(300)
        assertTrue(boxes().first { it.box == water }.checked); assertEquals("it stays till you come back", 4, boxes().size); picture("gather-ticked")
        val g = saved(garden); assertTrue(find(g, "water").checked); assertFalse(find(g, "weed").checked)
        page.undoLast(); idle(300)
        assertFalse(find(saved(garden), "water").checked); assertFalse(boxes().first { it.box == water }.checked)
        page.redoLast(); idle(300); assertTrue(find(saved(garden), "water").checked)
        // its own box, from the list and where it stands
        val sam = page.document.everyTodo().single().box.id
        tap(box(sam)); idle(300); assertTrue(page.document.everyTodo().single().checked)
        page.undoLast(); idle(300); assertFalse(page.document.everyTodo().single().checked); assertTrue("one step at a time", find(saved(garden), "water").checked)
        // back again: the ticked one is gone from it
        page.openAt(garden); ready(garden); assertTrue(find(page.document, "water").checked); picture("gather-source")
        page.followBack(); ready(home); wait("the list") { boxes().size == 3 }
    }

    @Test fun itsWordsGoToThePageAndBack() {
        notebook(); gatherHere()
        val sweep = find(saved(shed), "sweep").words[0].id
        tap(spot { it is Gathering.Spot.Go && it.word == sweep }); ready(shed)
        page.followBack(); ready(home); wait("the list again") { boxes().size == 4 }
        tap(spot { it is Gathering.Spot.Go && it.doc == garden && it.word == null }); ready(garden)
    }

    @Test fun theSentenceChangesWhatItGathers() {
        notebook(); gatherHere()
        fun sentence() = page.document.gathers().single().words.first().let { w -> page.shownWords.first { it.key == w.group.key }.box.let { onPage(it.centerX(), it.centerY()) } }
        tap(sentence()); idle(300); press("boxes"); idle(200); picture("gather-sentence"); pressIn("ticked boxes")
        wait("the ticked one") { boxes().size == 1 }; assertEquals(shed, boxes().single().doc)
        press("boxes"); press("boxes"); pressIn("all boxes"); wait("all of them") { boxes().size == 5 }
        press("pages"); wait("the tags") { find("pages tagged: tools") != null }; picture("gather-pages"); pressIn("pages tagged: tools")
        wait("the tagged") { boxes().size == 2 }; assertEquals("tools", page.document.gathers().single().spec.tag)
        page.undoLast(); wait("undone") { boxes().size == 5 }
        tap(sentence()); idle(300); if (find("take the list off") == null) { tap(sentence()); idle(300) }
        press("take the list off"); idle(300)
        assertTrue(page.document.gathers().isEmpty()); assertTrue(spots.isEmpty()); assertEquals(1, page.document.everyTodo().size)
    }

    @Test fun onAPageOfItsOwn() {
        notebook(); hold(onWord("ring")); press("gather"); idle(200); pressIn("gather them on a new page")
        wait("the new page") { page.document.id !in setOf(home, garden, shed) }; ready(); wait("the list") { boxes().size == 4 }
        assertEquals("Open to-dos", page.title()); picture("gather-apart")
        // writing goes under it, as a line of its own
        given("more words"); assertEquals(2, page.document.paragraphs.size); assertEquals(4, boxes().size)
        page.followBack(); ready(home)
    }

    @Test fun nothingToGather() {
        given("[] one"); hold(onWord("one")); press("gather"); idle(200); pressIn("gather them here"); wait("the list") { boxes().size == 1 }
        page.openGather = page.document.gathers().single().id; page.setGather(GatherSpec(GatherSpec.What.TICKED)); wait("nothing") { boxes().isEmpty() && spots.isNotEmpty() }
        picture("gather-nothing")
        hold(onWord("one")); assertNotNull(find("gather"))
        page.paragraphBreak(); given("plain"); hold(onWord("plain")); assertTrue(page.selection.isNotEmpty()); assertEquals("only a box gathers", null, find("gather"))
        hold(onWord("one")); assertNotNull("straight from one to the other", find("gather"))
    }

    @Test @Config(qualifiers = SIDEWAYS) fun atNight() { page.setNight(true); notebook(); gatherHere(); picture("gather-night") }

    /** Words in ink, not type: a zigzag for each, letters [xh] tall. */
    private fun written(vararg said: String, xh: Float) = said.mapIndexed { i, t ->
        val x0 = 100f + i * xh * 8
        val pts = (0..60).map { k -> InkPoint(x0 + k * xh / 10, 500f - (if (k / 3 % 2 == 0) k % 3 / 3f else 1 - k % 3 / 3f) * xh, 0.5f, 0f, 0f, k * 8L) }
        DocWord(Doc.newId(), listOf(InkStroke(pts, 0xff000000.toInt(), xh / 12)), emptyList(), LineMetrics(Line(0.0, 500.0), xh.toDouble(), 0.0, true), WordText(t, "en-US", 1.0, confirmed = true))
    }
    private fun keep(d: Doc) { var ok = false; DocIo.run({ DocIo.save(Engine.get(page.activity).store, d) }) { ok = it.isSuccess }; wait("it saved") { ok }; saved(d.id) }

    @Test fun handwritingComesAsInkInThisPagesSize() {
        home = page.document.id
        val id = page.makeDoc("Large hand"); keep(saved(id).copy(paragraphs = listOf(Paragraph(written("[]", "zig", "zag", xh = 90f)))))
        given("[] one"); hold(onWord("one")); press("gather"); idle(200); pressIn("gather them here"); wait("the list") { boxes().size == 2 }; idle(600)
        val b = page.shownWords.first { w -> (spots[w.key] as? Gathering.Spot.Go)?.let { it.doc == id && it.word != null } == true }.box
        assertTrue("${b.height()} by ${page.letterPx}", b.height() in 0.6f * page.letterPx..1.6f * page.letterPx); picture("gather-ink")
    }

    @Test fun boxesInAFreeBlockAndOnALockedLayer() {
        home = page.document.id
        val id = page.makeDoc("Board"); val ws = written("[]", "pin", xh = 40f)
        keep(saved(id).copy(boxes = listOf(DocBox(Doc.newId(), ws, 2.0, 2.0, 30.0))))
        given("[] one"); hold(onWord("one")); press("gather"); idle(200); pressIn("gather them here"); wait("the list") { boxes().size == 2 }; idle(300)
        tap(box(ws[0].id)); idle(300); assertTrue(saved(id).everyTodo().single().checked)
        // the tick shows, and comes off, where it stands
        page.openAt(id); ready(id); picture("gather-block"); tap(page.shownWords.first { it.key == ws[0].group.key }.box.let { onPage(it.centerX(), it.centerY()) }); idle(300)
        assertFalse(page.document.everyTodo().single().checked)
        page.lockLayer(page.document.layerOf(ws[0].id), true); idle(300); page.followBack(); ready(home); wait("the list") { boxes().size == 2 }; idle(300)
        tap(box(ws[0].id)); wait("it to be refused") { boxes().none { it.box == ws[0].id && it.checked } }; idle(200)
        assertFalse(saved(id).everyTodo().single().checked)
    }

    @Test fun onPaperToo() {
        notebook(); gatherHere(); page.setPaper(PageSetup()); idle(600)
        assertEquals(4, boxes().size); picture("gather-paper")
        assertTrue(page.export(HonePage.Export.SVG).length() > 1000)
    }

    @Test fun aCopiedListIsAList() {
        notebook(); gatherHere()
        page.selection = page.document.gathers().single().words.mapTo(HashSet()) { it.group.key }; page.copySelection(); page.selection = emptySet()
        page.openAt(shed); ready(shed); page.caretAtEnd(); page.pasteInk(); wait("the list there") { page.document.gathers().size == 1 && boxes().size == 4 }
        assertTrue(boxes().any { it.doc == home }); assertTrue(boxes().any { it.doc == null })
    }

    /** Boxes in the margin for marks gather like any other, and a mark over a gathered box ticks it. */
    @Test fun withTheMarginForMarks() {
        val x = page.settings.docXhDp * d
        fun line(vararg p: Pair<Float, Float>) { ink(*p.toList().zipWithNext().flatMap { (a, b) -> (0..6).map { onPage((a.first + (b.first - a.first) * it / 6) * x, (a.second + (b.second - a.second) * it / 6) * x) } }.toTypedArray()); idle(200) }
        assertEquals("on", page.get("marks-margin"))
        line(2f to 4.9f, 3.1f to 4.9f, 3.1f to 6f, 2f to 6f, 2f to 4.9f)
        ink(*(0..32).map { k -> onPage((6 + k * 0.1f) * x, (6 - Math.abs(Math.sin(Math.PI * k / 8)).toFloat()) * x) }.toTypedArray()); idle(9000)
        val mine = page.document.everyTodo().single().box
        page.selection = setOf(page.document.words.first { it.id == mine.id }.group.key); page.gatherLike(false)
        wait("the list") { boxes().size == 1 }; idle(500); picture("gather-margin")
        val row = page.shownWords.first { spots[it.key] is Gathering.Spot.Box }.box; val before = page.document
        val at = row.centerY() / x
        line(2f to at - 0.5f, 3f to at + 0.5f); line(3f to at - 0.5f, 2f to at + 0.5f); idle(9000); picture("gather-margin-mark")
        assertTrue(boxes().single().checked); assertTrue("the one it came from", page.document.everyTodo().single().checked)
        assertEquals("nothing else was written", before.words.size, page.document.words.size)
    }

    /** A list of the folder made while a file in it is being replaced can miss that file; asking for the page itself can't. */
    @Test fun aPageJustMadeIsAlwaysThere() {
        val shed = page.makeDoc("Shed")
        settled()
        val store = PageStore(org.robolectric.RuntimeEnvironment.getApplication().filesDir)
        val saving = Thread { val doc = store.loadDoc(shed); repeat(300) { store.saveDoc(doc) } }.apply { start() }
        while (saving.isAlive) assertTrue(DocIo.exists(store, shed))
        saving.join()
    }
}
