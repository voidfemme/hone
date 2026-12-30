package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Mode as Shape
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.prickPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The arrow rests on the line between the red tips and clicks as it comes back there; the red tips settle on things (voidfemme, 12/30). By touch. */
class LevelTest : WithInstruments() {
    private fun leg(right: Boolean) = (0..1).map { i -> engine.barPolygon(i).reduce { x, y -> x + y } / 4f }.let { if (right) it.maxBy { v -> v.x } else it.minBy { v -> v.x } }
    private fun foot(i: Int) = engine.prickPoint(i)
    /** How far the arrow's tip is off the line through both red tips. */
    private fun off(): Float { val a = foot(0); val u = (foot(1) - a).normalized(); return (tip - a).dot(u.perpendicular()) }
    private fun level() = assertEquals(0f, off(), 0.1f)
    private fun away() = (tip - engine.pivot.value).normalized()
    private fun calipers() { drag(engine.pivot.value, Vec2(420f, 560f)); page.setCaliperWidth("6 cm"); idle(900); assertEquals(Shape.B1, engine.mode) }
    private fun walls() { drag(engine.pivot.value, Vec2(420f, 560f)); leg(true).let { drag(it, it + Vec2(900f, 0f)) }; assertEquals(Shape.C, engine.mode); level(); leg(false).let { drag(it, it - Vec2(900f, 0f)) }; assertEquals(Shape.D, engine.mode) }
    private fun line(from: Vec2, by: Vec2): List<Pair<Double, Double>> {
        val n = figures.size; val p = pen().down(px(from)); for (i in 1..40) p.move(0 to px(from + by * (i / 40f))); idle(400); p.up(); idle(1200); wait("the line") { !page.waiting && figures.size > n }
        return figures.last().strokes.flatMap { it.points }.map { it.x.toDouble() to it.y.toDouble() }
    }

    @Test fun itRestsLevelAndForgetsItWhenPulled() {
        turnOn(Trial.RULER, Trial.LEVEL); calipers(); level(); picture("level-b1"); val feet = listOf(foot(0), foot(1))
        // pulled straight out from between the legs: they stay where they are
        var t = tip; drag(t, t + away() * 40f); assertEquals(40f, abs(off()), 2f); feet.forEachIndexed { i, f -> near(f, foot(i), 0.5f) }; picture("level-out")
        // turned out there, and pulled back: it clicks into line again, not only when exactly there
        var clicks = 0; val was = engine.onLevel; engine.onLevel = { clicks++; was?.invoke() }
        t = tip; drag(t, t - away() * 36f); level(); assertEquals(1, clicks); assertTrue(!engine.arrowOut)
        // round, all goes with it, and it stays level
        val o = engine.pivot.value; t = tip; drag(t, *(1..6).map { o + Vec2.fromAngle((t - o).angle() + it * 0.1f) * (t - o).length() }.toTypedArray()); assertTrue(foot(0).distanceTo(feet[0]) > 40f); level()
    }

    @Test fun pushedInItClicksOnTheWayOut() {
        turnOn(Trial.LEVEL, Trial.SMALL); drag(engine.pivot.value, Vec2(420f, 560f)); level(); var t = tip; drag(t, t - away() * 25f); assertTrue(abs(off()) > 15f)
        var clicks = 0; engine.onLevel = { clicks++ }; t = tip; drag(t, t + (t - engine.pivot.value).normalized() * 23f); level(); assertEquals(1, clicks)
    }

    @Test fun thePenRulesTheLineOfTheRedTips() {
        turnOn(Trial.RULER, Trial.LEVEL); calipers(); val y = foot(0).y * d; val ys = line(tip - Vec2(0f, 8f), Vec2(-90f, 4f)).map { it.second }; assertTrue(ys.max() - ys.min() < 1.0); level(); picture("level-ruled")
        // on the paper too it is where the tips are: the dot's own line is above it
        val dot = line(engine.pivot.value, Vec2(80f, 0f)).map { it.second }; assertEquals((y - engine.pivot.value.y * d).toDouble(), ys.average() - dot.average(), 2.0)
        // a tap there draws nothing and puts nothing away
        val n = figures.size; pen().down(px(tip - Vec2(0f, 8f))).up(); idle(900); penAway(); assertEquals(n, figures.size); assertEquals(Shape.B1, engine.mode)
    }

    @Test fun betweenTheWallsToo() {
        turnOn(Trial.RULER, Trial.LEVEL); walls(); level(); picture("level-d"); val n = figures.size; val xs = line(tip - Vec2(0f, 8f), Vec2(-120f, 0f)).map { it.first }; assertEquals(n + 1, figures.size); assertTrue(xs.max() - xs.min() > 100 * d); level(); picture("level-d-ruled")
        val t = tip; drag(t, t + away() * 40f); assertEquals(40f, abs(off()), 2f)
    }

    @Test fun theRedTipsSettleOnPivotsAlsoWithTheArrowOut() {
        turnOn(Trial.RULER, Trial.PIN, Trial.LEVEL); val p = pivot(Vec2(640f, 900f)); calipers()
        fun carry(i: Int, to: Vec2) { val o = engine.pivot.value; drag(o, o + Vec2(0f, 60f), o + (to - foot(i))) }
        val c = p.centre.value; carry(1, c + Vec2(5f, -4f)); assertTrue(minOf(foot(0).distanceTo(c), foot(1).distanceTo(c)) < 0.3f); picture("level-on-pivot")
        drag(engine.pivot.value, engine.pivot.value - Vec2(0f, 200f)); val t = tip; drag(t, t + away() * 40f); assertTrue(engine.arrowOut); carry(1, c + Vec2(4f, 5f)); near(c, foot(1), 0.3f)
        // and a leg pulled along stops there
        val l = leg(true); val far = engine.bars[1].ext.target; drag(l, l + Vec2(60f, 0f)); assertNotEquals(far, engine.bars[1].ext.target, 20f); val m = leg(true); drag(m, m - Vec2(57f, 0f)); near(c, foot(1), 0.3f)
    }

    @Test fun offItIsAsItWas() { turnOn(Trial.RULER); calipers(); assertTrue(abs(off()) > 1f); val t = tip; drag(t, t + away() * 40f); assertTrue(!engine.arrowOut) }
}
