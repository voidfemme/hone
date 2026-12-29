package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.*
import dev.voidfemme.hone.core.apparatus.Shape

import kotlin.math.abs
import kotlin.math.hypot

/** The drawn cursor: Under in handwriting, Plumb in typed text (voidfemme, 12/22). */
class CursorFigureTest {
    private val spot = CursorSpot(Vec2(200f, 300f), 34f)
    private val ms = 1000f / 60f

    private fun gap(tri: Shape, bar: Shape): Float = polygonDistance(Shapes.triangleCorners(tri), Shapes.barCorners(bar))
    private fun far(a: Shapes, b: Shapes): Float = listOf(a.bar0 to b.bar0, a.bar1 to b.bar1, a.tri0 to b.tri0, a.tri1 to b.tri1, a.dot0 to b.dot0, a.dot1 to b.dot1)
        .maxOf { (p, q) -> hypot(p.x - q.x, p.y - q.y) + abs(p.w - q.w) + abs(p.h - q.h) }
    private fun at(g: CursorFigure.Goal) = CursorFigure().apply { toward(g) }.shown()!!

    @org.junit.Test fun `under stays below the line and plumb stays in it`() {
        val u = CursorLook.UNDER.at(spot)
        assertTrue(listOf(u.bar0, u.bar1).all { b -> Shapes.barCorners(b).all { it.y >= 0f } })
        assertTrue(Shapes.triangleCorners(u.tri0).all { it.y >= -3f * spot.unit - .01f })
        val p = CursorLook.PLUMB.at(spot)
        assertEquals(-spot.text, p.tri0.y, .01f)
        assertEquals(0f, p.dot0.y + p.dot0.w, .01f)
    }

    @org.junit.Test fun `beside a drawing plumb grows longer, not fatter, and under doesn't change`() {
        val tall = spot.copy(tall = 180f)
        val a = CursorLook.PLUMB.at(spot); val b = CursorLook.PLUMB.at(tall)
        assertEquals(listOf(a.bar0.w, a.dot0.w, a.tri0.w, a.tri0.h), listOf(b.bar0.w, b.dot0.w, b.tri0.w, b.tri0.h))
        assertEquals(180f - 34f, b.bar0.h - a.bar0.h, .01f)
        assertEquals(-180f, b.tri0.y, .01f)
        assertEquals(CursorLook.UNDER.at(spot), CursorLook.UNDER.at(tall))
    }

    private fun goals(look: CursorLook) = listOf(CursorFigure.resting(look, spot), CursorFigure.resting(look, CursorSpot(Vec2(50f, 500f), 34f)), CursorFigure.resting(look, spot.copy(tall = 160f)),
        CursorFigure.selection(look, CursorSpot(Vec2(80f, 300f), 34f), spot, 9f)!!, CursorFigure.selection(look, CursorSpot(Vec2(80f, 260f), 34f), spot, 9f)!!, CursorFigure.carried(look, spot))

    @org.junit.Test fun `the triangle never touches a bar`() {
        for (look in CursorLook.entries) for (g in goals(look)) { val s = at(g); assertTrue(gap(s.tri0, s.bar0) > 0f && gap(s.tri1, s.bar1) > 0f, "$look ${g.state}") }
    }

    @org.junit.Test fun `it is what it is at once, with nothing in between`() {
        val all = CursorLook.entries.flatMap { goals(it) }
        for (a in all) for (b in all) {
            val f = CursorFigure(); f.toward(a); f.toward(b)
            assertTrue(!f.moving, "${a.look} ${a.state} to ${b.look} ${b.state}"); assertTrue(far(at(b), f.shown()!!) < .01f)
        }
    }

    @org.junit.Test fun `a step along the line glides, all in one piece`() {
        for (look in CursorLook.entries) {
            val f = CursorFigure(); f.toward(CursorFigure.resting(look, spot)); val a = f.shown()!!
            val to = CursorFigure.resting(look, spot.copy(foot = Vec2(230f, 300f))); f.toward(to); assertTrue(f.moving)
            var x = a.dot0.x; var n = 0
            while (f.moving && n++ < 20) { val s = f.shown()!!; assertTrue(far(a.moved(s.dot0.x - a.dot0.x, 0f), s) < .01f, "$look in one piece"); assertTrue(s.dot0.x >= x); x = s.dot0.x; f.step(ms); f.toward(to) }
            assertTrue(n in 3..8, "quick: $n frames"); assertTrue(far(at(to), f.shown()!!) < .01f)
            // sent on before it is there: from where it is
            f.toward(CursorFigure.resting(look, spot)); f.step(ms); val was = f.shown()!!; f.toward(CursorFigure.resting(look, spot.copy(foot = Vec2(215f, 300f)))); assertTrue(far(was, f.shown()!!) < .01f)
        }
    }

    @org.junit.Test fun `scrolling takes it along`() {
        val f = CursorFigure(); f.toward(CursorFigure.resting(CursorLook.PLUMB, spot)); val s = f.shown()!!
        f.toward(CursorFigure.resting(CursorLook.PLUMB, spot.copy(foot = spot.foot + Vec2(0f, -9f))), along = true)
        assertTrue(!f.moving); assertTrue(far(s.moved(0f, -9f), f.shown()!!) < .01f)
    }

    @org.junit.Test fun `a selection's ends out of sight`() {
        assertNull(CursorFigure.selection(CursorLook.PLUMB, null, null, 9f))
        val one = CursorFigure.selection(CursorLook.PLUMB, spot, null, 9f)!!
        assertTrue(one.shapes.dot0.w > 0f); assertEquals(0f, one.shapes.dot1.w)
    }
}
