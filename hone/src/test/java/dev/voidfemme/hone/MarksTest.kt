package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.prickPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A pen on a red tip of the calipers marks the page, and the instruments settle there (voidfemme, 12/29). By touch. */
class MarksTest : WithInstruments() {
    private val places get() = page.marks.places()
    private fun calipers(at: Vec2 = Vec2(420f, 560f), wide: String = "4 cm") { drag(engine.pivot.value, at); page.setCaliperWidth(wide); idle(900) }
    private fun foot(i: Int) = engine.prickPoint(i)
    private fun prick(i: Int) { val p = foot(i) - Vec2(0f, 3f); pen().down(px(p)).up(); idle(400); penAway() }

    @Test fun aTapLeavesACrossAndAnotherTakesItAway() {
        turnOn(Trial.MARKS); calipers(); val n = page.document.items.size; val a = foot(0); prick(0); assertEquals(1, places.size); near(a, places[0], 0.3f); prick(1); assertEquals(2, places.size); assertEquals("no ink", n, page.document.items.size); picture("marks")
        prick(1); assertEquals(1, places.size); press("undo"); idle(400); assertEquals(2, places.size); press("undo"); idle(400); assertEquals(1, places.size); near(a, places[0], 0.3f)
    }

    @Test fun everythingSettlesOnThem() {
        turnOn(Trial.MARKS, Trial.PIN); calipers(); prick(0); prick(1); val (a, b) = places
        // the legs, carried off and back
        drag(engine.pivot.value, engine.pivot.value + Vec2(70f, 60f)); val off = foot(0) - engine.pivot.value; drag(engine.pivot.value, a - off + Vec2(4f, 3f)); near(a, foot(0), 0.3f)
        // the red dot
        touch(engine.pivot.value); idle(600); drag(engine.pivot.value, a + Vec2(5f, -4f)); near(a, engine.pivot.value, 0.3f)
        // its arrow
        val t = tip; drag(t, b + Vec2(4f, 5f)); near(b, tip, 0.5f); picture("marks-compass")
        // a pivot's dot and its arrow
        drag(engine.pivot.value, Vec2(300f, 900f)); val p = pivot(Vec2(500f, 420f)); drag(p.centre.value, b + Vec2(-5f, 4f)); near(b, p.centre.value, 0.3f); drag(chain.tip(p), a + Vec2(3f, 6f)); near(a, chain.tip(p), 0.3f)
        // and not with settling off
        page.snapping = false; drag(p.centre.value, b + Vec2(6f, 0f)); near(b + Vec2(6f, 0f), p.centre.value, 0.5f)
    }

    @Test fun theyStayOnThePageAndOnTop() {
        turnOn(Trial.MARKS, Trial.PIN); press("draw"); ink(*(0..40).map { onPage(200f + it * 10f, 620f) }.toTypedArray()); page.putInWriting(); idle(500); penAway(); val before = figures.size; val drawn = figures.single().strokes.size
        calipers(); prick(0); val a = places[0]; assertEquals(before, figures.size); assertEquals(drawn, figures.single().strokes.size); picture("marks-on-ink")
        page.zoomTo(1.5f); idle(600); assertTrue(places[0].distanceTo(a) > 5f); val now = places[0]; val p = pivot(Vec2(500f, 420f)); drag(p.centre.value, now + Vec2(4f, 4f)); near(now, p.centre.value, 0.3f); picture("marks-near"); page.zoomTo(1f); idle(600); near(a, places[0], 0.5f)
        // kept with the page
        fun kept(): dev.voidfemme.hone.core.Doc { var x: dev.voidfemme.hone.core.Doc? = null; DocIo.run({ DocIo.load(Engine.get(page.activity).store, page.document.id) }) { x = it.getOrThrow() }; wait("the page") { x != null }; return x!! }
        idle(3000); assertEquals(page.document.marks, kept().marks); assertEquals(1, page.document.marks.size)
    }

    @Test fun theEraserTakesThem() {
        turnOn(Trial.MARKS); calipers(); prick(0); prick(1); val a = places[0]; drag(engine.pivot.value, Vec2(300f, 1000f)); press("erase"); val e = pen().down(px(a - Vec2(0f, 40f))); for (i in 1..16) e.move(0 to px(a + Vec2(0f, i * 5f - 40f))); e.up(); idle(500); penAway(); assertEquals(1, places.size)
        press("undo"); idle(400); assertEquals(2, places.size)
        press("tools"); idle(200); press("width"); idle(200); pressIn("take all marks away"); assertEquals(0, places.size)
    }
}
