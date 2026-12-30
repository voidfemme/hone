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

    @Test fun sentencesAlreadyOnPagesReadTheSame() {
        for (w in GatherSpec.What.entries.filter { it.boxes }) for (f in GatherSpec.From.entries) for (o in GatherSpec.Order.entries)
            assertEquals(GatherSpec(w, f, "a|b:c", o), GatherSpec.read("${w.name}|${f.name}|${o.name}|a|b:c"))
        assertEquals("OPEN|EVERY|NAME|", GatherSpec().write())
        assertEquals("Ticked boxes from pages tagged home, sorted by latest change", GatherSpec.read("TICKED|TAGGED|LATEST|home")!!.sentence())
    }

    @Test fun headingsLinksAndPagesSayWhatTheyAskFor() {
        val w = GatherSpec.What.entries; val seen = HashSet<String>()
        for (x in w) for (f in x.froms) for (o in GatherSpec.Order.entries) for (l in if (x == GatherSpec.What.HEADINGS) 0..3 else 0..0) for (t in if (x == GatherSpec.What.LINKS) listOf(null, "doc-000012") else listOf(null)) {
            val s = GatherSpec(x, f, if (f == GatherSpec.From.TAGGED) "home garden" else null, o, l, t)
            assertEquals(s, GatherSpec.read(s.write())); assertTrue(seen.add(s.write()))
            assertEquals(s.sentence("My garden").split(' ').size, s.marks("My garden").size); assertTrue(s.marks("My garden").any { it })
        }
        fun say(s: String, title: String? = null) = GatherSpec.read(s)!!.sentence(title)
        assertEquals("Headings from every page, sorted by name", say("HEADINGS|EVERY|NAME|"))
        assertEquals("Large headings from this page", say("HEADINGS:1|HERE|NAME|"))
        assertEquals("Pages tagged garden, sorted by latest change", say("PAGES|TAGGED|LATEST|garden"))
        assertEquals("Every page, sorted by name", say("PAGES|EVERY|NAME|"))
        assertEquals("Pages this one links to, sorted by name", say("PAGES|LINKED|NAME|"))
        assertEquals("Links to Garden, sorted by name", say("LINKS:doc-000012|EVERY|NAME|", "Garden"))
        assertEquals("Links to this page from pages tagged x, sorted by name", say("LINKS|TAGGED|NAME|x"))
        assertEquals("Links to a page that is gone, sorted by name", say("LINKS:doc-000012|EVERY|NAME|"))
        assertTrue(GatherSpec(GatherSpec.What.HEADINGS, level = 3).takes(4)); assertFalse(GatherSpec(GatherSpec.What.HEADINGS, level = 2).takes(3))
    }

    @Test fun whatALaterHoneAsksIsLeftAlone() {
        for (s in listOf("CLOCKS|EVERY|NAME|", "HEADINGS:9|EVERY|NAME|", "HEADINGS:x|EVERY|NAME|", "HEADINGS:|EVERY|NAME|", "OPEN:2|EVERY|NAME|", "PAGES|HERE|NAME|", "LINKS|HERE|NAME|", "LINKS:|EVERY|NAME|", "", "|||", "OPEN"))
            assertNull(s, GatherSpec.read(s))
        val ws = "Clocks from every page".split(' ').map { word(it, mapOf(Gather.TAG to "CLOCKS|EVERY|NAME|")) }
        val d = page("before").let { it.copy(paragraphs = it.paragraphs + Paragraph(ws)) }
        assertTrue(d.gathers().isEmpty()); assertSame(d, d.gathersApart()); assertTrue(d.headLines().isEmpty())
        assertTrue(d.toPlainText().endsWith("Clocks from every page"))
    }

    private fun DocWord.to(id: String) = copy(style = WordStyle(link = WordStyle.docLink(id)))
    private fun words(ws: List<DocWord>) = ws.joinToString(" ") { it.text?.text ?: "?" }

    @Test fun headingsWithoutTheirMarks() {
        val d = page("# Beds", "just words", "## North wall", "#Sheds here").let { d -> d.withHeading(d.paragraphs[1], 3) }.withGather(sentence(GatherSpec(GatherSpec.What.HEADINGS)), null)
            .let { d -> d.withHeading(d.paragraphs.last(), 1) }
        assertEquals("the list's own sentence isn't one, whatever it is set as", listOf("Beds" to 1, "just words" to 3, "North wall" to 2, "#Sheds here" to 1), d.headLines().map { words(it.words) to it.level })
        assertEquals("#Sheds", (d.find(d.headLines().last().go) as DocWord).text?.text)
    }

    @Test fun aLinkComesWithTheLineAroundIt() {
        val long = (1..40).map { word("w$it") }.toMutableList(); long[20] = long[20].to("g"); long[22] = long[22].to("g"); long[39] = long[39].to("g")
        val todo = listOf(word("[]"), word("ask"), word("Sam").to("g"), word("today"))
        val cell = listOf(word("in"), word("table").to("g")); val rules = Fake.word("hug", Fake.Style(originX = 0.0, baseY = 900.0, xh = 40.0, seed = 77)).strokes
        val table = DocTable(Doc.newId(), rules, TableGrid(listOf(0.0, 300.0), listOf(0.0, 100.0)), listOf(cell), 40.0)
        val fig = DocFigure(Doc.newId(), rules, link = WordStyle.docLink("g"))
        val d = Doc.empty("d").copy(paragraphs = listOf(Paragraph(long), Paragraph(todo), Paragraph(listOf(word("other").to("h"))), Paragraph(listOf(table))),
            boxes = listOf(DocBox(Doc.newId(), listOf(word("free").to("g")), 1.0, 1.0, 10.0), DocBox(Doc.newId(), listOf(fig), 1.0, 5.0, 10.0)))
        val l = d.linkLines("g")
        assertEquals(listOf((16..29).joinToString(" ") { "w$it" }, (30..40).joinToString(" ") { "w$it" }, "ask Sam today", "in table", "free", ""), l.map { words(it.words) })
        assertEquals(listOf(true to true, true to false, false to false), l.take(3).map { it.before to it.after })
        assertEquals(listOf(long[20].id, long[39].id, todo[2].id, cell[1].id), l.take(4).map { it.go }); assertEquals(fig.id, l.last().go)
        assertTrue(d.linkLines("nowhere").isEmpty())
    }

    @Test fun whatAPageTakesItsNameFrom() {
        assertEquals("Beds", words(page("some words", "# Beds").titleWords())); assertEquals("a b c d e f", words(page("a b c d e f g").titleWords()))
        assertTrue("typed", page("# Beds").let { it.copy(meta = DocMeta(title = "Garden")) }.titleWords().isEmpty())
        assertTrue(Doc.empty("d").titleWords().isEmpty()); assertTrue(Doc.empty("d").withGather(sentence(GatherSpec()), null).titleWords().isEmpty())
        assertEquals(1, page("a").let { it.copy(meta = DocMeta(head = listOf(word(null), word("wet")))) }.unreadTags())
    }

    @Test fun theSentenceGoesRightUnderAHeading() {
        val d = page("# Shopping", "[] milk", "[] eggs"); val h = d.headLines().single()
        assertEquals(1, d.withGather(sentence(GatherSpec(GatherSpec.What.HEADINGS, GatherSpec.From.HERE)), h.go).paragraphs.indexOfFirst { Gather.of(it) != null })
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
