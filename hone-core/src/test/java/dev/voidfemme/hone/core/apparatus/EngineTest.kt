package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs

class EngineTest {
    private lateinit var e: ApparatusEngine
    private val bounds = WorkspaceBounds.fromSize(1000f, 800f)

    @org.junit.Before fun setUp() {
        e = ApparatusEngine()
        e.setWorkspace(bounds)
    }

    private fun settle(frames: Int = 120) = repeat(frames) { e.step() }

    /** Drags from [from] to [to] in small moves, stepping physics along the way. */
    private fun drag(from: Vec2, to: Vec2, device: InputDevice = InputDevice.MOUSE, steps: Int = 40, release: Boolean = true): Boolean {
        if (!e.pointerDown(from, device)) return false
        for (k in 1..steps) {
            e.pointerMove(from.lerp(to, k / steps.toFloat()))
            e.step()
        }
        if (release) e.pointerUp()
        settle()
        return true
    }

    private fun pivot() = e.pivot.value

    /** Pull the apparatus out to the middle of the workspace. */
    private fun deploy(): Vec2 {
        val target = Vec2(500f, 400f)
        assertTrue(drag(pivot(), target))
        return target
    }

    private fun barGrabPoint(i: Int): Vec2 {
        val poly = e.barPolygon(i)
        return poly.reduce { a, b -> a + b } / poly.size.toFloat()
    }

    @org.junit.Test fun startsCompactInStorage() {
        assertEquals(Mode.A, e.mode)
        assertTrue(bounds.storageContains(pivot()))
    }

    @org.junit.Test fun onlyThePivotMovesInStorage() {
        assertFalse(e.pointerDown(barGrabPoint(0), InputDevice.MOUSE))
    }

    @org.junit.Test fun leavingStorageUnfoldsToB() {
        deploy()
        assertEquals(Mode.B, e.mode)
        assertTrue(e.unfold.value > 0.95f)
    }

    @org.junit.Test fun pullingABarDeploysCaliperAndRetractingCloses() {
        deploy()
        val grab = barGrabPoint(1)
        drag(grab, grab + Vec2(40f, 0f))
        assertEquals(Mode.B1, e.mode)
        val grab2 = barGrabPoint(1)
        drag(grab2, grab2 - Vec2(60f, 0f))
        assertEquals(Mode.B, e.mode)
    }

    @org.junit.Test fun barReachingTheBorderAnchorsAndPullingInReleases() {
        deploy()
        val grab = barGrabPoint(1)
        drag(grab, Vec2(bounds.right + 50f, grab.y))
        assertEquals(Mode.C, e.mode)
        val hinge = e.bars[1].hinge
        assertTrue(abs(hinge.x - bounds.right) < 0.01f)

        val pivotBefore = pivot()
        val g = barGrabPoint(1)
        drag(g, g - Vec2(15f, 0f))
        assertTrue(e.mode == Mode.B1 || e.mode == Mode.B, "was ${e.mode}")
        assertTrue(pivot().distanceTo(pivotBefore) < 0.5f, "pivot kept its world position")
    }

    @org.junit.Test fun smallInwardPullDoesNotRelease() {
        deploy()
        val grab = barGrabPoint(1)
        drag(grab, Vec2(bounds.right + 50f, grab.y))
        val g = barGrabPoint(1)
        drag(g, g - Vec2(ApparatusConfig.ANCHOR_RELEASE_PULL - 3f, 0f))
        assertEquals(Mode.C, e.mode)
    }

    @org.junit.Test fun stateCSwingsOnAFixedRadiusAndStylusDrawsAnArc() {
        deploy()
        val grab = barGrabPoint(1)
        drag(grab, Vec2(bounds.right + 50f, grab.y))
        assertEquals(Mode.C, e.mode)
        val hinge = e.bars[1].hinge
        val r = pivot().distanceTo(hinge)
        drag(pivot(), pivot() + Vec2(0f, 120f), device = InputDevice.STYLUS)
        assertEquals(Mode.C, e.mode)
        assertTrue(abs(pivot().distanceTo(hinge) - r) < 0.5f)
        val stroke = e.ink.strokes.last()
        assertTrue(stroke.size > 5, "ink recorded")
        assertTrue(stroke.all { abs(it.distanceTo(hinge) - r) < 0.5f }, "ink lies on the arc")
    }

    @org.junit.Test fun twoAnchorsMakeACarriageAndStylusDrawsStraight() {
        deploy()
        val g1 = barGrabPoint(1)
        drag(g1, Vec2(bounds.right + 50f, g1.y))
        val g0 = barGrabPoint(0)
        drag(g0, Vec2(bounds.left - 50f, g0.y))
        assertEquals(Mode.D, e.mode)
        val h0 = e.bars[0].hinge
        val h1 = e.bars[1].hinge
        drag(pivot(), pivot() + Vec2(-150f, 80f), device = InputDevice.STYLUS)
        assertEquals(Mode.D, e.mode)
        val line = h1 - h0
        val stroke = e.ink.strokes.last()
        assertTrue(stroke.size > 5)
        for (p in stroke) {
            val cross = abs((p - h0).x * line.y - (p - h0).y * line.x) / line.length()
            assertTrue(cross < 0.5f, "ink is on the hinge line")
        }
        // Releasing one anchor goes back to C with the other hinge fixed.
        val g = barGrabPoint(0)
        drag(g, g + Vec2(15f, 0f))
        assertEquals(Mode.C, e.mode)
        assertEquals(h1, e.bars[1].hinge)
    }

    @org.junit.Test fun touchExtendsTriangleRadiallyAndStylusDrawsACircle() {
        deploy()
        val tip = e.kin.tip(e.currentPose())
        drag(tip, tip + Vec2(0f, 80f))
        assertTrue(e.triExt.value > 60f, "extended, was ${e.triExt.value}")
        assertEquals(Mode.B, e.mode)

        val r = e.kin.tipDistance(e.currentPose())
        val start = e.kin.tip(e.currentPose()) - Vec2(0f, 10f)
        val c = pivot()
        e.pointerDown(start, InputDevice.STYLUS)
        for (k in 1..60) {
            val a = 1.5708f + k * 0.03f
            e.pointerMove(c + Vec2.fromAngle(a) * (r - 10f)); e.step()
        }
        e.pointerUp(); settle()
        val stroke = e.ink.strokes.last()
        assertTrue(stroke.size > 20)
        assertTrue(stroke.all { abs(it.distanceTo(c) - r) < 1f }, "stylus keeps the radius")
    }

    @org.junit.Test fun touchRotationSnapsToDetentsAndBarsFollow() {
        deploy()
        val c = pivot()
        val tip = e.kin.tip(e.currentPose())
        val r = tip.distanceTo(c)
        e.pointerDown(tip, InputDevice.MOUSE)
        for (k in 1..30) { e.pointerMove(c + Vec2.fromAngle(1.5708f - k * 0.03f) * r); e.step() }
        e.pointerUp(); settle()
        // Rotated by about 0.9 rad from straight down with 4 detents: snaps to 0 (pointing right).
        assertTrue(abs(e.triAngle.value) < 0.01f, "was ${e.triAngle.value}")
        assertTrue(abs(e.angle.value + 1.5708f) < 0.01f, "bars rotated with it, was ${e.angle.value}")
    }

    @org.junit.Test fun enteringStorageFoldsFromAnyState() {
        deploy()
        val grab = barGrabPoint(1)
        drag(grab, grab + Vec2(40f, 0f))
        assertEquals(Mode.B1, e.mode)
        val home = Vec2(bounds.storageLeft + bounds.storageSize / 2, bounds.storageTop + bounds.storageSize / 2)
        drag(pivot(), home)
        assertEquals(Mode.A, e.mode)
        assertTrue(e.bars.all { it.ext.value < 0.5f })
    }

    @org.junit.Test fun apparatusStaysInsideTheBorder() {
        deploy()
        drag(pivot(), Vec2(bounds.right + 300f, bounds.bottom + 300f))
        val pts = e.kin.extentPoints(e.currentPose()) { true }
        assertTrue(pts.all { bounds.contains(it, -1f) })
    }

    @org.junit.Test fun stylusInStorageMovesButDoesNotDraw() {
        drag(pivot(), pivot() + Vec2(5f, 5f), device = InputDevice.STYLUS)
        assertEquals(0, e.ink.strokes.size)
        assertNotNull(e.bounds)
    }
}
