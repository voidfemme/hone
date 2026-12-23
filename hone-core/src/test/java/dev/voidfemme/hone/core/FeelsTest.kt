package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.ChangeOfMind
import dev.voidfemme.hone.core.apparatus.EvenClicks
import dev.voidfemme.hone.core.apparatus.ReachMatch
import dev.voidfemme.hone.core.apparatus.TriangleGesture
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeelsTest {
    private fun rad(d: Double) = Math.toRadians(d).toFloat()

    @Test fun clicksEveryFifteenDegreesAndStrongPlacesReachFurther() {
        val hit = HashMap<Int, Int>()
        for (i in 0 until 3600) { val k = EvenClicks.place(rad(i / 10.0)); hit[k] = (hit[k] ?: 0) + 1 }
        assertEquals(24, hit.size)
        for (k in 0 until 24) { val strong = k * 15 % 90 in listOf(0, 30, 45, 60); assertEquals(strong, EvenClicks.strong(k)); assertTrue(if (strong) hit[k]!! > 145 else hit[k]!! < 125) }
        val said = ArrayList<Boolean>(); val e = EvenClicks { said += it }; e.begin(rad(91.0)); e.settle(rad(92.0)); assertTrue(said.isEmpty())
        e.settle(rad(105.0)); e.settle(rad(106.0)); e.settle(rad(120.0)); assertEquals(listOf(false, true), said)
    }

    @Test fun aTrembleIsNotAChangeOfMind() {
        val m = ChangeOfMind(); m.begin(Vec2(100f, 0f)); val o = Vec2.Zero
        for (i in 1..60) assertNull(m.moved(Vec2(100f + i, if (i % 2 == 0) 1.5f else -1.5f), o, TriangleGesture.RADIAL))
        // a slant is neither
        m.begin(Vec2(160f, 0f)); for (i in 1..40) assertNull(m.moved(Vec2(160f + i, i * 1f), o, TriangleGesture.RADIAL))
        assertNull(m.moved(Vec2(160f, 200f), o, TriangleGesture.ASSEMBLY))
    }

    @Test fun matchingHoldsALittleAndNeverMatchesItself() {
        val m = ReachMatch({ listOf(ReachMatch.Circle(Vec2.Zero, 100f, 1), ReachMatch.Circle(Vec2.Zero, 60f, 2)) })
        assertNull(m.settle(60f, 2, least = 55f)); assertEquals(100f, m.settle(103f, 2)!!, 0f); assertEquals(100f, m.settle(105.5f, 2)!!, 0f); assertNull(m.settle(107f, 2)); assertNull(m.settle(105.5f, 2))
        assertEquals(200f, m.settle(198f, 2)!!, 0f); assertEquals(50f, m.settle(51f, 2)!!, 0f); assertNull(m.settle(51f, 2, least = 52f))
    }
}
