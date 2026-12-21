package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs

/**
 * voidfemme (12/21): the cursor is half as wide as before, with the red dot at the top; and a text
 * field that borrows the apparatus as its cursor gives it back exactly where it was.
 */
class CursorReturnTest {
    private lateinit var e: ApparatusEngine
    private val bounds = WorkspaceBounds.fromSize(1000f, 800f)

    @org.junit.Before fun setUp() {
        e = ApparatusEngine()
        e.setWorkspace(bounds)
    }

    private fun settle(frames: Int = 200) = repeat(frames) { e.step() }

    private fun drag(from: Vec2, to: Vec2, steps: Int = 40) {
        assertTrue(e.pointerDown(from, InputDevice.MOUSE))
        for (k in 1..steps) { e.pointerMove(from.lerp(to, k / steps.toFloat())); e.step() }
        e.pointerUp()
        settle()
    }

    private fun deploy() = drag(e.pivot.value, Vec2(500f, 400f))

    private fun barGrabPoint(i: Int): Vec2 {
        val poly = e.barPolygon(i)
        return poly.reduce { a, b -> a + b } / poly.size.toFloat()
    }

    /** A field takes the cursor (somewhere else on the screen), then lets it go. */
    private fun lendAndReturn(fieldAt: Vec2 = Vec2(200f, 650f)) {
        val p = e.place()
        e.enterCursorMode()
        settle(10)
        e.moveCursorTo(fieldAt, snap = false)
        settle()
        assertEquals(Mode.CURSOR, e.mode)
        assertEquals(1f, e.cursorT)
        e.returnTo(p)
        settle(300)
    }

    @org.junit.Test fun cursorIsHalfAsWideWithTheDotAtTheTop() {
        deploy()
        e.setTextHeight(30f)
        e.enterCursorMode()
        settle()
        val pose = e.currentPose()
        val b0 = e.barPolygon(0, pose); val b1 = e.barPolygon(1, pose)
        val xs = (b0 + b1).map { it.x }
        val width = xs.max() - xs.min()
        val tri = e.kin.triangleVertices(pose)
        val r = e.kin.pivotRadius(pose)
        val top = (b0 + b1).minOf { it.y }
        val tip = e.kin.tip(pose).y
        // as tall as the text, and 12 units of 102 wide (it was 24)
        assertTrue(abs((tip - top) - 30f) < 0.1f, "height ${tip - top}")
        assertTrue(abs(width - 30f * 12f / 102f) < 0.05f, "width $width")
        // the dot, the closed bars and the triangle's base are all the same width
        assertTrue(abs(2 * r - width) < 0.05f, "dot ${2 * r} vs bars $width")
        assertTrue(abs(abs(tri[0].x - tri[1].x) - width) < 0.05f, "triangle base vs bars")
        // the dot's top is level with the bars' top
        assertTrue(abs((pose.pivot.y - r) - top) < 0.05f, "dot top ${pose.pivot.y - r} vs bar top $top")
        // still a gap between the bars and the triangle (voidfemme's rule)
        val gapUnder = tri[0].y - (b0 + b1).maxOf { it.y }
        assertTrue(abs(gapUnder - e.requiredGap(pose)) < 0.01f, "gap $gapUnder")
        // the cursor's top lands where the host asks
        val at = e.cursorPivotFor(Vec2(100f, 100f))
        e.moveCursorTo(at, snap = true)
        e.step()
        val p2 = e.currentPose()
        assertEquals(100f, (e.barPolygon(0, p2) + e.barPolygon(1, p2)).minOf { it.y }, 0.05f)
    }

    @org.junit.Test fun thinningHappensDuringTheMorphNotBefore() {
        deploy()
        e.enterCursorMode()
        repeat(8) { e.step() }        // early on: straightening, still full width
        assertEquals(0f, e.currentPose().slim, 1e-4f)
        settle()
        assertEquals(1f, e.currentPose().slim, 1e-4f)
    }

    @org.junit.Test fun fromTheTrayBackToTheTray() {
        assertEquals(Mode.A, e.mode)
        val home = e.pivot.value
        lendAndReturn()
        assertEquals(Mode.A, e.mode)
        assertFalse(e.parked)
        assertEquals(home.x, e.pivot.value.x, 0.5f)
        assertEquals(home.y, e.pivot.value.y, 0.5f)
    }

    @org.junit.Test fun parkedBackToTheSameSpot() {
        deploy()
        val g = barGrabPoint(1)
        drag(g, g + Vec2(40f, 0f))
        assertTrue(e.pointerDown(e.pivot.value, InputDevice.MOUSE)); e.pointerUp(); settle()   // pulled out, a tap puts it away: parked
        assertTrue(e.parked)
        val spot = e.pivot.value
        lendAndReturn()
        assertTrue(e.parked)
        assertEquals(spot.x, e.pivot.value.x, 0.5f)
        assertEquals(spot.y, e.pivot.value.y, 0.5f)
    }

    @org.junit.Test fun outInAPoseSwingsBackToTheSamePose() {
        deploy()
        drag(e.pivot.value, Vec2(620f, 300f))
        val g = barGrabPoint(1)
        drag(g, g + Vec2(60f, 0f))
        assertEquals(Mode.B1, e.mode)
        val before = e.currentPose()
        lendAndReturn()
        assertEquals(Mode.B1, e.mode)
        val after = e.currentPose()
        assertEquals(before.pivot.x, after.pivot.x, 0.5f)
        assertEquals(before.pivot.y, after.pivot.y, 0.5f)
        assertEquals(before.ext0, after.ext0, 0.5f)
        assertEquals(before.ext1, after.ext1, 0.5f)
        assertEquals(before.triExt, after.triExt, 0.5f)
        assertEquals(1f, after.size, 1e-3f)
        assertEquals(0f, after.slim, 1e-3f)
        assertEquals(0f, after.close, 1e-3f)
    }

    @org.junit.Test fun onAWallItGoesBackOnTheSameWall() {
        deploy()
        val g = barGrabPoint(1)
        drag(g, Vec2(bounds.right + 50f, g.y))
        assertEquals(Mode.C, e.mode)
        val hinge = e.bars[1].hinge
        val pivot = e.pivot.value
        lendAndReturn()
        assertEquals(Mode.C, e.mode)
        assertTrue(e.bars[1].anchored)
        assertEquals(hinge, e.bars[1].hinge)
        assertEquals(pivot.x, e.pivot.value.x, 0.5f)
        assertEquals(pivot.y, e.pivot.value.y, 0.5f)
    }

    @org.junit.Test fun bothWallsComeBack() {
        deploy()
        val g1 = barGrabPoint(1)
        drag(g1, Vec2(bounds.right + 50f, g1.y))
        val g0 = barGrabPoint(0)
        drag(g0, Vec2(bounds.left - 50f, g0.y))
        assertEquals(Mode.D, e.mode)
        val pivot = e.pivot.value
        lendAndReturn()
        assertEquals(Mode.D, e.mode)
        assertEquals(pivot.x, e.pivot.value.x, 0.5f)
        assertEquals(pivot.y, e.pivot.value.y, 0.5f)
    }

    @org.junit.Test fun aWallThatMovedLetsItComeBackFree() {
        deploy()
        val g = barGrabPoint(1)
        drag(g, Vec2(bounds.right + 50f, g.y))
        assertEquals(Mode.C, e.mode)
        val p = e.place()
        e.enterCursorMode()
        settle()
        // the page got narrower while the field had it
        e.setWorkspace(WorkspaceBounds.fromSize(900f, 800f))
        e.returnTo(p)
        settle(300)
        assertTrue(e.mode == Mode.B || e.mode == Mode.B1, "mode ${e.mode}")
        assertTrue(e.bars.none { it.anchored })
        assertTrue(e.kin.extentPoints(e.currentPose()) { true }.all { it.x <= 900.5f })
    }

    @org.junit.Test fun aSecondFieldMidwayKeepsTheOriginalPlace() {
        deploy()
        drag(e.pivot.value, Vec2(620f, 300f))
        val spot = e.pivot.value
        val p = e.place()
        e.enterCursorMode()
        settle()
        e.returnTo(p)
        repeat(10) { e.step() }
        assertTrue(e.returning)
        // Save & next: another field takes it before it gets back
        val p2 = e.place()
        e.enterCursorMode()
        settle()
        e.returnTo(p2)
        settle(300)
        assertEquals(Mode.B, e.mode)
        assertEquals(spot.x, e.pivot.value.x, 0.5f)
        assertEquals(spot.y, e.pivot.value.y, 0.5f)
    }
}
