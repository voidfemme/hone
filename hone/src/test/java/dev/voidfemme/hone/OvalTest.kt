package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ellipse two pins draw, joined with circles into one curve: by touch. */
class OvalTest : WithInstruments() {
    private fun oval(a: Vec2, b: Vec2, by: Vec2): ChainPivot {
        val p = pivot(a); val q = pivot(b); drag(chain.tip(p), b); assertEquals(q.id, p.next); drag(chain.tip(q), b + Vec2(3f, 0f)); assertTrue(q.folded)
        val e = pen().down(px(by)); e.move(0 to px(by)); e.up(); penAway(); idle(1500); assertNotNull(p.loop); return p
    }

    @Test fun ellipseCircleEllipseInOneLine() {
        turnOn(Trial.OVAL, Trial.ONE); val l = oval(Vec2(250f, 400f), Vec2(350f, 400f), Vec2(300f, 470f)); val p = pivot(Vec2(300f, 600f))
        drag(chain.tip(p), Vec2(303f, 466f)); assertTrue("on the ellipse", p.parent!! < PivotChain.HOST); picture("oval-met"); val r = chain.radius(p); assertEquals(130f, r, 3f)
        val m = oval(Vec2(480f, 540f), Vec2(520f, 640f), Vec2(562f, 580f)); val rim = p.centre.value + Vec2(r, 0f); drag(chain.tip(p), rim); assertEquals("the second one rests on it", p.id, m.rim); assertEquals(r, chain.radius(p), 0.2f); picture("oval-between")
        val js = chain.joints(); val ja = js.first { it.to == p.parent }; val jb = js.first { it.to != p.parent }; val sa = chain.string(l)!!; val sb = chain.string(m)!!; val c = p.centre.value; val n = page.document.items.size
        val a0 = sa.angleOf(ja.at); val a = (ja.at - c).angle(); val turn = angleDelta(a, (jb.at - c).angle()); val b0 = sb.angleOf(jb.at); var path: List<Int> = emptyList(); val old = page.pivots.onRide; page.pivots.onRide = { path = it; old?.invoke(it) }
        val e = pen().down(px(sa.at(a0 + 1.2)))
        for (i in 1..30) e.move(0 to px(sa.at(a0 + 1.2 - i * 0.0402))); for (i in 1..40) e.move(0 to px(c + Vec2.fromAngle(a + turn * i / 39.5f) * r)); for (i in 1..30) e.move(0 to px(sb.at(b0 - i * 0.04))); picture("oval-riding"); e.up(); penAway()
        assertEquals(listOf(ja.to, p.id, jb.to), path); wait("the line") { page.document.items.size > n }; idle(1000)
        // everything carried by its dots, and still joined
        drag(p.centre.value, p.centre.value + Vec2(-10f, 30f)); assertEquals(2, chain.joints().size); drag(m.centre.value, m.centre.value + Vec2(30f, -20f)); assertEquals(2, chain.joints().size); picture("oval-moved")
        // a tap on each red line parts just that one
        touch(chain.joints().first { it.to == jb.to }.at); assertNull(m.rim); assertNotNull(p.parent); touch(chain.joints().single().at); assertNull(p.parent)
    }

    @Test fun offTheEllipseIsOnlyAString() {
        val l = oval(Vec2(250f, 400f), Vec2(350f, 400f), Vec2(300f, 470f)); val p = pivot(Vec2(300f, 600f)); drag(chain.tip(p), Vec2(303f, 466f)); assertNull(p.parent)
        drag(chain.tip(p), Vec2(320f, 520f)); turnOn(Trial.OVAL); drag(chain.tip(p), Vec2(303f, 466f)); assertNotNull(p.parent); val r = chain.radius(p)
        // the switch off again: they part where they stand
        press("tools"); idle(200); press("width"); idle(200); pressIn(Trial.OVAL.label); press("tools"); idle(300); assertNull(p.parent); assertEquals(r, chain.radius(p), 0.5f); assertNotNull(l.loop)
    }
}
