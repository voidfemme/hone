package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** The page made larger and smaller: what was drawn is the same figure at every size. */
class ZoomTest : Drawers() {
    /** Two fingers, their spread [by] times what it was. */
    private fun spread(by: Float) {
        val c = onPage(page.surface.width / 2f, page.surface.height * 0.4f); val from = if (by > 1) 60 * d else 60 * d / by
        val t = Touch(FINGER, FINGER).down(c.first - from to c.second, 0).down(c.first + from to c.second, 1)
        for (k in 1..12) { val r = from * (1 + (by - 1) * k / 12); t.move(0 to (c.first - r to c.second), 1 to (c.first + r to c.second)) }
        idle(48); t.up(1).up(0); idle(600)
    }
    private fun draw(vararg p: Pair<Float, Float>) { ink(*p.toList().zipWithNext().flatMap { (a, b) -> (0..8).map { i -> onPage(a.first + (b.first - a.first) * i / 8, a.second + (b.second - a.second) * i / 8) } }.toTypedArray()); penAway(); idle(1500) }
    private fun triangle() {
        press("draw"); idle(100)
        draw(150 * d to 260 * d, 330 * d to 260 * d); draw(330 * d to 260 * d, 240 * d to 120 * d); draw(240 * d to 120 * d, 150 * d to 260 * d)
        assertTrue("three drawings, or some joined: ${figures.size}", figures.isNotEmpty())
    }
    /** Every point drawn, line by line. */
    private fun points() = page.drawnStrokes().toSortedMap().values.flatMap { s -> s.points.map { Vec2(it.x, it.y) } }
    private fun same(was: List<Vec2>, now: List<Vec2>, k: Float, within: Float = 1.5f) {
        assertEquals(was.size, now.size)
        for (i in was.indices) assertEquals("point $i", 0f, (now[i] - now[0]).distanceTo((was[i] - was[0]) * k), within)
    }

    @Test fun aFigureStaysTheSameFigure() {
        triangle(); val was = points(); val x = page.letterPx; picture("zoom-before")
        spread(1.6f); val k = page.letterPx / x; assertTrue("$k", k > 1.3f); same(was, points(), k); picture("zoom-in")
        spread(0.4f); assertTrue(page.letterPx < x); same(was, points(), page.letterPx / x); picture("zoom-out")
        // set by number too, and back exactly
        page.letterSize(x / d); idle(600); same(was, points(), page.letterPx / x)
        // what is drawn now meets what was drawn before, and both go together
        draw(330 * d to 260 * d, 330 * d to 330 * d); val all = points(); val y = page.letterPx
        spread(1.5f); same(all, points(), page.letterPx / y)
        // undone and done again at this size
        val now = points(); press("undo"); idle(600); press("redo"); idle(600); same(now, points(), 1f)
    }

    @Test fun keptConstructionStaysUnderItsInk() {
        press("tools"); idle(200); press("width"); idle(200); pressIn("read construction"); press("tools"); idle(300)
        val a = at(key("pivot supply")); val to = Vec2(420f, 500f); val t = finger().down(a); for (i in 1..30) t.move(0 to (a.first + (to.x * d - a.first) * i / 30 to a.second + (to.y * d - a.second) * i / 30)); idle(96); t.up(); idle(800)
        val p = page.pivots.chain.pivots.last(); val c = p.centre.value; val on = c + Vec2.fromAngle(page.pivots.chain.angle(p) + 2.4f) * page.pivots.chain.radius(p)
        tap(on.x * d to on.y * d); idle(300); press("draw it in ink"); idle(1800); press("keep it as a construction line"); idle(300)
        fun off(): Float { val l = page.keptLines().values.single(); return page.drawnStrokes().values.flatMap { it.points }.maxOf { l.distance(Vec2(it.x, it.y) / d) } }
        assertTrue("${off()}", off() < 1f); spread(1.5f); picture("zoom-kept"); assertTrue("${off()}", off() < 1.5f); spread(0.5f); assertTrue("${off()}", off() < 1f)
    }

    @Test fun itIsTheSameAfterAnotherPageAndTheAppClosed() {
        triangle(); val was = points(); val x = page.letterPx; val id = page.document.id
        val other = page.makeDoc("other"); page.openAt(other); wait("the other") { page.document.id == other }; idle(300); spread(1.5f)
        page.openAt(id); wait("the first") { page.document.id == id && page.drawnStrokes().isNotEmpty() }; idle(300); same(was, points(), page.letterPx / x)
        screen.pause().stop().destroy(); open(); page.openAt(id); wait("the first") { page.document.id == id && page.drawnStrokes().isNotEmpty() }; idle(300)
        same(was, points(), page.letterPx / x); assertNotNull(page.document.meta.drawnAt)
    }

    @Config(qualifiers = SIDEWAYS) @Test fun sideways() { triangle(); val was = points(); val x = page.letterPx; spread(1.5f); same(was, points(), page.letterPx / x); picture("zoom-sideways") }
}
