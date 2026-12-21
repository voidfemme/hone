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
        // the free side of the line (from the dot to the free leg) isn't a pull handle
        val free = e.pivot.value.lerp(e.contactPoint(0), 0.6f)
        if (e.barPolygon(0).let { distanceToPolygon(it, free) } > ApparatusConfig.HIT_SLOP) assertNull(e.hitTest(free, InputDevice.TOUCH))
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
}
