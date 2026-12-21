package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A 4 written as two strokes, a line plus a small L that runs into it (voidfemme's 4), is one
 * glyph: both strokes are its ink, alignment gives it both, and its shape is matched
 * whichever stroke came first. Before, the small L was taken for a dot, or left over, and
 * the 4 was only its line.
 */
class DigitGlyphsTest {
    private val xh = 40.0
    private val baseY = 300.0
    private val metrics = LineMetrics(Line(0.0, baseY), xh, 0.0, true)
    private var clock = 10_000L

    /** A stroke through points in x-heights (y = 0 baseline, -1 x-height, y grows down), filled in densely. */
    private fun stroke(vararg v: Double): InkStroke {
        val corners = (v.indices step 2).map { Vec(v[it], v[it + 1]) }
        val pts = ArrayList<InkPoint>()
        for (k in 0 until corners.size - 1) {
            val a = corners[k]; val b = corners[k + 1]
            val n = maxOf(2, (a.dist(b) * 12).toInt())
            for (i in 0 until n) {
                val p = lerp(a, b, i.toDouble() / n)
                clock += 8
                pts.add(InkPoint((100 + p.x * xh).toFloat(), (baseY + p.y * xh).toFloat(), 0.5f, 0f, 0f, clock))
            }
        }
        val last = corners.last()
        clock += 8
        pts.add(InkPoint((100 + last.x * xh).toFloat(), (baseY + last.y * xh).toFloat(), 0.5f, 0f, 0f, clock))
        clock += 300
        return InkStroke(pts, 0, 4f)
    }

    /** The tall line of a 4, from above the x-height to a little under the baseline. */
    private fun line() = stroke(0.6, -2.0, 0.55, 0.25)

    /** The small L: down, then right across the line. */
    private fun smallL() = stroke(0.3, -1.4, 0.25, -0.95, 0.8, -0.95)

    @Test fun smallLIsPartOfTheFour() {
        val line = line()
        val l = smallL()
        val (main, minor) = GlyphParts.split(listOf(line), listOf(l), metrics)
        assertEquals(listOf(line, l), main)
        assertTrue(minor.isEmpty())
        val ink = WordInk.from(WordGroup(listOf(line), listOf(l)), metrics)
        assertEquals(2, ink.strokes.size)
        assertTrue(ink.marks!!.isEmpty())
    }

    @Test fun barsDotsAndAccentsStayMarks() {
        val stem = stroke(0.3, -1.8, 0.35, 0.0)
        val cross = stroke(0.0, -1.0, 0.8, -1.05)             // a t-cross: straight
        val dot = stroke(0.33, -1.85, 0.36, -1.9, 0.34, -1.93) // a dot on its top: too small
        val breve = InkStroke((0..10).map { k ->
            val a = Math.PI * k / 10
            clock += 8
            InkPoint((100 + (0.35 - 0.25 * kotlin.math.cos(a)) * xh).toFloat(), (baseY + (-1.9 + 0.2 * kotlin.math.sin(a)) * xh).toFloat(), 0.5f, 0f, 0f, clock)
        }, 0, 4f)                                              // bent and touching, but above the x-height
        for (m in listOf(cross, dot, breve)) assertFalse(GlyphParts.isPart(m, listOf(stem), metrics))
        // bent and the right size, but nowhere near the ink: a mark of its own
        val apart = stroke(2.3, -1.4, 2.25, -0.95, 2.8, -0.95)
        assertFalse(GlyphParts.isPart(apart, listOf(stem), metrics))
    }

    @Test fun twoStrokeFourIsMatchedWholeInEitherOrder() {
        // learn a 4 written L first...
        val lFirst = WordInk.from(WordGroup(listOf(stroke(0.3, -1.4, 0.25, -0.95, 0.8, -0.95), line()), emptyList()), metrics)
        val a0 = Aligner.align(lFirst, "4", null, Aligner.PROMPT)
        assertEquals(0, a0.letters.single().start)
        assertEquals(lFirst.size, a0.letters.single().end)
        val lib = LetterLibrary()
        for (s in Aligner.samples(lFirst, a0, Form.CURSIVE, "t", acceptWeak = true)) lib.add(s)
        // ...and read one written line first: the same 4, the whole of it
        val lineFirst = WordInk.from(WordGroup(listOf(line()), listOf(smallL())), metrics)
        assertEquals(2, lineFirst.strokes.size)
        val a1 = Aligner.align(lineFirst, "4", lib, Aligner.PROMPT)
        val four = a1.letters.single()
        assertEquals(0, four.start)
        assertEquals(lineFirst.size, four.end)
        assertEquals(LetterStatus.GOOD, four.status)
        // its sample is kept with the strokes left to right, as the library has them
        val kept = Aligner.samples(lineFirst, a1, Form.CURSIVE, "t").single()
        assertTrue(kept.points.first().x < 0.2)
    }

    @Test fun aTallFourFitsWhole() {
        // a 4 in one stroke, four x-heights tall: L, up, and back down the line
        val tall = stroke(0.4, -2.7, 0.0, -1.2, 1.1, -1.2, 1.0, -4.0, 0.9, 0.4)
        val ink = WordInk.from(WordGroup(listOf(tall), emptyList()), metrics)
        assertTrue(pathLength(ink.norm) > AlignParams().maxLetterPath)
        val four = Aligner.align(ink, "4", null, Aligner.PROMPT).letters.single()
        assertEquals(0, four.start)
        assertEquals(ink.size, four.end)
    }

    @Test fun leftToRightPutsStrokesInOrder() {
        val pts = listOf(Vec(1.0, 0.0), Vec(1.0, -1.0), Vec(0.0, -1.0), Vec(0.0, 0.0))
        val sorted = Shape.leftToRight(pts, intArrayOf(2))
        assertNotNull(sorted)
        assertEquals(listOf(Vec(0.0, -1.0), Vec(0.0, 0.0), Vec(1.0, 0.0), Vec(1.0, -1.0)), sorted)
        assertEquals(null, Shape.leftToRight(sorted!!, intArrayOf(2)))
        assertEquals(null, Shape.leftToRight(pts, IntArray(0)))
    }
}
