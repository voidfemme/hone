package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The apparatus as one of the pivots (voidfemme, 12/29: "completely interchangeable with a pivot"). */
class GuestTest {
    private fun near(a: Vec2, b: Vec2, by: Float = 0.05f) = assertEquals("$a and $b", 0f, a.distanceTo(b), by)
    private val area = WorkspaceBounds(112f, 0f, 900f, 1300f, 16f, 40f, 80f)

    /** Both sides worked frame by frame, as the app does. */
    private inner class Stage(one: Boolean = true) {
        val chain = PivotChain().apply { oneJoint = one; branches = true }
        val e = ApparatusEngine().apply { staysOpen = true; setWorkspace(area); roams = true }
        val g = Guest(Guest.FIRST, chain, e); var riding = false; var most = 0f
        val p get() = g.piece!!; val tip get() = e.kin.tip(e.currentPose())
        init { e.moved = { sync() }; e.tapped = { g.tap() != null }; e.tipPull = { g.pulls(it) } }
        fun sync() { val here = chain.pivots.any { it.guest == null }; g.sync(here, chain.hostTaken, riding); if (here && g.free) { chain.host = null; chain.hostDot = null } else { chain.host = e.chainRail(); chain.hostDot = e.pinDot() } }
        fun frame() {
            e.step(); chain.step(); sync()
            // never two of anything: what is drawn of the one is where the other is
            g.piece?.let { near(e.pivot.value, it.centre.value, 1e-3f); if (it.next != null && chain.tip(it).distanceTo(it.centre.value) > it.guest!!.engine.kin.dims.triHeight + 3f) near(chain.tip(it), tip, 0.1f) }
        }
        fun rest() = repeat(400) { frame() }
        fun drag(a: Vec2, b: Vec2, n: Int = 40, tool: InputDevice = InputDevice.TOUCH) { assertTrue(e.pointerDown(a, tool)); for (i in 1..n) { e.pointerMove(a.lerp(b, i / n.toFloat())); frame() }; e.pointerUp(); rest() }
        fun out(at: Vec2, reach: Float = 0f) { drag(e.pivot.value, at); if (reach > 0f) { val t = tip; drag(t, t + (t - e.pivot.value).normalized() * reach); assertTrue(e.compass) } }
        fun pivot(at: Vec2, angle: Float = 0f, length: Float = 72f) = chain.add(at, angle, length).also { rest() }
        fun arrow(q: ChainPivot, to: Vec2) { val d = chain.beginDrag(chain.tip(q))!!; val a = chain.tip(q); for (i in 1..30) { d.move(a.lerp(to, i / 30f)); frame() }; rest() }
        fun dot(q: ChainPivot, to: Vec2) { val d = chain.beginDrag(q.centre.value)!!; val a = q.centre.value; for (i in 1..30) { d.move(a.lerp(to, i / 30f)); frame() }; rest() }
    }

    @Test fun aloneItIsNoPieceAndBesideAPivotItIsOne() {
        val s = Stage(); s.out(Vec2(450f, 600f), 50f); assertNull(s.g.piece); val was = s.e.targetPose()
        val a = s.pivot(Vec2(300f, 300f)); assertNotNull(s.g.piece); assertEquals(was, s.e.targetPose()); assertFalse(s.g.joined); assertFalse(s.p.folded)
        near(s.tip, s.chain.tip(s.p)); s.drag(s.e.pivot.value, Vec2(500f, 700f)); near(Vec2(500f, 700f), s.p.centre.value)
        assertTrue("a new pivot's number is not the apparatus's", s.pivot(Vec2(200f, 900f)).id < 10)
        s.chain.remove(a.id); s.chain.remove(s.chain.pivots.last { it.guest == null }.id); s.rest(); assertNull(s.g.piece)
    }

    @Test fun itsTipClicksOntoADotAnyWayTheFingerGoes() {
        val s = Stage(); s.out(Vec2(450f, 600f), 40f); val a = s.pivot(Vec2(560f, 640f)); val stood = s.e.pivot.value
        s.drag(s.tip, a.centre.value + Vec2(3f, 2f)); assertEquals(a.id, s.p.next); near(a.centre.value, s.tip); near(stood, s.e.pivot.value)
        // on a dot, its arrow carries that dot, like a pivot's
        s.drag(s.tip, Vec2(600f, 700f)); near(Vec2(600f, 700f), a.centre.value, 0.5f); near(a.centre.value, s.tip)
        // and the dot carried by itself pulls the arrow
        s.dot(a, Vec2(520f, 760f)); near(Vec2(520f, 760f), s.tip); near(stood, s.e.pivot.value)
        // not nearer than the arrow can be short
        s.dot(a, stood + Vec2(5f, 0f)); assertTrue(s.tip.distanceTo(stood) >= s.e.kin.dims.triHeight); near(a.centre.value, s.tip, 0.5f)
    }

    @Test fun inTheMiddleOfGears() {
        val s = Stage(); s.out(Vec2(450f, 600f), 50f); val a = s.pivot(Vec2(300f, 600f)); val b = s.pivot(Vec2(560f, 700f), 0f, 60f)
        s.arrow(a, s.e.pivot.value); assertEquals(s.g.id, a.next); s.drag(s.tip, b.centre.value); assertEquals(b.id, s.p.next); assertTrue(s.chain.isGear(s.p))
        // one joint: the others stay
        val at = a.centre.value; val bt = b.centre.value; val end = s.chain.tip(b); s.drag(s.e.pivot.value, Vec2(430f, 500f)); near(at, a.centre.value); near(bt, b.centre.value); near(end, s.chain.tip(b)); near(Vec2(430f, 500f), s.e.pivot.value, 1f); near(bt, s.tip); near(s.e.pivot.value, s.chain.tip(a))
        // the pen turns it all, and the apparatus with it
        val r = s.chain.radius(a); val g0 = s.chain.angle(a); s.riding = true; val ride = s.chain.startLinkedRide(at + Vec2.fromAngle(g0) * r)!!
        for (i in 1..60) { ride.move(at + Vec2.fromAngle(g0 + i * 0.05f) * r); s.frame(); near(s.chain.tip(a), s.e.pivot.value, 0.01f); near(b.centre.value, s.tip, 0.05f) }
        ride.end(); s.riding = false; val now = s.e.pivot.value; s.rest(); near(now, s.e.pivot.value); assertTrue(ride.points.size > 20)
        // a tap turns it the other way, and it stays joined
        val back = s.p.reverse; s.e.pointerDown(s.e.pivot.value, InputDevice.TOUCH); s.e.pointerUp(); s.rest(); assertEquals(!back, s.p.reverse); assertEquals(b.id, s.p.next)
    }

    @Test fun itLeadsAndRestsWhereItWasTurnedTo() {
        val s = Stage(); s.out(Vec2(450f, 600f), 60f); val b = s.pivot(Vec2(450f, 780f), 0f, 50f); s.drag(s.tip, b.centre.value); assertEquals(b.id, s.p.next); assertTrue(s.g.penRides(b.centre.value))
        val o = s.e.pivot.value; val r = s.tip.distanceTo(o); val a = (s.tip - o).angle(); s.riding = true; val ride = s.chain.startLinkedRide(s.tip)!!
        for (i in 1..20) { ride.move(o + Vec2.fromAngle(a + i * 0.05f) * r); s.frame() }; ride.end(); s.riding = false; s.rest()
        near(o + Vec2.fromAngle(a + 1f) * r, s.tip, 0.5f); near(o, s.e.pivot.value)
    }

    @Test fun aStringPinWhoseLegsAreFree() {
        val s = Stage(); s.out(Vec2(500f, 600f)); val a = s.pivot(Vec2(350f, 600f)); s.arrow(a, s.e.pivot.value); assertTrue(s.p.folded); assertTrue(s.chain.isString(a))
        s.riding = true; s.chain.startLinkedRide(Vec2(420f, 680f), anywhere = true)!!.end(); s.riding = false; s.rest(); val loop = a.loop!!; val at = a.centre.value; val dot = s.e.pivot.value
        // widened and turned by its legs, the ellipse doesn't move
        s.e.setOuterGap(200f); s.e.evaluateState(); s.rest(); assertEquals(Mode.B1, s.e.mode); assertEquals(loop, a.loop!!, 0.0); near(dot, s.e.pivot.value); near(at, a.centre.value)
        val turn = s.e.angle.value; s.drag(s.tip, dot + Vec2(90f, 10f)); assertTrue(kotlin.math.abs(angleDelta(turn, s.e.angle.value)) > 0.5f); assertEquals(loop, a.loop!!, 0.0); near(at, a.centre.value)
        // carried as far as the string goes, no further, and the other pin stays
        s.drag(dot, dot + Vec2(300f, 200f)); near(at, a.centre.value); assertNotNull(s.chain.string(a)); near(s.e.pivot.value, s.p.centre.value); near(s.e.pivot.value, s.chain.tip(a))
    }

    @Test fun tipToTipAndOnFromThere() {
        val s = Stage(); s.out(Vec2(450f, 600f), 40f); val r0 = s.tip.distanceTo(s.e.pivot.value)
        val a = s.pivot(Vec2(300f, 600f)); s.arrow(a, s.tip); assertEquals(1, s.chain.joints().size); val b = s.pivot(Vec2(640f, 560f)); s.drag(s.tip, s.chain.tip(b)); s.rest()
        if (s.chain.joints().size < 2) s.arrow(b, s.tip)
        assertEquals(2, s.chain.joints().size); val j = s.chain.joints(); assertTrue(j.all { it.from == s.g.id || it.to == s.g.id }); assertTrue(r0 > 0f)
        // the pen goes from the one's circle onto the apparatus's and on to the other's
        val o = s.e.pivot.value; val first = j.first { it.from == a.id || it.to == a.id }.at; val c = a.centre.value; val f = (first - c).angle(); val ra = s.chain.radius(a); s.riding = true
        val ride = s.chain.startRide(c + Vec2.fromAngle(f - 0.8f) * ra)!!; for (i in 1..20) { ride.move(c + Vec2.fromAngle(f - 0.79f + 0.04f * i) * ra); s.frame() }
        val rg = s.chain.radius(s.p); val g0 = (first - o).angle(); val way = if ((first - c).dot(first - o) > 0f) 1f else -1f; for (i in 1..30) { ride.move(o + Vec2.fromAngle(g0 + way * 0.03f * i) * rg); s.frame() }
        assertEquals(listOf(a.id, s.g.id), ride.path); s.riding = false; s.rest(); near(o + Vec2.fromAngle(g0 + way * 0.9f) * rg, s.tip, 1f)
        // its dot moved by itself: both dots stay, both still touch
        val at = a.centre.value; val bt = b.centre.value; s.drag(o, o + Vec2(20f, -60f)); near(at, a.centre.value); near(bt, b.centre.value); assertEquals(2, s.chain.joints().size); assertEquals(s.chain.radius(s.p), s.tip.distanceTo(s.e.pivot.value), 0.1f)
    }

    @Test fun severalArmsFromItsDot() {
        val s = Stage(); s.out(Vec2(450f, 600f), 50f); val a = s.pivot(Vec2(300f, 600f)); val b = s.pivot(Vec2(600f, 800f), 1f); s.arrow(a, s.e.pivot.value); s.dot(b, s.e.pivot.value + Vec2(2f, 1f))
        assertEquals(s.g.id, b.stem); assertTrue(s.g.coveredAt(s.e.pivot.value)); assertEquals(2, s.chain.allGears(a).size); s.drag(s.e.pivot.value, Vec2(470f, 520f)); near(s.e.pivot.value, b.centre.value); near(Vec2(470f, 520f), s.e.pivot.value, 1f)
    }

    @Test fun ontoAWallAndOff() {
        val s = Stage(); s.out(Vec2(700f, 600f), 50f); val b = s.pivot(s.tip + Vec2(0f, 40f), 0f, 50f); s.drag(s.tip, b.centre.value); assertEquals(b.id, s.p.next); val at = b.centre.value
        val i = if (s.e.barPolygon(0).sumOf { it.x.toDouble() } > s.e.barPolygon(1).sumOf { it.x.toDouble() }) 0 else 1; val leg = s.e.barPolygon(i).reduce { x, y -> x + y } / 4f
        s.drag(leg, leg + Vec2(900f, 0f)); assertEquals(Mode.C, s.e.mode); assertEquals("still joined", b.id, s.p.next); near(at, b.centre.value); near(b.centre.value, s.tip, 0.1f)
        s.e.pointerDown(s.e.pivot.value, InputDevice.TOUCH); s.e.pointerUp(); s.rest(); assertEquals(Mode.B, s.e.mode); assertNull(s.chain.hostNext); assertEquals(b.id, s.p.next); near(b.centre.value, s.tip, 0.1f)
    }

    @Test fun putAwayTheRestStands() {
        for (one in listOf(true, false)) {
            val s = Stage(one); s.out(Vec2(450f, 600f), 50f); val a = s.pivot(Vec2(300f, 600f)); val b = s.pivot(Vec2(560f, 700f), 0f, 60f); s.arrow(a, s.e.pivot.value); s.drag(s.tip, b.centre.value)
            val tip = s.chain.tip(a); val bt = b.centre.value; s.drag(s.e.pivot.value, s.e.home!!); assertEquals(Mode.A, s.e.mode); assertNull(s.g.piece); assertEquals(2, s.chain.pivots.size); near(tip, s.chain.tip(a), 0.5f); near(bt, b.centre.value, 0.5f); assertNull(a.next)
        }
    }

    @Test fun undoAndTheOtherPagesPins() {
        val s = Stage(); s.out(Vec2(450f, 600f), 50f); val a = s.pivot(Vec2(300f, 600f)); s.arrow(a, s.e.pivot.value); val was = s.chain.state(); val place = s.e.place(); assertTrue(was.same(s.chain.state()))
        s.drag(s.e.pivot.value, Vec2(520f, 480f)); assertFalse(was.same(s.chain.state())); s.e.glideTo(place); s.chain.restore(was); s.g.trust(); s.rest(); near(Vec2(450f, 600f), s.e.pivot.value, 0.1f); assertEquals(s.g.id, a.next); assertTrue(was.same(s.chain.state()))
        val kept = was.alone(); val c = PivotChain(); c.restore(kept); assertEquals(1, c.pivots.size); assertNull(c.pivots.single().next); assertEquals(150f, c.radius(c.pivots.single()), 1f)
    }

    @Test fun twoOfThem() {
        val s = Stage(); s.out(Vec2(450f, 600f), 50f); val f = ApparatusEngine().apply { staysOpen = true; setWorkspace(area.copy(storageTop = 140f)); roams = true }
        val h = Guest(Guest.FIRST + 1, s.chain, f); fun both() { f.step(); s.frame(); h.sync(true, false, false); s.sync() }
        f.pointerDown(f.pivot.value, InputDevice.TOUCH); for (i in 1..30) { f.pointerMove(f.pivot.target.lerp(Vec2(600f, 720f), i / 30f)); both() }; f.pointerUp(); s.pivot(Vec2(250f, 900f)); repeat(300) { both() }
        val a = s.tip; assertTrue(s.e.pointerDown(a, InputDevice.TOUCH)); for (i in 1..40) { s.e.pointerMove(a.lerp(f.pivot.value, i / 40f)); both() }; s.e.pointerUp(); repeat(300) { both() }
        assertEquals(h.id, s.p.next); near(f.pivot.value, s.tip); f.pointerDown(f.pivot.value, InputDevice.TOUCH); for (i in 1..30) { f.pointerMove(Vec2(600f, 720f).lerp(Vec2(560f, 800f), i / 30f)); both() }; f.pointerUp(); repeat(300) { both() }
        near(f.pivot.value, s.tip); near(Vec2(560f, 800f), f.pivot.value, 1f); near(Vec2(450f, 600f), s.e.pivot.value, 0.5f)
    }
}
