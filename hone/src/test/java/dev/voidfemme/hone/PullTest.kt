package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Guest
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Every joint comes apart the same way (voidfemme, 12/29): its tip pulled off, or a tap on its red mark. By touch. */
class PullTest : WithInstruments() {
    private val a0 = Vec2(260f, 500f); private val b0 = Vec2(460f, 500f)
    private fun met() = pivot(a0).let { a -> val b = pivot(b0); drag(chain.tip(a), a0 + Vec2(90f, 0f)); drag(chain.tip(b), chain.tip(a)); assertEquals(1, chain.joints().size); a to b }
    private fun grip() = tip + (engine.pivot.value - tip).normalized() * 9f
    private fun grab(p: dev.voidfemme.hone.core.apparatus.ChainPivot) = chain.triangle(p).reduce { x, y -> x + y } / 3f

    @Test fun aTipOffADot() {
        turnOn(Trial.PULL, Trial.ONE, Trial.UNDO); val a = pivot(a0); val b = pivot(b0); drag(chain.tip(a), b0); assertEquals(b.id, a.next); val at = grab(a)
        drag(at, at + Vec2(-12f, 0f)); assertEquals("a small pull holds", b.id, a.next)
        drag(at, at + Vec2(-20f, 90f)); assertNull(a.next); near(b0, b.centre.value); near(b0 + Vec2(-20f, 90f), chain.tip(a), 1f); picture("pull-dot")
        press("undo"); idle(900); assertEquals(b.id, a.next); drag(b0, b0 + Vec2(40f, 60f)); assertEquals("the dot still moves by itself", b.id, a.next); near(b0 + Vec2(40f, 60f), b.centre.value, 1f)
    }

    @Test fun eitherTipOffAMeeting() {
        turnOn(Trial.PULL, Trial.ONE, Trial.UNDO); val (a, b) = met(); val j = chain.joints().single().at
        for ((p, q) in listOf(a to b, b to a)) {
            val r = chain.radius(q); val out = (p.centre.value - j).normalized(); val g = grab(p)
            val h = chain.beginDrag(g)!!; h.move(g + out * 12f); h.move(g); idle(300); assertEquals("a small pull holds", 1, chain.joints().size); assertEquals(j.distanceTo(q.centre.value), chain.radius(q), 0.5f)
            drag(g, g + out * 40f); assertEquals(0, chain.joints().size); assertEquals("the other one stays", r, chain.radius(q), 0.5f); near(j + out * 40f, chain.tip(p), 1f); picture("pull-meeting")
            press("undo"); idle(900); assertEquals(1, chain.joints().size)
        }
    }

    @Test fun roundItsCircleItStaysAndMeetsAThird() {
        turnOn(Trial.PULL, Trial.ONE); val (a, b) = met(); val c = pivot(Vec2(460f, 760f)); drag(chain.tip(c), Vec2(460f, 640f)); val r = chain.radius(b); val g = grab(b); val from = (chain.tip(b) - b.centre.value).angle(); val o = g - chain.tip(b)
        val t = finger().down(px(g)); val by = angleDelta(from, Vec2(0f, 1f).angle()); for (i in 1..40) t.move(0 to px(b.centre.value + Vec2.fromAngle(from + by * i / 40) * r + o)); idle(96); t.up(); idle(800)
        assertEquals(1, chain.joints().count { it.from == a.id || it.to == a.id }); assertEquals(r, chain.radius(b), 1f)
        drag(chain.tip(c), chain.tip(b)); assertEquals(2, chain.joints().size); picture("pull-round")
    }

    @Test fun aTapOnTheTipsPartsThem() { turnOn(Trial.PULL); met(); touch(chain.joints().single().at); assertEquals(0, chain.joints().size) }

    @Test fun theApparatusTheSame() {
        turnOn(Trial.PULL, Trial.GUEST, Trial.ONE); val b = pivot(Vec2(600f, 700f)); compass(Vec2(420f, 600f), 40f); drag(tip, b.centre.value); val self = chain.byId(Guest.FIRST)!!; assertEquals(b.id, self.next)
        val o = engine.pivot.value; val g = grip(); drag(g, g + (o - tip).normalized() * 60f); assertNull(self.next); near(Vec2(600f, 700f), b.centre.value); picture("pull-apparatus")
        // tip to tip
        drag(chain.tip(b), Vec2(600f, 640f)); drag(tip, chain.tip(b)); assertNotNull(chain.joints().singleOrNull()); val g2 = grip(); drag(g2, g2 + (o - tip).normalized() * 45f); assertEquals(0, chain.joints().size)
    }

    @Test fun offItIsAsItWas() { val a = pivot(a0); val b = pivot(b0); drag(chain.tip(a), b0); val at = grab(a); drag(at, at + Vec2(0f, 90f)); assertEquals(b.id, a.next); near(b0 + Vec2(0f, 90f), b.centre.value, 1f) }
}
