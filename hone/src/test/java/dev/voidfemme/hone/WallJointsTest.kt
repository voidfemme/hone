package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.Guest
import dev.voidfemme.hone.core.apparatus.Vec2
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.voidfemme.hone.core.apparatus.Mode as Shape

/** A foot on a wall takes no joint apart, and open calipers are a ruler (voidfemme, 12/30). By touch. */
class WallJointsTest : WithInstruments() {
    private fun long() { given("one"); repeat(45) { page.caretAtEnd(); page.paragraphBreak(); given("line$it") }; page.scrollTo(0f); idle(500); page.scrollTo(200f); idle(500) }
    private val self get() = chain.byId(Guest.FIRST)!!
    private fun leg(right: Boolean) = (0..1).map { i -> engine.barPolygon(i).reduce { x, y -> x + y } / 4f }.let { if (right) it.maxBy { v -> v.x } else it.minBy { v -> v.x } }
    private fun wall(right: Boolean = true) { val g = leg(right); drag(g, g + Vec2(if (right) 900f else -900f, 0f)) }
    private fun middle(): Pair<ChainPivot, ChainPivot> {
        val a = pivot(Vec2(330f, 640f)); val b = pivot(Vec2(560f, 700f)); compass(Vec2(520f, 520f), 40f); drag(chain.tip(a), engine.pivot.value); assertEquals(Guest.FIRST, a.next)
        drag(tip, b.centre.value); assertEquals(b.id, self.next); return a to b
    }
    private fun holds(a: ChainPivot, b: ChainPivot) { assertEquals(Guest.FIRST, a.next); assertEquals(b.id, self.next); near(engine.pivot.value, chain.tip(a), 0.5f); near(b.centre.value, tip, 0.5f) }
    private fun scroll(by: Float) { val was = page.scrolled; page.scrollTo(was + by * d); idle(500); assertEquals(by, (page.scrolled - was) / d, 1f) }

    @Test fun aChainHoldsOntoTheWallAlongThePageAndOff() {
        long(); turnOn(Trial.PIN, Trial.GUEST, Trial.ONE, Trial.PULL, Trial.UNDO); val (a, b) = middle(); val at = a.centre.value; val bt = b.centre.value; val dot = engine.pivot.value; picture("wall-before")
        wall(); assertEquals(Shape.C, engine.mode); holds(a, b); near(at, a.centre.value, 0.5f); near(bt, b.centre.value, 0.5f); near(dot, engine.pivot.value, 0.5f); picture("wall-on")
        scroll(120f); holds(a, b); near(dot, engine.pivot.value, 0.5f); near(at - Vec2(0f, 120f), a.centre.value, 1f); near(bt - Vec2(0f, 120f), b.centre.value, 1f); picture("wall-scrolled")
        scroll(-120f); holds(a, b); near(at, a.centre.value, 1f); near(bt, b.centre.value, 1f)
        // undone, the leg is off the wall and the rest as it was
        press("undo"); idle(900); assertEquals(Shape.B, engine.mode); holds(a, b); near(at, a.centre.value, 1f); press("redo"); idle(900); assertEquals(Shape.C, engine.mode); holds(a, b)
        touch(engine.pivot.value); idle(600); assertEquals(Shape.B, engine.mode); holds(a, b); near(at, a.centre.value, 1f); near(bt, b.centre.value, 1f)
    }

    @Test fun thePenDrawsOnFromTheWall() {
        turnOn(Trial.PIN, Trial.GUEST, Trial.ONE, Trial.PULL); val (a, b) = middle(); wall(); val dot = engine.pivot.value; val at = a.centre.value; val r = chain.radius(self); val g = chain.angle(self); val n = figures.size
        val p = pen().down(px(tip)); for (i in 1..40) p.move(0 to px(dot + Vec2.fromAngle(g + i * 0.04f) * r)); p.up(); idle(1200); wait("the line") { !page.waiting && figures.size > n }
        holds(a, b); near(dot, engine.pivot.value, 0.5f); near(at, a.centre.value, 0.5f); near(dot + Vec2.fromAngle(g + 1.6f) * r, b.centre.value, 2f); picture("wall-drawn")
    }

    @Test fun joinedOnTheWallItGoesOnHolding() {
        long(); turnOn(Trial.PIN, Trial.GUEST, Trial.ONE, Trial.PULL); drag(engine.pivot.value, Vec2(520f, 500f)); wall(); val a = pivot(Vec2(330f, 640f)); drag(chain.tip(a), engine.pivot.value); assertNotNull(a.next); val at = a.centre.value
        scroll(100f); assertNotNull(a.next); near(at - Vec2(0f, 100f), a.centre.value, 1f); near(engine.pivot.value, chain.tip(a), 0.5f)
    }

    @Test fun openCalipersRule() {
        turnOn(Trial.RULER); page.setCaliperWidth("8 cm"); idle(900); assertEquals(Shape.B1, engine.mode); fun feet() = (0..1).map { engine.contactPoint(it) }
        val f = feet(); val o = engine.pivot.value; drag(o, o + Vec2(50f, 12f)); near(o + Vec2(50f, 0f), engine.pivot.value, 1f); f.zip(feet()).forEach { (x, y) -> near(x, y, 0.5f) }
        val n = figures.size; val s = engine.pivot.value; val p = pen().down(px(s)); for (i in 1..40) p.move(0 to px(s + Vec2(-2.5f * i, 0.3f * i))); picture("ruler-drawing"); p.up(); idle(1200); wait("the line") { !page.waiting && figures.size > n }
        val ys = figures.last().strokes.flatMap { it.points }.map { it.y.toDouble() }; assertTrue("straight", ys.max() - ys.min() < 1.0); val xs = figures.last().strokes.flatMap { it.points }.map { it.x.toDouble() }; assertEquals(100.0 * d, xs.max() - xs.min(), 6.0)
        f.zip(feet()).forEach { (x, y) -> near(x, y, 0.5f) }
        // across, it all comes along
        val q = engine.pivot.value; drag(q, q + Vec2(10f, 120f)); near(q + Vec2(10f, 120f), engine.pivot.value, 2f); assertTrue(abs(feet()[0].y - f[0].y) > 100f); picture("ruler-carried")
    }

    /** Lines from edge to edge (voidfemme, 12/30: "a ruled line can't ever go all the way to the edge of the paper"). */
    @Test fun aLineGoesAllTheWay() {
        turnOn(Trial.RULER); fun rule(from: Vec2, to: Vec2) { val n = figures.size; val p = pen().down(px(engine.pivot.value)); fun go(a: Vec2, b: Vec2) { for (i in 1..30) p.move(0 to px(a.lerp(b, i / 30f))) }; go(engine.pivot.value, from); idle(600); go(from, to); idle(600); p.up(); idle(1200); wait("the line") { !page.waiting && figures.size > n } }
        fun long() = figures.last().strokes.flatMap { it.points }.map { it.x.toDouble() }.let { it.max() - it.min() } / d
        page.setCaliperWidth("8 cm"); idle(900); val a = engine.tipPoint(0); val b = engine.tipPoint(1); rule(a - (b - a) * 0.2f, b + (b - a) * 0.2f); assertEquals("as long as the calipers read", a.distanceTo(b).toDouble(), long(), 1.0); picture("ruler-tips")
        near(a, engine.tipPoint(0), 0.5f); near(b, engine.tipPoint(1), 0.5f)
        drag(engine.pivot.value, engine.pivot.value + Vec2(0f, 150f)); wall(); wall(false); assertEquals(Shape.D, engine.mode); val l = engine.contactPoint(0); val r = engine.contactPoint(1); rule(l + (l - r) * 0.1f, r + (r - l) * 0.1f); assertEquals(l.distanceTo(r).toDouble(), long(), 1.0); picture("ruler-edges")
    }
}
