package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The whole chain on a realistic line, with measured (not given) metrics. */
class PipelineTest {

    @Test fun layoutThenAlignThenLearnThenClean() {
        val style = Fake.Style(slantDeg = 18.0, tilt = 0.03, jitter = 0.8, xh = 36.0)
        val texts = listOf("lineman", "gamine", "mule")
        var x = 100.0
        val words = texts.mapIndexed { i, t ->
            Fake.word(t, style.copy(originX = x, baseY = 300.0 + 0.03 * (x - 100.0), seed = i)).also {
                x += Fake.normalized(t).first.maxOf { p -> p.x } * style.xh + 60.0
            }
        }
        val strokes = words.flatMap { it.strokes }
        val layout = Layout.analyze(strokes)
        assertEquals(1, layout.lines.size)
        assertEquals(3, layout.words.size)
        val metrics = layout.lines[0].metrics

        // cold start: priors only, then learn from the aligned words as if you'd checked them
        val lib = LetterLibrary()
        for ((g, t) in layout.words.zip(texts)) {
            val ink = WordInk.from(g, metrics)
            val a = Aligner.align(ink, t, null)
            assertEquals("all letters placed in $t", 0, a.missingCount)
            Aligner.samples(ink, a, Form.CURSIVE, "prompt", acceptWeak = true).forEach { lib.add(it) }
        }
        assertTrue(lib.chars.containsAll("linemagu".map { it.toString() }))

        // with the library, the same words mostly come back GOOD
        val good = layout.words.zip(texts).map { (g, t) -> Aligner.align(WordInk.from(g, metrics), t, lib).goodFraction }
        assertTrue("good fractions $good", good.average() > 0.7)

        // cleanup and monospace run on top without breaking anything
        val clean = Cleanup.apply(strokes, CleanupSettings(), layout)
        assertEquals(strokes.map { it.points.size }, clean.map { it.points.size })
        val lineWords = layout.words.zip(texts).map { (g, t) -> Monospace.LineWord(g, Aligner.align(WordInk.from(g, metrics), t, lib)) }
        val mono = Monospace.applyLine(lineWords, clean.associateBy { it.id }, 1.15, 0.8)
        assertEquals(strokes.size, mono.size)
        assertTrue(mono.values.all { s -> s.points.all { it.x.isFinite() && it.y.isFinite() } })
    }

    @Test fun readsMixedEnglishAndRussianLine() {
        val lib = Fake.library("nuiтпи")
        val en = Fake.word("nun", Fake.Style(originX = 100.0))
        val ru = Fake.word("тип", Fake.Style(originX = 300.0, seed = 4))
        val layout = Layout.analyze(en.strokes + ru.strokes)
        val m = layout.lines[0].metrics
        val readings = listOf(Reading("nun", "en"), Reading("пип", "ru"), Reading("тип", "ru"), Reading("mun", "en"))
        val picks = layout.words.map { Reader.choose(WordInk.from(it, m), readings, lib)?.reading?.text }
        assertEquals(listOf("nun", "тип"), picks)
    }
}
