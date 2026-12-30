package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.*
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A foot on a wall holds the apparatus's dot to the glass, and nothing joined to it comes apart (voidfemme, 12/30: "do fix the wall"). */
class WallTest {
    private fun near(a: Vec2, b: Vec2, by: Float = 0.05f) = assertEquals("$a and $b", 0f, a.distanceTo(b), by)
    private val area = WorkspaceBounds(112f, 0f, 900f, 1300f, 16f, 40f, 80f)

    private inner class Stage {
        val chain = PivotChain().apply { oneJoint = true; branches = true; pulls = true; racks = true }
        val e = ApparatusEngine().apply { staysOpen = true; setWorkspace(area); roams = true }
        val g = Guest(Guest.FIRST, chain, e); var riding = false
        val p get() = g.piece!!; val tip get() = e.kin.tip(e.currentPose()); val dot get() = e.pivot.value
        init { e.moved = { sync() }; e.tapped = { g.tap() != null }; e.tipPull = { g.pulls(it) } }
        fun sync() { g.sync(chain.pivots.any { it.guest == null }, chain.hostTaken, riding); if (g.piece != null || g.free) { chain.host = null; chain.hostDot = null } else { chain.host = e.chainRail(); chain.hostDot = e.pinDot() } }
        fun frame() { e.step(); chain.step(); sync(); g.piece?.let { near(e.pivot.value, it.centre.value, 1e-3f) } }
        fun rest() = repeat(400) { frame() }
        fun drag(a: Vec2, b: Vec2, n: Int = 40) { assertTrue(e.pointerDown(a, InputDevice.TOUCH)); for (i in 1..n) { e.pointerMove(a.lerp(b, i / n.toFloat())); frame() }; e.pointerUp(); rest() }
        fun out(at: Vec2, reach: Float = 50f) { drag(dot, at); val t = tip; drag(t, t + (t - dot).normalized() * reach); assertTrue(e.compass) }
        fun pivot(at: Vec2, angle: Float = 0f, length: Float = 72f) = chain.add(at, angle, length).also { rest() }
        fun arrow(q: ChainPivot, to: Vec2) { val a = chain.tip(q); val d = chain.beginDrag(a)!!; for (i in 1..30) { d.move(a.lerp(to, i / 30f)); frame() }; rest() }
        /** The leg on the right (or left) pulled out until it is on the edge there. */
        fun wall(right: Boolean = true) {
            val x = (0..1).map { i -> e.barPolygon(i).map { it.x }.average() }; val i = if ((x[0] > x[1]) == right) 0 else 1
            val leg = e.barPolygon(i).reduce { a, b -> a + b } / 4f; drag(leg, leg + Vec2(if (right) 900f else -900f, 0f))
        }
        /** As the page's own moving does it. */
        fun page(m: PageLie) { val free = g.free; g.hold(); sync(); if (free) carry(e.pivot, m); chain.slide(m); g.trust(); sync(); rest() }
        /** a's arrow on the red dot, the red dot's arrow on b. */
        fun middle(): Pair<ChainPivot, ChainPivot> {
            out(Vec2(600f, 600f)); val a = pivot(Vec2(450f, 700f)); val b = pivot(Vec2(660f, 760f), 0f, 60f); arrow(a, dot); assertEquals(g.id, a.next); drag(tip, b.centre.value); assertEquals(b.id, p.next); return a to b
        }
        fun holds(a: ChainPivot, b: ChainPivot) { assertEquals(g.id, a.next); assertEquals(b.id, p.next); near(dot, chain.tip(a)); near(b.centre.value, chain.tip(p)); near(b.centre.value, tip, 0.1f) }
    }

    @Test fun inTheMiddleOfAChainItStaysThere() {
        val s = Stage(); val (a, b) = s.middle(); val at = a.centre.value; val bt = b.centre.value; val end = s.chain.tip(b); val dot = s.dot
        s.wall(); assertEquals(Mode.C, s.e.mode); s.holds(a, b); near(at, a.centre.value); near(bt, b.centre.value); near(end, s.chain.tip(b)); near(dot, s.dot)
        // swung round its foot, the arrows give and the pivots stay
        s.drag(s.dot, s.dot + Vec2(20f, 120f)); assertTrue(s.dot.distanceTo(dot) > 60f); s.holds(a, b); near(at, a.centre.value); near(bt, b.centre.value)
        // off the wall it is all still there
        val now = s.dot; s.e.pointerDown(s.dot, InputDevice.TOUCH); s.e.pointerUp(); s.rest(); assertTrue(s.g.free); s.holds(a, b); near(now, s.dot); near(at, a.centre.value); near(bt, b.centre.value)
    }

    @Test fun thePageGoesAndTheArrowsGive() {
        val s = Stage(); val (a, b) = s.middle(); s.wall(); val at = a.centre.value; val bt = b.centre.value; val dot = s.dot; val was = s.chain.state()
        for (y in listOf(-150f, -300f, 200f)) { s.page(PageLie(Vec2(0f, y))) ; s.holds(a, b); near(dot, s.dot) }
        near(at + Vec2(0f, -250f), a.centre.value, 0.2f); s.page(PageLie(Vec2(0f, 250f))); near(bt, b.centre.value, 0.2f); assertTrue("there and back again changes nothing", was.same(s.chain.state()))
        s.page(PageLie(Vec2(-90f, 30f), 1.4f)); s.holds(a, b); near(dot, s.dot); near(at * 1.4f + Vec2(-90f, 30f), a.centre.value, 0.2f)
    }

    @Test fun thePenTurnsWhatComesAfterTheHeldDot() {
        val s = Stage(); val (a, b) = s.middle(); s.wall(); val at = a.centre.value; val dot = s.dot
        assertTrue(s.chain.stopped(a)); assertNull(s.chain.gearsOf(a)); assertNull("its arrow only reaches for the dot", s.chain.startLinkedRide(at + (at - s.dot).normalized() * s.chain.radius(a), 3f))
        assertTrue(s.chain.heldLead(s.p)); assertFalse(s.chain.isGear(s.p)); assertTrue(s.chain.isGear(b)); val r = s.chain.radius(s.p); val g = s.chain.angle(s.p); val rb = s.chain.radius(b)
        s.riding = true; val ride = s.chain.startLinkedRide(s.tip, 4f)!!
        for (i in 1..30) { ride.move(dot + Vec2.fromAngle(g + i * 0.05f) * r); s.frame(); near(dot, s.dot); near(b.centre.value, s.tip, 0.1f); assertEquals(rb, s.chain.radius(b), 0.1f) }
        ride.end(); s.riding = false; s.rest(); assertTrue(ride.points.size > 10); near(at, a.centre.value); s.holds(a, b); near(dot + Vec2.fromAngle(g + 1.5f) * r, b.centre.value, 1f)
    }

    @Test fun severalMeetingsHold() {
        val s = Stage(); s.out(Vec2(560f, 600f)); val a = s.pivot(Vec2(380f, 620f)); s.arrow(a, s.tip); val b = s.pivot(Vec2(600f, 830f)); s.arrow(b, s.tip); assertEquals(2, s.chain.joints().size)
        val at = a.centre.value; val bt = b.centre.value; fun met() { val j = s.chain.joints(); assertEquals(2, j.size); for (x in j) for (id in listOf(x.from, x.to)) s.chain.byId(id)!!.let { assertEquals(s.chain.radius(it), it.centre.value.distanceTo(x.at), 0.1f) } }
        s.wall(); assertEquals(Mode.C, s.e.mode); met(); near(at, a.centre.value); near(bt, b.centre.value)
        s.page(PageLie(Vec2(0f, -120f))); met(); near(at + Vec2(0f, -120f), a.centre.value, 0.1f); near(bt + Vec2(0f, -120f), b.centre.value, 0.1f); s.drag(s.dot, s.dot + Vec2(0f, 90f)); met(); near(at + Vec2(0f, -120f), a.centre.value, 0.1f)
    }

    @Test fun joinedOnTheWallItFollowsThePageToo() {
        val s = Stage(); s.drag(s.dot, Vec2(600f, 600f)); s.wall(); assertEquals(Mode.C, s.e.mode); val b = s.pivot(Vec2(300f, 300f)); val d = s.chain.beginDrag(b.centre.value)!!
        val to = s.tip; for (i in 1..30) { d.move(Vec2(300f, 300f).lerp(to, i / 30f)); s.frame() }; s.rest(); s.drag(s.dot, s.dot + Vec2(0f, 40f))
        // a string from a pivot onto the red dot
        val a = s.pivot(Vec2(420f, 420f)); s.arrow(a, s.dot); assertEquals(PivotChain.HOST, a.next); val at = a.centre.value; s.page(PageLie(Vec2(0f, -100f))); assertNotNull(a.next); near(at + Vec2(0f, -100f), a.centre.value, 0.1f); near(s.dot, s.chain.tip(a))
    }

    @Test fun betweenTwoWallsItIsStillTheTrack() {
        val s = Stage(); s.out(Vec2(500f, 600f)); val b = s.pivot(s.tip + Vec2(0f, 40f), 0f, 50f); s.drag(s.tip, b.centre.value); val bt = b.centre.value
        s.wall(); s.wall(false); assertEquals(Mode.D, s.e.mode); assertEquals("led along the track, as ever", b.id, s.chain.hostNext); near(bt, b.centre.value, 0.3f); near(bt, s.tip, 0.3f)
        s.page(PageLie(Vec2(0f, -60f))); assertEquals(b.id, s.chain.hostNext); near(bt + Vec2(0f, -60f), b.centre.value, 0.3f); near(b.centre.value, s.tip, 0.3f)
        // with a link before it too it is a held dot
        val a = s.pivot(Vec2(300f, 300f)); s.arrow(a, s.dot); s.holds(a, b); assertTrue(abs(s.dot.y - 600f) < 1f)
    }

    @Test fun theArrowOnAWallComesOffLikeAnyOther() {
        val s = Stage(); val (a, b) = s.middle(); s.wall(); val bt = b.centre.value; val dot = s.dot; s.drag(s.tip, s.tip + Vec2(-90f, 40f)); assertNull(s.p.next); assertEquals(s.g.id, a.next); near(bt, b.centre.value); near(dot, s.dot)
        s.drag(s.tip, bt); s.holds(a, b); near(dot, s.dot)
    }

    @Test fun openCalipersAreARuler() {
        val s = Stage(); s.e.rules = true; s.drag(s.dot, Vec2(500f, 600f)); s.e.setOuterGap(300f); s.e.evaluateState(); s.rest(); assertEquals(Mode.B1, s.e.mode)
        fun feet(): List<Vec2> { return (0..1).map { i -> s.e.contactPoint(i) } }
        val f = feet(); val o = s.dot; fun still() { f.zip(feet()).forEach { (x, y) -> near(x, y, 0.2f) } }
        // a finger slides the dot between the legs, however crooked it goes on
        s.drag(o, o + Vec2(60f, 25f)); near(o + Vec2(60f, 0f), s.dot, 0.2f); still()
        // across the line it carries it all
        s.drag(s.dot, s.dot + Vec2(20f, 90f)); near(o + Vec2(80f, 90f), s.dot, 0.5f); near(f[0] + Vec2(20f, 90f), feet()[0], 0.5f)
        // pushed on past a leg it takes it all along
        val g = feet(); s.drag(s.dot, s.dot + Vec2(200f, 0f)); assertTrue(feet()[0].x > g[0].x + 50f)
        // the pen on it draws the line, legs still
        val h = feet(); val was = s.e.ink.strokes.size; s.e.pointerDown(s.dot, InputDevice.STYLUS); val d = s.dot; for (i in 1..40) { s.e.pointerMove(d + Vec2(-2f * i, i * 0.4f)); s.frame() }; s.e.pointerUp(); s.rest()
        assertEquals(was + 1, s.e.ink.strokes.size); val line = s.e.ink.strokes.last(); assertTrue(line.all { abs(it.y - d.y) < 0.05f }); assertEquals(-80f, line.last().x - d.x, 0.5f); h.zip(feet()).forEach { (x, y) -> near(x, y, 0.2f) }
    }
}
