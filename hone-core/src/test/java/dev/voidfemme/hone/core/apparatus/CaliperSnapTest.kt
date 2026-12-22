package dev.voidfemme.hone.core.apparatus

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Test

/** The calipers' red tips settle on lines, and on a selected curve's centre and widest points. */
class CaliperSnapTest {
    private val e = ApparatusEngine().apply {
        setWorkspace(WorkspaceBounds(0f, 0f, 1000f, 700f, storageLeft = 16f, storageTop = 580f, storageSize = 104f))
        cursorEnabled = false
    }

    private fun settle() = repeat(180) { e.step() }
    private fun tip(i: Int) = e.measuringTip(i, e.targetPose(), out = 1f)[2]
    private fun grip(i: Int) = e.barPolygon(i).let { b -> Vec2(b.map { it.x }.average().toFloat(), b.map { it.y }.average().toFloat()) }

    private fun press(from: Vec2, to: Vec2, steps: Int = 60) {
        assertTrue(e.pointerDown(from, InputDevice.TOUCH), "grabbed")
        for (k in 1..steps) { e.pointerMove(from.lerp(to, k / steps.toFloat())); e.step() }
    }
    private fun drag(from: Vec2, to: Vec2) { press(from, to); e.pointerUp(); settle() }

    /** Out on the page, both legs pulled out by 60. */
    private fun open() {
        drag(e.pivot.value, Vec2(500f, 300f))
        drag(grip(0), grip(0) - Vec2(60f, 0f)); drag(grip(1), grip(1) + Vec2(60f, 0f))
        assertEquals(Mode.B1, e.mode)
    }

    private fun arc(cx: Float, cy: Float, rx: Float, ry: Float = rx, from: Double = 0.0, turn: Double = 2 * PI, n: Int = 120, tilt: Double = 0.0, wobble: Float = 0f) =
        FloatArray(2 * (n + 1)).also {
            for (k in 0..n) {
                val a = from + turn * k / n
                val w = 1 + wobble * sin(3 * a).toFloat()
                val x = rx * cos(a) * w; val y = ry * sin(a) * w
                it[2 * k] = (cx + x * cos(tilt) - y * sin(tilt)).toFloat(); it[2 * k + 1] = (cy + x * sin(tilt) + y * cos(tilt)).toFloat()
            }
        }

    private fun page(lines: List<FloatArray>, picked: List<FloatArray> = emptyList()) {
        val t = CaliperTargets(LineSnapper(lines + picked), CurveGuide.of(picked))
        e.caliperTargets = { t }
    }

    @Test fun aLegStopsOnTheLineInItsWay() {
        open()
        val x = tip(1).x + 40f
        page(listOf(floatArrayOf(x, 100f, x, 600f)))
        val g = grip(1)
        drag(g, g + Vec2(35f, 0f))                       // 5 short
        assertEquals(x, tip(1).x, 0.01f)
        assertEquals(x, e.tipPoint(1, e.targetPose()).x, 0.01f)     // what's read is what's on the line
    }

    @Test fun pullingOnLetsGoAndTheMarkGoesWithTheFinger() {
        open()
        val x = tip(1).x + 40f
        page(listOf(floatArrayOf(x, 100f, x, 600f)))
        val g = grip(1); val was = tip(1).x
        press(g, g + Vec2(42f, 0f))
        assertTrue(e.tipSnap(1) != null, "settled while held")
        e.pointerMove(g + Vec2(70f, 0f))
        assertTrue(e.tipSnap(1) == null, "let go past it")
        assertEquals(was + 70f, tip(1).x, 0.01f)
        e.pointerMove(g + Vec2(41f, 0f)); e.pointerUp()
        assertTrue(e.tipSnap(1) == null, "no mark once the finger is up")
        assertEquals(x, tip(1).x, 0.01f)
    }

    @Test fun offAtZeroAndNothingWithoutTargets() {
        open()
        val x = tip(1).x + 40f
        page(listOf(floatArrayOf(x, 100f, x, 600f)))
        e.caliperSnap = 0f
        val was = tip(1).x; val g = grip(1)
        drag(g, g + Vec2(35f, 0f))
        assertEquals(was + 35f, tip(1).x, 0.01f)
    }

    @Test fun aLegReachesACirclesWidestPointWithoutTouchingIt() {
        open()
        // the circle hangs well above the tips: only its guides can be what they settle on
        val circle = arc(500f, 150f, 110f)
        page(emptyList(), listOf(circle))
        for (i in 0..1) { val g = grip(i); val want = 500f + barDir(i) * 110f; drag(g, g + Vec2(want - tip(i).x - barDir(i) * 5f, 0f)) }
        assertEquals(220f, e.tipGap(e.targetPose()), 0.1f)
    }

    @Test fun aLegStopsLevelWithTheCentreForARadius() {
        drag(e.pivot.value, Vec2(500f, 300f))
        page(emptyList(), listOf(arc(620f, 150f, 80f)))
        for (want in listOf(620f)) { val g = grip(1); drag(g, g + Vec2(want - tip(1).x + 4f, 0f)) }
        assertEquals(620f, tip(1).x, 0.1f)
    }

    @Test fun carryingItSettlesATipOnACrossing() {
        open()
        val at = tip(0) + Vec2(50f, 30f)
        page(listOf(floatArrayOf(at.x - 80, at.y, at.x + 80, at.y), floatArrayOf(at.x, at.y - 80, at.x, at.y + 80)))
        val p = e.pivot.value
        drag(p, p + Vec2(46f, 34f))
        assertTrue(tip(0).distanceTo(at) < 0.05f, "tip on the crossing")
    }

    @Test fun atTheWallTheWallWins() {
        open()
        page(listOf(floatArrayOf(996f, 0f, 996f, 700f)))
        val g = grip(1)
        drag(g, Vec2(1040f, g.y))
        assertTrue(e.bars[1].anchored, "on the wall")
    }

    @Test fun centresOfCirclesArcsEllipsesAndLines() {
        fun one(l: FloatArray) = CurveGuide.of(listOf(l)).single()
        fun near(a: Vec2, x: Float, y: Float, by: Float) = assertTrue(a.distanceTo(Vec2(x, y)) <= by, "$a is not ($x, $y)")
        one(arc(300f, 200f, 90f)).let { assertEquals(CurveGuide.Kind.CIRCLE, it.kind); near(it.centre!!, 300f, 200f, 0.1f) }
        one(arc(300f, 200f, 90f, wobble = 0.05f)).let { assertEquals(CurveGuide.Kind.CIRCLE, it.kind); near(it.centre!!, 300f, 200f, 2f) }
        // a sixth of a circle drawn with the compass: its centre is off the ink
        one(arc(300f, 200f, 90f, from = 1.0, turn = PI / 3)).let { assertEquals(CurveGuide.Kind.CIRCLE, it.kind); near(it.centre!!, 300f, 200f, 0.5f) }
        one(arc(300f, 200f, 120f, 60f, tilt = 0.5)).let {
            assertEquals(CurveGuide.Kind.CLOSED, it.kind); near(it.centre!!, 300f, 200f, 0.5f)
            assertEquals(240f, it.longest!!.first.distanceTo(it.longest!!.second), 0.5f)
        }
        one(floatArrayOf(0f, 0f, 50f, 1f, 100f, 0f)).let { assertEquals(CurveGuide.Kind.STRAIGHT, it.kind); near(it.centre!!, 50f, 0f, 0.1f) }
        // an S has no centre
        one(arc(100f, 100f, 40f, from = PI, turn = PI) + arc(180f, 100f, 40f, from = PI, turn = -PI)).let { assertEquals(null, it.centre) }
    }

    @Test fun aCircleInTwoStrokesIsOneCurve() {
        val g = CurveGuide.of(listOf(arc(300f, 200f, 90f, turn = PI), arc(300f, 200f, 90f, from = PI, turn = PI)))
        assertEquals(1, g.size)
        assertTrue(g[0].centre!!.distanceTo(Vec2(300f, 200f)) < 0.1f, "centre")
    }

    @Test fun pageToWorkspaceAndBack() {
        // the page's px, scrolled by 100 under a layer at 2 px a dp
        val t = CaliperTargets(LineSnapper(listOf(floatArrayOf(200f, 300f, 400f, 300f))), CurveGuide.of(listOf(arc(300f, 300f, 50f))), dx = 20f, dy = -100f, scale = 2f)
        assertEquals(100f, t.near(Vec2(150f, 103f), 5f)!!.y, 0.01f)
        assertEquals(100f, t.across(Vec2(150f, 95f), Vec2(150f, 105f), Vec2(150f, 100f))!!.y, 0.01f)
        assertTrue(t.centreNear(Vec2(158f, 101f), 5f)!!.distanceTo(Vec2(160f, 100f)) < 0.05f, "centre")
    }
}
