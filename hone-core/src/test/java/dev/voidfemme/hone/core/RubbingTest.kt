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

    @Test fun rubbingTheSameSpotAddsNothing() {
        val s = line(); val g = Rubbing.under(s.points, 50f, -20f, 50f, 20f, 8f)
        val once = Rubbing.joined(s, g)
        assertEquals(once, Rubbing.joined(s, once + g + g))
        // more beside it is one longer stretch, and a crumb left between two goes with them
        assertEquals(1, Rubbing.joined(s, g + Rubbing.under(s.points, 60f, 0f, 60f, 0f, 8f)).size)
        assertEquals(listOf(1.0..5.0), Rubbing.joined(s, listOf(3.05..5.0, 1.0..3.0)))
        assertEquals(listOf(0.0..10.0), Rubbing.joined(s, listOf(0.05..9.95)))
        assertEquals(listOf(0.0..10.0), Rubbing.joined(s, listOf(0.0..1e9)))
    }

    @Test fun joinedLeavesWhatAllTheTouchesLeave() {
        val r = java.util.Random(3)
        repeat(200) {
            var x = 0f; var y = 0f
            val s = InkStroke(List(40) { x += r.nextFloat() * 12 - 3; y += r.nextFloat() * 12 - 6; InkPoint(x, y, .5f, 0f, 0f, it.toLong()) }, 0, 2f)
            val all = ArrayList<ClosedRange<Double>>(); var joined = emptyList<ClosedRange<Double>>()
            repeat(6) {
                val a = s.points[r.nextInt(40)]; val b = s.points[r.nextInt(40)]
                val g = Rubbing.under(s.points, a.x, a.y, b.x, b.y, 4f); all += g; joined = Rubbing.joined(s, joined + g)
            }
            val one = Rubbing.left(s, all); val two = Rubbing.left(s, joined)
            assertEquals(one.size, two.size)
            for (i in one.indices) assertEquals(one[i].points, two[i].points)
            assertEquals(two.size, Rubbing.kept(40, joined).size)
        }
    }

    @Test fun whatIsNewSinceLastTime() {
        assertEquals(listOf(1.0..2.0, 4.0..5.0), Rubbing.without(listOf(1.0..5.0), listOf(2.0..4.0)))
        assertEquals(emptyList<Any>(), Rubbing.without(listOf(2.0..3.0), listOf(1.0..5.0)))
        assertEquals("a dot", emptyList<Any>(), Rubbing.kept(1, listOf(0.0..0.0)))
    }
}
