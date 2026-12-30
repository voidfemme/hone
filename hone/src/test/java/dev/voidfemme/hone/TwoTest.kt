package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import dev.voidfemme.hone.core.apparatus.Mode as Shape

/** A second apparatus with its own place on the rail (voidfemme, 12/29: "each in its own drawer as an independent object"). */
class TwoTest : WithInstruments() {
    private val other get() = page.second.engine
    private fun mid(name: String) = at(key(name)).let { Vec2(it.first / d, it.second / d) }
    private fun tipOf(e: ApparatusEngine) = e.kin.tip(e.currentPose())
    private fun leg(e: ApparatusEngine, i: Int) = e.barPolygon(i).let { q -> q.reduce { x, y -> x + y } / q.size.toFloat() }
    private fun pull(e: ApparatusEngine, by: Float) { val t = tipOf(e); drag(t, t + (t - e.pivot.value).normalized() * by); assertTrue(e.compass) }

    @Test fun eachComesOutOfItsOwnPlaceAndGoesBackThere() {
        assertNull(find("second apparatus")); val one = key("apparatus").height
        turnOn(Trial.TWO); assertEquals("there is room for both as large as one", one, key("second apparatus").height); assertEquals(one, key("apparatus").height)
        val homes = engine.pivot.value to other.pivot.value; assertTrue(homes.second.y > homes.first.y + 60f)
        assertEquals(Shape.A, other.mode); picture("two-stored")
        drag(other.pivot.value, Vec2(520f, 500f)); assertEquals(Shape.B, other.mode); assertEquals("the first is still in its place", Shape.A, engine.mode)
        drag(engine.pivot.value, Vec2(300f, 900f)); near(Vec2(520f, 500f), other.pivot.value, 1f); near(Vec2(300f, 900f), engine.pivot.value, 1f)
        pull(other, 70f); picture("two-out")
        drag(engine.pivot.value, mid("apparatus")); assertEquals(Shape.A, engine.mode); near(homes.first, engine.pivot.value, 1f); assertEquals(Shape.B, other.mode)
        touch(other.pivot.value); idle(800); drag(other.pivot.value, mid("second apparatus")); assertEquals(Shape.A, other.mode); near(homes.second, other.pivot.value, 1f)
    }

    @Test fun anArrowFarOutDoesNotKeepItFromItsPlace() {
        turnOn(Trial.TWO, Trial.PIN); val homes = engine.pivot.value to other.pivot.value
        for ((e, name, home) in listOf(Triple(engine, "apparatus", homes.first), Triple(other, "second apparatus", homes.second))) {
            drag(e.pivot.value, Vec2(500f, 700f)); pull(e, 250f); assertTrue(tipOf(e).distanceTo(e.pivot.value) > 250f)
            drag(e.pivot.value, mid(name)); assertEquals(name, Shape.A, e.mode); near(home, e.pivot.value, 1f)
        }
    }

    @Test fun aFlickSendsEachToItsOwn() {
        turnOn(Trial.TWO); val homes = engine.pivot.value to other.pivot.value
        drag(engine.pivot.value, Vec2(450f, 900f)); drag(other.pivot.value, Vec2(600f, 500f))
        for ((e, home) in listOf(other to homes.second, engine to homes.first)) {
            val a = e.pivot.value; val u = (home - a).normalized(); val f = finger().down(px(a)); for (i in 1..5) f.move(0 to px(a + u * (30f * i))); f.up(); idle(1500)
            assertEquals(Shape.A, e.mode); near(home, e.pivot.value, 1f)
        }
    }

    @Test fun eachMeasuresAndDrawsAlone() {
        turnOn(Trial.TWO); drag(engine.pivot.value, Vec2(330f, 950f)); drag(other.pivot.value, Vec2(480f, 450f))
        // the width is that of the one last touched
        assertSame(page.second, page.active); assertTrue(page.setCaliperWidth("4 cm")); idle(900); val w = page.caliperWidth(); val one = leg(engine, 0).distanceTo(leg(engine, 1))
        assertTrue(w, w.startsWith("4")); assertTrue(leg(other, 0).distanceTo(leg(other, 1)) > 100f)
        drag(engine.pivot.value, Vec2(330f, 900f)); assertSame(page.apparatus, page.active); assertTrue(page.caliperWidth() != w); assertTrue(page.setCaliperWidth("3 cm")); idle(900)
        assertTrue(leg(engine, 0).distanceTo(leg(engine, 1)) != one); page.foldAway(); idle(1200); assertEquals(Shape.A, engine.mode); assertEquals(Shape.B1, other.mode)
        // its own circle, by the pen, with the other out as well
        drag(engine.pivot.value, Vec2(330f, 950f)); touch(other.pivot.value); idle(800); pull(other, 60f); val c = other.pivot.value; val t = tipOf(other); val stood = engine.currentPose()
        val r = t.distanceTo(c); val a = (t - c).angle(); val p = pen().down(px(t)); for (i in 1..40) p.move(0 to px(c + Vec2.fromAngle(a + i * 0.05f) * r)); p.up(); penAway()
        wait("the ink") { figures.size == 1 }; assertEquals(stood, engine.currentPose()); picture("two-drawn")
    }

    @Test fun oneInEachHand() {
        turnOn(Trial.TWO); drag(engine.pivot.value, Vec2(300f, 900f)); drag(other.pivot.value, Vec2(560f, 500f))
        for ((first, then) in listOf(engine to other, other to engine)) {
            val a = first.pivot.value; val b = then.pivot.value; val by = Vec2(40f, 60f); val bx = Vec2(-30f, 50f)
            val f = Touch(FINGER, FINGER).down(px(a), 0).down(px(b), 1)
            for (i in 1..20) f.move(0 to px(a + by * (i / 20f)), 1 to px(b + bx * (i / 20f)))
            // the first hand lets go; the other goes on
            idle(100); f.up(0); for (i in 1..10) f.move(1 to px(b + bx + Vec2(0f, 4f * i))); idle(100); f.up(1); idle(800)
            near(a + by, first.pivot.value, 1f); near(b + bx + Vec2(0f, 40f), then.pivot.value, 1f); assertFalse(first.isHeld || then.isHeld || page.apparatus.inHand || page.second.inHand)
        }
    }

    @Test fun pivotsJoinTheOneInUse() {
        turnOn(Trial.TWO); drag(engine.pivot.value, Vec2(300f, 1000f)); pull(engine, 40f); drag(other.pivot.value, Vec2(520f, 480f)); pull(other, 40f)
        val p = pivot(Vec2(350f, 700f)); val to = tipOf(other); drag(chain.tip(p), to); assertEquals(dev.voidfemme.hone.core.apparatus.PivotChain.HOST, p.parent); val gap = chain.tip(p)
        assertEquals("its circle touches that one's", p.centre.value.distanceTo(other.pivot.value), chain.radius(p) + to.distanceTo(other.pivot.value), 1f); val stood = p.centre.value
        // it stays with that one: moving the first moves nothing of it
        drag(engine.pivot.value, Vec2(260f, 1050f)); near(stood, p.centre.value); near(gap, chain.tip(p)); picture("two-joined")
    }

    @Test fun undoPutsEachBack() {
        turnOn(Trial.TWO, Trial.UNDO); val homes = engine.pivot.value to other.pivot.value
        drag(other.pivot.value, Vec2(520f, 500f)); drag(engine.pivot.value, Vec2(300f, 900f)); drag(other.pivot.value, Vec2(480f, 620f))
        press("undo"); idle(900); near(Vec2(520f, 500f), other.pivot.value, 1f); near(Vec2(300f, 900f), engine.pivot.value, 1f)
        press("undo"); idle(900); near(homes.first, engine.pivot.value, 1f); near(Vec2(520f, 500f), other.pivot.value, 1f)
        press("undo"); idle(900); near(homes.second, other.pivot.value, 1f); assertFalse(page.canUndo)
        repeat(3) { press("redo"); idle(900) }; near(Vec2(480f, 620f), other.pivot.value, 1f); near(Vec2(300f, 900f), engine.pivot.value, 1f)
    }

    @Test fun switchedOffItIsPutAwayAndTheRailIsAsBefore() {
        val was = listOf("apparatus", "pivot supply", "write", "redo", "settings").associateWith { at(key(it), 0f, 0f) }
        turnOn(Trial.TWO); drag(other.pivot.value, Vec2(520f, 500f)); assertNull(page.set(Trial.TWO.key, "off")); page.host.changed(); idle(1500)
        assertNull(find("second apparatus")); assertEquals(1, page.tools.size); assertEquals(was, was.mapValues { at(key(it.key), 0f, 0f) })
        turnOn(Trial.TWO); assertEquals(Shape.A, other.mode)
    }

    private fun bothFit(name: String) {
        turnOn(Trial.TWO); val a = key("apparatus"); val b = key("second apparatus"); assertEquals(a.width, b.width); assertTrue("${a.height / d}", a.height >= 64 * d)
        assertTrue(at(b, 0f, 0f).second >= at(a, 0f, 1f).second); assertTrue(at(key("pivot supply"), 0f, 0f).second >= at(b, 0f, 1f).second)
        val strip = views().filterIsInstance<Shell.Strip>().single()
        assertTrue("the last name is on screen", at(key("settings"), 0f, 1f).second <= at(strip, 0f, 0f).second + 1f); assertTrue(key("settings").height >= 48 * d)
        val s = page.surface; val mid = at(s).let { Vec2(it.first / d, it.second / d) }
        drag(engine.pivot.value, mid + Vec2(-120f, 0f)); drag(other.pivot.value, mid + Vec2(120f, 0f)); assertEquals(Shape.B, engine.mode); assertEquals(Shape.B, other.mode); picture(name)
        drag(other.pivot.value, mid("second apparatus")); assertEquals(Shape.A, other.mode); assertEquals(Shape.B, engine.mode)
    }
    @Test fun upright() = bothFit("two-upright")
    @Config(qualifiers = SIDEWAYS) @Test fun sideways() = bothFit("two-sideways")
    @Test fun mirrored() { assertNull(page.set("left-handed", "on")); page.host.changed(); idle(300); bothFit("two-mirrored") }
}
