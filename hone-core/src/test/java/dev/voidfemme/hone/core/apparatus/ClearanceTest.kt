package dev.voidfemme.hone.core.apparatus

import kotlin.math.abs
import kotlin.random.Random

/**
 * voidfemme's rule: the triangle never intersects or touches a bar. These sweep poses (static, then
 * driven through the engine with scripted and random input) and assert the triangle always
 * keeps at least its gap from both bars.
 */
class ClearanceTest {
    private lateinit var e: ApparatusEngine
    private val bounds = WorkspaceBounds.fromSize(1000f, 800f)
    private var worst = Float.MAX_VALUE

    @org.junit.Before fun setUp() {
        e = ApparatusEngine()
        e.setWorkspace(bounds)
    }

    private fun check(where: String) {
        val cur = e.currentPose()
        val c = e.triangleClearance(cur)
        worst = minOf(worst, c / e.requiredGap(cur))
        assertTrue(e.clearsBars(cur), "$where: current pose, mode ${e.mode}: clearance $c < gap ${e.requiredGap(cur)} cursorT=${e.cursorT} pose=$cur")
        if (e.mode != Mode.CURSOR) {
            val t = e.targetPose()
            assertTrue(e.clearsBars(t), "$where: target pose, mode ${e.mode}: clearance ${e.triangleClearance(t)}")
        }
    }

    private fun step(where: String) { e.step(); check(where) }
    private fun settle(where: String, frames: Int = 150) = repeat(frames) { step(where) }

    private fun drag(where: String, from: Vec2, to: Vec2, device: InputDevice = InputDevice.MOUSE, steps: Int = 40): Boolean {
        if (!e.pointerDown(from, device)) return false
        for (k in 1..steps) { e.pointerMove(from.lerp(to, k / steps.toFloat())); step(where) }
        e.pointerUp()
        settle(where)
        return true
    }

    private fun barPoint(i: Int): Vec2 {
        val poly = e.barPolygon(i)
        return poly.reduce { a, b -> a + b } / poly.size.toFloat()
    }

    private fun deploy(where: String = "deploy") = drag(where, e.pivot.value, Vec2(500f, 400f))

    // ---- static sweeps ------------------------------------------------

    @org.junit.Test fun compactStoragePoseKeepsItsGap() {
        val pose = e.currentPose()
        assertEquals(Mode.A, e.mode)
        val clearance = e.triangleClearance(pose)
        assertTrue(clearance >= e.requiredGap(pose), "compact clearance $clearance")
        // voidfemme's proportions leave 8 viewbox units between triangle base corners and the bar faces.
        assertEquals(8f * e.dims.scale, clearance, 0.01f)
    }

    @org.junit.Test fun unfoldAndFoldStaggerKeepsTheGapAtEveryStep() {
        for (opening in listOf(true, false)) for (k in 0..100) {
            val t = k / 100f
            for (ext in listOf(0f, 20f, 60f, 140f)) for (barExt in listOf(0f, 50f)) {
                val pose = Pose(Vec2(300f, 300f), 0.4f, 0.4f + HALF_PI_F, ext, barExt, barExt, t, opening = opening)
                assertTrue(e.clearsBars(pose), "opening=$opening unfold=$t triExt=$ext bars=$barExt: ${e.triangleClearance(pose)}")
            }
        }
    }

    @org.junit.Test fun cursorMorphKeepsTheGapAtEveryStep() {
        deploy()
        e.setTextHeight(30f)
        e.enterCursorMode()
        repeat(200) { step("enter cursor") }
        assertEquals(Mode.CURSOR, e.mode)
        // At rest as the cursor the triangle hangs below the bar with air between.
        val rest = e.currentPose()
        assertTrue(e.triangleClearance(rest) > 0.5f, "cursor gap ${e.triangleClearance(rest)}")
        e.leaveCursorMode()
        repeat(200) { step("leave cursor") }
    }

    // ---- scripted --------------------------------------------------------

    @org.junit.Test fun rotatingTheTriangleNeverTouchesABarInB() {
        deploy()
        for (device in listOf(InputDevice.MOUSE, InputDevice.STYLUS)) {
            val c = e.pivot.value
            val start = e.kin.tip(e.currentPose())
            val r = start.distanceTo(c)
            // a full turn, there and back
            for (dir in listOf(1f, -1f)) {
                assertTrue(e.pointerDown(e.kin.tip(e.currentPose()), device))
                for (k in 1..120) {
                    val a = HALF_PI_F + dir * k * TAU_F / 120f
                    e.pointerMove(c + Vec2.fromAngle(a) * r)
                    step("rotate $device")
                }
                e.pointerUp(); settle("rotate $device")
            }
        }
    }

    @org.junit.Test fun stateCTriangleDoesNotLieAcrossTheFreeBar() {
        deploy()
        val g = barPoint(1)
        drag("anchor right", g, Vec2(bounds.right + 50f, g.y))
        assertEquals(Mode.C, e.mode)
        // locked straight up the bars, not along the axis toward the other bar
        assertEquals(0f, abs(angleDelta(e.angle.value - HALF_PI_F, e.triAngle.value)), 0.01f)
        // swing right round, with the stylus, then with the mouse
        drag("swing", e.pivot.value, e.pivot.value + Vec2(0f, 150f), InputDevice.STYLUS)
        drag("swing back", e.pivot.value, e.pivot.value + Vec2(-100f, -250f), InputDevice.MOUSE)
        // pull the triangle out as far as it will go
        val tip = e.kin.tip(e.currentPose())
        drag("extend in C", tip, tip + Vec2(0f, 400f))
    }

    @org.junit.Test fun stateDStylusRotationStopsShortOfTheWallBars() {
        deploy()
        val g1 = barPoint(1)
        drag("anchor right", g1, Vec2(bounds.right + 50f, g1.y))
        val g0 = barPoint(0)
        drag("anchor left", g0, Vec2(bounds.left - 50f, g0.y))
        assertEquals(Mode.D, e.mode)
        for (device in listOf(InputDevice.STYLUS, InputDevice.MOUSE)) {
            val c = e.pivot.value
            val tip = e.kin.tip(e.currentPose())
            val r = tip.distanceTo(c)
            assertTrue(e.pointerDown(tip, device))
            for (k in 1..160) {
                val a = HALF_PI_F + k * TAU_F / 160f
                e.pointerMove(c + Vec2.fromAngle(a) * r)
                step("D rotate $device")
            }
            e.pointerUp(); settle("D rotate $device")
        }
        // pull the triangle out toward the walls: it stops a gap short of the wall bars
        val tip = e.kin.tip(e.currentPose())
        drag("D extend", tip, tip + Vec2(0f, 500f))
        // slide the carriage end to end
        drag("D slide", e.pivot.value, Vec2(bounds.left - 100f, e.pivot.value.y))
        drag("D slide", e.pivot.value, Vec2(bounds.right + 100f, e.pivot.value.y))
        // let a bar go: back to C with arbitrary leftovers
        val g = barPoint(0)
        drag("release", g, g + Vec2(15f, 0f))
    }

    @org.junit.Test fun cursorModeFromEveryStateKeepsTheGap() {
        for (setup in 0..3) {
            val fresh = ApparatusEngine(); fresh.setWorkspace(bounds); e = fresh
            deploy()
            when (setup) {
                1 -> { val g = barPoint(1); drag("c", g, Vec2(bounds.right + 50f, g.y)) }
                2 -> {
                    val g1 = barPoint(1); drag("d1", g1, Vec2(bounds.right + 50f, g1.y))
                    val g0 = barPoint(0); drag("d0", g0, Vec2(bounds.left - 50f, g0.y))
                }
                3 -> { val tip = e.kin.tip(e.currentPose()); drag("ext", tip, tip + Vec2(0f, 60f)) }
            }
            e.enterCursorMode(); repeat(200) { step("cursor in $setup") }
            e.leaveCursorMode(); repeat(200) { step("cursor out $setup") }
            e.goHome(); repeat(300) { step("home $setup") }
            assertEquals(Mode.A, e.mode)
        }
    }

    // ---- random --------------------------------------------------------

    @org.junit.Test fun randomHandsNeverPutTheTriangleOnABar() {
        val devices = InputDevice.values()
        for (seed in 1..12) {
            val rnd = Random(seed)
            val fresh = ApparatusEngine(); fresh.setWorkspace(bounds); e = fresh
            deploy("seed $seed deploy")
            repeat(60) { n ->
                val where = "seed $seed op $n"
                val pose = e.currentPose()
                val verts = e.kin.triangleVertices(pose)
                val starts = listOf(
                    pose.pivot, e.kin.tip(pose), (verts[0] + verts[2]) / 2f,
                    barPoint(0), barPoint(1),
                    Vec2(rnd.nextFloat() * 1000f, rnd.nextFloat() * 800f),
                )
                val from = starts[rnd.nextInt(starts.size)]
                val to = when (rnd.nextInt(4)) {
                    0 -> Vec2(rnd.nextFloat() * 1100f - 50f, rnd.nextFloat() * 900f - 50f)
                    1 -> from + Vec2.fromAngle(rnd.nextFloat() * TAU_F) * (rnd.nextFloat() * 500f)
                    2 -> Vec2(if (rnd.nextBoolean()) -80f else 1080f, from.y)
                    else -> pose.pivot + Vec2.fromAngle(rnd.nextFloat() * TAU_F) * (30f + rnd.nextFloat() * 200f)
                }
                val device = devices[rnd.nextInt(devices.size)]
                if (e.mode == Mode.CURSOR) {
                    e.leaveCursorMode(); repeat(150) { step(where) }
                } else if (rnd.nextInt(12) == 0) {
                    e.enterCursorMode(); repeat(rnd.nextInt(120)) { step(where) }
                } else if (rnd.nextInt(15) == 0) {
                    e.goHome(); repeat(rnd.nextInt(200)) { step(where) }
                } else if (e.pointerDown(from, device)) {
                    val steps = 5 + rnd.nextInt(60)
                    for (k in 1..steps) { e.pointerMove(from.lerp(to, k / steps.toFloat())); step(where) }
                    e.pointerUp()
                    repeat(rnd.nextInt(100)) { step(where) }
                }
                check(where)
            }
        }
        println("worst clearance seen, as a fraction of the required gap: $worst")
    }

    // ---- voidfemme, 2026-12-20: arrow reset, stylus leaves the bars alone ------

    @org.junit.Test fun releasingTheCalipersSendsTheTriangleHome() {
        deploy()
        val g = barPoint(1)
        drag("anchor right", g, Vec2(bounds.right + 50f, g.y))
        assertEquals(Mode.C, e.mode)
        // swing it round a bit so the lock isn't where it started
        drag("swing", e.pivot.value, e.pivot.value + Vec2(-60f, 120f), InputDevice.MOUSE)
        // pull the anchored bar off the wall (calipers closing)
        val h = e.bars[1].hinge
        val inward = (e.pivot.value - h).normalized()
        val grab = barPoint(1)
        drag("release", grab, grab + inward * 80f)
        assertTrue(e.mode != Mode.C && e.mode != Mode.D, "mode ${e.mode}")
        assertEquals(0f, abs(angleDelta(e.angle.value + HALF_PI_F, e.triAngle.value)), 0.01f)
        assertEquals(0f, abs(angleDelta(e.angle.value + HALF_PI_F, e.triAngle.target)), 0.01f)
    }

    @org.junit.Test fun stylusNeverGrabsBars() {
        deploy()
        for (mode in listOf("B1", "C")) {
            if (mode == "C") { val g = barPoint(1); drag("anchor", g, Vec2(bounds.right + 50f, g.y)) }
            for (i in 0..1) {
                val before = e.targetPose()
                assertTrue(e.hitTest(barPoint(i), InputDevice.STYLUS) == null, "stylus hit bar $i in $mode")
                assertTrue(!e.pointerDown(barPoint(i), InputDevice.STYLUS))
                assertEquals(before, e.targetPose())
                assertTrue(e.hitTest(barPoint(i), InputDevice.TOUCH) != null, "touch must still hit bar $i in $mode")
            }
        }
    }
}
