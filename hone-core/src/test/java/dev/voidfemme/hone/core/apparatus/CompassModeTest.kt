package dev.voidfemme.hone.core.apparatus

/**
 * voidfemme's 12/20 note: with the triangle out (compass mode) the red dot is a ring; the pen on it
 * draws under itself and the triangle's tip draws the same line again; the ring settles on
 * drawn lines under it, on a crossing first.
 */
class CompassModeTest {
    private lateinit var e: ApparatusEngine
    private val bounds = WorkspaceBounds.fromSize(1000f, 800f)
    private val strokes = ArrayList<List<Vec2>>()

    @org.junit.Before fun setUp() {
        e = ApparatusEngine()
        e.setWorkspace(bounds)
        e.ink.onStrokeEnd = { strokes += it.toList() }
        e.tipInk.onStrokeEnd = { strokes += it.toList() }
    }

    private fun settle(frames: Int = 200) = repeat(frames) { e.step() }

    private fun drag(from: Vec2, to: Vec2, device: InputDevice = InputDevice.TOUCH, steps: Int = 40, settleAfter: Boolean = true) {
        assertTrue(e.pointerDown(from, device), "grabbed at $from")
        for (k in 1..steps) { e.pointerMove(from.lerp(to, k / steps.toFloat())); e.step() }
        e.pointerUp()
        if (settleAfter) settle()
    }

    /** Out onto the page, then the triangle pulled straight out by [by]. */
    private fun compass(at: Vec2 = Vec2(400f, 300f), by: Float = 80f) {
        if (e.mode == Mode.A) drag(e.pivot.value, at)
        assertEquals(Mode.B, e.mode)
        val tri = e.kin.triangleVertices(e.currentPose())
        val mid = tri.reduce { a, b -> a + b } * (1f / tri.size)
        drag(mid, mid + Vec2.fromAngle(e.triAngle.value) * by)
        assertTrue(e.triExt.value >= ApparatusConfig.TRIANGLE_OUT, "the triangle is out (${e.triExt.value})")
        strokes.clear()
    }

    @org.junit.Test fun asACompassItIsAPivotWhoseTipIsTheTriangles() {
        assertNull(e.chainRail(), "folded in the tray: not a pivot")
        drag(e.pivot.value, Vec2(400f, 300f))
        assertNull(e.chainRail(), "open with the triangle in: not a pivot")
        compass()
        val rail = assertNotNull(e.chainRail()) as PivotChain.Rail.Circle
        val pose = e.currentPose()
        assertEquals(pose.pivot, rail.c)
        assertEquals(e.kin.tipDistance(pose), rail.r, 0.01f)
        assertEquals(e.kin.tip(pose), rail.mark)
    }

    @org.junit.Test fun theDotIsARingInCompassModeOnly() {
        drag(e.pivot.value, Vec2(400f, 300f))
        assertFalse(e.compass)
        assertFalse(e.ringHollow, "closed on the page: the solid dot")
        compass()
        assertTrue(e.compass)
        assertTrue(e.ringHollow, "triangle out: a ring")
    }

    @org.junit.Test fun thePenOnTheRingDrawsTwiceTheSameLine() {
        compass()
        val tipOffset = e.kin.tip(e.currentPose()) - e.pivot.value
        val start = e.pivot.value
        drag(start, start + Vec2(150f, 40f), InputDevice.STYLUS, steps = 60)
        assertEquals(2, strokes.size, "one line under the pen, one at the tip")
        val (under, copy) = strokes[0] to strokes[1]
        assertTrue(under.size > 5 && copy.size > 5)
        // the copy is the same line, moved by the triangle
        assertEquals(under.size, copy.size)
        for (k in under.indices) assertTrue((copy[k] - under[k]).distanceTo(tipOffset) < 0.5f, "point $k is the same line, offset by the triangle")
        assertTrue(under.last().distanceTo(start + Vec2(150f, 40f)) < 3f, "the line under the pen ends under the pen")
        assertTrue(e.compass, "still a compass after drawing")
    }

    @org.junit.Test fun aFingerOnTheRingCarriesItWithoutDrawing() {
        compass()
        val start = e.pivot.value
        drag(start, start + Vec2(150f, 40f))
        assertTrue(strokes.isEmpty())
        assertTrue(e.pivot.value.distanceTo(start + Vec2(150f, 40f)) < 1f)
    }

    @org.junit.Test fun aPenTapOnTheRingStillPutsItAway() {
        compass()
        assertTrue(e.pointerDown(e.pivot.value, InputDevice.STYLUS))
        e.step()
        e.pointerUp()
        settle()
        assertEquals(Mode.A, e.mode, "a tap is not a stroke: everything goes away, as before")
        assertTrue(strokes.isEmpty(), "and it draws no dot")
    }

    @org.junit.Test fun withNoTriangleOutThePenCarriesItAndDrawsNothing() {
        drag(e.pivot.value, Vec2(400f, 300f))
        val start = e.pivot.value
        drag(start, start + Vec2(100f, 0f), InputDevice.STYLUS)
        assertTrue(strokes.isEmpty())
    }

    @org.junit.Test fun noDuplicateWhereTheApparatusDrawsNothing() {
        e.drawsInk = false
        compass()
        assertFalse(e.compass)
        val start = e.pivot.value
        drag(start, start + Vec2(100f, 0f), InputDevice.STYLUS)
        assertTrue(strokes.isEmpty())
    }

    @org.junit.Test fun theRingSettlesOnALineUnderIt() {
        compass()
        // a horizontal line 5 units below where the ring is going
        val lines = LineSnapper(listOf(floatArrayOf(0f, 345f, 1000f, 345f)))
        e.snapper = { at, r -> lines.snap(at.x, at.y, r) }
        val start = e.pivot.value
        val r = e.kin.pivotRadius(e.currentPose())
        assertTrue(r > 5f, "the ring reaches past 5 ($r)")
        assertTrue(e.pointerDown(start, InputDevice.TOUCH))
        val to = Vec2(start.x + 60f, 340f)
        for (k in 1..30) { e.pointerMove(start.lerp(to, k / 30f)); e.step() }
        assertEquals(345f, e.pivot.target.y, 0.01f)
        assertEquals(to.x, e.pivot.target.x, 0.01f)
        assertEquals(LineSnapper.SnapKind.LINE, e.snapped?.kind)
        e.pointerUp()
        assertNull(e.snapped)
    }

    @org.junit.Test fun aCrossingWinsOverANearerLine() {
        compass()
        val lines = LineSnapper(listOf(
            floatArrayOf(0f, 345f, 1000f, 345f),
            floatArrayOf(506f, 0f, 506f, 800f),
        ))
        e.snapper = { at, r -> lines.snap(at.x, at.y, r) }
        val start = e.pivot.value
        val r = e.kin.pivotRadius(e.currentPose())
        val to = Vec2(506f - r * 0.6f, 345f - 1f)    // the horizontal line is nearer, the crossing is in reach
        assertTrue(e.pointerDown(start, InputDevice.TOUCH))
        for (k in 1..30) { e.pointerMove(start.lerp(to, k / 30f)); e.step() }
        assertEquals(LineSnapper.SnapKind.CROSSING, e.snapped?.kind)
        assertTrue(e.pivot.target.distanceTo(Vec2(506f, 345f)) < 0.01f)
        e.pointerUp()
    }

    @org.junit.Test fun noSnappingOutOfCompassMode() {
        drag(e.pivot.value, Vec2(400f, 300f))
        val lines = LineSnapper(listOf(floatArrayOf(0f, 345f, 1000f, 345f)))
        e.snapper = { at, r -> lines.snap(at.x, at.y, r) }
        val start = e.pivot.value
        val to = Vec2(start.x + 60f, 343f)
        assertTrue(e.pointerDown(start, InputDevice.TOUCH))
        for (k in 1..30) { e.pointerMove(start.lerp(to, k / 30f)); e.step() }
        assertNull(e.snapped)
        assertEquals(343f, e.pivot.target.y, 0.01f)
        e.pointerUp()
    }

    @org.junit.Test fun drawingAlongASnappedLineTracesIt() {
        compass()
        val lines = LineSnapper(listOf(floatArrayOf(0f, 345f, 1000f, 345f)))
        e.snapper = { at, r -> lines.snap(at.x, at.y, r) }
        val start = e.pivot.value
        // a wobbly pen near the line: the ring rides the line, and so does what it draws
        assertTrue(e.pointerDown(start, InputDevice.STYLUS))
        for (k in 1..80) {
            val x = start.x + k * 3f
            val y = if (k < 15) start.y + (345f - start.y) * k / 15f else 345f + if (k % 2 == 0) 2f else -2f
            e.pointerMove(Vec2(x, y)); e.step()
        }
        e.pointerUp(); settle()
        assertEquals(2, strokes.size)
        val tail = strokes[0].filter { it.x > start.x + 100f }
        assertTrue(tail.isNotEmpty())
        for (p in tail) assertEquals(345f, p.y, 0.6f)
    }
}

class LineSnapperTest {
    @org.junit.Test fun nearestPointOnALine() {
        val s = LineSnapper(listOf(floatArrayOf(0f, 0f, 100f, 0f)))
        val hit = assertNotNull(s.snap(50f, 4f, 5f))
        assertEquals(LineSnapper.SnapKind.LINE, hit.kind)
        assertEquals(50f, hit.x, 1e-4f); assertEquals(0f, hit.y, 1e-4f)
        assertNull(s.snap(50f, 6f, 5f), "out of reach")
    }

    @org.junit.Test fun crossingsBeatEndsBeatLines() {
        val s = LineSnapper(listOf(
            floatArrayOf(0f, 0f, 100f, 0f),
            floatArrayOf(10f, -50f, 10f, 50f),
            floatArrayOf(20f, 3f, 40f, 3f),     // ends at (20, 3)
        ))
        assertEquals(LineSnapper.SnapKind.CROSSING, s.snap(13f, 1f, 6f)?.kind)
        val end = assertNotNull(s.snap(22f, 1f, 6f))
        assertEquals(LineSnapper.SnapKind.END, end.kind)
        assertEquals(20f, end.x, 1e-4f)
    }

    @org.junit.Test fun aLineLoopingOverItselfCrosses() {
        // a loop: right, down, left, up through the first stretch
        val corners = listOf(0f to 0f, 40f to 0f, 40f to 20f, 20f to 20f, 20f to -20f)
        // drawn by hand: many points along each stretch
        val pts = ArrayList<Float>()
        for (k in 0 until corners.size - 1) for (j in 0 until 10) {
            val (ax, ay) = corners[k]; val (bx, by) = corners[k + 1]
            pts += ax + (bx - ax) * j / 10f; pts += ay + (by - ay) * j / 10f
        }
        pts += 20f; pts += -20f
        val s = LineSnapper(listOf(pts.toFloatArray()))
        val hit = assertNotNull(s.snap(21f, 1f, 5f))
        assertEquals(LineSnapper.SnapKind.CROSSING, hit.kind)
        assertEquals(20f, hit.x, 1e-3f); assertEquals(0f, hit.y, 1e-3f)
    }

    @org.junit.Test fun aWobblyHandDrawnLineIsNotACrossing() {
        val pts = ArrayList<Float>()
        for (k in 0..60) { pts += k * 1f; pts += if (k % 2 == 0) 0.3f else -0.3f }
        // and one point doubling back a little
        val arr = pts.toFloatArray().also { it[2 * 30] = 28.5f }
        val s = LineSnapper(listOf(arr))
        assertEquals(LineSnapper.SnapKind.LINE, s.snap(29f, 2f, 3f)?.kind)
    }

    @org.junit.Test fun manyLinesStayQuick() {
        val lines = (0 until 400).map { i -> FloatArray(200) { k -> if (k % 2 == 0) (k / 2) * 10f else i * 5f + (k % 7) } }
        val s = LineSnapper(lines)
        val t0 = System.nanoTime()
        repeat(2000) { s.snap(500f + it % 300, 1000f + it % 97, 12f) }
        val ms = (System.nanoTime() - t0) / 1e6
        assertTrue(ms < 2000, "2000 questions in $ms ms")
    }
}
