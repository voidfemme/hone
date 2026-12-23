package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.LinkRide
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Speed
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/** Several arms from one dot, and several tips on one. */
class LinkageTest {
    private val chain = PivotChain()
    private fun pivot(x: Float, y: Float, a: Float = 0f, l: Float = 70f) = chain.add(Vec2(x, y), a, l)
    private fun link(p: ChainPivot, q: ChainPivot) { val d = chain.beginDrag(chain.tip(p))!!; assertEquals(p, d.piece); d.move(q.centre.target); chain.settleNow(); assertNotNull(p.next) }
    private fun seat(p: ChainPivot, q: ChainPivot) { val d = chain.beginDrag(p.centre.value)!!; assertEquals(p, d.piece); d.move(q.centre.target + Vec2(3f, 0f)); chain.settleNow(); assertNotNull(p.stem) }

    @Test fun offNothingSharesADot() {
        val a = pivot(100f, 100f); val b = pivot(300f, 100f); link(a, b); val c = pivot(300f, 400f)
        chain.beginDrag(c.centre.value)!!.move(b.centre.value); chain.settleNow(); assertNull(c.stem)
        chain.moveDot(c, Vec2(300f, 400f)); chain.settleNow(); chain.beginDrag(chain.tip(c))!!.move(b.centre.value); chain.settleNow(); assertNull("one tip to a dot", c.next)
    }

    @Test fun oneLeadDrivesTwoArmsAndBothDraw() {
        chain.branches = true
        val a = pivot(300f, 300f); val b = pivot(400f, 300f, 1f, 50f); val c = pivot(600f, 700f, 2f, 40f); link(a, b); seat(c, b)
        assertEquals(b.id, c.stem); assertEquals(0f, c.centre.target.distanceTo(b.centre.target), 0.01f); assertEquals(listOf(a), chain.leads()); assertTrue(chain.isGear(c))
        chain.setSpeed(b, Speed.Typed(Speed.of(3, 1), false)); chain.setSpeed(c, Speed.Typed(Speed.of(5, 2), true))
        val g = chain.allGears(a); assertEquals(2, g.size)
        assertTrue("their numbers stand apart", chain.numberAt(b).distanceTo(chain.numberAt(c)) > 12f)
        val r = chain.startLinkedRide(g[0].pen(0.0))!!; for (k in 1..260) r.move(g[0].pen(k * 0.05))
        assertTrue((r as PivotChain.GearRide).closed); assertEquals(1, r.more.size); assertEquals(r.points.size, r.more[0].size)
        // twice round, for the half: both lines come back to their starts
        for (l in listOf(r.points, r.more[0])) assertEquals(0f, l.first().distanceTo(l.last()), 0.1f)
        for ((i, q) in r.more[0].withIndex()) if (i % 40 == 0) assertTrue((0..4000).minOf { g[1].pen(it * 4 * PI / 4000).distanceTo(q) } < 0.5f)
        r.end(); chain.settleNow()
        // carried by its lead, all of it comes along; pulled by its own dot, the one on top comes off
        val was = c.centre.value; chain.moveDot(a, a.centre.value + Vec2(50f, 60f)); chain.settleNow(); assertEquals(0f, c.centre.value.distanceTo(was + Vec2(50f, 60f)), 0.1f)
        chain.takeOff(c); chain.settleNow(); assertNull(c.stem); assertFalse(chain.isGear(c)); assertEquals(1, chain.allGears(a).size)
        // the one underneath taken away: the other is what the lead's tip is on
        seat(c, b); chain.remove(b.id); assertEquals(c.id, a.next); assertNull(c.stem); assertTrue(chain.isGear(c))
    }

    /** Ground, crank, coupler and rocker: a crank and a rocker whose tips meet, by way of a coupler. */
    private fun fourBar(): List<ChainPivot> {
        chain.linkages = true
        val crank = pivot(300f, 500f, -1.2f, 60f); val coupler = pivot(500f, 200f, 0.1f, 170f); val rocker = pivot(520f, 500f, -1.2f, 130f)
        val joint = pivot(800f, 200f, -1f, 60f); link(crank, coupler); link(coupler, joint); link(rocker, joint)
        return listOf(crank, coupler, rocker, joint)
    }
    private fun lengths(ps: List<ChainPivot>) = ps.take(3).map { p -> chain.tip(p).distanceTo(p.centre.value) }

    @Test fun rodsKeepTheirLengthsAndStopWhereTheyMust() {
        val (crank, coupler, rocker, joint) = fourBar(); val ps = listOf(crank, coupler, rocker, joint)
        assertTrue(ps.all { chain.inRods(it) }); assertFalse(ps.any { chain.isGear(it) }); assertEquals(1, chain.linkagesNow().size); assertTrue(chain.leads().isEmpty())
        val long = lengths(ps); val c = crank.centre.value; val o = rocker.centre.value
        val from = (coupler.centre.value - c).let { kotlin.math.atan2(it.y, it.x) }
        val r = chain.startLinkedRide(coupler.centre.value)!!; assertTrue(r is LinkRide)
        for (k in 1..200) {
            r.move(c + Vec2.fromAngle(from + k * 0.05f) * long[0])
            lengths(ps).zip(long).forEach { (x, y) -> assertEquals(y, x, 0.05f) }
            assertEquals(0f, chain.tip(coupler).distanceTo(joint.centre.value), 0.05f); assertEquals(0f, chain.tip(rocker).distanceTo(joint.centre.value), 0.05f)
        }
        assertEquals("the fixed dots stay", c, crank.centre.value); assertEquals(o, rocker.centre.value)
        assertTrue("the free arrow draws", r.points.size > 50); for (i in 1 until r.points.size) assertTrue("no jumps", r.points[i].distanceTo(r.points[i - 1]) < 20f)
        r.end(); chain.settleNow()
        // far out of reach: it stops there, whole, and comes back
        val s = chain.startLinkedRide(joint.centre.value)!!; for (k in 1..100) s.move(o + Vec2(20f * k, 3f * k)); lengths(ps).zip(long).forEach { (x, y) -> assertEquals(y, x, 0.05f) }
        val far = joint.centre.value; s.move(o + Vec2(5000f, 700f)); assertEquals(0f, far.distanceTo(joint.centre.value), 1f)
        s.move(o + Vec2(-60f, -120f)); assertTrue(joint.centre.value.distanceTo(far) > 5f); s.end()
    }

    @Test fun aTapFixesAnArrowToARod() {
        val (_, coupler, _, joint) = fourBar()
        assertNull(coupler.hold); assertTrue(chain.turnHold(coupler).startsWith("Fixed")); assertNotNull(coupler.hold); assertEquals("It hinges here", chain.turnHold(coupler)); assertNull(coupler.hold)
        // the last arrow goes from one arm to the other, never to nothing
        val a = joint.hold; chain.turnHold(joint); val b = joint.hold; chain.turnHold(joint); assertTrue(a != b && b != null && joint.hold != null)
        // fixed all round, it can't move
        chain.turnHold(coupler); val was = joint.centre.value; val r = chain.startLinkedRide(was)!!; for (k in 1..20) r.move(was + Vec2(4f * k, 0f)); assertTrue(was.distanceTo(joint.centre.value) < 1.5f)
    }

    /** Peaucellier's: the near joint goes round a circle through the fixed point, and the far one along a straight line. */
    @Test fun peaucellierDrawsAStraightLine() {
        chain.linkages = true
        val o = pivot(200f, 400f, 2f, 90f); val o2 = pivot(100f, 900f, 2.6f, 90f)
        val up = pivot(400f, 300f, -1.6f, 90f); val down = pivot(400f, 500f, 1.6f, 90f)
        val up2 = pivot(700f, 900f, -2.4f, 90f); val down2 = pivot(850f, 900f, 2.4f, 90f)
        val far = pivot(480f, 400f, 0f, 70f); val near = pivot(320f, 400f, 0.5f, 25f); val crank = pivot(260f, 400f, -2f, 45f)
        link(o, up); seat(o2, o); link(o2, down); seat(up2, up); seat(down2, down)
        link(up, far); link(down, far); link(up2, near); link(down2, near); link(crank, near)
        assertEquals(1, chain.linkagesNow().size); assertEquals(9, chain.linkagesNow().single().let { p -> chain.pivots.count { chain.inRods(it) } })
        val c = crank.centre.value; assertEquals(60f, near.centre.value.distanceTo(c), 0.1f)
        val r = chain.startLinkedRide(near.centre.value)!!; val ys = ArrayList<Float>()
        for (k in (0..12) + (11 downTo -12)) {
            r.move(c + Vec2.fromAngle(k * 0.05f) * 60f)
            assertEquals("still on its circle", 60f, near.centre.value.distanceTo(c), 0.05f)
            assertEquals("and the far one on a straight line", 480f, far.centre.value.x, 0.15f); ys += far.centre.value.y
        }
        assertTrue("a long one", ys.max() - ys.min() > 80f); r.end()
    }
}
