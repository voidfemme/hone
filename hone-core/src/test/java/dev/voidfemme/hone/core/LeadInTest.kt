package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LeadInTest {
    private val xh = 40.0
    private fun stroke(vararg xy: Pair<Double, Double>, t0: Long = 0): InkStroke {
        // resample each segment so the stroke has plenty of points, like a pen gives
        val pts = ArrayList<InkPoint>()
        var t = t0
        for (k in 0 until xy.size - 1) {
            val (ax, ay) = xy[k]; val (bx, by) = xy[k + 1]
            for (s in 0 until 6) { val f = s / 6.0; pts.add(InkPoint((ax + (bx - ax) * f).toFloat(), (ay + (by - ay) * f).toFloat(), 0.5f, 0f, 0f, t)); t += 4 }
        }
        pts.add(InkPoint(xy.last().first.toFloat(), xy.last().second.toFloat(), 0.5f, 0f, 0f, t))
        return InkStroke(pts, 0, 2f)
    }

    @Test fun aHookBeforeTheFirstDownstrokeIsTrimmed() {
        // a short hook up into the first downstroke (a w-ish start), then humps
        val s = stroke(0.0 to -28.0, 8.0 to -42.0, 12.0 to 0.0, 24.0 to -40.0, 32.0 to 0.0, 44.0 to -40.0, 52.0 to 0.0, 64.0 to -40.0, 72.0 to 0.0)
        val cut = LeadIn.cutAt(s, xh)
        assertNotNull(cut)
        val trimmed = LeadIn.trim(listOf(s), xh)!!
        assertEquals(s.points.size - cut!!, trimmed[0].points.size)
        // the trimmed stroke starts at the top of the downstroke
        assertEquals(s.points.subList(0, cut + 1).minOf { it.y }, trimmed[0].points.first().y)
    }

    @Test fun aWordThatStartsWithItsDownstrokeKeepsEverything() {
        val s = stroke(0.0 to -40.0, 6.0 to 0.0, 18.0 to -40.0, 30.0 to 0.0, 42.0 to -40.0)
        assertNull(LeadIn.cutAt(s, xh))
        assertNull(LeadIn.trim(listOf(s), xh))
    }

    @Test fun aWholeLetterBeforeTheDownstrokeIsNotALeadIn() {
        // an o (a full loop, wider than a lead-in) and then a downstroke
        val s = stroke(20.0 to -40.0, 0.0 to -20.0, 20.0 to 0.0, 40.0 to -20.0, 20.0 to -40.0, 45.0 to -42.0, 50.0 to 0.0, 60.0 to -40.0)
        assertNull(LeadIn.cutAt(s, xh))
    }
}
