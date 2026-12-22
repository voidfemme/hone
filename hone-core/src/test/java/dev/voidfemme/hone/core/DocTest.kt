package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocTest {

    private fun ink(lines: List<List<String>>, y0: Double = 300.0, pitch: Double = 120.0): List<InkStroke> {
        val out = ArrayList<InkStroke>()
        lines.forEachIndexed { li, ws ->
            var x = 100.0
            ws.forEachIndexed { wi, t ->
                out.addAll(Fake.word(t, Fake.Style(originX = x, baseY = y0 + li * pitch, xh = 40.0, seed = li * 10 + wi)).strokes)
                x += Fake.normalized(t).first.maxOf { it.x } * 40.0 + 50.0
            }
        }
        return out
    }

    private fun texts(d: Doc) = d.paragraphs.map { p -> p.items.filterIsInstance<DocWord>().map { it.text?.text } }

    /** Captures each word and labels it with what the test wrote, by order. */
    private fun doc(lines: List<List<String>>): Doc {
        val items = Doc.capture(ink(lines))
        val labels = lines.flatten().iterator()
        val labelled = items.map { if (it is DocWord) it.copy(text = WordText(labels.next(), "en-US", 0.0)) else it }
        return Doc.empty("d").insert(Where.End, labelled)
    }

    @Test fun captureFindsWordsInOrderWithTheirLine() {
        val items = Doc.capture(ink(listOf(listOf("help", "gully"), listOf("hymn"))) + Fake.circle(900.0, 300.0, 80.0, mapOf(Tags.KIND to Tags.DOODLE)))
        assertEquals(3, items.count { it is DocWord })
        assertEquals(1, items.count { it is DocFigure })
        val w = items.filterIsInstance<DocWord>()
        assertTrue(w[0].metrics.confident && kotlin.math.abs(w[0].metrics.xHeight - 40.0) < 8)
        assertTrue(w[0].group.box.minX < w[1].group.box.minX)
        assertTrue("next line's baseline is a line lower", w[2].metrics.baseline.y(150.0) > w[0].metrics.baseline.y(150.0) + 100)
    }

    @Test fun editsKeepOrderAndParagraphs() {
        var d = doc(listOf(listOf("help", "gully", "hymn", "plum")))
        val ids = d.words.map { it.id }
        assertEquals(listOf(listOf("help", "gully", "hymn", "plum")), texts(d))
        d = d.breakBefore(ids[2])
        assertEquals(listOf(listOf("help", "gully"), listOf("hymn", "plum")), texts(d))
        d = d.move(setOf(ids[0]), Where.After(ids[3]))
        assertEquals(listOf(listOf("gully"), listOf("hymn", "plum", "help")), texts(d))
        d = d.joinBefore(ids[2])
        assertEquals(listOf(listOf("gully", "hymn", "plum", "help")), texts(d))
        val new = Doc.capture(ink(listOf(listOf("lily"))))
        d = d.replace(setOf(ids[2], ids[3]), new.map { (it as DocWord).copy(text = WordText("lily", null, 0.0)) })
        assertEquals(listOf(listOf("gully", "lily", "help")), texts(d))
        d = d.update(ids[1]) { (it as DocWord).copy(size = 1.5) }
        assertEquals(1.5, (d.find(ids[1]) as DocWord).size, 0.0)
        d = d.remove(d.words.map { it.id }.toSet())
        assertTrue(d.paragraphs.isEmpty())
    }

    @Test fun pagesConvertWithTheirParagraphsAndText() {
        val strokes = ink(listOf(listOf("help", "gully"), listOf("hymn", "plum"), listOf("lily", "hue")), pitch = 120.0) +
            ink(listOf(listOf("nil", "mug")), y0 = 900.0)
        val layout = Layout.analyze(strokes)
        val known = layout.words.associate { it.key to WordText("w${it.box.minX.toInt()}", "en-US", 0.0) }
        val d = Doc.fromPage("p", 0L, strokes) { known[it] }
        assertEquals(listOf(6, 2), d.paragraphs.map { it.items.size })
        assertTrue(d.words.all { it.text != null })
    }

    private fun flow(d: Doc, width: Double = 900.0) = Flow.place(d.toFlow(), d.items.flatMap { item ->
        when (item) { is DocWord -> item.group.strokes; is DocFigure -> item.strokes; else -> emptyList() }
    }.associateBy { it.id }, d.rawFrames(), FlowSettings(width = width, xHeight = 30.0), 40.0, 1.2, boxes = d.toBoxes())

    @Test fun biggerWordsTakeMoreRoom() {
        var d = doc(listOf(listOf("help", "gully")))
        val before = flow(d).placed.first().box.width
        d = d.update(d.words[0].id) { (it as DocWord).copy(size = 2.0) }
        assertEquals(2.0, flow(d).placed.first().box.width / before, 0.02)
    }

    @Test fun freeBlocksStayPutAndTextGoesAroundThem() {
        var d = doc(listOf(listOf("help", "gully", "hymn", "plum", "lily", "hue", "nil", "mug", "yelp", "pigmy", "hemp", "um")))
        val moved = d.words[1].id
        d = d.place(setOf(moved), x = 20.0, y = 2.0, width = 6.0)
        assertNull(d.paragraphs.flatMap { it.items }.firstOrNull { it.id == moved })
        val r = flow(d)
        val box = r.boxes.values.single()
        assertEquals(2 * 30.0 + 20.0 * 30.0, box.minX, 30.0)
        for (p in r.placed.filter { it.line >= 0 && it.box.maxY > box.minY && it.box.minY < box.maxY }) assertTrue("${p.key} overlaps the block", p.box.maxX < box.minX)
        // and back into the text
        d = d.unbox(d.boxes.single().id, Where.After(d.words.first().id))
        assertTrue(d.boxes.isEmpty())
        assertEquals("gully", texts(d).flatten()[1])
    }

    @Test fun newInkGoesWhereItWasWritten() {
        val d = doc(listOf(listOf("help", "gully", "hymn"), listOf("plum", "lily")))
        val r = flow(d, width = 2000.0)
        val rows = r.placed.groupBy { it.line }.toSortedMap().values.toList()
        val first = rows[0]
        // to the right of "gully": after it
        val afterGully = Box(first[1].box.maxX + 5, first[1].box.minY, first[1].box.maxX + 60, first[1].box.maxY)
        assertEquals(first[1].key to false, DocWrite.where(r.placed, afterGully, 30.0 * 3.4))
        // left of everything on the row: before its first word
        val start = Box(10.0, first[0].box.minY, 40.0, first[0].box.maxY)
        assertEquals(first[0].key to true, DocWrite.where(r.placed, start, 30.0 * 3.4))
        // far below: a new paragraph at the end
        val low = Box(100.0, r.placed.maxOf { it.box.maxY } + 400, 200.0, r.placed.maxOf { it.box.maxY } + 450)
        assertEquals(null to true, DocWrite.where(r.placed, low, 30.0 * 3.4))
    }

    @Test fun lateDotsAndCrossesGoBackToTheirWords() {
        // "nine" and "help" written; the i's dot and a bar across the l come later, after
        // both words had joined the document, so each was caught as an item of its own
        val nine = Fake.word("nine", Fake.Style(originX = 100.0, baseY = 300.0, xh = 40.0, seed = 2)).strokes
        val help = Fake.word("help", Fake.Style(originX = 400.0, baseY = 300.0, xh = 40.0, seed = 3)).strokes
        val dot = nine.drop(1)                     // the fake writer draws the i's dot as its own stroke
        val lx = help.first().points.filter { it.y < 300 - 60 }.map { it.x }.average()
        val bar = listOf(Fake.line(lx - 14.0, 300.0 - 50, lx + 14.0, 300.0 - 52))
        val far = listOf(Fake.circle(1400.0, 900.0, 3.0))   // a dot nowhere near a word
        var d = Doc.empty("d").insert(Where.End, Doc.capture(nine.take(1)))
        d = d.insert(Where.End, Doc.capture(help))
        for (late in listOf(dot, bar, far)) d = d.insert(Where.End, Doc.capture(late))
        assertEquals(5, d.words.size)
        val (tidy, n) = d.tidyStrayMarks()
        assertEquals("the dot and the bar found their words", 2, n)
        assertEquals(3, tidy.words.size)
        val ids = tidy.words.map { w -> w.minor.map { it.id }.toSet() }
        assertTrue("dot on nine", ids[0].containsAll(dot.map { it.id }))
        assertTrue("bar on help", ids[1].containsAll(bar.map { it.id }))
    }

    @Test fun correctingAWordKeepsWhatItReadAndTheGuesses() {
        val d = doc(listOf(listOf("help", "gully")))
        val w = d.words[0].copy(text = WordText("hdp", "en-US", 1.2, alts = listOf(Reading("hdp", "en-US", 0), Reading("help", "en-US", 1))))
        val fixed = w.corrected(WordText("help", "en-US", 0.0, confirmed = true))
        assertEquals("hdp", fixed.firstRead)
        assertEquals(2, fixed.text!!.alts.size)
        // a second correction keeps the first reading
        assertEquals("hdp", fixed.corrected(WordText("helps", "en-US", 0.0, confirmed = true)).firstRead)
        // never read: "?"
        assertEquals("?", d.words[1].copy(text = null).corrected(WordText("gully", "en-US", 0.0, confirmed = true)).firstRead)
        // already confirmed by you before this version: nothing to keep
        assertNull(w.copy(text = WordText("help", "en-US", 0.0, confirmed = true)).corrected(WordText("help", "en-US", 0.0, confirmed = true)).firstRead)
    }

    @Test fun joinedPiecesRememberTheirReadings() {
        val d = doc(listOf(listOf("help", "gully", "hymn")))
        val j = d.join(d.words.map { it.id }.toSet())
        assertEquals(1, j.words.size)
        assertEquals("help gully hymn", j.words[0].firstRead)
        assertNull(j.words[0].text)
    }

    @Test fun tabIndentIsKeptWhenAParagraphSplitsAndJoins() {
        var d = doc(listOf(listOf("help", "gully", "hymn")))
        d = d.breakBefore(d.paragraphs[0].items[2].id)
        assertEquals(2, d.paragraphs.size)
        d = d.withIndent(0, 1).withIndent(0, 1)
        assertEquals(2, d.paragraphs[0].indent)
        // clamped at both ends
        assertEquals(0, d.withIndent(0, -5).paragraphs[0].indent)
        assertEquals(MAX_INDENT, d.withIndent(0, 50).paragraphs[0].indent)
        // splitting inside the paragraph keeps the level on both halves
        val second = d.paragraphs[0].items[1].id
        val split = d.breakBefore(second)
        assertEquals(listOf(2, 2, 0), split.paragraphs.map { it.indent })
        // an insert elsewhere doesn't lose it
        val inserted = d.insert(Where.End, emptyList())
        assertEquals(2, inserted.paragraphs[0].indent)
    }

    @Test fun joinWithPreviousMergesParagraphs() {
        var d = doc(listOf(listOf("help", "gully", "hymn")))
        d = d.breakBefore(d.paragraphs[0].items[1].id)
        val j = d.joinWithPrevious(1)
        assertEquals(listOf(listOf("help", "gully", "hymn")), texts(j))
        assertEquals(d, d.joinWithPrevious(0))
    }
}
