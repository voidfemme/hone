package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.EdgeMark
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import dev.voidfemme.hone.core.apparatus.Mode as Shape

/** voidfemme, 12/29: the pivots are pins in the page, and the apparatus lies on it, unless a foot is on a wall. */
class PinsTest : WithInstruments() {
    /** Enough on the page for it to go a long way down. */
    private fun long() { given("one"); repeat(45) { page.caretAtEnd(); page.paragraphBreak(); given("line$it") }; page.scrollTo(0f); idle(500); assertEquals(0f, page.scrolled); assertTrue("${page.height}", page.height > page.viewHeight * 1.5f) }
    /** The page pushed up by [dy] dp with a finger, on an empty part of it, and held till it stands. */
    private fun push(dy: Float, dx: Float = 0f, x: Float = 640f) {
        val v = page.surface.let { Vec2(it.left / d, it.top / d) }; val h = page.surface.height / d
        val a = Vec2(x, v.y + if (dy > 0) h - 60f else 60f); val f = finger().down(px(a)); val n = 24
        for (i in 1..n) f.move(0 to px(a - Vec2(dx, dy) * (i / n.toFloat()))); idle(200); f.up(); idle(200)
        do { val was = page.scrolled; idle(80) } while (page.scrolled != was)   // it coasts
    }
    private fun pushed(dy: Float): Float { val was = page.scrolled; push(dy); return (page.scrolled - was) / d }
    private val frame get() = page.surface.let { android.graphics.RectF(it.left / d, it.top / d, it.right / d, it.bottom / d) }
    private fun sign(p: Vec2) = frame.let { EdgeMark.of(p, it.left, it.top, it.right, it.bottom) }

    @Test fun offTheyStayOnTheGlass() {
        long(); val a = pivot(Vec2(400f, 700f)); val at = a.centre.value; assertTrue(pushed(300f) > 200f); near(at, a.centre.value)
    }

    @Test fun pivotsGoWithThePageOutOfSightAndBack() {
        long(); turnOn(Trial.PIN); val a = pivot(Vec2(300f, 500f)); val b = pivot(Vec2(500f, 560f)); drag(chain.tip(a), b.centre.value); assertEquals(b.id, a.next)
        val at = a.centre.value; val bt = b.centre.value; val tip = chain.tip(b)
        val by = pushed(300f); assertTrue("$by", by > 200f); near(at - Vec2(0f, by), a.centre.value); near(tip - Vec2(0f, by), chain.tip(b)); picture("pins-moved")
        val more = by + pushed(500f); near(at - Vec2(0f, more), a.centre.value); assertTrue(a.centre.value.y < frame.top); assertEquals(b.id, a.next); assertEquals(2, chain.pivots.size)
        picture("pins-signs")
        // what is out of sight isn't touched: a finger at its place, over the strip, or a pen there, does nothing to it
        while (page.scrolled > 0f) push(-600f); near(at, a.centre.value); near(bt, b.centre.value)
    }

    @Test fun aSignBringsItBack() {
        long(); turnOn(Trial.PIN); val a = pivot(Vec2(300f, 500f)); val at = a.centre.value; assertNull(sign(at))
        val by = pushed(700f) + pushed(700f); near(at - Vec2(0f, by), a.centre.value); val s = sign(a.centre.value)!!
        assertEquals(frame.top + EdgeMark.INSET, s.at.y, 0.1f); assertTrue(s.at.x < frame.centerX())
        // the pen writes there, as anywhere
        val n = chain.pivots.size; ink(px(s.at + Vec2(-20f, 14f)), px(s.at + Vec2(0f, 22f)), px(s.at + Vec2(20f, 14f))); penAway(); assertNotNull(sign(a.centre.value)); assertEquals(n, chain.pivots.size)
        touch(s.at + Vec2(0f, 10f)); idle(600); assertNull(sign(a.centre.value)); assertTrue(a.centre.value.y in frame.top + 100f..frame.bottom); assertEquals(1, chain.pivots.size); picture("pins-back")
        assertEquals("still in the same place on the page", at.y, a.centre.value.y + page.scrolled / d, 1f)
    }

    @Test fun magnifiedPastWhereThePageCanGoItIsShownWhole() {
        turnOn(Trial.PIN); val a = pivot(Vec2(300f, 1100f)); page.zoomBy(1.5f, 300 * d, 40 * d); page.zoomDone(); idle(500); assertNotNull(sign(a.centre.value))
        touch(sign(a.centre.value)!!.at - Vec2(0f, 10f)); idle(900); assertNull("${a.centre.value}", sign(a.centre.value))
    }

    @Test fun nearerIsLarger() {
        long(); turnOn(Trial.PIN); pivot(Vec2(300f, 300f)); pivot(Vec2(560f, 900f)); compass(Vec2(450f, 700f))
        pushed(700f)
        val s = chain.pivots.map { sign(it.centre.value)!! }; assertTrue(s[1].size > s[0].size + 1f); assertNotNull(sign(engine.pivot.value)); picture("pins-three")
    }

    @Test fun theApparatusLiesOnThePageToo() {
        long(); turnOn(Trial.PIN); compass(Vec2(420f, 500f)); val at = engine.pivot.value; val t = tip
        val by = pushed(300f); near(at - Vec2(0f, by), engine.pivot.value); near(t - Vec2(0f, by), tip); assertTrue(engine.compass)
        val more = by + pushed(700f); near(at - Vec2(0f, more), engine.pivot.value); assertEquals(Shape.B, engine.mode); picture("pins-apparatus-away")
        touch(sign(engine.pivot.value)!!.at + Vec2(0f, 10f)); idle(600); assertNull(sign(engine.pivot.value)); assertEquals(at.y, engine.pivot.value.y + page.scrolled / d, 1f)
        // it works there as before: carried, and flicked or carried home
        drag(engine.pivot.value, Vec2(500f, 600f)); near(Vec2(500f, 600f), engine.pivot.value, 1f)
        page.foldAway(); idle(900); assertEquals(Shape.A, engine.mode); push(-300f); assertEquals(Shape.A, engine.mode); near(engine.home!!, engine.pivot.value, 1f)
    }

    private fun wall() {
        val i = if (engine.barPolygon(0).sumOf { it.x.toDouble() } > engine.barPolygon(1).sumOf { it.x.toDouble() }) 0 else 1
        val g = engine.barPolygon(i).reduce { x, y -> x + y } / 4f; drag(g, g + Vec2(900f, 0f)); assertEquals(Shape.C, engine.mode)
    }

    @Test fun onAWallItStaysOnTheGlass() {
        long(); turnOn(Trial.PIN); drag(engine.pivot.value, Vec2(520f, 500f)); wall(); val at = engine.pivot.value; val a = pivot(Vec2(300f, 800f)); val p = a.centre.value
        push(300f, x = 330f); assertTrue(page.scrolled > 200f); near(at, engine.pivot.value); near(p - Vec2(0f, page.scrolled / d), a.centre.value)
        // let go of the wall it is on the page again, from where it is
        touch(at); idle(900); assertEquals(Shape.B, engine.mode); val now = engine.pivot.value; val by = pushed(200f); assertTrue(by > 100f); near(now - Vec2(0f, by), engine.pivot.value)
    }

    @Test fun joinedToItsTipAPivotGoesAlongButNotFromAWall() {
        long(); turnOn(Trial.PIN); compass(Vec2(420f, 500f)); val a = pivot(tip + (tip - engine.pivot.value).normalized() * 50f); drag(tip, a.centre.value); assertEquals(a.id, chain.hostNext)
        val at = a.centre.value; val by = pushed(250f); near(at - Vec2(0f, by), a.centre.value, 1f); assertEquals(a.id, chain.hostNext); near(tip, a.centre.value, 1f)
        val back = a.centre.value; wall(); idle(300)
        if (chain.hostNext != null) { val p = a.centre.value; val more = pushed(200f); assertNull(chain.hostNext); near(p - Vec2(0f, more), a.centre.value, 1f) } else near(back, a.centre.value, 1f)
    }

    @Test fun magnifiedTheyStayOnTheSamePlaces() {
        turnOn(Trial.PIN); ink(300 * d to 500 * d, 301 * d to 500 * d); val a = pivot(Vec2(300f, 500f)); val b = pivot(Vec2(560f, 640f)); drag(chain.tip(a), Vec2(300f, 380f)); val r = chain.radius(a); compass(Vec2(450f, 900f)); val reach = engine.kin.tipDistance(engine.currentPose())
        val o = frame; fun fix(p: Vec2, k: Float) = Vec2(400f + (p.x - 400f) * k, 700f + (p.y - 700f) * k)
        val was = listOf(a.centre.value, b.centre.value, engine.pivot.value)
        fun stands(k: Float, by: Float = 1f) { was.zip(listOf(a.centre.value, b.centre.value, engine.pivot.value)).forEach { (x, y) -> near(fix(x, k), y, by) }; assertEquals(r * k, chain.radius(a), 1f); assertEquals(reach * k, engine.kin.tipDistance(engine.currentPose()), 1f) }
        page.zoomBy(1.4f, (400f - o.left) * d, (700f - o.top) * d); stands(1.4f); picture("pins-magnifying")
        page.zoomDone(); idle(500); stands(1.4f); picture("pins-magnified")
        page.zoomTo(1f); idle(500); assertEquals(r, chain.radius(a), 0.5f); assertEquals(reach, engine.kin.tipDistance(engine.currentPose()), 0.5f)
        assertEquals(was[1].distanceTo(was[0]), b.centre.value.distanceTo(a.centre.value), 0.5f)
    }

    @Test fun everyPageHasItsOwnPins() {
        long(); turnOn(Trial.PIN, Trial.UNDO); val first = page.document.id; val a = pivot(Vec2(300f, 500f)); val b = pivot(Vec2(500f, 560f)); drag(chain.tip(a), b.centre.value); val at = a.centre.value; val by = pushed(200f)
        drag(engine.pivot.value, Vec2(420f, 700f)); val e = engine.pivot.value
        page.newDoc(); wait("the new page") { page.opened && page.document.id != first }; idle(500); assertTrue(chain.pivots.isEmpty()); near(e, engine.pivot.value, 1f); assertFalse(page.canUndo)
        val c = pivot(Vec2(600f, 700f)); val second = page.document.id
        page.openDoc(first); wait("the first page") { page.opened }; idle(500); assertEquals(2, chain.pivots.size); near(at - Vec2(0f, page.scrolled / d), chain.byId(a.id)!!.centre.value, 1f); assertEquals(b.id, chain.byId(a.id)!!.next)
        page.openDoc(second); wait("the second page") { page.opened }; idle(500); near(Vec2(600f, 700f), chain.pivots.single().centre.value, 1f); assertTrue(by > 0f)
    }

    @Test fun movingThePageIsNothingToUndo() {
        long(); turnOn(Trial.PIN, Trial.UNDO); val a = pivot(Vec2(300f, 500f)); drag(engine.pivot.value, Vec2(420f, 700f)); val e = engine.pivot.value; drag(a.centre.value, Vec2(360f, 560f))
        val by = pushed(250f); fun undo() { press("undo"); idle(900) }
        undo(); near(Vec2(300f, 500f - by), a.centre.value, 1f); near(e - Vec2(0f, by), engine.pivot.value, 1f)
        undo(); assertEquals(Shape.A, engine.mode); undo(); assertTrue(chain.pivots.isEmpty())
        press("redo"); idle(900); press("redo"); idle(900); near(Vec2(300f, 500f - by), chain.pivots.single().centre.value, 1f); near(e - Vec2(0f, by), engine.pivot.value, 1f)
    }

    @Test fun anArrowOfAPinOutOfSightTurnsItAndNoMore() {
        long(); turnOn(Trial.PIN); val a = pivot(Vec2(300f, 420f)); drag(chain.tip(a), Vec2(300f, 700f)); val by = pushed(360f); val at = a.centre.value
        assertTrue("$at", at.y < frame.top && chain.tip(a).y > frame.top + 40f); drag(chain.tip(a), Vec2(360f, 330f)); near(at, a.centre.value); near(Vec2(360f, 330f), chain.tip(a), 3f); assertEquals(1, chain.pivots.size); assertTrue(by > 0f)
    }

    @Test fun aLineGoesOnWhereThePageIsOutOfSight() {
        long(); turnOn(Trial.PIN); val a = pivot(Vec2(420f, 500f)); val b = pivot(Vec2(420f, 330f)); drag(chain.tip(a), b.centre.value); val by = pushed(300f); assertTrue(b.centre.value.y < frame.top)
        val o = a.centre.value; val r = chain.radius(a); val g = 0.2f; val n = figures.size
        val p = pen().down(px(o + Vec2.fromAngle(g) * r)); for (i in 1..40) p.move(0 to px(o + Vec2.fromAngle(g + i * 0.06f) * r)); p.up(); penAway(); wait("the ink") { figures.size == n + 1 }; assertTrue(by > 0f); idle(500); picture("pins-line")
    }

    @Test fun turnedOffNothingIsLostOutOfSight() {
        long(); turnOn(Trial.PIN); val a = pivot(Vec2(300f, 300f)); compass(Vec2(420f, 420f)); pushed(700f); assertNull(page.set(Trial.PIN.key, "off")); idle(900)
        assertTrue(frame.contains(a.centre.value.x, a.centre.value.y + 0.5f)); assertEquals(Shape.A, engine.mode)
    }

    @Test @Config(qualifiers = SIDEWAYS) fun sidewaysToo() {
        long(); turnOn(Trial.PIN); val a = pivot(Vec2(500f, 400f)); val at = a.centre.value; val by = pushed(250f); near(at - Vec2(0f, by), a.centre.value); picture("pins-sideways")
    }
}
