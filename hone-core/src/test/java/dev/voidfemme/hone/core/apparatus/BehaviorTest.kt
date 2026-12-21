package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs

/** voidfemme's 2026-12-20 notes: the red dot's tap cycle, the way back, two-finger resize, typed width. */
class BehaviorTest {
    private lateinit var e: ApparatusEngine
    private val bounds = WorkspaceBounds.fromSize(1000f, 800f)

    @org.junit.Before fun setUp() {
        e = ApparatusEngine()
        e.setWorkspace(bounds)
    }

    private fun settle(frames: Int = 200) = repeat(frames) { e.step() }

    private fun drag(from: Vec2, to: Vec2, device: InputDevice = InputDevice.TOUCH, steps: Int = 40) {
        assertTrue(e.pointerDown(from, device), "grabbed at $from")
        for (k in 1..steps) { e.pointerMove(from.lerp(to, k / steps.toFloat())); e.step() }
        e.pointerUp()
        settle()
    }

    private fun tap(at: Vec2) {
        assertTrue(e.pointerDown(at, InputDevice.TOUCH))
        e.pointerUp()
        settle()
    }

    private fun deploy(at: Vec2 = Vec2(300f, 300f)) = drag(e.pivot.value, at)

    /** Pulls bar [i] out by [by] with a finger, from the middle of the bar. */
    private fun pullBar(i: Int, by: Float) {
        val poly = e.barPolygon(i)
        val mid = poly.reduce { a, b -> a + b } * (1f / poly.size)
        drag(mid, mid + Vec2(barDir(i) * by, 0f))
    }

    private fun centre() = assertNotNull(e.pageCentre())

    @org.junit.Test fun tapWithABarOutPutsEverythingAwayMidPage() {
        deploy()
        pullBar(1, 120f)
        assertEquals(Mode.B1, e.mode)
        tap(e.pivot.value)
        assertEquals(Mode.A, e.mode, "a tap with a bar out does not make the cursor")
        assertEquals(0f, e.bars[1].ext.value, 0.5f)
        assertEquals(0f, e.unfold.value, 0.02f)
        assertTrue(e.parked)
        assertTrue(e.pivot.value.distanceTo(centre()) < 1f, "it comes to the middle of the page")
    }

    @org.junit.Test fun tapWithABarOnAWallLetsGoAndRetracts() {
        deploy(Vec2(800f, 400f))
        pullBar(1, 400f)
        assertEquals(Mode.C, e.mode)
        tap(e.pivot.value)
        assertEquals(Mode.A, e.mode)
        assertTrue(e.bars.none { it.anchored })
        assertTrue(e.bars.all { it.ext.value < 0.5f })
    }

    @org.junit.Test fun closedTapIsTheCursorAndTheCursorsTapComesBackClosedMidPage() {
        deploy()
        tap(e.pivot.value)
        assertEquals(Mode.CURSOR, e.mode)
        tap(e.pivot.value)
        assertEquals(Mode.A, e.mode)
        assertTrue(e.pivot.value.distanceTo(centre()) < 1f)
        assertEquals(0f, e.angle.value, 0.001f)
    }

    @org.junit.Test fun theWayBackFromTheCursorIsTheShortOne() {
        // rotated with the triangle out, then the cursor: back out, it does not swing back to that pose
        deploy()
        pullBar(0, 60f)
        e.setOuterGap(e.outerGap())     // nothing changes
        tap(e.pivot.value)              // B.1: everything away (State A, mid-page)
        drag(e.pivot.value, Vec2(300f, 300f))   // picked up again: it opens
        assertEquals(Mode.B, e.mode)
        tap(e.pivot.value)              // closed: the cursor
        assertEquals(Mode.CURSOR, e.mode)
        assertTrue(e.pointerDown(e.pivot.value, InputDevice.TOUCH)); e.pointerUp()
        var maxExt = 0f
        repeat(200) { e.step(); val p = e.currentPose(); maxExt = maxOf(maxExt, p.ext0, p.ext1) }
        assertTrue(maxExt < 0.5f, "bars never go out on the way back ($maxExt)")
    }

    @org.junit.Test fun cursorCarriedHomeFoldsStraightAway() {
        tap(e.pivot.value)                    // tray: the cursor
        assertEquals(Mode.CURSOR, e.mode)
        e.goHome()
        settle(300)
        assertEquals(Mode.A, e.mode)
        assertEquals(0f, e.unfold.value, 0.01f)
    }

    @org.junit.Test fun twoFingersResizeTheCalipers() {
        deploy(Vec2(500f, 400f))
        pullBar(1, 40f)
        val r = assertNotNull(e.beginResize())
        val gap = e.outerGap()
        e.resizeTo(r, 1.5f); settle()
        assertEquals(1.5f, e.scale.value, 0.001f)
        assertEquals(gap * 1.5f, e.outerGap(), 1f)
        e.resizeTo(r, 0.8f); settle()
        assertEquals(0.8f, e.scale.value, 0.001f)
        assertTrue(e.fits(e.targetPose()))
    }

    @org.junit.Test fun parkedPicksUpAndOpens() {
        deploy(); tap(e.pivot.value)        // closed: cursor
        tap(e.pivot.value)                  // cursor: back to A, parked mid-page
        assertTrue(e.parked)
        assertTrue(e.hitFolded(e.barPolygon(0).first()))
        assertFalse(e.hitFolded(e.pivot.value))
        drag(e.pivot.value, Vec2(250f, 250f))
        assertEquals(Mode.B, e.mode)
        assertEquals(1f, e.unfold.value, 0.02f)
    }

    @org.junit.Test fun parkedStaysParkedWhenThePageResizes() {
        deploy(); tap(e.pivot.value); tap(e.pivot.value)
        assertTrue(e.parked)
        e.setWorkspace(WorkspaceBounds.fromSize(900f, 700f))
        assertTrue(e.parked)
        settle()
        assertEquals(Mode.A, e.mode)
    }

    @org.junit.Test fun inTheTrayStaysInTheTrayWhenThePageResizes() {
        e.setWorkspace(WorkspaceBounds.fromSize(900f, 700f))
        assertFalse(e.parked)
        assertEquals(e.home!!.x, e.pivot.value.x, 0.01f)
    }

    @org.junit.Test fun resizeStopsAtThePageEdge() {
        // on a small page (a phone held sideways) the biggest size doesn't fit: it stays the size it was
        e = ApparatusEngine(); e.setWorkspace(WorkspaceBounds.fromSize(320f, 220f))
        deploy(Vec2(160f, 90f))
        val r = assertNotNull(e.beginResize())
        e.resizeTo(r, 1.3f); settle()
        assertEquals(1.3f, e.scale.value, 0.001f)
        e.resizeTo(r, 3.9f); settle()
        assertTrue(e.fits(e.targetPose()))
        assertEquals(1.3f, e.scale.value, 0.001f)
        // it slides away from a wall rather than through it
        assertTrue(e.pivot.value.x > 0f)
    }

    @org.junit.Test fun resizedApparatusFoldsBackToTraySize() {
        deploy(Vec2(500f, 400f))
        val r = assertNotNull(e.beginResize())
        e.resizeTo(r, 1.6f); settle()
        e.goHome(); settle(300)
        assertEquals(Mode.A, e.mode)
        assertEquals(1f, e.scale.value, 0.001f)
        assertEquals(e.home!!.x, e.pivot.value.x, 0.5f)
    }

    @org.junit.Test fun typedWidthSetsTheOuterGap() {
        deploy(Vec2(500f, 400f))
        val got = e.setOuterGap(300f)
        settle()
        assertEquals(300f, got, 0.01f)
        assertEquals(300f, e.outerGap(), 0.5f)
        assertEquals(e.bars[0].ext.value, e.bars[1].ext.value, 0.5f)
    }

    @org.junit.Test fun typedWidthFromTheTrayComesOutMidPage() {
        assertEquals(Mode.A, e.mode)
        e.setOuterGap(250f)
        settle(300)
        assertEquals(Mode.B1, e.mode)
        assertEquals(250f, e.outerGap(), 0.5f)
        assertTrue(abs(e.pivot.value.x - centre().x) < 1f)
    }

    @org.junit.Test fun typedWidthTooWideStopsAtTheWalls() {
        deploy(Vec2(500f, 400f))
        val got = e.setOuterGap(5000f)
        settle()
        assertTrue(got < bounds.width + 0.01f)
        assertTrue(e.bars.none { it.anchored })
        assertTrue(e.fits(e.targetPose()))
    }
}

class BehaviorOffPageTest {
    @org.junit.Test fun withoutParkingItGoesHomeToItsSlot() {
        val e = ApparatusEngine()
        e.setWorkspace(WorkspaceBounds.fromSize(1000f, 800f))
        e.parkOnPage = false
        e.cursorEnabled = false
        val from = e.pivot.value
        assertTrue(e.pointerDown(from, InputDevice.TOUCH))
        for (k in 1..40) { e.pointerMove(from.lerp(Vec2(500f, 400f), k / 40f)); e.step() }
        e.pointerUp(); repeat(200) { e.step() }
        val poly = e.barPolygon(1)
        val mid = poly.reduce { a, b -> a + b } * (1f / poly.size)
        assertTrue(e.pointerDown(mid, InputDevice.TOUCH))
        for (k in 1..20) { e.pointerMove(mid + Vec2(k * 4f, 0f)); e.step() }
        e.pointerUp(); repeat(200) { e.step() }
        assertEquals(Mode.B1, e.mode)
        assertTrue(e.pointerDown(e.pivot.value, InputDevice.TOUCH)); e.pointerUp()
        repeat(300) { e.step() }
        assertEquals(Mode.A, e.mode)
        assertFalse(e.parked)
    }
}
