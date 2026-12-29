package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What a small sign in the margin is taken for: only a dot, a dash, a circle and a box are anything; the rest is yours. */
class MarginMarksTest {
    private val xh = 40.0
    private fun line(vararg p: Pair<Double, Double>) = InkStroke(p.toList().zipWithNext().flatMap { (a, b) -> (0..9).map { t ->
        InkPoint((xh * (a.first + (b.first - a.first) * t / 9)).toFloat(), (xh * (a.second + (b.second - a.second) * t / 9)).toFloat(), 0.5f, 0f, 0f, t.toLong()) } }, 0, 4f)
    private fun round(w: Double, h: Double, turns: Double = 1.0) = line(*(0..40).map { w / 2 * cos(2 * PI * turns * it / 40) to h / 2 * sin(2 * PI * turns * it / 40) }.toTypedArray())
    private fun says(vararg s: InkStroke) = MarginMarks.says(s.toList(), xh).text

    @Test fun shapes() {
        assertEquals("•", says(line(0.0 to 0.0, 0.1 to 0.1)))
        assertEquals("-", says(line(0.0 to 0.0, 0.9 to 0.05)))
        assertEquals("○", says(round(1.0, 1.05)))
        assertEquals("☐", says(line(0.0 to 0.0, 1.05 to 0.05, 1.0 to 1.0, 0.0 to 1.05, 0.05 to 0.0)))
        assertEquals("a box in four strokes", "☐", says(line(0.0 to 0.0, 1.0 to 0.0), line(1.0 to 0.0, 1.0 to 1.0), line(1.0 to 1.0, 0.0 to 1.0), line(0.0 to 1.0, 0.0 to 0.0)))
    }
    @Test fun anyOtherSignIsLeftAlone() {
        val x = arrayOf(line(0.0 to 0.0, 1.0 to 1.0), line(1.0 to 0.0, 0.0 to 1.0))
        for (s in listOf(x, x + line(0.5 to -0.1, 0.5 to 1.1), arrayOf(line(0.0 to 0.0, 1.0 to 0.5, 0.0 to 1.0)), arrayOf(line(0.5 to 0.0, 1.0 to 1.0, 0.0 to 1.0, 0.5 to 0.0)),
            arrayOf(round(1.0, 1.0, 0.6)), arrayOf(line(0.0 to 0.0, 0.0 to 1.0, 1.0 to 1.0)))) assertEquals(null, says(*s))
    }
    @Test fun aMarkKeepsItsInkAndItsTag() {
        val w = MarginMarks.word(listOf(line(0.0 to 0.0, 1.0 to 1.0)), xh)!!
        assertTrue(MarginMarks.isMark(w)); val d = Doc("a", 0, emptyList()).appendParagraph(listOf(w), 0)
        val over = d.remarked(w.id, listOf(line(1.0 to 0.0, 0.0 to 1.0)))
        assertEquals(2, over.words.single().main.size); assertTrue(over.words.single().main.all { it.tags[Tags.MARK] == "1" })
    }
}
