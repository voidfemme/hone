package dev.voidfemme.hone.core.apparatus

import dev.voidfemme.hone.core.apparatus.tutorial.Rig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

/** Settling on places on the page (voidfemme, 12/22), and the one switch that turns settling and steps off. */
class PagePointsTest {
    private fun circle(c: Vec2, r: Float, over: Int = 6) = FloatArray((361 + over) * 2).also { a ->
        for (k in 0..360 + over) { val p = c + Vec2.fromAngle(k * PI.toFloat() / 180f) * r; a[2 * k] = p.x; a[2 * k + 1] = p.y }
    }

    @Test fun twoCirclesHaveTwoPlacesAndNoLooseEnds() {
        // each gone round a little more than once, so its ends lie on itself
        val p = LineSnapper(listOf(circle(Vec2(300f, 300f), 100f), circle(Vec2(400f, 300f), 100f))).places
        assertEquals(p.toString(), 2, p.size)
        for (q in p) { assertEquals(350f, q.x, 0.5f); assertEquals(86.6f, abs(q.y - 300f), 0.5f) }
    }

    @Test fun aLineHasItsTwoEndsAndWhereItCrosses() {
        val p = LineSnapper(listOf(floatArrayOf(0f, 0f, 50f, 0f, 200f, 0f), floatArrayOf(100f, -50f, 100f, 50f))).places
        assertEquals(5, p.size)
        assertTrue(p.any { it.distanceTo(Vec2(100f, 0f)) < 0.01f })
    }

    private fun out(vararg places: Vec2) = Rig().apply {
        engine.pagePoints = { places.toList() }
        settle(10); deploy()
    }

    private fun offLine(rig: Rig, q: Vec2): Float {
        val u = Vec2.fromAngle(rig.engine.angle.target); val v = q - rig.pivot
        return abs(v.x * u.y - v.y * u.x)
    }

    private fun turn(rig: Rig, to: Float) {
        val t = rig.tip() - rig.pivot; val at = rig.pivot; val by = to - rig.engine.angle.target
        rig.dragPath(at + t, (1..40).map { at + t.rotate(by * it / 40f) })
    }

    @Test fun theThinLineSettlesThroughAPlace() {
        val q = Vec2(640f, 480f)
        for (error in listOf(-0.05f, 0.05f)) {
            val rig = out(q); rig.pullLeg(1, 180f)
            turn(rig, (q - rig.pivot).angle() + error)
            assertEquals(0f, offLine(rig, q), 0.05f)
            assertEquals(listOf(q), rig.engine.throughPoints())
        }
    }

    @Test fun furtherOffItIsLeftAlone_andTheSwitchTurnsItOff() {
        val q = Vec2(640f, 480f)
        val far = out(q); far.pullLeg(1, 180f); turn(far, (q - far.pivot).angle() + 0.2f)
        assertTrue(offLine(far, q) > 20f)
        val off = out(q); off.engine.snapping = false; off.pullLeg(1, 180f); turn(off, (q - off.pivot).angle() + 0.05f)
        assertEquals(0.05f * q.distanceTo(off.pivot), offLine(off, q), 1f)
        assertTrue(off.engine.throughPoints().isEmpty())
    }

    @Test fun theOpeningSettlesWhereItsCircleGoesThroughAPlace() {
        val q = Vec2(360f, 400f)      // off to the side: only how far away it is counts
        for ((on, want) in listOf(true to 140f, false to 136f)) {
            val rig = out(q); rig.engine.snapping = on
            val t = rig.tip(); val u = (t - rig.pivot).normalized()
            rig.drag(t, rig.pivot + u * 136f)
            assertEquals(want, rig.tip().distanceTo(rig.pivot), 0.3f)
        }
    }

    @Test fun theDotStopsOnAPlaceBetweenTheWalls() {
        val q = Vec2(620f, 400f)
        for ((on, want) in listOf(true to 620f, false to 616f)) {
            val rig = out(q); rig.engine.snapping = on
            for (i in listOf(1, 0)) { val g = rig.legGrab(i); rig.drag(g, g + rig.legOut(i) * 1200f) }
            assertEquals(Mode.D, rig.engine.mode)
            rig.drag(rig.pivot, Vec2(616f, 400f), InputDevice.STYLUS)
            assertEquals(want, rig.pivot.x, 0.2f)
            assertEquals(want, rig.engine.ink.strokes.last().last().x, 0.6f)
        }
    }

    @Test fun theDotSettlesOnACrossingWithTheArrowIn_butNotOnAPlainLine() {
        val lines = LineSnapper(listOf(floatArrayOf(300f, 300f, 800f, 300f), floatArrayOf(600f, 200f, 600f, 350f)))
        fun carried(to: Vec2, on: Boolean = true) = out().apply {
            engine.snapping = on; engine.snapper = { at, r -> lines.snap(at.x, at.y, r) }; drag(pivot, to)
        }.pivot
        assertEquals(0f, carried(Vec2(604f, 296f)).distanceTo(Vec2(600f, 300f)), 0.1f)
        assertEquals(0f, carried(Vec2(604f, 296f), on = false).distanceTo(Vec2(604f, 296f)), 0.1f)
        assertEquals(0f, carried(Vec2(450f, 296f)).distanceTo(Vec2(450f, 296f)), 0.1f)
    }

    @Test fun withTheSwitchOffTheArrowTurnsWithoutSteps() {
        for ((on, want) in listOf(true to 0f, false to 25f)) {
            val rig = out(); rig.engine.snapping = on
            val t = rig.tip() - rig.pivot; val at = rig.pivot
            // round the dot by 25 degrees: under half a step
            rig.dragPath(at + t, (1..25).map { at + t.rotate(it * PI.toFloat() / 180f) })
            assertEquals(want, Math.toDegrees(rig.engine.angle.target.toDouble()).toFloat(), 1f)
        }
    }

    @Test fun aGearsRingStopsClicking() {
        assertEquals(2.0, Speed.fromRing(100f, 51f).value, 1e-9)
        assertEquals(1.961, Speed.fromRing(100f, 51f, clicks = false).value, 1e-3)
    }

    @Test fun aVeryDensePageStaysQuick() {
        // 20 curves of 3000 points over each other
        val lines = (0 until 20).map { j -> FloatArray(6000).also { a -> for (k in 0 until 3000) {
            val p = Vec2(400f, 400f) + Vec2.fromAngle(k * 0.02f) * (200f + 80f * kotlin.math.sin(k * 0.0317f + j)); a[2 * k] = p.x; a[2 * k + 1] = p.y } } }
        LineSnapper(lines.take(2)).places
        val s = LineSnapper(lines)
        val t = System.nanoTime(); val n = s.places.size; val ms = (System.nanoTime() - t) / 1e6
        println("dense page: $n places in $ms ms")
        assertTrue("$ms ms", ms < 1500)
    }
}
