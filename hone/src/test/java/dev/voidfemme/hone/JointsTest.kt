package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.armAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One joint at a time, by touch. */
class JointsTest : WithInstruments() {
    private fun fold(p: ChainPivot) { drag(chain.tip(p), p.centre.value + Vec2(3f, 0f)); assertTrue(p.folded) }

    @Test fun anEllipseTurnedByOnePin() {
        turnOn(Trial.ONE); val a = pivot(Vec2(300f, 500f)); val b = pivot(Vec2(420f, 500f)); drag(chain.tip(a), b.centre.value); assertEquals(b.id, a.next); fold(b)
        pen().down(px(Vec2(360f, 560f))).also { it.move(0 to px(Vec2(362f, 560f))); it.up() }; penAway(); idle(1500); assertNotNull(a.loop); picture("joint-ellipse"); val long = a.loop!!
        val at = a.centre.value; drag(b.centre.value, Vec2(370f, 600f)); near(at, a.centre.value, 0.05f); near(Vec2(370f, 600f), b.centre.value); assertEquals(long, a.loop!!, 0.0); picture("joint-ellipse-turned")
        // the other one
        val there = b.centre.value; drag(at, Vec2(400f, 480f)); near(there, b.centre.value, 0.05f); near(Vec2(400f, 480f), a.centre.value); assertEquals(long, a.loop!!, 0.0)
        // by the arm: both; and by its red mark, which still parts them when it is only tapped
        val arm = a.centre.value.lerp(b.centre.value, 0.3f); val d = Vec2(-60f, 50f); val was = a.centre.value; drag(arm, arm + d); near(was + d, a.centre.value); near(there + d, b.centre.value); picture("joint-ellipse-carried")
        val mark = chain.links().single().at; drag(mark, mark - d); near(was, a.centre.value); near(there, b.centre.value); assertEquals(1, chain.links().size)
        touch(chain.links().single().at); assertTrue(chain.links().isEmpty())
    }

    @Test fun gearsAndMeetings() {
        turnOn(Trial.ONE); val a = pivot(Vec2(260f, 500f)); val b = pivot(Vec2(360f, 480f)); val c = pivot(Vec2(460f, 560f)); drag(chain.tip(a), b.centre.value); drag(chain.tip(b), c.centre.value); val end = chain.tip(c)
        val from = a.centre.value; val to = c.centre.value; drag(b.centre.value, Vec2(340f, 600f)); near(from, a.centre.value, 0.05f); near(to, c.centre.value, 0.05f); near(end, chain.tip(c), 0.05f); near(Vec2(340f, 600f), b.centre.value); picture("joint-gears")
        drag(c.centre.value, Vec2(480f, 620f)); near(end, chain.tip(c), 0.05f); near(Vec2(340f, 600f), b.centre.value)
        // pushed off by a flick or put away it goes alone; the rest stand
        val s = at(key("pivot supply")).let { Vec2(it.first / d, it.second / d) }; drag(c.centre.value, s); assertEquals(2, chain.pivots.size); near(Vec2(340f, 600f), b.centre.value); near(from, a.centre.value, 0.05f)
    }

    @Test fun offItCarriesWhatComesAfter() {
        val a = pivot(Vec2(260f, 500f)); val b = pivot(Vec2(360f, 480f)); val c = pivot(Vec2(460f, 560f)); drag(chain.tip(a), b.centre.value); drag(chain.tip(b), c.centre.value); val to = c.centre.value
        val was = b.centre.value; drag(was, was + Vec2(0f, 60f)); near(to + Vec2(0f, 60f), c.centre.value); val arm = a.centre.value.lerp(b.centre.value, 0.3f); assertNull(chain.armAt(arm))
    }
}
