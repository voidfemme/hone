package dev.voidfemme.hone.core.apparatus

/**
 * voidfemme, 12/21 (v16): with the arrow (triangle) pulled out, spinning the apparatus folded it
 * back into State A. Holding the red dot still while the other hand swung the triangle was read
 * as a tap on the red dot (the second touch was ignored), and since v14 a tap with anything out
 * puts everything away. Holding the dot and swinging the arm now turns it, like a compass; a
 * true tap still puts it away.
 */
class SpinWithArrowOutTest {
    private lateinit var e: ApparatusEngine
    private val strokes = ArrayList<List<Vec2>>()

    @org.junit.Before fun setUp() {
        e = ApparatusEngine()
        e.setWorkspace(WorkspaceBounds.fromSize(1000f, 800f))
        e.ink.onStrokeEnd = { strokes += it.toList() }
        e.tipInk.onStrokeEnd = { strokes += it.toList() }
    }

    private fun settle(frames: Int = 200) = repeat(frames) { e.step() }

    private fun drag(from: Vec2, to: Vec2, device: InputDevice = InputDevice.TOUCH, steps: Int = 40) {
        assertTrue(e.pointerDown(from, device), "grabbed at $from")
        for (k in 1..steps) { e.pointerMove(from.lerp(to, k / steps.toFloat())); e.step() }
        e.pointerUp()
        settle()
    }

    private fun triangleMiddle(): Vec2 {
        val tri = e.kin.triangleVertices(e.currentPose())
        return tri.reduce { a, b -> a + b } * (1f / tri.size)
    }

    /** Out on the page, the triangle pulled out (compass mode); optionally the bars out too (B.1). */
    private fun arrowOut(barsOut: Boolean = false) {
        drag(e.pivot.value, Vec2(500f, 400f))
        val mid = triangleMiddle()
        drag(mid, mid + Vec2.fromAngle(e.triAngle.value) * 80f)
        if (barsOut) {
            val bar = e.barPolygon(0, e.currentPose()).reduce { a, b -> a + b } * 0.25f
            drag(bar, bar + Vec2.fromAngle(e.angle.value) * barDir(0) * 60f)
            assertEquals(Mode.B1, e.mode)
        }
        assertTrue(e.compass, "the arrow is out")
        strokes.clear()
    }

    /** Holds the red dot with [holder], then swings [arm] round it by [turn] radians from the triangle's middle. */
    private fun holdDotAndSwing(holder: InputDevice, arm: InputDevice, turn: Float = 1.2f) {
        val c = e.pivot.value
        assertTrue(e.pointerDown(c, holder), "the dot is held")
        e.step()
        val start = triangleMiddle()
        assertTrue(e.spinFromHeldDot(start, arm), "a second touch on the triangle turns it")
        val r = start.distanceTo(c); val a0 = (start - c).angle()
        for (k in 1..60) { e.pointerMove(c + Vec2.fromAngle(a0 + turn * k / 60f) * r); e.step() }
        e.pointerUp()          // the arm lifts
        e.pointerUp()          // then the finger that held the dot (the host doesn't pass it on; harmless if it did)
        settle()
    }

    @org.junit.Test fun holdingTheDotAndSwingingTheTriangleWithAFingerSpinsIt() {
        arrowOut()
        val before = e.triAngle.value
        holdDotAndSwing(InputDevice.TOUCH, InputDevice.TOUCH)
        assertEquals(Mode.B, e.mode, "still out, not folded")
        assertTrue(e.compass, "the arrow is still out")
        assertTrue(kotlin.math.abs(angleDelta(before, e.triAngle.value)) > 0.8f, "it turned (${before} -> ${e.triAngle.value})")
    }

    @org.junit.Test fun holdingTheDotWithAFingerAndSwingingThePenDrawsTheCircle() {
        arrowOut()
        val c = e.pivot.value
        holdDotAndSwing(InputDevice.TOUCH, InputDevice.STYLUS)
        assertEquals(Mode.B, e.mode)
        assertTrue(e.pivot.value.distanceTo(c) < 0.5f, "the held dot stayed put")
        assertTrue(strokes.isNotEmpty(), "the tip drew")
        val r = e.kin.tipDistance(e.currentPose())
        for (pt in strokes.first()) assertTrue(kotlin.math.abs(pt.distanceTo(c) - r) < 1.5f, "an arc round the held dot")
    }

    @org.junit.Test fun withTheBarsOutTooTheWholeAssemblyTurns() {
        arrowOut(barsOut = true)
        val before = e.angle.value
        holdDotAndSwing(InputDevice.TOUCH, InputDevice.TOUCH, turn = 0.8f)
        assertEquals(Mode.B1, e.mode)
        assertTrue(kotlin.math.abs(angleDelta(before, e.angle.value)) > 0.5f, "bars and triangle turned together")
    }

    @org.junit.Test fun aSecondTouchOffTheTriangleIsNotATurn() {
        arrowOut()
        assertTrue(e.pointerDown(e.pivot.value, InputDevice.TOUCH))
        assertFalse(e.spinFromHeldDot(e.pivot.value + Vec2(300f, 0f), InputDevice.TOUCH))
        assertEquals(DragTarget.PIVOT, e.dragTarget, "the dot is still held")
        e.cancelPointer()
    }

    @org.junit.Test fun oneFingerSwingingTheTriangleSpinsItWithTheArrowStillOut() {
        arrowOut()
        val c = e.pivot.value
        val start = triangleMiddle()
        val r = start.distanceTo(c); val a0 = (start - c).angle()
        val before = e.triAngle.value
        assertTrue(e.pointerDown(start, InputDevice.TOUCH))
        for (k in 1..60) { e.pointerMove(c + Vec2.fromAngle(a0 + 1.2f * k / 60f) * r); e.step() }
        val ext = e.triExt.value
        e.pointerUp(); settle()
        assertEquals(Mode.B, e.mode)
        assertTrue(kotlin.math.abs(angleDelta(before, e.triAngle.value)) > 0.8f)
        // the bug as seen: a turn of a detent or two slid the arrow all the way in (it looked folded)
        assertTrue(e.compass, "the arrow is still out")
        assertEquals(ext, e.triExt.value, 0.5f, "and just as far out")
    }

    @org.junit.Test fun aPressOnTheTrianglesBaseIsTheTriangleNotTheDot() {
        arrowOut()
        // just inside the triangle's base, the nearest part of it to the dot
        val pose = e.currentPose()
        val u = Vec2.fromAngle(pose.triAngle)
        val base = pose.pivot + u * ((e.kin.triBase(pose.triUnfold) + pose.triExt) * pose.size + 1f)
        assertEquals(DragTarget.TRIANGLE, e.hitTest(base, InputDevice.TOUCH))
        assertEquals(DragTarget.PIVOT, e.hitTest(pose.pivot, InputDevice.TOUCH))
    }

    @org.junit.Test fun aTrueTapOnTheDotStillPutsItAway() {
        for (dev in listOf(InputDevice.TOUCH, InputDevice.STYLUS)) {
            setUp()
            arrowOut()
            assertTrue(e.pointerDown(e.pivot.value, dev))
            e.pointerMove(e.pivot.value + Vec2(ApparatusConfig.tapSlop(dev) * 0.5f, 0f))
            e.step()
            e.pointerUp()
            settle()
            assertEquals(Mode.A, e.mode, "$dev: a tap with the arrow out puts it all away, as before")
        }
    }
}

/** voidfemme, 12/21: the calipers' width reading sits on the measuring line, clear of the ring and the triangle. */
class ReadingSpotTest {
    private fun corners(s: ApparatusEngine.ReadingSpot, halfW: Float, halfH: Float): List<Vec2> {
        val u = Vec2.fromAngle(s.angle); val v = u.perpendicular()
        return listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (a, b) -> s.at + u * (a * halfW) + v * (b * halfH) }
    }

    private fun check(e: ApparatusEngine, halfW: Float, halfH: Float, what: String) {
        val pose = e.currentPose()
        val stretch = (e.kin.halfSep(pose) + maxOf(pose.ext0, pose.ext1) - e.dims.barHalfWidth) * pose.size - 4f - (e.kin.pivotRadius(pose) + 4f)
        val s = e.readingSpot(pose, halfW, halfH)
        if (stretch < 2f * halfW) { assertNull(s, "$what: no room between the bars, so no reading"); return }
        assertTrue(s != null, "$what: room between the bars, so the reading shows")
        s!!
        val box = corners(s, halfW, halfH)
        val ring = e.kin.pivotRadius(pose)
        // nowhere near the ring
        assertTrue(distanceToPolygon(box, pose.pivot) > ring + 2f, "$what: clear of the ring")
        // nor the triangle
        val tri = e.kin.triangleVertices(pose)
        for (v in tri) assertTrue(distanceToPolygon(box, v) > 1f, "$what: clear of the triangle")
        for (c in box) assertTrue(distanceToPolygon(tri, c) > 1f, "$what: clear of the triangle")
        // on the measuring line: the text's middle is just beside the axis, its own height away at most
        val axis = Vec2.fromAngle(pose.angle)
        val offLine = kotlin.math.abs((s.at - pose.pivot).dot(axis.perpendicular()))
        assertTrue(offLine <= halfH + 3f, "$what: beside the measuring line ($offLine)")
        // upright
        assertTrue(kotlin.math.cos(s.angle) > -1e-3f, "$what: upright")
    }

    private val seen = HashSet<Boolean>()

    @org.junit.Test fun theReadingSitsOnTheLineClearOfRingAndTriangle() {
        for (barOut in listOf(0f, 20f, 60f, 150f)) for (turn in listOf(0f, 0.7f, 2.4f, -1.9f)) for (arrow in listOf(0f, 60f)) {
            val e = ApparatusEngine()
            e.setWorkspace(WorkspaceBounds.fromSize(1000f, 800f))
            e.pointerDown(e.pivot.value, InputDevice.TOUCH)
            for (k in 1..40) { e.pointerMove(e.pivot.value.lerp(Vec2(500f, 400f), k / 40f)); e.step() }
            e.pointerUp(); repeat(200) { e.step() }
            fun drag(a: Vec2, b: Vec2) { e.pointerDown(a, InputDevice.TOUCH); for (k in 1..40) { e.pointerMove(a.lerp(b, k / 40f)); e.step() }; e.pointerUp(); repeat(200) { e.step() } }
            fun triMid(): Vec2 { val t = e.kin.triangleVertices(e.currentPose()); return t.reduce { x, y -> x + y } * (1f / t.size) }
            if (arrow > 0f) { val m = triMid(); drag(m, m + Vec2.fromAngle(e.triAngle.value) * arrow) }
            if (turn != 0f) {
                // turned by a finger on the triangle (the bars turn with it in B)
                val c = e.pivot.value; val m = triMid(); val r = m.distanceTo(c); val a0 = (m - c).angle()
                e.pointerDown(m, InputDevice.TOUCH)
                for (k in 1..60) { e.pointerMove(c + Vec2.fromAngle(a0 + turn * k / 60f) * r); e.step() }
                e.pointerUp(); repeat(200) { e.step() }
            }
            if (barOut > 0f) {
                val bar = e.barPolygon(1, e.currentPose()).reduce { x, y -> x + y } * 0.25f
                drag(bar, bar + Vec2.fromAngle(e.angle.value) * barDir(1) * barOut)
            }
            check(e, 45f, 8f, "bar $barOut, turn $turn, arrow $arrow")
            seen += e.readingSpot(e.currentPose(), 45f, 8f) != null
        }
        assertEquals(setOf(true, false), seen, "both cases came up: hidden with the bars close, shown with them open")
    }
}
