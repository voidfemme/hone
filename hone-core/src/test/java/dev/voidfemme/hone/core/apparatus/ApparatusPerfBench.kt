package dev.voidfemme.hone.core.apparatus

import java.io.File

/**
 * Speed check for handling the apparatus: replays the ways it's moved on a tablet-sized page
 * (carry, bar pull to the wall, swing on a hinge, triangle out and in, compass turn, stylus arc,
 * whole-assembly turn) the way the app feeds them: several touch samples per frame, a physics
 * step, then the reads one frame's drawing makes. Prints the time a frame costs in each.
 *
 * It also writes every frame's pose to build/apparatus-trace.txt, so two builds can be compared
 * number for number: a speed-up must not move the apparatus by even a float's last digit.
 */
class ApparatusPerfBench {
    private val bounds = WorkspaceBounds.fromSize(800f, 1280f)    // SM-P610 upright, in dp
    private val samplesPerFrame = 4                                 // pen and touch report 2-4x the frame rate

    private class Run(val e: ApparatusEngine, val trace: StringBuilder?, val frameNs: MutableList<Long>)

    private fun Run.drawReads() {
        // what ApparatusLayer.onDraw (and its helpers) ask of the engine in one frame
        val pose = e.currentPose()
        e.barPolygon(0, pose); e.barPolygon(1, pose)
        e.kin.triangleVertices(pose)
        e.currentPose(); e.currentPose(); e.currentPose()           // technical lines, jaws, guides
        e.contactPoint(0, pose); e.contactPoint(1, pose)
        e.jaws(pose)
        e.atRest()
    }

    private fun Run.frame(points: List<Vec2>) {
        val t0 = System.nanoTime()
        for (p in points) e.pointerMove(p)
        e.step()
        drawReads()
        frameNs += System.nanoTime() - t0
        trace?.let { tr ->
            val p = e.currentPose()
            tr.append(e.mode).append(' ').append(p).append(' ')
                .append(e.pivot.target).append(' ').append(e.angle.target).append(' ').append(e.triAngle.target).append(' ')
                .append(e.triExt.target).append(' ').append(e.bars[0].ext.target).append(' ').append(e.bars[1].ext.target).append('\n')
        }
    }

    private fun Run.idle(frames: Int) = repeat(frames) { frame(emptyList()) }

    /** Drags from [from] to [to] over [frames] frames, [samplesPerFrame] touch samples each. */
    private fun Run.drag(from: Vec2, to: Vec2, frames: Int, device: InputDevice = InputDevice.TOUCH, release: Boolean = true): Boolean {
        if (!e.pointerDown(from, device)) return false
        val n = frames * samplesPerFrame
        for (f in 0 until frames) frame(List(samplesPerFrame) { k -> from.lerp(to, (f * samplesPerFrame + k + 1) / n.toFloat()) })
        if (release) e.pointerUp()
        idle(30)
        return true
    }

    private fun Run.barGrab(i: Int): Vec2 { val poly = e.barPolygon(i); return poly.reduce { a, b -> a + b } / poly.size.toFloat() }
    private fun Run.triGrab(): Vec2 { val t = e.kin.triangleVertices(e.currentPose()); return (t[0] + t[1] + t[2]) / 3f }

    private fun Run.deploy() { drag(e.pivot.value, Vec2(400f, 600f), 30) }

    private val scenarios: List<Pair<String, Run.() -> Unit>> = listOf(
        "carry" to {
            deploy()
            drag(e.pivot.value, Vec2(250f, 900f), 60); drag(e.pivot.value, Vec2(550f, 300f), 60)
        },
        "bar pull + wall" to {
            deploy()
            val g = barGrab(1); drag(g, Vec2(bounds.right + 40f, g.y), 60)
            val g0 = barGrab(0); drag(g0, Vec2(bounds.left - 40f, g0.y), 60)
        },
        "bar push in/out" to {
            deploy()
            val g = barGrab(1)
            drag(g, g + Vec2(250f, 0f), 50); val g2 = barGrab(1); drag(g2, g2 - Vec2(300f, 0f), 50)
        },
        "swing on hinge" to {
            deploy()
            val g = barGrab(1); drag(g, Vec2(bounds.right + 40f, g.y), 40)
            val pv = e.pivot.value; drag(pv, pv + Vec2(0f, 300f), 60); val pv2 = e.pivot.value; drag(pv2, pv2 - Vec2(0f, 500f), 60)
        },
        "triangle out/in" to {
            deploy()
            val t = triGrab(); drag(t, t + Vec2(0f, 500f), 60)
            val t2 = triGrab(); drag(t2, t2 - Vec2(0f, 400f), 60)
        },
        "triangle compass" to {
            deploy()
            val t = triGrab(); drag(t, t + Vec2(0f, 150f), 30)
            val c = e.pivot.value; val t2 = triGrab(); val r = t2.distanceTo(c)
            if (e.pointerDown(t2, InputDevice.TOUCH)) {
                val a0 = (t2 - c).angle()
                for (f in 0 until 90) frame(List(samplesPerFrame) { k -> c + Vec2.fromAngle(a0 + (f * samplesPerFrame + k + 1) * 0.012f) * r })
                e.pointerUp(); idle(30)
            }
        },
        "stylus arc" to {
            deploy()
            val t = triGrab(); drag(t, t + Vec2(0f, 120f), 30)
            val c = e.pivot.value; val t2 = triGrab(); val r = t2.distanceTo(c)
            if (e.pointerDown(t2, InputDevice.STYLUS)) {
                val a0 = (t2 - c).angle()
                for (f in 0 until 90) frame(List(samplesPerFrame) { k -> c + Vec2.fromAngle(a0 - (f * samplesPerFrame + k + 1) * 0.01f) * r })
                e.pointerUp(); idle(30)
            }
        },
        "assembly turn (B.1)" to {
            deploy()
            val g = barGrab(1); drag(g, g + Vec2(60f, 0f), 20)
            val c = e.pivot.value; val t = triGrab(); val r = t.distanceTo(c)
            if (e.pointerDown(t, InputDevice.TOUCH)) {
                val a0 = (t - c).angle()
                // tangential from the start so it reads as a turn
                for (f in 0 until 90) frame(List(samplesPerFrame) { k -> c + Vec2.fromAngle(a0 + (f * samplesPerFrame + k + 1) * 0.008f) * r })
                e.pointerUp(); idle(30)
            }
        },
    )

    @org.junit.Test fun handlingCost() {
        // warm the JIT, as a device's would be after a few seconds of use
        repeat(4) { for ((_, s) in scenarios) Run(ApparatusEngine().also { it.setWorkspace(bounds) }, null, ArrayList()).s() }
        val trace = StringBuilder()
        val report = StringBuilder("apparatus handling, per frame (JVM; a mid-range tablet is several times slower):\n")
        var all = 0L; var allFrames = 0
        for ((name, s) in scenarios) {
            // each frame's cost is its best of 5 runs, so a GC or JIT pause in one run doesn't count as the apparatus's
            var perFrame: LongArray? = null
            repeat(5) { rep ->
                val run = Run(ApparatusEngine().also { it.setWorkspace(bounds) }, if (rep == 0) trace.also { it.append("# ").append(name).append('\n') } else null, ArrayList())
                run.s()
                val f = run.frameNs.toLongArray()
                perFrame = perFrame?.let { old -> LongArray(f.size) { minOf(old[it], f[it]) } } ?: f
            }
            val frames = perFrame!!.size
            allFrames += frames
            val total = perFrame!!.sum()
            val worst = perFrame!!.max()
            all += total
            report.append(String.format(java.util.Locale.ROOT, "  %-22s mean %7.1f us   worst %8.1f us   (%d frames)\n", name, total / 1000.0 / frames, worst / 1000.0, frames))
        }
        report.append(String.format(java.util.Locale.ROOT, "  %-22s mean %7.1f us\n", "all", all / 1000.0 / allFrames))
        println(report)
        File("build").mkdirs()
        File("build/apparatus-trace.txt").writeText(trace.toString())
        File("build/apparatus-bench.txt").writeText(report.toString())
    }
}
