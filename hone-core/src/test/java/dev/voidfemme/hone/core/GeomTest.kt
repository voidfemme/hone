package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class GeomTest {
    @Test fun resampleKeepsEndsAndCount() {
        val p = listOf(Vec(0.0, 0.0), Vec(10.0, 0.0), Vec(10.0, 10.0))
        val r = resample(p, 21)
        assertEquals(21, r.size)
        assertEquals(Vec(0.0, 0.0), r.first())
        assertEquals(10.0, r.last().x, 1e-9); assertEquals(10.0, r.last().y, 1e-9)
        // evenly spaced: the middle point is the corner
        assertEquals(10.0, r[10].x, 1e-9); assertEquals(0.0, r[10].y, 1e-9)
    }

    @Test fun resampleHandlesDegenerateInput() {
        assertEquals(5, resample(listOf(Vec(1.0, 1.0)), 5).size)
        assertEquals(5, resample(listOf(Vec(1.0, 1.0), Vec(1.0, 1.0)), 5).size)
        assertTrue(resample(emptyList(), 5).isEmpty())
    }

    @Test fun robustLineIgnoresOutliers() {
        val pts = (0 until 20).map { Vec(it * 10.0, 0.1 * it * 10 + 5) }.toMutableList()
        pts[3] = Vec(30.0, 500.0); pts[11] = Vec(110.0, -300.0); pts[17] = Vec(170.0, 900.0)
        val l = robustLine(pts)!!
        assertEquals(0.1, l.slope, 0.01)
        assertEquals(5.0, l.intercept, 1.0)
    }

    @Test fun statistics() {
        assertEquals(3.0, median(listOf(5.0, 1.0, 3.0)), 0.0)
        assertEquals(2.5, median(listOf(4.0, 1.0, 3.0, 2.0)), 0.0)
        assertEquals(1.0, percentile(listOf(1.0, 2.0, 3.0), 0.0), 0.0)
        assertEquals(3.0, percentile(listOf(1.0, 2.0, 3.0), 100.0), 0.0)
        assertEquals(10.0, weightedMedian(listOf(1.0, 10.0), listOf(1.0, 5.0)), 0.0)
    }

    @Test fun directionIsSteadyDespiteJitter() {
        val pts = (0..200).map { Vec(it.toDouble(), if (it % 2 == 0) 0.3 else -0.3) }
        val d = directionAt(pts, 100, 20.0)
        assertTrue("points right: $d", d.x > 0.99)
    }

    @Test fun smoothingRemovesWobbleButKeepsCorners() {
        // a V with wobble on both arms
        val pts = ArrayList<Vec>()
        for (i in 0..100) pts.add(Vec(i.toDouble(), i + 2 * sin(i * 1.7)))
        for (i in 1..100) pts.add(Vec(100.0 + i, 100 - i + 2 * sin(i * 1.7)))
        val sm = smoothPath(pts, sigma = 4.0, cornerSpan = 8.0)
        assertEquals(pts.size, sm.size)
        // the tip stays put
        val tip = sm[100]
        assertTrue("tip moved: $tip", abs(tip.x - 100) < 1.5 && abs(tip.y - pts[100].y) < 1.5)
        // wobble on the arm is mostly gone
        val err = (20..80).maxOf { abs(sm[it].y - sm[it].x) }
        assertTrue("arm wobble $err", err < 0.8)
        // endpoints fixed
        assertEquals(pts.first(), sm.first()); assertEquals(pts.last(), sm.last())
    }

    @Test fun boxDistance() {
        val b = Box(0.0, 0.0, 10.0, 10.0)
        assertEquals(0.0, b.distanceTo(Vec(5.0, 5.0)), 0.0)
        assertEquals(5.0, b.distanceTo(Vec(15.0, 5.0)), 1e-9)
    }
}
