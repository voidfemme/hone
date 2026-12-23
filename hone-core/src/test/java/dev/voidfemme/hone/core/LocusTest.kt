package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Speed
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class LocusTest {
    private fun v(x: Number, y: Number) = Vec2(x.toFloat(), y.toFloat())
    private val circle = Locus.Circle(v(100, 100), 50f)
    private val chain = Locus.Chain(v(200, 200), listOf(Locus.Arm(80f, 0.3f, 1.0), Locus.Arm(30f, 1.2f, -5.0 / 3)), 3, true)
    private val loop = Locus.Loop(listOf(v(100, 100), v(160, 100)), 160.0)

    @Test fun measures() {
        assertEquals(2 * PI * 50, circle.length, 1e-3)
        assertEquals(10f, circle.distance(v(160, 100)), 1e-3f)
        assertEquals(50.0, Locus.Line(v(0, 0), v(30, 40)).length, 1e-4)
        assertEquals(45.0, Locus.Line(v(0, 100), v(100, 0)).slope, 1e-4)
        assertEquals(45.0, Locus.Line(v(100, 0), v(0, 100)).slope, 1e-4)
        assertEquals(-45.0, Locus.Line(v(0, 0), v(100, 100)).slope, 1e-4)
        assertEquals(90.0, Locus.Line(v(5, 0), v(5, 9)).slope, 1e-4); assertEquals(90.0, Locus.Line(v(5, 9), v(5, 0)).slope, 1e-4)
        // pins 60 apart, 100 of string left for the two sides: half the long way 50, half the short way 40
        assertEquals(50.0, loop.halves!!.first, 1e-6); assertEquals(40.0, loop.halves!!.second, 1e-6)
        assertEquals(283.62, loop.length, 0.3)
    }

    @Test fun pointsLieOnTheLineAndClose() {
        for (l in listOf(circle, chain, loop)) {
            val p = l.points(1.5f)
            assertEquals(p.first(), p.last())
            assertTrue(p.zipWithNext().all { (a, b) -> a.distanceTo(b) <= 1.6f })
        }
        assertTrue(circle.points().all { circle.distance(it) < 0.01f })
    }

    @Test fun whereTheyCross() {
        fun near(p: List<Vec2>, vararg q: Vec2) { assertEquals("$p", q.size, p.size); for (a in q) assertTrue("$a in $p", p.any { it.distanceTo(a) < 0.1f }) }
        near(circle.meets(Locus.Circle(v(160, 100), 50f)), v(130, 60), v(130, 140))
        near(circle.meets(Locus.Circle(v(180, 100), 30f)), v(150, 100))   // they touch
        near(circle.meets(Locus.Circle(v(120, 100), 30f)), v(150, 100))   // one inside
        near(circle.meets(Locus.Circle(v(300, 100), 30f))); near(circle.meets(circle))
        near(circle.meets(Locus.Line(v(0, 100), v(120, 100))), v(50, 100))   // it ends inside
        near(Locus.Line(v(0, 0), v(10, 10)).meets(Locus.Line(v(0, 10), v(10, 0))), v(5, 5))
        near(loop.meets(Locus.Line(v(0, 100), v(300, 100))), v(80, 100), v(180, 100))
        // the same line, kept and put back a hair away
        near(circle.meets(Locus.Circle(v(100.02, 99.99), 50.01f))); near(chain.meets(chain.placed(v(0.03, 0), 1f)))
        assertEquals(circle.meets(loop).size, loop.meets(circle).size)
    }

    @Test fun aChainDrawsWhatThePivotsDraw() {
        val pivots = PivotChain()
        val a = pivots.add(v(300, 300), 0.4f, 90f); val b = pivots.add(v(0, 0), 1.1f, 40f)
        pivots.settleNow()
        // the second dot goes on the first tip, as a finger would put it
        val drag = pivots.beginDrag(pivots.tip(a))!!
        drag.move(b.centre.value); pivots.settleNow()
        assertTrue(pivots.linked(a))
        b.speed = Speed.parse("5/3")!!.speed; b.reverse = true
        val g = pivots.gearsOf(pivots.leadOf(a))!!
        val mine = Loci.chain(pivots, pivots.leadOf(a))!!
        for (i in 0..50) { val t = i * 0.37; assertTrue(g.pen(t).distanceTo(mine.at(t)) < 0.01f) }
        assertEquals(3, mine.turns); assertTrue(mine.closed)
    }

    @Test fun keptAndReadBack() {
        val ls = listOf(circle, Locus.Line(v(1.5, -2), v(3, 4)), chain, loop).mapIndexed { i, l -> KeptLine(i + 7L, i, l) }
        assertEquals(ls, KeptLines.decode(KeptLines.encode(ls)))
        assertEquals(emptyList<KeptLine>(), KeptLines.decode(null))
        assertEquals("what can't be read is passed over", 1, KeptLines.decode("wheel 1 0 3\ncircle 2 0 1 1 NaN\ncircle 3 0 1 1 2\ncircle").size)
    }

    @Test fun placedAndBack() {
        for (l in listOf(circle, chain, loop, Locus.Line(v(1, 2), v(3, 4)))) {
            val back = l.placed(v(10, 20), 2f).placed(v(-20, -40), 0.5f)
            assertTrue(l.points().zip(back.points()).all { (a, b) -> a.distanceTo(b) < 0.01f })
        }
    }

    @Test fun dashesCoverTheirShare() {
        val d = circle.dashes(4f, 4f); var sum = 0.0
        for (i in d.indices step 4) sum += v(d[i], d[i + 1]).distanceTo(v(d[i + 2], d[i + 3]))
        assertEquals(circle.length / 2, sum, 4.0)
    }
}
