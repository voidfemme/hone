package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Circles smaller than the pivot that draws them (voidfemme, 12/30). By touch. */
class SmallCircleTest : WithInstruments() {
    private val o = Vec2(450f, 600f)
    private fun body(p: dev.voidfemme.hone.core.apparatus.ChainPivot) = chain.triangle(p).reduce { x, y -> x + y } / 3f
    private fun out(p: dev.voidfemme.hone.core.apparatus.ChainPivot) = body(p).distanceTo(p.centre.value)

    @Test fun itTurnsInsideOutAndGoesInToTheDot() {
        turnOn(Trial.SMALL, Trial.BACK); val p = pivot(o); drag(chain.tip(p), chain.tip(p).let { o + (it - o).normalized() * 60f }); assertFalse(p.inside); assertTrue(out(p) < chain.radius(p))
        drag(body(p), body(p) + (o - body(p)).normalized() * 38f); assertEquals(22f, chain.radius(p), 1f); assertTrue(p.inside); assertTrue("outside its tip", out(p) > 22f); picture("small-inside-out")
        val u = (body(p) - o).normalized(); val at = body(p); drag(at, at - u * 17f); assertEquals(5f, chain.radius(p), 1f); assertTrue(p.inside); near(o, p.centre.value, 0.1f)
        // the pen on the triangle, all the way round far outside, draws the small circle
        val g = u.angle(); val far = out(p); val n = figures.size; val pen = pen().down(px(o + Vec2.fromAngle(g) * far)); for (i in 1..70) pen.move(0 to px(o + Vec2.fromAngle(g + i * 0.1f) * far)); picture("small-drawing"); pen.up(); idle(1200); wait("the circle") { !page.waiting && figures.size > n }
        val b = figures.last().strokes.flatMap { it.points }; val w = (b.maxOf { it.x } - b.minOf { it.x }) / d; assertEquals(2.0 * chain.radius(p), w.toDouble(), 0.8); picture("small-drawn")
        // turned by a finger it stays as small
        val r = chain.radius(p); val f = finger().down(px(body(p))); val a = (body(p) - o).angle(); for (i in 1..20) f.move(0 to px(o + Vec2.fromAngle(a + i * 0.08f) * far)); f.up(); idle(500); assertEquals(r, chain.radius(p), 0.5f)
        // pulled out again it is an arrow like any other; pushed all the way in it folds
        val v = (body(p) - o).normalized(); drag(body(p), body(p) + v * 50f); assertFalse(p.inside); assertEquals(r + 50f, chain.radius(p), 1f)
        drag(body(p), body(p) - v * 33f); assertTrue(p.inside); drag(body(p), o); drag(body(p), o + v * 1f).let { }; assertTrue("${chain.radius(p)}", p.folded || chain.radius(p) < 10f)
        touch(o); assertEquals(72f, chain.radius(p), 0.5f); assertFalse(p.inside)
    }

    @Test fun smallOnesMeetToo() {
        turnOn(Trial.SMALL, Trial.ONE, Trial.PULL); val p = pivot(o); val q = pivot(o + Vec2(120f, 0f)); drag(body(p), body(p) + (o - body(p)).normalized() * 50f); assertTrue(p.inside); val at = body(p); val u = (at - o).normalized(); drag(at, at - u * 12f); val r = chain.radius(p); assertTrue("$r", r < 14f)
        drag(chain.tip(q), chain.tip(p)); assertEquals(1, chain.joints().size); assertEquals(r, chain.radius(p), 0.5f); assertEquals(120f - r, chain.radius(q), 1f); picture("small-meeting")
    }

    @Test fun theApparatusToo() {
        turnOn(Trial.SMALL, Trial.PIN); drag(engine.pivot.value, o); val rest = tip.distanceTo(o); fun body() = engine.kin.triangleVertices(engine.currentPose()).reduce { x, y -> x + y } / 3f
        fun r() = tip.distanceTo(engine.pivot.value)
        val u = (tip - o).normalized(); drag(body(), body() - u * 24f); assertEquals(rest - 24f, r(), 2f); assertTrue(engine.inside); assertTrue(engine.compass); assertTrue(body().distanceTo(o) > r()); picture("small-apparatus")
        val at = body(); drag(at, at - u * (r() - 6f)); assertEquals(6f, r(), 1.5f); near(o, engine.pivot.value, 0.2f); val small = r()
        val far = body().distanceTo(o); val a = u.angle(); val n = figures.size; val pen = pen().down(px(body())); for (i in 1..70) pen.move(0 to px(o + Vec2.fromAngle(a + i * 0.1f) * far)); idle(300); picture("small-apparatus-drawing"); pen.up(); idle(1200); wait("the circle") { !page.waiting && figures.size > n }
        val b = figures.last().strokes.flatMap { it.points }; assertEquals(2.0 * small, ((b.maxOf { it.x } - b.minOf { it.x }) / d).toDouble(), 1.5)
        // pulled out, at rest again, then out as ever
        val v = (body() - o).normalized(); drag(body(), body() + v * (rest - r() + 1f)); assertFalse(engine.inside); assertEquals(rest, r(), 0.5f)
        // pushed in again and tapped: at rest
        val w = (tip - o).normalized(); drag(body(), body() - w * 24f); assertTrue(engine.inside); touch(o); assertFalse(engine.inside); assertEquals(rest, r(), 0.5f)
    }
}
