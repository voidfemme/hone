package dev.voidfemme.hone.core.apparatus.tutorial

import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.DragTarget
import dev.voidfemme.hone.core.apparatus.InputDevice
import dev.voidfemme.hone.core.apparatus.Mode
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.WorkspaceBounds

/**
 * A headless page for the steps' demos: the real engine and pivots, a tracker watching them,
 * and a hand that drags, taps and draws in workspace units. The drift test plays every demo on
 * one of these; a "show me" hand on the page could play the same script later.
 */
class Rig(width: Float = 1000f, height: Float = 800f, val mmPerUnit: Double = 25.4 / 160.0) {
    val bounds = WorkspaceBounds.fromSize(width, height)
    val engine = ApparatusEngine().apply { setWorkspace(this@Rig.bounds) }
    val chain = PivotChain()
    val tracker = Tracker()

    /** Steps met so far, in order, and what the engine went through (for the coverage test). */
    val met = ArrayList<String>()
    val modesSeen = HashSet<Mode>()
    val targetsSeen = HashSet<DragTarget>()

    val middle get() = Vec2((bounds.left + bounds.right) / 2f, (bounds.top + bounds.bottom) / 2f)
    val pivot get() = engine.pivot.value

    fun frame() {
        engine.step()
        chain.host = engine.chainRail()
        chain.step()
        modesSeen += engine.mode
        engine.dragTarget?.let { targetsSeen += it }
        tracker.frame(engine, chain, mmPerUnit)?.let { met += it.id }
    }

    fun settle(frames: Int = 120) = repeat(frames) { frame() }

    /** Presses at [from], moves along [path] a frame per point, lifts. False if nothing was grabbed. */
    fun dragPath(from: Vec2, path: List<Vec2>, device: InputDevice = InputDevice.TOUCH): Boolean {
        if (!engine.pointerDown(from, device)) return false
        for (p in path) { engine.pointerMove(p); frame() }
        engine.pointerUp()
        settle()
        return true
    }

    fun drag(from: Vec2, to: Vec2, device: InputDevice = InputDevice.TOUCH, steps: Int = 40): Boolean =
        dragPath(from, (1..steps).map { from.lerp(to, it / steps.toFloat()) }, device)

    fun tap(at: Vec2, device: InputDevice = InputDevice.TOUCH) {
        if (engine.pointerDown(at, device)) { frame(); engine.pointerUp() }
        settle()
    }

    /** Out of the tray to the middle of the page. */
    fun deploy() { drag(pivot, middle) }

    fun legGrab(i: Int): Vec2 = engine.barPolygon(i).let { poly -> poly.reduce { a, b -> a + b } / poly.size.toFloat() }

    /** The leg's outward direction along the bars. */
    fun legOut(i: Int): Vec2 = (legGrab(i) - pivot).normalized()

    fun pullLeg(i: Int, by: Float) { val g = legGrab(i); drag(g, g + legOut(i) * by) }

    fun tip(): Vec2 = engine.kin.tip(engine.currentPose())

    /** A quick flick of the red dot toward the tray: a short drag, let go moving fast that way. */
    fun flickHome() {
        val from = pivot
        val home = engine.home ?: return
        val way = (home - from).normalized()
        if (!engine.pointerDown(from, InputDevice.TOUCH)) return
        for (k in 1..4) { engine.pointerMove(from + way * (12f * k)); frame() }
        // 48 dp in 4 frames is about 720 dp/s; a flick lets go faster than that
        engine.pointerUp(way * (engine.flickHomeSpeed * 1.5f))
        settle()
    }

    fun pageStroke() { tracker.note(Event.PageStroke); frame() }
}
