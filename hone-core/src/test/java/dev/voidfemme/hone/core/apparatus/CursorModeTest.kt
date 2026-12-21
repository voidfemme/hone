package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs

class CursorModeTest {
    private lateinit var e: ApparatusEngine
    private val bounds = WorkspaceBounds.fromSize(1000f, 800f)

    @org.junit.Before fun setUp() {
        e = ApparatusEngine()
        e.setWorkspace(bounds)
    }

    private fun settle(frames: Int = 150) = repeat(frames) { e.step() }

    private fun drag(from: Vec2, to: Vec2, steps: Int = 40) {
        assertTrue(e.pointerDown(from, InputDevice.MOUSE))
        for (k in 1..steps) { e.pointerMove(from.lerp(to, k / steps.toFloat())); e.step() }
        e.pointerUp()
        settle()
    }

    private fun tap(at: Vec2, device: InputDevice = InputDevice.MOUSE): Boolean {
        if (!e.pointerDown(at, device)) return false
        e.pointerMove(at + Vec2(1f, 0f))
        e.pointerUp()
        settle()
        return true
    }

    private fun deploy() = drag(e.pivot.value, Vec2(500f, 400f))

    @org.junit.Test fun tapOnTheDotEntersCursorModeFromB() {
        deploy()
        assertEquals(Mode.B, e.mode)
        assertTrue(tap(e.pivot.value))
        assertEquals(Mode.CURSOR, e.mode)
        assertEquals(1f, e.cursorT)
    }

    @org.junit.Test fun tapDoesNotNudgeTheApparatus() {
        deploy()
        val before = e.pivot.target
        tap(e.pivot.value)
        assertEquals(before, e.pivot.target)
    }

    @org.junit.Test fun cursorEndsAtTextHeightWithOneBarAndDot() {
        deploy()
        e.setTextHeight(30f)
        tap(e.pivot.value)
        val pose = e.currentPose()
        val pts = e.kin.extentPoints(pose) { true }
        // Bars: the two polygons meet and together span the triangle's base width.
        val b0 = e.barPolygon(0); val b1 = e.barPolygon(1)
        val xs = (b0 + b1).map { it.x }
        val tri = e.kin.triangleVertices(pose)
        assertTrue(abs((xs.max() - xs.min()) - abs(tri[0].x - tri[1].x)) < 0.01f, "bar width = triangle width")
        assertTrue(abs(b0.maxOf { it.x } - b1.minOf { it.x }) < 0.01f || abs(b1.maxOf { it.x } - b0.minOf { it.x }) < 0.01f, "bars touch")
        // Bars end where the triangle starts, and the whole cursor is the text height.
        val top = (b0 + b1).minOf { it.y }
        val tip = e.kin.tip(pose).y
        assertTrue(abs((tip - top) - 30f) < 0.1f, "height ${tip - top}")
        // voidfemme's rule: the triangle never touches a bar, so there is a small gap under the bars.
        val gapUnder = tri[0].y - (b0 + b1).maxOf { it.y }
        assertTrue(abs(gapUnder - e.requiredGap(pose)) < 0.01f, "triangle sits a gap under the bars, was $gapUnder")
        assertTrue(pts.all { bounds.contains(it) })
    }

    @org.junit.Test fun tapAgainRestoresTheSameApparatus() {
        deploy()
        val g = barGrabPoint(1)
        drag(g, g + Vec2(40f, 0f))
        // voidfemme (12/20): with a bar out, a tap puts it away (State A, mid-page), the next makes the cursor,
        // and the cursor's tap comes back to State A by the short way, not to the pose it had
        tap(e.pivot.value)
        assertEquals(Mode.A, e.mode)
        tap(e.pivot.value)
        assertEquals(Mode.CURSOR, e.mode)
        tap(e.pivot.value)
        assertEquals(Mode.A, e.mode)
        assertTrue(e.parked)
        assertEquals(0f, e.bars[0].ext.value, 0.5f)
        assertEquals(0f, e.bars[1].ext.value, 0.5f)
        assertEquals(0f, e.triExt.value, 0.5f)
        assertEquals(1f, e.currentPose().size)
        assertEquals(0f, e.currentPose().close)
    }

    @org.junit.Test fun cursorCanBeDraggedAndTappedAtItsNewPlace() {
        deploy()
        tap(e.pivot.value)
        drag(e.pivot.value, Vec2(300f, 200f))
        assertEquals(Mode.CURSOR, e.mode)
        assertEquals(300f, e.pivot.value.x, 1f)
        assertTrue(tap(e.pivot.value))
        assertEquals(Mode.A, e.mode)
    }

    @org.junit.Test fun cursorHasAGenerousTouchTarget() {
        deploy()
        tap(e.pivot.value)
        assertTrue(e.pointerDown(e.pivot.value + Vec2(10f, 5f), InputDevice.MOUSE))
        e.pointerUp()
        settle()
        assertEquals(Mode.A, e.mode)      // back to State A (folded, mid-page)
        tap(e.pivot.value)
        assertFalse(e.pointerDown(e.pivot.value + Vec2(80f, 0f), InputDevice.MOUSE))
    }

    @org.junit.Test fun tapReversesMidAnimation() {
        deploy()
        tap(e.pivot.value)
        e.pointerDown(e.pivot.value, InputDevice.MOUSE); e.pointerUp()   // leaving
        repeat(20) { e.step() }
        val mid = e.cursorT
        assertTrue(mid in 0.01f..0.99f)
        e.toggleCursorMode()                                               // back to cursor
        repeat(120) { e.step() }
        assertEquals(1f, e.cursorT)
        assertEquals(Mode.CURSOR, e.mode)
    }

    @org.junit.Test fun fromStorageItWorksAndComesBackToA() {
        assertEquals(Mode.A, e.mode)
        assertTrue(tap(e.pivot.value))
        assertEquals(Mode.CURSOR, e.mode)
        assertTrue(tap(e.pivot.value))
        assertEquals(Mode.A, e.mode)
        assertTrue(e.unfold.value < 0.05f)
    }

    @org.junit.Test fun anchoredStatesReleaseIntoCursorAndComeBackFree() {
        deploy()
        val g = barGrabPoint(1)
        drag(g, Vec2(bounds.right + 50f, g.y))
        assertEquals(Mode.C, e.mode)
        tap(e.pivot.value)
        assertEquals(Mode.A, e.mode)        // pulled out: a tap puts it away
        assertTrue(e.bars.none { it.anchored })
        tap(e.pivot.value)
        assertEquals(Mode.CURSOR, e.mode)
        tap(e.pivot.value)
        assertEquals(Mode.A, e.mode)
    }

    @org.junit.Test fun stylusTapInStateCDrawsInsteadOfToggling() {
        deploy()
        val g = barGrabPoint(1)
        drag(g, Vec2(bounds.right + 50f, g.y))
        assertEquals(Mode.C, e.mode)
        tap(e.pivot.value, InputDevice.STYLUS)
        assertEquals(Mode.C, e.mode)
    }

    private fun barGrabPoint(i: Int): Vec2 {
        val poly = e.barPolygon(i)
        return poly.reduce { a, b -> a + b } / poly.size.toFloat()
    }
}
