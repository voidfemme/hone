package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.Coil
import dev.voidfemme.hone.core.apparatus.PageLie
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Tilt
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import dev.voidfemme.hone.core.apparatus.canTip
import dev.voidfemme.hone.core.apparatus.leans
import dev.voidfemme.hone.core.apparatus.restore
import dev.voidfemme.hone.core.apparatus.slide
import dev.voidfemme.hone.core.apparatus.state
import dev.voidfemme.hone.core.apparatus.tip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow

/** A pivot whose triangle is tipped: a spiral among the circles. */
class SpiralsTest {
    private val chain = PivotChain().apply { spirals = true; oneJoint = true }
    private val c = Vec2(300f, 300f)
    private fun pull(p: ChainPivot, to: Vec2) { chain.Drag(p, PivotChain.Part.TRIANGLE, chain.tip(p)).move(to); chain.settleNow() }
    private fun smooth(l: List<Vec2>) { for (i in 2 until l.size) { val a = l[i - 1] - l[i - 2]; val b = l[i] - l[i - 1]; assertTrue("no gap", b.length() < 5f); if (a.length() > 0.8f && b.length() > 0.8f) assertTrue("no corner at ${l[i - 1]}", abs(angleDelta(a.angle(), b.angle())) < 0.35f) } }
    private fun round(p: ChainPivot, from: Float, to: Float, r: Float = 90f): PivotChain.PenRide { val e = chain.startRide(chain.tip(p))!!; val n = 200; for (i in 1..n) e.move(c + Vec2.fromAngle(from + (to - from) * i / n) * r); return e }

    @Test fun eachTurnIsTwiceAsLarge() {
        val p = chain.add(c, 0f, 50f); chain.tip(p, Tilt.TWICE); assertTrue(chain.leans(p))
        val out = round(p, 0f, (4 * PI).toFloat()); val pts = out.points; smooth(pts); out.end(); chain.settleNow()
        assertEquals(200f, chain.radius(p), 0.5f); assertEquals(200f, pts.last().distanceTo(c), 0.5f); assertTrue(pts.zipWithNext().all { (a, b) -> b.distanceTo(c) > a.distanceTo(c) - 1e-3f })
        for (q in pts) { val t = (q - c).angle().let { if (it < -1e-4) it + 2 * PI else it.toDouble() }; val turns = kotlin.math.log2(q.distanceTo(c) / 50.0); assertEquals(0.0, angleDelta((turns * 2 * PI).toFloat(), t.toFloat()).toDouble(), 0.02) }
        // and back in along the same line, down to the dot; then the arrow can still be taken hold of
        val back = round(p, 0f, (-10 * PI).toFloat()); smooth(back.points); assertTrue(back.points.last().distanceTo(c) < 11f); back.end(); assertTrue(chain.radius(p) >= PivotChain.MIN_RADIUS)
    }

    @Test fun tippedTheOtherWayItGrowsTheOtherWay() {
        val p = chain.add(c, 0f, 50f); chain.tip(p, -Tilt.of(3f)); val e = round(p, 0f, (-2 * PI).toFloat()); e.end(); assertEquals(150f, chain.radius(p), 0.5f)
        chain.tip(p, 0f); assertFalse(chain.leans(p)); assertTrue(chain.railOf(p.id) is PivotChain.Rail.Circle); assertEquals(150f, chain.radius(p), 0.5f)
        // what the hand is told, and the order it goes in
        assertEquals(listOf(Tilt.TWICE, -Tilt.TWICE, 0f), generateSequence(Tilt.TWICE) { Tilt.next(it) }.take(3).toList()); assertTrue(Tilt.words(Tilt.TWICE), Tilt.words(Tilt.TWICE).endsWith("clockwise, each turn is 2 times as large"))
        // a number holds the finger near the arrow, and hardly when it is far
        val near2 = Tilt.TWICE + 0.06f; assertEquals(Tilt.TWICE, Tilt.settle(near2, true, 40f), 0f); assertEquals(near2, Tilt.settle(near2, true, 300f), 0f); assertEquals(near2, Tilt.settle(near2, false, 40f), 0f); assertEquals(0f, Tilt.settle(0.05f, true, 300f), 0f)
    }

    @Test fun aCircleClicksOntoItAndThePenGoesOver() {
        val p = chain.add(c, 0f, 60f); chain.tip(p, Tilt.TWICE); val s = chain.railOf(p.id) as Coil
        // outside it, by the turn beyond the arrow
        val at = s.at(1.2); val q = chain.add(at + (at - c).normalized() * 70f, 0f, 30f); pull(q, at + Vec2(2f, 2f)); assertEquals(p.id, q.parent); assertTrue("the same spiral", (chain.railOf(p.id) as Coil).distance(s.at(-1.0)) < 0.05f)
        fun touches() { val j = chain.joints().single(); val r = chain.railOf(p.id) as Coil; assertTrue(r.distance(j.at) < 0.2f); assertEquals(j.at.distanceTo(q.centre.value), chain.radius(q), 0.2f)
            val line = r.outline().filter { it.distanceTo(j.at) < 25f }; val d = line.minOf { it.distanceTo(q.centre.value) }; assertTrue("touches, not crosses: $d ${chain.radius(q)}", d > chain.radius(q) - 0.6f) }
        touches()
        val j = chain.joints().single().at; val a = (j - c).angle()
        val e = chain.startRide(s.at(0.2))!!; for (k in 1..40) e.move(s.at(0.2 + k * (angleDelta(0.2f, a) + 0.02) / 40)); val b = (j - q.centre.value).angle(); for (k in 1..40) e.move(q.centre.value + Vec2.fromAngle(b - k * 0.04f) * chain.radius(q)); assertEquals(listOf(p.id, q.id), e.path); smooth(e.points); e.end(); touches()
        // moved, pulled larger, tipped further, the page magnified, undone: still on it
        val was = chain.state(); chain.moveDot(q, q.centre.value + Vec2(12f, 9f)); chain.settleNow(); touches(); chain.moveDot(p, c + Vec2(-6f, 5f)); chain.settleNow(); touches()
        for (k in 1..10) { pull(p, chain.tip(p) + (chain.tip(p) - p.centre.value).normalized()); touches() }
        chain.tip(p, Tilt.of(1.7f)); chain.settleNow(); touches()
        val r = chain.radius(q); chain.slide(PageLie(Vec2(-200f, 40f), 1.5f)); assertEquals(1.5f * r, chain.radius(q), 0.6f)
        chain.restore(was); chain.settleNow(); touches(); assertTrue(was.same(chain.state()))
        chain.tip(p, 0f); chain.settleNow(); assertNotNull(chain.joints().singleOrNull()); assertEquals(chain.radius(p) + chain.radius(q), c.distanceTo(q.centre.value), 0.1f)
    }

    @Test fun onlyOneThatStandsByItself() {
        val p = chain.add(c, 0.5f, 60f); val q = chain.add(Vec2(360f, 300f), 1f, 40f); assertTrue(chain.canTip(p)); chain.tip(p, Tilt.TWICE)
        pull(p, q.centre.value); assertEquals(q.id, p.next); assertFalse(chain.leans(p)); assertFalse(chain.canTip(p)); assertFalse(chain.canTip(q)); chain.spirals = false; assertEquals(0f, p.tilt, 0f)
    }
}
