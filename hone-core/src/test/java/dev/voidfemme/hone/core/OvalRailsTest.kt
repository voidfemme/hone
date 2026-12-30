package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.StringLoop
import dev.voidfemme.hone.core.apparatus.StringRails
import dev.voidfemme.hone.core.apparatus.Tracks
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import dev.voidfemme.hone.core.apparatus.carryWhole
import dev.voidfemme.hone.core.apparatus.part
import dev.voidfemme.hone.core.apparatus.restore
import dev.voidfemme.hone.core.apparatus.state
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The ellipse a string draws, as a rail among the circles. */
class OvalRailsTest {
    private val chain = PivotChain().apply { oneJoint = true }
    private val rails = StringRails(chain) { -100 - it }
    init {
        chain.tracks = object : Tracks {
            override fun near(at: Vec2, reach: Float) = rails.near(at, reach)
            override fun track(id: Int) = rails.track(-100 - id)
            override fun loop(lead: Int) = rails.track(lead)
            override fun lead(id: Int): Int? = if (id <= -100) -100 - id else null
        }
    }
    private fun pull(p: ChainPivot, to: Vec2) { val d = chain.beginDrag(chain.tip(p))!!; assertEquals(p, d.piece); d.move(to); chain.settleNow() }
    /** An ellipse round pins at [a] and [b], through [at]. */
    private fun oval(a: Vec2, b: Vec2, at: Vec2): ChainPivot {
        val p = chain.add(a, 0f, 40f); val q = chain.add(b, 1.5f, 40f)
        pull(p, b); pull(q, b + Vec2(3f, 0f)); assertTrue(chain.isString(p)); assertNotNull(chain.startLinkedRide(at, anywhere = true)); return p
    }
    private fun loop(l: ChainPivot) = chain.string(l)!!
    /** [q]'s circle touches [l]'s ellipse and doesn't cross it. */
    private fun touches(q: ChainPivot, l: ChainPivot) {
        val s = loop(l); val r = chain.radius(q); val d = s.outline.map { it.distanceTo(q.centre.value) - r }
        assertTrue("touches: ${d.minOf { abs(it) }}", d.minOf { abs(it) } < 0.4f)
        assertTrue("and doesn't cross: ${d.minOrNull()} ${d.maxOrNull()}", d.all { it > -0.4f } || d.all { it < 0.4f })
    }
    private fun smooth(l: List<Vec2>) { for (i in 2 until l.size) { val a = l[i - 1] - l[i - 2]; val b = l[i] - l[i - 1]; assertTrue("no gap", b.length() < 4f); if (a.length() > 0.8f && b.length() > 0.8f) assertTrue("no corner at ${l[i - 1]}: ${angleDelta(a.angle(), b.angle())}", abs(angleDelta(a.angle(), b.angle())) < 0.3f) } }

    @Test fun aTipClicksOnAndStaysOn() {
        val l = oval(Vec2(250f, 300f), Vec2(350f, 300f), Vec2(300f, 370f)); val p = chain.add(Vec2(300f, 500f), -1.5f, 60f)
        pull(p, Vec2(303f, 374f)); assertNotNull(p.parent); assertEquals(130f, chain.radius(p), 0.5f); touches(p, l)
        // a pin carried by itself, the dot, the whole: still touching
        chain.moveDot(chain.byId(l.next)!!, Vec2(340f, 350f)); chain.settleNow(); touches(p, l); val was = l.centre.value; chain.moveDot(p, Vec2(380f, 500f)); chain.settleNow(); touches(p, l); assertEquals(was, l.centre.value)
        val r = chain.radius(p); chain.carryWhole(l, Vec2.Zero)!!.also { h -> for (i in 1..20) h.move(Vec2(3f * i, 2f * i)) }; assertEquals(r, chain.radius(p), 0.05f); assertEquals(440f, p.centre.value.x, 0.01f); touches(p, l)
        // on its way it touches as well
        chain.moveDot(chain.byId(l.next)!!, Vec2(430f, 330f)); repeat(200) { chain.step(); touches(p, l) }
        // the string goes loose: the tip lets go, and its reach stays
        val now = chain.radius(p); chain.loosen(l); assertNull(p.parent); assertEquals(now, chain.radius(p), 0.1f)
    }

    @Test fun thePenGoesFromOneToTheOther() {
        val l = oval(Vec2(250f, 300f), Vec2(350f, 300f), Vec2(300f, 370f)); val p = chain.add(Vec2(300f, 500f), -1.5f, 60f); pull(p, Vec2(301f, 372f)); val j = chain.joints().single(); val s = loop(l)
        // from the ellipse onto the circle
        val a0 = s.angleOf(j.at); val on = chain.startLinkedRide(s.at(a0 + 1.4))!!
        for (i in 1..35) on.move(s.at(a0 + 1.4 - i * 0.04)); val c = p.centre.value; val r = chain.radius(p); val b0 = (j.at - c).angle()
        for (i in 1..30) on.move(c + Vec2.fromAngle(b0 + i * 0.03f) * r); assertEquals(listOf(j.to, p.id), on.path); smooth(on.points)
        // and back
        val back = chain.startRide(c + Vec2.fromAngle(b0 - 0.8f) * r)!!; for (i in 1..40) back.move(c + Vec2.fromAngle(b0 - 0.8f + i * 0.0205f) * r); for (i in 1..40) back.move(s.at(a0 - i * 0.04)); assertEquals(listOf(p.id, j.to), back.path); smooth(back.points)
        // an ellipse nothing meets is drawn by its string, as ever
        chain.part(j); assertNull(p.parent); assertTrue(chain.startLinkedRide(s.at(a0 + 1.4)) is PivotChain.StringRide)
    }

    @Test fun aCircleBetweenTwoEllipses() {
        val l = oval(Vec2(250f, 300f), Vec2(350f, 300f), Vec2(300f, 370f)); val p = chain.add(Vec2(300f, 500f), -1.5f, 60f); pull(p, Vec2(301f, 372f)); val r = chain.radius(p); assertEquals(130f, r, 1f)
        // the second one a little short of the circle: its string gives way to reach it
        val m = oval(Vec2(480f, 440f), Vec2(520f, 540f), Vec2(435f, 500f)); val long = m.loop!!
        pull(p, Vec2(300f, 500f) + Vec2.fromAngle(0f) * (r + 2f)); assertEquals(p.id, m.rim); assertTrue(m.loop != long); assertEquals(r, chain.radius(p), 0.01f); assertEquals(2, chain.joints().size); touches(p, l); touches(p, m)
        val s = chain.state()
        // one drawn line: first ellipse, circle, second ellipse
        val js = chain.joints(); val ja = js.first { it.to == p.parent }; val jb = js.first { it.to != p.parent }; val sa = loop(l); val sb = loop(m); val c = p.centre.value
        val ride = chain.startLinkedRide(sa.at(sa.angleOf(ja.at) + 1.0))!!
        for (i in 1..25) ride.move(sa.at(sa.angleOf(ja.at) + 1.0 - i * 0.0402)); val a = (ja.at - c).angle(); val b = (jb.at - c).angle()
        for (i in 1..60) ride.move(c + Vec2.fromAngle(a + angleDelta(a, b) * i / 59f) * r); val b0 = sb.angleOf(jb.at); for (i in 1..30) ride.move(sb.at(b0 - i * 0.04)); assertEquals(listOf(ja.to, p.id, jb.to), ride.path); smooth(ride.points)
        // whatever is carried, both go on touching
        for (k in 1..20) { chain.moveDot(p, Vec2(300f - k, 500f + k)); repeat(4) { chain.step() } }; repeat(300) { chain.step() }; chain.settleNow(); touches(p, l); touches(p, m)
        chain.moveDot(m, Vec2(500f, 450f)); chain.settleNow(); touches(p, m); touches(p, l)
        chain.restore(s); chain.settleNow(); assertEquals(p.id, m.rim); touches(p, m); assertEquals(s.same(chain.state()), true)
        chain.part(chain.joints().first { it.to == jb.to }); assertNull(m.rim); assertNotNull(p.parent); assertEquals(1, chain.joints().size)
    }

    @Test fun insideAndRoundNoCircles() {
        val l = oval(Vec2(250f, 300f), Vec2(350f, 300f), Vec2(300f, 400f)); val s = loop(l)
        val p = chain.add(Vec2(300f, 330f), 1.5f, 40f); pull(p, s.at(1.6) + Vec2(0f, -3f)); assertNotNull(p.parent); assertTrue(chain.radius(p) < 80f)
        // its circle can't come to rest on the ellipse it already hangs on
        pull(p, p.centre.value + Vec2.fromAngle(1.7f) * chain.radius(p)); assertNull(l.rim)
        chain.tracks = null; assertNull(p.parent)
    }

    @Test fun carriedAlongTheOutlineIsNotWorkedOutAgain() {
        val l = oval(Vec2(250f, 300f), Vec2(350f, 300f), Vec2(300f, 370f)); val a = loop(l); val n = a.outline.size
        chain.carryWhole(l, Vec2.Zero)!!.move(Vec2(37.25f, -12.5f)); val b = loop(l); assertTrue(b.base === a.base); assertEquals(n, b.outline.size)
        val fresh = StringLoop(b.pins, b.length); for (q in b.outline) assertTrue(fresh.distance(q) < 0.05f)
    }
}
