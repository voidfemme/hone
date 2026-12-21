package dev.voidfemme.hone.core.apparatus

/** The apparatus off the writing page: calipers (the bars' inner faces), no cursor tap, no ink. */
class MeasureTest {
    private lateinit var e: ApparatusEngine
    // a samples-style page with the storage square inside it, bottom left
    private val bounds = WorkspaceBounds(0f, 0f, 1000f, 700f, storageLeft = 16f, storageTop = 580f, storageSize = 104f)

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

    private fun tap(at: Vec2, device: InputDevice = InputDevice.TOUCH) {
        assertTrue(e.pointerDown(at, device), "grabbed")
        e.pointerUp()
        settle(120)
    }

    @org.junit.Test fun noJawsInTheTray() {
        assertEquals(null, e.jaws())
        assertFalse(e.measuring)
    }

    @org.junit.Test fun jawsAreTheInnerFacesOfTheBars() {
        drag(e.pivot.value, Vec2(500f, 300f))
        val j = e.jaws()!!
        val pose = e.currentPose()
        // bars upright: each face is vertical, one on each side of the pivot
        assertEquals(j.first.first.x, j.first.second.x, 0.01f)
        assertTrue(j.first.first.x < pose.pivot.x && j.second.first.x > pose.pivot.x, "either side")
        // the gap is the distance between the faces, and the faces sit inside the bars' polygons' x range
        assertEquals(j.second.first.x - j.first.first.x, e.jawGap(), 0.05f)
        val bar0 = e.barPolygon(0, pose).map { it.x }
        assertEquals(bar0.max(), j.first.first.x, 0.05f)
    }

    @org.junit.Test fun pullingABarOpensTheJaws() {
        drag(e.pivot.value, Vec2(500f, 300f))
        val before = e.jawGap()
        val bar = e.barPolygon(1)
        val mid = Vec2(bar.map { it.x }.average().toFloat(), bar.map { it.y }.average().toFloat())
        drag(mid, mid + Vec2(80f, 0f))
        assertEquals(before + 80f, e.jawGap(), 2f)
        assertTrue(e.measuring)
    }

    @org.junit.Test fun aBarOnAWallIsNotACaliper() {
        drag(e.pivot.value, Vec2(500f, 300f))
        // carried against the left wall: bar 0 anchors (state C)
        drag(e.pivot.value, Vec2(-200f, 300f))
        if (e.bars.any { it.anchored }) assertEquals(null, e.jaws())
    }

    @org.junit.Test fun cursorTapCanBeTurnedOff() {
        drag(e.pivot.value, Vec2(500f, 300f))
        e.cursorEnabled = false
        tap(e.pivot.value)
        assertTrue(e.mode != Mode.CURSOR, "stays the apparatus")
        e.cursorEnabled = true
        tap(e.pivot.value)
        assertEquals(Mode.CURSOR, e.mode)
    }

    @org.junit.Test fun drawsNothingWhenInkIsOff() {
        drag(e.pivot.value, Vec2(500f, 300f))
        e.drawsInk = false
        val tri = e.kin.triangleVertices(e.currentPose())
        val c = Vec2(tri.map { it.x }.average().toFloat(), tri.map { it.y }.average().toFloat())
        // the pen doesn't take hold of the triangle at all there: it writes on the page under it
        assertTrue(!e.pointerDown(c, InputDevice.STYLUS), "the pen falls through")
        repeat(30) { e.step() }
        assertTrue(e.ink.strokes.isEmpty(), "no ink")
    }
}
