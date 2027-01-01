package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

/** Words that tidying used to bend out of shape: short ones with a tail, measured as if they stood on it. */
class StretchTest {
    private fun stroke(pts: List<Vec>) = InkStroke(resampleSpacing(pts, 1.0).mapIndexed { i, p -> InkPoint(p.x.toFloat(), p.y.toFloat(), 0.5f, 0f, 0f, i * 8L) }, 0, 3f)

    /** Like "of" or "up": one letter's foot on the line at 300, then a tail that turns well below it. [tail] is how deep. */
    private fun tailed(tail: Double = 45.0): DocWord {
        val s = stroke(listOf(Vec(100.0, 285.0), Vec(108.0, 270.0), Vec(112.0, 298.0), Vec(118.0, 300.0), Vec(130.0, 270.0), Vec(134.0, 299.0),
            Vec(142.0, 268.0), Vec(150.0, 300.0 + tail), Vec(156.0, 300.0 + tail - 6), Vec(158.0, 275.0), Vec(166.0, 270.0), Vec(172.0, 292.0)))
        return DocWord(Doc.newId(), listOf(s), emptyList(), LineMetrics(Line(1.6, 80.0), 100.0, 0.1, true))
    }
    private fun usual(x: Double, id: Long = Doc.newId()) = Fake.Style(originX = x, xh = 30.0, seed = id.toInt()).let { st ->
        DocWord(id, Fake.word("minimum", st).strokes, emptyList(), Fake.metrics(st))
    }

    @Test fun nobodyWritesOnACliff() {
        // the bottoms alone: two feet on the line and a tail
        for (tail in listOf(30.0, 45.0, 60.0)) for (unit in listOf(40.0, 60.0, 80.0)) {
            val m = Metrics.estimate(tailed(tail).main.map { it.points.vecs() }, unit)
            assertTrue("tail $tail unit $unit: ${m.baseline.slope}", abs(m.baseline.slope) <= Metrics.STEEPEST)
        }
    }

    @Test fun aWordOnTwoFeetAndATailStandsOnItsFeet() {
        // each bottom further down than the last, as in "up": the line through them all is steep
        val s = stroke(listOf(Vec(100.0, 270.0), Vec(106.0, 300.0), Vec(118.0, 272.0), Vec(121.0, 345.0), Vec(127.0, 272.0), Vec(136.0, 271.0), Vec(140.0, 290.0)))
        val m = Metrics.estimate(listOf(s.points.vecs()), 60.0)
        assertEquals(0.0, m.baseline.slope, 0.01)
        assertEquals(300.0, m.baseline.y(120.0), 3.0)
    }

    @Test fun anOldDocumentMendsItself() {
        val ws = listOf(usual(100.0), usual(500.0), tailed(), usual(900.0))
        val d = Doc("d", 0L, listOf(Paragraph(ws))).steadyMetrics()
        val m = d.words[2].metrics
        assertTrue("slope ${m.baseline.slope}", abs(m.baseline.slope) <= Metrics.STEEPEST)
        assertTrue("height ${m.xHeight}", m.xHeight in 20.0..50.0)
        for (k in listOf(0, 1, 3)) assertSame(ws[k], d.words[k])
        assertSame(d, d.steadyMetrics())
    }

    @Test fun aSteepLineLeavesTheWordAsWritten() {
        // even where no other word is there to measure it by
        val w = tailed()
        val out = Cleanup.apply(w.group.strokes, CleanupSettings(smoothing = 0.0), PageLayout(listOf(TextLine(listOf(w.group), w.metrics)), emptyList(), emptyList()), StyleTarget(25.0, 0.2, 1.2, 0.5))
        assertEquals(w.group.strokes[0].points.vecs(), out[0].points.vecs())
    }

    @Test fun tidyingNeverResizesAWordFar() {
        val st = Fake.Style(xh = 12.0)
        val w = Fake.word("minimum", st)
        val g = WordGroup(w.strokes, emptyList())
        val out = Cleanup.apply(w.strokes, CleanupSettings(size = 1.0, smoothing = 0.0, slant = 0.0, baseline = 0.0), PageLayout(listOf(TextLine(listOf(g), Fake.metrics(st))), emptyList(), emptyList()), StyleTarget(60.0, 0.2, 1.2, 0.5))
        val b = Box.of(out.flatMap { it.points.vecs() })!!
        assertEquals(Cleanup.MOST_RESIZED, b.width / g.box.width, 0.01)
    }

    @Test fun aWordKeptAtTheWrongSizeDoesNotPullTheAverage() {
        fun sample(seed: Int, k: Double = 1.0): WordSample {
            val st = Fake.Style(seed = seed, jitter = 0.5)
            return WordLibrary.sample(WordInk.fromStrokes(Fake.word("mill", st).strokes.take(1), Fake.metrics(st)), "mill", "t$seed").let { s ->
                s.copy(strokes = s.strokes.map { p -> p.map { it * k } }) }
        }
        fun size(l: WordLibrary) = Box.of(l.template("mill")!!.strokes.flatten())!!.let { max(it.width, it.height) }
        val fair = WordLibrary().apply { for (i in 1..5) add(sample(i)) }
        val odd = WordLibrary().apply { for (i in 1..5) add(sample(i)); add(sample(6, 4.0)) }
        assertNotNull(odd.template("mill"))
        assertEquals(size(fair), size(odd), 0.05 * size(fair))
    }

    /** [text] with its letters in even cells, every stroke by its id. */
    private fun cells(w: DocWord, text: String, letter: Double = 30.0): Map<Long, InkStroke> {
        val ink = WordInk.forText(w.group, w.metrics, text)
        return Monospace.applyLine(listOf(Monospace.LineWord(w.group, Aligner.align(ink, text, Fake.library("minuleagh")), ink.strokes)),
            w.group.strokes.associateBy { it.id }, 1.15, 1.0, w.metrics, letter)
    }
    private fun made(text: String, xh: Double = 30.0) = Fake.Style(xh = xh, slantDeg = 0.0).let { st -> DocWord(Doc.newId(), Fake.word(text, st).strokes.take(1), emptyList(), Fake.metrics(st)) }
    private fun wide(ss: Collection<InkStroke>) = Box.of(ss.flatMap { it.points.vecs() })!!.width

    @Test fun evenCellsAreAsWideInEveryWord() {
        // all tall letters: measured by itself, such a word takes their height for a small letter's
        val cell = 1.15 * 30
        for (t in listOf("ill", "all", "hill", "mill", "nine")) {
            val w = made(t)
            assertTrue("$t: ${wide(cells(w, t).values) / cell} cells for ${t.length} letters", wide(cells(w, t).values) < (t.length + 0.6) * cell)
        }
    }

    @Test fun aBarAcrossTheLettersStaysOverThem() {
        val w = made("nail"); val b = w.group.box
        val bar = Fake.line(b.maxX - 50, b.minY + 8, b.maxX + 4, b.minY + 6)
        val out = cells(DocWord(w.id, w.main + bar, emptyList(), w.metrics), "nail")
        val word = Box.of(out.getValue(w.main[0].id).points.vecs())!!; val now = Box.of(out.getValue(bar.id).points.vecs())!!
        assertEquals("its end over the same letter", 4.0, now.maxX - word.maxX, 6.0)
        assertTrue("as long as the letters under it: ${now.width}", now.width in 40.0..90.0)
    }

    @Test fun lettersNotFoundForSureAreLeftAlone() {
        // read as something else entirely: no cells for letters that aren't there
        val w = made("nine")
        for ((id, s) in cells(w, "hallelujah")) assertEquals(wide(w.main.filter { it.id == id }), wide(listOf(s)), 0.01)
    }
}
