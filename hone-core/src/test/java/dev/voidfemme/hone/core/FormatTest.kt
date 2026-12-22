package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatTest {

    /** Each inner list a paragraph; words labelled with what the test wrote. */
    private fun doc(paragraphs: List<List<String>>): Doc {
        val out = ArrayList<InkStroke>()
        var k = 0
        paragraphs.forEachIndexed { li, ws ->
            var x = 100.0
            ws.forEachIndexed { wi, _ ->
                // ink the fake writer can make; the label is what counts
                val ink = FAKES[k++ % FAKES.size]
                out.addAll(Fake.word(ink, Fake.Style(originX = x, baseY = 300.0 + li * 120.0, xh = 40.0, seed = li * 10 + wi)).strokes)
                x += Fake.normalized(ink).first.maxOf { it.x } * 40.0 + 50.0
            }
        }
        val labels = paragraphs.flatten().iterator()
        val items = Doc.capture(out).map { if (it is DocWord) it.copy(text = WordText(labels.next(), "en-US", 0.0, confirmed = true)) else it }
        var d = Doc.empty("d").insert(Where.End, items)
        // a paragraph per inner list
        var n = 0
        for (ws in paragraphs.dropLast(1)) { n += ws.size; d = d.breakBefore(d.words[n].id) }
        return d
    }

    private val FAKES = listOf("help", "gully", "phylum", "glyph", "hymn", "yelp", "hill", "gap", "lully", "mule")

    private fun place(d: Doc, width: Double = 2000.0): FlowResult {
        val shown = HashMap<Long, InkStroke>()
        for (w in d.words) w.group.strokes.forEach { shown[it.id] = it }
        val usual = d.words.map { it.metrics.xHeight }.sorted().let { it[it.size / 2] }
        return Flow.place(d.toFlow(), shown, d.rawFrames(), FlowSettings(width = width, xHeight = 30.0), usual, 1.2)
    }

    private fun ids(d: Doc, vararg i: Int) = i.map { d.words[it].id }.toSet()

    @Test fun aHashWordMakesAHeadingAndIsNotShown() {
        val d = doc(listOf(listOf("#", "Title", "here"), listOf("body", "text"), listOf("#", "#", "Sub")))
        val hs = d.headings()
        assertEquals(listOf(1 to "Title here", 2 to "Sub"), hs.map { it.level to it.text })
        assertEquals("the heading's first word you can see", d.words[1].id, hs[0].first.id)
        val r = place(d)
        val shown = r.placed.map { it.key }.toSet()
        assertFalse(d.words[0].group.key in shown)
        assertFalse(d.words[5].group.key in shown)
        assertFalse(d.words[6].group.key in shown)
        assertTrue(d.words[1].group.key in shown)
        // bigger than the body text, and with a band behind it
        fun height(i: Int) = r.placed.first { it.key == d.words[i].group.key }.box.height
        assertTrue(height(1) > 1.3 * height(3))
        assertEquals(2, r.strokes.count { it.tags[Tags.DECO] == Deco.BAND })
        assertTrue(r.strokes.filter { it.tags[Tags.DECO] == Deco.BAND }.all { it.tags[Deco.LEVEL] != null })
    }

    @Test fun notAHeadingShowsTheHashAgain() {
        var d = doc(listOf(listOf("#", "Title"), listOf("body")))
        d = d.styled(ids(d, 0)) { it.copy(notHeading = true) }
        assertTrue(d.headings().none { it.text == "Title" })
        assertTrue(d.words[0].group.key in place(d).placed.map { it.key })
    }

    @Test fun aHeadingSetDirectly() {
        var d = doc(listOf(listOf("Plain", "title"), listOf("body", "words", "go", "on")))
        d = d.styled(ids(d, 0)) { it.copy(heading = 2) }
        assertEquals(listOf(2 to "Plain title"), d.headings().map { it.level to it.text })
        assertEquals("## Plain title", d.toMarkdown().lines().first())
    }

    @Test fun boldItalicUnderlineAndColourAreDrawn() {
        var d = doc(listOf(listOf("one", "two", "three", "four", "five")))
        val plain = place(d)
        d = d.styled(ids(d, 0)) { it.copy(bold = true) }
        d = d.styled(ids(d, 1)) { it.copy(italic = true) }
        d = d.styled(ids(d, 2, 3)) { it.copy(underline = true, ink = 0xffcc0000.toInt()) }
        d = d.styled(ids(d, 4)) { it.copy(highlight = 0x66ffff00) }
        val r = place(d)
        fun strokesOf(i: Int, res: FlowResult) = d.words[i].group.strokes.map { s -> res.strokes.first { it.id == s.id } }
        assertTrue(strokesOf(0, r).zip(strokesOf(0, plain)).all { (a, b) -> a.width > b.width * 1.5 })
        // italic: the tops lean right of where they were, relative to the bottoms
        val box0 = plain.placed.first { it.key == d.words[1].group.key }.box
        val box1 = r.placed.first { it.key == d.words[1].group.key }.box
        assertTrue(box1.width > box0.width)
        assertTrue(strokesOf(2, r).all { it.tags[Tags.INK] == 0xffcc0000.toInt().toString() })
        // one underline per word, the first running on to the next word, in the word's colour
        val under = r.strokes.filter { it.tags[Tags.DECO] == Deco.UNDERLINE }
        assertEquals(2, under.size)
        val a = under.minBy { it.points[0].x }
        val next = r.placed.first { it.key == d.words[3].group.key }.box
        assertEquals(next.minX, a.points[1].x.toDouble(), 1.0)
        assertTrue(under.all { it.tags[Tags.INK] == 0xffcc0000.toInt().toString() && it.id < 0 })
        assertEquals(1, r.strokes.count { it.tags[Tags.DECO] == Deco.HIGHLIGHT })
        // the same ids every layout
        assertEquals(under.map { it.id }.toSet(), place(d).strokes.filter { it.tags[Tags.DECO] == Deco.UNDERLINE }.map { it.id }.toSet())
    }

    @Test fun highlightsMeetWithoutOverlapping() {
        var d = doc(listOf(listOf("one", "two", "three")))
        d = d.styled(ids(d, 0, 1, 2)) { it.copy(highlight = 0x66ffff00) }
        val hl = place(d).strokes.filter { it.tags[Tags.DECO] == Deco.HIGHLIGHT }.sortedBy { it.points[0].x }
        assertEquals(3, hl.size)
        hl.zipWithNext { a, b -> assertEquals(a.points[1].x, b.points[0].x, 0.01f) }
    }

    @Test fun aListKeepsOneIndentAllTheWayDown() {
        val d = doc(listOf(listOf("9.", "nine", "things"), listOf("10.", "ten", "things"), listOf("11.", "more")))
        val r = place(d)
        fun x(i: Int) = r.placed.first { it.key == d.words[i].group.key }.box.minX
        assertEquals(x(1), x(4), 0.5)
        assertEquals(x(1), x(7), 0.5)
    }

    @Test fun aQuoteSitsInBesideARule() {
        var d = doc(listOf(listOf("quoted", "words"), listOf("after")))
        val plain = place(d)
        d = d.styled(ids(d, 0, 1)) { it.copy(quote = true) }
        val r = place(d)
        fun x(res: FlowResult, i: Int) = res.placed.first { it.key == d.words[i].group.key }.box.minX
        assertTrue(x(r, 0) > x(plain, 0) - 30.0 * 1.0 + 30.0)   // set in further than a first-line indent
        assertEquals(1, r.strokes.count { it.tags[Tags.DECO] == Deco.QUOTE })
        assertTrue(d.toMarkdown().lines().first().startsWith("> "))
    }

    @Test fun baselinesForRuledPaper() {
        val d = doc(listOf(listOf("one", "two"), listOf("three")))
        val r = place(d)
        assertEquals(2, r.baselines.size)
        assertTrue(r.baselines[1] > r.baselines[0])
    }

    @Test fun markdownMarksFormattingAndLinks() {
        var d = doc(listOf(listOf("plain", "bold", "both", "struck", "under", "web", "mine", "lost")))
        d = d.styled(ids(d, 1)) { it.copy(bold = true) }
        d = d.styled(ids(d, 2)) { it.copy(bold = true, italic = true) }
        d = d.styled(ids(d, 3)) { it.copy(strike = true) }
        d = d.styled(ids(d, 4)) { it.copy(underline = true) }
        d = d.styled(ids(d, 5)) { it.copy(link = "https://example.org") }
        d = d.styled(ids(d, 6)) { it.copy(link = WordStyle.docLink("doc-000002")) }
        d = d.styled(ids(d, 7)) { it.copy(link = WordStyle.docLink("gone")) }
        val md = d.toMarkdown(html = true, linkTo = { id -> if (id == "doc-000002") "My Notes.md" else null }).trim()
        assertEquals("plain **bold** ***both*** ~~struck~~ <u>under</u> [web](https://example.org) [mine](My%20Notes.md) lost", md)
        assertEquals("plain **bold** ***both*** ~~struck~~ under [web](https://example.org) mine lost", d.toMarkdown(html = false).trim())
    }

    @Test fun runsOfTheSameStyleAreMarkedOnce() {
        var d = doc(listOf(listOf("a", "very", "bold", "claim")))
        d = d.styled(ids(d, 1, 2)) { it.copy(bold = true) }
        assertEquals("a **very bold** claim", d.toMarkdown().trim())
    }

    @Test fun typedTagsBecomeStyles() {
        val t = Styling.parse(listOf("SSDI", "<u>NOT", "this</u>", "u>or</u", "<b><i>both</i></b>", "<u>"))
        assertEquals(listOf("SSDI", "NOT", "this", "or", "both", "<u>"), t.map { it.text })
        assertEquals(listOf(setOf(), setOf('u'), setOf('u'), setOf('u'), setOf('b', 'i'), setOf()), t.map { it.flags })
        val d = doc(listOf(listOf("SSDI", "<u>NOT</u>", "SSI")))
        val fixed = d.tagsToStyles()
        assertEquals(listOf("SSDI", "NOT", "SSI"), fixed.words.map { it.text?.text })
        assertTrue(fixed.words[1].style.underline)
        assertFalse(fixed.words[0].style.underline)
        assertTrue("nothing to do: the same document", fixed.tagsToStyles() === fixed)
    }

    @Test fun stylesSurviveSplitting() {
        var d = doc(listOf(listOf("together")))
        d = d.styled(ids(d, 0)) { it.copy(bold = true, link = "https://x.org") }
        val w = d.words[0]
        val parts = w.splitAt(listOf(w.main[w.main.size / 2]))
        assertTrue(parts.all { it.style.bold && it.style.link == "https://x.org" })
        assertNull(WordStyle.linkedDoc("https://x.org"))
        assertEquals("abc", WordStyle.linkedDoc(WordStyle.docLink("abc")))
    }

    @Test fun pastedListItemsAreRenumberedToContinueTheList() {
        val d = doc(listOf(listOf("1.", "one"), listOf("2.", "two"), listOf("after")))
        val src = doc(listOf(listOf("1.", "alpha"), listOf("2.", "beta")))
        // pasted after "two", as paragraphs of their own
        val (pasted, at) = d.paste(src.paragraphs.map { it.items }, Where.After(d.words[3].id))
        assertEquals(listOf(listOf("1.", "one"), listOf("2.", "two", "1.", "alpha"), listOf("2.", "beta"), listOf("after")),
            pasted.paragraphs.map { p -> p.items.filterIsInstance<DocWord>().map { it.text?.text } })
        // new ids for everything, strokes included
        val ids = pasted.words.flatMap { it.main + it.minor }.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        // as its own paragraphs (the paste then breaks before it): 3. and 4.
        val split = pasted.breakBefore(pasted.paragraphs[1].items[2].id)
        val plan = split.renumberPlan(2)
        assertEquals(listOf("3." , "4."), plan.map { it.second })
        assertTrue(at >= 0)
    }

    @Test fun renumberingAListThatsRightChangesNothing() {
        val d = doc(listOf(listOf("1.", "a"), listOf("2.", "b"), listOf("3.", "c")))
        assertTrue(d.renumberPlan(1).isEmpty())
        val off = doc(listOf(listOf("1.", "a"), listOf("2.", "b"), listOf("2.", "c"), listOf("5.", "d")))
        assertEquals(listOf("3.", "4."), off.renumberPlan(2).map { it.second })
    }

    @Test fun renumberingSkipsATabbedInSubList() {
        // 1. a / (tabbed in) 1. x, 2. y / 2. b / 4. c
        val d = doc(listOf(listOf("1.", "a"), listOf("1.", "x"), listOf("2.", "y"), listOf("2.", "b"), listOf("4.", "c")))
            .withIndent(1, 1).withIndent(2, 1)
        // the outer list counts past its sub-list: only "4." is wrong
        assertEquals(listOf("4." to "3."), d.renumberPlan(3).map { it.first.text?.text to it.second })
        // the sub-list counts on its own, and is right
        assertTrue(d.renumberPlan(2).isEmpty())
        // the item after a sub-list follows the item before it at its level
        assertEquals(0, d.listAbove(3))
        assertEquals(null, d.listAbove(1))
    }

    @Test fun aSubListThatsWrongIsRenumberedOnItsOwn() {
        val d = doc(listOf(listOf("1.", "a"), listOf("1.", "x"), listOf("3.", "y"), listOf("2.", "b")))
            .withIndent(1, 1).withIndent(2, 1)
        assertEquals(listOf("2."), d.renumberPlan(2).map { it.second })
    }

    @Test fun wordsWrittenInPlaceOfOthersKeepTheirLinkAndHeading() {
        var d = doc(listOf(listOf("old", "words"), listOf("after")))
        val ids = d.paragraphs[0].items.map { it.id }.toSet()
        d = d.styled(ids) { it.copy(bold = true, link = "https://x.org") }.withHeading(d.paragraphs[0], 2)
        val fresh = doc(listOf(listOf("new", "ones", "here"))).words
        val dressed = d.styledLike(ids, fresh).filterIsInstance<DocWord>()
        assertTrue(dressed.all { it.style.bold && it.style.link == "https://x.org" })
        assertEquals(2, dressed[0].style.heading)
        assertTrue(dressed.drop(1).all { it.style.heading == 0 })
        // plain words stay as they were
        val plain = doc(listOf(listOf("a", "b")))
        assertEquals(fresh, plain.styledLike(plain.words.map { it.id }.toSet(), fresh))
    }

    @Test fun anAddedNumberGoesWhenYouWriteYourOwn() {
        var d = doc(listOf(listOf("3.", "4.", "item")))
        val auto = d.words[0]
        d = d.update(auto.id) { (it as DocWord).copy(main = it.main.map { s -> s.withPoints(s.points, s.tags + (Tags.AUTO_MARKER to "1")) }) }
        val fixed = d.dropDoubledMarkers()
        assertEquals(listOf("4.", "item"), fixed.words.map { it.text?.text })
        val kept = doc(listOf(listOf("3.", "item")))
        assertTrue(kept.dropDoubledMarkers() === kept)
    }

    @Test fun toDosAreDrawnNeatAndTickedOnesFaint() {
        var d = doc(listOf(listOf("-[", "]", "make", "breakfast"), listOf("-", "[", "J", "call"), listOf("-[ ]", "rest")))
        val todos = d.todos()
        assertEquals(3, todos.size)
        d = d.update(todos[1].box.id) { (it as DocWord).copy(checked = true) }
        val r = place(d)
        // no ink of the markers you wrote: a drawn "- [ ]" instead, the same width each time
        val markerStrokes = (d.paragraphs.flatMap { p -> p.items.take(Lists.todo(p.items)!!.first) } as List<DocWord>).flatMap { it.main }.map { it.id }.toSet()
        assertTrue(r.strokes.none { it.id in markerStrokes })
        fun x(i: Int) = r.placed.first { it.key == d.words[i].group.key }.box.minX
        assertEquals(x(2), x(7), 0.5)
        assertEquals(x(2), x(9), 0.5)
        assertEquals(1, r.strokes.count { it.tags[Tags.DECO] == Deco.TICK })
        // the ticked item's words are faint; the others aren't
        val callStrokes = d.words[7].main.map { it.id }.toSet()
        assertTrue(r.strokes.filter { it.id in callStrokes }.all { it.tags[Deco.MUTED] == "1" })
        assertTrue(r.strokes.filter { it.id in d.words[2].main.map { s -> s.id } }.none { it.tags[Deco.MUTED] == "1" })
        assertEquals("- [x] call", d.toMarkdown().lines().filter { it.isNotBlank() }[1])
    }
}

class HeadingSetDirectlyTest {
    private val fmt = FormatTest()

    @Test fun pickingLevelsAndText() {
        val m = FormatTest::class.java.getDeclaredMethod("doc", List::class.java).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        var d = m.invoke(fmt, listOf(listOf("#", "Title"), listOf("plain", "words"))) as Doc
        d = d.withHeading(d.paragraphs[0], 3)
        assertEquals(listOf(3 to "Title"), d.headings().map { it.level to it.text })
        d = d.withHeading(d.paragraphs[0], 0)
        assertTrue(d.headings().isEmpty())
        d = d.withHeading(d.paragraphs[1], 2)
        assertEquals(listOf(2 to "plain words"), d.headings().map { it.level to it.text })
        d = d.withHeading(d.paragraphs[0], 1)
        assertEquals(listOf(1 to "Title", 2 to "plain words"), d.headings().map { it.level to it.text })
    }
}
