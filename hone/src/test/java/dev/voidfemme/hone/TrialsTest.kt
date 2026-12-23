package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.TriangleGesture
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import dev.voidfemme.hone.core.apparatus.Mode as Shape

/** The instruments worked by touch, with experiments turned on where the user turns them on. */
abstract class WithInstruments : Drawers() {
    protected val engine get() = page.apparatus.engine
    protected val chain get() = page.pivots.chain
    protected fun px(v: Vec2) = v.x * d to v.y * d
    protected fun drag(a: Vec2, vararg b: Vec2, hold: Long = 0, tool: Touch = finger()) {
        tool.down(px(a)); var from = a
        for (q in b) { for (i in 1..30) tool.move(0 to px(from.lerp(q, i / 30f))); from = q }
        idle(96 + hold); tool.up(); idle(800)
    }
    protected fun touch(v: Vec2) { tap(px(v)); idle(400) }
    protected fun turnOn(vararg t: Trial) {
        press("tools"); idle(200); press("width"); idle(200)
        for (x in t) { assertFalse(page.settings.tries(x)); pressIn(x.label); assertTrue(page.settings.tries(x)) }
        press("tools"); idle(300)
    }
    protected fun pivot(at: Vec2): ChainPivot {
        val n = chain.pivots.size; val from = at(key("pivot supply")).let { Vec2(it.first / d, it.second / d) }
        drag(from, at); assertEquals(n + 1, chain.pivots.size); return chain.pivots.last()
    }
    protected val tip get() = engine.kin.tip(engine.currentPose())
    /** The apparatus out on the page, its arrow pulled out by [reach]. */
    protected fun compass(at: Vec2 = Vec2(420f, 600f), reach: Float = 60f) { drag(engine.pivot.value, at); val t = tip; drag(t, t + (t - engine.pivot.value).normalized() * reach); assertTrue(engine.compass) }
    protected fun near(a: Vec2, b: Vec2, by: Float = 0.6f) = assertEquals("$a and $b", 0f, a.distanceTo(b), by)
}

class TrialsTest : WithInstruments() {
    @Test fun allOffUntilTurnedOnAndOffAgain() {
        for (t in Trial.entries) assertFalse(t.key, page.settings.tries(t))
        assertNull(chain.reachMatch); assertNull(engine.evenClicks); assertNull(engine.changeOfMind); assertFalse(engine.foldsInPlace); assertNull(page.apparatus.over); assertNull(page.pivots.over)
        press("tools"); idle(200); press("width"); idle(200)
        for (t in Trial.entries) { pressIn(t.label); assertTrue(t.key, page.settings.tries(t)) }
        picture("trials-drawer")
        for (t in Trial.entries) { pressIn(t.label); assertFalse(t.key, page.settings.tries(t)) }
        assertNull(chain.reachMatch); assertNull(engine.evenClicks); assertNull(page.apparatus.over)
    }

    @Test fun everythingOnTogether() {
        turnOn(*Trial.entries.toTypedArray())
        val a = pivot(Vec2(250f, 450f)); val b = pivot(Vec2(400f, 470f)); drag(chain.tip(b), b.centre.value + Vec2(30f, 25f)); drag(chain.tip(a), b.centre.value); assertEquals(b.id, a.next)
        // the pen draws with it, and undo takes the line and the turn back
        val g = chain.gearsOf(a)!!; val e = pen().down(px(g.pen(0.0))); for (i in 1..60) e.move(0 to px(g.pen(i * 0.05))); e.up(); penAway(); wait("the ink") { figures.size == 1 }; idle(800)
        val turned = chain.angle(a); press("undo"); idle(800); assertEquals(0, figures.size); assertTrue(abs(angleDelta(turned, chain.angle(a))) > 0.5f)
        // folded, and a pivot's tip on the curve it draws
        drag(chain.tip(b), a.centre.value, hold = 900); val m = chain.pivots.single(); assertTrue(m.machine != null)
        val low = chain.gearsOf(m)!!.let { q -> (0 until 400).map { q.pen(it * 2 * PI / 400) } }.maxByOrNull { it.y }!!
        val p = pivot(Vec2(low.x, 900f)); drag(chain.tip(p), low + Vec2(1f, 2f)); assertTrue(p.parent != null); picture("all-on")
        press("undo"); idle(800); press("undo"); idle(800); assertEquals(1, chain.pivots.size)
    }

    @Test fun reachesMatch() {
        turnOn(Trial.MATCH)
        val a = pivot(Vec2(250f, 400f)); val b = pivot(Vec2(550f, 750f))
        val r = chain.radius(a, true)
        fun pull(p: ChainPivot, to: Float) { val c = p.centre.value; drag(chain.tip(p), c + (chain.tip(p) - c).normalized() * to) }
        pull(b, r + 40f); assertEquals("far from any, it goes where it is put", r + 40f, chain.radius(b, true), 1f)
        pull(b, r + 3f); assertEquals(r, chain.radius(b, true), 0.01f)
        pull(b, 2 * r - 3f); assertEquals(2 * r, chain.radius(b, true), 0.01f)
        pull(b, r / 2 + 2f); assertEquals(r / 2, chain.radius(b, true), 0.01f)
        // while it is held the circle it matches is shown
        val c = b.centre.value; val t = finger().down(px(chain.tip(b))).to(px(c + (chain.tip(b) - c).normalized() * (r + 2f)), 20)
        assertEquals(1f, chain.reachMatch!!.now!!.times); picture("match-reaches"); t.up(); idle(200); assertNull(chain.reachMatch!!.now)
        // the apparatus matches a pivot
        compass(Vec2(500f, 480f), 20f); val o = engine.pivot.value
        drag(tip, o + (tip - o).normalized() * (2 * r + 3f)); assertEquals(2 * r, engine.kin.tipDistance(engine.currentPose()), 0.1f)
    }

    @Test fun foldsWhereItStands() {
        compass(Vec2(300f, 900f)); touch(engine.pivot.value); idle(600)
        assertEquals(Shape.A, engine.mode); assertTrue("off: to the middle", engine.pivot.value.distanceTo(Vec2(300f, 900f)) > 100f)
        turnOn(Trial.IN_PLACE)
        compass(Vec2(300f, 900f)); val at = engine.pivot.value; touch(at); idle(600)
        assertEquals(Shape.A, engine.mode); assertTrue(engine.parked); near(at, engine.pivot.value)
    }

    @Test fun theSignSaysWhatATapDoes() {
        given("some words"); turnOn(Trial.TAP_SIGN); assertNull(page.trials.nextTap())
        compass(); assertEquals(Trials.Tap.FOLD, page.trials.nextTap()); picture("sign-fold")
        touch(engine.pivot.value); idle(600); assertEquals(Shape.A, engine.mode)
        assertEquals(Trials.Tap.CURSOR, page.trials.nextTap()); picture("sign-cursor")
        touch(engine.pivot.value); idle(800); assertEquals(Shape.CURSOR, engine.mode); assertNull(page.trials.nextTap())
    }

    @Test fun pullThenTurnInOneDrag() {
        fun go(at: Vec2): Pair<Float, Float> {
            compass(at, 50f)
            val o = engine.pivot.value; val out = (tip - o).normalized(); val a0 = engine.triAngle.value; val r0 = tip.distanceTo(o)
            val far = o + out * (r0 + 60f); val f = finger().down(px(tip)).to(px(far), 20)
            assertEquals(TriangleGesture.RADIAL, engine.gesture)
            for (i in 1..40) f.move(0 to px(o + Vec2.fromAngle((far - o).angle() + i * 0.03f) * (r0 + 60f)))
            idle(300); val turned = angleDelta(a0, engine.triAngle.value); val r = tip.distanceTo(o) - r0; f.up(); idle(500)
            return turned to r
        }
        assertEquals("off: a pull stays a pull", 0f, go(Vec2(420f, 600f)).first, 0.01f)
        // its arrow went in: out again, so a tap folds it rather than making it the cursor
        engine.pivot.value.let { o -> drag(tip, o + (tip - o).normalized() * 150f) }; touch(engine.pivot.value); idle(800); assertEquals(Shape.A, engine.mode)
        turnOn(Trial.CHANGE)
        val (turned, r) = go(Vec2(350f, 800f)); assertTrue("$turned", turned > 0.7f); assertEquals("and it is still as far out", 60f, r, 8f)
        // and back to a pull
        val o = engine.pivot.value; val a = (tip - o).angle(); val far = tip.distanceTo(o)
        val f = finger().down(px(tip)); for (i in 1..30) f.move(0 to px(o + Vec2.fromAngle(a + i * 0.03f) * far))
        assertEquals(TriangleGesture.ROTATIONAL, engine.gesture)
        f.to(px(o + Vec2.fromAngle(a + 0.9f) * (far - 50f)), 25); assertEquals(TriangleGesture.RADIAL, engine.gesture); idle(200); assertTrue(tip.distanceTo(o) < far - 15f); f.up()
    }

    @Test fun theSameClicksAtEveryReach() {
        turnOn(Trial.EVEN); compass(Vec2(420f, 600f), 30f)
        val o = engine.pivot.value
        for (reach in listOf(0f, 110f)) {
            val r = tip.distanceTo(o) + reach; if (reach > 0f) drag(tip, o + (tip - o).normalized() * r)
            val a = engine.triAngle.value; val seen = HashSet<Int>()
            val f = finger().down(px(tip)); val far = tip.distanceTo(o)
            for (i in 1..60) { f.move(0 to px(o + Vec2.fromAngle(a + i * 0.0275f) * far)); seen += Math.round(Math.toDegrees(engine.triAngle.target.toDouble())).toInt() }
            assertTrue("$seen", seen.size >= 6 && seen.all { it % 15 == 0 }); f.up(); idle(500)
        }
    }
}
