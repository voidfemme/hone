package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.prickPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The calculator you draw yourself (voidfemme, 12/29), every step of it done by touch as its words say. */
class ReckoningTest : WithInstruments() {
    private val c get() = page.chapter!!
    private val places get() = page.marks.places()
    /** The red tip on the left (0) or the right (1). */
    private fun side(i: Int): Int = if ((engine.prickPoint(0).x < engine.prickPoint(1).x) == (i == 0)) 0 else 1
    private fun foot(i: Int) = engine.prickPoint(side(i))
    private fun wide(s: String) { assertTrue(page.setCaliperWidth(s)); idle(900); reads(s) }
    private fun reads(s: String) { val (a, b) = listOf(s, page.caliperWidth()).map { it.substringBefore(" ").toFloat() }; assertEquals(a, b, 0.06f) }
    private fun prick(i: Int) { val n = places.size; pen().down(px(foot(i) - Vec2(0f, 3f))).up(); idle(400); penAway(); assertEquals(n + 1, places.size) }
    /** By the dot, first across the legs and then along: it lands a little off, and settles. */
    private fun carry(i: Int, to: Vec2) { val o = engine.pivot.value; val off = foot(i) - o; drag(o, o + Vec2(0f, 70f), to - off + Vec2(3f, 4f)); near(to, foot(i), 0.3f) }
    private fun leg(i: Int) = engine.barPolygon(side(i)).reduce { a, b -> a + b } / 4f
    /** The dot off the middle, and the leg on the right alone out to [to]. */
    private fun open(to: Vec2) { val o = engine.pivot.value; val l = foot(0); drag(o, o - Vec2(25f, 0f)); near(l, foot(0), 0.3f); val g = leg(1); drag(g, g + Vec2(to.x - foot(1).x + 3f, 0f)); near(l, foot(0), 0.3f); near(to, foot(1), 0.3f) }
    private fun start(id: String) { press("tools"); idle(200); pressIn("lesson: " + Construction.reckoning.first { it.id == id }.title); idle(300); assertNull(drawer); assertEquals(id, c.lesson.id) }
    private fun step(id: String, does: () -> Unit) { assertEquals(id, c.step?.id); val n = c.at; does(); idle(200); assertEquals("$id: ${c.said} $places", n + 1, c.at) }
    private fun on() = turnOn(Trial.MARKS, Trial.RULER, Trial.LEVEL, Trial.PIN, Trial.ONE, Trial.TOGETHER)

    @Test fun widthsAdd() {
        on(); start("add"); press("show less of the step"); drag(engine.pivot.value, Vec2(330f, 460f))
        step("add.first") { wide("3 cm"); prick(0); prick(1) }
        val (a, b) = places
        step("add.second") { wide("4 cm"); carry(0, b); prick(1) }
        step("add.read") { carry(0, a); open(places[2]); reads("7 cm"); picture("reckon-add") }
        step("add.less") { wide("2 cm"); carry(1, places[2]); prick(0) }
        assertTrue(c.finished); press("show the whole step"); picture("reckon-add-done")
    }

    /** On its side, where 10 cm of paper are to be had. */
    @org.robolectric.annotation.Config(qualifiers = "w1100dp-h800dp-land-xhdpi") @Test fun aLineThatMultiplies() {
        on(); start("times"); picture("reckon-times-start"); press("show less of the step"); drag(engine.pivot.value, Vec2(520f, 380f))
        step("times.ends") { wide("10 cm"); prick(0); prick(1) }
        val (one, ten) = places
        step("times.line") { val t = tip - Vec2(0f, 8f); val p = pen().down(px(t)); var at = t; for (x in listOf(one, ten)) { for (i in 1..40) p.move(0 to px(at.lerp(Vec2(x.x, t.y), i / 40f))); idle(100); at = Vec2(x.x, t.y) }; p.up(); idle(1200); penAway(); wait("the line") { !page.waiting } }
        step("times.two") { wide("3.01 cm"); carry(0, one); prick(1); carry(0, places[2]); prick(1); carry(0, places[3]); prick(1) }
        val two = places[2]
        step("times.three") { wide("4.77 cm"); carry(0, one); prick(1); carry(0, two); prick(1); carry(0, places[5]); prick(1) }
        step("times.rest") { wide("3.01 cm"); carry(1, ten); prick(0); wide("8.45 cm"); carry(0, one); prick(1) }
        val five = places[8]
        step("times.take") { wide("3.01 cm"); carry(0, one); open(five) }
        step("times.carry") { carry(0, two); near(ten, foot(1), 1.5f) }
        assertTrue(c.finished); picture("reckon-times"); press("show the whole step"); picture("reckon-times-done")
    }

    @Test fun arrowsAdd() {
        on(); start("arrows"); press("show less of the step")
        var a: dev.voidfemme.hone.core.apparatus.ChainPivot? = null; var b = a
        step("arrows.place") { a = pivot(Vec2(250f, 420f)); drag(chain.tip(a!!), Vec2(380f, 400f)); b = pivot(Vec2(440f, 560f)); drag(chain.tip(b!!), Vec2(560f, 500f)) }
        step("arrows.link") { drag(chain.tip(a!!), b!!.centre.value + Vec2(4f, 3f)); assertEquals(b!!.id, chain.byId(a!!.id)!!.next) }
        val from = a!!.centre.value; val to = chain.tip(b!!)
        step("arrows.marks") { drag(engine.pivot.value, Vec2(400f, 700f)); wide("3 cm"); carry(0, from); prick(0); carry(0, to); prick(0); picture("reckon-arrows-marks") }
        step("arrows.sum") {
            page.foldAway(); idle(900); val m = a!!.centre.value.lerp(b!!.centre.value, 0.35f); drag(m, m + Vec2(0f, 220f)); near(from + Vec2(0f, 220f), a!!.centre.value, 1.5f)
            val p = pivot(Vec2(600f, 760f)); drag(p.centre.value, from + Vec2(4f, 3f)); drag(chain.tip(p), to + Vec2(3f, 4f))
        }
        assertTrue(c.finished); press("show the whole step"); picture("reckon-arrows-done")
    }

    @Test fun whatIsOffIsSaidAndTurnedOn() {
        start("times"); assertTrue(c.missing.contains(Trial.MARKS)); press("turn it on"); idle(300); assertTrue(c.missing.isEmpty()); assertTrue(page.settings.tries(Trial.MARKS))
        // marks from before the lesson don't count, and neither do those from before it is started over
        drag(engine.pivot.value, Vec2(330f, 460f)); wide("3 cm"); prick(0); prick(1); idle(200); assertEquals(0, c.at); assertNotNull(c.said); page.endChapter(); start("add"); idle(200); assertEquals(0, c.at); press("start over"); idle(200); assertEquals(0, c.at)
    }
}
