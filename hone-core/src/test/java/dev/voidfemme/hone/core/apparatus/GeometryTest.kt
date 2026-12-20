package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs

class GeometryTest {
    private fun near(a: Float, b: Float, eps: Float = 1e-3f) = assertTrue(abs(a - b) < eps, "$a != $b")

    @org.junit.Test fun vectorBasics() {
        val v = Vec2(3f, 4f)
        near(v.length(), 5f)
        near(v.normalized().length(), 1f)
        near(Vec2(1f, 0f).rotate(HALF_PI_F).y, 1f)
        near(Vec2(1f, 0f).dot(Vec2(0f, 1f)), 0f)
        assertEquals(Vec2.Zero, Vec2.Zero.normalized())
    }

    @org.junit.Test fun angleWrapping() {
        near(normalizeAngle(3 * PI_F), PI_F)
        near(normalizeAngle(-HALF_PI_F * 5), -HALF_PI_F)
    }

    @org.junit.Test fun detentsAlwaysIncludeStraightDown() {
        for (n in listOf(4, 6, 12)) near(snapToDetent(HALF_PI_F + 0.05f, n), HALF_PI_F)
        near(snapToDetent(HALF_PI_F + 1.1f, 6), HALF_PI_F + PI_F / 3)
    }

    @org.junit.Test fun gestureClassification() {
        val radial = Vec2(0f, 1f)
        assertEquals(TriangleGesture.UNDECIDED, classifyTriangleGesture(Vec2(3f, 3f), radial))
        assertEquals(TriangleGesture.RADIAL, classifyTriangleGesture(Vec2(2f, 12f), radial))
        assertEquals(TriangleGesture.ROTATIONAL, classifyTriangleGesture(Vec2(12f, 0f), radial))
        // 1.4 ratio boundary: tangential 14, radial 10 is not > 1.4x, so radial.
        assertEquals(TriangleGesture.RADIAL, classifyTriangleGesture(Vec2(14f, 10f), radial))
        assertEquals(TriangleGesture.ROTATIONAL, classifyTriangleGesture(Vec2(15f, 10f), radial))
    }

    @org.junit.Test fun rayHitsTheRightWall() {
        val b = WorkspaceBounds.fromSize(800f, 600f)
        val hit = b.rayHit(Vec2(400f, 300f), Vec2(-1f, 0f))
        assertEquals(Side.LEFT, hit.side)
        near(hit.point.x, b.left)
        assertEquals(Side.BOTTOM, b.rayHit(Vec2(400f, 300f), Vec2(0f, 1f)).side)
    }
}
