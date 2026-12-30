package dev.voidfemme.hone

import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

/** voidfemme, 12/29: while a curve is drawn whose pivots are partly out of sight, the page slides gently along. */
class AlongsideTest : WithInstruments() {
    private fun long() { given("one"); repeat(45) { page.caretAtEnd(); page.paragraphBreak(); given("line$it") }; down(0f) }
    private fun down(dp: Float) { page.scrollTo(dp * d); idle(500); assertEquals(dp, page.scrolled / d, 0.5f) }
    private val frame get() = page.surface.let { android.graphics.RectF(it.left / d, it.top / d, it.right / d, it.bottom / d) }
    private val gone get() = page.follows.gone

    /** The pen kept on the line [on] says (dp, where the pivots know it to be), at what it says for [n] steps; how much the page slid at each. */
    private fun Touch.trace(n: Int, on: (Float) -> Vec2): List<Float> = (1..n).map { val was = page.scrolled; move(0 to px(on(it / n.toFloat()) - gone)); (page.scrolled - was) / d }
    private fun even(by: List<Float>, most: Float) { assertTrue("never back: $by", by.all { it >= -0.01f }); assertTrue("no jump: ${by.max()}", by.max() <= most); assertTrue("no jolt: $by", by.zipWithNext().all { (a, b) -> abs(a - b) < most / 2 }) }
    private fun smooth(p: List<Vec2>, most: Float = 0.25f) { for (i in 1 until p.size - 1) { val a = p[i] - p[i - 1]; val b = p[i + 1] - p[i]; if (a.length() > 0.5f && b.length() > 0.5f) assertTrue("a corner at $i of ${p.size}: ${p[i]}", abs(angleDelta(a.angle(), b.angle())) < most) } }
    /** The drawing's points on the page, dp from the ink's own corner. */
    private fun drawn(f: DocFigure) = f.strokes.map { s -> s.points.map { Vec2(it.x, it.y) } }
    /** Where the newest drawing's lines are seen now, dp. */
    private fun seenInk(): List<Vec2> { val id = figures.last().strokes.map { it.id }; val at = page.inkCorner(); return id.flatMap { page.drawnStrokes()[it]!!.points.map { p -> Vec2(p.x / d, p.y / d) + at } } }

    /** Two circles that meet, the lower one's dot below the frame. */
    private fun pair(): Pair<ChainPivot, ChainPivot> {
        down(400f); val b = pivot(Vec2(400f, 1000f)); drag(chain.tip(b), Vec2(400f, 850f)); val a = pivot(Vec2(400f, 700f)); drag(chain.tip(a), chain.tip(b)); assertEquals(1, chain.joints().size)
        down(0f); assertTrue(b.centre.value.y > frame.bottom); return a to b
    }

    @Test fun thePageGoesAlongTheCurve() {
        long(); turnOn(Trial.PIN, Trial.FOLLOW, Trial.UNDO); compass(Vec2(600f, 500f), 30f); down(400f); down(0f); val (a, b) = pair(); val o = engine.pivot.value; val c = a.centre.value; val e = b.centre.value; val r = chain.radius(a); val s = chain.radius(b); val n = figures.size
        val start = c + Vec2.fromAngle(-PI.toFloat() / 2) * r; val was = page.scrolled
        val p = pen().down(px(start)); assertEquals(was, page.scrolled)
        // round the upper one's right side to where they meet, then the lower one's left side
        val by = p.trace(80) { t -> c + Vec2.fromAngle(-PI.toFloat() / 2 + PI.toFloat() * 0.999f * t) * r }.toMutableList()
        assertEquals("the pieces wait", c, a.centre.value); picture("follow-riding")
        by += p.trace(80) { t -> e + Vec2.fromAngle(-PI.toFloat() / 2 - PI.toFloat() * 0.8f * t) * s }
        even(by, 12f); picture("follow-later"); val slid = page.scrolled; assertTrue("${(slid - was) / d}", (slid - was) / d > 100f); val seenA = a.centre.value - gone; val seenO = o - gone; near(o, engine.pivot.value, 0.1f)
        p.up(); assertEquals("no jump at the lift", slid, page.scrolled, 0.5f); near(seenA, a.centre.value, 0.1f); near(seenO, engine.pivot.value, 0.1f); idle(1500); near(seenA, a.centre.value, 0.1f); assertEquals(slid, page.scrolled, 0.5f)
        wait("the line") { figures.size > n }; idle(800); picture("follow-drawn")
        assertEquals(n + 1, figures.size); for (l in drawn(figures.last())) smooth(l)
        for (q in seenInk()) assertTrue("$q on neither", minOf(abs(q.distanceTo(a.centre.value) - r), abs(q.distanceTo(b.centre.value) - s)) < 1f)
        press("undo"); idle(900); assertEquals(n, figures.size); assertEquals(2, chain.pivots.size); near(seenA, a.centre.value, 0.1f); assertEquals(slid, page.scrolled, 0.5f)
    }

    @Test fun aStillPenStopsItAndAllInSightNothingMoves() {
        long(); turnOn(Trial.PIN, Trial.FOLLOW); val (a, _) = pair(); val c = a.centre.value; val r = chain.radius(a)
        val p = pen().down(px(c + Vec2.fromAngle(-1.4f) * r)); p.trace(30) { t -> c + Vec2.fromAngle(-1.4f + 1.4f * t) * r }
        val at = page.scrolled; assertTrue(at > 0f); idle(2500); assertEquals(at, page.scrolled, 0.5f)
        // and goes on as if nothing had been
        p.trace(10) { t -> c + Vec2.fromAngle(0.3f * t) * r }; assertTrue(page.scrolled > at); val on = page.scrolled; p.up(); idle(500); assertEquals(on, page.scrolled, 0.5f); near(c - Vec2(0f, on / d), a.centre.value, 0.1f)
        chain.clear(); val q = pivot(Vec2(400f, 600f)); val o = q.centre.value; val was = page.scrolled
        val g = pen().down(px(chain.tip(q))); g.trace(60) { t -> o + Vec2.fromAngle(-1.57f + 6f * t) * chain.radius(q) }; g.up(); idle(500); assertEquals(was, page.scrolled)
    }

    @Test fun offTheyStay() {
        long(); turnOn(Trial.PIN); val (a, _) = pair(); val c = a.centre.value; val r = chain.radius(a)
        val p = pen().down(px(c + Vec2.fromAngle(-1.4f) * r)); p.trace(60) { t -> c + Vec2.fromAngle(-1.4f + 2.8f * t) * r }; p.up(); idle(500); assertEquals(0f, page.scrolled)
    }

    @Test fun anEllipseWithAPinOutOfSight() {
        long(); turnOn(Trial.PIN, Trial.FOLLOW); down(300f); val l = pivot(Vec2(300f, 700f)); val q = pivot(Vec2(420f, 1100f)); drag(chain.tip(l), q.centre.value); drag(chain.tip(q), q.centre.value + Vec2(3f, 0f)); assertTrue(q.folded)
        val e = pen().down(px(Vec2(480f, 760f))); e.move(0 to px(Vec2(480f, 760f))); e.up(); penAway(); idle(1500); assertNotNull(l.loop); down(0f); assertTrue(q.centre.value.y > frame.bottom)
        val s = chain.string(l)!!; val n = figures.size; val from = s.angleOf(Vec2(480f, 1060f)); val was = page.scrolled
        val p = pen().down(px(s.at(from))); val by = p.trace(80) { t -> s.at(from + 1.6 * t) }; even(by, 14f); assertTrue(page.scrolled - was > 60 * d); picture("follow-ellipse")
        val pins = chain.pins(l).map { it - gone }; p.up(); idle(100); chain.pins(l).zip(pins).forEach { (x, y) -> near(x, y, 0.1f) }
        wait("the line") { figures.size > n }; idle(800); for (g in drawn(figures.last())) smooth(g); val now = chain.string(l)!!; for (k in seenInk()) near(k, now.at(now.angleOf(k)), 1f); picture("follow-ellipse-drawn")
    }

    @Test fun gearsPulledTowardTheSide() {
        long(); turnOn(Trial.PIN, Trial.FOLLOW); down(300f); val a = pivot(Vec2(400f, 1000f)); val b = pivot(Vec2(400f, 830f)); drag(chain.tip(a), b.centre.value); drag(chain.tip(b), Vec2(400f, 640f)); assertEquals(b.id, a.next); chain.setSpeed(b, dev.voidfemme.hone.core.apparatus.Speed.parse("1")!!); down(0f)
        val c = a.centre.value; val r = c.distanceTo(chain.tip(b)); val n = figures.size; val up = (chain.tip(b) - c).angle(); val was = page.scrolled
        // to just above the frame's lower side, and there the page comes by itself
        val p = pen().down(px(chain.tip(b))); val g = page.pivots.chain.gearsOf(a)!!; fun line(t: Float): Vec2 = g.pen(1.9 * t)
        var t = 0f; while (t < 1f && (line(t) - gone).y < frame.bottom - 20f) { p.move(0 to px(line(t) - gone)); t += 0.01f }
        val at = page.scrolled; val seen = ArrayList<Float>(); repeat(40) { val s = page.scrolled; idle(16); seen += (page.scrolled - s) / d }; even(seen, 5f); assertTrue("${page.scrolled - at}", page.scrolled > at + 20 * d); picture("follow-gears")
        val dot = a.centre.value - gone; p.up(); idle(50); near(dot, a.centre.value, 0.1f); wait("the line") { figures.size > n }; idle(800); assertEquals(1, figures.size - n); for (l in drawn(figures.last())) smooth(l, 1.2f); assertEquals(2, chain.pivots.size); assertEquals(b.id, a.next); assertTrue(was < page.scrolled && r > 0f && up < 0f)
        picture("follow-gears-drawn")
    }

    @Test fun onAWallNothingGoes() {
        long(); turnOn(Trial.PIN, Trial.FOLLOW); drag(engine.pivot.value, Vec2(520f, 500f))
        val i = if (engine.barPolygon(0).sumOf { it.x.toDouble() } > engine.barPolygon(1).sumOf { it.x.toDouble() }) 0 else 1; val g = engine.barPolygon(i).reduce { x, y -> x + y } / 4f; drag(g, g + Vec2(900f, 0f))
        val (a, _) = pair(); val c = a.centre.value; val r = chain.radius(a); val at = engine.pivot.value; val p = pen().down(px(c + Vec2.fromAngle(-1.4f) * r)); p.trace(50) { t -> c + Vec2.fromAngle(-1.4f + 2f * t) * r }
        // it hangs on nothing here, so the page goes, and the apparatus stays on its wall
        assertTrue(page.scrolled > 0f); p.up(); idle(500); near(at, engine.pivot.value); assertNull(chain.hostNext); assertTrue(PivotChain.HOST == 0)
    }
}
