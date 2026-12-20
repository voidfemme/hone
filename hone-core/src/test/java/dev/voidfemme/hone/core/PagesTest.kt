package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Page layout: paper sizes, boxes of text on pages, page breaks, and going between flowing and pages. */
class PagesTest {
    private val xh = 40.0

    /** [n] words written on lines of six, as captured from the pen. */
    private fun words(n: Int, x0: Double = 100.0, y0: Double = 300.0): List<DocItem> {
        val out = ArrayList<InkStroke>()
        val texts = listOf("help", "gully", "hymn", "yelp", "hill", "gap")
        for (i in 0 until n) {
            val t = texts[i % texts.size]
            val line = i / 6; val col = i % 6
            out.addAll(Fake.word(t, Fake.Style(originX = x0 + col * 7.0 * xh, baseY = y0 + line * 3.4 * xh, xh = xh, seed = i)).strokes)
        }
        return Doc.capture(out)
    }

    private fun shownOf(d: Doc): Map<Long, InkStroke> {
        val m = HashMap<Long, InkStroke>()
        for (item in d.items) when (item) {
            is DocWord -> item.group.strokes.forEach { m[it.id] = it }
            is DocFigure -> item.strokes.forEach { m[it.id] = it }
            is DocTable -> item.lines.forEach { m[it.id] = it }
            is DocBox -> Unit
        }
        return m
    }

    private fun lay(d: Doc, X: Double = 10.0, left: Double = 20.0, first: Double = 30.0) =
        PageFlow.place(d, shownOf(d), d.rawFrames(), FlowSettings(width = 0.0, xHeight = X), left, first, xh, 1.2)

    // ---------- sizes ----------

    @Test fun sizesFileReadsMmInchesAndCmAndSkipsWhatItCantRead() {
        val sizes = PageSizes.parse("""
            # a note
            Index card = 127 x 76.2 mm
            Tabloid = 11 x 17 in
            Folio = 21 × 33 cm
            nonsense line
            Tiny = 5 x 5 mm
            = 100 x 100
        """.trimIndent())
        assertEquals(listOf("Index card", "Tabloid", "Folio"), sizes.map { it.name })
        assertEquals(279.4, sizes[1].widthMm, 0.01); assertEquals(431.8, sizes[1].heightMm, 0.01)
        assertEquals(210.0, sizes[2].widthMm, 0.01); assertEquals(330.0, sizes[2].heightMm, 0.01)
    }

    @Test fun yourSizesJoinTheBuiltInOnesAndWinByName() {
        val all = PageSizes.all("a4 = 200 x 280\nSquare = 200 x 200")
        assertEquals(PageSizes.builtIn.size + 1, all.size)
        assertEquals(200.0, all.first { it.name.equals("A4", true) }.widthMm, 0.0)
        assertTrue(all.any { it.name == "Square" })
        // the default file reads back as the built-in sizes
        assertEquals(PageSizes.builtIn, PageSizes.parse(PageSizes.defaultFile()))
    }

    @Test fun setupRoundTripsAndLandscapeTurnsThePaper() {
        val s = PageSetup.of(PageSizes.LETTER, landscape = true, marginMm = 12.5, letterMm = 3.5)
        assertEquals(s, PageSetup.decode(s.encode()))
        assertEquals(279.4, s.paperWidthMm, 0.01); assertEquals(215.9, s.paperHeightMm, 0.01)
        assertEquals(279.4 / 3.5, s.widthXh, 1e-9)
        assertNull(PageSetup.decode("garbage"))
        assertNull(PageSetup.decode(""))
    }

    // ---------- page breaks ----------

    @Test fun aLineCrossingThePageFootGoesToTheNextPage() {
        val b = PageBreaks(first = 0.0, stride = 1100.0, height = 1000.0, contentTop = 100.0, contentBottom = 900.0)
        assertEquals(0.0, b.shift(500.0, 560.0), 0.0)
        // crosses the foot of the writing area: to the top of page 2's
        assertEquals(1100.0 + 100.0 - 880.0, b.shift(880.0, 940.0), 1e-9)
        // in the gap between pages
        assertEquals(1100.0 + 100.0 - 1020.0, b.shift(1020.0, 1060.0), 1e-9)
        // a footer, placed below the writing area on purpose, stays until the paper's edge
        assertEquals(0.0, b.shift(920.0, 980.0), 0.0)
        assertTrue(b.shift(960.0, 1020.0) > 0)
    }

    // ---------- going onto paper and back ----------

    @Test fun aFlowingDocumentGoesIntoOneBoxInsideTheMargins() {
        var d = Doc.empty("d").insert(Where.End, words(6)).appendParagraph(words(4), 0)
        d = d.place(setOf(d.paragraphs[1].items.first().id), 2.0, 5.0, 6.0)
        val setup = PageSetup()
        val p = d.toPageLayout(setup)
        assertEquals(setup, p.meta.page)
        assertEquals(1, p.frames.size)
        val f = p.frames.single()
        assertTrue(p.paragraphs.all { it.frame == f.id })
        assertEquals(setup.marginXh, f.x, 1e-9); assertEquals(setup.contentWidthXh, f.width, 1e-9)
        // the placed word: same spot from the margin, now on page 1
        val b = p.boxes.single()
        assertEquals(0, b.page); assertEquals(setup.marginXh + 2.0, b.x, 1e-9); assertEquals(setup.marginXh + 5.0, b.y, 1e-9)
    }

    @Test fun backToFlowingReadsBoxByBoxAndGoingBackPutsBoxesWhereTheyWere() {
        val setup = PageSetup()
        var d = Doc.empty("d").toPageLayout(setup)
        val low = DocFrame(Doc.newId(), 0, 10.0, 40.0, 20.0)
        val high = DocFrame(Doc.newId(), 0, 10.0, 8.0, 20.0)
        val a = words(2); val b = words(3)
        d = d.addFrame(low, a).addFrame(high, b)
        val flowing = d.toFlowing()
        assertNull(flowing.meta.page)
        // the box higher up the page reads first
        assertEquals(b.map { it.id } + a.map { it.id }, flowing.paragraphs.flatMap { it.items }.map { it.id })
        val back = flowing.toPageLayout(setup)
        assertEquals(d.frames.toSet(), back.frames.toSet())
        assertEquals(1, back.frameItems(low.id).size - 1)
        assertEquals(a.map { it.id }, back.frameItems(low.id).map { it.id })
    }

    @Test fun newParagraphsStayInTheirBoxWhateverHappensAroundThem() {
        val setup = PageSetup()
        val a = DocFrame(Doc.newId(), 0, 5.0, 5.0, 30.0)
        val b = DocFrame(Doc.newId(), 1, 5.0, 5.0, 30.0)
        val wa = words(2); val wb = words(2); val wc = words(2)
        var d = Doc.empty("d").toPageLayout(setup).addFrame(a, wa).addFrame(b, wb)
        // a new paragraph after b's: no box of its own, so b's
        d = d.insert(Where.EndNewParagraph, wc)
        assertEquals(0L, d.paragraphs.last().frame)
        d = d.fixFrames()
        assertEquals(b.id, d.paragraphs.last().frame)
        // b's first paragraph goes: the next stays in b, not a
        d = d.remove(wb.map { it.id }.toSet()).fixFrames()
        assertEquals(b.id, d.frameOf(wc.first().id)?.id)
        // inserting words keeps every paragraph's box (the paragraphs are rebuilt)
        d = d.insert(Where.After(wa.first().id), words(1))
        assertEquals(listOf(a.id, b.id), d.paragraphs.map { it.frame })
        // a box with nothing left in it goes
        d = d.remove(wc.map { it.id }.toSet()).fixFrames()
        assertEquals(listOf(a.id), d.frames.map { it.id })
    }

    @Test fun flowingDocumentsAreLeftAlone() {
        val d = Doc.empty("d").insert(Where.End, words(2))
        assertTrue(d.fixFrames() === d)
        assertTrue(d.toFlowing() === d)
    }

    // ---------- laying out on pages ----------

    @Test fun longWritingBreaksOntoPagesAndStaysInsideTheirWritingArea() {
        val setup = PageSetup.of(PageSizes.A5, letterMm = 5.0)   // 29.6 x 42 letters
        val d = Doc.empty("d").insert(Where.End, words(120)).toPageLayout(setup)
        val r = lay(d)
        val bk = r.breaks
        val wordsPlaced = r.flow.placed.filter { it.line >= 0 }
        assertEquals(120, wordsPlaced.size)
        val pages = wordsPlaced.map { bk.pageAt(it.box.minY) }.toSet()
        assertTrue("several pages: $pages", pages.size >= 2)
        for (p in wordsPlaced) {
            val n = bk.pageAt(p.box.minY)
            val top = bk.pageTop(n)
            assertTrue("${p.key} at ${p.box} on page $n", p.box.maxY <= top + bk.contentBottom + 1)
            assertTrue(p.box.minX >= r.sheetLeft + setup.marginXh * r.xHeight - 1)
            assertTrue(p.box.maxX <= r.sheetLeft + (setup.widthXh - setup.marginXh) * r.xHeight + 1)
        }
        // one empty page to go on writing
        assertEquals(pages.max() + 2, r.sheets.size)
        assertEquals(r.sheets.size, r.flow.height.let { h -> Math.round((h - 30.0) / bk.stride).toInt() })
    }

    @Test fun aBoxOfTextStartsWhereItIsAndWrapsAtItsWidth() {
        val setup = PageSetup()
        val f = DocFrame(Doc.newId(), 1, 12.0, 20.0, 15.0)
        val d = Doc.empty("d").toPageLayout(setup).addFrame(f, words(12))
        val r = lay(d)
        val X = r.xHeight
        val ox = r.sheetLeft + 12.0 * X
        val oy = r.breaks.pageTop(1) + 20.0 * X
        val ps = r.flow.placed.filter { it.line >= 0 }
        assertTrue(ps.all { it.box.minX >= ox - 1 && it.box.maxX <= ox + 15.0 * X + 1 })
        // first line's baseline two letters below the box's top
        val firstLine = ps.filter { it.line == ps.minOf { p -> p.line } }
        assertEquals(oy + 2.0 * X, firstLine.first().anchorY, 0.6 * X)
        assertTrue(ps.map { it.line }.toSet().size > 1)
        val room = r.frames.getValue(f.id)
        assertEquals(ox, room.minX, 1e-6); assertEquals(oy, room.minY, 1e-6)
        assertEquals(f.id, r.frameAt(ox + 3 * X, oy + 3 * X, 2 * X))
        assertNull(r.frameAt(ox - 10 * X, oy, 2 * X))
    }

    @Test fun linesGoAroundADrawingThatWrapsText() {
        val setup = PageSetup()
        val ring = Fake.circle(400.0, 300.0, 100.0, mapOf(Tags.KIND to Tags.DOODLE))
        var d = Doc.empty("d").insert(Where.End, words(30)).insert(Where.End, listOf(DocFigure(Doc.newId(), listOf(ring))))
        val fig = d.items.last()
        d = d.toPageLayout(setup)
        // the drawing on page 1, right half, near the top of the writing
        d = d.place(setOf(fig.id), 30.0, setup.marginXh + 3.0, 25.0).let { it.moveBoxTo(it.boxes.single().id, 0, 30.0, setup.marginXh + 3.0) }
        val r = lay(d)
        val drawn = r.flow.boxes.getValue(d.boxes.single().id)
        for (p in r.flow.placed.filter { it.line >= 0 }) {
            val overlaps = p.box.maxX > drawn.minX && p.box.minX < drawn.maxX && p.box.maxY > drawn.minY && p.box.minY < drawn.maxY
            assertFalse("${p.key} under the drawing", overlaps)
        }
    }

    @Test fun aNewBoxPutsWritingOnTheBaselineItWasWrittenOn() {
        val setup = PageSetup()
        val empty = Doc.empty("d").toPageLayout(setup)
        val r0 = lay(empty)
        val X = r0.xHeight
        val left = r0.sheetLeft + 20.0 * X
        val baseline = r0.breaks.pageTop(0) + 30.0 * X
        val f = PageFlow.frameFor(r0, setup, left, baseline)
        assertEquals(0, f.page)
        assertEquals(20.0, f.x, 1e-6)
        assertEquals(setup.widthXh - setup.marginXh - 20.0, f.width, 1e-6)
        val d = empty.addFrame(f, words(1))
        val r = lay(d)
        // within a little: a tall letter keeps clear of the box's top edge
        assertEquals(baseline, r.flow.placed.first { it.line >= 0 }.anchorY, 0.5 * X)
        // near the right edge: as wide as there's room to the paper's edge
        val edge = PageFlow.frameFor(r0, setup, r0.sheetLeft + (setup.widthXh - 6.0) * X, baseline)
        assertEquals(5.5, edge.width, 1e-6)
    }

    @Test fun draggingWordsOutMakesANewBox() {
        val setup = PageSetup()
        val ws = words(4)
        val d = Doc.empty("d").insert(Where.End, ws).toPageLayout(setup)
        val f = DocFrame(Doc.newId(), 0, 5.0, 50.0, 10.0)
        val moved = d.toNewFrame(setOf(ws[2].id, ws[3].id), f)
        assertEquals(listOf(ws[2].id, ws[3].id), moved.frameItems(f.id).map { it.id })
        assertEquals(2, moved.frameItems(d.frames.first().id).size)
        val m2 = moved.moveFrame(f.id, 2, 1.0, 2.0).resizeFrame(f.id, 1.0)
        // z = 1: a new box of text goes on top of the main one (z 0) in Text
        assertEquals(DocFrame(f.id, 2, 1.0, 2.0, 3.0, z = 1), m2.frames.first { it.id == f.id })
    }

    @Test fun exportsPagesAtTheirRealSize() {
        val setup = PageSetup.of(PageSizes.A5, letterMm = 5.0)
        val d = Doc.empty("d").insert(Where.End, words(120)).toPageLayout(setup)
        val svg = d.toSvg()
        assertTrue(svg.contains("width=\"148.0mm\""))
        val usual = d.words.map { it.metrics.xHeight }.sorted().let { it[it.size / 2] }
        val r = PageFlow.place(d, shownOf(d), d.rawFrames(), FlowSettings(width = 0.0, xHeight = 16.0), 0.0, 0.0, usual, 1.2)
        assertTrue(r.sheets.size >= 3)
        assertEquals(r.sheets.size, Regex("<rect [^>]*fill=\"#ffffff\"").findAll(svg).count())
        assertNotNull(Regex("<path").find(svg))
        // reading order for text: the same words either way here
        assertEquals(d.toPlainText(), d.inReadingOrder().toPlainText())
    }

    @Test fun aBoxMadeLaterSitsOnTopAndTheOneUnderMakesRoom() {
        val setup = PageSetup()
        var d = Doc.empty("d").insert(Where.End, words(60)).toPageLayout(setup)
        val note = DocFrame(Doc.newId(), 0, 30.0, setup.marginXh + 2.0, 15.0)
        val noteWords = words(3)
        d = d.addFrame(note, noteWords)
        val r = lay(d)
        val keys = noteWords.map { (it as DocWord).group.key }.toSet()
        val noteInk = r.flow.placed.filter { it.key in keys }.map { it.box }.reduce { a, b -> a.union(b) }
        for (p in r.flow.placed.filter { it.line >= 0 && it.key !in keys }) {
            val b = p.box
            assertFalse("${p.key} under the note", b.maxX > noteInk.minX && b.minX < noteInk.maxX && b.maxY > noteInk.minY && b.minY < noteInk.maxY)
        }
        // still listed in reading order: the main box's words first
        assertTrue(r.flow.placed.indexOfFirst { it.key in keys } > r.flow.placed.indexOfLast { it.line >= 0 && it.key !in keys })
    }
}
