package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gathered lists: the to-dos there are, a list's sentence, and what is laid out under it. */
class GatherTest {
    private var at = 0
    private fun word(t: String?, tags: Map<String, String> = emptyMap()): DocWord {
        val n = at++
        val st = Fake.word(listOf("help", "nail", "hug", "mile")[n % 4], Fake.Style(originX = 100.0 + 260.0 * n, baseY = 300.0, xh = 40.0, seed = n + 1)).strokes
        val w = Doc.capture(st).single() as DocWord
        return w.copy(text = t?.let { WordText(it, "en-US", 0.0) }, main = w.main.map { it.withPoints(it.points, it.tags + tags) })
    }
    private fun line(s: String) = Paragraph(s.split(' ').map { word(it) })
    private fun page(vararg s: String) = Doc.empty("d").copy(paragraphs = s.map { line(it) })
    private fun said(t: Todo) = t.words.joinToString(" ") { it.text?.text ?: "?" }
    private fun sentence(spec: GatherSpec) = spec.sentence().split(' ').map { word(it, mapOf(Gather.TAG to spec.write())) }

    @Test fun boxesRunTogetherAreEachCounted() {
        val d = page("[] milk [x] eggs and flour [ ] bread", "just words", "Meeting notes [] ring Sam [] book it", "see (v) in the list")
        assertEquals(listOf("milk", "eggs and flour", "bread", "ring Sam", "book it"), d.everyTodo().map(::said))
        assertEquals(listOf(false, true, false, false, false), d.everyTodo().map { it.checked })
        assertEquals("only one starting a line can be ticked where it stands", listOf("milk"), d.todos().map(::said))
    }

    @Test fun boxesInTablesAndFreeBlocksCount() {
        val block = listOf("[]", "water", "plants").map { word(it) }
        val cells = listOf(listOf(word("[]"), word("soil")), listOf(word("plain")))
        val lines = Fake.word("hug", Fake.Style(originX = 0.0, baseY = 900.0, xh = 40.0, seed = 77)).strokes
        val table = DocTable(Doc.newId(), lines, TableGrid(listOf(0.0, 300.0, 600.0), listOf(0.0, 100.0)), cells, 40.0)
        val d = page("[] milk").let { it.copy(paragraphs = it.paragraphs + Paragraph(listOf(table)), boxes = listOf(DocBox(Doc.newId(), block, 1.0, 1.0, 10.0))) }
        assertEquals(listOf("milk", "soil", "water plants"), d.todos().map(::said))
        val t = d.ticked(cells[0][0].id, true).ticked(block[0].id, true)
        assertEquals(listOf(false, true, true), t.todos().map { it.checked })
        // the words of a ticked one are drawn faint there too
        val flow = t.toBoxes().single().items.map { (it as FlowItem.Word).look.muted }
        assertEquals(listOf(false, true, true), flow)
    }

    @Test fun tickingOneInTheMiddleGivesItItsLine() {
        val d = page("Meeting notes [] ring Sam [] book it")
        val t = d.ticked(d.everyTodo()[0].box.id, true)
        assertEquals(listOf("Meeting notes", "[] ring Sam", "[] book it"), t.paragraphs.map { p -> p.items.joinToString(" ") { (it as DocWord).text!!.text!! } })
        assertEquals(listOf(true, false), t.todos().map { it.checked })
        assertSame("nothing by that name", d, d.ticked(1L, true))
    }

    @Test fun aSentenceSaysWhatItAsksFor() {
        val s = GatherSpec(GatherSpec.What.TICKED, GatherSpec.From.TAGGED, "home | garden", GatherSpec.Order.LATEST)
        assertEquals(s, GatherSpec.read(s.write())); assertEquals(GatherSpec(), GatherSpec.read(GatherSpec().write()))
        assertNull(GatherSpec.read("OPEN|NOWHERE|NAME|")); assertNull(GatherSpec.read(null))
        assertEquals("Open boxes from every page, sorted by name", GatherSpec().sentence())
        assertEquals(GatherSpec().sentence().split(' ').size, GatherSpec().marks().size)
        assertEquals("Open boxes from this page", GatherSpec(from = GatherSpec.From.HERE).sentence())
        assertTrue(GatherSpec().wants(false)); assertFalse(GatherSpec().wants(true)); assertTrue(GatherSpec(GatherSpec.What.ALL).wants(true))
    }

    @Test fun theSentenceGoesAfterTheRunAndStaysApart() {
        val d = page("shopping", "[] milk", "[] eggs", "after")
        val g = d.withGather(sentence(GatherSpec()), d.todos()[0].box.id)
        assertEquals(3, g.paragraphs.indexOfFirst { Gather.of(it) != null })
        val list = g.gathers().single(); assertEquals(GatherSpec(), list.spec)
        // written straight after the sentence: a line of its own, below the list
        val more = word("more"); val w = g.insert(Where.After(list.words.last().id), listOf(more)).gathersApart()
        assertEquals(4, w.position(more.id)!!.first); assertEquals(0, w.position(more.id)!!.second)
        assertSame(w, w.gathersApart()); assertSame(d, d.gathersApart())
        assertEquals("the to-dos stay when the sentence goes", 2, g.remove(list.ids).todos().size)
        assertTrue(g.remove(list.ids).gathers().isEmpty())
    }

    @Test fun whatItFoundIsLaidOutUnderIt() {
        val d = page("shopping").let { it.withGather(sentence(GatherSpec()), null) }.let { it.copy(paragraphs = it.paragraphs + line("after")) }
        val found = listOf(line("Garden"), line("[] weed"))
        val v = d.withGathered(mapOf(d.gathers().single().id to found))
        assertEquals(5, v.paragraphs.size); assertEquals(found[1].items, v.paragraphs[3].items)
        assertEquals(3, d.paragraphs.size)
        assertSame(d, d.withGathered(emptyMap()))
    }

    @Test fun unreadLinesAreCounted() {
        val d = Doc.empty("d").copy(paragraphs = listOf(Paragraph(listOf(word(null), word("a"))), line("b c")))
        assertEquals(1, d.unreadStarts())
    }
}
