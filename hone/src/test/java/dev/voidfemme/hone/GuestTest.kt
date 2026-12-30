package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Guest
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import dev.voidfemme.hone.core.apparatus.Mode as Shape

/** The apparatus as one of the pivots, by touch (voidfemme, 12/29). */
class GuestTest : WithInstruments() {
    private val self get() = chain.byId(Guest.FIRST)
    private val dot get() = engine.pivot.value
    private fun one() { assertEquals("$dot", 0f, dot.distanceTo(self!!.centre.value), 0.01f); assertEquals(1, chain.pivots.count { it.guest?.engine === engine }) }
    /** A pivot, and the apparatus's own piece not counted. */
    private fun plain(at: Vec2) = at(key("pivot supply")).let { Vec2(it.first / d, it.second / d) }.let { from -> val n = chain.pivots.count { it.guest == null }; drag(from, at); assertEquals(n + 1, chain.pivots.count { it.guest == null }); chain.pivots.last() }
    private fun round(c: Vec2, r: Float, from: Float, by: Float, n: Int = 60) { val p = pen().down(px(c + Vec2.fromAngle(from) * r)); for (i in 1..n) p.move(0 to px(c + Vec2.fromAngle(from + by * i / n) * r)); p.up() }

    @Test fun offItStaysTheHost() {
        compass(); val a = plain(tip + (tip - dot).normalized() * 50f); drag(tip, a.centre.value); assertEquals(a.id, chain.hostNext); assertNull(self)
        turnOn(Trial.GUEST); idle(300); assertNull(chain.hostNext); assertEquals("joined as it was", a.id, self!!.next); one(); assertNull(page.set(Trial.GUEST.key, "off")); page.host.changed(); idle(300); assertNull(self); assertEquals(a.id, chain.hostNext)
    }

    @Test fun inTheMiddleOfGears() {
        turnOn(Trial.GUEST, Trial.ONE, Trial.UNDO); val a = plain(Vec2(260f, 600f)); compass(Vec2(420f, 600f), 40f); assertNotNull(self); val b = plain(Vec2(540f, 720f))
        drag(chain.tip(a), dot); assertEquals(self!!.id, a.next); drag(tip, b.centre.value + Vec2(2f, -2f)); assertEquals(b.id, self!!.next); one(); near(tip, b.centre.value); picture("guest-gears")
        val at = a.centre.value; val bt = b.centre.value; drag(dot, Vec2(400f, 480f)); near(at, a.centre.value, 0.05f); near(bt, b.centre.value, 0.05f); near(Vec2(400f, 480f), dot, 1f); near(tip, bt); picture("guest-gears-moved")
        val was = self!!.reverse; touch(dot); assertEquals(!was, self!!.reverse); assertEquals(b.id, self!!.next); touch(dot)
        val r = chain.radius(a); round(at, r, chain.angle(a), 2.5f); penAway(); wait("the ink") { figures.size == 1 }; near(chain.tip(a), dot); near(tip, b.centre.value); near(at, a.centre.value); picture("guest-gears-drawn")
        press("undo"); idle(900); near(bt, b.centre.value, 1f); near(Vec2(400f, 480f), dot, 1f); one(); press("undo"); idle(900)
        press("undo"); idle(900); press("undo"); idle(900); near(Vec2(420f, 600f), dot, 1f); assertEquals(b.id, self!!.next); one()
    }

    @Test fun aStringRoundAnyOfThem() {
        turnOn(Trial.GUEST, Trial.ONE); val a = plain(Vec2(280f, 600f)); drag(dot, Vec2(420f, 560f)); val b = plain(Vec2(540f, 680f)); drag(chain.tip(b), b.centre.value + Vec2(3f, 0f)); assertTrue(b.folded)
        drag(chain.tip(a), dot); assertEquals(self!!.id, a.next); val t = tip; drag(t, t + (t - dot).normalized() * 40f); drag(tip, b.centre.value); assertEquals(b.id, self!!.next); assertTrue(chain.isString(a))
        pen().down(px(Vec2(420f, 760f))).also { it.move(0 to px(Vec2(422f, 760f))); it.up() }; penAway(); idle(1500); assertNotNull(a.loop); picture("guest-string")
        val at = a.centre.value; val bt = b.centre.value; val loop = a.loop!!; drag(dot, Vec2(430f, 500f)); near(at, a.centre.value, 0.05f); near(bt, b.centre.value, 0.05f); assertEquals(loop, a.loop!!, 0.0); near(tip, bt); picture("guest-string-moved")
    }

    @Test fun aPinForAnEllipseWhoseLegsStillMeasure() {
        turnOn(Trial.GUEST, Trial.ONE, Trial.OVAL); val a = plain(Vec2(300f, 600f)); drag(dot, Vec2(450f, 600f)); drag(chain.tip(a), dot); assertTrue(self!!.folded)
        pen().down(px(Vec2(380f, 690f))).also { it.move(0 to px(Vec2(382f, 690f))); it.up() }; penAway(); idle(1500); val loop = a.loop!!; val at = a.centre.value; val was = dot
        assertTrue(page.setCaliperWidth("4 cm")); idle(900); assertTrue(page.caliperWidth().startsWith("4")); assertEquals(loop, a.loop!!, 0.0); near(was, dot); near(at, a.centre.value); picture("guest-ellipse")
        drag(tip, dot + Vec2(80f, -20f)); near(was, dot); assertEquals(loop, a.loop!!, 0.0); assertTrue(abs(engine.angle.value) > 0.3f); picture("guest-ellipse-turned")
        // and a circle on it joins the ellipse that the two of them hold
        val c = plain(Vec2(375f, 900f)); drag(chain.tip(c), Vec2(375f, 690f)); assertTrue("${c.parent}", c.parent != null)
    }

    @Test fun tipToTipBetweenTwo() {
        turnOn(Trial.GUEST, Trial.ONE); val a = plain(Vec2(260f, 620f)); compass(Vec2(430f, 620f), 30f); drag(chain.tip(a), tip); assertEquals(1, chain.joints().size)
        val b = plain(Vec2(600f, 560f)); drag(chain.tip(b), Vec2(560f, 640f)); drag(tip, chain.tip(b)); if (chain.joints().size < 2) drag(chain.tip(b), tip); assertEquals(2, chain.joints().size); one(); picture("guest-tips")
        val at = a.centre.value; val bt = b.centre.value; drag(dot, dot + Vec2(-10f, -70f)); near(at, a.centre.value, 0.05f); near(bt, b.centre.value, 0.05f); assertEquals(2, chain.joints().size); assertEquals(chain.radius(self!!), tip.distanceTo(dot), 0.2f); picture("guest-tips-moved")
        val j = chain.joints().first { it.from == b.id || it.to == b.id }.at; val o = dot; val r = chain.radius(self!!); val g = (j - o).angle(); round(o, r, g - 0.9f, 0.7f); penAway(); wait("the ink") { figures.size == 1 }; near(o + Vec2.fromAngle(g - 0.2f) * r, tip, 1.5f); picture("guest-tips-drawn")
    }

    @Test fun bothOfThemInOneChain() {
        turnOn(Trial.GUEST, Trial.ONE, Trial.TWO); val e = page.second.engine; compass(Vec2(320f, 620f), 50f); drag(e.pivot.value, Vec2(480f, 700f)); assertNotNull(self); val g = chain.byId(Guest.FIRST + 1)!!
        drag(tip, e.pivot.value); assertEquals(g.id, self!!.next); val b = plain(Vec2(620f, 600f)); e.kin.tip(e.currentPose()).let { t -> drag(t, t + (t - e.pivot.value).normalized() * 40f) }; drag(e.kin.tip(e.currentPose()), b.centre.value); picture("guest-both"); assertEquals(b.id, g.next); one()
        val o = dot; drag(e.pivot.value, Vec2(500f, 520f)); near(o, dot, 0.1f); near(tip, e.pivot.value); near(e.kin.tip(e.currentPose()), b.centre.value); near(Vec2(500f, 520f), e.pivot.value, 1f)
        val home = page.second.engine.home!!; val u = (home - e.pivot.value).normalized(); val from = e.pivot.value; val f = finger().down(px(from)); for (i in 1..5) f.move(0 to px(from + u * (30f * i))); f.up(); idle(1500)
        assertEquals(Shape.A, e.mode); assertNull(chain.byId(g.id)); near(o, dot, 0.1f); near(Vec2(500f, 520f), tip, 1f)
    }

    @Test fun ontoAWallAndOff() {
        turnOn(Trial.GUEST, Trial.ONE, Trial.PIN); compass(Vec2(640f, 600f), 40f); val b = plain(tip + (tip - dot).normalized() * 50f); drag(tip, b.centre.value); assertEquals(b.id, self!!.next)
        val i = if (engine.barPolygon(0).sumOf { it.x.toDouble() } > engine.barPolygon(1).sumOf { it.x.toDouble() }) 0 else 1; val leg = engine.barPolygon(i).reduce { x, y -> x + y } / 4f; drag(leg, leg + Vec2(900f, 0f))
        assertEquals(Shape.C, engine.mode); assertEquals(b.id, self!!.next); near(tip, b.centre.value, 0.5f); picture("guest-wall"); touch(dot); idle(900); assertEquals(Shape.B, engine.mode); assertNull(chain.hostNext); assertEquals(b.id, self!!.next); near(tip, b.centre.value); one(); picture("guest-off-the-wall")
    }

    @Test fun everythingOnAndAnotherPage() {
        turnOn(*Trial.entries.toTypedArray()); val a = plain(Vec2(300f, 600f)); compass(Vec2(470f, 600f), 40f); drag(chain.tip(a), dot); assertEquals(self!!.id, a.next); val at = dot; val first = page.document.id
        page.newDoc(); wait("the new page") { page.opened && page.document.id != first }; idle(500); assertTrue(chain.pivots.isEmpty()); near(at, dot, 1f)
        page.openDoc(first); wait("the first page") { page.opened }; idle(500); assertEquals(1, chain.pivots.count { it.guest == null }); assertNull(chain.byId(a.id)!!.next); near(at, chain.tip(chain.byId(a.id)!!), 1f); picture("guest-all")
    }
}
