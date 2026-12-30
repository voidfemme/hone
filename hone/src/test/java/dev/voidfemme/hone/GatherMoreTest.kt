package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocMeta
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.Gather
import dev.voidfemme.hone.core.GatherSpec
import dev.voidfemme.hone.core.Line
import dev.voidfemme.hone.core.LineMetrics
import dev.voidfemme.hone.core.PageSetup
import dev.voidfemme.hone.core.Paragraph
import dev.voidfemme.hone.core.WordStyle
import dev.voidfemme.hone.core.WordText
import dev.voidfemme.hone.core.gathers
import dev.voidfemme.hone.core.headLines
import dev.voidfemme.hone.core.title
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Lists of headings, of links to a page and of the pages with a tag: made by pointing at one, followed, changed, and kept right. */
class GatherMoreTest : Drawers() {
    private val loading = HonePage::class.java.getDeclaredField("loading").apply { isAccessible = true }
    private fun ready(id: String) { wait("document $id") { loading.get(page) == null && page.document.id == id }; idle(400) }
    @Suppress("UNCHECKED_CAST")
    private val spots get() = HonePage::class.java.getDeclaredField("gathered").apply { isAccessible = true }.get(page) as Map<String, Gathering.Spot>
    private fun goes() = spots.values.filterIsInstance<Gathering.Spot.Go>().distinctBy { it.doc to it.word }
    /** What the lists on the page say, line by line, as anyone sent a copy would read it. */
    private fun told(): List<String> = page.export(HonePage.Export.TEXT).readText().split("\n\n").map { it.trim() }.filter { it.isNotEmpty() }
    private fun go(ok: (Gathering.Spot.Go) -> Boolean) = page.shownWords.first { w -> (spots[w.key] as? Gathering.Spot.Go)?.let(ok) == true }.box.let { onPage(it.centerX(), it.centerY()) }
    private fun hold(w: Pair<Float, Float>) { finger().down(w).also { idle(500) }.up(); idle(300) }
    private fun saved(id: String): Doc { var x: Doc? = null; DocIo.run({ DocIo.load(Engine.get(page.activity).store, id) }) { x = it.getOrThrow() }; wait("page $id") { x != null }; return x!! }
    private fun keep(x: Doc) { var ok = false; DocIo.run({ DocIo.save(Engine.get(page.activity).store, x) }) { ok = it.isSuccess }; wait("it saved") { ok }; saved(x.id) }
    private fun list() = page.document.gathers().single()
    private fun sentence() = list().words.joinToString(" ") { it.text?.text ?: "?" }
    private fun tapSentence() { val k = list().words.first().group.key; tap(page.shownWords.first { it.key == k }.box.let { onPage(it.centerX(), it.centerY()) }); idle(300) }
    private fun line(text: String, level: Int = 0) { if (words.isNotEmpty()) { page.caretAtEnd(); page.paragraphBreak() }; val n = words.size; given(text); if (level > 0) { page.heading(setOf(words[n].id), level); idle(300) } }
    private fun link(word: String, to: String) { page.setLink(setOf(words.first { it.text?.text == word }.id), WordStyle.docLink(to)); idle(200) }
    @org.junit.After fun settled() { var over = false; DocIo.run({}) { over = true }; wait("the saves") { over } }

    private lateinit var home: String; private lateinit var garden: String; private lateinit var shed: String
    /** Home, with a heading, links to Garden; so does Shed, twice. Garden and Shed have headings, and are tagged. */
    private fun notebook() {
        home = page.document.id
        garden = page.makeDoc("Garden"); shed = page.makeDoc("Shed")
        page.openAt(garden); ready(garden); line("Beds", 1); line("the north one is dry"); line("Roses", 2); page.addTags("outside"); idle(200)
        page.openAt(shed); ready(shed); line("Tools", 1); line("rakes are for the garden only"); line("[] bring moss inside"); link("garden", garden); link("moss", garden); page.addTags("outside, wood"); idle(200)
        page.followBack(); ready(garden); page.followBack(); ready(home)
        line("Plans", 1); line("see garden first"); link("garden", garden); page.caretAtEnd()
    }
    private fun still() = assertEquals("the page stays where it is", 0f, page.scrolled, 1f)

    @Test fun aHeadingMakesATableOfContents() {
        home = page.document.id
        line("Year", 1); line("Spring", 2); line("sow peas"); line("Autumn", 2)
        hold(onWord("Year")); press("gather"); idle(200); picture("gather-heading-ask"); pressIn("gather this page's headings here")
        wait("the list") { goes().size == 3 }; idle(300); still(); picture("gather-contents")
        assertEquals("Headings from this page", sentence())
        assertEquals("right under the heading pointed at, and not one itself", listOf("Year", "Headings from this page", "Year", "Spring", "Autumn", "Spring", "sow peas", "Autumn"), told())
        assertEquals("nothing but the sentence is kept", 5, page.document.paragraphs.size)
        // one more, written after them
        line("Winter", 2); wait("the new one") { goes().size == 4 }
        assertEquals(listOf("Year", "Spring", "Autumn", "Winter"), told().subList(2, 6))
        // renamed, made plain, undone
        page.heading(setOf(words.first { it.text?.text == "Spring" }.id), 0); wait("one less") { goes().size == 3 }
        page.undoLast(); wait("it back") { goes().size == 4 }
        // only the large ones
        tapSentence(); press("headings"); idle(200); picture("gather-heading-sizes"); pressIn("large headings"); wait("the large ones") { goes().size == 1 }
        assertEquals("Large headings from this page", sentence()); page.undoLast(); wait("undone") { goes().size == 4 }
        press("order"); idle(200)
        repeat(30) { line("line$it") }; line("End", 1); idle(400)
        page.scrollTo(0f); idle(300); val end = words.last().id
        tap(go { it.word == end }); idle(300); assertTrue("it went to it", page.scrolled > 300); assertTrue(onWord("End").second in 0f..page.viewHeight.toFloat() + 100)
        assertEquals(home, page.document.id)
    }

    /** Far down the page, a heading written makes the list above longer; what you are looking at stays. */
    @Test fun writingAHeadingBelowKeepsThePageStill() {
        line("Year", 1); repeat(45) { line("line$it") }
        page.gather(GatherSpec(GatherSpec.What.HEADINGS, GatherSpec.From.HERE), words[0].id); wait("the list") { goes().size == 1 }; idle(300)
        page.showWord(words.first { it.text?.text == "line40" }.id); idle(300); assertTrue(page.scrolled > 100)
        val before = onWord("line44").second
        page.heading(setOf(words.first { it.text?.text == "line42" }.id), 1); wait("one more") { goes().size == 2 }; idle(500)
        assertEquals(before, onWord("line44").second, 3f)
    }

    @Test fun headingsOfEveryPage() {
        notebook(); hold(onWord("Plans")); press("gather"); idle(200); pressIn("gather every page's headings here")
        wait("the list") { goes().any { it.doc == shed } }; idle(300); still(); picture("gather-headings")
        assertEquals("Headings from every page, sorted by name", sentence())
        assertEquals(listOf("This page", "Plans", "Garden", "Beds", "Roses", "Shed", "Tools"), told().subList(2, 9))
        val roses = saved(garden).headLines().first { it.text == "Roses" }.go
        tap(go { it.word == roses }); ready(garden); idle(600); assertTrue(page.document.words.any { it.id == roses })
        // this page changes, and the list with it
        line("Compost", 1); page.followBack(); ready(home); wait("the new one") { goes().count { it.doc == garden && it.word != null } == 3 }
        idle(300); still(); tapSentence(); press("pages"); wait("the tags") { find("pages tagged: wood") != null }; pressIn("pages tagged: wood")
        wait("only the tagged") { goes().none { it.doc == garden } && goes().any { it.doc == shed } }; assertEquals("Headings from pages tagged wood, sorted by name", sentence())
        pressIn("this page"); wait("this page's") { goes().all { it.doc == null } && goes().size == 1 }
    }

    @Test fun aLinkedWordGathersTheLinksToWhereItLeads() {
        notebook(); hold(onWord("garden")); press("gather"); idle(200); picture("gather-link-ask"); pressIn("gather links to it here")
        wait("the list") { goes().any { it.doc == shed } }; idle(300); still(); picture("gather-links")
        assertEquals("Links to Garden, sorted by name", sentence()); assertEquals(garden, list().spec.target)
        assertEquals("a box that can't be ticked isn't shown", listOf("This page", "see garden first", "Shed", "rakes are for the garden only", "bring moss inside"), told().subList(3, 8))
        val moss = saved(shed).words.first { it.text?.text == "moss" }.id
        tap(go { it.word == moss }); ready(shed); idle(600)
        // a link gone, and one more elsewhere
        page.setLink(setOf(moss), null); idle(200); page.followBack(); ready(home); wait("the change") { goes().none { it.word == moss } && goes().any { it.doc == shed } }
        // the page is renamed, from the map
        page.rename(garden, "Allotment") {}; wait("the note") { told().any { it.startsWith("It is called “Allotment” now") } }; idle(300); picture("gather-link-renamed")
        tapSentence(); press("links"); wait("the pages") { find("links to: Allotment") != null }; idle(200); picture("gather-link-keys"); pressIn("links to: Allotment")
        wait("the new name") { sentence() == "Links to Allotment, sorted by name" }; idle(300); assertFalse(told().any { it.contains("now.") })
        pressIn("links to: this page"); wait("links to this page") { sentence() == "Links to this page, sorted by name" }; wait("nothing") { told().any { it == "No other page links here yet." } }
        page.undoLast(); wait("undone") { list().spec.target == garden }; wait("found") { goes().any { it.doc == shed } }
        // and deleted
        page.deleteDoc(garden); wait("that is said") { told().any { it == "That page isn't there any more." } }; idle(300)
        assertTrue("what still leads there is shown", goes().any { it.doc == shed }); picture("gather-link-gone")
        page.restoreDoc(garden); wait("it is back") { told().none { it == "That page isn't there any more." } }
    }

    @Test fun whatLinksHereIsGatheredFromThePageDrawer() {
        notebook(); page.openAt(garden); ready(garden)
        press("page"); idle(300); press("headings"); wait("the links") { find("gather what links here") != null }; idle(200); picture("gather-here-drawer"); pressIn("gather what links here")
        wait("the list") { goes().map { it.doc }.toSet() == setOf(home, shed) }; idle(300); assertNull("the drawer is in", drawer)
        assertEquals("Links to this page, sorted by name", sentence()); assertNull(list().spec.target); picture("gather-here")
        val word = saved(home).words.first { it.text?.text == "garden" }.id; tap(go { it.word == word }); ready(home)
        // the map has it too, for the page that is open
        page.openAt(garden); ready(garden); press("map"); wait("the map's") { find("gather what links here") != null }
    }

    @Test fun aTagGathersItsPages() {
        notebook()
        val hand = page.makeDoc(""); keep(saved(hand).copy(meta = DocMeta(tags = listOf("outside")), paragraphs = listOf(Paragraph(written("zig", "zag", xh = 90f)))))
        page.addTags("outside"); idle(300)
        press("page"); idle(300); press("title, tags"); idle(300); picture("gather-tag-drawer"); pressIn("gather the pages tagged: outside")
        wait("the list") { goes().map { it.doc }.toSet() == setOf(garden, shed, hand) }; idle(500); still(); picture("gather-tagged")
        assertEquals("Pages tagged outside, sorted by name", sentence())
        assertEquals(listOf("Garden", "Shed", "zig zag"), told().takeLast(3))
        val ink = page.shownWords.first { w -> (spots[w.key] as? Gathering.Spot.Go)?.doc == hand }.box
        assertTrue("in ink, as big as the rest: ${ink.height()}", ink.height() in 0.6f * page.letterPx..1.6f * page.letterPx)
        tapSentence(); press("order"); idle(200); pressIn("by latest change"); wait("by change") { sentence() == "Pages tagged outside, sorted by latest change" }; wait("the list again") { goes().size == 3 }
        press("pages"); wait("the tags") { find("pages tagged: wood") != null }; assertNull("a page isn't looked for on itself", find("this page")); picture("gather-tag-keys"); pressIn("pages tagged: wood")
        wait("the other tag") { goes().map { it.doc } == listOf(shed) }
        tapSentence(); assertNull(find("pages tagged: wood"))
        tap(go { it.doc == shed }); ready(shed); page.removeTag(page.tags().first { it.label == "wood" }); idle(200)
        page.followBack(); ready(home); wait("nothing") { told().any { it == "No other page has this tag." } }
    }

    @Test fun aWordThatIsATagAndALinkOffersBoth() {
        notebook(); line("outside is garden"); link("outside", shed); var known = false; page.briefs { known = true }; wait("the tags") { known }
        hold(onWord("outside")); press("gather"); idle(200); picture("gather-both")
        assertNotNull(find("gather links to it here")); pressIn("gather the pages tagged outside on a new page")
        wait("the new page") { page.document.id !in setOf(home, garden, shed) }; ready(page.document.id); wait("the list") { goes().map { it.doc }.toSet() == setOf(garden, shed) }
        assertEquals("Tagged outside", page.title())
    }

    @Test fun listsDontGatherLists() {
        notebook()
        val index = page.makeDoc("Index"); page.openAt(index); ready(index); line("All of it", 1)
        for (s in listOf(GatherSpec(GatherSpec.What.HEADINGS), GatherSpec(GatherSpec.What.LINKS, target = garden))) { page.gather(s, null); wait("list ${s.what}") { page.document.gathers().any { it.spec == s } } }
        wait("both") { goes().any { it.doc == home } }; idle(300); picture("gather-two")
        page.followBack(); ready(home); page.gather(GatherSpec(GatherSpec.What.HEADINGS), null); wait("the list") { goes().any { it.doc == index } }; idle(300)
        assertEquals("its own heading, and none it had gathered", 1, goes().count { it.doc == index && it.word != null })
        page.openGather = list().id; page.setGather(GatherSpec(GatherSpec.What.LINKS, target = garden)); wait("links") { told().any { it == "bring moss inside" } }
        assertTrue("shown links aren't links", goes().none { it.doc == index })
        // from one list's keys to another's, of another kind
        page.openAt(index); ready(index); wait("both") { goes().any { it.doc == home && it.word != null } }
        fun tapOn(l: Int) { val k = page.document.gathers()[l].words.first().group.key; page.showWord(page.document.gathers()[l].id); idle(300); tap(page.shownWords.first { it.key == k }.box.let { onPage(it.centerX(), it.centerY()) }); idle(400) }
        tapOn(0); assertNotNull(find("headings")); tapOn(1); assertNotNull(find("links")); assertNull(find("headings"))
    }

    @Test fun aSpecThisHoneCantReadStaysAsWords() {
        home = page.document.id
        val ws = written("Clocks", "from", "every", "page", xh = 40f).map { w -> w.copy(main = w.main.map { it.withPoints(it.points, it.tags + (Gather.TAG to "CLOCKS:7|EVERY|NAME|")) }) }
        val id = page.makeDoc("Later"); keep(saved(id).copy(paragraphs = listOf(Paragraph(ws)))); page.openAt(id); ready(id)
        assertTrue(spots.isEmpty()); assertTrue(told().single() == "Clocks from every page"); hold(onWord("Clocks")); assertNull(find("gather")); page.selection = emptySet()
        line("more"); idle(300); page.save(); assertEquals("CLOCKS:7|EVERY|NAME|", saved(id).words[0].main[0].tags[Gather.TAG])
        page.followBack(); ready(home)
    }

    @Test fun onPaperCopiedAndTakenOff() {
        notebook(); page.gather(GatherSpec(GatherSpec.What.LINKS, target = garden), words[0].id); wait("the list") { goes().any { it.doc == shed } }
        page.setPaper(PageSetup()); idle(600); assertTrue(goes().any { it.doc == shed }); picture("gather-links-paper")
        val md = page.export(HonePage.Export.MARKDOWN).readText(); assertTrue(md, md.contains("rakes are for the")); assertFalse(md, md.contains("# Shed"))
        assertTrue(page.export(HonePage.Export.SVG).length() > 1000)
        page.selection = list().words.mapTo(HashSet()) { it.group.key }; page.copySelection(); page.selection = emptySet()
        page.openAt(shed); ready(shed); page.caretAtEnd(); page.pasteInk(); wait("the list there") { page.document.gathers().size == 1 && goes().any { it.doc == home } }
        assertEquals("Garden", list().said); tapSentence(); press("take the list off"); idle(300); assertTrue(spots.isEmpty()); page.undoLast(); wait("it back") { goes().any { it.doc == home } }
    }

    /** Back on a page you had scrolled, with a list above: you are where you were, though the list fills only after. */
    @Test fun comingBackIsWhereYouWere() {
        notebook(); page.gather(GatherSpec(GatherSpec.What.HEADINGS), words[0].id); wait("the list") { goes().any { it.doc == shed } }
        repeat(40) { line("line$it") }; page.showWord(words.first { it.text?.text == "line20" }.id); idle(400)
        val at = page.scrolled; val y = onWord("line20").second; assertTrue(at > 300)
        page.openAt(garden); ready(garden); page.followBack(); ready(home); wait("the list") { goes().any { it.doc == shed } }; idle(400)
        assertEquals(at, page.scrolled, 2f); assertEquals(y, onWord("line20").second, 2f)
    }

    /** Tags and lines not read yet are owned up to. */
    @Test fun whatIsntReadIsSaid() {
        home = page.document.id; given("one")
        val a = page.makeDoc("A"); keep(saved(a).copy(meta = DocMeta("A", head = written("x", xh = 40f).map { it.copy(text = null) }), paragraphs = listOf(Paragraph(written("y", "z", xh = 40f).map { it.copy(text = null) }))))
        page.gather(GatherSpec(GatherSpec.What.PAGES, GatherSpec.From.TAGGED, "wet"), null); wait("said") { told().any { it == "1 page has a tag that isn't read yet" } }
        page.openGather = list().id; page.setGather(GatherSpec(GatherSpec.What.HEADINGS)); wait("lines too") { told().any { it == "1 page has lines that aren't read yet" } }; assertTrue(told().contains("No headings found."))
    }

    /** Only the pages that changed are read again. */
    @Test fun manyPagesStayQuick() {
        home = page.document.id; line("Top", 1)
        val ids = (0 until 150).map { n -> page.makeDoc("Page $n").also { id -> val ws = written("Part", "$n", xh = 40f); keep(Doc.empty(id).copy(meta = DocMeta("Page $n"), paragraphs = listOf(Paragraph(ws.mapIndexed { i, w -> if (i == 0) w.copy(style = WordStyle(heading = 1)) else w })))) } }
        page.gather(GatherSpec(GatherSpec.What.HEADINGS), null); wait("all of them") { goes().count { it.word != null } == 151 }
        val f = Gathering::class.java.getDeclaredField("read").apply { isAccessible = true }
        val g = HonePage::class.java.declaredMethods.first { it.name == "getGathering" }.apply { isAccessible = true }.invoke(page)
        @Suppress("UNCHECKED_CAST") fun read() = HashMap(f.get(g) as Map<Pair<String, String>, Pair<Long, List<Any>>>)
        val before = read(); assertEquals(150, before.size)
        page.openAt(ids[7]); ready(ids[7]); line("More", 1); page.followBack(); ready(home); wait("the change") { goes().count { it.word != null } == 152 }
        val after = read(); assertEquals(listOf(ids[7]), after.keys.map { it.first }.filter { id -> after.entries.first { it.key.first == id }.value.second !== before.entries.first { it.key.first == id }.value.second })
    }

    @Test @Config(qualifiers = SIDEWAYS) fun atNight() {
        page.setNight(true); notebook(); page.gather(GatherSpec(GatherSpec.What.LINKS, target = garden), words[0].id); wait("the list") { goes().any { it.doc == shed } }; idle(300); picture("gather-links-night")
        tapSentence(); press("links"); idle(300); picture("gather-links-night-keys"); pressIn("links to: this page"); idle(300)
        page.gather(GatherSpec(GatherSpec.What.HEADINGS), null); wait("headings") { goes().size > 4 }; idle(300); picture("gather-headings-night")
    }

    private fun written(vararg said: String, xh: Float) = said.mapIndexed { i, t ->
        val x0 = 100f + i * xh * 8
        val pts = (0..60).map { k -> InkPoint(x0 + k * xh / 10, 500f - (if (k / 3 % 2 == 0) k % 3 / 3f else 1 - k % 3 / 3f) * xh, 0.5f, 0f, 0f, k * 8L) }
        DocWord(Doc.newId(), listOf(InkStroke(pts, 0xff000000.toInt(), xh / 12)), emptyList(), LineMetrics(Line(0.0, 500.0), xh.toDouble(), 0.0, true), WordText(t, "en-US", 1.0, confirmed = true))
    }
}
