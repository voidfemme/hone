package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.*
import org.junit.Test

class RubbingTest {
    private fun line(n: Int = 11, y: Float = 0f) = InkStroke((0 until n).map { InkPoint(it * 10f, y, 0.5f, 0f, 0f, it * 5L) }, 0, 2f)

    @Test fun onlyWhatIsUnderItGoes() {
        val s = line()
        val g = Rubbing.under(s.points, 50f, -20f, 50f, 20f, 8f)
        assertEquals(1, g.size); assertEquals(4.2, g[0].start, 0.15); assertEquals(5.8, g[0].endInclusive, 0.15)
        val l = Rubbing.left(s, g)
        assertEquals(2, l.size)
        assertEquals(0f, l[0].points.first().x, 0f); assertEquals(42f, l[0].points.last().x, 1.5f)
        assertEquals(58f, l[1].points.first().x, 1.5f); assertEquals(100f, l[1].points.last().x, 0f)
        assertTrue(l.all { it.tags[Rubbing.CUT] == "1" && it.id != s.id })
    }

    @Test fun aFastRubMissesNothingBetweenItsPoints() {
        val s = InkStroke(listOf(InkPoint(0f, 0f, .5f, 0f, 0f, 0), InkPoint(1000f, 0f, .5f, 0f, 0f, 9)), 0, 2f)
        assertEquals(1, Rubbing.under(s.points, 500f, -300f, 500f, 300f, 5f).size)
        assertTrue(Rubbing.under(s.points, 500f, 20f, 600f, 20f, 5f).isEmpty())
    }

    @Test fun theSameStretchOfTheInkAsWritten() {
        val s = line(); val shown = s.withPoints(s.points.map { it.copy(x = it.x * 0.5f + 300f, y = it.y + 40f) })
        val l = Rubbing.left(s, Rubbing.under(shown.points, 325f, 40f, 325f, 40f, 4f))
        assertEquals(42f, l[0].points.last().x, 1.5f); assertEquals(58f, l[1].points.first().x, 1.5f)
    }

    @Test fun allOfItAndADot() {
        val s = line()
        assertTrue(Rubbing.left(s, Rubbing.under(s.points, 0f, 0f, 100f, 0f, 5f)).isEmpty())
        val dot = InkStroke(listOf(InkPoint(5f, 5f, .5f, 0f, 0f, 0)), 0, 2f)
        assertTrue(Rubbing.left(dot, Rubbing.under(dot.points, 7f, 5f, 7f, 5f, 4f)).isEmpty())
        assertEquals(listOf(s), Rubbing.left(s, emptyList()))
    }
}
