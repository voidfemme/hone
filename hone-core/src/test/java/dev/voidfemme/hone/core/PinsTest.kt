package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/** The instruments as pins in a page that moves under them (voidfemme, 12/29). */
class PinsTest {
    private fun near(a: Vec2, b: Vec2, by: Float = 0.05f) = assertEquals("$a and $b", 0f, a.distanceTo(b), by)
    private val area = WorkspaceBounds(112f, 0f, 800f, 1200f, 16f, 40f, 80f)
    private fun out(at: Vec2 = Vec2(450f, 600f)) = ApparatusEngine().apply {
        staysOpen = true; setWorkspace(area); roams = true
        pointerDown(pivot.value, InputDevice.TOUCH); pointerMove(at); pointerUp(); settle()
    }
    private fun ApparatusEngine.settle() = repeat(600) { step() }
    private fun ApparatusEngine.drag(a: Vec2, b: Vec2) { assertTrue(pointerDown(a, InputDevice.TOUCH)); for (i in 1..40) { pointerMove(a.lerp(b, i / 40f)); step() }; pointerUp(); settle() }
    private val ApparatusEngine.tip get() = kin.tip(currentPose())

    @Test fun fromOneLieToAnotherAndBack() {
        val a = PageLie(Vec2(112f, -300f), 1f); val b = PageLie(Vec2(-40f, -900f), 1.7f); val p = Vec2(321f, 654f)
        near(p, a.into(a.out(p))); near(b.out(p), a.to(b).out(a.out(p))); near(a.out(p), b.to(a).out(b.out(p)), 0.01f); near(p, a.back.out(a.out(p)))
    }

    @Test fun aChainGoesWithThePageAndStaysAsItIs() {
        val c = PivotChain(); val a = c.add(Vec2(200f, 200f), 0f, 100f); val b = c.add(Vec2(500f, 260f), PI.toFloat(), 120f)
        c.beginDrag(c.tip(a))!!.move(b.centre.target); assertEquals(b.id, a.next); c.settleNow()
        val m = PageLie(Vec2(30f, -2000f), 0.5f); val was = c.state(); val tips = c.pivots.map { c.tip(it) }
        c.slide(m)
        c.pivots.zip(tips).forEach { (p, t) -> near(m.out(t), c.tip(p)) }; assertEquals(60f, c.radius(b), 0.01f); assertTrue(c.atRest()); assertEquals(b.id, a.next)
        assertTrue("the same places on the page", c.state().through(m.back).same(was))
        c.slide(m.back); assertTrue(c.state().same(was))
    }

    @Test fun onTheWayItKeepsGliding() {
        val c = PivotChain(); val a = c.add(Vec2(200f, 200f)); a.centre.target = Vec2(300f, 200f); repeat(5) { c.step() }
        val v = a.centre.value; c.slide(PageLie(Vec2(0f, 50f))); near(v + Vec2(0f, 50f), a.centre.value); near(Vec2(300f, 250f), a.centre.target)
    }

    @Test fun theApparatusGoesWithItOutOfSightAndBack() {
        val e = out(); val pin = ApparatusPin(e); assertTrue(pin.free)
        val t = e.tip; e.drag(t, t + (t - e.pivot.value).normalized() * 70f); assertTrue(e.compass)
        val at = e.pivot.value; val tip = e.tip; val a = PageLie(Vec2(112f, 0f)); val far = PageLie(Vec2(112f, -1500f))
        val place = pin.place(a)
        pin.slide(a, far); near(at + Vec2(0f, -1500f), e.pivot.value); near(tip + Vec2(0f, -1500f), e.tip); e.settle(); near(at + Vec2(0f, -1500f), e.pivot.value)
        assertTrue("moving the page is no move of its own", pin.place(far).same(place))
        // the page's edges changing (the keyboard, say) doesn't pull it back
        e.setWorkspace(area.copy(bottom = 700f)); near(at + Vec2(0f, -1500f), e.pivot.value)
        pin.slide(far, a); near(at, e.pivot.value); near(tip, e.tip); assertEquals(Mode.B, e.mode)
    }

    @Test fun magnifiedItsTipAndLegsStayOnWhatTheyWereOn() {
        val e = out(); val pin = ApparatusPin(e)
        val leg = e.barPolygon(1).reduce { x, y -> x + y } / 4f; e.drag(leg, leg + (leg - e.pivot.value).normalized() * 90f); assertEquals(Mode.B1, e.mode)
        val tips = (0..1).map { e.tipPoint(it) }; val a = PageLie(Vec2(112f, 0f)); val near = PageLie(Vec2(-300f, -400f), 1.6f); val m = a.to(near)
        pin.slide(a, near); near(m.out(e.pivot.value.let { near.to(a).out(it) }), e.pivot.value); near(m.out(tips[1]), e.tipPoint(1), 0.2f)
        // small enough that the legs can't follow, and back: as it was
        pin.slide(near, PageLie(Vec2.Zero, 0.1f)); assertEquals(Mode.B1, e.mode); pin.slide(PageLie(Vec2.Zero, 0.1f), a); for (i in 0..1) near(tips[i], e.tipPoint(i), 0.1f)
    }

    @Test fun onAWallItStays() {
        val e = out(); val leg = e.barPolygon(1).reduce { x, y -> x + y } / 4f; e.drag(leg, leg + (leg - e.pivot.value).normalized() * 900f); assertEquals(Mode.C, e.mode)
        val pin = ApparatusPin(e); assertFalse(pin.free); val at = e.pivot.value; pin.slide(PageLie(Vec2.Zero), PageLie(Vec2(0f, 300f))); near(at, e.pivot.value)
    }

    @Test fun slidUnderStorageItIsNotPutAway() {
        val e = out(Vec2(450f, 80f)); val pin = ApparatusPin(e); val a = PageLie(Vec2.Zero)
        val b = PageLie(e.home!! + Vec2(4f, 4f) - e.pivot.value); pin.slide(a, b); e.evaluateState(); assertEquals(Mode.B, e.mode)
        // sent home, it is
        e.goHome(); e.settle(); assertEquals(Mode.A, e.mode); near(e.home!!, e.pivot.value)
    }

    @Test fun partlyOutOfSightItIsMovedAsFreely() {
        val e = out(); val leg = e.barPolygon(1).reduce { x, y -> x + y } / 4f; e.drag(leg, leg + (leg - e.pivot.value).normalized() * 200f)
        val pin = ApparatusPin(e); val a = PageLie(Vec2.Zero); pin.slide(a, PageLie(Vec2(250f, 0f))); val at = e.pivot.value; val ext = e.bars[1].ext.target
        // its leg is past the edge: the dot taken a little to the left goes just that far
        e.drag(at, at + Vec2(-40f, 30f)); near(at + Vec2(-40f, 30f), e.pivot.value, 0.3f); assertEquals(ext, e.bars[1].ext.target, 0.1f); assertEquals(Mode.B1, e.mode)
        // and to the edge, no further
        e.drag(e.pivot.value, Vec2(900f, 630f)); assertEquals(800f, e.pivot.value.x, 0.3f)
    }

    @Test fun signsAtTheEdge() {
        fun of(p: Vec2) = EdgeMark.of(p, 0f, 0f, 400f, 800f)
        assertNull(of(Vec2(10f, 790f)))
        val up = of(Vec2(200f, -100f))!!; near(Vec2(200f, EdgeMark.INSET), up.at); assertEquals(-PI.toFloat() / 2, up.angle, 0.001f)
        val far = of(Vec2(200f, -3000f))!!; assertTrue(far.size < up.size && far.size >= EdgeMark.LEAST && up.size <= EdgeMark.MOST)
        val side = of(Vec2(900f, 500f))!!; assertEquals(400f - EdgeMark.INSET, side.at.x, 0.01f); assertTrue(side.at.y in 400f..500f)
        near(side.at, Vec2(200f, 400f) + Vec2.fromAngle(side.angle) * side.at.distanceTo(Vec2(200f, 400f)))
    }

    @Test fun undoCountsNoMoveWhenThePageMoved() {
        val e = out(); val pin = ApparatusPin(e); val c = PivotChain(); val p = c.add(Vec2(300f, 300f)); var lie = PageLie(Vec2.Zero)
        fun now() = Moves.State(pin.place(lie), c.state().through(lie.back))
        fun page(to: PageLie) { pin.slide(lie, to); c.slide(lie.to(to)); lie = to }
        val m = Moves({ null }, { null }); m.note(now(), false); page(PageLie(Vec2(40f, -900f), 1.3f)); m.note(now(), false); assertFalse(m.canUndo)
        val stood = lie.into(p.centre.target); c.moveDot(p, Vec2(500f, 500f)); m.note(now(), false); assertTrue(m.canUndo); page(PageLie(Vec2(0f, 100f)))
        var back: Moves.State? = null; m.undo({ back = it }) { false }; assertNotNull(back); c.restore(back!!.chain.through(lie)); near(lie.out(stood), p.centre.target)
        val s = ApparatusPin.seen(back!!.place, lie); assertEquals(e.place().kind, s.kind); assertTrue(s.same(e.place()))
    }
}
