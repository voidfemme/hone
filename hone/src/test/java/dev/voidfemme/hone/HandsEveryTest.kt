package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.Gesture as G
import dev.voidfemme.hone.core.apparatus.GestureAct as Act
import dev.voidfemme.hone.core.apparatus.GestureMap
import dev.voidfemme.hone.core.apparatus.GesturePart as Part
import dev.voidfemme.hone.core.apparatus.GestureSpot
import dev.voidfemme.hone.core.apparatus.Mode as Shape
import dev.voidfemme.hone.core.apparatus.Stance
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Everything a gesture can be given, on the red dot, in the states that are quick to make: it does something, and leaves nothing in hand or lost. By touch. */
class HandsEveryTest : WithInstruments() {
    private val two = android.view.MotionEvent.TOOL_TYPE_FINGER
    private fun make(g: G, v: Vec2) {
        when (g) {
            G.TAP -> touch(v)
            G.HOLD -> { val f = finger(); f.down(px(v)); idle(600); f.up(); idle(500) }
            G.DRAG -> drag(v, v + Vec2(45f, 38f))
            G.FLICK -> { val f = finger(); f.down(px(v)); val o = Vec2(35f, 90f) - v; for (i in 1..6) f.move(0 to px(v + o * (i / 14f))); f.up(); idle(900) }
            G.TWO -> { val f = Touch(two, two); f.down(px(v)); f.down(px(v + Vec2(90f, 0f)), 1); for (i in 1..12) f.move(1 to px(v + Vec2(90f + 3f * i, 0f))); f.up(1); f.up(); idle(700) }
            G.PEN -> { val f = pen(); f.down(px(v)); for (i in 1..20) f.move(0 to px(v + Vec2(3f * i, 1f * i))); f.up(); idle(500); penAway() }
        }
    }
    private fun give(s: GestureSpot, a: Act) { page.settings.gestures = GestureMap.START.with(s, a); page.trials.apply() }
    private fun sound(why: String) {
        assertFalse(why, page.pivots.inHand || page.apparatus.inHand || engine.isHeld)
        for (p in chain.pivots) { val c = p.centre.value; val t = chain.tip(p); assertTrue("$why $c $t", (c.x + c.y + t.x + t.y).isFinite() && c.x in -300f..1200f && c.y in -300f..1500f) }
        val o = engine.pivot.value; assertTrue("$why $o", (o.x + o.y + engine.triExt.value).isFinite())
    }

    private fun pivots(stance: Stance, set: () -> ChainPivot) {
        var n = 0
        for (g in G.entries) for (a in Act.entries) { val s = GestureSpot(false, stance, Part.DOT, g); if (!GestureMap.START.fits(a, s) || GestureMap.START.act(s) == a) continue
            page.pivots.putAllAway(); page.settings.gestures = GestureMap.START; page.trials.apply(); idle(200); val p = set(); give(s, a); val was = page.trials.toString(); make(g, p.centre.value); sound("$stance $g $a $was"); n++ }
        assertTrue("$n", n > 8)
    }
    @Test fun onAPivotAlone() { turnOn(Trial.MAP, Trial.PIN, Trial.ONE, Trial.PULL, Trial.BACK, Trial.SPIRAL); pivots(Stance.ALONE) { pivot(Vec2(420f, 500f)) } }
    @Test fun onAGear() { turnOn(Trial.MAP, Trial.PIN, Trial.ONE, Trial.PULL, Trial.BACK, Trial.FOLD); pivots(Stance.GEAR) { val a = pivot(Vec2(330f, 600f)); val b = pivot(Vec2(480f, 600f)); drag(chain.tip(a), b.centre.value); b } }

    private fun tool(stance: Stance, set: () -> Unit) {
        for (g in G.entries) for (a in Act.entries) { val s = GestureSpot(true, stance, Part.DOT, g); if (!GestureMap.START.fits(a, s) || GestureMap.START.act(s) == a || a == Act.MENU || a == Act.WIDTH) continue
            page.settings.gestures = GestureMap.START; page.trials.apply(); page.apparatus.foldAway(); idle(900); set(); give(s, a); make(g, engine.pivot.value); idle(500); sound("$stance $g $a") 
            if (a == Act.HOME && g != G.FLICK) assertEquals("$stance $g", Shape.A, engine.mode) }
    }
    private fun leg(right: Boolean) = (0..1).map { i -> engine.barPolygon(i).reduce { x, y -> x + y } / 4f }.let { if (right) it.maxBy { v -> v.x } else it.minBy { v -> v.x } }
    @Test fun onTheApparatusAlone() { turnOn(Trial.MAP, Trial.PIN, Trial.GUEST); tool(Stance.ALONE) { drag(engine.pivot.value, Vec2(420f, 560f)); assertEquals(Shape.B, engine.mode) } }
    @Test fun onOpenCalipers() { turnOn(Trial.MAP, Trial.RULER, Trial.LEVEL, Trial.MARKS); tool(Stance.CALIPERS) { drag(engine.pivot.value, Vec2(420f, 560f)); page.setCaliperWidth("4 cm"); idle(900); assertEquals(Shape.B1, engine.mode) } }
    @Test fun onAWall() { turnOn(Trial.MAP, Trial.RULER); tool(Stance.SWING) { drag(engine.pivot.value, Vec2(420f, 560f)); leg(true).let { drag(it, it + Vec2(900f, 0f)) }; assertEquals(Shape.C, engine.mode) } }
}
