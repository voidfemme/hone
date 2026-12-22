package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs
import kotlin.math.hypot

/** The drawn cursor: Under in handwriting, Plumb in typed text (voidfemme, 12/22). */
class CursorFigureTest {
    private val spot = CursorSpot(Vec2(200f, 300f), 34f)
    private val ms = 1000f / 60f

    private fun gap(tri: Shape, bar: Shape): Float =
        if (tri.w < .3f || bar.w < .3f || tri.h < .3f || bar.h < .3f) 99f else polygonDistance(Shapes.triangleCorners(tri), Shapes.barCorners(bar))

    /** The start's triangle and bar, and the end's. (The twins start behind each other, so halves crossing is them parting.) */
    private fun clearance(s: Shapes) = minOf(gap(s.tri0, s.bar0), gap(s.tri1, s.bar1))

    private fun far(a: Shapes, b: Shapes): Float = listOf(a.bar0 to b.bar0, a.bar1 to b.bar1, a.tri0 to b.tri0, a.tri1 to b.tri1, a.dot0 to b.dot0, a.dot1 to b.dot1)
        .maxOf { (p, q) -> hypot(p.x - q.x, p.y - q.y) + abs(p.w - q.w) + abs(p.h - q.h) }

    private fun CursorFigure.settle(goal: CursorFigure.Goal, watch: (Shapes) -> Unit = {}) {
        toward(goal)
        var n = 0
        while (moving && n++ < 200) { step(ms); toward(goal); shown()?.let(watch) }
        assertFalse(moving)
    }

    private fun tray(look: CursorLook, angle: Float = 0f, tri: Float = HALF_PI_F, ext: Float = 0f): CursorFigure.Goal {
        val kin = ApparatusKinematics(ApparatusDims(.8f))
        return CursorFigure.apparatus(kin, Pose(Vec2(400f, 700f), angle, tri, ext, 0f, 0f, 0f), look, spot.unit)
    }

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

    @org.junit.Test fun `the triangle never touches a bar, whatever the cursor does`() {
        for (look in CursorLook.entries) {
            val f = CursorFigure()
            val away = CursorSpot(Vec2(60f, 380f), 34f)
            val least = HashMap<String, Float>()
            fun run(name: String, g: CursorFigure.Goal) = f.settle(g) { least.merge(name, clearance(it), ::minOf) }
            f.toward(tray(look))
            run("in", CursorFigure.resting(look, spot))
            run("hop", CursorFigure.resting(look, spot.copy(foot = Vec2(220f, 300f))))
            run("line", CursorFigure.resting(look, away))
            run("tall", CursorFigure.resting(look, away.copy(tall = 160f)))
            run("carry", CursorFigure.carried(look, away))
            run("drop", CursorFigure.resting(look, spot))
            run("select", CursorFigure.selection(look, spot.copy(foot = Vec2(90f, 300f)), spot, 9f)!!)
            run("two lines", CursorFigure.selection(look, spot.copy(foot = Vec2(90f, 300f)), away, 9f)!!)
            run("let go", CursorFigure.resting(look, away))
            run("out", tray(look))
            for ((k, v) in least) assertTrue(v > 0f, "$look $k: $least")
        }
    }

    @org.junit.Test fun `nor from an apparatus turned any way`() {
        val bad = ArrayList<String>()
        for (look in CursorLook.entries) for (deg in -180..180 step 15) for (ext in listOf(0f, .5f)) {
            val a = deg * HALF_PI_F / 90f
            val t = tray(look, a, HALF_PI_F, ext)
            if (clearance(t.shapes) <= 0f) continue
            val f = CursorFigure(); f.toward(t)
            var n = 0; var m = 0
            f.settle(CursorFigure.resting(look, spot)) { if (clearance(it) <= 0f) n++ }
            f.settle(t) { if (clearance(it) <= 0f) m++ }
            if (n + m > 0) bad += "$look $deg $ext in $n out $m"
        }
        assertTrue(bad.isEmpty(), bad.joinToString("\n"))
    }

    @org.junit.Test fun `anything can interrupt anything without a jump`() {
        for (look in CursorLook.entries) {
            val goals = listOf(CursorFigure.resting(look, spot), CursorFigure.resting(look, CursorSpot(Vec2(50f, 500f), 34f)),
                CursorFigure.selection(look, CursorSpot(Vec2(80f, 300f), 34f), spot, 9f)!!, CursorFigure.carried(look, spot), tray(look),
                CursorFigure.resting(CursorLook.entries.first { it != look }, spot))
            for (a in goals) for (b in goals) for (c in goals) for (n in listOf(3, 9)) {
                val f = CursorFigure()
                f.toward(a); f.toward(b)
                repeat(n) { f.step(ms) }
                val before = f.shown()!!
                f.toward(c)
                val after = f.shown()!!
                assertTrue(far(before, after) < 1f, "$look: ${far(before, after)}")
                assertTrue(listOf(after.dot0.x, after.bar1.h, after.tri1.r).all { it.isFinite() })
                f.settle(c)
                val rest = c.shapes.moved(c.at.x, c.at.y).let { s -> c.turnAt?.let { s.turnedOver(it.x, it.y, 1f) } ?: s }
                assertTrue(far(rest, f.shown()!!) < .5f)
            }
        }
    }

    @org.junit.Test fun `coming apart and together, the ends stay near their lines`() {
        for (look in CursorLook.entries) {
            val f = CursorFigure()
            val from = CursorSpot(Vec2(90f, 300f), 34f)
            f.settle(CursorFigure.resting(look, from))
            val goals = listOf(CursorFigure.selection(look, from, spot, 9f)!!, CursorFigure.resting(look, from), CursorFigure.selection(look, from, spot, 9f)!!)
            for (g in goals + CursorFigure.gone(goals[2])) f.settle(g) { s ->
                for (q in listOf(s.dot0, s.dot1, s.bar0, s.bar1)) assertTrue(q.x in 50f..240f && q.y in 230f..340f, "$look $q")
            }
        }
    }

    @org.junit.Test fun `scrolling takes it along`() {
        val f = CursorFigure()
        f.settle(CursorFigure.resting(CursorLook.PLUMB, spot))
        val s = f.shown()!!
        f.toward(CursorFigure.resting(CursorLook.PLUMB, spot.copy(foot = spot.foot + Vec2(0f, -90f))), along = true)
        assertFalse(f.moving)
        assertTrue(far(s.moved(0f, -90f), f.shown()!!) < .01f)
    }

    @org.junit.Test fun `it blinks at rest and stands still while moving`() {
        for (look in CursorLook.entries) {
            val f = CursorFigure()
            f.settle(CursorFigure.resting(look, spot))
            assertTrue(far(f.shown()!!, f.shown(0f)!!) < .01f)
            assertTrue(far(f.shown()!!, f.shown(CursorMotion.BLINK_MS / 2)!!) > 1f)
            assertTrue(far(f.shown()!!, f.shown(CursorMotion.BLINK_MS)!!) < .01f)
        }
    }

    @org.junit.Test fun `a selection's ends out of sight`() {
        assertNull(CursorFigure.selection(CursorLook.PLUMB, null, null, 9f))
        val one = CursorFigure.selection(CursorLook.PLUMB, spot, null, 9f)!!
        assertTrue(one.shapes.dot0.w > 0f); assertEquals(0f, one.shapes.dot1.w)
    }

    @org.junit.Test fun `the engine's apparatus is where the cursor ends when it goes back`() {
        val e = ApparatusEngine()
        e.setWorkspace(WorkspaceBounds(0f, 0f, 800f, 1000f, 350f, 1010f, 90f))
        e.enterSeconds = .42f; e.leaveSeconds = .38f
        e.setTextHeight(34f)
        e.enterCursorMode(); e.moveCursorTo(Vec2(200f, 300f), snap = false)
        repeat(60) { e.step() }
        assertEquals(1f, e.cursorT)
        e.goHome()
        var last = e.outPose()
        while (e.mode == Mode.CURSOR) { last = e.outPose(); e.step() }
        val now = e.currentPose()
        assertTrue(far(Shapes.of(e.kin, last), Shapes.of(e.kin, now)) < 6f, "${far(Shapes.of(e.kin, last), Shapes.of(e.kin, now))}")
    }
}
