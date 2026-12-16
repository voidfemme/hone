package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SteadyTest {
    private var id = 1L
    /** A word of small letters between [x0] and [x1] on baseline [base], x-height [xh]; measured as [measured]. */
    private fun word(x0: Double, x1: Double, base: Double, xh: Double, measured: Double, tall: Boolean = false): DocWord {
        val pts = (0..40).map { k ->
            val x = x0 + (x1 - x0) * k / 40
            val y = base - (if (k % 8 < 4) xh else 0.0) - (if (tall && k % 16 == 2) xh else 0.0)
            InkPoint(x.toFloat(), y.toFloat(), 0.5f, 0f, 0f, k * 8L)
        }
        return DocWord(id++, listOf(InkStroke(pts, 0, 3f, id++)), emptyList(), LineMetrics(Line(0.0, base), measured, 0.0, true))
    }
    private fun dot(x: Double, base: Double, measured: Double) =
        DocWord(id++, listOf(InkStroke(listOf(InkPoint(x.toFloat(), (base - 2).toFloat(), 0.5f, 0f, 0f, 0L)), 0, 3f, id++)), emptyList(),
            LineMetrics(Line(0.0, base - 40), measured, 0.0, false))

    @Test fun anOddWordTakesTheUsualHeightAndItsInksBaseline() {
        val ws = listOf(word(0.0, 100.0, 300.0, 30.0, 30.0), word(130.0, 220.0, 300.0, 30.0, 29.0),
            // measured at its ascenders, and its baseline put a letter too high
            word(250.0, 330.0, 300.0, 30.0, 62.0, tall = true).let { it.copy(metrics = it.metrics.copy(baseline = Line(0.0, 270.0))) },
            word(360.0, 440.0, 300.0, 30.0, 31.0))
        val d = Doc("d", 0L, listOf(Paragraph(ws)), emptyList()).steadyMetrics()
        val odd = d.words[2]
        assertEquals(30.0, odd.metrics.xHeight, 1.0)
        assertEquals(300.0, odd.metrics.baseline.y(290.0), 4.0)
        // the others untouched
        for (k in listOf(0, 1, 3)) assertSame(ws[k], d.words[k])
    }

    @Test fun aMarkRightAfterAWordSitsOnItsLine() {
        val ws = listOf(word(0.0, 100.0, 300.0, 30.0, 30.0), word(130.0, 220.0, 300.0, 30.0, 30.0), dot(226.0, 300.0, 2.0))
        val d = Doc("d", 0L, listOf(Paragraph(ws)), emptyList()).steadyMetrics()
        assertEquals(ws[1].metrics, d.words[2].metrics.copy(confident = true))
    }

    @Test fun aParagraphWrittenLargerKeepsItsSize() {
        val heading = listOf(word(0.0, 200.0, 100.0, 55.0, 55.0), word(230.0, 400.0, 100.0, 55.0, 54.0), word(430.0, 520.0, 100.0, 55.0, 56.0))
        val body = (0 until 6).map { k -> word(k * 120.0, k * 120.0 + 100, 300.0, 30.0, 30.0) }
        val doc = Doc("d", 0L, listOf(Paragraph(heading), Paragraph(body)), emptyList())
        assertSame(doc, doc.steadyMetrics())
    }

    @Test fun nothingToFixGivesTheSameDocument() {
        val doc = Doc("d", 0L, listOf(Paragraph((0 until 5).map { k -> word(k * 120.0, k * 120.0 + 100, 300.0, 30.0, 28.0 + k) })), emptyList())
        assertSame(doc, doc.steadyMetrics())
        assertTrue(doc.steadyMetrics().steadyMetrics() === doc)
    }
}
