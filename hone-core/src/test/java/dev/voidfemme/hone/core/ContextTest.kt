package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Test

/** Joining split words, lists, and reading from context. */
class ContextTest {

    private fun ink(words: List<String>, y: Double = 300.0, seed: Int = 1): List<InkStroke> {
        val out = ArrayList<InkStroke>()
        var x = 100.0
        words.forEachIndexed { i, t ->
            out.addAll(Fake.word(t, Fake.Style(originX = x, baseY = y, xh = 40.0, seed = seed + i)).strokes)
            x += Fake.normalized(t).first.maxOf { it.x } * 40.0 + 50.0
        }
        return out
    }

    /** A paragraph of words labelled with [texts] (the ink is any real words; the labels are what was read). */
    private fun doc(texts: List<String>): Doc {
        val vocab = listOf("help", "nail", "hug", "mile", "plum", "lagging", "unhappy")
        // each word captured on its own, so the labels can't go astray
        val items = texts.indices.map { i ->
            val strokes = Fake.word(vocab[i % vocab.size], Fake.Style(originX = 100.0 + 260.0 * i, baseY = 300.0, xh = 40.0, seed = i + 1)).strokes
            (Doc.capture(strokes).single() as DocWord).copy(text = WordText(texts[i], "en-US", 0.0))
        }
        return Doc.empty("d").insert(Where.End, items)
    }

    @Test fun joiningGluesAWordBackTogether() {
        // "help" cut in two by the recognizer: two words
        val d0 = Doc.empty("d").insert(Where.End, Doc.capture(ink(listOf("he", "lp")) + ink(listOf("nail"), seed = 9).map { s ->
            s.withPoints(s.points.map { it.copy(x = it.x + 500f) })
        }))
        assertEquals(3, d0.words.size)
        val (a, b) = d0.words
        val d = d0.update(a.id) { (it as DocWord).copy(text = WordText("he", "en-US", 0.0)) }.join(setOf(a.id, b.id))
        assertEquals(2, d.words.size)
        val j = d.words[0]
        assertEquals(a.id, j.id)
        assertEquals((a.main + b.main).map { it.id }.toSet(), j.main.map { it.id }.toSet())
        assertNull("read again", j.text)
    }

    @Test fun listMarkers() {
        for (t in listOf("1.", "2)", "(3)", "12.", "a.", "b)", "б)", "-", "•", "*")) assertTrue(t, Lists.marker(t) != null)
        for (t in listOf("1985", "word.", "a", "1,", "ab.", "--")) assertNull(t, Lists.marker(t))
        assertEquals(Lists.marker("2."), Lists.next(Lists.marker("1.")!!))
        assertEquals(Lists.marker("c)"), Lists.next(Lists.marker("b)")!!))
        assertNull(Lists.next(Lists.marker("•")!!))
    }

    @Test fun listItemsInOneParagraphSplit() {
        val d = doc(listOf("1.", "this", "2.", "that", "and", "3.", "more")).splitLists()
        assertEquals(listOf(listOf("1.", "this"), listOf("2.", "that", "and"), listOf("3.", "more")),
            d.paragraphs.map { p -> p.items.map { (it as DocWord).text!!.text } })
        // out of sequence, or not a list: left alone
        assertEquals(1, doc(listOf("1.", "this", "3.", "that")).splitLists().paragraphs.size)
        assertEquals(1, doc(listOf("see", "1.", "and", "2.")).splitLists().paragraphs.size)
    }

    @Test fun listItemsHang() {
        fun lines(d: Doc): Map<Int, List<Placed>> {
            val shown = d.items.flatMap { (it as DocWord).group.strokes }.associateBy { it.id }
            val r = Flow.place(d.toFlow(), shown, d.rawFrames(), FlowSettings(width = 700.0, xHeight = 30.0, indent = 1.5), 40.0, 1.2)
            return r.placed.groupBy { it.line }
        }
        val words = listOf("1.") + List(14) { "word" }
        val list = lines(doc(words))
        assertTrue("wraps", list.size >= 2)
        val margin = list.getValue(0).minOf { it.box.minX }
        val textStart = list.getValue(0).sortedBy { it.box.minX }[1].box.minX
        for ((ln, row) in list) if (ln > 0) assertEquals("line $ln hangs under the text, not the marker", textStart, row.minOf { it.box.minX }, 1.0)
        assertTrue("the text is past the marker", textStart > margin + 30.0)
        // an ordinary paragraph: later lines go back to the margin
        val plain = lines(doc(listOf("so") + List(14) { "word" }))
        assertTrue(plain.getValue(1).minOf { it.box.minX } < plain.getValue(0).minOf { it.box.minX })
    }

    @Test fun vocabularyFavoursYourWords() {
        val v = Vocabulary()
        assertEquals(1.0, v.factor("algorithm", null), 1e-9)
        v.add("algorithm", "an", 3.0)
        val known = v.factor("Algorithm,", null)
        assertTrue(known < 1.0)
        assertTrue("after the word you wrote before it, more so", v.factor("algorithm", "an") < known)
        assertTrue(v.factor("algorithm", "an") >= 0.6)
        val back = Vocabulary.fromTsv(v.toTsv())
        assertEquals(v.factor("algorithm", "an"), back.factor("algorithm", "an"), 1e-9)
    }

    @Test fun punctuationFollowsWhatComesNext() {
        val beforeCapital = ReadContext(next = "The")
        val beforeSmall = ReadContext(next = "the")
        assertTrue(Punctuation.factor("end.", beforeCapital) < Punctuation.factor("end,", beforeCapital))
        assertTrue(Punctuation.factor("end,", beforeSmall) < Punctuation.factor("end.", beforeSmall))
        // "I" is a capital anywhere: no say
        assertEquals(Punctuation.factor("end.", ReadContext(next = "I")), Punctuation.factor("end,", ReadContext(next = "I")), 1e-9)
        // a capital after a sentence's end
        val afterEnd = ReadContext(prev = "done.")
        assertTrue(Punctuation.factor("Then", afterEnd) < Punctuation.factor("then", afterEnd))
        // a paragraph usually ends a sentence; a list item starts with its marker
        assertTrue(Punctuation.factor("end.", ReadContext(paragraphEnd = true)) < Punctuation.factor("end,", ReadContext(paragraphEnd = true)))
        assertTrue(Punctuation.factor("2.", ReadContext(paragraphStart = true)) < 1.0)
        // quotes after the mark don't hide it
        assertTrue(Punctuation.factor("end.”", beforeCapital) < 1.0)
    }

    private fun texts(d: Doc) = d.paragraphs.map { p -> p.items.map { (it as DocWord).text!!.text } }

    @Test fun todoItems() {
        // "-[]" read as one word, or "-" and "[]" as two
        val d = doc(listOf("-[]", "milk", "-", "[x]", "eggs", "and", "[ ]", "bread")).splitLists()
        assertEquals(listOf(listOf("-[]", "milk"), listOf("-", "[x]", "eggs", "and"), listOf("[ ]", "bread")), texts(d))
        val todos = d.todos()
        assertEquals(listOf(false, true, false), todos.map { it.checked })
        assertEquals(listOf("eggs", "and"), todos[1].words.map { it.text!!.text })
        // ticking by tapping overrides what was read
        val ticked = d.update(todos[0].box.id) { (it as DocWord).copy(checked = true) }
        assertEquals(listOf(true, true, false), ticked.todos().map { it.checked })
        // not to-dos
        assertTrue(doc(listOf("[note]", "this")).todos().isEmpty())
        assertTrue(doc(listOf("-", "dash", "[]")).todos().isEmpty())
    }

    @Test fun todoItemsHangPastTheirBox() {
        val d = doc(listOf("-", "[]") + List(14) { "word" })
        val shown = d.items.flatMap { (it as DocWord).group.strokes }.associateBy { it.id }
        val r = Flow.place(d.toFlow(), shown, d.rawFrames(), FlowSettings(width = 700.0, xHeight = 30.0, indent = 1.5), 40.0, 1.2)
        val rows = r.placed.groupBy { it.line }
        assertTrue("wraps", rows.size >= 2)
        val textStart = rows.getValue(0).sortedBy { it.box.minX }[2].box.minX   // after "-" and "[]"
        assertEquals(textStart, rows.getValue(1).minOf { it.box.minX }, 1.0)
    }

    @Test fun aLineIsAlignedWordByWord() {
        val strokes = ink(listOf("help", "nail", "hug"))
        val layout = Layout.analyze(strokes.map { it.withPoints(it.points, it.tags + (Tags.KIND to Tags.TEXT)) })
        val words = layout.lines.flatMap { it.words }
        assertEquals(3, words.size)
        val (ink, a) = Aligner.alignLine(words, layout.lines.first().metrics, "help nail hug")!!
        assertEquals("help nail hug".filter { it != ' ' }.toList(), a.letters.map { it.char })
        assertEquals(0, a.missingCount)
        assertEquals(listOf(0, 1, 2, 3, 5, 6, 7, 8, 10, 11, 12), a.letters.map { it.textIndex })
        // letters run left to right through one ink, each word after the last
        assertTrue(a.letters.zipWithNext().all { (x, y) -> y.start >= x.end })
        assertEquals(words.sumOf { w -> w.main.sumOf { it.points.size } }, ink.size)
        // written as a different number of words: no line alignment
        assertNull(Aligner.alignLine(words, layout.lines.first().metrics, "help nailhug"))
    }

    @Test fun sampleLinesCoverWhatsMissing() {
        val rnd = kotlin.random.Random(3)
        repeat(40) { val l = SampleText.nonsense(rnd); assertTrue(l, l.isNotBlank() && l.length <= 44) }
        // with no samples of Cyrillic letters, Russian lines win
        val have = { c: Char -> if (Script.of(c) == Script.CYRILLIC) 0 else 50 }
        val picks = List(20) { SampleText.next(rnd, have) }
        assertTrue(picks.count { l -> l.any { Script.of(it) == Script.CYRILLIC } } >= 15)
        for (l in SampleText.ENGLISH + SampleText.RUSSIAN) assertTrue(l, l.length <= 40)
    }

    @Test fun headingsByHashOrBySize() {
        // "# Title", then a paragraph, "## Part", and a short paragraph written twice as big
        var d = doc(listOf("#", "Title", "one", "two", "three", "four", "five", "##Part", "six", "seven"))
        val ws = d.words
        d = Doc(d.id, d.created, listOf(
            Paragraph(ws.subList(0, 2)), Paragraph(ws.subList(2, 7)), Paragraph(ws.subList(7, 8)), Paragraph(ws.subList(8, 10)),
        ))
        val big = d.paragraphs[3].items.map { (it as DocWord).copy(size = 2.0) }
        d = d.copy(paragraphs = d.paragraphs.take(3) + Paragraph(big))
        val h = d.headings()
        assertEquals(listOf("Title", "Part", "six seven"), h.map { it.text })
        assertEquals(listOf(1, 2, 1), h.map { it.level })
        assertEquals(listOf(0, 2, 3), h.map { it.paragraph })
    }

    @Test fun exportsAsMarkdownTextAndSvg() {
        val all = doc(listOf("#", "Shopping", "-[]", "milk", "[x]", "eggs", "1.", "first", "2.", "second", "and", "so"))
        val w = all.words
        val d = Doc("d", 0, listOf(
            Paragraph(w.subList(0, 2)), Paragraph(w.subList(2, 4)), Paragraph(w.subList(4, 6)),
            Paragraph(w.subList(6, 8)), Paragraph(w.subList(8, 10)), Paragraph(w.subList(10, 12)),
        ))
        assertEquals("""# Shopping

- [ ] milk
- [x] eggs
1. first
2. second

and so
""", d.toMarkdown())
        assertEquals("Shopping", d.title())
        assertEquals("Mine", d.copy(meta = DocMeta(title = "Mine")).title())
        assertTrue(d.toPlainText().startsWith("# Shopping\n\n-[] milk"))
        val svg = d.toSvg()
        assertTrue(svg.startsWith("<svg") && svg.contains("<path d=\"M") && svg.trimEnd().endsWith("</svg>"))
    }

    @Test fun aNumberStartsAListMoreLikelyThanI() {
        val start = ReadContext(prev = "above.", next = "Buy", paragraphStart = true, paragraphEnd = false, vocabulary = null)
        assertTrue(Punctuation.factor("1.", start) < Punctuation.factor("I.", start))
        assertTrue(Punctuation.factor("2)", start) < Punctuation.factor("a)", start))
        // mid-paragraph it's no list marker
        val mid = start.copy(paragraphStart = false)
        assertEquals(Punctuation.factor("1.", mid), Punctuation.factor("I.", mid), 1e-9)
    }

    @Test fun emptyLinesBetweenParagraphs() {
        val d0 = doc(listOf("one", "two", "three", "four"))
        val (a, b, c, e) = d0.words
        // a break with one empty line, then one more above the same paragraph
        val d1 = d0.breakBefore(c.id, 1).addBlank(c.id, 1)
        assertEquals(listOf(0, 2), d1.paragraphs.map { it.blank })
        // never below none, and only a paragraph's first word carries them
        assertEquals(0, d1.addBlank(a.id, -3).paragraphs[0].blank)
        assertSame(d1, d1.addBlank(e.id, 1))
        // they stay through edits to the paragraph's words
        val d2 = d1.update(e.id) { (it as DocWord).copy(text = WordText("FOUR", "en-US", 0.0)) }.remove(setOf(b.id))
        assertEquals(listOf(0, 2), d2.paragraphs.map { it.blank })
        // and a new paragraph at the end can have them
        val more = doc(listOf("five")).words.single()
        assertEquals(listOf(0, 2, 1), d2.appendParagraph(listOf(more), 1).paragraphs.map { it.blank })
    }

    @Test fun emptyLinesInExportsAndLayout() {
        val d0 = doc(listOf("one", "two", "three"))
        val d = d0.breakBefore(d0.words[1].id, 2)
        assertTrue(d.toMarkdown().contains("one\n\n<br>\n\n<br>\n\ntwo three"))
        assertEquals("one\n\ntwo three\n", d.toMarkdown(html = false))
        assertEquals("one\n\n\n\ntwo three", d.toPlainText())
        // laid out lower by two lines than with no empty lines
        val s = FlowSettings(width = 4000.0, xHeight = 30.0)
        fun top(x: Doc): Double {
            val shown = x.words.flatMap { it.group.strokes }.associateBy { it.id }
            val r = Flow.place(x.toFlow(), shown, x.rawFrames(), s, 40.0, 1.2)
            // the first word of the second paragraph
            val key = x.paragraphs[1].items.filterIsInstance<DocWord>().first().group.key
            return r.placed.first { it.key == key }.box.minY
        }
        assertEquals(2 * s.lineSpacing * s.xHeight, top(d) - top(d0.breakBefore(d0.words[1].id)), 1.0)
    }

    @Test fun aListSplitKeepsItsEmptyLinesOnTop() {
        val d0 = doc(listOf("intro", "1.", "this", "2.", "that"))
        val d = d0.breakBefore(d0.words[1].id, 1).splitLists()
        assertEquals(listOf(0, 1, 0), d.paragraphs.map { it.blank })
    }

    @Test fun tagsAreNotPartOfAWord() {
        val v = Vocabulary()
        v.add("<u>care</u>", "I", 3.0)
        assertEquals(3.0, v.count("care"), 1e-9)
        assertEquals(3.0, v.pairCount("i", "care"), 1e-9)
    }

    @Test fun olderFilesAreTidiedAsTheyLoad() {
        val v = Vocabulary.fromTsv("w\tor\t3.0\nw\tu>or</u\t3.0\nw\tammon\t0.5\nw\tcommon\t3.5\np\tu>or</u\tto\t3.0\np\tthe\tammon\t0.5\n")
        assertEquals(6.0, v.count("or"), 1e-9)
        assertEquals(0.0, v.count("ammon"), 1e-9)
        assertEquals(3.5, v.count("common"), 1e-9)
        assertEquals(3.0, v.pairCount("or", "to"), 1e-9)
        assertEquals(0.0, v.pairCount("the", "ammon"), 1e-9)
    }
}
