package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Numbers digit by digit: never a word of their own, and matched to each other when tidied. */
class DigitsTest {
    private fun form(text: String, source: String = "a") = WordSample(text, listOf(listOf(Vec(0.0, -1.0), Vec(0.5, 0.0), Vec(1.0, -1.0))), source)

    @Test fun aNumberIsNeverAWord() {
        val lib = WordLibrary()
        for (t in listOf("7", "2024", "10:30", "$5", "2nd", "-4")) { assertFalse(t, WordLibrary.isForm(t)); assertFalse(t, lib.add(form(t))); assertNull(lib.put(form("x"), form(t))) }
        assertTrue("an emoji is one drawing", lib.add(form("1\uFE0F\u20E3"))); assertTrue(lib.add(form("rose")))
        assertEquals("nothing is lost by moving it there", 0, lib.relabel(lib.samples("rose"), "1999")); assertEquals(1, lib.samples("rose").size)
        // as older versions kept them
        val old = lib.toTsv() + "2024\tdoc-1\t0.0,0.0;1.0,1.0\n"
        assertEquals(listOf("2024\tdoc-1\t0.0,0.0;1.0,1.0"), WordLibrary.oddLines(old)); assertEquals(lib.words, WordLibrary.fromTsv(old).words)
    }

    @Test fun aNumberKeptByHandLeavesItsDigits() {
        val letters = LetterLibrary(); val words = WordLibrary()
        val one = listOf(Vec(0.0, -2.0), Vec(0.1, 0.0)); val two = listOf(Vec(0.5, -2.0), Vec(0.6, 0.0))
        val k = Forms(letters, words).keep(WordSample("17", listOf(one, two), "by-hand"), Recording("17", listOf(one, two), WordCut(listOf(0, 1), listOf(0, 2), listOf(setOf(0), setOf(1)))))!!
        assertEquals(2, k.added); assertEquals(setOf("1", "7"), letters.chars.toSet()); assertEquals(0, words.size)
        assertTrue("they belong to no word", letters.all().all { it.of == "" && it.word == "17" })
    }

    // ---- matched to each other ----

    private var ids = 1L
    /** A box of a digit: from [x], [w] wide, [h] tall, its foot [up] above the line at 200. */
    private fun digit(x: Double, w: Double, h: Double, up: Double = 0.0) = listOf(x to 200 - up - h, x + w to 200 - up - h, x + w / 2 to 200 - up, x to 200 - up - h / 2)
    private fun stroke(ps: List<Pair<Double, Double>>) = InkStroke(ps.zipWithNext().flatMap { (a, b) -> (0..4).map { k -> InkPoint((a.first + (b.first - a.first) * k / 5).toFloat(), (a.second + (b.second - a.second) * k / 5).toFloat(), 0.5f, 0f, 0f, 0L) } } + InkPoint(ps.last().first.toFloat(), ps.last().second.toFloat(), 0.5f, 0f, 0f, 0L), -0x1000000, 3f, ids++)
    private fun InkStroke.box() = Box.of(points.vecs())!!
    private fun number(text: String, vararg ds: InkStroke): Digits.Number {
        val g = Layout.parted(ds.toList()).let { WordGroup(ds.toList(), emptyList()) }; var at = 0
        val ink = WordInk.fromStrokes(ds.toList(), LineMetrics(Line(0.0, 200.0), 30.0, 0.0, true))
        val a = WordAlignment(text, ds.mapIndexed { i, s -> LetterMatch(text[i], i, at, at + s.points.size, 0.0, null, LetterStatus.GOOD).also { at += s.points.size } }, emptyList(), 0.0)
        return Digits.Number.of(g, text) { ink to a }!!
    }
    private fun uneven() = number("1470", stroke(digit(100.0, 8.0, 40.0)), stroke(digit(120.0, 24.0, 66.0, 10.0)), stroke(digit(147.0, 22.0, 50.0, -8.0)), stroke(digit(190.0, 30.0, 52.0)))

    @Test fun neighboursComeOutEquallyTallOnTheLineAndKeepTheirShape() {
        val n = uneven(); assertEquals(listOf(40.0, 66.0, 50.0, 52.0), n.heights.map { Math.round(it).toDouble() })
        val r = n.set(emptyMap(), 200.0, 52.0, 1.0, 1.0, null)!!; val b = r.strokes.map { it.box() }
        for ((i, x) in b.withIndex()) {
            assertEquals("as tall", 52.0, x.height, 0.1); assertEquals("on the line", 200.0, x.maxY, 0.1)
            val w = n.ink[i].box(); assertEquals("its own shape", w.width / w.height, x.width / x.height, 0.01); assertEquals(n.ink[i].points.size, r.strokes[i].points.size); assertEquals(n.ink[i].id, r.strokes[i].id)
        }
        val gaps = b.zipWithNext { p, q -> q.minX - p.maxX }; assertEquals("even gaps $gaps", gaps.min(), gaps.max(), 0.1); assertTrue(gaps.min() > 0)
        // not at all when tidying leaves sizes as they are
        val same = n.set(emptyMap(), 200.0, 52.0, 0.0, 0.0, null)!!; for ((i, s) in same.strokes.withIndex()) { assertEquals(n.ink[i].box().height, s.box().height, 0.01); assertEquals(n.ink[i].box().minX, s.box().minX, 0.01) }
        // tidying's own settings are all the way
        assertEquals(1.0, Digits.eager(CleanupSettings().size), 0.0); assertEquals(0.0, Digits.eager(0.0), 0.0)
    }

    @Test fun eachStandsInASquareOfItsOwn() {
        val cell = 34.5; val r = uneven().set(emptyMap(), 200.0, 52.0, 1.0, 1.0, cell)!!
        assertEquals(4 * cell, r.to!! - r.from!!, 1e-6)
        for ((i, s) in r.strokes.withIndex()) { assertEquals("the middle of square $i", r.from!! + (i + 0.5) * cell, s.box().centerX, 0.05); assertTrue(s.box().width < cell) }
        // larger writing takes two squares a digit
        val big = uneven().set(emptyMap(), 200.0, 90.0, 1.0, 1.0, cell)!!; assertEquals(8 * cell, big.to!! - big.from!!, 1e-6)
    }

    @Test fun aPowerStaysSmallAndRaised() {
        val n = number("102", stroke(digit(100.0, 8.0, 50.0)), stroke(digit(120.0, 28.0, 50.0)), stroke(digit(152.0, 12.0, 24.0, 34.0)))
        val b = n.set(emptyMap(), 200.0, 50.0, 1.0, 1.0, null)!!.strokes.map { it.box() }
        assertEquals(24.0, b[2].height, 0.5); assertEquals(166.0, b[2].maxY, 0.5)
    }

    @Test fun joinedDigitsStayJoined() {
        val s = stroke(digit(100.0, 20.0, 40.0) + digit(126.0, 20.0, 60.0)); val n0 = 20
        val g = WordGroup(listOf(s), emptyList()); val ink = WordInk.fromStrokes(listOf(s), LineMetrics(Line(0.0, 200.0), 30.0, 0.0, true))
        val a = WordAlignment("44", listOf(LetterMatch('4', 0, 0, n0, 0.0, null, LetterStatus.GOOD), LetterMatch('4', 1, n0, s.points.size, 0.0, null, LetterStatus.GOOD)), emptyList(), 0.0)
        val out = Digits.Number.of(g, "44") { ink to a }!!.set(emptyMap(), 200.0, 50.0, 1.0, 1.0, null)!!.strokes.single()
        fun far(s: InkStroke) = s.points.vecs().zipWithNext { p, q -> p.dist(q) }.max()
        assertTrue("no jump: ${far(out)} after ${far(s)}", far(out) < 2 * far(s))
    }

    @Test fun numbersWithOnlySignsBetweenThemMatchToo() {
        val a = number("7", stroke(digit(0.0, 20.0, 40.0))); val b = number("7", stroke(digit(0.0, 20.0, 60.0))); val c = number("7", stroke(digit(0.0, 20.0, 50.0)))
        val t = Digits.tall(listOf(a, b, null, c), 50.0, 0.0); assertEquals(t[0], t[1]); assertNull(t[2]); assertEquals(50.0, t[3]!!, 0.1); assertTrue(t[0]!! in 40.0..60.0)
        assertEquals("nearer the page's own", 50.0, Digits.tall(listOf(a), 50.0, 1.0)[0]!!, 0.1)
    }

    @Test fun onThePageTheSquaresAreTheGrids() {
        val xh = 30.0; val cell = 1.15
        fun doc(x: Double, ds: String): Pair<DocWord, Digits.Number> {
            var at = x; val st = ds.mapIndexed { i, _ -> val w = 8.0 + 9 * (i % 3); stroke(digit(at, w, 50.0)).also { at += w + 5 } }
            return (Doc.capture(st).single() as DocWord).copy(text = WordText(ds, "en", 1.0, confirmed = true)) to number(ds, *st.toTypedArray())
        }
        val rows = listOf(doc(100.0, "168"), doc(137.0, "45")); var d = Doc.empty("s"); for ((w, _) in rows) d = d.appendParagraph(listOf(w), 0)
        val shown = HashMap<Long, InkStroke>(); val frames = HashMap(d.rawFrames())
        for ((w, n) in rows) { val r = n.set(emptyMap(), 200.0, 50.0, 1.0, 1.0, cell * xh)!!; r.strokes.forEach { shown[it.id] = it }; frames[w.group.key] = frames.getValue(w.group.key).copy(from = r.from, to = r.to) }
        val r = Flow.place(d.toFlow(), shown, frames, FlowSettings(width = 1400.0, xHeight = xh, grid = cell), xh, 1.2)
        val left = 2.0 * xh; val mid = r.strokes.map { (it.box().centerX - left) / (cell * xh) }
        assertEquals("6 over 4, 8 over 5", mid.subList(1, 3).map { Math.round(it * 100) }, mid.subList(3, 5).map { Math.round(it * 100) })
        for (m in mid) assertEquals("the middle of a square", 0.5, m - kotlin.math.floor(m), 0.01)
    }

    // ---- words without their punctuation ----

    private fun l(x: Double) = listOf(Vec(x, -2.0), Vec(x + 0.05, -1.0), Vec(x + 0.1, 0.0))
    private val comma = listOf(Vec(1.3, -0.1), Vec(1.2, 0.3))

    @Test fun aWordIsKeptWithoutThePunctuationRoundIt() {
        for ((said, word) in listOf("hello," to "hello", "hello-" to "hello", "'hello'" to "hello", "don't" to "don't", "(a)" to "a", "..." to "", "1\uFE0F\u20E3" to "1\uFE0F\u20E3")) assertEquals(word, WordLibrary.bare(said))
        assertFalse(WordLibrary.isForm("hello,")); assertTrue(WordLibrary.isForm("don't")); assertEquals(1, WordLibrary.before("'hello'"))
        val letters = LetterLibrary(); val words = WordLibrary(); val f = Forms(letters, words)
        val quote = listOf(Vec(0.0, -2.0), Vec(0.0, -1.5))
        val r = Recording("'ll,", listOf(quote, l(0.4), l(0.8), comma), WordCut(listOf(0, 1, 2, 3), listOf(0, 2, 5, 8), listOf(setOf(0), setOf(1), setOf(2), setOf(3))))
        f.keep(WordSample("'ll,", r.strokes, "by-hand"), r)
        val w = words.samples("ll").single(); assertEquals(setOf("ll"), words.words); assertEquals(2, w.strokes.size); assertEquals("from its own beginning", 0.0, w.strokes.flatten().minOf { it.x }, 1e-9)
        assertEquals(listOf(0, 1), letters.samples("l").map { it.at }); assertTrue(letters.samples("l").all { it.of == w.id && it.word == "ll" }); assertEquals("", letters.samples(",").single().of)
        assertEquals("they find each other", 1, f.wordOf(letters.samples("l")[1])!!.second)
        // a pen that goes straight on into the mark is cut where the mark begins
        val long = l(0.0) + listOf(Vec(0.3, 0.0), Vec(0.6, -0.5), Vec(0.9, -0.5)); val on = Recording("l-", listOf(long), WordCut(listOf(0), listOf(0, 3), listOf(setOf(0), setOf(1)))).only(0..0)!!
        assertEquals(l(0.0), on.strokes.single()); assertEquals("l", on.text)
        assertNull("one mark that is both can't be cut", Recording("l-", listOf(long), WordCut(listOf(0), listOf(0), listOf(setOf(0, 1)))).only(0..0))
    }

    @Test fun aLetterNamedWithTwoIsThoseTwo() {
        for ((t, several) in listOf("t" to false, "th" to true, "\u0438\u0306" to false, "1\uFE0F\u20E3" to false, "" to false, "l," to true)) assertEquals(t, several, WordLibrary.isSeveral(t))
        val letters = LetterLibrary(); val words = WordLibrary(); val f = Forms(letters, words)
        letters.add(LetterSample("t", Form.CURSIVE, l(0.0), true, "a", marks = listOf(l(0.5)), word = "all"))
        val (w, r) = f.several(letters.samples("t").single(), "ll")!!
        assertEquals(2, f.keep(w, r.filled().first, asWord = false, within = "all")!!.added)
        assertEquals(2, letters.samples("l").size); assertTrue("where they were written", letters.samples("l").all { it.word == "all" && it.of == "" }); assertEquals(0, words.size)
    }

    @Test fun aSliverOfAStrokeGoesWithTheRestOfIt() {
        val s = listOf(List(10) { Vec(0.0, -it / 5.0) }, List(10) { Vec(1.0, -it / 5.0) })
        fun cut(at: List<Int>, vararg owners: Int) = Recording("th", s, WordCut(listOf(0, 1), at, owners.map { setOf(it) })).settled().cut
        assertEquals("the end of the first stroke", WordCut(listOf(0, 1), listOf(0, 10), listOf(setOf(0), setOf(1))), cut(listOf(0, 9, 10), 0, 1, 1))
        assertEquals("the beginning of the second", WordCut(listOf(0, 1), listOf(0, 10), listOf(setOf(0), setOf(1))), cut(listOf(0, 10, 11), 0, 0, 1))
        assertEquals("all there is of it stays", listOf(0, 9), cut(listOf(0, 9), 0, 1).at)
        assertEquals("half a stroke is no sliver", listOf(0, 5, 10), cut(listOf(0, 5, 10), 0, 1, 1).at)
    }

    @Test fun theMarksOfAnOldWordAreKeptToo() {
        val letters = LetterLibrary(); val words = WordLibrary(); val f = Forms(letters, words); val dash = listOf(Vec(1.3, -0.5), Vec(1.5, -0.5), Vec(1.8, -0.5))
        val old = WordSample("ll-", listOf(l(0.0), l(0.5), dash), "a", cut = WordCut(listOf(0, 1, 2), listOf(0, 3, 6), listOf(setOf(0), setOf(1), setOf(2))))
        assertTrue(f.keepBare(old)); assertEquals(setOf("ll"), words.words); assertEquals(listOf("-"), letters.chars.toList())
        assertTrue("a mark by itself is no word", f.keepMark(WordSample("\u2014", listOf(dash), "a"))); assertEquals(1, letters.samples("\u2014").size); assertFalse(f.keepMark(WordSample("a", listOf(dash), "a")))
        // an apostrophe makes it another word
        assertTrue(words.add(form("dont"))); assertTrue(words.add(form("don't"))); assertEquals(setOf("dont", "don't", "ll"), words.words)
        for ((t, yes) in listOf("don't" to true, "dont" to true, "well-known" to true, "and/or" to false, "don't," to false)) assertEquals(t, yes, WordLibrary.isWord(t))
    }

    @Test fun aWordAndItsPunctuationAreWrittenTogetherAgain() {
        val words = WordLibrary(); repeat(6) { words.add(WordSample("ll", listOf(l(0.0), l(0.5)), "s$it")) }
        val p = Synth.typed("ll,", LetterLibrary(), words).paths!!; assertTrue("${p.size}", p.size >= 3); assertTrue("the comma after it", p.last().minOf { it.x } > 0.6)
    }
}
