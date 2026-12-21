package dev.voidfemme.hone.core.apparatus

/**
 * voidfemme (12/21): a leg on a wall comes off when the measuring line is pulled toward the red dot,
 * anywhere between the leg's foot and the dot, so a pull never has to start at the page's edge.
 * And the red lines on the legs' outer faces show only once the legs are out.
 */
class WallLineReleaseTest {
    private lateinit var e: ApparatusEngine
    private val bounds = WorkspaceBounds.fromSize(1000f, 800f)

    @org.junit.Before fun setUp() {
        e = ApparatusEngine()
        e.setWorkspace(bounds)
    }

    private fun settle(frames: Int = 120) = repeat(frames) { e.step() }

    private fun drag(from: Vec2, to: Vec2, device: InputDevice = InputDevice.TOUCH, steps: Int = 40): Boolean {
        if (!e.pointerDown(from, device)) return false
        for (k in 1..steps) {
            e.pointerMove(from.lerp(to, k / steps.toFloat()))
            e.step()
        }
        e.pointerUp()
        settle()
        return true
    }

    private fun barGrab(i: Int): Vec2 {
        val poly = e.barPolygon(i)
        return poly.reduce { a, b -> a + b } / poly.size.toFloat()
    }

    private fun deploy() {
        assertTrue(drag(e.pivot.value, Vec2(500f, 400f), InputDevice.MOUSE))
    }

    private fun anchorRight() {
        val g = barGrab(1)
        drag(g, Vec2(bounds.right + 50f, g.y), InputDevice.MOUSE)
        assertEquals(Mode.C, e.mode)
    }

    private fun anchorBoth() {
        anchorRight()
        val g = barGrab(0)
        drag(g, Vec2(bounds.left - 50f, g.y), InputDevice.MOUSE)
        assertEquals(Mode.D, e.mode)
    }

    /** A point on the measuring line, [t] of the way from leg [i]'s foot on the wall to the red dot. */
    private fun onLine(i: Int, t: Float) = e.bars[i].hinge.lerp(e.pivot.value, t)

    private fun towardDot(i: Int) = (e.pivot.value - e.bars[i].hinge).normalized()

    @org.junit.Test fun pullingTheLineInwardReleasesTheLeg() {
        deploy(); anchorRight()
        for (t in listOf(0.3f, 0.5f, 0.8f)) {
            setUp(); deploy(); anchorRight()
            val at = onLine(1, t)
            val wallDist = e.pivot.value.distanceTo(e.bars[1].hinge)
            assertEquals(DragTarget.BAR1, e.hitTest(at, InputDevice.TOUCH), "line at $t is the leg")
            drag(at, at + towardDot(1) * 40f)
            assertEquals(Mode.B1, e.mode, "pulled at $t")
            assertFalse(e.bars[1].anchored)
            // it slid in: the leg's outer face is now short of the wall, by about the pull
            val face = e.contactPoint(1)
            assertTrue(e.pivot.value.distanceTo(face) < wallDist - 20f, "retracted at $t")
        }
    }

    @org.junit.Test fun aSmallPullOrASidewaysPullKeepsItOnTheWall() {
        deploy(); anchorRight()
        val at = onLine(1, 0.5f)
        drag(at, at + towardDot(1) * (ApparatusConfig.ANCHOR_RELEASE_PULL - 3f))
        assertEquals(Mode.C, e.mode)
        val side = towardDot(1).perpendicular()
        val at2 = onLine(1, 0.5f)
        drag(at2, at2 + side * 60f)
        assertEquals(Mode.C, e.mode)
        // pulling outward (toward the wall) doesn't release either
        val at3 = onLine(1, 0.5f)
        drag(at3, at3 - towardDot(1) * 40f)
        assertEquals(Mode.C, e.mode)
    }

    @org.junit.Test fun thePenOnTheLineIsWritingNotPulling() {
        deploy(); anchorRight()
        val at = onLine(1, 0.5f)
        assertNull(e.hitTest(at, InputDevice.STYLUS))
        assertFalse(e.pointerDown(at, InputDevice.STYLUS))
        assertEquals(Mode.C, e.mode)
    }

    @org.junit.Test fun offTheLineIsThePage() {
        deploy(); anchorRight()
        val at = onLine(1, 0.5f) + towardDot(1).perpendicular() * (ApparatusConfig.WALL_LINE_HIT_SLOP + 4f)
        assertNull(e.hitTest(at, InputDevice.TOUCH))
    }

    @org.junit.Test fun inDEachHalfOfTheLinePullsItsOwnLeg() {
        deploy(); anchorBoth()
        val left = onLine(0, 0.5f)
        assertEquals(DragTarget.BAR0, e.hitTest(left, InputDevice.TOUCH))
        val right = onLine(1, 0.5f)
        assertEquals(DragTarget.BAR1, e.hitTest(right, InputDevice.TOUCH))
        drag(left, left + towardDot(0) * 40f)
        assertEquals(Mode.C, e.mode)
        assertFalse(e.bars[0].anchored)
        assertTrue(e.bars[1].anchored)
    }

    @org.junit.Test fun theRedDotStillWinsAndItsTapStillPutsItAway() {
        deploy(); anchorRight()
        assertEquals(DragTarget.PIVOT, e.hitTest(e.pivot.value, InputDevice.TOUCH))
        e.pointerDown(e.pivot.value, InputDevice.TOUCH); e.pointerUp(); settle()
        assertEquals(Mode.A, e.mode)
    }

    @org.junit.Test fun outerFaceLinesOnlyOnceTheLegsAreOut() {
        assertFalse(e.outerFacesMarked, "folded in the tray")
        deploy()
        assertEquals(Mode.B, e.mode)
        assertFalse(e.outerFacesMarked, "out but closed")
        val g = barGrab(1)
        drag(g, g + Vec2(40f, 0f), InputDevice.MOUSE)
        assertEquals(Mode.B1, e.mode)
        assertTrue(e.outerFacesMarked)
        // the face is the leg's outer side: as far from the dot as the calipers' contact point
        val (a, b) = e.outerFace(1)
        val c = e.contactPoint(1)
        assertEquals(0f, distanceToSegment(c, a, b), 0.01f)
        anchorRight()
        assertTrue(e.outerFacesMarked)
        // on the wall, the face is the side lying on the wall
        val (wa, wb) = e.outerFace(1)
        assertEquals(bounds.right, wa.x, 0.01f)
        assertEquals(bounds.right, wb.x, 0.01f)
    }

    @org.junit.Test fun aPullTowardTheMiddleOfThePageAlsoCounts() {
        deploy(); anchorRight()
        // swing it so the line is slanted: the red dot below the hinge's level
        drag(e.pivot.value, e.pivot.value + Vec2(-60f, 250f), InputDevice.MOUSE)
        assertEquals(Mode.C, e.mode)
        val at = onLine(1, 0.5f)
        val middle = Vec2((bounds.left + bounds.right) / 2f, (bounds.top + bounds.bottom) / 2f)
        val toMiddle = (middle - at).normalized()
        // straight across the line (no pull along it at all), on the side the middle is
        val across = towardDot(1).perpendicular().let { if (it.dot(toMiddle) < 0f) -it else it }
        assertTrue(across.dot(toMiddle) > 0.3f, "the middle is off to the side of the slanted line")
        drag(at, at + across * 50f)
        assertFalse(e.bars[1].anchored, "pulled toward the middle of the page")
    }

    @org.junit.Test fun theReleaseDistanceIsASetting() {
        deploy(); anchorRight()
        e.wallReleasePull = 40f
        val at = onLine(1, 0.5f)
        drag(at, at + towardDot(1) * 30f)
        assertEquals(Mode.C, e.mode, "30 is short of 40")
        val at2 = onLine(1, 0.5f)
        drag(at2, at2 + towardDot(1) * 50f)
        assertFalse(e.bars[1].anchored, "50 is past 40")
    }

    @org.junit.Test fun theLineToAFreeLegMovesThatLeg() {
        deploy()
        // closed, no line: the gap between the dot and a leg is the page
        val closedGap = e.pivot.value.lerp(e.contactPoint(1), 0.6f)
        if (distanceToPolygon(e.barPolygon(1), closedGap) > ApparatusConfig.HIT_SLOP && distanceToPolygon(e.kin.triangleVertices(e.currentPose()), closedGap) > ApparatusConfig.HIT_SLOP &&
            closedGap.distanceTo(e.pivot.value) > e.kin.pivotRadius(e.currentPose()) + ApparatusConfig.HIT_SLOP)
            assertNull(e.hitTest(closedGap, InputDevice.TOUCH))
        val g = barGrab(1)
        drag(g, g + Vec2(120f, 0f), InputDevice.MOUSE)
        assertEquals(Mode.B1, e.mode)
        val ext = e.bars[1].ext.target
        // a point on the line between the dot and the leg, clear of the ring and the triangle
        val at = e.pivot.value.lerp(e.contactPoint(1), 0.6f)
        assertEquals(DragTarget.BAR1, e.hitTest(at, InputDevice.TOUCH))
        assertNull(e.hitTest(at, InputDevice.STYLUS))
        drag(at, at - Vec2(50f, 0f))
        assertEquals(ext - 50f, e.bars[1].ext.target, 1f)
        // and out along it to the wall: it lands there
        val at2 = e.pivot.value.lerp(e.contactPoint(1), 0.6f)
        drag(at2, Vec2(bounds.right + 50f, at2.y))
        assertTrue(e.bars[1].anchored)
    }

    @org.junit.Test fun redTipsSlideOutOnlyOnceOpenAndPointAtTheOuterFace() {
        deploy()
        settle()
        assertEquals(0f, e.tipMarks.value, 0.001f, "closed: tucked in")
        val g = barGrab(1)
        drag(g, g + Vec2(40f, 0f), InputDevice.MOUSE)
        settle()
        assertEquals(1f, e.tipMarks.value, 0.001f, "open: out")
        assertTrue(e.atRest())
        for (i in 0..1) {
            val tip = e.measuringTip(i)
            val (_, foot) = e.outerFace(i)
            val side = tip[0].distanceTo(tip[1])
            // equilateral, as wide as the leg
            assertEquals(side, tip[0].distanceTo(tip[2]), 0.01f)
            assertEquals(side, tip[1].distanceTo(tip[2]), 0.01f)
            assertEquals(e.dims.barHalfWidth * 2f, side, 0.01f)
            // its point centred under the leg, past the foot
            val (top, _) = e.outerFace(i)
            val legMid = e.barPolygon(i).let { c -> (c[0] + c[1]) * 0.5f to (c[2] + c[3]) * 0.5f }
            assertEquals(0f, distanceToLine(tip[2], legMid.first, legMid.second), 0.01f)
            assertTrue(tip[2].distanceTo(top) > foot.distanceTo(top))
            // tucked in: wholly inside the leg (behind the foot's line)
            val (at, down) = e.tipClip(i)
            assertTrue(e.measuringTip(i, out = 0f).all { (it - at).dot(down) <= 0.01f })
        }
        // the reading is tip to tip: one leg's middle to the other's, a leg's width less than outer face to outer face
        val acrossAxis = Vec2.fromAngle(e.currentPose().angle)
        assertEquals(e.tipGap(), (e.measuringTip(1)[2] - e.measuringTip(0)[2]).dot(acrossAxis), 0.05f)
        assertEquals(e.outerGap() - 2f * e.dims.barHalfWidth, e.tipGap(), 0.01f)
        assertEquals(e.tipGap(), e.tipPoint(0).distanceTo(e.tipPoint(1)), 0.05f)
        // typing a width sets tip to tip
        val got = e.setTipGap(200f)
        settle()
        assertEquals(200f, got, 0.5f)
        assertEquals(200f, e.tipGap(), 0.5f)
        // closing the calipers tucks them back in
        e.setOuterGap(0f)
        settle()
        assertEquals(Mode.B, e.mode)
        assertEquals(0f, e.tipMarks.value, 0.001f)
    }

    private fun distanceToLine(p: Vec2, a: Vec2, b: Vec2): Float {
        val u = (b - a).normalized()
        val v = p - a
        return kotlin.math.abs(v.x * u.y - v.y * u.x)
    }
}
