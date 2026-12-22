package dev.voidfemme.hone.core.apparatus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.PI

/** Long gear curves stay light: three arms turned for minutes filled the memory (voidfemme, 12/21). */
class LongLineTest {
    private fun threeArms(vararg speeds: String): PivotChain {
        val chain = PivotChain()
        val all = listOf(chain.add(Vec2(300f, 300f), 0f, 90f), chain.add(Vec2(410f, 300f), 0f, 40f), chain.add(Vec2(470f, 300f), 0f, 40f))
        chain.settleNow()
        for (k in 0..1) {
            val d = chain.beginDrag(chain.tip(all[k]) - Vec2(3f, 0f))!!
            d.move(chain.centre(all[k + 1]) - Vec2(3f, 0f)); chain.settleNow()
            chain.setSpeed(all[k + 1], Speed.parse(speeds[k])!!)
        }
        return chain
    }

    /** A slow hand: many samples to a turn. */
    private fun PivotChain.turns(n: Int, samples: Int = 2000): PivotChain.GearRide {
        val c = leadCircle(leads().single())!!
        val ride = startLinkedRide(c.c + Vec2(c.r, 0f)) as PivotChain.GearRide
        for (k in 1..n * samples) ride.move(c.c + Vec2.fromAngle((k * 2 * PI / samples).toFloat()) * c.r)
        return ride
    }

    @Test fun aLongThreeArmLineHasFewPointsAndLosesNothing() {
        val chain = threeArms("-22/9", "31/7")
        val g = chain.gearsOf(chain.leads().single())!!
        val ride = chain.turns(20)
        val before = 20 * maxOf(2000.0, 2 * PI * g.reach / 1.5)
        println("20 turns: ${ride.points.size} points, before about ${before.toInt()}")
        assertTrue("${ride.points.size}", ride.points.size < before / 4)
        // the true curve, between the points too, is never further from the line than a sliver of a pixel
        var worst = 0f
        for (k in 0 until ride.points.size - 2) {
            val a = ride.points[k]; val b = ride.points[k + 1]
            val t = g.pen((k + 0.5) * g.step)
            val d = (b - a).normalized()
            worst = maxOf(worst, abs((t - a).x * d.y - (t - a).y * d.x))
        }
        assertTrue("worst $worst", worst < 0.06f)
    }

    @Test fun thePensPaceDoesNotChangeTheLine() {
        val slow = threeArms("-2", "3").turns(1, 5000); val fast = threeArms("-2", "3").turns(1, 40)
        assertTrue(slow.closed && fast.closed)
        assertEquals(fast.points.size.toFloat(), slow.points.size.toFloat(), 2f)
        assertEquals(slow.points.size, slow.settled)
    }

    @Test fun turningBackKeepsTheTurn() {
        val chain = threeArms("-2", "3")
        val g = chain.gearsOf(chain.leads().single())!!
        val c = chain.leadCircle(chain.leads().single())!!
        val ride = chain.startLinkedRide(c.c + Vec2(c.r, 0f)) as PivotChain.GearRide
        fun to(t: Double) = ride.move(c.c + Vec2.fromAngle(t.toFloat()) * c.r)
        for (k in 1..100) to(k * 0.00501)
        for (k in 100 downTo 50) to(k * 0.00501)
        assertTrue(ride.points.any { it.distanceTo(g.pen(0.501)) < 0.01f })
        assertTrue(ride.points.last().distanceTo(g.pen(0.2505)) < 0.01f)
    }

    @Test fun aLineThatNeverClosesStopsSomewhere() {
        val chain = threeArms("99.99", "-97.77")
        val ride = chain.turns(60, 200)
        assertTrue(ride.full)
        assertEquals(PivotChain.MOST_INK, ride.points.size)
        assertEquals(60 * 2 * PI, ride.turned, 0.01)
    }

    @Test fun cutAtThePageEdge() {
        val pts = (0..40).map { Vec2(it * 10f + 3f, 50f) }
        val one = PageCut.cut(pts, 100f, 0f, 200f, 100f, 4000).single()
        assertEquals(100f, one.first().x, 1e-3f); assertEquals(200f, one.last().x, 1e-3f)
        // straight through the box between two points; out and back in; never in
        assertEquals(listOf(Vec2(100f, 50f), Vec2(200f, 50f)), PageCut.cut(listOf(Vec2(0f, 50f), Vec2(300f, 50f)), 100f, 0f, 200f, 100f, 9).single())
        assertEquals(2, PageCut.cut(listOf(Vec2(150f, 50f), Vec2(250f, 50f), Vec2(250f, 60f), Vec2(150f, 60f)), 100f, 0f, 200f, 100f, 9).size)
        assertTrue(PageCut.cut(listOf(Vec2(0f, 0f), Vec2(90f, 99f)), 100f, 0f, 200f, 100f, 9).isEmpty())
        val pieces = PageCut.cut(pts, 0f, 0f, 1000f, 100f, 10)
        assertTrue(pieces.all { it.size <= 10 }); assertTrue(pieces.zipWithNext().all { (a, b) -> a.last() == b.first() })
        assertEquals(pts, pieces.first() + pieces.drop(1).flatMap { it.drop(1) })
    }
}
