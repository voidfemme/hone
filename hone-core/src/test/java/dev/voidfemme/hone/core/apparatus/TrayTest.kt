package dev.voidfemme.hone.core.apparatus

/** The Android layout: the storage square is a tray in the bar under the page, outside the workspace. */
class TrayTest {
    private lateinit var e: ApparatusEngine
    // a 1000 x 700 page, and a 96 dp tray under it at the left of the bottom bar
    private val bounds = WorkspaceBounds(0f, 0f, 1000f, 700f, storageLeft = 12f, storageTop = 712f, storageSize = 96f)

    @org.junit.Before fun setUp() {
        e = ApparatusEngine()
        e.setWorkspace(bounds)
    }

    private fun settle(frames: Int = 180) = repeat(frames) { e.step() }

    private fun drag(from: Vec2, to: Vec2, device: InputDevice = InputDevice.TOUCH, steps: Int = 40) {
        assertTrue(e.pointerDown(from, device), "grabbed")
        for (k in 1..steps) { e.pointerMove(from.lerp(to, k / steps.toFloat())); e.step() }
        e.pointerUp()
        settle()
    }

    @org.junit.Test fun startsFoldedInTheTray() {
        assertEquals(Mode.A, e.mode)
        assertFalse(bounds.storageInside)
        assertTrue(bounds.storageContains(e.pivot.value))
    }

    @org.junit.Test fun dragsOutOfTheTrayOntoThePage() {
        drag(e.pivot.value, Vec2(500f, 350f))
        assertEquals(Mode.B, e.mode)
        assertEquals(500f, e.pivot.value.x, 1f)
        assertEquals(350f, e.pivot.value.y, 1f)
        assertEquals(1f, e.unfold.value, 0.02f)
    }

    @org.junit.Test fun followsAllTheWayOut() {
        // halfway between tray and page the apparatus is in the corridor, still under the finger
        val start = e.pivot.value
        assertTrue(e.pointerDown(start, InputDevice.TOUCH))
        val mid = Vec2(start.x + 20f, 650f)
        for (k in 1..20) { e.pointerMove(start.lerp(mid, k / 20f)); e.step() }
        settle(30)
        assertTrue(e.pivot.value.distanceTo(mid) < 30f, "pivot near finger: ${e.pivot.value}")
        e.pointerUp()
    }

    @org.junit.Test fun carriedBackHomeFolds() {
        drag(e.pivot.value, Vec2(500f, 350f))
        drag(e.pivot.value, e.home!!)
        assertEquals(Mode.A, e.mode)
        assertEquals(0f, e.unfold.value, 0.02f)
    }

    @org.junit.Test fun staysOnThePageAwayFromTheTray() {
        drag(e.pivot.value, Vec2(500f, 350f))
        // pushed below the page far from the tray: it stops at the page's bottom edge
        drag(e.pivot.value, Vec2(700f, 900f))
        val pts = e.kin.extentPoints(e.currentPose()) { true }
        assertTrue(pts.all { it.y <= 700.5f }, "inside the page")
    }

    @org.junit.Test fun tapInTheTrayBecomesTheCursorAndGoHomeFoldsIt() {
        val p = e.pivot.value
        assertTrue(e.pointerDown(p, InputDevice.TOUCH)); e.pointerUp()
        assertEquals(Mode.CURSOR, e.mode)
        e.setTextHeight(30f)
        e.moveCursorTo(e.cursorPivotFor(Vec2(400f, 200f)), snap = false)
        settle(120)
        // the cursor's bar top sits at the caret's top
        val bars = e.barPolygon(0) + e.barPolygon(1)
        assertEquals(200f, bars.minOf { it.y }, 0.5f)
        e.goHome()
        settle(200)
        assertEquals(Mode.A, e.mode)
        assertTrue(bounds.storageContains(e.pivot.value))
    }

    @org.junit.Test fun partsOpenInTurn() {
        val opening = Pose(Vec2.Zero, 0f, HALF_PI_F, 0f, 0f, 0f, unfold = 0.3f, opening = true)
        assertTrue(opening.barUnfold > opening.triUnfold, "bars part before the triangle drops")
        val folding = opening.copy(opening = false, unfold = 0.8f)
        assertTrue(folding.triUnfold < folding.barUnfold, "triangle comes up before the bars close")
        assertEquals(1f, opening.copy(unfold = 1f).triUnfold)
    }

    @org.junit.Test fun comesToRest() {
        drag(e.pivot.value, Vec2(500f, 350f))
        settle(240)
        assertTrue(e.atRest())
    }
}
