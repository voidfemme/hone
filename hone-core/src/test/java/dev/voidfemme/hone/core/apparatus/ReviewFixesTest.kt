package dev.voidfemme.hone.core.apparatus

/** Bugs found in the review of the apparatus work (2026-12-20). */
class ReviewFixesTest {
    private val bounds = WorkspaceBounds.fromSize(1000f, 800f)
    private lateinit var e: ApparatusEngine

    @org.junit.Before fun setUp() {
        e = ApparatusEngine()
        e.setWorkspace(bounds)
    }

    private fun settle(n: Int = 150) = repeat(n) { e.step() }
    private fun drag(from: Vec2, to: Vec2, device: InputDevice = InputDevice.MOUSE, steps: Int = 40): Boolean {
        if (!e.pointerDown(from, device)) return false
        for (k in 1..steps) { e.pointerMove(from.lerp(to, k / steps.toFloat())); e.step() }
        e.pointerUp(); settle(); return true
    }
    private fun barPoint(i: Int): Vec2 { val p = e.barPolygon(i); return p.reduce { a, b -> a + b } / p.size.toFloat() }
    private fun inside(p: Vec2) = bounds.contains(p, -0.5f)

    @org.junit.Test fun lettingOneWallGoFromDKeepsTheTriangleOnThePage() {
        drag(e.pivot.value, Vec2(500f, 300f))
        val g1 = barPoint(1); drag(g1, Vec2(bounds.right + 50f, g1.y))
        val g0 = barPoint(0); drag(g0, Vec2(bounds.left - 50f, g0.y))
        assertEquals(Mode.D, e.mode)
        // in D, turn the triangle to point down with the pen, then pull it out as far as it goes
        val c = e.pivot.value; val t0 = e.kin.tip(e.currentPose()); val r = t0.distanceTo(c)
        assertTrue(e.pointerDown(t0, InputDevice.STYLUS))
        for (k in 1..80) { e.pointerMove(c + Vec2.fromAngle(-HALF_PI_F + k * PI_F / 80f) * r); e.step() }
        e.pointerUp(); settle()
        val tip = e.kin.tip(e.currentPose())
        drag(tip, tip + Vec2(0f, 600f))
        assertTrue(e.triExt.value > 200f, "the triangle is far out (${e.triExt.value})")
        // let the left wall go: back to C, where the triangle locks straight up the bars
        val g = barPoint(0); drag(g, g + Vec2(15f, 0f))
        assertEquals(Mode.C, e.mode)
        assertEquals(0f, kotlin.math.abs(angleDelta(e.angle.target - HALF_PI_F, e.triAngle.target)), 0.01f)
        for (v in e.kin.triangleVertices(e.currentPose())) assertTrue(inside(v), "triangle vertex $v left the page")
        assertTrue(e.fits(e.targetPose()))
    }

    @org.junit.Test fun whereItDrawsNothingThePenWritesThroughTheTriangle() {
        e.drawsInk = false
        drag(e.pivot.value, Vec2(500f, 400f))
        assertEquals(Mode.B, e.mode)
        val tri = e.kin.triangleVertices(e.currentPose())
        val mid = tri.reduce { a, b -> a + b } / 3f
        val before = e.targetPose()
        assertTrue(!e.pointerDown(mid, InputDevice.STYLUS), "the pen falls through to the page")
        assertEquals(before, e.targetPose())
        // a finger still turns it
        assertTrue(e.pointerDown(mid, InputDevice.TOUCH))
        e.pointerUp()
        // and on the writing page the pen still draws with it
        e.drawsInk = true
        assertTrue(e.pointerDown(mid, InputDevice.STYLUS))
        e.pointerUp()
    }
}
