package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.ChainPivot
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

/** Straight tracks, several arms on one dot, and rods, by touch. */
class BranchTest : WithInstruments() {
    private fun draw(at: (Int) -> Vec2, n: Int) { val before = figures.size; val e = pen().down(px(at(0))); for (i in 1..n) e.move(0 to px(at(i))); e.up(); penAway(); wait("the ink") { figures.size > before } }
    private fun strokes() = figures.sumOf { it.strokes.size }

    @Test fun offADotOnlyPasses() {
        val a = pivot(Vec2(250f, 400f)); val b = pivot(Vec2(420f, 420f)); drag(chain.tip(a), b.centre.value); val c = pivot(Vec2(450f, 800f))
        drag(c.centre.value, b.centre.value); assertNull(c.stem); assertFalse(chain.racks || chain.branches || chain.linkages)
    }

    @Test fun twoArmsDrawAtOnce() {
        turnOn(Trial.BRANCH, Trial.UNDO)
        val a = pivot(Vec2(330f, 450f)); val b = pivot(Vec2(420f, 420f)); drag(chain.tip(a), b.centre.value); val c = pivot(Vec2(450f, 850f)); drag(chain.tip(c), c.centre.value + Vec2(40f, 30f))
        drag(c.centre.value, b.centre.value + Vec2(4f, 2f)); assertEquals(b.id, c.stem); near(b.centre.value, c.centre.value)
        chain.setSpeed(c, Speed.Typed(Speed.of(3, 1), false)); page.pivots.wake(); idle(300); picture("branch-two-arms")
        val g = chain.allGears(a); assertEquals(2, g.size); draw({ g[0].pen(it * 2 * PI / 156) }, 160); assertEquals(2, strokes()); picture("branch-drawn")
        // the one on top comes off when it is pulled, and undo puts it back
        drag(c.centre.value, Vec2(500f, 900f)); assertNull(c.stem); press("undo"); idle(700); assertNotNull(chain.byId(c.id)!!.stem)
    }

    @Test fun rods() {
        turnOn(Trial.LINK)
        val crank = pivot(Vec2(230f, 700f)); val coupler = pivot(Vec2(260f, 620f)); val rocker = pivot(Vec2(450f, 720f)); val joint = pivot(Vec2(430f, 540f))
        drag(chain.tip(joint), joint.centre.value + Vec2(-60f, -70f)); drag(chain.tip(crank), coupler.centre.value); drag(chain.tip(coupler), joint.centre.value)
        drag(chain.tip(rocker), joint.centre.value); assertEquals(joint.id, rocker.next); assertEquals(joint.id, coupler.next); assertTrue(chain.inRods(crank)); picture("rods")
        val c = crank.centre.value; val r = chain.radius(crank); val a = chain.angle(crank); val long = chain.radius(coupler)
        draw({ c + Vec2.fromAngle(a + it * 0.04f) * r }, 120); assertEquals(long, chain.radius(coupler), 0.1f); near(c, crank.centre.value, 0.01f); picture("rods-drawn")
        // a tap on a joint fixes it, and says so
        touch(coupler.centre.value); assertNotNull(coupler.hold); picture("rods-fixed"); touch(coupler.centre.value); assertNull(coupler.hold)
        // the second tip taken off again: gears as before
        drag(chain.tip(rocker), rocker.centre.value + Vec2(60f, 60f)); picture("rods-undone")
    }

    private fun leg(i: Int) = engine.barPolygon(i).let { p -> p.reduce { a, b -> a + b } / p.size.toFloat() }
    private fun walls() { for (i in listOf(1, 0)) { val g = leg(i); drag(g, g + (g - engine.pivot.value).normalized() * 900f) }; assertEquals(dev.voidfemme.hone.core.apparatus.Mode.D, engine.mode) }

    @Test fun aWheelRollsBetweenTheWalls() {
        turnOn(Trial.RACK); drag(engine.pivot.value, Vec2(400f, 560f)); walls()
        val p = pivot(tip + Vec2(-90f, 0f)); drag(engine.pivot.value, engine.pivot.value + Vec2(-88f, 0f)); assertEquals(p.id, chain.hostNext); chain.setSpeed(p, Speed.Typed(Speed.ONE, false)); page.pivots.wake(); idle(300); picture("rack")
        val g = chain.gearsOf(p)!!; assertNotNull(g); val y = chain.tip(p); val from = engine.pivot.value
        // the pen carries the carriage along, and the wheel's tip draws the cycloid
        val n = figures.size; val e = pen().down(px(tip)); val t = tip; for (i in 1..60) e.move(0 to px(t + Vec2(2.5f * i, 0f))); picture("rack-rolling"); e.up(); penAway(); wait("the cycloid") { figures.size > n }; idle(800)
        near(y, chain.tip(p), 1.5f); near(from, engine.pivot.value, 1.5f); picture("rack-drawn")
    }

    @Test fun anArrowDrawnOutIntoASpiral() {
        turnOn(Trial.RACK); drag(engine.pivot.value, Vec2(400f, 560f)); walls()
        val p = pivot(Vec2(300f, 760f)); drag(chain.tip(p), engine.pivot.value); assertEquals(PivotChain.HOST, p.next); assertTrue(chain.winds(p)); page.pivots.wake(); idle(300); picture("spiral")
        val n = figures.size; val from = engine.pivot.value; val e = pen().down(px(from)); for (i in 1..70) e.move(0 to px(from + Vec2(2.5f * i, 0f))); e.up(); penAway(); wait("the spiral") { figures.size > n }; picture("spiral-drawn")
    }
}
