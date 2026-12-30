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
import dev.voidfemme.hone.core.apparatus.normalizeAngle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gestures changed on the gesture map do what they were changed to (voidfemme, 12/29: "changes to pivots should be inherited by the apparatus, but … not … back onto the pivots"). By touch. */
class HandsTest : WithInstruments() {
    private fun change(vararg l: Triple<GestureSpot, Act?, Unit>) { var m = page.settings.gestures; for ((s, a) in l) m = m.with(s, a); page.settings.gestures = m; page.trials.apply() }
    private fun spot(p: Part, g: G, s: Stance = Stance.EVERY, apparatus: Boolean = false) = GestureSpot(apparatus, s, p, g)
    private infix fun GestureSpot.does(a: Act?) = Triple(this, a, Unit)
    private fun hold(v: Vec2) { val f = finger(); f.down(px(v)); idle(600); f.up(); idle(800) }
    private fun flick(v: Vec2, by: Vec2) { val f = finger(); f.down(px(v)); for (i in 1..6) { f.move(0 to px(v + by * (i / 6f))) }; f.up(); idle(900) }
    private fun mid(p: ChainPivot) = p.centre.value
    /** On the triangle, inside its tip. */
    private fun arrow(p: ChainPivot) = chain.tip(p).lerp(mid(p), 0.12f)
    private fun ready() { turnOn(Trial.MAP, Trial.PIN, Trial.GUEST, Trial.ONE, Trial.PULL, Trial.BACK, Trial.SPIRAL) }
    private fun gears(): Pair<ChainPivot, ChainPivot> { val a = pivot(Vec2(330f, 600f)); val b = pivot(Vec2(480f, 600f)); drag(chain.tip(a), mid(b)); assertTrue(chain.isGear(b)); return a to b }

    @Test fun aTapAHoldAndAFlickDoWhatTheyWereGiven() {
        ready(); val p = pivot(Vec2(420f, 500f)); val o = mid(p)
        change(spot(Part.DOT, G.TAP) does Act.COPY, spot(Part.DOT, G.HOLD) does Act.LOCK, spot(Part.ARROW, G.TAP) does Act.HOME)
        touch(o); assertEquals(2, chain.pivots.size); val q = chain.pivots.last(); near(o + Vec2(28f, 28f), mid(q), 1f); assertEquals(chain.radius(p), chain.radius(q), 0.5f)
        // the drag it always had is still there, at once and exact
        drag(mid(q), Vec2(600f, 700f)); near(Vec2(600f, 700f), mid(q), 1f)
        hold(mid(q)); assertTrue(page.hands.isLocked(q)); picture("hands-locked"); drag(mid(q), Vec2(500f, 800f)); near(Vec2(600f, 700f), mid(q), 1f); hold(mid(q)); assertFalse(page.hands.isLocked(q)); drag(mid(q), Vec2(500f, 800f)); near(Vec2(500f, 800f), mid(q), 1f)
        touch(arrow(q)); idle(1200); assertEquals(listOf(p), chain.pivots)
    }

    @Test fun aDragCanDoWhatAnotherPartDoes() {
        ready(); val p = pivot(Vec2(420f, 500f)); val o = mid(p); val r = chain.radius(p)
        // the dot swings the arrow, and the arrow carries the dot
        change(spot(Part.DOT, G.DRAG) does Act.AIM, spot(Part.ARROW, G.DRAG) does Act.CARRY); drag(o, o + Vec2(0f, -50f)); near(o, mid(p), 0.5f); assertEquals(r + 50f, chain.radius(p), 2f)
        val t = arrow(p); drag(t, t + Vec2(70f, 90f)); near(o + Vec2(70f, 90f), mid(p), 1f); assertEquals(r + 50f, chain.radius(p), 2f)
        // off, everything is as it came
        turnOff(Trial.MAP); val at = mid(p); drag(at, at + Vec2(-40f, 0f)); near(at + Vec2(-40f, 0f), mid(p), 1f)
    }

    @Test fun nothingOnPurposeLeavesItToThePage() {
        ready(); val p = pivot(Vec2(420f, 500f)); val o = mid(p); change(*(G.entries - G.PEN).map { spot(Part.DOT, it) does null }.toTypedArray()); drag(o, o + Vec2(60f, 0f)); near(o, mid(p), 0.5f)
        change(spot(Part.DOT, G.TAP) does Act.TUCK); drag(o, o + Vec2(60f, 0f)); near(o, mid(p), 0.5f)
    }

    @Test fun thePenOnADotDrawsItsLine() {
        ready(); val p = pivot(Vec2(420f, 500f)); change(spot(Part.DOT, G.PEN) does Act.DRAW); val n = figures.size; val o = mid(p); val a = pen().down(px(o)); for (i in 1..30) a.move(0 to px(o + Vec2(3f * i, 0f))); a.up(); idle(900); wait("the line") { !page.waiting && figures.size > n }; near(o, mid(p), 0.5f)
    }

    @Test fun inAChain() {
        ready(); val (a, b) = gears(); val was = b.reverse
        change(spot(Part.DOT, G.HOLD, Stance.GEAR) does Act.TURN, spot(Part.DOT, G.TAP, Stance.GEAR) does Act.NUMBERS, spot(Part.DOT, G.TWO, Stance.GEAR) does Act.GROW, spot(Part.DOT, G.DRAG, Stance.GEAR) does Act.WHOLE)
        hold(mid(b)); assertEquals(!was, b.reverse); touch(mid(b)); assertNotNull(page.hands.numbers(b)); assertNull(page.hands.numbers(a)); picture("hands-numbers"); assertEquals(!was, b.reverse)
        val x = mid(a); val y = mid(b); drag(y, y + Vec2(30f, 80f)); near(x + Vec2(30f, 80f), mid(a), 1f); near(y + Vec2(30f, 80f), mid(b), 1f)
        // two fingers make all of it half as large again, round the dot they are on
        val o = mid(b); val far = mid(a).distanceTo(o); val f = Touch(android.view.MotionEvent.TOOL_TYPE_FINGER, android.view.MotionEvent.TOOL_TYPE_FINGER); f.down(px(o)); f.down(px(o + Vec2(100f, 0f)), 1); for (i in 1..20) f.move(1 to px(o + Vec2(100f + 2.5f * i, 0f))); f.up(1); f.up(); idle(800); near(o, mid(b), 0.5f); assertEquals(far * 1.5f, mid(a).distanceTo(o), 3f); near(mid(b), chain.tip(a), 0.5f)
        // a flick takes it apart, and leaves the dots where they stood
        change(spot(Part.ARROW, G.FLICK) does Act.PART); val m = mid(b); flick(arrow(b), Vec2(170f, 0f)); assertNull(chain.byId(a.id)!!.next); near(m, mid(chain.byId(b.id)!!), 1f)
    }

    @Test fun theApparatusFollowsThePivotAndNotTheOtherWay() {
        ready(); val p = pivot(Vec2(300f, 900f)); drag(engine.pivot.value, Vec2(420f, 500f)); assertEquals(Shape.B, engine.mode); val o = engine.pivot.value
        change(spot(Part.ARROW, G.TAP) does Act.HOME)
        // its own comes first, and stays its own
        change(spot(Part.DOT, G.DRAG, apparatus = true) does Act.AIM); val was = normalizeAngle(engine.triAngle.target); drag(o, o + Vec2(-70f, 0f), o + Vec2(-70f, -60f)); near(o, engine.pivot.value, 0.5f); assertTrue(kotlin.math.abs(normalizeAngle(engine.triAngle.target - was)) > 0.2f || engine.arrowOut)
        val q = mid(p); drag(q, q + Vec2(50f, 0f)); near(q + Vec2(50f, 0f), mid(p), 1f)
        touch(tip.lerp(engine.pivot.value, 0.15f)); idle(1500); assertEquals(Shape.A, engine.mode)
    }

    @Test fun theApparatussOwn() {
        turnOn(Trial.MAP, Trial.RULER); drag(engine.pivot.value, Vec2(420f, 560f)); val o = engine.pivot.value
        change(spot(Part.DOT, G.DRAG, Stance.CALIPERS, true) does Act.CARRY, spot(Part.DOT, G.TAP, Stance.CALIPERS, true) does Act.LEGS_IN, spot(Part.DOT, G.DRAG, Stance.ALONE, true) does Act.LEG, spot(Part.ARROW, G.HOLD, apparatus = true) does Act.HOME)
        // the dot slides the leg on the side the finger sets off to
        drag(o, o + Vec2(90f, 0f)); assertEquals(Shape.B1, engine.mode); near(o, engine.pivot.value, 0.5f); assertTrue(engine.bars.maxOf { it.ext.target } > 60f)
        // open, along the legs, it carries all of it now
        val legs = engine.bars.map { it.ext.target }; drag(o, o + Vec2(-60f, 5f)); near(o + Vec2(-60f, 5f), engine.pivot.value, 1f); engine.bars.map { it.ext.target }.zip(legs).forEach { (a, b) -> assertEquals(b, a, 1f) }
        touch(engine.pivot.value); assertEquals(Shape.B, engine.mode)
        // squeezed by one finger
        change(spot(Part.LEGS, G.DRAG, apparatus = true) does Act.SIZE); val s = engine.kin.dims.scale; val leg = engine.barPolygon(1).reduce { a, b -> a + b } / 4f; val c = engine.pivot.value; drag(leg, c + (leg - c) * 1.6f); assertTrue(engine.kin.dims.scale > s * 1.2f)
        hold(tip.lerp(engine.pivot.value, 0.15f)); idle(1500); assertEquals(Shape.A, engine.mode)
    }

    @Test fun undoTakesItBack() {
        ready(); press("tools"); idle(200); press("width"); idle(200); pressIn(Trial.UNDO.label); press("tools"); idle(300); val p = pivot(Vec2(420f, 500f)); change(spot(Part.DOT, G.TAP) does Act.COPY); touch(mid(p)); assertEquals(2, chain.pivots.size); press("undo"); idle(500); assertEquals(1, chain.pivots.size)
    }

    private fun turnOff(t: Trial) { press("tools"); idle(200); press("width"); idle(200); pressIn(t.label); assertFalse(page.settings.tries(t)); press("tools"); idle(300) }
}
