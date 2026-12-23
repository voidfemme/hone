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

    /** Where every word and drawing is on the sheet, at no zoom. */
    private fun sheet() = page.shownWords.associate { w -> w.key to listOf((w.box.left + page.scrolledAcross) / page.zoom, (w.box.top + page.scrolled) / page.zoom, w.box.width() / page.zoom, w.line.toFloat()) }
    private fun sameSheet(was: Map<String, List<Float>>, within: Float = 1.5f) { val now = sheet(); assertEquals(was.keys, now.keys); for ((k, v) in was) for (i in v.indices) assertEquals("$k $i", v[i], now[k]!![i], within) }
    private fun pull(dx: Float, dy: Float) { val a = onPage(page.surface.width / 2f, page.surface.height * 0.6f); val t = finger().down(a); for (i in 1..12) t.move(0 to (a.first + dx * i / 12 to a.second + dy * i / 12)); idle(200); t.up(); idle(1200) }

    @Test fun nothingOnThePageChanges() {
        given((1..70).joinToString(" ") { "word$it" }); triangle(); idle(300)
        val was = sheet(); val ink = points(); val doc = page.settings.docXhDp; picture("zoom-before")
        val mm = page.mmPerPx()
        spread(2.2f); assertTrue("${page.zoom}", page.zoom > 1.6f); sameSheet(was); same(ink, points(), page.zoom); picture("zoom-in")
        assertEquals("a length still measures the same", mm, page.mmPerPx() * page.zoom, 1e-6); assertEquals(doc, page.settings.docXhDp, 0f)
        spread(0.3f); assertTrue("${page.zoom}", page.zoom < 0.8f); sameSheet(was); same(ink, points(), page.zoom); picture("zoom-out")
        assertTrue("in the middle", page.scrolledAcross < 0f)
        for (i in 1..20) if (page.zoom < 0.93f) spread(1.25f); assertEquals("near the width, it fits it", 1f, page.zoom, 0f); assertEquals(0f, page.scrolledAcross, 0f); sameSheet(was, 0.1f); same(ink, points(), 1f, 0.1f)
        assertTrue("nothing to undo", page.canUndo); val n = page.shownWords.size; press("undo"); idle(600); assertTrue(page.shownWords.size < n)
    }

    @Test fun whatIsUnderTheFingersStaysThere() {
        given((1..200).joinToString(" ") { "word" }); page.scrollBy(300f); idle(300)
        val c = page.surface.width / 2f; val y = page.surface.height * 0.4f
        val sx = (c + page.scrolledAcross) / page.zoom; val sy = (y + page.scrolled) / page.zoom
        spread(1.8f); assertEquals(sx, (c + page.scrolledAcross) / page.zoom, 1.5f); assertEquals(sy, (y + page.scrolled) / page.zoom, 1.5f)
    }

    @Test fun itMovesSidewaysAndStraight() {
        given((1..200).joinToString(" ") { "word" }); assertEquals(0f to 0f, page.sidewaysReach)
        pull(-200f, 20f); assertEquals("it fits: nowhere to go", 0f, page.scrolledAcross, 0f)
        spread(2f); val x = page.scrolledAcross; val y = page.scrolled; val was = sheet()
        pull(-30f, -200f); assertEquals("up and down doesn't drift", x, page.scrolledAcross, 0f); assertTrue(page.scrolled > y + 150)
        pull(-200f, -120f); assertTrue("freely", page.scrolledAcross > x + 150); sameSheet(was); picture("zoom-across")
        repeat(8) { pull(-400f, 0f) }; val (_, most) = page.sidewaysReach; assertEquals(most, page.scrolledAcross, 0.5f); assertEquals(page.surface.width * (page.zoom - 1), most, 2f)
        repeat(8) { pull(400f, 0f) }; assertEquals(0f, page.scrolledAcross, 0.5f)
    }

    @Test fun thePenWritesWhereItIsWhenZoomedAndMoved() {
        triangle(); spread(2f); pull(-150f, -40f)
        val n = page.drawnStrokes().keys; val a = 200f * d; val b = 300f * d
        press("draw"); draw(a to 400 * d, b to 480 * d)
        val s = page.drawnStrokes().filterKeys { it !in n }.values.single().points
        assertEquals(a + page.scrolledAcross, s.first().x, 2f); assertEquals(400 * d + page.scrolled, s.first().y, 2f); assertEquals(b + page.scrolledAcross, s.last().x, 2f)
        val all = points(); val z = page.zoom; page.zoomTo(1f); idle(500); same(all, points(), 1 / z); assertTrue(s.isNotEmpty())
        // selected and dragged where the finger is
        page.zoomTo(1.7f); idle(500); pull(-120f, 0f); page.scrollTo(0f); idle(300); assertTrue(page.scrolledAcross > 50f)
        val w = page.shownWords.first(); val hold = finger().down(onPage(w.box.centerX(), w.box.centerY())); idle(700); hold.up(); idle(200); assertTrue(w.key in page.selection)
        val r = page.shownWords.first { it.key == w.key }.box; val t = finger().down(onPage(r.centerX(), r.centerY())); for (i in 1..10) t.move(0 to onPage(r.centerX() + 6 * i, r.centerY() + 9 * i)); t.up(); idle(600)
        val m = page.shownWords.first { it.key == w.key }.box; assertEquals(r.left + 60, m.left, 2f); assertEquals(r.top + 90, m.top, 2f)
    }

    @Test fun textSizeIsItsOwn() {
        given((1..40).joinToString(" ") { "word" }); triangle(); val ink = points(); val x = ink[0]; val w = page.shownWords.first { page.document.wordByKey(it.key) != null }.box.height(); val size = page.settings.docXhDp
        press("text"); idle(300); reach("text size"); picture("zoom-text-size"); press("text"); idle(300)
        page.letterSize(size * 1.5f); idle(700)
        same(ink, points(), 1f); assertEquals("where it was", 0f, points()[0].distanceTo(x), 1.5f); assertEquals(1f, page.zoom, 0f)
        assertEquals(w * 1.5f, page.shownWords.first { page.document.wordByKey(it.key) != null }.box.height(), 3f); picture("zoom-larger-text")
        spread(1.6f); same(ink, points(), page.zoom); page.letterSize(size); idle(600); same(ink, points(), page.zoom); page.zoomTo(1f); idle(500); same(ink, points(), 1f); assertEquals(0f, points()[0].distanceTo(x), 1.5f)
    }

    @Test fun onPaperAndByKeys() {
        given("some words on paper"); triangle(); val ink = points()
        press("page"); idle(300); press("paper"); idle(300); reach("paper: A4"); press("paper: A4"); idle(600); reach("closer"); picture("zoom-keys"); val p = points(); val was = sheet()
        press("closer"); idle(500); assertEquals(1.5f, page.zoom, 0.01f); sameSheet(was); same(p, points(), 1.5f); press("fit the width"); idle(500); same(p, points(), 1f); press("page"); idle(300)
        spread(1.7f); picture("zoom-paper"); same(p, points(), page.zoom); assertTrue(ink.isNotEmpty())
    }

    @Test fun keptConstructionStaysUnderItsInk() {
        press("tools"); idle(200); press("width"); idle(200); pressIn("read construction"); press("tools"); idle(300)
        val a = at(key("pivot supply")); val to = Vec2(420f, 500f); val t = finger().down(a); for (i in 1..30) t.move(0 to (a.first + (to.x * d - a.first) * i / 30 to a.second + (to.y * d - a.second) * i / 30)); idle(96); t.up(); idle(800)
        val p = page.pivots.chain.pivots.last(); val c = p.centre.value; val on = c + Vec2.fromAngle(page.pivots.chain.angle(p) + 2.4f) * page.pivots.chain.radius(p)
        tap(on.x * d to on.y * d); idle(300); press("draw it in ink"); idle(1800); press("keep it as a construction line"); idle(300)
        fun off(): Float { val l = page.keptLines().values.single(); return page.drawnStrokes().values.flatMap { it.points }.maxOf { l.distance(Vec2(it.x, it.y) / d) } }
        assertTrue("${off()}", off() < 1f); spread(1.5f); picture("zoom-kept"); assertTrue("${off()}", off() < 1.5f); page.letterSize(20f); idle(600); assertTrue("${off()}", off() < 1.5f); spread(0.5f); assertTrue("${off()}", off() < 1f)
    }

    @Test fun itIsTheSameAfterAnotherPageAndTheAppClosed() {
        triangle(); val was = points(); val id = page.document.id; spread(1.7f)
        val other = page.makeDoc("other"); page.openAt(other); wait("the other") { page.document.id == other }; idle(300); assertEquals("a page opens whole", 1f, page.zoom, 0f)
        page.openAt(id); wait("the first") { page.document.id == id && page.drawnStrokes().isNotEmpty() }; idle(300); same(was, points(), 1f)
        spread(1.7f); draw(100 * d to 500 * d, 180 * d to 560 * d); val all = points(); val z = page.zoom
        screen.pause().stop().destroy(); open(); page.openAt(id); wait("the first") { page.document.id == id && page.drawnStrokes().isNotEmpty() }; idle(300)
        same(all, points(), 1 / z); assertNotNull(page.document.meta.drawnAt)
    }

    @Config(qualifiers = SIDEWAYS) @Test fun sideways() { triangle(); given("alpha beta gamma"); val was = points(); val s = sheet(); spread(1.6f); same(was, points(), page.zoom); sameSheet(s); picture("zoom-sideways") }
}
